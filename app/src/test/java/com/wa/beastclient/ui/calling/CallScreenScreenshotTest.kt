package com.wa.beastclient.ui.calling

import android.app.Application
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.calling.CallAudioRoute
import com.wa.beastclient.core.calling.CallDirection
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallUiState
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
 * The in-call screen (not locked): ringing, calling, connected voice, video before and after the
 * other side's picture arrives, and a failed call. In a light and a dark theme.
 * Screenshots go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CallScreenScreenshotTest(private val theme: WuppThemeMode) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "theme={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(WuppThemeMode.LIGHT), arrayOf<Any>(WuppThemeMode.AMOLED))
    }

    private fun render(name: String, state: CallUiState, qualifiers: String = "en-w411dp-h891dp-xxhdpi") {
        RuntimeEnvironment.setQualifiers(qualifiers)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            WuppTheme(themeMode = theme, assetManager = LocalContext.current.assets) {
                CallScreenContent(
                    state = state,
                    isInPip = false,
                    onMinimize = {},
                    onAnswer = {},
                    onDeclineOrEnd = {},
                    onToggleMute = {},
                    onToggleRecording = {},
                    onToggleCamera = {},
                    onFlipCamera = {},
                    onSelectAudioRoute = {},
                    onPlayAudioEmoji = {},
                    onStopAudioEmoji = {},
                    onOpenOfficialWa = {},
                    onDismissFailed = {},
                    onAcceptVideoUpgrade = {},
                    onDeclineVideoUpgrade = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1_200)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/call_${name}_${theme.storageKey}.png")
    }

    private val base = CallUiState(
        callId = "c1",
        peerJid = "15550100@s.whatsapp.net",
        peerPhoneDigits = "15550100",
        peerName = "Alex Rivera",
        direction = CallDirection.OUTGOING,
        canAnswerInApp = true
    )

    @Test
    fun incoming() = render(
        "incoming",
        base.copy(phase = CallPhase.INCOMING_RINGING, direction = CallDirection.INCOMING, statusText = "Incoming voice call…")
    )

    @Test
    fun dialing() = render("dialing", base.copy(phase = CallPhase.DIALING, statusText = "Ringing…"))

    @Test
    fun activeVoice() = render(
        "active_voice",
        base.copy(
            phase = CallPhase.ACTIVE,
            peerAccepted = true,
            statusText = "04:27",
            durationSec = 267,
            isMuted = true,
            audioRoute = CallAudioRoute.SPEAKER
        )
    )

    @Test
    fun videoCalling() = render(
        "video_calling",
        base.copy(phase = CallPhase.DIALING, isVideo = true, startedAsVideo = true, statusText = "Video calling…")
    )

    @Test
    fun videoActive() = render(
        "video_active",
        base.copy(
            phase = CallPhase.ACTIVE,
            isVideo = true,
            startedAsVideo = true,
            peerAccepted = true,
            hasRemoteVideo = true,
            statusText = "12:05",
            durationSec = 725,
            isRecording = true,
            recordingDurationSec = 41
        )
    )

    @Test
    fun failed() = render("failed", base.copy(phase = CallPhase.FAILED, errorReason = "Contact is busy"))

    @Test
    fun activeVoiceLandscape() = render(
        "active_voice_landscape",
        base.copy(phase = CallPhase.ACTIVE, peerAccepted = true, statusText = "04:27", durationSec = 267),
        qualifiers = "en-w891dp-h411dp-land-xxhdpi"
    )

    @Test
    fun incomingLandscape() = render(
        "incoming_landscape",
        base.copy(phase = CallPhase.INCOMING_RINGING, direction = CallDirection.INCOMING, statusText = "Incoming voice call…"),
        qualifiers = "en-w891dp-h411dp-land-xxhdpi"
    )
}
