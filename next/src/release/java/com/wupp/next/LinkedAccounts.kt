package com.wupp.next

import android.app.Application
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.flowOf

// The release variant remains a local simulator and has no network permission or Web adapter.
internal fun linkedAccounts(app: Application) = LinkedAccounts()

internal class LinkedAccounts {
    val accounts = flowOf(emptyList<AccountState>())
    fun find(id: String): AccountWriter? = null
}

@Composable
internal fun LinkPanel(linked: LinkedAccounts) = Unit
