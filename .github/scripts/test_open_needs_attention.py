#!/usr/bin/env python3
"""Unit tests for open_needs_attention.py (run with `python3 -m unittest`)."""

from __future__ import annotations

import os
import pathlib
import tempfile
import unittest
from unittest import mock

# The module reads these at import time; set them before importing it so the
# tests also run outside GitHub Actions.
os.environ.setdefault("GITHUB_REPOSITORY", "WillCraig/brandbar")
os.environ.setdefault("GITHUB_RUN_ID", "12345")
os.environ.setdefault("GITHUB_SERVER_URL", "https://github.com")

import open_needs_attention as script


class FakeGh:
    """Stand-in for script.gh that records calls and fakes `issue list`."""

    def __init__(self, open_number: str | None = "45") -> None:
        self.calls: list[tuple[str, ...]] = []
        self.open_number = open_number

    def __call__(self, *args: str, input_text: str | None = None) -> str:
        self.calls.append(args)
        if args[:2] == ("issue", "list"):
            return f"{self.open_number}\n" if self.open_number else ""
        if args[:2] == ("issue", "create"):
            return "https://github.com/WillCraig/brandbar/issues/45\n"
        return ""


def actions(fake: FakeGh) -> list[tuple[str, str]]:
    return [(call[1], call[2]) for call in fake.calls if call[:1] == ("issue",)]


class CloseIfCleanTest(unittest.TestCase):
    def run_close(self, fake: FakeGh, dirty: str | None = None) -> None:
        with (
            mock.patch.object(script, "gh", fake),
            mock.patch.object(script, "reports_indicate_failure", return_value=dirty),
        ):
            script.close_if_clean()

    def test_closes_open_issue_with_comment_then_close(self) -> None:
        fake = FakeGh("45")
        self.run_close(fake)
        self.assertEqual(actions(fake), [("list", "--repo"), ("comment", "45"), ("close", "45")])
        close_call = fake.calls[-1]
        self.assertIn("--reason", close_call)
        self.assertIn("completed", close_call)

    def test_no_open_issue_is_a_no_op(self) -> None:
        fake = FakeGh(None)
        self.run_close(fake)
        self.assertEqual(actions(fake), [("list", "--repo")])

    def test_dirty_reports_keep_issue_open(self) -> None:
        fake = FakeGh("45")
        self.run_close(fake, dirty="build/reports/pluginVerifier/x/verification-verdict.txt reports 12 usages of internal API")
        self.assertEqual(fake.calls, [])


class ReportsIndicateFailureTest(unittest.TestCase):
    def verdict_reason(self, text: str) -> str | None:
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            verdict = root / "IC-252" / "verification-verdict.txt"
            verdict.parent.mkdir()
            verdict.write_text(text, encoding="utf-8")
            with mock.patch.object(script, "REPORT_ROOTS", [root]):
                return script.reports_indicate_failure()

    def test_clean_verdict(self) -> None:
        self.assertIsNone(self.verdict_reason("Compatible.\n"))

    def test_zero_usages_verdict(self) -> None:
        self.assertIsNone(
            self.verdict_reason(
                "Compatible. 0 usages of deprecated API. 0 usages of internal API\n"
            )
        )

    def test_internal_api_usages_are_dirty(self) -> None:
        reason = self.verdict_reason("Compatible. 12 usages of internal API\n")
        self.assertIsNotNone(reason)
        self.assertIn("12 usages of internal API", reason or "")

    def test_incompatible_verdict_is_dirty(self) -> None:
        reason = self.verdict_reason("Incompatible. Missing sinceBuild.\n")
        self.assertIsNotNone(reason)
        self.assertIn("incompatible", reason or "")

    def test_no_reports_is_clean(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            with mock.patch.object(script, "REPORT_ROOTS", [pathlib.Path(tmp) / "absent"]):
                self.assertIsNone(script.reports_indicate_failure())


class MainDispatchTest(unittest.TestCase):
    def test_close_flag_dispatches_to_close_if_clean(self) -> None:
        with mock.patch.object(script, "close_if_clean") as close:
            script.main(["--close-if-clean"])
        close.assert_called_once_with()

    def test_default_mode_still_creates_issue(self) -> None:
        fake = FakeGh(None)
        with (
            mock.patch.object(script, "gh", fake),
            mock.patch.object(script, "ensure_label"),
            mock.patch.object(script, "excerpt", return_value="report excerpts"),
            mock.patch.object(script, "find_open_issue", return_value=None),
        ):
            script.main([])
        self.assertIn(("create", "--repo"), actions(fake))


if __name__ == "__main__":
    unittest.main()
