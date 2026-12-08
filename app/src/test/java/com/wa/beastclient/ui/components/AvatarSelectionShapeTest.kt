package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AvatarSelectionShapeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun unselectedAvatarIsAPlainCircleAndSelectedOneMorphs() {
        var selected by mutableStateOf(false)
        var shape: Shape? = null
        composeRule.setContent { shape = rememberAvatarSelectionMorphShape(selected) }

        composeRule.runOnIdle { assertSame(CircleShape, shape) }

        selected = true
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertNotSame(CircleShape, shape) }

        // Back to unselected: once the animation settles it's the plain circle again.
        selected = false
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertSame(CircleShape, shape) }
    }
}
