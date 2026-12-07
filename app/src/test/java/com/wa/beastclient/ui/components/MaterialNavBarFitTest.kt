package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Material floating nav bar in every app language on a 360 dp phone: every tab stays on
 * screen and the selected tab's label shows in full inside its pill.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class MaterialNavBarFitTest(
    private val locale: String,
    private val sevenTabs: Boolean,
    private val largeFont: Boolean
) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_seven={1}_largeFont={2}")
        fun params(): List<Array<Any>> = listOf("en", "ar", "es", "fr", "it", "tr").flatMap { lang ->
            listOf(
                arrayOf<Any>(lang, false, false),
                arrayOf<Any>(lang, true, false),
                arrayOf<Any>(lang, false, true)
            )
        }
    }

    @Test
    fun everyTabFitsAndTheSelectedLabelShows() {
        RuntimeEnvironment.setQualifiers("$locale-w360dp-h160dp-xxhdpi")
        if (largeFont) RuntimeEnvironment.setFontScale(1.3f)
        val labels = mutableListOf<String>()
        var selectedLabel = ""
        composeRule.setContent {
            WuppTheme(
                themeMode = WuppThemeMode.LIGHT,
                assetManager = androidx.compose.ui.platform.LocalContext.current.assets
            ) {
                val tabLabels = listOf(
                    stringResource(R.string.nav_chats),
                    stringResource(R.string.nav_groups),
                    stringResource(R.string.nav_updates),
                    stringResource(R.string.nav_channels),
                    stringResource(R.string.nav_communities),
                    stringResource(R.string.nav_calls),
                    stringResource(R.string.nav_you)
                )
                labels.clear()
                labels += if (sevenTabs) tabLabels else tabLabels.filterIndexed { i, _ -> i != 1 && i != 3 }
                selectedLabel = tabLabels[2]
                Box(Modifier.fillMaxWidth()) {
                    WuppGlassNavBar(
                        currentTab = 1,
                        unreadChatsCount = 12,
                        onSelectTab = {},
                        separateGroupsAndChats = sevenTabs,
                        separateChannelsTab = sevenTabs,
                        unreadGroupsCount = 3,
                        chatsLabel = tabLabels[0],
                        groupsLabel = tabLabels[1],
                        updatesLabel = tabLabels[2],
                        channelsLabel = tabLabels[3],
                        communitiesLabel = tabLabels[4],
                        callsLabel = tabLabels[5],
                        youLabel = tabLabels[6]
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().getBoundsInRoot()
        for (label in labels) {
            val tab = composeRule.onNodeWithContentDescription(label).getBoundsInRoot()
            assertTrue("$locale '$label' runs off screen: $tab in $root", tab.left >= root.left - 0.5.dp && tab.right <= root.right + 0.5.dp)
        }
        val tab = composeRule.onNodeWithContentDescription(selectedLabel).getBoundsInRoot()
        val text = composeRule.onNodeWithText(selectedLabel, useUnmergedTree = true).getBoundsInRoot()
        assertTrue("$locale selected label outside its pill: tab=$tab text=$text", text.left >= tab.left && text.right <= tab.right)
    }
}
