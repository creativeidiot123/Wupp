package com.wa.beastclient.ui.calling

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import com.wa.beastclient.ui.haptics.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallUiState
import com.wa.beastclient.core.calling.formatCallTimer
import com.wa.beastclient.ui.components.expressivePressScale
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.screens.ContactAvatar
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import kotlinx.coroutines.isActive

/*
 * Material You pieces shared by the voice, video and lock-screen call layouts.
 *
 * Voice calls follow the app's own theme (light or dark, with the user's accent or wallpaper
 * colours). Video calls sit on dark video, so their controls are translucent dark with the
 * theme's accent for anything switched on. Hang up and answer keep their red and green
 * everywhere: people find them by colour.
 */

/** Hang up / decline. Kept red in every theme so it is always found at a glance. */
internal val CallHangUpRed = Color(0xFFDC362E)

/** Answer. Kept green in every theme. */
internal val CallAnswerGreen = Color(0xFF1E8E4E)

/** Colours for one call layout's text and controls. */
@Immutable
internal data class CallPalette(
    /** True when the layout sits on a dark backdrop (video, or a dark theme). */
    val onDark: Boolean,
    /** True when the layout floats over live video. */
    val overVideo: Boolean,
    val content: Color,
    val contentVariant: Color,
    /** A control that is off. */
    val control: Color,
    val onControl: Color,
    /** A control that is on. */
    val controlOn: Color,
    val onControlOn: Color,
    /** The container the controls sit in. */
    val dock: Color,
    /** Small pills: the timer, the encryption note. */
    val chip: Color,
    val onChip: Color
)

/** Voice calls: the app theme. */
@Composable
internal fun voiceCallPalette(): CallPalette {
    val cs = MaterialTheme.colorScheme
    return remember(cs) {
        CallPalette(
            onDark = cs.surface.luminance() < 0.5f,
            overVideo = false,
            content = cs.onSurface,
            contentVariant = cs.onSurfaceVariant,
            control = cs.surfaceContainerHighest,
            onControl = cs.onSurface,
            controlOn = cs.primary,
            onControlOn = cs.onPrimary,
            dock = cs.surfaceContainer,
            chip = cs.secondaryContainer,
            onChip = cs.onSecondaryContainer
        )
    }
}

/** Video calls: translucent dark over the picture, theme accent for anything switched on. */
@Composable
internal fun videoCallPalette(): CallPalette {
    val cs = MaterialTheme.colorScheme
    return remember(cs) {
        CallPalette(
            onDark = true,
            overVideo = true,
            content = Color.White,
            contentVariant = Color.White.copy(alpha = 0.78f),
            control = Color.White.copy(alpha = 0.16f),
            onControl = Color.White,
            controlOn = cs.primaryContainer,
            onControlOn = cs.onPrimaryContainer,
            dock = Color.Black.copy(alpha = 0.46f),
            chip = Color.Black.copy(alpha = 0.38f),
            onChip = Color.White
        )
    }
}

/**
 * The voice-call backdrop: the theme's surface, washed with its primary colour at the top and a
 * soft tertiary glow behind the photo. Drawn once; nothing here animates, so a long call costs
 * no extra frames.
 */
@Composable
internal fun CallBackdrop(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val top = cs.primaryContainer.copy(alpha = 0.6f).compositeOver(cs.surface)
    val glow = cs.tertiaryContainer.copy(alpha = 0.5f)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, cs.surface, cs.surfaceContainerLow)))
            .drawBehind {
                val center = Offset(size.width / 2f, size.height * 0.34f)
                val radius = size.width * 0.85f
                drawCircle(
                    brush = Brush.radialGradient(listOf(glow, Color.Transparent), center, radius),
                    radius = radius,
                    center = center
                )
            }
    )
}

/**
 * The caller's photo on a scalloped Material shape. While the call rings or connects, the shape
 * turns slowly and soft rings ripple out from it; once connected it settles into a plain circle
 * and everything stops moving.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CallAvatarStage(
    jid: String,
    avatarPath: String?,
    isGroup: Boolean,
    ringing: Boolean,
    showMuted: Boolean,
    avatarSize: Dp,
    palette: CallPalette,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val haloColor = if (palette.overVideo) cs.primaryContainer.copy(alpha = 0.55f) else cs.primaryContainer
    val rippleColor = if (palette.onDark) cs.primary else cs.primary.copy(alpha = 0.8f)

    // Cookie while ringing, circle once connected.
    val settle by animateFloatAsState(
        targetValue = if (ringing) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "call_halo_settle"
    )
    val haloShape = com.wa.beastclient.ui.components.rememberExpressiveMorphShape(
        start = MaterialShapes.Cookie12Sided,
        end = MaterialShapes.Circle,
        progress = settle
    )
    // One slow turn every 24 s while ringing. It holds its angle when the call connects
    // instead of snapping back, and stops asking for frames.
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(ringing) {
        if (!ringing) return@LaunchedEffect
        val spin: suspend () -> Unit = {
            while (isActive) {
                rotation.snapTo(rotation.value % 360f)
                rotation.animateTo(rotation.value + 360f, tween(24_000, easing = LinearEasing))
            }
        }
        // Marked as an endless animation, like rememberInfiniteTransition, so tests and
        // "remove animations" settings can treat the screen as settled.
        val policy = coroutineContext[InfiniteAnimationPolicy]
        if (policy != null) policy.onInfiniteOperation(spin) else spin()
    }

    Box(
        modifier = modifier.size(avatarSize * 1.62f),
        contentAlignment = Alignment.Center
    ) {
        if (ringing) {
            CallRipples(color = rippleColor, baseRadiusFraction = 1f / 1.62f * 0.61f)
        }
        Box(
            modifier = Modifier
                .size(avatarSize * 1.22f)
                .graphicsLayer { rotationZ = rotation.value }
                .clip(haloShape)
                .background(haloColor)
        )
        ContactAvatar(
            jid = jid.ifBlank { "call" },
            avatarPath = avatarPath,
            isGroup = isGroup,
            size = avatarSize,
            shape = CircleShape
        )
        if (showMuted) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = avatarSize * 0.2f, bottom = avatarSize * 0.2f)
                    .size((avatarSize * 0.26f).coerceAtLeast(26.dp))
                    .clip(MaterialShapes.Cookie6Sided.toShape())
                    .background(cs.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = stringResource(R.string.per_chat_quick_controls_muted),
                    tint = cs.onErrorContainer,
                    modifier = Modifier.size((avatarSize * 0.13f).coerceAtLeast(14.dp))
                )
            }
        }
    }
}

/** Ringing, calling, connecting or reconnecting: the photo frame turns and ripples. */
internal val CallUiState.isAwaitingAnswer: Boolean
    get() = phase == CallPhase.DIALING ||
        phase == CallPhase.INCOMING_RINGING ||
        phase == CallPhase.CONNECTING ||
        isReconnecting

/** The avatar stage for [state], fed only the fields it draws. */
@Composable
internal fun CallAvatarStage(state: CallUiState, avatarSize: Dp, palette: CallPalette, modifier: Modifier = Modifier) {
    CallAvatarStage(
        jid = state.peerJid,
        avatarPath = state.peerAvatarPath,
        isGroup = state.isGroup,
        ringing = state.isAwaitingAnswer,
        showMuted = state.isMuted && state.phase == CallPhase.ACTIVE,
        avatarSize = avatarSize,
        palette = palette,
        modifier = modifier
    )
}

/** The line under the caller's name: who started a group call, or the phone number. */
@Composable
internal fun callerSubtitle(state: CallUiState): String? = when {
    state.isGroup && state.senderName.isNotBlank() -> stringResource(R.string.call_started_by, state.senderName)
    state.peerPhoneDigits.isNotBlank() -> "\u2066+${state.peerPhoneDigits}\u2069" // keep "+digits" left to right in RTL
    else -> null
}

/** Dark status and nav bar icons over a light screen, light ones over video or a dark theme. */
@Composable
internal fun CallSystemBarIcons(lightBackground: Boolean) {
    val view = LocalView.current
    LaunchedEffect(lightBackground) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightBackground
            isAppearanceLightNavigationBars = lightBackground
        }
    }
}

/** Two rings that grow and fade out from behind the photo, drawn without recomposing. */
@Composable
private fun CallRipples(color: Color, baseRadiusFraction: Float) {
    val transition = rememberInfiniteTransition(label = "call_ripples")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart),
        label = "call_ripple_progress"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val base = size.minDimension * baseRadiusFraction
                val reach = size.minDimension / 2f - base
                for (offset in floatArrayOf(0f, 0.5f)) {
                    val p = (progress + offset) % 1f
                    drawCircle(
                        color = color.copy(alpha = color.alpha * 0.32f * (1f - p)),
                        radius = base + reach * p
                    )
                }
            }
    )
}

/** Name, number or group starter, and the call's status, under the photo. */
@Composable
internal fun CallIdentityBlock(
    state: CallUiState,
    palette: CallPalette,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = state.peerName.ifBlank { stringResource(R.string.call_incoming_call) },
            style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val subtitle = callerSubtitle(state)
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.contentVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
        CallStatusPill(state = state, palette = palette)
    }
}

/** The live timer in a tonal pill once connected; plain status text before that. */
@Composable
internal fun CallStatusPill(state: CallUiState, palette: CallPalette, modifier: Modifier = Modifier) {
    val connected = state.phase == CallPhase.ACTIVE && !state.isReconnecting
    val text = state.statusText.ifBlank {
        if (connected) formatCallTimer(state.durationSec) else stringResource(R.string.call_calling)
    }
    val tabular = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
    if (connected) {
        Surface(shape = CircleShape, color = palette.chip, contentColor = palette.onChip, modifier = modifier) {
            Text(
                text = text,
                style = tabular,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
    } else {
        Text(
            text = text,
            style = tabular,
            color = palette.contentVariant,
            textAlign = TextAlign.Center,
            modifier = modifier
        )
    }
}

/**
 * One call control: a Material 3 Expressive toggle icon button. Round while off, it morphs to a
 * rounded square and fills with the accent colour when on, and squeezes a little when pressed.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CallToggleControl(
    icon: ImageVector,
    contentDescription: String,
    checked: Boolean,
    onClick: () -> Unit,
    palette: CallPalette,
    size: Dp,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    val toggleTick = com.wa.beastclient.ui.haptics.rememberToggleHaptic()
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconToggleButton(
            checked = checked,
            onCheckedChange = { on -> toggleTick(on); onClick() },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = palette.control,
                contentColor = palette.onControl,
                checkedContainerColor = palette.controlOn,
                checkedContentColor = palette.onControlOn
            ),
            modifier = Modifier
                .size(size)
                .semantics { this.contentDescription = contentDescription }
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(size * 0.42f))
        }
        if (label != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = palette.contentVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A plain round button in the call's top bar (minimize, flip camera). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CallChromeButton(
    icon: ImageVector,
    contentDescription: String,
    palette: CallPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tick = com.wa.beastclient.ui.haptics.rememberTapHaptic()
    FilledIconButton(
        onClick = { tick(); onClick() },
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = palette.control,
            contentColor = palette.onControl
        ),
        modifier = modifier.size(48.dp)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(22.dp))
    }
}

/** The red hang-up pill. Squares off a little while pressed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CallHangUpButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val tick = com.wa.beastclient.ui.haptics.rememberTapHaptic()
    FilledIconButton(
        onClick = { tick(); onClick() },
        shapes = IconButtonDefaults.shapes(
            shape = CircleShape,
            pressedShape = RoundedCornerShape(height * 0.3f)
        ),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = CallHangUpRed,
            contentColor = Color.White
        ),
        modifier = modifier.size(width = width, height = height)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(height * 0.44f))
    }
}

/**
 * Answer or decline on the ringing screen. The answer button is the screen's one hero: a
 * soft-burst shape that slowly turns and breathes so the eye lands on it first.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CallRingingAction(
    icon: ImageVector,
    label: String,
    container: Color,
    labelColor: Color,
    hero: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val tick = com.wa.beastclient.ui.haptics.rememberTapHaptic()
    Column(modifier = modifier.widthIn(min = size), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .expressivePressScale(interaction, pressedScale = 0.9f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = { tick(); onClick() }
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            // Only the backing shape turns, so the icon stays upright.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(if (hero) Modifier.heroMotion() else Modifier)
                    .clip(if (hero) MaterialShapes.SoftBurst.toShape() else CircleShape)
                    .background(container)
            )
            Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.4f))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = labelColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A slow turn and a gentle pulse, read at draw time so nothing recomposes. */
@Composable
private fun Modifier.heroMotion(): Modifier {
    val transition = rememberInfiniteTransition(label = "ringing_hero")
    val turn by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing)),
        label = "ringing_hero_turn"
    )
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "ringing_hero_pulse"
    )
    return graphicsLayer {
        rotationZ = turn
        scaleX = pulse
        scaleY = pulse
    }
}

/** "End-to-end encrypted" in a small pill. */
@Composable
internal fun CallEncryptionChip(isVideo: Boolean, palette: CallPalette, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = palette.chip.copy(alpha = palette.chip.alpha * 0.85f), contentColor = palette.onChip, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                text = stringResource(if (isVideo) R.string.call_end_to_end_encrypted_video else R.string.call_end_to_end_encrypted),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Red "REC 01:23" badge while the call is being recorded. */
@Composable
internal fun CallRecordingBadge(seconds: Int, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = CallHangUpRed, contentColor = Color.White, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FiberManualRecord,
                contentDescription = stringResource(R.string.call_recording),
                modifier = Modifier.size(10.dp)
            )
            Text(
                text = formatCallTimer(seconds),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
