package com.wa.beastclient.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.haptics.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.wa.beastclient.ui.haptics.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.ui.components.trackMediaOrigin
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.motion.LocalScreenSettled
import com.wa.beastclient.ui.motion.awaitScreenSettled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Space between album tiles. */
private val AlbumGap = 3.dp

/** Inner corners of each tile; the outer corners follow the bubble. */
private val AlbumTileCorner = 6.dp

/** Most tiles drawn in the chat; the last one says how many more there are. */
private const val ALBUM_VISIBLE_TILES = 4

/** What an album needs from the chat, per photo or video. */
internal data class MediaAlbumActions(
    val isSelectionMode: Boolean,
    val isSelected: (String) -> Boolean,
    val isDownloading: (String) -> Boolean,
    val downloadFailed: (String) -> Boolean,
    val reactionFor: (MessageEntity) -> String,
    val onOpen: (MessageEntity) -> Unit,
    val onLongPress: (MessageEntity) -> Unit,
    val onToggleSelect: (MessageEntity) -> Unit,
    val onRequestDownload: (MessageEntity) -> Unit,
    val onAutoRequestDownload: (MessageEntity) -> Unit,
    val onShowAll: () -> Unit,
    val onTileBounds: (String, Rect) -> Unit
)

private fun MessageEntity.isVideoItem(): Boolean =
    msgType == "VIDEO" || mimeType.startsWith("video/", ignoreCase = true)

/**
 * Photos and videos one person sent together, as one grid in the chat:
 * two side by side, three as one tall and two stacked, four or more as a 2 × 2 grid whose last
 * tile shows "+N" and opens the whole album. Each tile opens, selects and downloads on its own.
 *
 * @param items the album, oldest first (reading order)
 */
@Composable
internal fun MediaAlbumGrid(
    items: List<MessageEntity>,
    width: Dp,
    shape: Shape,
    actions: MediaAlbumActions,
    meta: @Composable () -> Unit
) {
    val side = (width - AlbumGap) / 2
    val total = items.size
    val extra = total - ALBUM_VISIBLE_TILES + 1
    @Composable
    fun tile(position: Int, w: Dp, h: Dp) {
        val item = items[position]
        val isOverflowTile = position == ALBUM_VISIBLE_TILES - 1 && extra > 1
        AlbumTile(
            msg = item,
            position = position,
            total = total,
            actions = actions,
            onTapOverride = if (isOverflowTile) actions.onShowAll else null,
            modifier = Modifier.width(w).height(h)
        ) {
            if (isOverflowTile) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+${extra}",
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        color = Color.White
                    )
                }
            }
        }
    }
    Box(
        modifier = Modifier
            .width(width)
            .clip(shape)
    ) {
        when (total) {
            2 -> Row(horizontalArrangement = Arrangement.spacedBy(AlbumGap)) {
                tile(0, side, side * 1.25f)
                tile(1, side, side * 1.25f)
            }
            3 -> Row(horizontalArrangement = Arrangement.spacedBy(AlbumGap)) {
                tile(0, side, side * 2 + AlbumGap)
                Column(verticalArrangement = Arrangement.spacedBy(AlbumGap)) {
                    tile(1, side, side)
                    tile(2, side, side)
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(AlbumGap)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AlbumGap)) {
                    tile(0, side, side)
                    tile(1, side, side)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(AlbumGap)) {
                    tile(2, side, side)
                    tile(3, side, side)
                }
            }
        }
        // How many photos and videos, and a way to see them all.
        AlbumCountChip(
            items = items,
            onClick = { if (!actions.isSelectionMode) actions.onShowAll() },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        )
        // Time and receipt over a soft scrim, like a single photo.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(44.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 6.dp)
        ) {
            meta()
        }
    }
}

@Composable
private fun AlbumCountChip(items: List<MessageEntity>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = albumCountLabel(items)
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
            .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.PhotoLibrary,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = items.size.toString(),
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = Color.White
        )
    }
}

/** "5 photos", "2 videos" or "7 items" when they're mixed. */
@Composable
internal fun albumCountLabel(items: List<MessageEntity>): String {
    val videos = items.count { it.isVideoItem() }
    val photos = items.size - videos
    return when {
        videos == 0 -> pluralStringResource(R.plurals.media_album_photos, photos, photos)
        photos == 0 -> pluralStringResource(R.plurals.media_album_videos, videos, videos)
        else -> pluralStringResource(R.plurals.media_album_items, items.size, items.size)
    }
}

/**
 * One photo or video of an album: its picture (or the blurred preview until it's downloaded),
 * a play mark and length for videos, a download button, its reactions, and a check when
 * selected. Selected tiles shrink a little, as in a photo gallery.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTile(
    msg: MessageEntity,
    position: Int,
    total: Int,
    actions: MediaAlbumActions,
    modifier: Modifier = Modifier,
    tileShape: Shape = RoundedCornerShape(AlbumTileCorner),
    onTapOverride: (() -> Unit)? = null,
    overlay: @Composable () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val localFile = remember(msg.localMediaPath) {
        msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { p -> File(p).takeIf { it.exists() && it.length() > 0L } }
    }
    val isVideo = msg.isVideoItem()
    val downloading = actions.isDownloading(msg.id)
    val failed = actions.downloadFailed(msg.id)
    val previewKey = localFile?.let { mediaPreviewCacheKey(it.absolutePath, isVideo) }
    val settled = LocalScreenSettled.current
    val preview by produceState(
        initialValue = previewKey?.let { MediaPreviewCache.get(it)?.bitmap },
        key1 = localFile?.absolutePath,
        key2 = isVideo
    ) {
        if (localFile != null && value == null) {
            awaitScreenSettled(settled)
            value = withContext(Dispatchers.IO) {
                runCatching { loadMediaPreviewMeta(localFile.absolutePath, isVideo).bitmap }.getOrNull()
            }
        }
    }
    val context = LocalContext.current
    val needsThumb = preview == null
    val thumb by produceState(
        initialValue = if (needsThumb) MediaThumbs.cachedBlurred(msg.id) else null,
        msg.id,
        needsThumb
    ) {
        if (needsThumb && value == null) {
            value = withContext(Dispatchers.IO) { MediaThumbs.loadBlurred(context, msg.id) }
        }
    }
    // Photos download on their own, as single photos do; videos wait for a tap.
    LaunchedEffect(msg.id, localFile != null) {
        if (localFile == null && !isVideo && !downloading && !failed) actions.onAutoRequestDownload(msg)
    }
    val selected = actions.isSelected(msg.id)
    val inset by animateFloatAsState(
        targetValue = if (selected) 0.88f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "album_tile_select"
    )
    val description = stringResource(
        if (isVideo) R.string.media_album_video_n_of_total else R.string.media_album_photo_n_of_total,
        position + 1,
        total
    )
    Box(
        modifier = modifier
            .onGloballyPositioned { actions.onTileBounds(msg.id, it.boundsInRoot()) }
            .trackMediaOrigin(msg.id)
            .clip(tileShape)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest)
            .combinedClickable(
                onClick = {
                    when {
                        actions.isSelectionMode -> actions.onToggleSelect(msg)
                        onTapOverride != null -> onTapOverride()
                        localFile != null -> actions.onOpen(msg)
                        else -> actions.onRequestDownload(msg)
                    }
                },
                onLongClick = { actions.onLongPress(msg) }
            )
            .semantics {
                contentDescription = description
                this.selected = selected
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = inset
                    scaleY = inset
                    clip = true
                    shape = RoundedCornerShape(if (selected) 12.dp else 0.dp)
                }
        ) {
            val picture = preview ?: thumb
            if (picture != null) {
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (localFile == null) {
                // Not on the phone yet: one round button, or progress while it comes in.
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (downloading) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    } else {
                        Icon(
                            imageVector = if (failed) Icons.Rounded.Refresh else Icons.Rounded.Download,
                            contentDescription = null,
                            tint = if (failed) Color(0xFFFFB74D) else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            } else if (isVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
            if (isVideo && msg.durationSec > 0) {
                Text(
                    text = formatVideoDuration(msg.durationSec),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
            val reaction = actions.reactionFor(msg)
            if (reaction.isNotBlank()) {
                Text(
                    text = reaction,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            overlay()
        }
        if (actions.isSelectionMode) {
            // Gallery-style check: filled when picked, an empty ring when not.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) scheme.primary else Color.Black.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
                } else {
                    Box(modifier = Modifier.size(18.dp).border(2.dp, Color.White, CircleShape))
                }
            }
        }
    }
}

/**
 * The whole album in a bottom sheet: every photo and video in a grid, with buttons to select
 * them all (then forward, star or delete them from the selection bar), save them all, or
 * download the ones that aren't on the phone yet.
 *
 * @param items the album, oldest first
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediaAlbumSheet(
    items: List<MessageEntity>,
    subtitle: String,
    actions: MediaAlbumActions,
    onSelectAll: () -> Unit,
    onSaveAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    // Checked once per change of the album, not on every frame of the sheet.
    val missing = remember(items) {
        items.count { item ->
            item.localMediaPath.isNullOrBlank() || !File(item.localMediaPath).let { it.exists() && it.length() > 0L }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = albumCountLabel(items),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onSelectAll, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.media_album_select_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (missing > 0) {
                    OutlinedButton(onClick = onDownloadAll, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.media_album_download_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    OutlinedButton(onClick = onSaveAll, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.media_album_save_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(AlbumGap),
            verticalArrangement = Arrangement.spacedBy(AlbumGap),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
        ) {
            items(items.size, key = { items[it].id }) { i ->
                AlbumTile(
                    msg = items[i],
                    position = i,
                    total = items.size,
                    actions = actions,
                    tileShape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
            }
        }
    }
}
