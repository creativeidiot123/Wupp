package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PinnedMessageBannerScreenshotTest(private val theme: WuppThemeMode) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "theme={0}")
        fun params(): List<Array<Any>> = listOf(
            arrayOf<Any>(WuppThemeMode.LIGHT),
            arrayOf<Any>(WuppThemeMode.AMOLED),
            arrayOf<Any>(WuppThemeMode.NOIR_GOLD)
        )
    }

    private fun samplePins(): List<MessageEntity> = listOf(
        MessageEntity(
            id = "pin-1",
            chatJid = "120363000000000000@g.us",
            senderJid = "15550000101@s.whatsapp.net",
            senderName = "Linus Torvalds",
            timestamp = 1_765_000_000_000L,
            body = "Release checklist is frozen for Friday."
        ),
        MessageEntity(
            id = "pin-2",
            chatJid = "120363000000000000@g.us",
            senderJid = "15550000102@s.whatsapp.net",
            senderName = "Ada Lovelace",
            timestamp = 1_765_000_060_000L,
            body = "Design tokens updated to M3 Expressive."
        ),
        MessageEntity(
            id = "pin-3",
            chatJid = "120363000000000000@g.us",
            senderJid = "15550000103@s.whatsapp.net",
            senderName = "Alan Turing",
            timestamp = 1_765_000_120_000L,
            body = "Weekly office hours start at 4 PM UTC."
        ),
        MessageEntity(
            id = "pin-4",
            chatJid = "120363000000000000@g.us",
            senderJid = "15550000104@s.whatsapp.net",
            senderName = "Grace Hopper",
            timestamp = 1_765_000_180_000L,
            body = "Read the rules before posting your first build."
        ),
        MessageEntity(
            id = "pin-5",
            chatJid = "120363000000000000@g.us",
            senderJid = "15550000105@s.whatsapp.net",
            senderName = "Hedy Lamarr",
            timestamp = 1_765_000_240_000L,
            body = "Share screenshots in the showcase thread."
        )
    )

    @Test
    fun floatingPinnedPillMatchesMaterialExpressiveLayout() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h320dp-xxhdpi")
        val pins = samplePins()
        var clickedMessageId: String? = null
        var dismissed = false
        var showedAll = false

        composeRule.setContent {
            WuppTheme(themeMode = theme) {
                var activeIndex by remember { mutableIntStateOf(3) }
                val scheme = MaterialTheme.colorScheme
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scheme.surfaceContainer)
                ) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(topStart = WuppRadius.Sheet, topEnd = WuppRadius.Sheet))
                            .background(scheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 56.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(scheme.tertiaryContainer)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = "The springs feel great on the FAB menu.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = scheme.onTertiaryContainer
                                )
                            }
                        }

                        PinnedMessageBanner(
                            pinnedMessages = pins,
                            activeIndex = activeIndex,
                            onActiveIndexChange = { activeIndex = it },
                            onMessageClick = { clickedMessageId = it.id },
                            onDismissClick = { dismissed = true },
                            onShowAllClick = { showedAll = true }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Pinned · 4 of 5").assertIsDisplayed()
        composeRule.onNodeWithText("Grace Hopper: Read the rules before posting your first build.")
            .assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/pinned_message_banner_${theme.name.lowercase()}.png"
        )

        // Tapping jumps to current message and advances to 5 of 5
        composeRule.onNodeWithText("Pinned · 4 of 5").performClick()
        composeRule.waitForIdle()
        assertEquals("pin-4", clickedMessageId)
        composeRule.onNodeWithText("Pinned · 5 of 5").assertIsDisplayed()

        // Tapping dismiss and show-all triggers their respective callbacks
        composeRule.onNodeWithContentDescription("Dismiss pinned message").performClick()
        assertTrue(dismissed)
        composeRule.onNodeWithContentDescription("Show all pinned messages").performClick()
        assertTrue(showedAll)
    }

    @Test
    fun singlePinnedMessageShowsSimpleHeader() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h160dp-xxhdpi")
        val singlePin = listOf(samplePins()[3])

        composeRule.setContent {
            WuppTheme(themeMode = theme) {
                var activeIndex by remember { mutableStateOf(0) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    PinnedMessageBanner(
                        pinnedMessages = singlePin,
                        activeIndex = activeIndex,
                        onActiveIndexChange = { activeIndex = it },
                        onMessageClick = {},
                        onDismissClick = {},
                        onShowAllClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Pinned").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            "build/outputs/roborazzi/pinned_message_single_${theme.name.lowercase()}.png"
        )
    }
}
