package com.wupp.next

import androidx.compose.foundation.*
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
import androidx.compose.ui.text.font.FontWeight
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
fun Conversation(model: InboxModel, state: AccountState, chat: Chat, back: () -> Unit, picker: () -> Unit) {
    val key = ThreadKey(state.account.id, chat.id)
    var limit by remember { mutableIntStateOf(50) }
    // Null until the first page arrives, so "not loaded" never looks like "not found".
    val loaded by remember(key, limit) { model.history(key, limit) }.collectAsStateWithLifecycle(null)
    val history = loaded.orEmpty()
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var menu by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val members = remember(history) { history.filterNot { it.mine }.map { it.author }.distinct().take(5) }
    if (notice != null) {
        AlertDialog(onDismissRequest = { notice = null }, title = { Text(notice.orEmpty()) },
            text = { Text("This local preview supports text messages and replies only.") },
            confirmButton = { TextButton({ notice = null }) { Text("OK") } })
    }
    var searching by remember { mutableStateOf(false) }
    val search = remember { TextFieldState() }
    val query = search.text.toString()
    val visible = remember(history, query) {
        if (query.isBlank()) history else history.filter { it.text.contains(query, true) }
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
    DisposableEffect(key) {
        onDispose {
            flushDraft()
            keyboard?.hide()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { flushDraft() }
    LaunchedEffect(key, chat.unread) { if (chat.unread > 0) model.markRead(key) }
    LaunchedEffect(history.firstOrNull()?.id) {
        if (history.firstOrNull()?.mine == true && query.isEmpty()) list.scrollToItem(0)
    }
    fun setReply(id: String?) {
        if (!saving) { reply = id; if (id != null) focus.requestFocus() }
    }
    Column(Modifier.fillMaxSize()) {
        if (searching) SearchBar(search) { search.edit { replace(0, length, "") }; searching = false }
        else Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            .heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
            if (chat.groupChat) {
                Column(Modifier.padding(horizontal = 92.dp).clickable(onClick = picker),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                        members.forEach { name ->
                            Box(Modifier.background(colors.surfaceContainer, CircleShape).padding(2.dp)) {
                                Avatar(name, 32)
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(chat.title, style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.account.label + if (state.online) "" else " · Offline",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 96.dp).clickable(onClick = picker),
                    verticalAlignment = Alignment.CenterVertically) {
                    Avatar(chat.title, 40)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(chat.title, style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(state.account.label + if (state.online) "" else " · Offline",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            IconButton(back, Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to chats")
            }
            Row(Modifier.align(Alignment.CenterEnd)) {
                FilledTonalIconButton({ searching = true }, colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer
                )) { Icon(Icons.Rounded.Search, "Search messages") }
                Box {
                    FilledTonalIconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Chat menu") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(if (chat.pinned) "Unpin" else "Pin") },
                            { model.pin(key); menu = false })
                        DropdownMenuItem({ Text("Accounts") }, { menu = false; picker() })
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 4.dp)
            .clip(RoundedCornerShape(WuppRadius.Sheet)).background(colors.surface)) {
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, state = list,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)) {
                itemsIndexed(visible, key = { _, m -> m.id }) { index, message ->
                    val first = visible.getOrNull(index + 1)?.author != message.author
                    val last = visible.getOrNull(index - 1)?.author != message.author
                    Bubble(message, chat.groupChat, first, last,
                        onRetry = { model.retry(key, message.id) },
                        onReply = { setReply(message.id) })
                }
                if (history.size == limit) {
                    item { TextButton({ limit += 50 }) { Text("Load earlier messages") } }
                }
            }
            if (query.isNotBlank() && visible.isEmpty()) Text("No matching messages", Modifier.align(Alignment.Center))
            val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
            if (scrolled) Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                RoundAction(Icons.Rounded.KeyboardArrowDown, "Latest message") {
                    scope.launch { list.animateScrollToItem(0) }
                }
            }
        }
        val hasText by remember { derivedStateOf { text.text.isNotBlank() } }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(colors.secondaryContainer)
                .clickable { notice = "Attachments" }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, "Attachments", tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(if (reply == null) 28.dp else 24.dp))
                .background(colors.surfaceContainerHigh)) {
                if (reply != null) {
                    Box(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp)) {
                        Quote(quoted?.author ?: "Reply", quoted?.text ?: "Earlier message", LocalWaColors.current)
                        IconButton({ setReply(null) }, Modifier.align(Alignment.TopEnd).size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Cancel reply", Modifier.size(16.dp))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 7.dp),
                    contentAlignment = Alignment.CenterStart) {
                    BasicTextField(text, Modifier.fillMaxWidth().focusRequester(focus)
                        .semantics { contentDescription = "Message" }, readOnly = saving,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                        decorator = { field ->
                            Box {
                                if (text.text.isEmpty()) Text("Message", color = colors.onSurfaceVariant)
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
                .clickable(interactionSource = interaction, indication = ripple(), enabled = !saving) {
                    if (!hasText) notice = "Voice notes"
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
                if (hasText) Icon(Icons.AutoMirrored.Rounded.Send, "Send as " + state.account.label, tint = colors.onPrimary)
                else Icon(Icons.Rounded.Mic, "Voice note", tint = colors.onPrimary)
            }
        }
    }
}
