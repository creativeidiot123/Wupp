package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.ui.components.FilterBarEditorDialog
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
 * The filter row above the chat list and its editor, light and dark.
 * Screenshots go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class HomeFilterBarScreenshotTest(private val dark: Boolean) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    private val mode get() = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT
    private val suffix get() = if (dark) "dark" else "light"

    private fun segments(checkedKey: String?) = listOf(
        HomeFilterSegment("filter_GROUPS", "Groups", checkedKey == "filter_GROUPS", {}, hasNew = true),
        HomeFilterSegment("filter_PEOPLE", "People", checkedKey == "filter_PEOPLE", {}, hasNew = true),
        HomeFilterSegment("chat_list_fam", "Family", checkedKey == "chat_list_fam", {}),
        HomeFilterSegment("chat_list_work", "Work", checkedKey == "chat_list_work", {})
    )

    @Test
    fun filterBar() {
        RuntimeEnvironment.setQualifiers("en-w400dp-h260dp-xxhdpi")
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = androidx.compose.ui.platform.LocalContext.current.assets) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column {
                        HomeFilterBar(segments(null), reducedMotion = true, onEditFilters = {})
                        HomeFilterBar(segments("filter_PEOPLE"), reducedMotion = true, onEditFilters = {})
                        HomeFilterBar(segments("chat_list_fam"), reducedMotion = true, onEditFilters = {})
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/home_filter_bar_$suffix.png")
    }

    @Test
    fun editor() {
        RuntimeEnvironment.setQualifiers("en-w400dp-h860dp-xxhdpi")
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = androidx.compose.ui.platform.LocalContext.current.assets) {
                Box(Modifier.fillMaxWidth().background(LocalWaColors.current.appSurface)) {
                    FilterBarEditorDialog(
                        chatLists = listOf(ChatList("fam", "Family", emptyList()), ChatList("work", "Work", emptyList())),
                        groupFilterMode = null,
                        hasLockedChats = true,
                        onNewList = {},
                        onEditList = {},
                        onDeleteList = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/home_filter_editor_$suffix.png")
    }
}
