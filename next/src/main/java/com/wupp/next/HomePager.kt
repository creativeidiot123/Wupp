package com.wupp.next

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomePager(
    accounts: List<AccountState>, selected: String?, select: (String?) -> Unit,
    picker: () -> Unit, pin: (ThreadKey) -> Unit, active: ThreadKey?, open: (ThreadKey) -> Unit
) {
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val unread = accounts.sumOf { state -> state.summaries.count { it.chat.unread > 0 } }
    fun navigate(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    BackHandler(pager.currentPage != 0 && active == null) { navigate(0) }
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            if (page == 0) {
                Inbox(accounts, selected, select, picker, pin, active, { navigate(1) }, open)
            } else {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
                        Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.End, Alignment.CenterVertically) {
                            HomeHeaderButton(picker, "Accounts") { Icon(Icons.Rounded.ManageAccounts, null) }
                        }
                        Text("You", style = MaterialTheme.typography.displaySmallEmphasized)
                    }
                    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState())
                        .padding(16.dp).padding(bottom = 100.dp)) {
                        Text("Accounts", style = MaterialTheme.typography.titleMediumEmphasized)
                        Spacer(Modifier.height(12.dp))
                        accounts.forEach { state ->
                            ListItem(headlineContent = { Text(state.account.label) },
                                supportingContent = { Text(if (state.online) "Online" else "Offline") },
                                leadingContent = { Avatar(state.account.id, 40) },
                                trailingContent = { Text("${state.unread} unread") },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                modifier = Modifier.padding(vertical = 1.dp).clip(RoundedCornerShape(16.dp))
                                    .clickable(onClick = picker))
                        }
                        Spacer(Modifier.height(20.dp))
                        Text("Wupp 2 · Local preview", style = MaterialTheme.typography.titleSmall)
                        Text("Both accounts use sample messages. Replies stay on this device.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        FloatingNavBar(pager.currentPage, unread, ::navigate, Modifier.align(Alignment.BottomCenter))
    }
}

// Wupp's MaterialFloatingNavBar with the two destinations supported by this preview.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingNavBar(current: Int, unread: Int, navigate: (Int) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Row(modifier.padding(16.dp).shadow(6.dp, CircleShape, clip = false).clip(CircleShape)
        .background(scheme.surfaceContainerHigh).height(64.dp).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (page in 0..1) {
            val checked = current == page
            val label = if (page == 0) "Chats" else "You"
            val tone = if (page == 0) scheme.primaryContainer else scheme.tertiaryContainer
            val bg by animateColorAsState(if (checked) tone else Color.Transparent, motion.fastEffectsSpec(), label = "tab")
            val fg = if (!checked) scheme.onSurfaceVariant else if (page == 0) scheme.onPrimaryContainer else scheme.onTertiaryContainer
            Row(Modifier.minimumInteractiveComponentSize().height(40.dp).widthIn(min = 40.dp)
                .clip(CircleShape).background(bg).clickable(role = Role.Tab) { navigate(page) }
                .semantics { contentDescription = label; selected = checked }
                .animateContentSize(motion.fastSpatialSpec()).padding(horizontal = if (checked) 16.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (page == 0) Icons.Rounded.ChatBubble else Icons.Rounded.AccountCircle, null, tint = fg)
                if (checked) Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = fg,
                    maxLines = 1, softWrap = false)
                if (page == 0 && unread > 0) {
                    Box(Modifier.defaultMinSize(16.dp, 16.dp).clip(CircleShape).background(scheme.primary)
                        .padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(if (unread > 99) "99+" else unread.toString(),
                            style = MaterialTheme.typography.labelSmall, color = scheme.onPrimary)
                    }
                }
            }
        }
    }
}
