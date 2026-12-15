@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.wupp.next

import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

@Composable
internal fun ChatButton(
    image: ImageVector, label: String, container: Color, content: Color,
    size: Dp = 40.dp, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .88f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "chat_press")
    Box(Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(CircleShape).background(container)
        .clickable(interaction, ripple(), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(image, label, Modifier.size(24.dp), tint = content)
    }
}

@Composable
internal fun ChatHeader(
    chat: Chat, state: AccountState, members: List<String>, unread: Int,
    back: () -> Unit, picker: () -> Unit, search: () -> Unit, voice: () -> Unit, pin: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = LocalWaColors.current.isDark
    val subtitle = state.account.label + if (state.online) "" else " · " + stringResource(R.string.home_offline)
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        .heightIn(min = if (chat.groupChat) 88.dp else 64.dp), contentAlignment = Alignment.Center) {
        if (chat.groupChat) {
            Column(Modifier.padding(horizontal = 92.dp).clip(MaterialTheme.shapes.small).clickable(onClick = picker),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    if (members.isEmpty()) Box(Modifier.padding(2.dp)) { Avatar(chat.id, 32, group = true) }
                    members.forEachIndexed { index, name ->
                        val tint = remember(name, colors.primary, isDark) {
                            groupSenderBubbleTint(name, colors.primary, isDark)
                        }
                        Box(Modifier.zIndex(-index.toFloat()).clip(CircleShape)
                            .background(colors.surfaceContainer).padding(2.dp)) {
                            Avatar(name, 32, scheme = tint.scheme)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                ChatIdentity(chat.title, subtitle, true)
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 54.dp, end = 96.dp)
                .clip(MaterialTheme.shapes.small).clickable(onClick = picker),
                verticalAlignment = Alignment.CenterVertically) {
                Avatar(chat.id, 40)
                Spacer(Modifier.width(12.dp))
                ChatIdentity(chat.title, subtitle, false)
            }
        }
        Box(Modifier.align(Alignment.CenterStart)) {
            ChatButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.full_screen_status_viewer_back),
                colors.surfaceContainerHighest, colors.onSurface, onClick = back)
            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).offset(6.dp, (-4).dp)
                .defaultMinSize(18.dp, 18.dp).background(colors.primary, CircleShape)
                .border(2.dp, colors.surfaceContainer, CircleShape).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center) {
                Text(if (unread > 99) "99+" else unread.toString(), color = colors.onPrimary,
                    style = MaterialTheme.typography.labelSmallEmphasized, maxLines = 1)
            }
        }
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChatButton(if (chat.groupChat) Icons.Rounded.Search else Icons.Rounded.Call,
                stringResource(if (chat.groupChat) R.string.search_messages else R.string.chat_voice_call),
                colors.tertiaryContainer, colors.onTertiaryContainer, onClick = if (chat.groupChat) search else voice)
            Box {
                ChatButton(Icons.Rounded.MoreVert, stringResource(R.string.chat_menu),
                    colors.secondaryContainer, colors.onSecondaryContainer) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    if (!chat.groupChat) DropdownMenuItem({ Text(stringResource(R.string.search_messages)) },
                        { menu = false; search() }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
                    DropdownMenuItem({ Text(stringResource(if (chat.pinned) R.string.chat_action_unpin else R.string.chat_action_pin)) },
                        { menu = false; pin() }, leadingIcon = { Icon(painterResource(R.drawable.ic_pin), null) })
                    DropdownMenuItem({ Text(stringResource(R.string.ui_home_accounts)) },
                        { menu = false; picker() }, leadingIcon = { Icon(Icons.Rounded.ManageAccounts, null) })
                }
            }
        }
    }
}

@Composable
private fun ChatIdentity(title: String, subtitle: String, centered: Boolean) {
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ChatSearch(
    query: TextFieldState, history: List<Message>,
    jump: (String?) -> Unit, close: () -> Unit,
) {
    val term = query.text.toString().trim()
    val matches = remember(history, term) {
        if (term.length < 2) emptyList() else history.filter { !it.revoked && it.text.contains(term, true) }
    }
    var index by remember(matches) { mutableIntStateOf(0) }
    val current = matches.getOrNull(index)
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(current?.id) { jump(current?.id) }
    BackHandler(onBack = close)
    val colors = LocalWaColors.current
    Column(Modifier.background(colors.elevatedBar).padding(horizontal = 12.dp, vertical = 6.dp)) {
        OutlinedTextField(state = query, lineLimits = TextFieldLineLimits.SingleLine,
            placeholder = { Text(stringResource(R.string.search_messages)) },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current != null) {
                        IconButton({ index++ }, enabled = index < matches.lastIndex) {
                            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.chat_older_match))
                        }
                        IconButton({ index-- }, enabled = index > 0) {
                            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.chat_newer_match))
                        }
                    }
                    IconButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
                }
            })
        if (current != null || term.length >= 2) {
            Text(if (current != null) "${index + 1} / ${matches.size} · “${current.text}”"
                else stringResource(R.string.ui_chat_no_matches_found),
                Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = WuppTextSize.Label, color = if (current == null) colors.textSecondary else colors.brightGreen)
        }
    }
}
