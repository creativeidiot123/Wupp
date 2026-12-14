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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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

fun accountColor(account: Account) =
    if (account.id == "personal") Color(0xFF1E88E5) else Color(0xFFE53935)

@Composable
fun Avatar(name: String, size: Int, group: Boolean = false, scheme: ColorScheme? = null) {
    Box(Modifier.size(size.dp).clip(CircleShape)) {
        GeneratedAvatarPlaceholder(name, if (group) AvatarPlaceholderGlyph.GROUP else AvatarPlaceholderGlyph.PERSON,
            size.dp, personalScheme = scheme)
    }
}

@Composable
fun RoundAction(icon: ImageVector, label: String, action: () -> Unit) {
    FilledTonalIconButton(onClick = action, colors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    )) { Icon(icon, label, Modifier.size(21.dp)) }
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
    LaunchedEffect(story == null, accounts.isEmpty()) {
        if (story == null && accounts.isNotEmpty()) viewing = null
    }
    val account = accounts.find { it.account.id == active?.accountId }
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
                if (accounts.isEmpty()) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else {
                    val inboxWidth = (maxWidth * .42f).coerceIn(300.dp, 400.dp)
                    Row(Modifier.fillMaxSize()) {
                        if (wide || chat == null) {
                            Box(if (wide) Modifier.width(inboxWidth) else Modifier.fillMaxWidth()) {
                                inboxState.SaveableStateProvider("inbox") {
                                    HomePager(accounts, updates, selected, { selected = it }, { picker = true },
                                        model::pin, active, { active = it }) { viewing = it.key }
                                }
                            }
                        }
                        if (wide) VerticalDivider()
                        if (account != null && chat != null) {
                            key(account.account.id, chat.id) {
                                Conversation(model, account, chat, back, { picker = true })
                            }
                        } else if (wide) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Choose a chat", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (picker) {
                    AccountPicker(accounts, selected, model::online, model::simulateIncoming, model::simulateStatus,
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
    accounts: List<AccountState>, selected: String?,
    online: (Account, Boolean) -> Unit, incoming: (Account) -> Unit, status: (Account) -> Unit,
    dismiss: () -> Unit, choose: (String?) -> Unit
) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = LocalWaColors.current.elevatedBar) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text("Accounts", style = MaterialTheme.typography.headlineSmall)
            for (state in listOf(null) + accounts) {
                val account = state?.account
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .clickable { choose(account?.id) }.padding(vertical = 12.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (account == null) Icon(Icons.Rounded.Inbox, null, Modifier.size(40.dp).padding(7.dp))
                    else Box(Modifier.size(40.dp).background(accountColor(account), CircleShape), contentAlignment = Alignment.Center) {
                        Text(account.label.take(1), color = accountColor(account).contrastingContentColor())
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(account?.label ?: "All accounts", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text("${state?.unread ?: accounts.sumOf { it.unread }} unread", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(10.dp))
                    if (selected == account?.id) Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text("Local preview", style = MaterialTheme.typography.titleMedium)
            Text("These are sample accounts. Pause a connection to queue replies, or simulate a new group message or status update.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            accounts.forEach { state ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.account.label, Modifier.weight(1f))
                    TextButton({ incoming(state.account) }, enabled = state.online) { Text("Receive") }
                    TextButton({ status(state.account) }, enabled = state.online) { Text("Update") }
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.online) "Online" else "Offline", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp))
                    Switch(state.online, { online(state.account, it) })
                }
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}
