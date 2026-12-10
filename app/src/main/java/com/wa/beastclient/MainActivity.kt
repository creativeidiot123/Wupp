package com.wa.beastclient

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.ui.motion.LocalScreenSettled
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.activity.compose.BackHandler
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.OfficialWhatsAppHelper
import com.wa.beastclient.core.calling.shouldPromptOfficialCallCoexistence
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.core.update.WuppUpdater
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.stealth.CallBackendMode
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.calling.OfficialWhatsAppCoexistenceDialog
import com.wa.beastclient.ui.components.AppLockOverlay
import com.wa.beastclient.ui.components.AppUpdateDialog
import com.wa.beastclient.ui.components.PREF_TELEGRAM_COMMUNITY_PROMPTED
import com.wa.beastclient.ui.components.PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE
import com.wa.beastclient.ui.components.TelegramCommunityDialog
import com.wa.beastclient.ui.components.openTelegramCommunity
import com.wa.beastclient.ui.components.shouldHighlightTelegramInSettings
import com.wa.beastclient.ui.components.shouldPromptTelegramCommunity
import com.wa.beastclient.ui.screens.ChatScreen
import com.wa.beastclient.ui.screens.ContactInfoScreen
import com.wa.beastclient.ui.screens.FirstInstallSetupScreen
import com.wa.beastclient.ui.screens.HomeScreen
import com.wa.beastclient.ui.screens.LinkDeviceScreen
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.rememberScrollFrameRateBoost
import com.wa.beastclient.ui.theme.topRefreshRate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.wa.beastclient.ui.components.ForwardMessageDialog
import com.wa.bridge.whatsbridge.Whatsbridge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import com.wa.beastclient.ui.haptics.TextButton
import kotlinx.coroutines.launch
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.wa.beastclient.core.shortcuts.AppShortcutManager
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.AccountSlots
import com.wa.beastclient.domain.accounts.ProcessSlot
import com.wa.beastclient.domain.accounts.UnifiedJid
import com.wa.beastclient.ui.navigation.WuppBackStackOps
import com.wa.beastclient.ui.navigation.WuppRoute
import com.wa.beastclient.ui.theme.WuppRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Set on links Wupp opens from its own screens, so the chat opens on top and Back returns. */
const val EXTRA_FROM_INSIDE_WUPP = "wupp_from_inside_app"

data class IncomingShareData(
    val text: String? = null,
    val uris: List<android.net.Uri> = emptyList(),
    val mimeType: String? = null
)

open class MainActivity : FragmentActivity() {
    private val pendingOpenChatJid = MutableStateFlow<String?>(null)
    private val pendingOpenChatAccountId = MutableStateFlow<String?>(null)
    /** True when the pending chat was asked for from inside Wupp, so it opens on top (Back returns). */
    private val pendingOpenChatOnTop = MutableStateFlow(false)
    private val pendingShortcutAction = MutableStateFlow<AppShortcutManager.StaticShortcutAction?>(null)
    private val pendingShareData = MutableStateFlow<IncomingShareData?>(null)
    private val pendingInviteLink = MutableStateFlow<com.wa.beastclient.core.links.WhatsAppLink?>(null)

    /**
     * Extra-account process opened for one chat from the unified inbox (or its notification):
     * closing that chat closes this screen too, back to the inbox.
     */
    private val finishWithChat = MutableStateFlow(false)

    /**
     * Extra-account process opened strictly to link/pair that account: once linked (or cancelled),
     * this screen closes and returns straight to the unified inbox.
     */
    private val linkAccountOnly = MutableStateFlow(false)
    private val linkAccountLabel = MutableStateFlow<String?>(null)

    /** Settings files go through the app, which keeps extra-account processes from clobbering them. */
    override fun getSharedPreferences(name: String?, mode: Int): android.content.SharedPreferences =
        applicationContext.getSharedPreferences(name, mode)

    /**
     * Opens a chat that belongs to another connected account in that account's own process.
     * Returns false when the account isn't running there (unified inbox off, or not linked).
     */
    private fun openChatInOtherAccount(accountId: String, chatJid: String): Boolean {
        if (accountId == AccountManager.activeAccountId.value) return false
        return AccountSlots.openChat(this, accountId, chatJid) ||
            (ProcessSlot.isSlot && accountId == mainAccountIdForSlot() &&
                openChatInMainProcess(chatJid))
    }

    private fun mainAccountIdForSlot(): String? = AccountSlots.mainAccountId(this)

    private fun openChatInMainProcess(chatJid: String): Boolean = runCatching {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_chat_jid", chatJid)
            }
        )
        finish()
    }.isSuccess

    /**
     * Opens WhatsApp web links in Wupp (#138): chat links open the chat with the text as a draft,
     * text-only links go to the share picker, and links Wupp can't handle yet are passed on.
     */
    private fun handleWhatsAppLinkIntent(targetIntent: Intent?): Boolean {
        if (targetIntent?.action != Intent.ACTION_VIEW) return false
        val url = targetIntent.dataString ?: return false
        val link = com.wa.beastclient.core.links.WhatsAppLinks.parse(url) ?: return false
        val fromInsideWupp = targetIntent.getBooleanExtra(EXTRA_FROM_INSIDE_WUPP, false)
        targetIntent.removeExtra(EXTRA_FROM_INSIDE_WUPP)
        targetIntent.action = Intent.ACTION_MAIN
        targetIntent.data = null
        when (link) {
            is com.wa.beastclient.core.links.WhatsAppLink.OpenChat -> {
                if (link.text.isNotBlank() &&
                    com.wa.beastclient.domain.drafts.ChatDraftManager.getDraft(link.jid).isBlank()
                ) {
                    com.wa.beastclient.domain.drafts.ChatDraftManager.saveDraft(link.jid, link.text)
                }
                pendingOpenChatOnTop.value = fromInsideWupp
                pendingOpenChatJid.value = link.jid
                pendingOpenChatAccountId.value = null
            }
            is com.wa.beastclient.core.links.WhatsAppLink.ShareText ->
                pendingShareData.value = IncomingShareData(text = link.text, mimeType = "text/plain")
            // Channel and group links open in Wupp: a dialog shows what it is, then Follow / Join.
            is com.wa.beastclient.core.links.WhatsAppLink.Channel,
            is com.wa.beastclient.core.links.WhatsAppLink.GroupInvite -> {
                pendingOpenChatOnTop.value = fromInsideWupp
                pendingInviteLink.value = link
            }
            is com.wa.beastclient.core.links.WhatsAppLink.HandOff -> handOffLink(url)
        }
        return true
    }

    /** Passes a link Wupp can't open to official WhatsApp, or a browser, never back to Wupp. */
    private fun handOffLink(url: String) {
        val uri = android.net.Uri.parse(url)
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val opened = runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
            }.isSuccess
            if (opened) {
                android.widget.Toast.makeText(this, appString(R.string.links_opened_in_whatsapp), android.widget.Toast.LENGTH_SHORT).show()
                return
            }
        }
        runCatching {
            val chooser = Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), null).apply {
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(this@MainActivity, MainActivity::class.java)))
            }
            startActivity(chooser)
        }.onFailure {
            android.widget.Toast.makeText(this, appString(R.string.links_cannot_open), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleShortcutAndChatIntent(targetIntent: Intent?) {
        if (targetIntent == null) return
        if (ProcessSlot.isSlot && targetIntent.getBooleanExtra(AccountSlots.EXTRA_LINK_ACCOUNT_ONLY, false)) {
            linkAccountOnly.value = true
            linkAccountLabel.value = targetIntent
                .getStringExtra(AccountSlots.EXTRA_LINK_ACCOUNT_LABEL)
                ?.takeIf { it.isNotBlank() }
            targetIntent.removeExtra(AccountSlots.EXTRA_LINK_ACCOUNT_ONLY)
            targetIntent.removeExtra(AccountSlots.EXTRA_LINK_ACCOUNT_LABEL)
            return
        }
        if (handleWhatsAppLinkIntent(targetIntent)) return
        val openJid = targetIntent.getStringExtra("open_chat_jid")?.takeIf { it.isNotBlank() }
        if (openJid != null) {
            if (ProcessSlot.isSlot) {
                finishWithChat.value = true
            }
            targetIntent.removeExtra(AccountSlots.EXTRA_FINISH_WITH_CHAT)
            pendingOpenChatOnTop.value = false
            pendingOpenChatJid.value = openJid
            pendingOpenChatAccountId.value = targetIntent
                .getStringExtra(AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID)
                ?.takeIf { it.isNotBlank() }
            targetIntent.removeExtra("open_chat_jid")
            targetIntent.removeExtra(AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID)
            return
        }
        AppShortcutManager.parseStaticShortcutAction(targetIntent)?.let { action ->
            pendingShortcutAction.value = action
            targetIntent.action = Intent.ACTION_MAIN
        }
    }

    private fun handleIncomingShareIntent(targetIntent: Intent?) {
        if (targetIntent == null) return
        val action = targetIntent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val mimeType = targetIntent.type
        val text = targetIntent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val streamUris = when (action) {
            Intent.ACTION_SEND -> {
                val uri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    targetIntent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    targetIntent.getParcelableExtra(Intent.EXTRA_STREAM) as? android.net.Uri
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    targetIntent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    targetIntent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                list.orEmpty()
            }
            else -> emptyList()
        }
        val uris = if (streamUris.isNotEmpty()) {
            streamUris
        } else {
            val clip = targetIntent.clipData
            buildList {
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { add(it) }
                    }
                }
            }
        }

        if (!text.isNullOrBlank() || uris.isNotEmpty()) {
            pendingShareData.value = IncomingShareData(text = text, uris = uris, mimeType = mimeType)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onResume() {
        super.onResume()
        if (ProcessSlot.isSlot) {
            AccountManager.refreshAccountsForSlot(this)
        } else {
            AccountManager.refreshSlotIdentities(this)
        }
        // The look is shared by all accounts; pick up a change made in another account's process.
        StealthMatrixManager.refreshAppearance(this)
        com.wa.beastclient.ui.theme.applyHighRefreshRate(
            this,
            StealthMatrixManager.config.value.highRefreshRate
        )
    }

    override fun onDestroy() {
        if (ProcessSlot.isSlot && linkAccountOnly.value && isFinishing && !WaRealtimeService.bridgeStatus.value.isLoggedIn) {
            com.wa.beastclient.core.slots.MainAccountSyncReceiver.notifyLinkCancelled(
                this,
                AccountManager.activeAccountId.value
            )
        }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ProcessSlot.isSlot && AccountManager.slotOrphaned) {
            // This account's process no longer has an account.
            finish()
            return
        }
        com.wa.beastclient.core.perf.FrameJankMonitor.attach(this)
        enableEdgeToEdge()
        handleShortcutAndChatIntent(intent)
        handleIncomingShareIntent(intent)
        if (ProcessSlot.isSlot && !linkAccountOnly.value && pendingOpenChatJid.value.isNullOrBlank()) {
            // Extra-account processes never host a standalone home screen: always go to the
            // unified inbox in the main process.
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                )
            }
            finish()
            return
        }

        val setupPrefs = getSharedPreferences("wupp_setup_prefs", Context.MODE_PRIVATE)
        val initialSetupDone = setupPrefs.getBoolean("setup_completed_v1", false)
        CallStateManager.init(applicationContext)
        if (initialSetupDone && Whatsbridge.isNativeLoaded) {
            WaRealtimeService.ensureStarted(this)
        }
        if (initialSetupDone) {
            com.wa.beastclient.domain.stealth.HistorySessionCleaner.onUiCreated(
                this,
                freshStart = savedInstanceState == null,
                scope = lifecycleScope
            )
        }

        setContent {
            val isNativeLoaded = remember { Whatsbridge.isNativeLoaded }
            if (!isNativeLoaded) {
                WuppTheme {
                    val colors = LocalWaColors.current
                    Box(modifier = Modifier.fillMaxSize().background(colors.appSurface), contentAlignment = Alignment.Center) {
                        AlertDialog(
                            onDismissRequest = { finish() },
                            containerColor = colors.elevatedBar,
                            title = { Text(appString(R.string.main_unsupported_architecture), color = colors.textPrimary) },
                            text = {
                                Text(
                                    appString(R.string.main_this_device_runs_a_32_bit),
                                    color = colors.textSecondary
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { finish() }) {
                                    Text(appString(R.string.main_exit), color = colors.accentGreen)
                                }
                            }
                        )
                    }
                }
                return@setContent
            }
            val vm: MainViewModel = viewModel()
            val stealth by vm.stealthConfig.collectAsStateWithLifecycle()
            val emojiFontNonce by com.wa.beastclient.data.emoji.EmojiFontManager.fontVersion.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(stealth.highRefreshRate) {
                com.wa.beastclient.ui.theme.applyHighRefreshRate(this@MainActivity, stealth.highRefreshRate)
            }
            val appLockConfig by vm.appLockConfig.collectAsStateWithLifecycle()
            val isAppLocked by vm.isAppLocked.collectAsStateWithLifecycle()
            val bridgeStatus by vm.bridgeStatus.collectAsStateWithLifecycle()
            val allChats by vm.allChats.collectAsStateWithLifecycle()
            val accounts by vm.accounts.collectAsStateWithLifecycle()
            val activeAccountId by vm.activeAccountId.collectAsStateWithLifecycle()
            val accountGeneration by vm.accountGeneration.collectAsStateWithLifecycle()
            val isLinkAccountOnly by linkAccountOnly.collectAsStateWithLifecycle()
            val linkingLabel by linkAccountLabel.collectAsStateWithLifecycle()
            val callUiState by CallStateManager.uiState.collectAsStateWithLifecycle()
            val updateState by vm.updateState.collectAsStateWithLifecycle()
            val showUpdatePrompt by vm.showUpdatePrompt.collectAsStateWithLifecycle()
            var setupDone by remember { mutableStateOf(initialSetupDone) }
            val backStack = rememberNavBackStack(WuppRoute.Home)
            // Tell the slow-frame log which screen is showing.
            val perfScreen = com.wa.beastclient.ui.navigation.perfScreenLabel(backStack.lastOrNull())
            LaunchedEffect(perfScreen) {
                com.wa.beastclient.core.perf.FrameJankMonitor.screen = perfScreen
            }
            val currentChatJid = WuppBackStackOps.activeChatJid(backStack)
            val requestedChatJid by pendingOpenChatJid.collectAsStateWithLifecycle()
            val requestedChatAccountId by pendingOpenChatAccountId.collectAsStateWithLifecycle()
            val requestedShortcutAction by pendingShortcutAction.collectAsStateWithLifecycle()
            var officialCoexistenceDismissed by remember {
                mutableStateOf(setupPrefs.getBoolean(PREF_OFFICIAL_COEXISTENCE_PROMPTED, false))
            }
            val installedOfficialPkg = remember(setupDone, bridgeStatus.isLoggedIn) {
                OfficialWhatsAppHelper.findInstalledPackage(this@MainActivity)
            }
            val showOfficialCoexistenceDialog = shouldPromptOfficialCallCoexistence(
                setupDone = setupDone,
                isLoggedIn = bridgeStatus.isLoggedIn,
                isAppLocked = isAppLocked,
                alreadyPrompted = officialCoexistenceDismissed,
                officialAppInstalled = installedOfficialPkg != null,
                // The old "muted" choice only covered calls; the prompt now covers messages too,
                // so it shows once more whatever was picked before (any choice marks it as seen).
                officialMuteConfirmed = false,
                suppressWhenOfficialInstalled = stealth.suppressIncomingRingWhenOfficialInstalled
            )
            // Ask for the lock-screen call permission only when Wupp rings for calls itself, and
            // never on top of the WhatsApp-on-this-phone or update prompts.
            val wuppRingsForCalls = stealth.callBackendMode != CallBackendMode.OFF &&
                !(stealth.suppressIncomingRingWhenOfficialInstalled && installedOfficialPkg != null)
            var fullScreenCallsPromptClosed by remember { mutableStateOf(false) }
            val fullScreenCallsPromptWanted = remember(wuppRingsForCalls, fullScreenCallsPromptClosed) {
                com.wa.beastclient.core.calling.shouldAskForFullScreenCalls(
                    callingEnabled = wuppRingsForCalls,
                    allowed = com.wa.beastclient.core.calling.FullScreenCallAccess.isAllowed(this@MainActivity),
                    dismissed = fullScreenCallsPromptClosed ||
                        com.wa.beastclient.core.calling.FullScreenCallAccess.isPromptDismissed(this@MainActivity)
                )
            }
            val showFullScreenCallsPrompt = fullScreenCallsPromptWanted && setupDone && bridgeStatus.isLoggedIn &&
                !isAppLocked && !showOfficialCoexistenceDialog && !showUpdatePrompt
            var telegramCommunityDismissed by remember {
                mutableStateOf(setupPrefs.getBoolean(PREF_TELEGRAM_COMMUNITY_PROMPTED, false))
            }
            var telegramSettingsHighlightDone by remember {
                mutableStateOf(setupPrefs.getBoolean(PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE, false))
            }
            val highlightTelegramInSettings = shouldHighlightTelegramInSettings(
                setupDone = setupDone,
                isLoggedIn = bridgeStatus.isLoggedIn,
                alreadyHighlighted = telegramSettingsHighlightDone
            )
            val canShowTelegramCommunity = shouldPromptTelegramCommunity(
                setupDone = setupDone,
                isLoggedIn = bridgeStatus.isLoggedIn,
                isAppLocked = isAppLocked,
                alreadyPrompted = telegramCommunityDismissed,
                hasActiveChatOpen = WuppBackStackOps.hasActiveConversationRoute(backStack),
                isCallActive = callUiState.phase != CallPhase.IDLE,
                hasHigherPriorityDialog = showOfficialCoexistenceDialog || showUpdatePrompt || showFullScreenCallsPrompt
            )
            var telegramPromptReady by remember { mutableStateOf(false) }
            LaunchedEffect(canShowTelegramCommunity) {
                if (canShowTelegramCommunity) {
                    kotlinx.coroutines.delay(350L)
                    telegramPromptReady = true
                } else {
                    telegramPromptReady = false
                }
            }

            LaunchedEffect(accountGeneration) {
                WuppBackStackOps.resetToHome(backStack)
            }

            LaunchedEffect(appLockConfig) {
                AppLockManager.applyWindowSecureFlag(this@MainActivity, appLockConfig)
            }

            val appLockActive = appLockConfig.mode != com.wa.beastclient.domain.security.AppLockMode.OFF
            LaunchedEffect(allChats, bridgeStatus.isLoggedIn, appLockActive, activeAccountId) {
                // Launcher shortcuts are app-wide; only the main process manages them.
                if (ProcessSlot.isSlot) return@LaunchedEffect
                kotlinx.coroutines.delay(250L)
                withContext(Dispatchers.IO) {
                    AppShortcutManager.syncDynamicShortcuts(
                        context = this@MainActivity,
                        accountId = activeAccountId,
                        chats = allChats,
                        isLoggedIn = bridgeStatus.isLoggedIn,
                        appLockEnabled = appLockActive
                    )
                }
            }

            LaunchedEffect(currentChatJid, activeAccountId) {
                val jid = currentChatJid
                if (!jid.isNullOrBlank() && ProcessSlot.isMain) {
                    AppShortcutManager.reportChatOpened(this@MainActivity, activeAccountId, jid)
                }
            }

            // Opened strictly to link an extra account: once linked, return straight to the unified inbox.
            LaunchedEffect(isLinkAccountOnly, bridgeStatus.isLoggedIn) {
                if (ProcessSlot.isSlot && isLinkAccountOnly && bridgeStatus.isLoggedIn) {
                    finish()
                }
            }

            // Opened for one chat from the unified inbox: leaving the chat returns to the inbox.
            val closeWithChat by finishWithChat.collectAsStateWithLifecycle()
            var chatWasOpen by remember { mutableStateOf(false) }
            LaunchedEffect(currentChatJid, closeWithChat, isLinkAccountOnly) {
                if (!closeWithChat || isLinkAccountOnly) return@LaunchedEffect
                if (!currentChatJid.isNullOrBlank()) {
                    chatWasOpen = true
                } else if (chatWasOpen && requestedChatJid.isNullOrBlank()) {
                    if (isTaskRoot) {
                        runCatching {
                            startActivity(
                                Intent(this@MainActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                }
                            )
                        }
                    }
                    finish()
                }
            }

            LaunchedEffect(requestedShortcutAction, setupDone, bridgeStatus.isLoggedIn, isAppLocked) {
                if (requestedShortcutAction != null && setupDone && bridgeStatus.isLoggedIn && !isAppLocked) {
                    WuppBackStackOps.resetToHome(backStack)
                }
            }

            LaunchedEffect(stealth.offlineMode, stealth.callBackendMode) {
                CallStateManager.onConfigChanged(stealth)
            }

            LaunchedEffect(
                requestedChatJid,
                requestedChatAccountId,
                activeAccountId,
                accounts,
                setupDone,
                bridgeStatus.isLoggedIn,
                isAppLocked
            ) {
                val target = requestedChatJid
                if (!target.isNullOrBlank() && setupDone && !isAppLocked) {
                    val targetAccount = requestedChatAccountId
                    if (!targetAccount.isNullOrBlank() &&
                        targetAccount != activeAccountId &&
                        accounts.any { it.id == targetAccount }
                    ) {
                        // Unified inbox: open that account's chat in its own process.
                        if (!openChatInOtherAccount(targetAccount, target)) {
                            if (ProcessSlot.isMain) {
                                AccountSlots.reconcileAsync(this@MainActivity)
                            }
                            android.widget.Toast.makeText(
                                this@MainActivity,
                                appString(R.string.unified_account_not_connected),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                        pendingOpenChatOnTop.value = false
                        pendingOpenChatJid.value = null
                        pendingOpenChatAccountId.value = null
                        return@LaunchedEffect
                    }
                    if (!bridgeStatus.isLoggedIn) return@LaunchedEffect
                    val chat = vm.observeChat(target).first()
                    if (vm.isAppLocked.value || pendingOpenChatJid.value != target) return@LaunchedEffect
                    val hidden = AppLockManager.shouldSuppressAlertsForChat(
                        chatIsLocked = chat?.isLocked == true,
                        cfg = vm.appLockConfig.value,
                        revealed = vm.lockedChatsRevealed.value
                    )
                    if (hidden) {
                        WuppBackStackOps.resetToHome(backStack)
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            appString(R.string.main_unlock_locked_chats_to_open_this),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else if (pendingOpenChatOnTop.value) {
                        WuppBackStackOps.pushChat(backStack, target)
                    } else {
                        WuppBackStackOps.openChat(backStack, target)
                    }
                    pendingOpenChatOnTop.value = false
                    pendingOpenChatJid.value = null
                    pendingOpenChatAccountId.value = null
                }
            }

            LaunchedEffect(intent?.getBooleanExtra("open_update_prompt", false)) {
                if (intent?.getBooleanExtra("open_update_prompt", false) == true) {
                    intent?.removeExtra("open_update_prompt")
                    vm.openUpdatePrompt()
                }
            }

            WuppTheme(
                showSecondsInTimestamps = stealth.showSecondsInTimestamps,
                use24HourFormat = StealthMatrixManager.is24HourEnabled(this, stealth.clockFormat),
                chatFontScale = stealth.chatFontScale,
                stickerSizeDp = stealth.stickerSizeDp,
                emojiFontPath = remember(stealth.emojiStyle, emojiFontNonce) {
                    com.wa.beastclient.data.emoji.EmojiFontManager.activeFontPath(this, stealth.emojiStyle)
                },
                classicUi = stealth.classicFlatLook,
                smoothMode = com.wa.beastclient.core.perf.DevicePerformance.smoothModeActive(this, stealth.smoothMode),
                tapHaptics = stealth.tapHaptics
            ) {
                // A light tick when a tap opens a chat (also from search, contact info and links
                // inside a chat, which aren't plain taps on a row).
                val tickOnChatOpen = com.wa.beastclient.ui.haptics.rememberTapHaptic()
                val isRtlLayout = androidx.compose.ui.platform.LocalLayoutDirection.current ==
                    androidx.compose.ui.unit.LayoutDirection.Rtl
                val navAppearance by com.wa.beastclient.domain.appearance.HomeAppearanceManager.config.collectAsStateWithLifecycle()
                val reducedMotionNav = remember(navAppearance.reducedMotion) {
                    com.wa.beastclient.domain.appearance.HomeAppearanceManager.isReducedMotionEffective(this@MainActivity, navAppearance)
                }

                // Lists scroll at the screen's top rate (120 Hz), not the 90 fps many phones pick.
                // Follows the "High refresh rate" setting, like the display mode above.
                val scrollFrameRate = remember(stealth.highRefreshRate) {
                    if (stealth.highRefreshRate) topRefreshRate(this@MainActivity) else 0f
                }
                val scrollBoost = rememberScrollFrameRateBoost(scrollFrameRate)
                Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollBoost)) {

                    if (!setupDone) {
                    FirstInstallSetupScreen(
                        onCompleteSetup = {
                            setupPrefs.edit().putBoolean("setup_completed_v1", true).apply()
                            setupDone = true
                            WaRealtimeService.ensureStarted(this@MainActivity)
                        }
                    )
                } else if (!bridgeStatus.engineReady) {
                    val colors = LocalWaColors.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.appSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.wupp_logo),
                                contentDescription = "Wupp",
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(WuppRadius.XXLarge))
                            )
                            Spacer(modifier = Modifier.height(22.dp))
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            ContainedLoadingIndicator(
                                containerColor = colors.pillActiveBg,
                                indicatorColor = colors.brightGreen,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                } else if (!bridgeStatus.isLoggedIn) {
                    val linkingTitle = if (ProcessSlot.isSlot && isLinkAccountOnly) {
                        linkingLabel ?: accounts.firstOrNull { it.id == activeAccountId }?.displayTitle
                    } else {
                        null
                    }
                    LinkDeviceScreen(
                        bridgeStatus = bridgeStatus,
                        onPairPhone = { phone, onCode -> vm.pairWithPhoneNumber(phone, onCode) },
                        onRefreshConnection = { vm.reconnectSocket() },
                        onSelectAndroidCompanion = { vm.setUnlinkedConnectionMode(it) },
                        linkingAccountTitle = linkingTitle,
                        onCancelLink = if (ProcessSlot.isSlot && isLinkAccountOnly) {
                            { finish() }
                        } else {
                            null
                        }
                    )
                } else if (ProcessSlot.isSlot && isLinkAccountOnly) {
                    // Linking just succeeded; finish() returns straight to the unified inbox.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(LocalWaColors.current.appSurface)
                    )
                } else {
                    if (showFullScreenCallsPrompt) {
                        FullScreenCallsPrompt(onClose = { fullScreenCallsPromptClosed = true })
                    }
                    key(activeAccountId, accountGeneration) {
                        var homeTab by rememberSaveable { mutableIntStateOf(0) }
                        val chatsListState = rememberLazyListState()
                        val groupsListState = rememberLazyListState()
                        val updatesListState = rememberLazyListState()
                        val communitiesListState = rememberLazyListState()
                        val callsListState = rememberLazyListState()
                        val toolsListState = rememberLazyListState()

                        // Wide windows (landscape, foldables, tablets): chat list on the left, the
                        // open chat on the right. Back closes one screen at a time.
                        val paneDirective = com.wa.beastclient.ui.navigation.rememberWuppPaneDirective()
                        val twoPane = paneDirective.maxHorizontalPartitions >= 2
                        @OptIn(androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi::class)
                        val listDetailStrategy = androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy<androidx.navigation3.runtime.NavKey>(
                            backNavigationBehavior = androidx.compose.material3.adaptive.navigation.BackNavigationBehavior.PopLatest,
                            directive = paneDirective
                        )

                        androidx.compose.runtime.CompositionLocalProvider(
                            com.wa.beastclient.ui.navigation.LocalWuppOpenChatJid provides (if (twoPane) currentChatJid else null)
                        ) {
                        @OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi::class)
                        NavDisplay(
                            backStack = backStack,
                            // Side camera cutouts and side nav buttons (landscape) are kept clear
                            // once here, for every pane. Screens' own Scaffolds see them as used.
                            modifier = Modifier
                                .background(androidx.compose.material3.MaterialTheme.colorScheme.surface)
                                .windowInsetsPadding(
                                    androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(
                                        androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                                    )
                                ),
                            onBack = {
                                if (!isAppLocked) {
                                    WuppBackStackOps.popBack(backStack)
                                }
                            },
                            sceneStrategies = listOf(listDetailStrategy),
                            // Android's forward/back move; the back gesture previews the screen
                            // behind before it commits (see WuppMotion).
                            transitionSpec = { WuppMotion.push(isRtlLayout, reducedMotionNav) },
                            popTransitionSpec = { WuppMotion.pop(isRtlLayout, reducedMotionNav) },
                            predictivePopTransitionSpec = { swipeEdge ->
                                WuppMotion.predictivePop(isRtlLayout, reducedMotionNav, swipeEdge)
                            },
                            entryProvider = entryProvider {
                                entry<WuppRoute.Home>(
                                    metadata = androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.listPane(
                                        detailPlaceholder = { com.wa.beastclient.ui.components.ChatPanePlaceholder() }
                                    )
                                ) {
                                    if (ProcessSlot.isSlot) {
                                        // Extra-account processes never display a standalone HomeScreen.
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(LocalWaColors.current.appSurface)
                                        )
                                    } else {
                                    val unifiedBadges by vm.unifiedAccountBadges.collectAsStateWithLifecycle()
                                    val unifiedFilter by vm.accountFilter.collectAsStateWithLifecycle()
                                    val unifiedUnreadAccounts by vm.unifiedUnreadAccountIds.collectAsStateWithLifecycle()
                                    val unifiedUi = remember(unifiedBadges, activeAccountId, unifiedFilter, unifiedUnreadAccounts, vm) {
                                        com.wa.beastclient.ui.components.UnifiedInboxUi(
                                            badges = unifiedBadges,
                                            thisAccountId = activeAccountId,
                                            filter = unifiedFilter,
                                            unreadAccountIds = unifiedUnreadAccounts,
                                            onToggleFilter = vm::toggleAccountFilter
                                        )
                                    }
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        com.wa.beastclient.ui.navigation.LocalChatPrewarm provides remember(vm) {
                                            { jid: String -> if (!UnifiedJid.isForeign(jid)) vm.prewarmChat(jid) }
                                        },
                                        com.wa.beastclient.ui.components.LocalUnifiedInbox provides unifiedUi
                                    ) {
                                        HomeScreen(
                                            viewModel = vm,
                                            onOpenChat = { jid ->
                                                // A row of another account (unified inbox) opens in that account's process.
                                                val other = UnifiedJid.decode(jid)
                                                if (other != null) {
                                                    if (openChatInOtherAccount(other.first, other.second)) {
                                                        tickOnChatOpen()
                                                    } else {
                                                        android.widget.Toast.makeText(
                                                            this@MainActivity,
                                                            appString(R.string.unified_account_not_connected),
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                } else {
                                                    tickOnChatOpen()
                                                    WuppBackStackOps.openChat(backStack, jid)
                                                }
                                            },
                                            onOpenContactInfo = { jid -> WuppBackStackOps.openContactInfo(backStack, jid) },
                                            currentTab = homeTab,
                                            onSelectTab = { homeTab = it },
                                            chatsListState = chatsListState,
                                            groupsListState = groupsListState,
                                            updatesListState = updatesListState,
                                            communitiesListState = communitiesListState,
                                            callsListState = callsListState,
                                            toolsListState = toolsListState,
                                            highlightTelegramInSettings = highlightTelegramInSettings,
                                            onTelegramSettingsHighlightConsumed = {
                                                setupPrefs.edit()
                                                    .putBoolean(PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE, true)
                                                    .apply()
                                                telegramSettingsHighlightDone = true
                                            },
                                            pendingShortcutAction = requestedShortcutAction.takeIf { !isAppLocked },
                                            onShortcutActionConsumed = { pendingShortcutAction.value = null },
                                            onCameraCaptured = { media ->
                                                // Photo or video first, then the usual "send to" picker (#297, #384).
                                                if (media.isNotEmpty()) {
                                                    pendingShareData.value = IncomingShareData(
                                                        uris = media.map { it.uri },
                                                        mimeType = media.first().mimeType
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    }
                                }
                                entry<WuppRoute.Chat>(
                                    metadata = androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.detailPane()
                                ) { route ->
                                    // Photo decoding and read-ahead wait until the chat has slid in.
                                    val chatNavTransition = androidx.navigation3.ui.LocalNavAnimatedContentScope.current.transition
                                    val chatSettled = com.wa.beastclient.ui.motion.rememberScreenSettled(chatNavTransition)
                                    // Frames while the chat slides in are logged as "chat-open".
                                    LaunchedEffect(chatNavTransition) {
                                        androidx.compose.runtime.snapshotFlow {
                                            chatNavTransition.targetState == androidx.compose.animation.EnterExitState.Visible &&
                                                chatNavTransition.currentState != androidx.compose.animation.EnterExitState.Visible
                                        }.collect { com.wa.beastclient.core.perf.FrameJankMonitor.opening = it }
                                    }
                                    androidx.compose.runtime.DisposableEffect(chatNavTransition) {
                                        onDispose { com.wa.beastclient.core.perf.FrameJankMonitor.opening = false }
                                    }
                                    // Side by side, the back arrow shows only when this chat is the top
                                    // screen and Back leads somewhere other than the list already showing
                                    // (with contact info open beside it, that pane has its own back).
                                    val showChatBack = !twoPane || (backStack.lastOrNull() == route && backStack.size > 2)
                                    // Back would close this chat (or already has): round its corners as it shrinks.
                                    com.wa.beastclient.ui.motion.NavPageCorners(
                                        leaving = !twoPane && WuppBackStackOps.isClosing(backStack, route),
                                        reducedMotion = reducedMotionNav
                                    ) {
                                    // Photo sizes follow the pane the chat is drawn in, not the whole screen.
                                    androidx.compose.foundation.layout.BoxWithConstraints {
                                        androidx.compose.runtime.CompositionLocalProvider(
                                            LocalScreenSettled provides chatSettled,
                                            com.wa.beastclient.ui.navigation.LocalWuppChatPaneWidthDp provides maxWidth.value
                                        ) {
                                            ChatScreen(
                                                chatJid = route.chatJid,
                                                viewModel = vm,
                                                onBack = { WuppBackStackOps.popBack(backStack) },
                                                onOpenContactInfo = { jid -> WuppBackStackOps.openContactInfo(backStack, jid) },
                                                onNavigateToChat = { jid -> tickOnChatOpen(); WuppBackStackOps.pushChat(backStack, jid) },
                                                showBackButton = showChatBack
                                            )
                                        }
                                    }
                                    }
                                }
                                entry<WuppRoute.ContactInfo>(
                                    metadata = androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.extraPane()
                                ) { route ->
                                    com.wa.beastclient.ui.motion.NavPageCorners(
                                        leaving = !twoPane && WuppBackStackOps.isClosing(backStack, route),
                                        reducedMotion = reducedMotionNav
                                    ) {
                                        ContactInfoScreen(
                                            chatJid = route.chatJid,
                                            viewModel = vm,
                                            onBack = { WuppBackStackOps.popBack(backStack) },
                                            onOpenChat = { jid -> tickOnChatOpen(); WuppBackStackOps.pushChat(backStack, jid) }
                                        )
                                    }
                                }
                            }
                        )
                        }
                    }
                }

                if (showOfficialCoexistenceDialog && installedOfficialPkg != null) {
                    OfficialWhatsAppCoexistenceDialog(
                        officialPkg = installedOfficialPkg,
                        stealth = stealth,
                        onDismiss = {
                            setupPrefs.edit().putBoolean(PREF_OFFICIAL_COEXISTENCE_PROMPTED, true).apply()
                            officialCoexistenceDismissed = true
                        }
                    )
                }

                if (showUpdatePrompt && setupDone && !isAppLocked) {
                    AppUpdateDialog(
                        state = updateState,
                        onDownload = { release -> vm.downloadUpdate(release) },
                        onDownloadToDevice = { release, apkPath -> vm.downloadUpdateToDevice(release, apkPath) },
                        onInstall = { apkFile -> vm.installDownloadedApk(apkFile) },
                        onInstallExternal = { apkFile -> vm.installExternalApkFallback(apkFile) },
                        onDismiss = { vm.dismissUpdatePrompt() }
                    )
                }

                if (canShowTelegramCommunity && telegramPromptReady) {
                    TelegramCommunityDialog(
                        onJoin = {
                            setupPrefs.edit().putBoolean(PREF_TELEGRAM_COMMUNITY_PROMPTED, true).apply()
                            telegramCommunityDismissed = true
                            openTelegramCommunity(this@MainActivity)
                        },
                        onDismiss = {
                            setupPrefs.edit().putBoolean(PREF_TELEGRAM_COMMUNITY_PROMPTED, true).apply()
                            telegramCommunityDismissed = true
                        }
                    )
                }

                if (setupDone && isAppLocked) {
                    AppLockOverlay(config = appLockConfig)
                }

                val inviteLink by pendingInviteLink.collectAsStateWithLifecycle()
                val inviteTarget = when (val l = inviteLink) {
                    is com.wa.beastclient.core.links.WhatsAppLink.Channel ->
                        Triple(com.wa.beastclient.ui.INVITE_KIND_CHANNEL, l.code, l.url)
                    is com.wa.beastclient.core.links.WhatsAppLink.GroupInvite ->
                        Triple(com.wa.beastclient.ui.INVITE_KIND_GROUP, l.code, l.url)
                    else -> null
                }
                if (inviteTarget != null && setupDone && bridgeStatus.isLoggedIn && !isAppLocked) {
                    val (inviteKind, inviteCode, inviteUrl) = inviteTarget
                    com.wa.beastclient.ui.components.InviteLinkDialog(
                        kind = inviteKind,
                        code = inviteCode,
                        resolve = vm::resolveInviteLink,
                        join = vm::joinInviteLink,
                        onOpenChat = { jid ->
                            pendingInviteLink.value = null
                            pendingOpenChatJid.value = jid
                            pendingOpenChatAccountId.value = null
                        },
                        onOpenInWhatsApp = {
                            pendingInviteLink.value = null
                            handOffLink(inviteUrl)
                        },
                        onDismiss = { pendingInviteLink.value = null }
                    )
                }

                val shareData by pendingShareData.collectAsStateWithLifecycle()
                if (shareData != null && setupDone && bridgeStatus.isLoggedIn && !isAppLocked) {
                    val allChatsList by vm.allChats.collectAsStateWithLifecycle()
                    val hiddenLockedJids by vm.hiddenLockedJids.collectAsStateWithLifecycle()
                    val shareableChats = remember(allChatsList, hiddenLockedJids) {
                        if (hiddenLockedJids.isEmpty()) allChatsList
                        else allChatsList.filter { it.jid !in hiddenLockedJids && it.jid.substringBefore("@").substringBefore(":") !in hiddenLockedJids }
                    }
                    val colors = LocalWaColors.current
                    ForwardMessageDialog(
                        allChats = shareableChats,
                        announceLockedGroups = emptySet(),
                        currentChatJid = "",
                        colors = colors,
                        onDismiss = { pendingShareData.value = null },
                        onConfirmForward = { targetJids ->
                            val data = shareData
                            pendingShareData.value = null
                            if (data != null && targetJids.isNotEmpty()) {
                                if (data.uris.isNotEmpty()) {
                                    lifecycleScope.launch {
                                        for (u in data.uris) {
                                            val perUriMime = runCatching { contentResolver.getType(u) }
                                                .getOrNull()
                                                ?.takeIf { it.isNotBlank() }
                                                ?: data.mimeType
                                            val staged = vm.stageMediaForPreview(u, perUriMime) ?: continue
                                            vm.sendStagedMediaToChats(
                                                targets = targetJids,
                                                staged = staged,
                                                caption = data.text.orEmpty(),
                                                qualityMode = com.wa.beastclient.data.media.OutboundQualityMode.STANDARD
                                            )
                                        }
                                    }
                                } else if (!data.text.isNullOrBlank()) {
                                    for (targetJid in targetJids) {
                                        vm.sendText(
                                            chatJid = targetJid,
                                            text = data.text,
                                            quoted = null,
                                            ghostMentionEveryone = false
                                        )
                                    }
                                }
                                WuppBackStackOps.openChat(backStack, targetJids.first())
                            }
                        }
                    )
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_update_prompt", false)) {
            WuppUpdater.openPromptDialog()
        }
        handleShortcutAndChatIntent(intent)
        handleIncomingShareIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        AppLockManager.onAppForegrounded()
        WaRealtimeService.isUiForeground = true
        CallStateManager.onAppForegroundChanged(true)
        val setupDone = getSharedPreferences("wupp_setup_prefs", Context.MODE_PRIVATE)
            .getBoolean("setup_completed_v1", false)
        if (setupDone && Whatsbridge.isNativeLoaded) {
            if (ProcessSlot.isSlot && AccountManager.slotOrphaned) return
            WaRealtimeService.ensureStarted(this)
            if (ProcessSlot.isMain) {
                // The app is on screen, so Android lets us (re)start the other accounts' processes.
                AccountSlots.reconcileAsync(this)
                lifecycleScope.launch {
                    WuppUpdater.onAppOpened(this@MainActivity)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        AppLockManager.onAppBackgrounded()
        WaRealtimeService.isUiForeground = false
        CallStateManager.onAppForegroundChanged(false)
        com.wa.beastclient.domain.stealth.HistorySessionCleaner.markUiStopped(this)
    }
}

/**
 * Asks once to allow the call screen over the lock screen. Android 14+ can block it, and then an
 * incoming call while the phone is locked only shows a notification.
 */
@Composable
private fun FullScreenCallsPrompt(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalWaColors.current
    val close = {
        com.wa.beastclient.core.calling.FullScreenCallAccess.dismissPrompt(context)
        onClose()
    }
    AlertDialog(
        onDismissRequest = close,
        containerColor = colors.elevatedBar,
        title = {
            Text(
                androidx.compose.ui.res.stringResource(R.string.call_full_screen_prompt_title),
                color = colors.textPrimary
            )
        },
        text = {
            Text(
                androidx.compose.ui.res.stringResource(R.string.call_full_screen_prompt_body),
                color = colors.textSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = {
                close()
                com.wa.beastclient.core.calling.FullScreenCallAccess.openSettings(context)
            }) {
                Text(
                    androidx.compose.ui.res.stringResource(R.string.call_full_screen_allow),
                    color = colors.accentGreen
                )
            }
        },
        dismissButton = {
            TextButton(onClick = close) {
                Text(
                    androidx.compose.ui.res.stringResource(R.string.call_full_screen_not_now),
                    color = colors.textSecondary
                )
            }
        }
    )
}

/** Seen-flag for the "WhatsApp is on this phone too" prompt. v2 added message notifications. */
private const val PREF_OFFICIAL_COEXISTENCE_PROMPTED = "official_call_coexistence_prompted_v2"
