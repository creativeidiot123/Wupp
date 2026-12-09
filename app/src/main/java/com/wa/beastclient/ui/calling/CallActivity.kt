package com.wa.beastclient.ui.calling

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import com.wa.beastclient.ui.haptics.Button
import androidx.compose.material3.DropdownMenu
import com.wa.beastclient.ui.haptics.DropdownMenuItem
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.haptics.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import com.wa.beastclient.ui.haptics.Surface
import com.wa.beastclient.ui.haptics.TextButton
import androidx.compose.material3.toShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.wa.beastclient.core.calling.CALL_AUDIO_EMOJIS
import com.wa.beastclient.core.calling.CallAudioEmoji
import com.wa.beastclient.core.calling.CallAudioRoute
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.CallUiState
import com.wa.beastclient.core.calling.GroupVideoTile
import com.wa.beastclient.core.calling.groupVideoTileRows
import com.wa.beastclient.core.calling.findCallAudioEmoji
import com.wa.beastclient.core.calling.shouldShowCallAudioEmojiControls
import com.wa.beastclient.core.calling.computeSmartVideoDisplayScale
import com.wa.beastclient.core.calling.resolveEffectiveRemoteDisplayRotation
import com.wa.beastclient.core.calling.previewBufferSizeForCapture
import com.wa.beastclient.core.calling.shouldShowLocalPreviewAsPip
import com.wa.beastclient.domain.stealth.CallPipTapAction
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

/**
 * Full-screen native Voice & Video call interface backed by `whatsapp-rust` VoIP pipelines.
 * Supports lockscreen wake-up, minimize-to-banner for voice calls, and Android PiP for video calls.
 */
open class CallActivity : ComponentActivity() {

    /** Settings files go through the app, which keeps extra-account processes from clobbering them. */
    override fun getSharedPreferences(name: String?, mode: Int): android.content.SharedPreferences =
        applicationContext.getSharedPreferences(name, mode)

    private var inPipModeState by mutableStateOf(false)

    /** True while the phone is locked: an incoming call then shows the lock-screen layout. */
    private var keyguardLockedState by mutableStateOf(false)

    private fun refreshKeyguardState() {
        val km = getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        keyguardLockedState = km?.isKeyguardLocked == true
    }

    /**
     * "Message" on the locked ringing screen: unlock, then decline and open the chat. If the
     * unlock is cancelled, the call keeps ringing on screen (only the ringtone stops).
     */
    private fun declineAndOpenChat(chatJid: String) {
        CallStateManager.silenceIncomingRing()
        val openChat = {
            CallStateManager.declineOrEndCall()
            if (chatJid.isNotBlank()) {
                startActivity(
                    android.content.Intent(this, com.wa.beastclient.domain.accounts.ProcessSlot.mainActivityClass()).apply {
                        flags = android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        putExtra("open_chat_jid", chatJid)
                    }
                )
            }
        }
        val km = getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        if (km == null || !km.isKeyguardLocked) {
            openChat()
            return
        }
        km.requestDismissKeyguard(this, object : android.app.KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                openChat()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        com.wa.beastclient.domain.stealth.StealthMatrixManager.refreshAppearance(this)
        refreshKeyguardState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        refreshKeyguardState()
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        CallStateManager.init(this)
        refreshKeyguardState()

        setContent {
            val stealth by StealthMatrixManager.config.collectAsStateWithLifecycle()
            val callState by CallStateManager.uiState.collectAsStateWithLifecycle()
            var pendingAnswerAudioOnly by rememberSaveable(callState.callId) { mutableStateOf<Boolean?>(null) }
            var pendingUpgradeToVideo by rememberSaveable(callState.callId) { mutableStateOf(false) }
            var pendingEnableCamera by rememberSaveable(callState.callId) { mutableStateOf(false) }

            val callPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val camGranted = grants[Manifest.permission.CAMERA] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                val audioOnly = pendingAnswerAudioOnly
                val wantUpgrade = pendingUpgradeToVideo
                val wantEnableCam = pendingEnableCamera
                pendingAnswerAudioOnly = null
                pendingUpgradeToVideo = false
                pendingEnableCamera = false
                when {
                    micGranted && audioOnly != null -> {
                        CallStateManager.answerIncomingCall(audioOnly = audioOnly || !camGranted)
                    }
                    camGranted && wantUpgrade -> {
                        CallStateManager.upgradeToVideo()
                    }
                    camGranted && wantEnableCam -> {
                        CallStateManager.toggleCamera()
                    }
                    micGranted || camGranted -> {
                        CallStateManager.onMediaPermissionsGranted()
                    }
                }
            }

            fun requestPermsAndAnswer(audioOnly: Boolean, needsCamera: Boolean) {
                val needed = mutableListOf<String>()
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(Manifest.permission.RECORD_AUDIO)
                }
                if (needsCamera && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(Manifest.permission.CAMERA)
                }
                if (needed.isEmpty()) {
                    CallStateManager.answerIncomingCall(audioOnly)
                } else {
                    pendingAnswerAudioOnly = audioOnly
                    pendingUpgradeToVideo = false
                    pendingEnableCamera = false
                    callPermissionLauncher.launch(needed.toTypedArray())
                }
            }

            fun requestCameraThenUpgrade() {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    CallStateManager.upgradeToVideo()
                } else {
                    pendingAnswerAudioOnly = null
                    pendingUpgradeToVideo = true
                    pendingEnableCamera = false
                    callPermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                }
            }

            fun requestCameraThenEnable() {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    CallStateManager.toggleCamera()
                } else {
                    pendingAnswerAudioOnly = null
                    pendingUpgradeToVideo = false
                    pendingEnableCamera = true
                    callPermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                }
            }

            LaunchedEffect(callState.phase, callState.isVideo) {
                if (callState.phase == CallPhase.IDLE) {
                    finish()
                    return@LaunchedEffect
                }
                if (callState.phase == CallPhase.DIALING ||
                    callState.phase == CallPhase.CONNECTING ||
                    callState.phase == CallPhase.ACTIVE
                ) {
                    val needed = mutableListOf<String>()
                    if (ContextCompat.checkSelfPermission(this@CallActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        needed.add(Manifest.permission.RECORD_AUDIO)
                    }
                    if (callState.isVideo && !callState.isCameraOff &&
                        ContextCompat.checkSelfPermission(this@CallActivity, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                    ) {
                        needed.add(Manifest.permission.CAMERA)
                    }
                    if (needed.isNotEmpty()) {
                        pendingAnswerAudioOnly = null
                        pendingUpgradeToVideo = false
                        pendingEnableCamera = false
                        callPermissionLauncher.launch(needed.toTypedArray())
                    }
                }
            }

            BackHandler {
                when (callState.phase) {
                    CallPhase.FAILED -> CallStateManager.dismissFailedScreen()
                    CallPhase.INCOMING_RINGING -> finish()
                    else -> finish()
                }
            }

            WuppTheme(
                themeMode = stealth.themeMode,
                accentColor = stealth.accentColor,
                pureBlackOled = stealth.pureBlackOled,
                dynamicColors = stealth.dynamicMaterialYou,
                useSystemFont = stealth.useSystemFont,
                fontStyle = stealth.fontStyle,
                customFontPath = stealth.customFontPath,
                bubbleCornerRadiusDp = stealth.bubbleCornerRadiusDp,
                customOutgoingBubbleArgb = stealth.customOutgoingBubbleArgb,
                customIncomingBubbleArgb = stealth.customIncomingBubbleArgb,
                showSecondsInTimestamps = stealth.showSecondsInTimestamps,
                use24HourFormat = StealthMatrixManager.is24HourEnabled(this, stealth.clockFormat),
                chatFontScale = stealth.chatFontScale,
                classicUi = stealth.classicFlatLook,
                smoothMode = com.wa.beastclient.core.perf.DevicePerformance.smoothModeActive(this, stealth.smoothMode),
                iconPack = stealth.iconPack,
                tickStyle = stealth.tickStyle,
                bubbleStyle = stealth.bubbleStyle,
                tapHaptics = stealth.tapHaptics,
                assetManager = assets
            ) {
                if (callState.phase == CallPhase.INCOMING_RINGING && keyguardLockedState && !inPipModeState) {
                    LockScreenIncomingCall(
                        state = callState,
                        onAnswer = { audioOnly -> requestPermsAndAnswer(audioOnly, callState.isVideo && !audioOnly) },
                        onDecline = { CallStateManager.declineOrEndCall() },
                        onOpenOfficialWa = { CallStateManager.openOfficialWhatsAppFallback() },
                        onMessage = { declineAndOpenChat(callState.peerJid) }
                    )
                    return@WuppTheme
                }
                CallScreenContent(
                    state = callState,
                    isInPip = inPipModeState,
                    pipTapAction = stealth.callPipTapAction,
                    onTogglePipTapAction = {
                        val next = if (stealth.callPipTapAction == CallPipTapAction.SWAP_LAYOUT) {
                            CallPipTapAction.FLIP_CAMERA
                        } else {
                            CallPipTapAction.SWAP_LAYOUT
                        }
                        StealthMatrixManager.updateConfig { it.copy(callPipTapAction = next) }
                    },
                    onMinimize = { finish() },
                    onAnswer = { audioOnly -> requestPermsAndAnswer(audioOnly, callState.isVideo && !audioOnly) },
                    onDeclineOrEnd = { CallStateManager.declineOrEndCall() },
                    onToggleMute = { CallStateManager.toggleMute() },
                    onToggleRecording = { CallStateManager.toggleCallRecording() },
                    onToggleCamera = {
                        when {
                            !callState.isVideo -> requestCameraThenUpgrade()
                            callState.isCameraOff -> requestCameraThenEnable()
                            else -> CallStateManager.toggleCamera()
                        }
                    },
                    onFlipCamera = { CallStateManager.flipCamera() },
                    onSelectAudioRoute = { route -> CallStateManager.setAudioRoute(route) },
                    onPlayAudioEmoji = { emojiId -> CallStateManager.playAudioEmoji(emojiId) },
                    onStopAudioEmoji = { CallStateManager.stopAudioEmoji() },
                    onOpenOfficialWa = { CallStateManager.openOfficialWhatsAppFallback() },
                    onDismissFailed = { CallStateManager.dismissFailedScreen() },
                    onAcceptVideoUpgrade = { requestCameraThenUpgrade() },
                    onDeclineVideoUpgrade = { CallStateManager.declineVideoUpgrade() },
                    onSilenceRing = { CallStateManager.silenceIncomingRing() }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = CallStateManager.uiState.value
        if (state.phase == CallPhase.ACTIVE && state.isVideo) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(9, 16))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipModeState = isInPictureInPictureMode
    }

    /** Like the phone app: a volume key silences a ringing call without declining it (#421). */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val isVolumeKey = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_MUTE
        val state = CallStateManager.uiState.value
        if (isVolumeKey && state.phase == CallPhase.INCOMING_RINGING && !state.ringSilenced) {
            CallStateManager.silenceIncomingRing()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
internal fun CallScreenContent(
    state: CallUiState,
    isInPip: Boolean,
    pipTapAction: CallPipTapAction = CallPipTapAction.SWAP_LAYOUT,
    onTogglePipTapAction: () -> Unit = {},
    onMinimize: () -> Unit,
    onAnswer: (audioOnly: Boolean) -> Unit,
    onDeclineOrEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleRecording: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onSelectAudioRoute: (CallAudioRoute) -> Unit,
    onPlayAudioEmoji: (String) -> Unit,
    onStopAudioEmoji: () -> Unit,
    onOpenOfficialWa: () -> Unit,
    onDismissFailed: () -> Unit,
    onAcceptVideoUpgrade: () -> Unit,
    onDeclineVideoUpgrade: () -> Unit,
    onSilenceRing: () -> Unit = {}
) {
    // A group video call shows one tile per person sending video instead of one big picture.
    val groupTiles = if (state.isGroup) state.groupVideoTiles else emptyList()
    val showGroupGrid = groupTiles.isNotEmpty()
    val showVideoFeed = state.isVideo && (
        state.phase == CallPhase.ACTIVE ||
            state.phase == CallPhase.CONNECTING ||
            state.phase == CallPhase.DIALING
        ) && (!state.isCameraOff || state.hasRemoteVideo || showGroupGrid)
    var showChrome by remember { mutableStateOf(true) }
    var showRouteMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showAudioEmojiTray by rememberSaveable(state.callId) { mutableStateOf(false) }
    val showAudioEmojiControls = shouldShowCallAudioEmojiControls(state.phase, state.peerAccepted)
    LaunchedEffect(showAudioEmojiControls) {
        if (!showAudioEmojiControls) {
            showAudioEmojiTray = false
        }
    }
    var isLayoutSwapped by rememberSaveable(state.callId) { mutableStateOf(false) }
    var manualRemoteRotationOffset by rememberSaveable(state.callId) { mutableIntStateOf(0) }
    var isRemoteVideoFitMode by rememberSaveable(state.callId) { mutableStateOf(false) }

    val canSwapViews = showVideoFeed && !state.isCameraOff && state.hasRemoteVideo && !showGroupGrid
    val effectiveSwapped = isLayoutSwapped && canSwapViews
    val showLocalAsPip = shouldShowLocalPreviewAsPip(
        hasRemoteVideo = state.hasRemoteVideo || showGroupGrid,
        effectiveSwapped = effectiveSwapped
    )

    DisposableEffect(Unit) {
        onDispose {
            CallStateManager.attachRemoteVideoSurface(null)
            CallStateManager.attachLocalVideoSurface(null)
        }
    }

    var rootSizePx by remember { mutableStateOf(IntSize.Zero) }

    val voicePalette = voiceCallPalette()
    val videoPalette = videoCallPalette()
    val palette = if (showVideoFeed) videoPalette else voicePalette

    CallSystemBarIcons(lightBackground = !palette.onDark)
    // Landscape or a very short window: smaller photo, no button labels, smaller ringing buttons.
    val shortScreen = rootSizePx.height > 0 &&
        with(LocalDensity.current) { rootSizePx.height.toDp() } < CallShortScreenHeight

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootSizePx = it }
            .background(if (showVideoFeed) Color.Black else MaterialTheme.colorScheme.surface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showVideoFeed && !isInPip) {
                    showChrome = !showChrome
                }
            }
    ) {
        if (showVideoFeed) {
            val effectiveRemoteDeg = resolveEffectiveRemoteDisplayRotation(
                videoWidth = state.remoteVideoWidth,
                videoHeight = state.remoteVideoHeight,
                wireOrientationDegrees = state.remoteOrientationDegrees,
                codecRotationDegrees = state.remoteCodecRotationDegrees,
                manualOffsetDegrees = manualRemoteRotationOffset
            )
            val remoteCwDegState by rememberUpdatedState(effectiveRemoteDeg)
            val remoteWState by rememberUpdatedState(state.remoteVideoWidth)
            val remoteHState by rememberUpdatedState(state.remoteVideoHeight)
            val remoteFillCropState by rememberUpdatedState(if (effectiveSwapped) true else !isRemoteVideoFitMode)
            val remoteMaxCropState by rememberUpdatedState(if (effectiveSwapped) 0.99f else 0.28f)
            val localWState by rememberUpdatedState(state.localVideoWidth)
            val localHState by rememberUpdatedState(state.localVideoHeight)
            val localMaxCropState by rememberUpdatedState(if (showLocalAsPip) 0.99f else 0.35f)

            val density = LocalDensity.current
            val pipWidthDp = 108.dp
            val pipHeightDp = 162.dp
            val pipWidthPx = with(density) { pipWidthDp.toPx() }
            val pipHeightPx = with(density) { pipHeightDp.toPx() }
            val marginSidePx = with(density) { 16.dp.toPx() }
            val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            val marginTopPx = statusTopPx + with(density) { (if (showChrome) 74.dp else 16.dp).toPx() }
            val marginBottomPx = navBottomPx + with(density) { (if (showChrome) 118.dp else 20.dp).toPx() }

            var pipCorner by rememberSaveable(state.callId) { mutableStateOf(CallPipCorner.TOP_END) }
            var isDraggingPip by remember { mutableStateOf(false) }
            var hasInitializedPipPos by remember(state.callId) { mutableStateOf(false) }
            val pipOffsetX = remember(state.callId) { Animatable(0f) }
            val pipOffsetY = remember(state.callId) { Animatable(0f) }
            val pipScope = rememberCoroutineScope()
            val pipDragScale by animateFloatAsState(
                targetValue = if (isDraggingPip) 1.04f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "pip_drag_scale"
            )

            val latestRootSize by rememberUpdatedState(rootSizePx)
            val latestMarginTopPx by rememberUpdatedState(marginTopPx)
            val latestMarginBottomPx by rememberUpdatedState(marginBottomPx)
            val latestPipWidthPx by rememberUpdatedState(pipWidthPx)
            val latestPipHeightPx by rememberUpdatedState(pipHeightPx)
            val latestMarginSidePx by rememberUpdatedState(marginSidePx)

            LaunchedEffect(rootSizePx, pipCorner, marginTopPx, marginBottomPx) {
                if (rootSizePx.width <= 0 || rootSizePx.height <= 0 || isDraggingPip) return@LaunchedEffect
                val (targetX, targetY) = resolvePipCornerOffsetPx(
                    corner = pipCorner,
                    containerWidthPx = rootSizePx.width.toFloat(),
                    containerHeightPx = rootSizePx.height.toFloat(),
                    cardWidthPx = pipWidthPx,
                    cardHeightPx = pipHeightPx,
                    marginStartPx = marginSidePx,
                    marginEndPx = marginSidePx,
                    marginTopPx = marginTopPx,
                    marginBottomPx = marginBottomPx
                )
                if (!hasInitializedPipPos) {
                    pipOffsetX.snapTo(targetX)
                    pipOffsetY.snapTo(targetY)
                    hasInitializedPipPos = true
                } else {
                    val snapSpec = spring<Float>(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                    launch { pipOffsetX.animateTo(targetX, snapSpec) }
                    launch { pipOffsetY.animateTo(targetY, snapSpec) }
                }
            }

            val snapPipToNearestCorner = {
                isDraggingPip = false
                val container = latestRootSize
                if (container.width > 0 && container.height > 0) {
                    val nextCorner = resolveNearestPipCorner(
                        currentX = pipOffsetX.value,
                        currentY = pipOffsetY.value,
                        containerWidthPx = container.width.toFloat(),
                        containerHeightPx = container.height.toFloat(),
                        cardWidthPx = latestPipWidthPx,
                        cardHeightPx = latestPipHeightPx,
                        marginStartPx = latestMarginSidePx,
                        marginEndPx = latestMarginSidePx,
                        marginTopPx = latestMarginTopPx,
                        marginBottomPx = latestMarginBottomPx
                    )
                    pipCorner = nextCorner
                    val (targetX, targetY) = resolvePipCornerOffsetPx(
                        corner = nextCorner,
                        containerWidthPx = container.width.toFloat(),
                        containerHeightPx = container.height.toFloat(),
                        cardWidthPx = latestPipWidthPx,
                        cardHeightPx = latestPipHeightPx,
                        marginStartPx = latestMarginSidePx,
                        marginEndPx = latestMarginSidePx,
                        marginTopPx = latestMarginTopPx,
                        marginBottomPx = latestMarginBottomPx
                    )
                    pipScope.launch {
                        val snapSpec = spring<Float>(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                        launch { pipOffsetX.animateTo(targetX, snapSpec) }
                        launch { pipOffsetY.animateTo(targetY, snapSpec) }
                    }
                }
            }

            val pipPositionModifier = if (hasInitializedPipPos && rootSizePx.width > 0 && rootSizePx.height > 0) {
                Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(pipOffsetX.value.roundToInt(), pipOffsetY.value.roundToInt()) }
            } else {
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 74.dp, end = 16.dp)
            }

            val pipCardModifier = pipPositionModifier
                .size(width = pipWidthDp, height = pipHeightDp)
                .scale(pipDragScale)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF16181B))
                .border(
                    width = if (isDraggingPip) 2.dp else 1.dp,
                    color = if (isDraggingPip) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(28.dp)
                )
                .pointerInput(state.callId) {
                    detectDragGestures(
                        onDragStart = {
                            isDraggingPip = true
                        },
                        onDragEnd = {
                            snapPipToNearestCorner()
                        },
                        onDragCancel = {
                            snapPipToNearestCorner()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val container = latestRootSize
                            if (container.width > 0 && container.height > 0) {
                                val (clampedX, clampedY) = clampPipOffsetPx(
                                    x = pipOffsetX.value + dragAmount.x,
                                    y = pipOffsetY.value + dragAmount.y,
                                    containerWidthPx = container.width.toFloat(),
                                    containerHeightPx = container.height.toFloat(),
                                    cardWidthPx = latestPipWidthPx,
                                    cardHeightPx = latestPipHeightPx,
                                    marginStartPx = latestMarginSidePx,
                                    marginEndPx = latestMarginSidePx,
                                    marginTopPx = latestMarginTopPx,
                                    marginBottomPx = latestMarginBottomPx
                                )
                                pipScope.launch {
                                    pipOffsetX.snapTo(clampedX)
                                    pipOffsetY.snapTo(clampedY)
                                }
                            }
                        }
                    )
                }
                .zIndex(if (isDraggingPip) 4f else 2f)

            // #234: in the system picture-in-picture window, the small tile becomes a fixed inset
            // in the corner (no dragging or tapping there) instead of being hidden.
            val pipWindowInsetModifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .fillMaxWidth(0.32f)
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF101C22))
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .zIndex(2f)

            val handlePipTap = {
                if (pipTapAction == CallPipTapAction.SWAP_LAYOUT && canSwapViews) {
                    isLayoutSwapped = !isLayoutSwapped
                } else {
                    onFlipCamera()
                }
            }

            // Group video call: everyone sending video gets their own tile.
            if (showGroupGrid) {
                GroupVideoGrid(
                    tiles = groupTiles,
                    compact = isInPip,
                    modifier = Modifier.fillMaxSize().zIndex(0f)
                )
            }

            // Remote video feed (either Full-Screen main view or Mini PiP when swapped)
            if (state.hasRemoteVideo && !showGroupGrid) {
                Box(
                    modifier = when {
                        !effectiveSwapped -> Modifier.fillMaxSize().zIndex(0f)
                        isInPip -> pipWindowInsetModifier
                        else -> pipCardModifier.clickable(onClick = handlePipTap)
                    }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                isOpaque = false
                                var boundSurface: Surface? = null
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                        applyVideoTextureTransform(
                                            textureView = this@apply,
                                            viewWidth = w,
                                            viewHeight = h,
                                            videoWidth = remoteWState,
                                            videoHeight = remoteHState,
                                            cwRotationDeg = remoteCwDegState,
                                            fillCrop = remoteFillCropState,
                                            maxCropFraction = remoteMaxCropState
                                        )
                                        val s = Surface(st)
                                        boundSurface = s
                                        CallStateManager.attachRemoteVideoSurface(s)
                                    }
                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                        applyVideoTextureTransform(
                                            textureView = this@apply,
                                            viewWidth = w,
                                            viewHeight = h,
                                            videoWidth = remoteWState,
                                            videoHeight = remoteHState,
                                            cwRotationDeg = remoteCwDegState,
                                            fillCrop = remoteFillCropState,
                                            maxCropFraction = remoteMaxCropState
                                        )
                                    }
                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        val staleSurface = boundSurface
                                        boundSurface = null
                                        CallStateManager.attachRemoteVideoSurface(null) {
                                            runCatching { staleSurface?.release() }
                                            runCatching { st.release() }
                                        }
                                        return false
                                    }
                                }
                            }
                        },
                        update = { tv ->
                            val curW = state.remoteVideoWidth
                            val curH = state.remoteVideoHeight
                            val curDeg = effectiveRemoteDeg
                            val curFill = if (effectiveSwapped) true else !isRemoteVideoFitMode
                            val curMaxCrop = if (effectiveSwapped) 0.99f else 0.28f
                            if (tv.width > 0 && tv.height > 0) {
                                applyVideoTextureTransform(
                                    textureView = tv,
                                    viewWidth = tv.width,
                                    viewHeight = tv.height,
                                    videoWidth = curW,
                                    videoHeight = curH,
                                    cwRotationDeg = curDeg,
                                    fillCrop = curFill,
                                    maxCropFraction = curMaxCrop
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (effectiveSwapped && !isInPip) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0x73000000))
                                .padding(vertical = 3.dp, horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.peerName.ifBlank { appString(R.string.call_peer) },
                                color = Color.White,
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Local camera feed (Full-Screen while dialing / peer camera off / swapped, or Mini PiP)
            if (!state.isCameraOff) {
                Box(
                    modifier = when {
                        !showLocalAsPip -> Modifier.fillMaxSize().zIndex(0f)
                        isInPip -> pipWindowInsetModifier
                        else -> pipCardModifier.clickable(onClick = handlePipTap)
                    }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                var boundSurface: Surface? = null
                                var boundSizer: ((Int, Int) -> Unit)? = null
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                        val captured = CallStateManager.lastCaptureBuffer
                                        val bufW = captured?.first ?: localHState.coerceAtLeast(1)
                                        val bufH = captured?.second ?: localWState.coerceAtLeast(1)
                                        st.setDefaultBufferSize(bufW, bufH)
                                        tag = bufW to bufH
                                        applyLocalPreviewTransform(
                                            view = this@apply,
                                            width = w,
                                            height = h,
                                            localPortraitW = localWState,
                                            localPortraitH = localHState,
                                            maxCropFraction = localMaxCropState
                                        )
                                        val s = Surface(st)
                                        boundSurface = s
                                        val sizer: (Int, Int) -> Unit = { camW, camH ->
                                            val (bw, bh) = previewBufferSizeForCapture(camW, camH)
                                            this@apply.post {
                                                if (this@apply.isAvailable && this@apply.surfaceTexture === st) {
                                                    runCatching { st.setDefaultBufferSize(bw, bh) }
                                                    this@apply.tag = bw to bh
                                                }
                                            }
                                        }
                                        boundSizer = sizer
                                        CallStateManager.localPreviewBufferSizer = sizer
                                        CallStateManager.attachLocalVideoSurface(s)
                                    }
                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                        applyLocalPreviewTransform(
                                            view = this@apply,
                                            width = w,
                                            height = h,
                                            localPortraitW = localWState,
                                            localPortraitH = localHState,
                                            maxCropFraction = localMaxCropState
                                        )
                                    }
                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        val staleSurface = boundSurface
                                        boundSurface = null
                                        // Compare-and-clear: a newer view may already own the sizer.
                                        if (CallStateManager.localPreviewBufferSizer === boundSizer) {
                                            CallStateManager.localPreviewBufferSizer = null
                                        }
                                        boundSizer = null
                                        CallStateManager.attachLocalVideoSurface(null) {
                                            runCatching { staleSurface?.release() }
                                            runCatching { st.release() }
                                        }
                                        return false
                                    }
                                }
                            }
                        },
                        update = { tv ->
                            val curLW = state.localVideoWidth
                            val curLH = state.localVideoHeight
                            val targetBuf = CallStateManager.lastCaptureBuffer
                                ?: (curLH.coerceAtLeast(1) to curLW.coerceAtLeast(1))
                            if (tv.tag != targetBuf) {
                                tv.surfaceTexture?.setDefaultBufferSize(targetBuf.first, targetBuf.second)
                                tv.tag = targetBuf
                            }
                            if (tv.width > 0 && tv.height > 0) {
                                applyLocalPreviewTransform(
                                    view = tv,
                                    width = tv.width,
                                    height = tv.height,
                                    localPortraitW = curLW,
                                    localPortraitH = curLH,
                                    maxCropFraction = if (showLocalAsPip) 0.99f else 0.35f
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (showLocalAsPip && state.isMuted && !isInPip) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xB3000000)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MicOff,
                                contentDescription = appString(R.string.per_chat_quick_controls_muted),
                                tint = Color(0xFFFF8A80),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    if (showLocalAsPip && !isInPip) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0x73000000))
                                .padding(vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.ui_call_you),
                                color = Color.White,
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            // Video calling, but nothing from the other side yet: their photo and the status
            // over your own camera, so the screen still says who you're calling.
            if (!state.hasRemoteVideo && !showGroupGrid && !isInPip) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(1f)
                        .background(Color.Black.copy(alpha = 0.38f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 96.dp)
                    ) {
                        CallAvatarStage(state = state, avatarSize = 112.dp, palette = videoPalette)
                        Spacer(Modifier.height(4.dp))
                        CallIdentityBlock(state = state, palette = videoPalette, compact = true)
                    }
                }
            }
        } else {
            CallBackdrop()
            VoiceCallStage(state = state, isInPip = isInPip, palette = voicePalette)
        }

        if (showVideoFeed && !isInPip) {
            // Soft top and bottom scrims keep the header and the toolbar readable over bright video.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(160.dp)
                    .zIndex(1f)
                    .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(200.dp)
                    .zIndex(1f)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xA6000000))))
            )
        }

        if (!isInPip) {
            AnimatedVisibility(
                visible = !showVideoFeed || showChrome || showMoreMenu || showRouteMenu,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize().zIndex(3f)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    CallTopBar(
                        state = state,
                        palette = palette,
                        showName = showVideoFeed && (state.hasRemoteVideo || showGroupGrid),
                        onMinimize = onMinimize,
                        onFlipCamera = onFlipCamera,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.pendingVideoUpgrade && state.phase == CallPhase.ACTIVE) {
                            CallVideoUpgradeCard(
                                palette = palette,
                                onAccept = onAcceptVideoUpgrade,
                                onDecline = onDeclineVideoUpgrade
                            )
                        }
                        when (state.phase) {
                            CallPhase.FAILED -> CallFailedCard(
                                reason = state.errorReason,
                                onClose = onDismissFailed,
                                onOpenOfficialWa = onOpenOfficialWa
                            )

                            CallPhase.INCOMING_RINGING -> IncomingCallActions(
                                state = state,
                                palette = palette,
                                onAnswer = onAnswer,
                                onDecline = onDeclineOrEnd,
                                onOpenOfficialWa = onOpenOfficialWa,
                                onSilenceRing = onSilenceRing,
                                compact = shortScreen
                            )

                            else -> {
                                val haptics = LocalHapticFeedback.current
                                val activePlayingEmoji = remember(state.activeAudioEmojiId) {
                                    state.activeAudioEmojiId?.let { findCallAudioEmoji(it) }
                                }
                                AnimatedVisibility(
                                    visible = showAudioEmojiControls && activePlayingEmoji != null && !showAudioEmojiTray,
                                    enter = fadeIn(tween(160)),
                                    exit = fadeOut(tween(140))
                                ) {
                                    activePlayingEmoji?.let { playing ->
                                        Surface(
                                            onClick = onStopAudioEmoji,
                                            shape = CircleShape,
                                            color = palette.controlOn,
                                            contentColor = palette.onControlOn
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                            ) {
                                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Text(
                                                    text = stringResource(R.string.call_tap_to_stop, playing.emoji),
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(
                                    visible = showAudioEmojiControls && showAudioEmojiTray,
                                    enter = fadeIn(tween(180)),
                                    exit = fadeOut(tween(140))
                                ) {
                                    CallAudioEmojiTray(
                                        emojis = CALL_AUDIO_EMOJIS,
                                        activeEmojiId = state.activeAudioEmojiId,
                                        palette = palette,
                                        onTapEmoji = { emoji ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPlayAudioEmoji(emoji.id)
                                        },
                                        onClose = { showAudioEmojiTray = false }
                                    )
                                }

                                // Labels under the buttons on voice calls; a compact floating
                                // toolbar over video so more of the picture shows.
                                val withLabels = !showVideoFeed && !shortScreen
                                val controls = buildList<@Composable (Modifier, Dp) -> Unit> {
                                    add { m, size ->
                                        CallToggleControl(
                                            icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                            contentDescription = if (state.isMuted) stringResource(R.string.call_unmute) else stringResource(R.string.per_chat_quick_controls_mute),
                                            checked = state.isMuted,
                                            onClick = onToggleMute,
                                            palette = palette,
                                            size = size,
                                            label = if (withLabels) stringResource(R.string.per_chat_quick_controls_mute) else null,
                                            modifier = m
                                        )
                                    }
                                    add { m, size ->
                                        Box(modifier = m, contentAlignment = Alignment.TopCenter) {
                                            CallToggleControl(
                                                icon = routeIcon(state.audioRoute),
                                                contentDescription = state.audioRoute.label,
                                                checked = state.audioRoute != CallAudioRoute.EARPIECE,
                                                onClick = {
                                                    if (state.availableRoutes.size <= 2) {
                                                        state.availableRoutes.firstOrNull { it != state.audioRoute }
                                                            ?.let(onSelectAudioRoute)
                                                    } else {
                                                        showRouteMenu = true
                                                    }
                                                },
                                                palette = palette,
                                                size = size,
                                                label = if (withLabels) state.audioRoute.label else null
                                            )
                                            DropdownMenu(
                                                expanded = showRouteMenu,
                                                onDismissRequest = { showRouteMenu = false },
                                                shape = RoundedCornerShape(20.dp)
                                            ) {
                                                state.availableRoutes.forEach { route ->
                                                    DropdownMenuItem(
                                                        text = { Text(route.label) },
                                                        leadingIcon = { Icon(routeIcon(route), contentDescription = null) },
                                                        trailingIcon = if (route == state.audioRoute) {
                                                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                                        } else {
                                                            null
                                                        },
                                                        onClick = {
                                                            showRouteMenu = false
                                                            onSelectAudioRoute(route)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    add { m, size ->
                                        val cameraOn = state.isVideo && !state.isCameraOff
                                        CallToggleControl(
                                            icon = if (cameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                            contentDescription = if (cameraOn) stringResource(R.string.call_turn_camera_off) else stringResource(R.string.call_turn_camera_on),
                                            checked = cameraOn,
                                            onClick = onToggleCamera,
                                            palette = palette,
                                            size = size,
                                            label = if (withLabels) stringResource(R.string.call_control_video) else null,
                                            modifier = m
                                        )
                                    }
                                    // Audio emoji soundboard, only once both sides have answered.
                                    if (showAudioEmojiControls) {
                                        add { m, size ->
                                            CallToggleControl(
                                                icon = if (state.activeAudioEmojiId != null) Icons.Rounded.GraphicEq else Icons.Rounded.EmojiEmotions,
                                                contentDescription = stringResource(R.string.call_audio_emojis),
                                                checked = showAudioEmojiTray || state.activeAudioEmojiId != null,
                                                onClick = { showAudioEmojiTray = !showAudioEmojiTray },
                                                palette = palette,
                                                size = size,
                                                label = if (withLabels) stringResource(R.string.call_control_sounds) else null,
                                                modifier = m
                                            )
                                        }
                                    }
                                    add { m, size ->
                                        Box(modifier = m, contentAlignment = Alignment.TopCenter) {
                                            CallToggleControl(
                                                icon = Icons.Rounded.MoreHoriz,
                                                contentDescription = stringResource(R.string.call_more_call_options),
                                                checked = showMoreMenu,
                                                onClick = { showMoreMenu = true },
                                                palette = palette,
                                                size = size,
                                                label = if (withLabels) stringResource(R.string.call_control_more) else null
                                            )
                                            CallMoreMenu(
                                                expanded = showMoreMenu,
                                                onDismiss = { showMoreMenu = false },
                                                state = state,
                                                canSwapViews = canSwapViews,
                                                showVideoFeed = showVideoFeed,
                                                isRemoteVideoFitMode = isRemoteVideoFitMode,
                                                pipTapAction = pipTapAction,
                                                onToggleRecording = onToggleRecording,
                                                onSwapViews = { isLayoutSwapped = !isLayoutSwapped },
                                                onToggleFitMode = { isRemoteVideoFitMode = !isRemoteVideoFitMode },
                                                onRotatePeerVideo = { manualRemoteRotationOffset = (manualRemoteRotationOffset + 90) % 360 },
                                                onTogglePipTapAction = onTogglePipTapAction,
                                                onMinimize = onMinimize
                                            )
                                        }
                                    }
                                }

                                if (withLabels) {
                                    Surface(
                                        shape = RoundedCornerShape(36.dp),
                                        color = palette.dock,
                                        modifier = Modifier
                                            .widthIn(max = 520.dp)
                                            .fillMaxWidth()
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 16.dp)
                                        ) {
                                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                                // Each button gets an equal slot; keep 14dp between them.
                                                val size = (maxWidth / controls.size - 14.dp).coerceIn(40.dp, 64.dp)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                                    verticalAlignment = Alignment.Top
                                                ) {
                                                    controls.forEach { control -> control(Modifier.weight(1f), size) }
                                                }
                                            }
                                            Spacer(Modifier.height(20.dp))
                                            CallHangUpButton(
                                                icon = Icons.Rounded.CallEnd,
                                                contentDescription = stringResource(R.string.call_end_call),
                                                onClick = onDeclineOrEnd,
                                                width = 136.dp,
                                                height = 64.dp
                                            )
                                        }
                                    }
                                } else {
                                    BoxWithConstraints(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val gap = 8.dp
                                        val size = ((maxWidth - 16.dp - gap * controls.size) / (controls.size + 1.4f))
                                            .coerceIn(40.dp, 56.dp)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(gap),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(palette.dock)
                                                .padding(8.dp)
                                        ) {
                                            controls.forEach { control -> control(Modifier, size) }
                                            CallHangUpButton(
                                                icon = Icons.Rounded.CallEnd,
                                                contentDescription = stringResource(R.string.call_end_call),
                                                onClick = onDeclineOrEnd,
                                                width = size * 1.4f,
                                                height = size
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Below this height (landscape, split screen) the call screen uses its compact layout. */
private val CallShortScreenHeight = 520.dp

/** The voice-call stage: the caller's photo on its shape, their name and the call status. */
@Composable
private fun VoiceCallStage(state: CallUiState, isInPip: Boolean, palette: CallPalette) {
    if (isInPip) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ContactAvatar(
                jid = state.peerJid.ifBlank { "call" },
                avatarPath = state.peerAvatarPath,
                isGroup = state.isGroup,
                size = 68.dp
            )
        }
        return
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Shorter phones get a smaller photo; landscape drops it, so the name never slides
        // under the top bar or the controls.
        val short = maxHeight < CallShortScreenHeight
        val avatarSize = if (maxHeight < 680.dp) 112.dp else 148.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp)
                .padding(top = if (short) 64.dp else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (short) {
                CallIdentityBlock(state = state, palette = palette, compact = true)
            } else {
                Spacer(Modifier.weight(0.7f))
                CallAvatarStage(
                    state = state,
                    avatarSize = avatarSize,
                    palette = palette
                )
                Spacer(Modifier.height(4.dp))
                CallIdentityBlock(state = state, palette = palette)
                Spacer(Modifier.weight(1.5f))
            }
        }
    }
}

/** Minimize on the start side, encryption note or name in the middle, recording and flip on the end. */
@Composable
private fun CallTopBar(
    state: CallUiState,
    palette: CallPalette,
    showName: Boolean,
    onMinimize: () -> Unit,
    onFlipCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showFlip = state.isVideo && !state.isCameraOff
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        CallChromeButton(
            icon = Icons.Rounded.CloseFullscreen,
            contentDescription = stringResource(R.string.call_minimize),
            palette = palette,
            onClick = onMinimize,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = if (state.isRecording) 128.dp else 60.dp)
        ) {
            if (showName) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.peerName.ifBlank { stringResource(R.string.call_call) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.statusText.ifBlank { stringResource(R.string.call_connecting) },
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = palette.contentVariant,
                        maxLines = 1
                    )
                }
            } else {
                CallEncryptionChip(isVideo = state.isVideo, palette = palette)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            if (state.isRecording) {
                CallRecordingBadge(seconds = state.recordingDurationSec)
            }
            if (showFlip) {
                CallChromeButton(
                    icon = Icons.Rounded.Cameraswitch,
                    contentDescription = stringResource(R.string.call_flip_camera),
                    palette = palette,
                    onClick = onFlipCamera
                )
            }
        }
    }
}

/** Answer and decline, with "answer audio only" and "silence" above them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IncomingCallActions(
    state: CallUiState,
    palette: CallPalette,
    onAnswer: (audioOnly: Boolean) -> Unit,
    onDecline: () -> Unit,
    onOpenOfficialWa: () -> Unit,
    onSilenceRing: () -> Unit,
    compact: Boolean
) {
    val actionSize = if (compact) 64.dp else 84.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (state.canAnswerInApp && state.isVideo) {
                FilledTonalButton(onClick = { onAnswer(true) }) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ui_call_answer_audio_only))
                }
            }
            // Stop the ringtone without declining (#421). The call keeps ringing on screen.
            if (state.ringSilenced) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, tint = palette.contentVariant, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.call_ring_silenced),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.contentVariant
                    )
                }
            } else {
                FilledTonalButton(onClick = onSilenceRing) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.call_silence_ring))
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth()
        ) {
            CallRingingAction(
                icon = Icons.Rounded.CallEnd,
                label = stringResource(R.string.call_decline),
                container = CallHangUpRed,
                labelColor = palette.content,
                hero = false,
                onClick = onDecline,
                size = actionSize,
                modifier = Modifier.weight(1f)
            )
            if (state.canAnswerInApp) {
                CallRingingAction(
                    icon = if (state.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    label = stringResource(R.string.call_answer),
                    container = CallAnswerGreen,
                    labelColor = palette.content,
                    hero = true,
                    onClick = { onAnswer(false) },
                    size = actionSize,
                    modifier = Modifier.weight(1f)
                )
            } else {
                CallRingingAction(
                    icon = Icons.Rounded.Call,
                    label = stringResource(R.string.call_official),
                    container = CallAnswerGreen,
                    labelColor = palette.content,
                    hero = true,
                    onClick = onOpenOfficialWa,
                    size = actionSize,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** The call couldn't connect: why, plus Close and Open in the official app. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallFailedCard(reason: String?, onClose: () -> Unit, onOpenOfficialWa: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(cs.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = cs.onErrorContainer, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = reason ?: stringResource(R.string.call_couldn_t_connect_call),
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(onClick = onClose) { Text(stringResource(R.string.common_close)) }
                Button(onClick = onOpenOfficialWa) { Text(stringResource(R.string.ui_call_open_in_official_app)) }
            }
        }
    }
}

/** The other side asked to turn on video. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallVideoUpgradeCard(palette: CallPalette, onAccept: () -> Unit, onDecline: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = if (palette.overVideo) palette.dock else cs.surfaceContainerHigh,
        contentColor = palette.content,
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialShapes.Cookie6Sided.toShape())
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
            Text(
                text = stringResource(R.string.ui_call_peer_requested_video),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDecline) {
                Text(stringResource(R.string.ui_call_voice), color = palette.content)
            }
            Button(onClick = onAccept) {
                Text(stringResource(R.string.ui_call_switch))
            }
        }
    }
}

/** Recording, view swaps, framing, rotation and minimize. */
@Composable
private fun CallMoreMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: CallUiState,
    canSwapViews: Boolean,
    showVideoFeed: Boolean,
    isRemoteVideoFitMode: Boolean,
    pipTapAction: CallPipTapAction,
    onToggleRecording: () -> Unit,
    onSwapViews: () -> Unit,
    onToggleFitMode: () -> Unit,
    onRotatePeerVideo: () -> Unit,
    onTogglePipTapAction: () -> Unit,
    onMinimize: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp)
    ) {
        if (state.phase == CallPhase.ACTIVE) {
            DropdownMenuItem(
                text = { Text(if (state.isRecording) stringResource(R.string.call_stop_recording) else stringResource(R.string.call_record_call)) },
                leadingIcon = {
                    Icon(
                        imageVector = if (state.isRecording) Icons.Rounded.StopCircle else Icons.Rounded.FiberManualRecord,
                        contentDescription = null,
                        tint = if (state.isRecording) CallHangUpRed else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = { onDismiss(); onToggleRecording() }
            )
        }
        if (canSwapViews) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ui_call_swap_main_mini_view)) },
                leadingIcon = { Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null) },
                onClick = { onDismiss(); onSwapViews() }
            )
        }
        if (showVideoFeed && state.hasRemoteVideo) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (isRemoteVideoFitMode) stringResource(R.string.call_video_framing_fit_full_frame)
                        else stringResource(R.string.call_video_framing_smart_fill)
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.FitScreen, contentDescription = null) },
                onClick = { onDismiss(); onToggleFitMode() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ui_call_rotate_peer_video_90)) },
                leadingIcon = { Icon(Icons.Rounded.RotateRight, contentDescription = null) },
                onClick = { onDismiss(); onRotatePeerVideo() }
            )
        }
        if (showVideoFeed) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (pipTapAction == CallPipTapAction.SWAP_LAYOUT) stringResource(R.string.call_mini_view_tap_swap)
                        else stringResource(R.string.call_mini_view_tap_flip_camera)
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Cameraswitch, contentDescription = null) },
                onClick = { onDismiss(); onTogglePipTapAction() }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.ui_call_minimize_call)) },
            leadingIcon = { Icon(Icons.Rounded.CloseFullscreen, contentDescription = null) },
            onClick = { onDismiss(); onMinimize() }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallAudioEmojiTray(
    emojis: List<CallAudioEmoji>,
    activeEmojiId: String?,
    palette: CallPalette,
    onTapEmoji: (CallAudioEmoji) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = palette.dock,
        contentColor = palette.content
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            emojis.forEach { item ->
                val isPlaying = item.id == activeEmojiId
                val tileScale by animateFloatAsState(
                    targetValue = if (isPlaying) 1.08f else 1f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "emoji_tile_scale_${item.id}"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .scale(tileScale)
                        .clip(if (isPlaying) MaterialShapes.Cookie9Sided.toShape() else CircleShape)
                        .background(if (isPlaying) palette.controlOn else palette.control)
                        .clickable { onTapEmoji(item) }
                ) {
                    Text(text = item.emoji, fontSize = WuppTextSize.Headline)
                }
            }
            CallChromeButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.call_close_audio_emojis),
                palette = palette,
                onClick = onClose,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

/**
 * A group video call's tiles: up to two per row, filling the screen. Each tile keeps its place in
 * one layout, keyed by person, so a tile's video isn't restarted when someone else joins or leaves.
 */
@Composable
private fun GroupVideoGrid(
    tiles: List<GroupVideoTile>,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val gap = if (compact) 2.dp else 4.dp
    Layout(
        content = {
            tiles.forEach { tile ->
                key(tile.senderJid) {
                    GroupVideoTileView(tile = tile, compact = compact)
                }
            }
        },
        modifier = modifier
            .then(if (compact) Modifier else Modifier.windowInsetsPadding(WindowInsets.systemBars))
            .padding(gap)
    ) { measurables, constraints ->
        val rows = groupVideoTileRows(measurables.size)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (rows.isEmpty() || width == Constraints.Infinity || height == Constraints.Infinity) {
            return@Layout layout(0, 0) {}
        }
        val gapPx = gap.roundToPx()
        val rowHeight = ((height - gapPx * (rows.size - 1)) / rows.size).coerceAtLeast(0)
        val placed = ArrayList<Triple<Placeable, Int, Int>>(measurables.size)
        var index = 0
        rows.forEachIndexed { rowIndex, perRow ->
            val tileWidth = ((width - gapPx * (perRow - 1)) / perRow).coerceAtLeast(0)
            val y = rowIndex * (rowHeight + gapPx)
            repeat(perRow) { column ->
                val placeable = measurables[index++].measure(Constraints.fixed(tileWidth, rowHeight))
                placed += Triple(placeable, column * (tileWidth + gapPx), y)
            }
        }
        layout(width, height) {
            placed.forEach { (placeable, x, y) -> placeable.placeRelative(x, y) }
        }
    }
}

/** One person's video in a group call, with their name. Their picture shows until video starts. */
@Composable
private fun GroupVideoTileView(tile: GroupVideoTile, compact: Boolean) {
    val senderJid = tile.senderJid
    val rotation = resolveEffectiveRemoteDisplayRotation(
        videoWidth = tile.videoWidth,
        videoHeight = tile.videoHeight,
        wireOrientationDegrees = tile.orientationDegrees,
        codecRotationDegrees = tile.codecRotationDegrees
    )
    val widthState by rememberUpdatedState(tile.videoWidth)
    val heightState by rememberUpdatedState(tile.videoHeight)
    val rotationState by rememberUpdatedState(rotation)
    val name = tile.name.ifBlank { stringResource(R.string.call_group_participant) }
    val tileShape = RoundedCornerShape(if (compact) 6.dp else 14.dp)
    Box(
        modifier = Modifier
            .clip(tileShape)
            .background(Color(0xFF1A2A31))
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    var boundSurface: Surface? = null
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            applyVideoTextureTransform(
                                textureView = this@apply,
                                viewWidth = w,
                                viewHeight = h,
                                videoWidth = widthState,
                                videoHeight = heightState,
                                cwRotationDeg = rotationState,
                                fillCrop = true,
                                maxCropFraction = 0.99f
                            )
                            val s = Surface(st)
                            boundSurface = s
                            CallStateManager.attachGroupTileSurface(senderJid, s)
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            applyVideoTextureTransform(
                                textureView = this@apply,
                                viewWidth = w,
                                viewHeight = h,
                                videoWidth = widthState,
                                videoHeight = heightState,
                                cwRotationDeg = rotationState,
                                fillCrop = true,
                                maxCropFraction = 0.99f
                            )
                        }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            val staleSurface = boundSurface ?: return true
                            boundSurface = null
                            // Freed only once no decoder draws into it any more.
                            CallStateManager.detachGroupTileSurface(senderJid, staleSurface) {
                                runCatching { staleSurface.release() }
                                runCatching { st.release() }
                            }
                            return false
                        }
                    }
                }
            },
            update = { tv ->
                if (tv.width > 0 && tv.height > 0) {
                    applyVideoTextureTransform(
                        textureView = tv,
                        viewWidth = tv.width,
                        viewHeight = tv.height,
                        videoWidth = tile.videoWidth,
                        videoHeight = tile.videoHeight,
                        cwRotationDeg = rotation,
                        fillCrop = true,
                        maxCropFraction = 0.99f
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        AnimatedVisibility(
            visible = !tile.hasFrame,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A2A31)),
                contentAlignment = Alignment.Center
            ) {
                // Only a picture the phone already has: no profile photo is fetched for this.
                ContactAvatar(
                    jid = senderJid,
                    avatarPath = tile.avatarPath,
                    isGroup = false,
                    size = if (compact) 28.dp else 64.dp,
                    hideAvatar = tile.avatarPath == null
                )
            }
        }
        if (!compact) {
            Text(
                text = name,
                color = Color.White,
                fontSize = WuppTextSize.Caption,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color(0x73000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

private fun applyLocalPreviewTransform(
    view: TextureView,
    width: Int,
    height: Int,
    localPortraitW: Int = 480,
    localPortraitH: Int = 640,
    maxCropFraction: Float = 0.35f
) {
    // Camera2 supplies the sensor transform to TextureView. Compensate for screen rotation.
    val degrees = when (view.display?.rotation) {
        Surface.ROTATION_90 -> 270
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 90
        else -> 0
    }
    applyVideoTextureTransform(
        textureView = view,
        viewWidth = width,
        viewHeight = height,
        videoWidth = localPortraitW.coerceAtLeast(1),
        videoHeight = localPortraitH.coerceAtLeast(1),
        cwRotationDeg = degrees,
        fillCrop = true,
        maxCropFraction = maxCropFraction
    )
}

private fun applyVideoTextureTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    cwRotationDeg: Int,
    fillCrop: Boolean,
    maxCropFraction: Float = 0.28f
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val vw = viewWidth.toFloat()
    val vh = viewHeight.toFloat()
    val cx = vw / 2f
    val cy = vh / 2f
    val rot = ((cwRotationDeg % 360) + 360) % 360
    val rotatedW = if (rot == 90 || rot == 270) videoHeight.toFloat() else videoWidth.toFloat()
    val rotatedH = if (rot == 90 || rot == 270) videoWidth.toFloat() else videoHeight.toFloat()

    val matrix = Matrix()
    // Undo TextureView's default full-bounds stretch back to true decoded pixel dimensions
    matrix.setScale(videoWidth.toFloat() / vw, videoHeight.toFloat() / vh, cx, cy)
    if (rot != 0) {
        matrix.postRotate(rot.toFloat(), cx, cy)
    }
    val uniformScale = computeSmartVideoDisplayScale(
        viewWidth = vw,
        viewHeight = vh,
        rotatedVideoWidth = rotatedW,
        rotatedVideoHeight = rotatedH,
        fillCrop = fillCrop,
        maxCropFraction = maxCropFraction
    )
    matrix.postScale(uniformScale, uniformScale, cx, cy)
    textureView.setTransform(matrix)
}

private fun routeIcon(route: CallAudioRoute): ImageVector = when (route) {
    CallAudioRoute.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
    CallAudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
    CallAudioRoute.WIRED_HEADSET -> Icons.Rounded.HeadsetMic
    CallAudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
}

internal enum class CallPipCorner {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END
}

internal fun resolvePipCornerOffsetPx(
    corner: CallPipCorner,
    containerWidthPx: Float,
    containerHeightPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    marginStartPx: Float,
    marginEndPx: Float,
    marginTopPx: Float,
    marginBottomPx: Float
): Pair<Float, Float> {
    val minX = marginStartPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - cardWidthPx - marginEndPx).coerceAtLeast(minX)
    val minY = marginTopPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - cardHeightPx - marginBottomPx).coerceAtLeast(minY)
    return when (corner) {
        CallPipCorner.TOP_START -> minX to minY
        CallPipCorner.TOP_END -> maxX to minY
        CallPipCorner.BOTTOM_START -> minX to maxY
        CallPipCorner.BOTTOM_END -> maxX to maxY
    }
}

internal fun clampPipOffsetPx(
    x: Float,
    y: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    marginStartPx: Float,
    marginEndPx: Float,
    marginTopPx: Float,
    marginBottomPx: Float
): Pair<Float, Float> {
    val minX = marginStartPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - cardWidthPx - marginEndPx).coerceAtLeast(minX)
    val minY = marginTopPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - cardHeightPx - marginBottomPx).coerceAtLeast(minY)
    return x.coerceIn(minX, maxX) to y.coerceIn(minY, maxY)
}

internal fun resolveNearestPipCorner(
    currentX: Float,
    currentY: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    marginStartPx: Float,
    marginEndPx: Float,
    marginTopPx: Float,
    marginBottomPx: Float
): CallPipCorner {
    var bestCorner = CallPipCorner.TOP_END
    var bestDistSq = Float.POSITIVE_INFINITY
    for (corner in CallPipCorner.entries) {
        val (tx, ty) = resolvePipCornerOffsetPx(
            corner = corner,
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            cardWidthPx = cardWidthPx,
            cardHeightPx = cardHeightPx,
            marginStartPx = marginStartPx,
            marginEndPx = marginEndPx,
            marginTopPx = marginTopPx,
            marginBottomPx = marginBottomPx
        )
        val dx = currentX - tx
        val dy = currentY - ty
        val distSq = dx * dx + dy * dy
        if (distSq < bestDistSq) {
            bestDistSq = distSq
            bestCorner = corner
        }
    }
    return bestCorner
}
