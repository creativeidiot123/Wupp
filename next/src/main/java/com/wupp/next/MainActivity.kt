package com.wupp.next

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PreviewApp() }
    }
}

@Composable
fun Avatar(name: String, size: Int, group: Boolean = false, scheme: ColorScheme? = null) {
    Box(Modifier.size(size.dp).clip(CircleShape)) {
        GeneratedAvatarPlaceholder(name, if (group) AvatarPlaceholderGlyph.GROUP else AvatarPlaceholderGlyph.PERSON,
            size.dp, personalScheme = scheme)
    }
}

@Composable
fun PreviewApp(model: InboxModel = viewModel()) {
    val accounts by model.accounts.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val threadSaver = remember {
        androidx.compose.runtime.saveable.listSaver<ThreadKey?, String>(
            save = { if (it == null) emptyList() else listOf(it.accountId, it.chatId) },
            restore = { ThreadKey(it[0], it[1]) }
        )
    }
    var active by rememberSaveable(stateSaver = threadSaver) { mutableStateOf<ThreadKey?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable(stateSaver = threadSaver) { mutableStateOf<ThreadKey?>(null) }
    val updates = remember(accounts) { statusThreads(accounts) }
    val story = updates.find { it.key == viewing }
    // Forget a viewer whose updates all expired, so a later post can't reopen it by surprise.
    val viewerReady = accounts.any { it.account.id == viewing?.accountId && !it.loading }
    LaunchedEffect(story == null, viewerReady) {
        if (story == null && viewerReady) viewing = null
    }
    val account = accounts.find { it.account.id == active?.accountId }
    LaunchedEffect(accounts.map { it.account.id }) {
        if (accounts.isNotEmpty()) {
            if (accounts.none { it.account.id == selected }) selected = null
            if (account == null) active = null
        }
    }
    val chat = account?.summaries?.find { it.chat.id == active?.chatId }?.chat
    val back = { active = null }
    val error by model.error.collectAsStateWithLifecycle()
    val inboxState = rememberSaveableStateHolder()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.expireDue() }

    WuppTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
                val wide = maxWidth >= 600.dp
                BackHandler(enabled = chat != null && !picker, onBack = back)
                if (accounts.all { it.loading }) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else {
                    val inboxWidth = (maxWidth * .42f).coerceIn(300.dp, 400.dp)
                    ThreadTransition(wide, active.takeIf { chat != null }) { thread ->
                        Row(Modifier.fillMaxSize()) {
                            if (wide || thread == null) {
                                Box(if (wide) Modifier.width(inboxWidth) else Modifier.fillMaxWidth()) {
                                    inboxState.SaveableStateProvider("inbox") {
                                        HomePager(accounts, updates, selected, { id ->
                                            selected = id
                                            if (id != null && id != active?.accountId) back()
                                        }, { picker = true },
                                            model::pin, active, { active = it }, model::direct) { viewing = it.key }
                                    }
                                }
                            }
                            if (wide) VerticalDivider()
                            val owner = accounts.find { it.account.id == thread?.accountId }
                            val current = owner?.summaries?.find { it.chat.id == thread?.chatId }?.chat
                            if (owner != null && current != null) {
                                key(thread) {
                                    val unread = accounts.sumOf { source ->
                                        source.summaries.count { it.chat.unread > 0 &&
                                            (source.account.id != owner.account.id || it.chat.id != current.id) }
                                    }
                                    Conversation(model, owner, current, unread, thread == active, back, { picker = true })
                                }
                            } else if (wide) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Choose a chat", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                if (picker) {
                    AccountPicker(accounts, selected, model.linked, model::editAccount, model::online, model::simulateIncoming, model::simulateStatus,
                        { picker = false }) {
                        selected = it
                        back()
                        picker = false
                    }
                }
                if (error != null) {
                    Snackbar(Modifier.align(Alignment.BottomCenter),
                        action = { TextButton(model::dismissError) { Text("Dismiss") } }) { Text(error.orEmpty()) }
                }
            }
            // Drawn over the whole window, behind no system-bar padding, like a full-screen story.
            if (story != null) {
                key(story.key) {
                    StatusViewer(story, accounts.size > 1, { model.seeStatus(story.account, it.id) }) { viewing = null }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountPicker(
    accounts: List<AccountState>, selected: String?, linked: LinkedAccounts,
    edit: (String, String, Int?) -> Unit,
    online: (Account, Boolean) -> Unit, incoming: (Account) -> Unit, status: (Account) -> Unit,
    dismiss: () -> Unit, choose: (String?) -> Unit
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = LocalWaColors.current.elevatedBar) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.ui_home_accounts), style = MaterialTheme.typography.headlineSmall)
            LinkPanel(linked)
            for (state in listOf(null) + accounts) {
                val account = state?.account
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = state?.loading != true) { choose(account?.id) }
                    .heightIn(min = 64.dp).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (account == null) Icon(Icons.Rounded.Inbox, null, Modifier.size(40.dp).padding(7.dp))
                    else {
                        val tint = accountColor(account) ?: MaterialTheme.colorScheme.surfaceContainerHighest
                        Box(Modifier.size(40.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                            Text(account.label.substring(0, account.label.offsetByCodePoints(0, 1)),
                                color = tint.contrastingContentColor())
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(account?.label ?: stringResource(R.string.account_all), fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val count = state?.unread ?: accounts.sumOf { it.unread }
                        Text(if (state?.loading == true) stringResource(R.string.account_loading)
                            else pluralStringResource(R.plurals.chat_unread, count, count),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (selected == account?.id) Icon(Icons.Rounded.Check, stringResource(R.string.home_appearance_selected),
                        tint = MaterialTheme.colorScheme.primary)
                    if (account != null) IconButton({ editing = account.id }, enabled = !state.loading) {
                        Icon(Icons.Rounded.Edit, stringResource(R.string.account_edit_named, account.label))
                    }
                }
            }
            if (accounts.any { it.account.live }) return@Column
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text("Local preview", style = MaterialTheme.typography.titleMedium)
            Text("These are sample accounts. Pause a connection to queue replies, or simulate a new group message or status update.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            accounts.forEach { state ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.account.label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton({ incoming(state.account) }, enabled = state.online) { Text("Receive") }
                    TextButton({ status(state.account) }, enabled = state.online) { Text("Update") }
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.online) "Online" else "Offline", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp))
                    Switch(state.online, { online(state.account, it) }, enabled = !state.loading)
                }
            }
            Spacer(Modifier.height(22.dp))
        }
        accounts.firstOrNull { it.account.id == editing && !it.loading }?.account?.let { account ->
            AccountEditor(account, { editing = null }) { name, color ->
                edit(account.id, name, color)
                editing = null
            }
        }
    }
}
