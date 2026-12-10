package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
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
class ExpressiveGroupChatScreenshotTest(private val theme: WuppThemeMode) {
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

    @Test
    fun groupChatShowsNamesNumbersAndFallbackAvatars() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h540dp-xxhdpi")
        val maya = SenderDisplayInfo("Maya", keyForColor = "15550000101@s.whatsapp.net")
        val unknown = SenderDisplayInfo("+1 555 000 0102", keyForColor = "15550000102@s.whatsapp.net")
        val lee = SenderDisplayInfo("~ Lee", "+1 555 000 0103", "15550000103@s.whatsapp.net")
        val rows = listOf(
            RowSample(maya, "Anyone bringing a camera?", last = false),
            RowSample(maya, "I have room in my bag.", first = false),
            RowSample(null, "Mine is charged!", last = false),
            // A picked message of yours: its outline must show on the bubble.
            RowSample(null, "I'll bring it along.", first = false, selected = true),
            RowSample(unknown, "I'll be there at six."),
            RowSample(lee, "See you by the entrance.", reaction = "👍 2")
        )
        composeRule.setContent {
            WuppTheme(themeMode = theme) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(LocalWaColors.current.chatCanvas)
                        .padding(horizontal = 10.dp, vertical = 16.dp)
                ) {
                    rows.forEachIndexed { index, row ->
                        if (index > 0) Spacer(Modifier.height(if (row.first) 12.dp else 2.dp))
                        MessageBubbleRow(
                            msg = MessageEntity(
                                id = "message-$index",
                                chatJid = "120363000000000000@g.us",
                                senderJid = row.sender?.keyForColor.orEmpty(),
                                isFromMe = row.sender == null,
                                timestamp = 1_765_000_000_000L,
                                body = row.text,
                                deliveryStatus = "READ"
                            ),
                            isGroup = true,
                            showSenderHeader = row.first,
                            isFirstInCluster = row.first,
                            isLastInCluster = row.last,
                            senderDisplay = row.sender,
                            reactionBadgeText = row.reaction,
                            isSelected = row.selected,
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
        composeRule.onNodeWithText("Maya").assertIsDisplayed()
        composeRule.onNodeWithText("+1 555 000 0102").assertIsDisplayed()
        composeRule.onNodeWithText("+1 555 000 0103").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/expressive_group_${theme.name.lowercase()}.png")
    }

    @Test
    fun avatarStaysAtTheBubbleBottomWhenTheReactionChanges() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h540dp-xxhdpi")
        val reaction = mutableStateOf("")
        var bubbleBottom = 0f
        val sender = SenderDisplayInfo("Maya", keyForColor = "15550000101@s.whatsapp.net")
        val message = MessageEntity(
            id = "reaction-layout",
            chatJid = "120363000000000000@g.us",
            senderJid = sender.keyForColor,
            timestamp = 1_765_000_000_000L,
            body = "Anyone bringing a camera?"
        )

        composeRule.setContent {
            WuppTheme(themeMode = theme) {
                MessageBubbleRow(
                    msg = message,
                    isGroup = true,
                    showSenderHeader = true,
                    senderDisplay = sender,
                    reactionBadgeText = reaction.value,
                    onBubbleBoundsChanged = { bubbleBottom = it.bottom },
                    ghostPlayedActive = false,
                    onClickEditBadge = {},
                    onManualSendPlayedReceipt = {},
                    onOpenMedia = {},
                    onLongPress = {}
                )
            }
        }

        fun avatarBottom(): Float = composeRule.onAllNodes(hasClickAction())
            .fetchSemanticsNodes()
            .minBy { it.boundsInRoot.left }.boundsInRoot.bottom

        val originalBottom = avatarBottom()
        assertEquals(bubbleBottom, originalBottom, 0.5f)
        for (badge in listOf("👍 2", "👍 2\n❤️ 4", "")) {
            composeRule.runOnIdle { reaction.value = badge }
            val bottom = avatarBottom()
            assertEquals(bubbleBottom, bottom, 0.5f)
            assertEquals(originalBottom, bottom, 0.5f)
        }
    }

    @Test
    fun groupChatShowsAdminPillBadgeForAdmins() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h360dp-xxhdpi")
        val admin = SenderDisplayInfo("Linus Torvalds", keyForColor = "15550000105@s.whatsapp.net")
        val member = SenderDisplayInfo("Grace Hopper", keyForColor = "15550000106@s.whatsapp.net")
        val rows = listOf(
            RowSample(member, "Can you add him to Phone reports?"),
            RowSample(admin, "Here's the write-up on the new lazy layouts.", isAdmin = true)
        )
        composeRule.setContent {
            WuppTheme(themeMode = theme) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(LocalWaColors.current.chatCanvas)
                        .padding(horizontal = 10.dp, vertical = 16.dp)
                ) {
                    rows.forEachIndexed { index, row ->
                        if (index > 0) Spacer(Modifier.height(12.dp))
                        MessageBubbleRow(
                            msg = MessageEntity(
                                id = "admin-msg-$index",
                                chatJid = "120363000000000000@g.us",
                                senderJid = row.sender?.keyForColor.orEmpty(),
                                isFromMe = false,
                                timestamp = 1_765_000_000_000L,
                                body = row.text,
                                deliveryStatus = "READ"
                            ),
                            isGroup = true,
                            showSenderHeader = true,
                            isFirstInCluster = true,
                            isLastInCluster = true,
                            isSenderAdmin = row.isAdmin,
                            senderDisplay = row.sender,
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
        composeRule.onNodeWithText("Linus Torvalds").assertIsDisplayed()
        composeRule.onNodeWithText("Admin").assertIsDisplayed()
        composeRule.onNodeWithText("Grace Hopper").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/expressive_group_admin_${theme.name.lowercase()}.png")
    }

    private data class RowSample(
        val sender: SenderDisplayInfo?,
        val text: String,
        val first: Boolean = true,
        val last: Boolean = true,
        val reaction: String = "",
        val selected: Boolean = false,
        val isAdmin: Boolean = false
    )
}
