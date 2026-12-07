package com.wa.beastclient.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R

/**
 * The type scale behind [WuppTheme]: all 15 Material 3 styles plus their 15 emphasized twins.
 *
 * The Flex font is variable. Its plain styles use the square letter ends (ROND 0) and the
 * emphasized ones the rounded ends (ROND 100) with a heavier weight, as Material 3 Expressive
 * does. Each family registers every weight Compose may ask for, so bold spans pick a real
 * weight instead of a faked one. Optical size is left at the font's default (18): one setting
 * per style would mean a separate typeface per style and size, which costs more memory than
 * the small gain in letter shapes is worth.
 */
internal object WuppTypeScale {

    private val FlexWeights = listOf(300, 400, 500, 600, 700, 800)

    private fun flexFamily(round: Float): FontFamily = FontFamily(
        FlexWeights.map { weight ->
            Font(
                resId = R.font.wupp_flex,
                weight = FontWeight(weight),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(weight),
                    FontVariation.Setting("ROND", round)
                )
            )
        }
    )

    /** Square ends, for the plain styles. Built once per process. */
    val FlexFamily: FontFamily by lazy { flexFamily(round = 0f) }

    /** Rounded ends, for the emphasized styles. */
    val FlexRoundedFamily: FontFamily by lazy { flexFamily(round = 100f) }

    /** Plain weight → its emphasized weight (Regular → Medium, Medium → Bold, heavier +100). */
    internal fun emphasizedWeight(weight: FontWeight?): FontWeight {
        val w = weight?.weight ?: 400
        return when {
            w <= 400 -> FontWeight.Medium
            w == 500 -> FontWeight.Bold
            else -> FontWeight((w + 100).coerceAtMost(800))
        }
    }

    /**
     * Builds the full typography.
     *
     * The styles Wupp already tuned keep their sizes, so no screen moves; the rest take the
     * Material 3 token sizes. Before this, those untuned styles fell back to Roboto whatever
     * font the user picked.
     *
     * @param family the family for plain styles.
     * @param emphasizedFamily the family for emphasized styles (the rounded Flex, or [family]).
     * @param rtl right-to-left UI: no negative tracking, which splits joined Arabic letters.
     */
    fun build(family: FontFamily, emphasizedFamily: FontFamily, rtl: Boolean): Typography {
        fun track(value: Float): TextUnit = if (rtl && value < 0f) 0.sp else value.sp
        fun style(size: TextUnit, line: TextUnit, weight: FontWeight, tracking: Float, tnum: Boolean = false) =
            TextStyle(
                fontFamily = family,
                fontWeight = weight,
                fontSize = size,
                lineHeight = line,
                letterSpacing = track(tracking),
                fontFeatureSettings = if (tnum) "tnum" else null
            )
        fun TextStyle.emphasized(tracking: Float = letterSpacing.value) = copy(
            fontFamily = emphasizedFamily,
            fontWeight = emphasizedWeight(fontWeight),
            letterSpacing = track(tracking)
        )

        // Material 3 tokens, except the eight Wupp already tuned (marked).
        val displayLarge = style(57.sp, 64.sp, FontWeight.Normal, -0.2f)
        val displayMedium = style(45.sp, 52.sp, FontWeight.Normal, 0f)
        val displaySmall = style(WuppTextSize.DisplayLarge, 38.sp, FontWeight.Bold, -0.4f) // Wupp
        val headlineLarge = style(32.sp, 40.sp, FontWeight.Normal, 0f)
        val headlineMedium = style(WuppTextSize.Display, 32.sp, FontWeight.Bold, -0.3f) // Wupp
        val headlineSmall = style(24.sp, 32.sp, FontWeight.Normal, 0f)
        val titleLarge = style(WuppTextSize.HeadlineLarge, 27.sp, FontWeight.SemiBold, -0.2f) // Wupp
        val titleMedium = style(WuppTextSize.Title, 22.sp, FontWeight.SemiBold, 0f) // Wupp
        val titleSmall = style(14.sp, 20.sp, FontWeight.Medium, 0.1f)
        val bodyLarge = style(WuppTextSize.Title, 20.5.sp, FontWeight.Normal, 0f) // Wupp
        val bodyMedium = style(WuppTextSize.Body, 19.sp, FontWeight.Normal, 0f) // Wupp
        val bodySmall = style(12.sp, 16.sp, FontWeight.Normal, 0.4f)
        val labelLarge = style(WuppTextSize.Body, 18.sp, FontWeight.SemiBold, 0f) // Wupp
        val labelMedium = style(12.sp, 16.sp, FontWeight.Medium, 0.5f)
        val labelSmall = style(WuppTextSize.Caption, 14.sp, FontWeight.Medium, 0f, tnum = true) // Wupp

        return Typography(
            displayLarge = displayLarge,
            displayMedium = displayMedium,
            displaySmall = displaySmall,
            headlineLarge = headlineLarge,
            headlineMedium = headlineMedium,
            headlineSmall = headlineSmall,
            titleLarge = titleLarge,
            titleMedium = titleMedium,
            titleSmall = titleSmall,
            bodyLarge = bodyLarge,
            bodyMedium = bodyMedium,
            bodySmall = bodySmall,
            labelLarge = labelLarge,
            labelMedium = labelMedium,
            labelSmall = labelSmall,
            // Emphasized: same size and line height; heavier, and display to title-large
            // tracking set to 0 as the Material 3 Expressive tokens do.
            displayLargeEmphasized = displayLarge.emphasized(0f),
            displayMediumEmphasized = displayMedium.emphasized(0f),
            displaySmallEmphasized = displaySmall.emphasized(0f),
            headlineLargeEmphasized = headlineLarge.emphasized(0f),
            headlineMediumEmphasized = headlineMedium.emphasized(0f),
            headlineSmallEmphasized = headlineSmall.emphasized(0f),
            titleLargeEmphasized = titleLarge.emphasized(0f),
            titleMediumEmphasized = titleMedium.emphasized(),
            titleSmallEmphasized = titleSmall.emphasized(),
            bodyLargeEmphasized = bodyLarge.emphasized(),
            bodyMediumEmphasized = bodyMedium.emphasized(),
            bodySmallEmphasized = bodySmall.emphasized(),
            labelLargeEmphasized = labelLarge.emphasized(),
            labelMediumEmphasized = labelMedium.emphasized(),
            labelSmallEmphasized = labelSmall.emphasized()
        )
    }
}
