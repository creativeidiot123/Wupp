package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A group conversation with bright per-sender bubbles, in a light, a dark and a coloured theme.
 * Screenshots go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class GroupBubblesScreenshotTest(private val theme: WuppThemeMode) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "theme={0}")
        fun params(): List<Array<Any>> = listOf(
            arrayOf<Any>(WuppThemeMode.LIGHT),
            arrayOf<Any>(WuppThemeMode.AMOLED),
            arrayOf<Any>(WuppThemeMode.SAKURA)
        )
    }

    private val group = "120363000000000000@g.us"

    private fun m(id: String, from: String, name: String, body: String, me: Boolean = false, status: String = "READ") =
        MessageEntity(
            id = id, chatJid = group, senderJid = from, senderName = name, isFromMe = me,
            timestamp = 1_765_000_000_000L, body = body, deliveryStatus = status
        )

    @Test
    fun groupConversation() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h891dp-xxhdpi")
        // (message, first in run, last in run)
        val rows = listOf(
            Triple(m("1", "111@s.whatsapp.net", "James", "For sure! Who was the artist we listened to in the taxi?"), true, true),
            Triple(m("2", "me", "", "Odette! One of my faves", me = true), true, false),
            Triple(m("3", "me", "", "Who's got that group photo?", me = true), false, true),
            Triple(m("4", "222@s.whatsapp.net", "Aisha", "Hang tight! I'm making a shared album now for everything"), true, true),
            Triple(m("5", "333@s.whatsapp.net", "Josefina", "Oh I've got some keepers"), true, true),
            Triple(m("6", "444@s.whatsapp.net", "Elle", "Post them up!"), true, false),
            Triple(m("7", "444@s.whatsapp.net", "Elle", "I got some nice shots too, check https://example.com"), false, true),
            Triple(m("8", "me", "", "Sending mine tonight", me = true, status = "DELIVERED"), true, true)
        )
        composeRule.setContent {
            WuppTheme(themeMode = theme, assetManager = LocalContext.current.assets) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(LocalWaColors.current.chatCanvas)
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                ) {
                    rows.forEach { (msg, first, last) ->
                        Spacer(Modifier.height(if (first) 10.dp else 2.dp))
                        MessageBubbleRow(
                            msg = msg,
                            isGroup = true,
                            showTail = first,
                            showSenderHeader = first,
                            isFirstInCluster = first,
                            isLastInCluster = last,
                            reactionBadgeText = if (msg.id == "4") "❤️ 2" else "",
                            // A picked message of yours: its outline must show on the bright bubble.
                            isSelected = msg.id == "3",
                            ghostPlayedActive = false,
                            onClickEditBadge = {},
                            onManualSendPlayedReceipt = {},
                            onOpenMedia = {},
                            onLongPress = {}
                        )
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/group_bubbles_${theme.name.lowercase()}.png")
    }
}
