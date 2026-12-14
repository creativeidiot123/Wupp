package com.wupp.next

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.lerp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import kotlin.math.roundToInt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun clock(time: Long): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    return remember(time, is24) {
        Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a"))
    }
}

@Composable
fun SearchBar(query: androidx.compose.foundation.text.input.TextFieldState, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp).height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        HomeHeaderButton(close, "Close search") {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(22.dp))
        }
        Row(Modifier.weight(1f).padding(8.dp).height(56.dp).clip(CircleShape)
            .background(colors.surfaceContainerHigh).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            BasicTextField(query, Modifier.weight(1f).focusRequester(focus)
                .semantics { contentDescription = "Search" }, lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                decorator = { field ->
                    Box {
                        if (query.text.isEmpty()) Text("Search", color = colors.onSurfaceVariant)
                        field()
                    }
                })
            if (query.text.isNotEmpty()) Box(Modifier.size(20.dp).clip(CircleShape)
                .background(colors.onSurfaceVariant.copy(alpha = .28f))
                .clickable { query.edit { replace(0, length, "") } }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Clear search", Modifier.size(13.dp), tint = colors.surface)
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = close)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Inbox(
    accounts: List<AccountState>, selected: String?, select: (String?) -> Unit,
    picker: () -> Unit, pin: (ThreadKey) -> Unit, activeThread: ThreadKey?, settings: () -> Unit,
    open: (ThreadKey) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val search = rememberTextFieldState()
    val query = search.text.toString()
    var searching by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var showUnread by rememberSaveable { mutableStateOf(false) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var newChat by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<InboxRow?>(null) }
    val rows = remember(accounts, selected) { inbox(accounts, selected) }
    val visible = remember(rows, query, filter) { filterRows(rows, filter, query) }
    val list = rememberLazyListState()
    val header = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var lastScope by rememberSaveable { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (lastScope != selected) {
            lastScope = selected
            list.scrollToItem(0)
        }
    }
    BackHandler(selection != null) { selection = null }
    Column(Modifier.fillMaxSize().nestedScroll(header.nestedScrollConnection)) {
        val target = selection
        if (target != null) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton({ selection = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Clear selection") }
                Text("1 selected", Modifier.weight(1f), fontSize = WuppTextSize.Headline)
                IconButton({ pin(target.key); selection = null }) {
                    Icon(painterResource(R.drawable.ic_pin), if (target.chat.pinned) "Unpin" else "Pin")
                }
            }
        } else if (searching) {
            SearchBar(search) { search.edit { replace(0, length, "") }; searching = false }
        } else {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.spacedBy(8.dp, Alignment.End),
                    Alignment.CenterVertically) {
                    Text("Chats", Modifier.weight(1f).graphicsLayer {
                        val fraction = header.state.collapsedFraction
                        alpha = ((fraction - .5f) * 2f).coerceIn(0f, 1f)
                        translationY = (1f - fraction) * 12.dp.toPx()
                    }, style = MaterialTheme.typography.headlineSmallEmphasized)
                    HomeHeaderButton({ searching = true }, "Search chats",
                        tone = colors.secondaryContainer to colors.onSecondaryContainer) {
                        Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp))
                    }
                    HomeHeaderButton({ newChat = true }, "New chat", highlighted = true) {
                        Icon(Icons.Rounded.Add, null)
                    }
                    Box {
                        HomeHeaderButton({ menu = true }, "Menu",
                            tone = colors.tertiaryContainer to colors.onTertiaryContainer) {
                            Icon(Icons.Rounded.MoreVert, null)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("New chat") }, { menu = false; newChat = true },
                                leadingIcon = { Icon(Icons.Rounded.ChatBubbleOutline, null) })
                            DropdownMenuItem({ Text("Accounts") }, { menu = false; picker() },
                                leadingIcon = { Icon(Icons.Rounded.ManageAccounts, null) })
                            DropdownMenuItem({ Text("Settings") }, { menu = false; settings() },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null) })
                            DropdownMenuItem({ Text("Edit filters") }, { menu = false; edit = true },
                                leadingIcon = { Icon(Icons.Rounded.Tune, null) })
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                    val child = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    val height = (child.height + header.state.heightOffset).roundToInt().coerceIn(0, child.height)
                    layout(child.width, height) { child.place(0, height - child.height) }
                }.graphicsLayer { alpha = (1f - header.state.collapsedFraction * 1.6f).coerceIn(0f, 1f) }) {
                    Text("Chats", Modifier.onSizeChanged { header.state.heightOffsetLimit = -it.height.toFloat() },
                        style = MaterialTheme.typography.displaySmallEmphasized)
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(colors.surface), state = list, contentPadding = PaddingValues(bottom = 110.dp)) {
            item("filters") {
                val segments = buildList {
                    for (option in listOf(Filter.Groups, Filter.People, Filter.Unread)) {
                        if (option == Filter.Unread && !showUnread) continue
                        val active = option == filter
                        add(HomeFilterSegment(option.name, option.label, active,
                            onClick = { filter = if (active) Filter.All else option },
                            hasNew = filterRows(rows, option, "").any { it.chat.unread > 0 },
                            tone = if (option == Filter.Unread) null else colors.tertiary to colors.onTertiary))
                    }
                    for (state in accounts) {
                        val account = state.account
                        val active = selected == account.id
                        val tint = accountColor(account)
                        add(HomeFilterSegment(account.id, account.label, active,
                            onClick = { select(if (active) null else account.id) },
                            hasNew = state.unread > 0, tone = tint to tint.contrastingContentColor()))
                    }
                }
                HomeFilterBar(segments, reducedMotion = false, onEditFilters = { edit = true })
            }
            if (visible.isEmpty()) item("empty") {
                Text(if (query.isNotBlank()) "No matching chats" else "No chats here",
                    Modifier.padding(24.dp), color = colors.onSurfaceVariant)
            }
            items(visible, key = { it.account.id + "/" + it.chat.id }) { row ->
                val active = selection?.key == row.key
                ChatRow(row, active, activeThread == row.key,
                    Modifier.animateItem(), open = {
                        if (selection == null) open(row.key) else selection = if (active) null else row
                    }, select = { selection = if (active) null else row })
            }
        }
    }
    if (edit) ModalBottomSheet(onDismissRequest = { edit = false }) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("Edit filters", style = MaterialTheme.typography.headlineSmall)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Unread", Modifier.weight(1f))
                Switch(showUnread, { showUnread = it; if (!it && filter == Filter.Unread) filter = Filter.All })
            }
            TextButton({ edit = false; picker() }) { Text("Accounts") }
        }
    }
    if (newChat) ModalBottomSheet(onDismissRequest = { newChat = false }) {
        Text("New chat", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
        LazyColumn {
            items(rows.filterNot { it.chat.groupChat }.sortedBy { it.chat.title }) { row ->
                ListItem(headlineContent = { Text(row.chat.title) }, supportingContent = { Text(row.account.label) },
                    leadingContent = { Avatar(row.chat.title, 42) }, modifier = Modifier.clickable {
                        newChat = false
                        open(row.key)
                    })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatRow(
    row: InboxRow, selected: Boolean, openInPane: Boolean, modifier: Modifier,
    open: () -> Unit, select: () -> Unit
) {
    val (account, summary, online) = row
    val chat = summary.chat
    val delivery = summary.latestDelivery
    val scheme = MaterialTheme.colorScheme
    val unread = chat.unread > 0
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val progress by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "row")
    val bg = when {
        selected -> scheme.secondaryContainer
        openInPane -> scheme.surfaceContainerHighest
        unread -> scheme.primary.copy(alpha = .10f)
        else -> Color.Transparent
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp)
        .graphicsLayer {
            scaleX = 1f - .015f * progress
            scaleY = scaleX
            clip = true
            shape = RoundedCornerShape(if (selected || unread) WuppRadius.Large
                else lerp(WuppRadius.XSmall, WuppRadius.Large, progress.coerceIn(0f, 1f)))
        }.background(bg).accountEdgeStripe(accountColor(account))
        .semantics { stateDescription = account.label + if (online) "" else " offline" }
        .combinedClickable(interactionSource = interaction, indication = ripple(),
            onClick = open, onLongClick = select, onLongClickLabel = "Select")
        .heightIn(min = 71.dp).padding(horizontal = 12.dp, vertical = 9.5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val kind = when {
            unread && chat.groupChat -> ChatAvatarKind.UNREAD_GROUP
            unread -> ChatAvatarKind.UNREAD
            chat.groupChat -> ChatAvatarKind.GROUP
            else -> ChatAvatarKind.NO_PHOTO
        }
        Box(Modifier.size(48.dp)) {
            GeneratedAvatarPlaceholder(chat.id, if (chat.groupChat) AvatarPlaceholderGlyph.GROUP else AvatarPlaceholderGlyph.PERSON,
                48.dp, Modifier.clip(rememberChatAvatarShape(selected, kind)))
            if (selected) Icon(Icons.Rounded.Check, "Selected",
                Modifier.align(Alignment.BottomEnd).size(21.dp).background(scheme.primary, CircleShape)
                    .border(2.dp, scheme.secondaryContainer, CircleShape).padding(4.dp), tint = scheme.onPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, Modifier.weight(1f), style = if (unread)
                    MaterialTheme.typography.titleMediumEmphasized.copy(fontWeight = FontWeight.Bold)
                    else MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(12.dp))
                Text(clock(chat.updated), style = if (unread) MaterialTheme.typography.labelMediumEmphasized
                    else MaterialTheme.typography.labelMedium, color = if (unread) scheme.primary else scheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val draft = chat.draft.isNotBlank()
                val outgoing = delivery != null && delivery != Delivery.Incoming
                if (!draft && outgoing) {
                    if (delivery == Delivery.Failed) {
                        Icon(Icons.Rounded.ErrorOutline, "Failed", Modifier.size(16.dp), tint = scheme.error)
                    } else {
                        ReceiptGlyph(receiptLevelOf(delivery.name), scheme.onSurfaceVariant, delivery.name)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(buildAnnotatedString {
                    if (draft) {
                        withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.Medium)) { append("Draft: ") }
                        append(chat.draft)
                    } else {
                        if (chat.groupChat && !outgoing && summary.lastAuthor != null) append(summary.lastAuthor + ": ")
                        append(summary.lastText.orEmpty())
                    }
                }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = if (unread && !draft) scheme.onSurface else scheme.onSurfaceVariant)
                if (!online) Icon(Icons.Rounded.CloudOff, "Offline", Modifier.size(15.dp))
                if (chat.pinned) Icon(painterResource(R.drawable.ic_pin), "Pinned", Modifier.size(15.dp), tint = scheme.onSurfaceVariant)
                if (unread) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.defaultMinSize(20.dp, 20.dp).background(scheme.primary, CircleShape)
                        .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Text(chat.unread.toString(), color = scheme.primary.contrastingContentColor(),
                            style = MaterialTheme.typography.labelMediumEmphasized)
                    }
                }
            }
        }
    }
}
