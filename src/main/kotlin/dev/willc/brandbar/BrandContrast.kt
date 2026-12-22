package dev.willc.brandbar

import java.awt.Color
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/** One WCAG contrast pair that falls below its minimum ratio. */
data class BrandContrastWarning(
    val themeName: String,
    /** `light` / `dark` when the pair only fails in that scheme, otherwise null. */
    val schemeLabel: String?,
    val foregroundField: String,
    val foreground: Color,
    val backgroundField: String,
    val background: Color,
    val ratio: Double,
    val minimum: Double,
) {
    val message: String
        get() {
            val scheme = if (schemeLabel == null) "" else " ($schemeLabel)"
            return "$themeName$scheme: $foregroundField ${BrandContrast.formatHex(foreground)}" +
                " vs $backgroundField ${BrandContrast.formatHex(background)}" +
                " contrast ${formatRatio(ratio)}:1 is below ${formatRatio(minimum)}:1"
        }

    private fun formatRatio(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
}

object BrandContrast {
    /** Trail against track: the filled/unfilled boundary must be visible (non-text WCAG 3:1). */
    const val MIN_TRAIL_CONTRAST = 3.0

    /** Text against whatever it is painted on (WCAG AA text 4.5:1). */
    const val MIN_TEXT_CONTRAST = 4.5

    /** WCAG 2.x relative luminance of a color's RGB channels, in `0.0..1.0`. */
    fun relativeLuminance(color: Color): Double {
        fun linear(channel: Int): Double {
            val srgb = channel / 255.0
            return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }

    /** WCAG contrast ratio between two colors, in `1.0..21.0`. Alpha is ignored here. */
    fun contrastRatio(first: Color, second: Color): Double {
        val firstLuminance = relativeLuminance(first)
        val secondLuminance = relativeLuminance(second)
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun formatHex(color: Color): String =
        if (color.alpha == 0xFF) {
            "#%02X%02X%02X".format(Locale.ROOT, color.red, color.green, color.blue)
        } else {
            "#%02X%02X%02X%02X".format(Locale.ROOT, color.alpha, color.red, color.green, color.blue)
        }

    /**
     * Every pair in [theme] below its minimum: each trail color against the track,
     * `textColor` against the track, and `textColorOnTrail` against each trail color.
     * Light/dark overrides are checked as the schemes the painter would resolve them to.
     */
    fun warningsFor(theme: BrandTheme): List<BrandContrastWarning> {
        val variants: List<Pair<String?, BrandTheme>> =
            if (theme.light == null && theme.dark == null) {
                listOf(null to theme)
            } else {
                listOf("light" to theme.withScheme(dark = false), "dark" to theme.withScheme(dark = true))
            }
        val found = mutableListOf<BrandContrastWarning>()
        for ((schemeLabel, effective) in variants) {
            effective.trailColors.forEachIndexed { index, trailColor ->
                addIfBelow(
                    found,
                    themeName = theme.name,
                    schemeLabel = schemeLabel,
                    foregroundField = "trailColors[$index]",
                    foreground = trailColor,
                    backgroundField = "trackColor",
                    background = effective.trackColor,
                    minimum = MIN_TRAIL_CONTRAST,
                )
            }
            effective.textColor?.let { textColor ->
                addIfBelow(
                    found,
                    themeName = theme.name,
                    schemeLabel = schemeLabel,
                    foregroundField = "textColor",
                    foreground = textColor,
                    backgroundField = "trackColor",
                    background = effective.trackColor,
                    minimum = MIN_TEXT_CONTRAST,
                )
            }
            effective.textColorOnTrail?.let { textColorOnTrail ->
                effective.trailColors.forEachIndexed { index, trailColor ->
                    addIfBelow(
                        found,
                        themeName = theme.name,
                        schemeLabel = schemeLabel,
                        foregroundField = "textColorOnTrail",
                        foreground = textColorOnTrail,
                        backgroundField = "trailColors[$index]",
                        background = trailColor,
                        minimum = MIN_TEXT_CONTRAST,
                    )
                }
            }
        }
        // The same pair can fail identically in both schemes; report it once, unlabelled.
        return found
            .groupBy { listOf(it.foregroundField, it.foreground.rgb, it.backgroundField, it.background.rgb, it.minimum) }
            .values
            .map { group ->
                val first = group.first()
                val labels = group.map { it.schemeLabel }.toSet()
                if (labels.size == 1) first else first.copy(schemeLabel = null)
            }
    }

    private fun addIfBelow(
        found: MutableList<BrandContrastWarning>,
        themeName: String,
        schemeLabel: String?,
        foregroundField: String,
        foreground: Color,
        backgroundField: String,
        background: Color,
        minimum: Double,
    ) {
        val ratio = effectiveContrastRatio(foreground, background)
        if (ratio < minimum) {
            found += BrandContrastWarning(
                themeName = themeName,
                schemeLabel = schemeLabel,
                foregroundField = foregroundField,
                foreground = foreground,
                backgroundField = backgroundField,
                background = background,
                ratio = ratio,
                minimum = minimum,
            )
        }
    }

    /**
     * Contrast as painted: a translucent foreground is composited over its background
     * before either luminance is taken, so alpha never flatters the ratio.
     */
    private fun effectiveContrastRatio(foreground: Color, background: Color): Double {
        return contrastRatio(compositeOver(foreground, background), background)
    }

    private fun compositeOver(foreground: Color, background: Color): Color {
        if (foreground.alpha == 0xFF) return foreground
        val alpha = foreground.alpha / 255.0
        fun blend(foregroundChannel: Int, backgroundChannel: Int): Int =
            (foregroundChannel * alpha + backgroundChannel * (1.0 - alpha)).roundToInt()
        return Color(
            blend(foreground.red, background.red),
            blend(foreground.green, background.green),
            blend(foreground.blue, background.blue),
        )
    }
}
