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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import java.time.LocalDate
import java.time.format.FormatStyle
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
private fun inboxTime(time: Long): String {
    if (time <= 0) return ""
    val day = time.localDate(ZoneId.systemDefault())
    val locale = LocalConfiguration.current.locales[0]
    return when (LocalDate.now().toEpochDay() - day.toEpochDay()) {
        0L -> clock(time)
        1L -> stringResource(R.string.chat_yesterday)
        in 2L..6L -> day.format(DateTimeFormatter.ofPattern("EEEE", locale))
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale))
    }
}

@Composable
private fun SearchBar(query: androidx.compose.foundation.text.input.TextFieldState, close: () -> Unit) {
    val label = stringResource(R.string.ui_home_appearance_search)
    val focus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp).height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        HomeHeaderButton(close, stringResource(R.string.full_screen_status_viewer_back)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(22.dp))
        }
        Row(Modifier.weight(1f).padding(8.dp).height(56.dp).clip(CircleShape)
            .background(colors.surfaceContainerHigh).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            BasicTextField(query, Modifier.weight(1f).focusRequester(focus)
                .semantics { contentDescription = label }, lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                decorator = { field ->
                    Box {
                        if (query.text.isEmpty()) Text(stringResource(R.string.home_search_placeholder), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                        field()
                    }
                })
            if (query.text.isNotEmpty()) Box(Modifier.minimumInteractiveComponentSize().size(20.dp).clip(CircleShape)
                .background(colors.onSurfaceVariant.copy(alpha = .28f))
                .clickable { query.edit { replace(0, length, "") } }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, stringResource(R.string.ui_home_clear_search), Modifier.size(13.dp), tint = colors.surface)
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
    open: (ThreadKey) -> Unit, direct: suspend (String, String) -> ThreadKey?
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
    var selectedKey by remember(selected, filter, query) { mutableStateOf<ThreadKey?>(null) }
    val rows = remember(accounts, selected) { inbox(accounts, selected) }
    val visible = remember(rows, query, filter) { filterRows(rows, filter, query) }
    val selection = visible.find { it.key == selectedKey }
    LaunchedEffect(selection?.key) { if (selection == null) selectedKey = null }
    val list = rememberLazyListState()
    val header = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var lastScope by rememberSaveable { mutableStateOf(selected) }
    LaunchedEffect(query, filter) {
        if (query.isNotBlank()) list.scrollToItem(0)
    }
    LaunchedEffect(selected) {
        if (lastScope != selected) {
            lastScope = selected
            list.scrollToItem(0)
        }
    }
    BackHandler(selection != null) { selectedKey = null }
    Column(Modifier.fillMaxSize().nestedScroll(header.nestedScrollConnection)) {
        val target = selection
        if (target != null) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton({ selectedKey = null }, Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.chat_clear_selection)) }
                Text(stringResource(R.string.ui_chat_1_selected), Modifier.weight(1f).padding(start = 18.dp), fontSize = WuppTextSize.Headline)
                IconButton({ pin(target.key); selectedKey = null }) {
                    Icon(painterResource(R.drawable.ic_pin), if (target.chat.pinned) stringResource(R.string.chat_action_unpin) else stringResource(R.string.chat_action_pin))
                }
            }
        } else if (searching) {
            SearchBar(search) { search.edit { replace(0, length, "") }; searching = false }
        } else {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.spacedBy(8.dp, Alignment.End),
                    Alignment.CenterVertically) {
                    Text(stringResource(R.string.nav_chats), Modifier.weight(1f).graphicsLayer {
                        val fraction = header.state.collapsedFraction
                        alpha = ((fraction - .5f) * 2f).coerceIn(0f, 1f)
                        translationY = (1f - fraction) * 12.dp.toPx()
                    }, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    HomeHeaderButton({ searching = true }, stringResource(R.string.ui_home_appearance_search),
                        tone = colors.secondaryContainer to colors.onSecondaryContainer) {
                        Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp))
                    }
                    HomeHeaderButton({ newChat = true }, stringResource(R.string.home_new_chat), highlighted = true) {
                        Icon(Icons.Rounded.Add, null)
                    }
                    Box {
                        HomeHeaderButton({ menu = true }, stringResource(R.string.home_menu),
                            tone = colors.tertiaryContainer to colors.onTertiaryContainer) {
                            Icon(Icons.Rounded.MoreVert, null)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(stringResource(R.string.home_new_chat)) }, { menu = false; newChat = true },
                                leadingIcon = { Icon(Icons.Rounded.ChatBubbleOutline, null) })
                            DropdownMenuItem({ Text(stringResource(R.string.ui_home_accounts)) }, { menu = false; picker() },
                                leadingIcon = { Icon(Icons.Rounded.ManageAccounts, null) })
                            DropdownMenuItem({ Text(stringResource(R.string.nav_settings)) }, { menu = false; settings() },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null) })
                            DropdownMenuItem({ Text(stringResource(R.string.edit_filters)) }, { menu = false; edit = true },
                                leadingIcon = { Icon(Icons.Rounded.Tune, null) })
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                    val child = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    val height = (child.height + header.state.heightOffset).roundToInt().coerceIn(0, child.height)
                    layout(child.width, height) { child.place(0, height - child.height) }
                }.graphicsLayer { alpha = (1f - header.state.collapsedFraction * 1.6f).coerceIn(0f, 1f) }) {
                    Text(stringResource(R.string.nav_chats), Modifier.onSizeChanged { header.state.heightOffsetLimit = -it.height.toFloat() },
                        style = MaterialTheme.typography.displaySmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        val label = stringResource(when (option) {
                            Filter.Groups -> R.string.home_filter_groups
                            Filter.People -> R.string.filter_people
                            else -> R.string.home_filter_unread
                        })
                        add(HomeFilterSegment(option.name, label, active,
                            onClick = { filter = if (active) Filter.All else option },
                            hasNew = filterRows(rows, option, "").any { it.chat.unread > 0 },
                            tone = if (option == Filter.Unread) null else colors.tertiary to colors.onTertiary))
                    }
                    for (state in accounts) {
                        val account = state.account
                        val active = selected == account.id
                        val tone = accountColor(account)?.let { it to it.contrastingContentColor() }
                        add(HomeFilterSegment(account.id, account.label, active,
                            onClick = { select(if (active) null else account.id) },
                            hasNew = state.unread > 0, tone = tone))
                    }
                }
                HomeFilterBar(segments, reducedMotion = false, onEditFilters = { edit = true })
            }
            if (accounts.any { it.loading && (selected == null || selected == it.account.id) }) item("loading") {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (visible.isEmpty()) item("empty") {
                Text(stringResource(when {
                    query.isNotBlank() -> R.string.chat_lists_no_chats_found
                    rows.isEmpty() && accounts.any { it.account.live } -> R.string.link_scope
                    else -> R.string.home_empty_chats
                }),
                    Modifier.padding(24.dp), color = colors.onSurfaceVariant)
            }
            items(visible, key = { it.account.id + "/" + it.chat.id }) { row ->
                val active = selection?.key == row.key
                ChatRow(row, active, activeThread == row.key,
                    Modifier.animateItem(), open = {
                        if (selection == null) open(row.key) else selectedKey = if (active) null else row.key
                    }, select = { selectedKey = if (active) null else row.key })
            }
        }
    }
    if (edit) ModalBottomSheet(onDismissRequest = { edit = false }) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(stringResource(R.string.edit_filters), style = MaterialTheme.typography.headlineSmall)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.home_filter_unread), Modifier.weight(1f))
                Switch(showUnread, { showUnread = it; if (!it && filter == Filter.Unread) filter = Filter.All })
            }
            TextButton({ edit = false; picker() }) { Text(stringResource(R.string.ui_home_accounts)) }
        }
    }
    if (newChat) ModalBottomSheet(onDismissRequest = { newChat = false }) {
        Text(stringResource(R.string.home_new_chat), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
        val live = accounts.filter { it.account.live && (selected == null || selected == it.account.id) }
        if (live.isNotEmpty()) DirectChat(live, direct) {
            newChat = false
            open(it)
        }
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

@Composable
private fun DirectChat(
    accounts: List<AccountState>, direct: suspend (String, String) -> ThreadKey?, open: (ThreadKey) -> Unit
) {
    val number = remember { TextFieldState() }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val phone = internationalNumber(number.text.toString())
    Column(Modifier.fillMaxWidth().padding(16.dp).imePadding()) {
        OutlinedTextField(number, Modifier.fillMaxWidth(), readOnly = saving,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            lineLimits = TextFieldLineLimits.SingleLine,
            label = { Text(stringResource(R.string.link_phone)) },
            supportingText = { Text(stringResource(R.string.link_phone_hint)) })
        accounts.forEach { state ->
            TextButton(onClick = {
                if (!saving && phone != null) {
                    saving = true
                    scope.launch {
                        try { direct(state.account.id, phone)?.let(open) } finally { saving = false }
                    }
                }
            }, enabled = phone != null && !saving) {
                Text(stringResource(R.string.link_open_as, state.account.label))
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
    val offline = stringResource(R.string.home_offline)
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
        }.background(bg).accountAccent(account)
        .semantics { stateDescription = account.label + if (online) "" else " · $offline" }
        .combinedClickable(interactionSource = interaction, indication = LocalIndication.current,
            onClick = open, onLongClick = select, onLongClickLabel = stringResource(R.string.chat_peek_select))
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
            if (selected) Icon(Icons.Rounded.Check, stringResource(R.string.home_appearance_selected),
                Modifier.align(Alignment.BottomEnd).size(21.dp).background(scheme.primary, CircleShape)
                    .border(2.dp, scheme.secondaryContainer, CircleShape).padding(4.dp), tint = scheme.onPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (account.color == 0) Text(account.label, style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, Modifier.weight(1f), style = if (unread)
                    MaterialTheme.typography.titleMediumEmphasized.copy(fontWeight = FontWeight.Bold)
                    else MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(12.dp))
                Text(inboxTime(chat.updated), style = if (unread) MaterialTheme.typography.labelMediumEmphasized
                    else MaterialTheme.typography.labelMedium, color = if (unread) scheme.primary else scheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val draft = chat.draft.isNotBlank()
                val outgoing = delivery != null && delivery != Delivery.Incoming
                if (!draft && outgoing) {
                    if (delivery == Delivery.Failed) {
                        Icon(Icons.Rounded.ErrorOutline, stringResource(R.string.link_retry), Modifier.size(16.dp), tint = scheme.error)
                    } else if (delivery == Delivery.Unconfirmed) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.link_uncertain), Modifier.size(16.dp))
                    } else {
                        ReceiptGlyph(receiptLevelOf(delivery.name), scheme.onSurfaceVariant, delivery.name)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                val draftPrefix = stringResource(R.string.home_draft)
                Text(buildAnnotatedString {
                    if (draft) {
                        withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.Medium)) { append(draftPrefix) }
                        append(chat.draft)
                    } else {
                        if (chat.groupChat && !outgoing && summary.lastAuthor != null) append(summary.lastAuthor + ": ")
                        append(summary.lastText.orEmpty())
                    }
                }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = if (unread && !draft) scheme.onSurface else scheme.onSurfaceVariant)
                if (!online) Icon(Icons.Rounded.CloudOff, offline, Modifier.size(15.dp))
                if (chat.pinned) Icon(painterResource(R.drawable.ic_pin), stringResource(R.string.message_info_pinned), Modifier.size(15.dp), tint = scheme.onSurfaceVariant)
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
