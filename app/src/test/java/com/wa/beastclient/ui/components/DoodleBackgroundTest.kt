package com.wa.beastclient.ui.components

import android.app.Application
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import com.wa.beastclient.ui.theme.colorsForTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DoodleBackgroundTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun builtInDoodleLoadsAndIsVisibleOnNoirGoldMaterialYou() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h860dp-xxhdpi")
        val app = RuntimeEnvironment.getApplication()
        var doodleArgb = 0
        var canvasArgb = 0

        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.NOIR_GOLD) {
                val colors = LocalWaColors.current
                doodleArgb = colors.doodleColor.toArgb()
                canvasArgb = colors.chatCanvas.toArgb()
                DoodleBackground(
                    showDoodleOverride = true,
                    modifier = Modifier.fillMaxSize()
                ) {}
            }
        }

        val loaded = ChatDoodleImage.load(app, doodleArgb)
        assertTrue("Expected chat_doodle.png to load as DoodleTile.Image, got $loaded", loaded is DoodleTile.Image)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            ChatDoodleImage.current(doodleArgb) is DoodleTile.Image
        }
        composeRule.waitForIdle()

        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/doodle_background_noir_gold.png")

        val bmp = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val baseR = AndroidColor.red(canvasArgb)
        val baseG = AndroidColor.green(canvasArgb)
        val baseB = AndroidColor.blue(canvasArgb)

        var totalSampled = 0
        var exactCanvasPixels = 0
        var visibleStrokePixels = 0
        var maxChannelDelta = 0
        val step = 2
        for (y in 0 until bmp.height step step) {
            for (x in 0 until bmp.width step step) {
                totalSampled++
                val px = bmp.getPixel(x, y)
                val delta = max(
                    max(abs(AndroidColor.red(px) - baseR), abs(AndroidColor.green(px) - baseG)),
                    abs(AndroidColor.blue(px) - baseB)
                )
                if (delta == 0) exactCanvasPixels++
                if (delta > maxChannelDelta) maxChannelDelta = delta
                if (delta >= 12) visibleStrokePixels++
            }
        }

        val exactFraction = exactCanvasPixels.toFloat() / totalSampled.toFloat()
        assertTrue(
            "Expected clean canvas background with no JPEG haze (exactFraction=$exactFraction)",
            exactFraction >= 0.50f
        )
        assertTrue(
            "Expected visible pattern strokes above NOIR_GOLD canvas (maxChannelDelta=$maxChannelDelta, visibleStrokePixels=$visibleStrokePixels)",
            maxChannelDelta >= 16 && visibleStrokePixels > 500
        )
    }

    @Test
    fun builtInDoodlePreservesPureBlackAndVisibleStrokesOnAmoled() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h860dp-xxhdpi")
        val app = RuntimeEnvironment.getApplication()
        val amoledColors = colorsForTheme(WuppThemeMode.AMOLED)
        val doodleArgb = amoledColors.doodleColor.toArgb()

        val loaded = ChatDoodleImage.load(app, doodleArgb)
        assertTrue("Expected chat_doodle.png to load as DoodleTile.Image, got $loaded", loaded is DoodleTile.Image)

        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.AMOLED) {
                DoodleBackground(
                    showDoodleOverride = true,
                    modifier = Modifier.fillMaxSize()
                ) {}
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            ChatDoodleImage.current(doodleArgb) is DoodleTile.Image
        }
        composeRule.waitForIdle()

        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/doodle_background_amoled.png")

        val bmp = composeRule.onRoot().captureToImage().asAndroidBitmap()
        var totalSampled = 0
        var pureBlackPixels = 0
        var visibleStrokePixels = 0
        val step = 2
        for (y in 0 until bmp.height step step) {
            for (x in 0 until bmp.width step step) {
                totalSampled++
                val px = bmp.getPixel(x, y)
                val lum = max(max(AndroidColor.red(px), AndroidColor.green(px)), AndroidColor.blue(px))
                if (lum == 0) pureBlackPixels++
                if (lum >= 14) visibleStrokePixels++
            }
        }
        val pureBlackFraction = pureBlackPixels.toFloat() / totalSampled.toFloat()
        assertTrue(
            "Expected majority of AMOLED background to stay pure black (pureBlackFraction=$pureBlackFraction)",
            pureBlackFraction >= 0.50f
        )
        assertTrue(
            "Expected visible doodle strokes on AMOLED (visibleStrokePixels=$visibleStrokePixels)",
            visibleStrokePixels > 500
        )
    }

    @Test
    fun builtInDoodleRendersCleanlyOnLightTheme() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h860dp-xxhdpi")
        val app = RuntimeEnvironment.getApplication()
        val lightColors = colorsForTheme(WuppThemeMode.LIGHT)
        val doodleArgb = lightColors.doodleColor.toArgb()

        val loaded = ChatDoodleImage.load(app, doodleArgb)
        assertTrue("Expected chat_doodle.png to load as DoodleTile.Image, got $loaded", loaded is DoodleTile.Image)

        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.LIGHT) {
                DoodleBackground(
                    showDoodleOverride = true,
                    modifier = Modifier.fillMaxSize()
                ) {}
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            ChatDoodleImage.current(doodleArgb) is DoodleTile.Image
        }
        composeRule.waitForIdle()

        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/doodle_background_light.png")
    }
}
