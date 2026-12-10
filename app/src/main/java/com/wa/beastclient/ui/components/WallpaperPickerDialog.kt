package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import com.wa.beastclient.ui.haptics.Button
import androidx.compose.material3.ButtonDefaults
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import com.wa.beastclient.ui.haptics.Surface
import com.wa.beastclient.ui.haptics.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.wa.beastclient.ui.haptics.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

@Composable
fun WallpaperPickerDialog(
    currentUri: String,
    currentDim: Float,
    showDoodleOnPresets: Boolean,
    currentScale: Float = 1f,
    currentOffsetX: Float = 0f,
    currentOffsetY: Float = 0f,
    onSelectUri: (String) -> Unit,
    onPickCustomImage: (Uri) -> Unit,
    onDimChange: (Float) -> Unit,
    onToggleDoodle: (Boolean) -> Unit,
    onPositionChange: ((scale: Float, offsetX: Float, offsetY: Float) -> Unit)? = null,
    onDismiss: () -> Unit,
    chatTitle: String? = null,
    hasChatOverride: Boolean = false,
    chatUri: String = currentUri,
    chatDim: Float = currentDim,
    chatShowDoodle: Boolean = showDoodleOnPresets,
    chatScale: Float = currentScale,
    chatOffsetX: Float = currentOffsetX,
    chatOffsetY: Float = currentOffsetY,
    onSelectChatUri: ((String) -> Unit)? = null,
    onPickChatCustomImage: ((Uri) -> Unit)? = null,
    onChatDimChange: ((Float) -> Unit)? = null,
    onToggleChatDoodle: ((Boolean) -> Unit)? = null,
    onChatPositionChange: ((scale: Float, offsetX: Float, offsetY: Float) -> Unit)? = null,
    onResetChatToGlobal: (() -> Unit)? = null
) {
    val colors = LocalWaColors.current
    val supportsPerChat = !chatTitle.isNullOrBlank() && onSelectChatUri != null && onPickChatCustomImage != null
    var editThisChat by remember(chatTitle) { mutableStateOf(supportsPerChat) }

    val activeUri = if (supportsPerChat && editThisChat) chatUri else currentUri
    val activeDim = if (supportsPerChat && editThisChat) chatDim else currentDim
    val activeShowDoodle = if (supportsPerChat && editThisChat) chatShowDoodle else showDoodleOnPresets
    val activeScale = (if (supportsPerChat && editThisChat) chatScale else currentScale).coerceIn(1f, 3f)
    val activeOffsetX = (if (supportsPerChat && editThisChat) chatOffsetX else currentOffsetX).coerceIn(-1f, 1f)
    val activeOffsetY = (if (supportsPerChat && editThisChat) chatOffsetY else currentOffsetY).coerceIn(-1f, 1f)
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    val updatePosition: (Float, Float, Float) -> Unit = { s, ox, oy ->
        val ns = s.coerceIn(1f, 3f)
        val nox = ox.coerceIn(-1f, 1f)
        val noy = oy.coerceIn(-1f, 1f)
        if (supportsPerChat && editThisChat) {
            onChatPositionChange?.invoke(ns, nox, noy)
        } else {
            onPositionChange?.invoke(ns, nox, noy)
        }
    }
    val latestScale by rememberUpdatedState(activeScale)
    val latestOffsetX by rememberUpdatedState(activeOffsetX)
    val latestOffsetY by rememberUpdatedState(activeOffsetY)
    val latestUpdatePosition by rememberUpdatedState(updatePosition)

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            if (supportsPerChat && editThisChat) {
                onPickChatCustomImage?.invoke(uri)
            } else {
                onPickCustomImage(uri)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Text(
                text = if (supportsPerChat && editThisChat) appString(R.string.theme_picker_wallpaper_for, chatTitle) else appString(R.string.theme_picker_chat_wallpaper),
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.TitleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (supportsPerChat) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(colors.chatCanvas)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val scopeOptions = listOf(true to appString(R.string.theme_picker_this_chat), false to appString(R.string.ui_scheduled_messages_all_chats))
                        scopeOptions.forEach { (isThisChat, label) ->
                            val selected = editThisChat == isThisChat
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(WuppRadius.Small))
                                    .background(if (selected) colors.accentGreen else Color.Transparent)
                                    .clickable { editThisChat = isThisChat }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) colors.accentGreen.contrastingContentColor() else colors.textSecondary,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    if (editThisChat && !hasChatOverride) {
                        Text(
                            text = appString(R.string.theme_picker_currently_using_global_wallpaper_pick_a, describeChatWallpaper(currentUri)),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label,
                            lineHeight = 15.sp
                        )
                    }
                }

                // Live chat preview banner (pinch-to-zoom & drag-to-pan when custom photo active)
                Surface(
                    shape = RoundedCornerShape(WuppRadius.Large),
                    color = colors.chatCanvas,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (activeUri.startsWith("file:")) 168.dp else 124.dp)
                        .border(1.dp, colors.divider, RoundedCornerShape(WuppRadius.Large))
                        .onSizeChanged { previewSize = it }
                        .then(
                            if (activeUri.startsWith("file:")) {
                                Modifier.pointerInput(activeUri, editThisChat) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val w = previewSize.width.coerceAtLeast(1).toFloat()
                                        val h = previewSize.height.coerceAtLeast(1).toFloat()
                                        val nextScale = (latestScale * zoom).coerceIn(1f, 3f)
                                        val nextX = (latestOffsetX + pan.x / w).coerceIn(-0.85f, 0.85f)
                                        val nextY = (latestOffsetY + pan.y / h).coerceIn(-0.85f, 0.85f)
                                        latestUpdatePosition(nextScale, nextX, nextY)
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    DoodleBackground(
                        wallpaperUriOverride = activeUri,
                        wallpaperDimOverride = activeDim,
                        showDoodleOverride = activeShowDoodle,
                        wallpaperScaleOverride = activeScale,
                        wallpaperOffsetXOverride = activeOffsetX,
                        wallpaperOffsetYOverride = activeOffsetY,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(WuppRadius.Medium),
                                color = colors.incomingBubble
                            ) {
                                Text(
                                    text = if (supportsPerChat && editThisChat) appString(R.string.theme_picker_custom_background_for, chatTitle) else appString(R.string.theme_picker_custom_background_preview),
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(WuppRadius.Medium),
                                    color = colors.outgoingBubble
                                ) {
                                    Text(
                                        text = if (supportsPerChat && editThisChat && !hasChatOverride) {
                                            appString(R.string.theme_picker_global, describeChatWallpaper(activeUri))
                                        } else {
                                            describeChatWallpaper(activeUri)
                                        },
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.Label,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Gallery + Reset action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            AppLockManager.suspendNextBackgroundLock()
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGreen,
                            contentColor = colors.accentGreen.contrastingContentColor()
                        ),
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_theme_picker_from_gallery), fontSize = WuppTextSize.BodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = {
                            if (supportsPerChat && editThisChat) {
                                onResetChatToGlobal?.invoke() ?: onSelectChatUri?.invoke("")
                            } else {
                                onSelectUri("")
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (supportsPerChat && editThisChat) appString(R.string.theme_picker_use_global) else appString(R.string.theme_picker_default),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall
                        )
                    }
                }

                // Curated color/gradient presets
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.ui_theme_picker_presets),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ChatWallpaperPresets.forEach { preset ->
                            val isSelected = activeUri == preset.storageUri
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.clickable {
                                    if (supportsPerChat && editThisChat) {
                                        onSelectChatUri?.invoke(preset.storageUri)
                                    } else {
                                        onSelectUri(preset.storageUri)
                                    }
                                }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Brush.verticalGradient(listOf(preset.topColor, preset.bottomColor)))
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) colors.brightGreen else colors.divider,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = appString(R.string.home_appearance_selected),
                                            tint = colors.brightGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = preset.label,
                                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                    fontSize = WuppTextSize.Caption
                                )
                            }
                        }
                    }
                }

                if (activeUri.startsWith("file:")) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomIn,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Zoom (${String.format("%.1f", activeScale)}x) · drag preview to pan",
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label
                                )
                            }
                            if (activeScale != 1f || activeOffsetX != 0f || activeOffsetY != 0f) {
                                Text(
                                    text = stringResource(R.string.wallpaper_reset_fit),
                                    color = colors.brightGreen,
                                    fontSize = WuppTextSize.Label,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { updatePosition(1f, 0f, 0f) }
                                )
                            }
                        }
                        Slider(
                            value = activeScale.coerceIn(1f, 3f),
                            onValueChange = { scaleVal ->
                                updatePosition(scaleVal, activeOffsetX, activeOffsetY)
                            },
                            valueRange = 1f..3f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.brightGreen,
                                activeTrackColor = colors.accentGreen,
                                inactiveTrackColor = colors.divider
                            )
                        )
                        Text(
                            text = appString(R.string.theme_picker_overlay_dimness, (activeDim * 100).toInt()),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                        Slider(
                            value = activeDim.coerceIn(0f, 0.75f),
                            onValueChange = { dimVal ->
                                if (supportsPerChat && editThisChat) {
                                    onChatDimChange?.invoke(dimVal)
                                } else {
                                    onDimChange(dimVal)
                                }
                            },
                            valueRange = 0f..0.75f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.brightGreen,
                                activeTrackColor = colors.accentGreen,
                                inactiveTrackColor = colors.divider
                            )
                        )
                    }
                } else if (activeUri.isBlank() || activeUri.startsWith("preset:")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.ui_theme_picker_show_doodle_overlay),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.Body
                        )
                        Switch(
                            checked = activeShowDoodle,
                            onCheckedChange = { checked ->
                                if (supportsPerChat && editThisChat) {
                                    onToggleChatDoodle?.invoke(checked)
                                } else {
                                    onToggleDoodle(checked)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = colors.accentGreen
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_done), color = colors.brightGreen, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
