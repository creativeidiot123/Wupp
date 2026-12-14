package com.wupp.next

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private const val STATUS_SHOWN_MS = 5_000

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdatesPage(threads: List<StatusThread>, showAccount: Boolean, picker: () -> Unit, open: (StatusThread) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (recent, viewed) = remember(threads) { threads.partition { it.unseen } }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.End, Alignment.CenterVertically) {
                HomeHeaderButton(picker, "Accounts") { Icon(Icons.Rounded.ManageAccounts, null) }
            }
            Text(stringResource(R.string.updates), style = MaterialTheme.typography.displaySmallEmphasized)
        }
        LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(scheme.surface), contentPadding = PaddingValues(top = 8.dp, bottom = 110.dp)) {
            if (threads.isEmpty()) item("empty") {
                Text(stringResource(R.string.updates_empty), Modifier.padding(24.dp), color = scheme.onSurfaceVariant)
            }
            for ((title, group) in listOf(R.string.updates_recent to recent, R.string.updates_viewed to viewed)) {
                if (group.isEmpty()) continue
                item(title) {
                    Text(stringResource(title), Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant)
                }
                items(group, key = { it.account.id + "/" + it.author }) { thread ->
                    StatusRow(thread, showAccount, Modifier.animateItem()) { open(thread) }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(thread: StatusThread, showAccount: Boolean, modifier: Modifier, open: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fresh = thread.items.count { !it.seen }
    val detail = buildString {
        append(clock(thread.latest))
        if (showAccount) append(" · ").append(thread.account.label)
    }
    val news = if (fresh > 0) pluralStringResource(R.plurals.updates_new, fresh, fresh) else null
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(WuppRadius.Large))
        .let { if (showAccount) it.accountEdgeStripe(accountColor(thread.account)) else it }
        .clickable(onClick = open)
        .semantics(mergeDescendants = true) { if (news != null) stateDescription = news }
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // The ring is the only unseen cue besides the section, so seen rings stay visible but quiet.
        Box(Modifier.size(56.dp).border(2.5.dp, if (thread.unseen) scheme.primary else scheme.outlineVariant,
            CircleShape).padding(5.dp)) {
            Avatar(thread.author, 46)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(thread.author, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

// Shows one person's updates in order. Tap the end side for next, the start side for previous,
// and hold to pause. Each update is marked seen when it appears.
@Composable
fun StatusViewer(thread: StatusThread, showAccount: Boolean, see: (Status) -> Unit, close: () -> Unit) {
    val items = thread.items
    var index by rememberSaveable(thread.key) { mutableIntStateOf(thread.startIndex) }
    val current = items.getOrNull(index)
    // An update can expire or be deleted while open.
    if (current == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val progress = remember(current.id) { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun step(forward: Boolean) {
        when {
            forward && index < items.lastIndex -> index++
            forward -> close()
            index > 0 -> index--
        }
    }
    LaunchedEffect(current.id) { if (!current.seen) see(current) }
    LaunchedEffect(current.id, held) {
        if (held) return@LaunchedEffect
        val left = ((1f - progress.value) * STATUS_SHOWN_MS).toInt()
        progress.animateTo(1f, tween(left, easing = LinearEasing))
        step(forward = true)
    }
    BackHandler(onBack = close)
    val background = Color(current.background)
    val content = background.contrastingContentColor()
    Box(Modifier.fillMaxSize().background(background).pointerInput(items.size, rtl) {
        detectTapGestures(
            onPress = { held = true; tryAwaitRelease(); held = false },
            onTap = { offset -> step(forward = (offset.x > size.width / 3) != rtl) },
        )
    }.safeDrawingPadding()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEachIndexed { i, item ->
                    val filled = when { i < index -> 1f; i == index -> progress.value; else -> 0f }
                    LinearProgressIndicator({ filled }, Modifier.weight(1f).height(3.dp), color = content,
                        trackColor = content.copy(alpha = .35f), gapSize = 0.dp, drawStopIndicator = {})
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.close), tint = content)
                }
                Avatar(thread.author, 36)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(thread.author, color = content, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(clock(current.time) + if (showAccount) " · " + thread.account.label else "",
                        color = content.copy(alpha = .8f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text(current.text, Modifier.align(Alignment.Center).padding(32.dp), color = content,
            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    }
}
