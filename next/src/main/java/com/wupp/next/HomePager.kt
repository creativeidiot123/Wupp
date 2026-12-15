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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomePager(
    accounts: List<AccountState>, updates: List<StatusThread>, selected: String?, select: (String?) -> Unit,
    picker: () -> Unit, pin: (ThreadKey) -> Unit, active: ThreadKey?, open: (ThreadKey) -> Unit,
    direct: suspend (String, String) -> ThreadKey?, openStatus: (StatusThread) -> Unit,
) {
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    val unread = accounts.sumOf { state -> state.summaries.count { it.chat.unread > 0 } }
    val unseen = updates.count { it.unseen }
    fun navigate(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    BackHandler(pager.currentPage != 0 && active == null) { navigate(0) }
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            if (page == 0) {
                Inbox(accounts, selected, select, picker, pin, active, { navigate(2) }, open, direct)
            } else if (page == 1) {
                UpdatesPage(updates, accounts.size > 1, picker, openStatus)
            } else {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
                        Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.End, Alignment.CenterVertically) {
                            HomeHeaderButton(picker, stringResource(R.string.ui_home_accounts)) { Icon(Icons.Rounded.ManageAccounts, null) }
                        }
                        Text(stringResource(R.string.nav_you), style = MaterialTheme.typography.displaySmallEmphasized)
                    }
                    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState())
                        .padding(16.dp).padding(bottom = 100.dp)) {
                        Text(stringResource(R.string.ui_home_accounts), style = MaterialTheme.typography.titleMediumEmphasized)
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
                        val live = accounts.any { it.account.live }
                        Text(if (live) stringResource(R.string.link_title) else "Wupp 2 · Local preview", style = MaterialTheme.typography.titleSmall)
                        Text(if (live) stringResource(R.string.link_scope) else "Both accounts use sample messages. Replies stay on this device.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        val tabs = listOf(
            NavTab(stringResource(R.string.nav_chats), Icons.Rounded.ChatBubble, MaterialTheme.colorScheme.primaryContainer, unread),
            NavTab(stringResource(R.string.updates), Icons.Rounded.DataUsage,
                MaterialTheme.colorScheme.tertiaryContainer, unseen),
            NavTab(stringResource(R.string.nav_you), Icons.Rounded.AccountCircle, MaterialTheme.colorScheme.tertiaryContainer, 0),
        )
        FloatingNavBar(tabs, if (pager.isScrollInProgress) pager.targetPage else pager.currentPage, ::navigate, Modifier.align(Alignment.BottomCenter))
    }
}

private data class NavTab(val label: String, val icon: ImageVector, val tone: Color, val badge: Int)

// Wupp's MaterialFloatingNavBar with the destinations supported by this preview.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingNavBar(tabs: List<NavTab>, current: Int, navigate: (Int) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Row(modifier.padding(16.dp).shadow(6.dp, CircleShape, clip = false).clip(CircleShape)
        .background(scheme.surfaceContainerHigh).height(64.dp).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        tabs.forEachIndexed { page, tab ->
            val checked = current == page
            val label = tab.label
            val bg by animateColorAsState(if (checked) tab.tone else Color.Transparent, motion.fastEffectsSpec(), label = "tab")
            val fg = if (checked) scheme.contentColorFor(tab.tone) else scheme.onSurfaceVariant
            Row(Modifier.minimumInteractiveComponentSize().height(40.dp).widthIn(min = 40.dp)
                .clip(CircleShape).background(bg).clickable(role = Role.Tab) { navigate(page) }
                .semantics { contentDescription = label; selected = checked }
                .animateContentSize(motion.fastSpatialSpec()).padding(horizontal = if (checked) 16.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(tab.icon, null, tint = fg)
                if (checked) Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = fg,
                    maxLines = 1, softWrap = false)
                val unread = tab.badge
                if (unread > 0) {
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
