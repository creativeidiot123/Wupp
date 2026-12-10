package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.accounts.ACCOUNT_COLOR_NONE
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.AccountSlots
import com.wa.beastclient.domain.accounts.ProcessSlot
import com.wa.beastclient.domain.accounts.WuppAccount
import com.wa.beastclient.ui.haptics.Button
import com.wa.beastclient.ui.haptics.IconButton
import com.wa.beastclient.ui.haptics.TextButton
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountsSheet(
    accounts: List<WuppAccount>,
    mainAccountId: String,
    mainAccountConnected: Boolean,
    isBusy: Boolean,
    onAddAccount: (String) -> Unit,
    onLinkAccount: (String) -> Unit,
    onRenameAccount: (String, String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAddDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<WuppAccount?>(null) }
    var deleteTarget by remember { mutableStateOf<WuppAccount?>(null) }
    val context = LocalContext.current
    val hostedAccounts by AccountSlots.hostedAccounts.collectAsStateWithLifecycle()
    val maxAccounts = 1 + ProcessSlot.MAX_SLOTS
    val canAddMore = accounts.size < maxAccounts

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.elevatedBar,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.pillActiveBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ManageAccounts,
                        contentDescription = null,
                        tint = colors.brightGreen
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ui_account_switcher_whatsapp_accounts),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Headline,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.accounts_sheet_subtitle),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        lineHeight = 16.sp
                    )
                }
            }

            if (isBusy) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(colors.pillActiveBg)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.brightGreen
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.accounts_sheet_updating),
                        color = colors.pillActiveText,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(accounts, key = { _, acc -> acc.id }) { index, account ->
                    val isLinked = account.ownJid.isNotBlank()
                    val isConnected = if (account.id == mainAccountId) {
                        mainAccountConnected
                    } else {
                        isLinked && account.id in hostedAccounts.values
                    }
                    val resolvedColor = if (accounts.size > 1) {
                        accountInboxColorOrNull(account, index)
                    } else {
                        colors.accentGreen
                    }
                    val avatarBg = resolvedColor ?: colors.pillInactiveBg
                    val avatarFg = resolvedColor?.contrastingContentColor() ?: colors.textPrimary
                    val phone = account.displayPhone
                    val subtitle = buildString {
                        if (phone.isNotBlank()) {
                            append(phone)
                            if (account.pushName.isNotBlank() && account.pushName != account.displayTitle) {
                                append(" · ")
                                append(account.pushName)
                            }
                        } else if (account.ownJid.isNotBlank()) {
                            append(account.ownJid.substringBefore("@"))
                        } else {
                            append(appString(R.string.account_switcher_not_linked_yet))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(colors.appSurface.copy(alpha = 0.72f))
                            .border(
                                width = 1.dp,
                                color = colors.divider,
                                shape = RoundedCornerShape(WuppRadius.Large)
                            )
                            .clickable(enabled = !isBusy) {
                                if (!isLinked) {
                                    onLinkAccount(account.id)
                                    onDismiss()
                                } else {
                                    editTarget = account
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(avatarBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = account.displayTitle.take(1).uppercase(),
                                color = avatarFg,
                                fontSize = WuppTextSize.Title,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = account.displayTitle,
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.BodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isConnected) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(WuppRadius.Small))
                                            .background(colors.pillActiveBg)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = colors.brightGreen,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = stringResource(R.string.unified_switcher_connected),
                                            color = colors.pillActiveText,
                                            fontSize = WuppTextSize.Caption,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isLinked) {
                            TextButton(
                                onClick = {
                                    onLinkAccount(account.id)
                                    onDismiss()
                                },
                                enabled = !isBusy
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = colors.brightGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.accounts_action_link),
                                    color = colors.brightGreen,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        IconButton(
                            onClick = { editTarget = account },
                            enabled = !isBusy
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.account_edit_title),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        if (account.id != AccountManager.DEFAULT_ACCOUNT_ID) {
                            IconButton(
                                onClick = { deleteTarget = account },
                                enabled = !isBusy
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = appString(R.string.account_switcher_remove_account),
                                    tint = colors.antiDeleteRed,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { showAddDialog = true },
                enabled = !isBusy && canAddMore,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(WuppRadius.Large),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentGreen,
                    contentColor = colors.accentGreen.contrastingContentColor()
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (canAddMore) {
                        stringResource(R.string.ui_account_switcher_add_another_whatsapp_account)
                    } else {
                        stringResource(R.string.accounts_limit_reached, maxAccounts)
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showAddDialog) {
        var labelInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.ui_account_switcher_add_whatsapp_account)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.accounts_add_dialog_description),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.ui_account_switcher_label_optional)) },
                        placeholder = { Text(stringResource(R.string.ui_account_switcher_work_personal_alt)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        onAddAccount(labelInput)
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.accounts_add_and_link))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    editTarget?.let { target ->
        var labelInput by remember(target.id) { mutableStateOf(target.label) }
        var colorInput by remember(target.id) { mutableStateOf(target.color) }
        val autoColor = accountBadgeColor(accounts.indexOfFirst { it.id == target.id }.coerceAtLeast(0))
        val isNonePicked = colorInput == ACCOUNT_COLOR_NONE
        val shownColor = when (colorInput) {
            ACCOUNT_COLOR_NONE -> null
            null -> autoColor
            else -> Color(colorInput!!)
        }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text(stringResource(R.string.account_edit_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.ui_account_switcher_account_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (accounts.size > 1) {
                        Text(
                            text = stringResource(R.string.account_inbox_color_title),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.account_inbox_color_hint),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall,
                            lineHeight = 16.sp
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val noneLabel = stringResource(R.string.account_inbox_color_none)
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.appSurface)
                                    .border(
                                        width = if (isNonePicked) 3.dp else 1.5.dp,
                                        color = if (isNonePicked) colors.textPrimary else colors.divider,
                                        shape = CircleShape
                                    )
                                    .clickable(role = Role.RadioButton) { colorInput = ACCOUNT_COLOR_NONE }
                                    .semantics {
                                        contentDescription = noneLabel
                                        selected = isNonePicked
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = if (isNonePicked) colors.textPrimary else colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            AccountPalette.forEachIndexed { index, swatch ->
                                val isPicked = swatch == shownColor
                                val swatchLabel = stringResource(R.string.account_inbox_color_option, index + 1)
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .then(
                                            if (isPicked) Modifier.border(3.dp, colors.textPrimary, CircleShape)
                                            else Modifier
                                        )
                                        .clickable(role = Role.RadioButton) { colorInput = swatch.toArgb() }
                                        .semantics {
                                            contentDescription = swatchLabel
                                            selected = isPicked
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isPicked) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = swatch.contrastingContentColor(),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = labelInput.trim().isNotBlank(),
                    onClick = {
                        onRenameAccount(target.id, labelInput)
                        if (colorInput != target.color) {
                            AccountManager.setAccountColor(context, target.id, colorInput)
                        }
                        editTarget = null
                    }
                ) {
                    Text(stringResource(R.string.common_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(appString(R.string.account_switcher_remove, target.displayTitle)) },
            text = {
                Text(stringResource(R.string.ui_account_switcher_this_deletes_this_account_s))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveAccount(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(stringResource(R.string.secret_code_remove_button), color = colors.antiDeleteRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}
