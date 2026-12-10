package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.domain.appearance.DEFAULT_FILTER_BAR_ORDER
import com.wa.beastclient.domain.appearance.DEFAULT_HIDDEN_FILTERS
import com.wa.beastclient.domain.appearance.FILTER_ACCOUNT_KEY_PREFIX
import com.wa.beastclient.domain.appearance.FILTER_LIST_KEY_PREFIX
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.appearance.isFilterAccountKey
import com.wa.beastclient.domain.appearance.mergeFilterBarSubset
import com.wa.beastclient.domain.appearance.resolveFilterBarOrder
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.ui.HomeFilterChip
import com.wa.beastclient.ui.haptics.FilledTonalButton
import com.wa.beastclient.ui.haptics.IconButton
import com.wa.beastclient.ui.haptics.Switch
import com.wa.beastclient.ui.haptics.TextButton
import com.wa.beastclient.ui.haptics.rememberTapHaptic
import com.wa.beastclient.ui.haptics.rememberToggleHaptic
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.contrastingContentColor
import sh.calvin.reorderable.ReorderableColumn

/** The name of a built-in filter, as its button and the editor show it. */
@Composable
internal fun homeFilterLabel(chip: HomeFilterChip): String = when (chip) {
    HomeFilterChip.ALL -> stringResource(R.string.home_filter_all)
    HomeFilterChip.UNREAD -> stringResource(R.string.home_filter_unread)
    HomeFilterChip.FAVORITES -> stringResource(R.string.home_filter_favorites)
    HomeFilterChip.GROUPS -> stringResource(R.string.home_filter_groups)
    HomeFilterChip.PEOPLE -> stringResource(R.string.home_filter_people)
    HomeFilterChip.LOCKED -> stringResource(R.string.home_filter_locked)
    HomeFilterChip.DELETED -> stringResource(R.string.message_history_deleted)
    HomeFilterChip.EDITED -> stringResource(R.string.ui_chat_peek_popup_edited)
}

/** The icon of a built-in filter in the editor. */
internal fun homeFilterIcon(chip: HomeFilterChip): ImageVector = when (chip) {
    HomeFilterChip.GROUPS -> Icons.Rounded.Groups
    HomeFilterChip.PEOPLE -> Icons.Rounded.Person
    HomeFilterChip.LOCKED -> Icons.Rounded.Lock
    HomeFilterChip.UNREAD -> Icons.Rounded.MarkChatUnread
    HomeFilterChip.FAVORITES -> Icons.Rounded.Star
    HomeFilterChip.DELETED -> Icons.Rounded.DeleteSweep
    HomeFilterChip.EDITED -> Icons.Rounded.EditNote
    HomeFilterChip.ALL -> Icons.AutoMirrored.Rounded.List
}

/** The built-in filter behind [key], or null for one of your lists or account filters. */
internal fun builtInFilterFor(key: String): HomeFilterChip? =
    if (key.startsWith(FILTER_LIST_KEY_PREFIX) || key.startsWith(FILTER_ACCOUNT_KEY_PREFIX)) null
    else HomeFilterChip.entries.firstOrNull { it.name == key && it != HomeFilterChip.ALL }

/**
 * The filter keys one tab shows, in bar order. Groups and People mean nothing on a tab that
 * already holds only chats or only groups, and Locked only exists while locked chats can be seen.
 *
 * The bar leaves out switched-off filters, except the [selected] one (or [selectedAccountId]) so
 * it can always be tapped off. The editor passes [includeHidden].
 */
internal fun filterBarKeys(
    order: List<String>,
    hiddenFilters: Set<String>,
    listIds: List<String>,
    groupFilterMode: Boolean?,
    hasLockedChats: Boolean,
    selected: HomeFilterChip = HomeFilterChip.ALL,
    includeHidden: Boolean = false,
    accountIds: List<String> = emptyList(),
    selectedAccountId: String? = null
): List<String> = resolveFilterBarOrder(order, listIds, accountIds).filter { key ->
    if (isFilterAccountKey(key)) {
        val accId = key.removePrefix(FILTER_ACCOUNT_KEY_PREFIX)
        return@filter includeHidden || key !in hiddenFilters || accId == selectedAccountId
    }
    val chip = builtInFilterFor(key) ?: return@filter true
    val onThisTab = when (chip) {
        HomeFilterChip.ALL -> false
        HomeFilterChip.GROUPS, HomeFilterChip.PEOPLE -> groupFilterMode == null
        HomeFilterChip.LOCKED -> hasLockedChats
        else -> true
    }
    onThisTab && (includeHidden || chip.name !in hiddenFilters || chip == selected)
}

private val RowMinHeight = 56.dp
private val OuterCorner = 20.dp
private val InnerCorner = 4.dp

/**
 * Material 3 Expressive connected list: the rows sit 2 dp apart, the group has big round outer
 * corners and each row small inner ones, the same idea as the connected filter buttons.
 */
private fun connectedRowShape(index: Int, count: Int): Shape {
    val top = if (index == 0) OuterCorner else InnerCorner
    val bottom = if (index == count - 1) OuterCorner else InnerCorner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/**
 * Editor for the filter buttons above the chat list: drag the handle to reorder, switch a
 * built-in filter off to hide it, and edit or delete your own lists. Changes apply right away.
 * Uses Material theme roles only, like the filter buttons it edits.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FilterBarEditorDialog(
    chatLists: List<ChatList>,
    accountBadges: Map<String, UnifiedAccountBadge> = emptyMap(),
    groupFilterMode: Boolean?,
    hasLockedChats: Boolean,
    onNewList: () -> Unit,
    onEditList: (ChatList) -> Unit,
    onDeleteList: (ChatList) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val toggleTick = rememberToggleHaptic()
    val moveTick = rememberTapHaptic(HapticFeedbackType.SegmentTick)
    val dragStartTick = rememberTapHaptic(HapticFeedbackType.GestureThresholdActivate)
    val dragEndTick = rememberTapHaptic(HapticFeedbackType.GestureEnd)
    val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val listsById = remember(chatLists) { chatLists.associateBy { it.id } }
    val accountIds = remember(accountBadges) { accountBadges.keys.toList() }

    val savedRows = filterBarKeys(
        appearance.filterBarOrder, appearance.hiddenFilters, chatLists.map { it.id },
        groupFilterMode, hasLockedChats, includeHidden = true, accountIds = accountIds
    )
    var rows by remember { mutableStateOf(savedRows) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(savedRows) {
        if (!dragging) rows = savedRows
    }
    var confirmDelete by remember { mutableStateOf<ChatList?>(null) }

    fun commitRows() {
        val finalRows = rows
        HomeAppearanceManager.update { cfg ->
            val full = resolveFilterBarOrder(cfg.filterBarOrder, chatLists.map { it.id }, accountIds)
            cfg.copy(filterBarOrder = mergeFilterBarSubset(full, finalRows))
        }
    }

    fun moveRow(rowKey: String, step: Int): Boolean {
        val from = rows.indexOf(rowKey)
        val to = from + step
        if (from < 0 || to !in rows.indices) return false
        rows = rows.toMutableList().also { it[from] = it[to]; it[to] = rowKey }
        return true
    }

    fun setKeyShown(filterKey: String, show: Boolean) {
        toggleTick(show)
        HomeAppearanceManager.update { cfg ->
            cfg.copy(hiddenFilters = if (show) cfg.hiddenFilters - filterKey else cfg.hiddenFilters + filterKey)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_filters_edit_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.home_filters_edit_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                ReorderableColumn(
                    list = rows,
                    onSettle = { from, to ->
                        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
                        commitRows()
                    },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    onMove = { moveTick() }
                ) { index, rowKey, isDragging ->
                    key(rowKey) {
                        ReorderableItem {
                            val chip = builtInFilterFor(rowKey)
                            val accountBadge = if (isFilterAccountKey(rowKey)) {
                                accountBadges[rowKey.removePrefix(FILTER_ACCOUNT_KEY_PREFIX)]
                            } else {
                                null
                            }
                            val list = if (chip == null && accountBadge == null) {
                                listsById[rowKey.removePrefix(FILTER_LIST_KEY_PREFIX)]
                            } else {
                                null
                            }
                            val label = when {
                                chip != null -> homeFilterLabel(chip)
                                accountBadge != null -> accountBadge.label
                                else -> list?.name.orEmpty()
                            }
                            val toggleKey = chip?.name ?: if (accountBadge != null) rowKey else null
                            val shown = toggleKey == null || toggleKey !in appearance.hiddenFilters
                            val moveUpLabel = stringResource(R.string.nav_edit_move_up)
                            val moveDownLabel = stringResource(R.string.nav_edit_move_down)
                            val handleLabel = stringResource(R.string.nav_edit_reorder_handle, label)
                            // A dragged row lifts out of the group as a full pill.
                            val shape = if (isDragging) RoundedCornerShape(OuterCorner) else connectedRowShape(index, rows.size)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = RowMinHeight)
                                    .graphicsLayer {
                                        shadowElevation = if (isDragging) 6.dp.toPx() else 0f
                                        this.shape = shape
                                        clip = true
                                    }
                                    .background(if (isDragging) scheme.surfaceContainerLowest else scheme.surfaceContainerHighest),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = RowMinHeight)
                                        .semantics {
                                            contentDescription = handleLabel
                                            customActions = listOf(
                                                CustomAccessibilityAction(moveUpLabel) {
                                                    moveRow(rowKey, -1).also { if (it) commitRows() }
                                                },
                                                CustomAccessibilityAction(moveDownLabel) {
                                                    moveRow(rowKey, 1).also { if (it) commitRows() }
                                                }
                                            )
                                        }
                                        .draggableHandle(
                                            onDragStarted = {
                                                dragging = true
                                                dragStartTick()
                                            },
                                            onDragStopped = {
                                                dragging = false
                                                dragEndTick()
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = null,
                                        tint = if (isDragging) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                // Everything but the drag handle toggles the switch, so a tap on the
                                // handle never flips it.
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = RowMinHeight)
                                        .then(
                                            if (toggleKey != null) {
                                                Modifier.toggleable(
                                                    value = shown,
                                                    role = Role.Switch,
                                                    onValueChange = { setKeyShown(toggleKey, it) }
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(end = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Filter icon on a tonal circle, dimmed while the filter is off.
                                    val circleBg = when {
                                        !shown -> scheme.surfaceContainer
                                        accountBadge?.color != null -> accountBadge.color
                                        else -> scheme.secondaryContainer
                                    }
                                    val circleFg = when {
                                        !shown -> scheme.onSurfaceVariant
                                        accountBadge?.color != null -> accountBadge.color.contrastingContentColor()
                                        else -> scheme.onSecondaryContainer
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(circleBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (accountBadge != null && accountBadge.color != null) {
                                            Text(
                                                text = accountBadge.initial,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = circleFg,
                                                maxLines = 1
                                            )
                                        } else {
                                            Icon(
                                                imageVector = when {
                                                    chip != null -> homeFilterIcon(chip)
                                                    accountBadge != null -> Icons.Rounded.ManageAccounts
                                                    else -> Icons.AutoMirrored.Rounded.List
                                                },
                                                contentDescription = null,
                                                tint = circleFg,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (shown) scheme.onSurface else scheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (toggleKey != null) {
                                        Spacer(Modifier.width(8.dp))
                                        Switch(
                                            checked = shown,
                                            onCheckedChange = null,
                                            thumbContent = if (shown) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                                    )
                                                }
                                            } else null
                                        )
                                    } else if (list != null) {
                                        IconButton(onClick = { onEditList(list) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = stringResource(R.string.home_filters_edit_list, label),
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(onClick = { confirmDelete = list }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.home_filters_delete_list, label),
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                FilledTonalButton(
                    onClick = onNewList,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.chat_lists_new_chip))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    HomeAppearanceManager.update { cfg ->
                        cfg.copy(filterBarOrder = DEFAULT_FILTER_BAR_ORDER, hiddenFilters = DEFAULT_HIDDEN_FILTERS)
                    }
                },
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.nav_edit_restore))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.nav_edit_done))
            }
        }
    )

    confirmDelete?.let { list ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text(stringResource(R.string.chat_lists_delete_confirm_title, list.name)) },
            text = { Text(stringResource(R.string.chat_lists_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        onDeleteList(list)
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.chat_lists_delete), color = scheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}
