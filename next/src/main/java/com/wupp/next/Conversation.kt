package com.wupp.next

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Conversation(
    model: InboxModel, state: AccountState, chat: Chat, unread: Int, active: Boolean,
    back: () -> Unit, picker: () -> Unit,
) {
    val key = ThreadKey(state.account.id, chat.id)
    val initialUnread = rememberSaveable { chat.unread }
    var limit by rememberSaveable { mutableIntStateOf(initialUnread.coerceIn(50, 500)) }
    // Null until the first page arrives, so "not loaded" never looks like "not found".
    val loaded by remember(key, limit) { model.history(key, limit) }.collectAsStateWithLifecycle(null)
    val history = loaded.orEmpty()
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var marker by rememberSaveable { mutableStateOf<String?>(null) }
    var anchored by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val estimate = with(androidx.compose.ui.platform.LocalDensity.current) { 88.dp.roundToPx() }
    LaunchedEffect(loaded) {
        val page = loaded ?: return@LaunchedEffect
        if (!anchored) {
            marker = firstUnreadId(page, initialUnread)
            anchored = true
            val index = page.indexOfFirst { it.id == marker }
            if (index > 0) list.scrollToUnreadLine(index, estimate)
        }
    }
    var notice by remember { mutableStateOf<Int?>(null) }
    val members = remember(history) { history.filterNot { it.mine }.map { it.author }.distinct().take(5) }
    notice?.let { title ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Text(stringResource(title)) },
            text = { Text(stringResource(if (state.account.live) R.string.link_scope else R.string.preview_text_only)) },
            confirmButton = { TextButton({ notice = null }) { Text(stringResource(R.string.common_ok)) } })
    }
    var searching by remember { mutableStateOf(false) }
    val query = remember { TextFieldState() }
    var highlighted by remember { mutableStateOf<String?>(null) }
    fun closeSearch() {
        searching = false
        query.edit { replace(0, length, "") }
        highlighted = null
    }
    val text = remember { TextFieldState(chat.draft) }
    var reply by remember { mutableStateOf(chat.replyTo) }
    var saving by remember { mutableStateOf(false) }
    val quoted = history.find { it.id == reply }
    // Drop a reply whose message was deleted, or expired while the whole chat is loaded.
    LaunchedEffect(loaded, reply) {
        val all = loaded ?: return@LaunchedEffect
        val target = all.find { it.id == reply }
        if (reply != null && (target?.revoked == true || (target == null && all.size < limit))) reply = null
    }
    // Keep typing local. Flush on navigation or backgrounding even inside the debounce window.
    var lastDraft by remember { mutableStateOf(chat.draft to chat.replyTo) }
    fun flushDraft() {
        val current = text.text.toString() to reply
        if (!saving && lastDraft != current) {
            model.draft(key, current.first, current.second)
            lastDraft = current
        }
    }
    LaunchedEffect(key) {
        snapshotFlow { text.text.toString() to reply }.collectLatest {
            delay(250)
            flushDraft()
        }
    }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // An outgoing page is still drawn for the back animation. Stop editing on navigation.
    DisposableEffect(key, active) {
        onDispose {
            if (active) {
                flushDraft()
                keyboard?.hide()
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { flushDraft() }
    LaunchedEffect(key, active, chat.unread) { if (active && chat.unread > 0) model.markRead(key) }
    var newest by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(history.firstOrNull()?.id) {
        val latest = history.firstOrNull() ?: return@LaunchedEffect
        val previous = newest
        newest = latest.id
        if (previous != null && latest.mine && query.text.isEmpty()) list.scrollToItem(0)
    }
    fun setReply(id: String?) {
        if (active && !saving) { reply = id; if (id != null) focus.requestFocus() }
    }
    Column(Modifier.fillMaxSize()) {
        ChatHeader(chat, state, members, unread,
            back = { if (searching) closeSearch() else back() }, picker = picker,
            search = { if (searching) closeSearch() else searching = true },
            voice = { notice = R.string.chat_voice_call }, pin = { model.pin(key) })
        AnimatedVisibility(searching) {
            ChatSearch(query, history, jump = { id ->
                if (searching) highlighted = id
            }, close = ::closeSearch)
        }
        LaunchedEffect(highlighted) {
            val id = highlighted ?: return@LaunchedEffect
            val index = history.indexOfFirst { it.id == id }
            if (index >= 0) {
                list.animateScrollToItem(index)
                if (!searching) {
                    delay(1200)
                    highlighted = null
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 4.dp)
            .clip(RoundedCornerShape(WuppRadius.Sheet)).background(colors.surface)) {
            ChatWallpaper()
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, state = list,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 12.dp)) {
                itemsIndexed(history, key = { _, m -> m.id }) { index, message ->
                    val older = history.getOrNull(index + 1)
                    val day = remember(message.time, zone) { message.time.localDate(zone) }
                    val showDate = if (older == null) history.size < limit else older.time.localDate(zone) != day
                    val showUnread = message.id == marker && !message.revoked
                    val first = !message.groupsWith(older, zone) || showUnread
                    val newer = history.getOrNull(index - 1)
                    val last = !message.groupsWith(newer, zone) || (marker != null && newer?.id == marker)
                    val highlight by animateColorAsState(
                        if (message.id == highlighted) colors.primary.copy(alpha = .24f) else Color.Transparent,
                        tween(360), label = "search_match")
                    Column(Modifier.fillMaxWidth().animateItem(fadeInSpec = tween(200),
                        placementSpec = null, fadeOutSpec = null).background(highlight)) {
                        if (showDate) DateHeaderPill(day)
                        if (showUnread) UnreadMessagesDividerPill(initialUnread)
                        Bubble(message, chat.groupChat, first, last,
                            onRetry = { model.retry(key, message.id) },
                            onReply = if (state.account.live) null else ({ setReply(message.id) }),
                            onQuote = { id -> highlighted = id })
                    }
                }
                if (history.size == limit) {
                    item { TextButton({ limit += 50 }) { Text("Load earlier messages") } }
                }
            }
            FloatingScrollDate(list, history, zone)
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                ScrollToLatestFab(list, hidden = false) { scope.launch { list.animateScrollToItem(0) } }
            }
        }
        val hasText by remember { derivedStateOf { text.text.isNotBlank() } }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom) {
            ChatButton(Icons.Rounded.Add, stringResource(R.string.chat_attach),
                colors.secondaryContainer, colors.onSecondaryContainer, 56.dp) { notice = R.string.attachments }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(if (reply == null) 28.dp else 24.dp))
                .background(colors.surfaceContainerHigh)) {
                if (reply != null) {
                    Box(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp)) {
                        Quote(quoted?.author ?: stringResource(R.string.ui_full_screen_media_viewer_reply),
                            quoted?.text ?: "Earlier message", LocalWaColors.current, composer = true)
                        IconButton({ setReply(null) }, Modifier.align(Alignment.TopEnd).padding(4.dp).size(21.dp)
                            .background(Color.Black.copy(alpha = .56f), CircleShape)) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.chat_cancel_reply), Modifier.size(13.dp), tint = Color.White)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 7.dp),
                    contentAlignment = Alignment.CenterStart) {
                    val label = stringResource(R.string.chat_input_placeholder)
                    BasicTextField(text, Modifier.fillMaxWidth().focusRequester(focus)
                        .semantics { contentDescription = label }, readOnly = !active || saving,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface,
                            fontSize = WuppTextSize.Title, lineHeight = 20.5.sp),
                        cursorBrush = SolidColor(colors.primary),
                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                        decorator = { field ->
                            Box {
                                if (text.text.isEmpty()) Text(
                                    stringResource(R.string.chat_input_placeholder_from_account, state.account.label),
                                    color = colors.onSurfaceVariant, fontSize = WuppTextSize.Title,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                field()
                            }
                        })
                }
            }
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val corner by androidx.compose.animation.core.animateDpAsState(
                if (pressed) 28.dp else 18.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "composer")
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(corner)).background(colors.primary)
                .clickable(interactionSource = interaction, indication = ripple(), enabled = active && !saving) {
                    if (!hasText) notice = R.string.chat_record_voice_note
                    else if (!saving) {
                        saving = true
                        model.send(key, text.text.toString(), reply) { committed ->
                            if (committed) {
                                text.edit { replace(0, length, "") }
                                reply = null
                                lastDraft = "" to null
                            }
                            saving = false
                            if (!committed) flushDraft()
                        }
                    }
                }, contentAlignment = Alignment.Center) {
                val motion = MaterialTheme.motionScheme
                AnimatedContent(hasText, transitionSpec = {
                    (scaleIn(motion.fastSpatialSpec(), initialScale = .78f) + fadeIn(motion.fastEffectsSpec())) togetherWith
                        (scaleOut(motion.fastEffectsSpec(), targetScale = .78f) + fadeOut(motion.fastEffectsSpec()))
                }, label = "composer_right_actions") { sending ->
                    if (sending) Icon(Icons.AutoMirrored.Rounded.Send,
                        stringResource(R.string.send_as, state.account.label), tint = colors.onPrimary)
                    else Icon(Icons.Rounded.Mic, stringResource(R.string.chat_record_voice_note), tint = colors.onPrimary)
                }
            }
        }
    }
}
