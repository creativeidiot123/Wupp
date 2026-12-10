package com.wa.beastclient.ui

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.appearance.DEFAULT_FILTER_BAR_ORDER
import com.wa.beastclient.domain.appearance.DEFAULT_HIDDEN_FILTERS
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.deserializeHomeAppearance
import com.wa.beastclient.domain.appearance.mergeFilterBarSubset
import com.wa.beastclient.domain.appearance.resolveFilterBarOrder
import com.wa.beastclient.domain.appearance.serializeHomeAppearance
import com.wa.beastclient.ui.components.builtInFilterFor
import com.wa.beastclient.ui.components.filterBarKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFilterBarTest {

    private val dm = ChatEntity(jid = "111@s.whatsapp.net", name = "Alice", isGroup = false, lastMessagePreview = "Hi", lastMessageTimestamp = 2)
    private val group = ChatEntity(jid = "999@g.us", name = "Dev", isGroup = true, lastMessagePreview = "Ok", lastMessageTimestamp = 1)

    @Test
    fun peopleFilter_isTheOppositeOfGroups() {
        val chats = listOf(dm, group)
        assertEquals(listOf(dm), filterHomeThreads(chats, HomeFilterChip.PEOPLE, "", hideLocked = false))
        assertEquals(listOf(group), filterHomeThreads(chats, HomeFilterChip.GROUPS, "", hideLocked = false))
    }

    @Test
    fun peopleFilter_meansAllOnASplitTab() {
        val chats = listOf(dm, group)
        assertEquals(listOf(group), filterHomeThreads(chats, HomeFilterChip.PEOPLE, "", hideLocked = false, groupFilter = true))
    }

    @Test
    fun unreadAndFavorites_startHidden() {
        val cfg = HomeAppearanceConfig()
        assertTrue("UNREAD" in cfg.hiddenFilters && "FAVORITES" in cfg.hiddenFilters)
        assertEquals(listOf("GROUPS", "PEOPLE"), cfg.filterBarOrder.filter { it !in cfg.hiddenFilters && it != "LOCKED" })
    }

    @Test
    fun oldSavedLayout_getsTheNewDefaults() {
        val old = deserializeHomeAppearance("layoutPreset=classic\nshowFilterChips=true")
        assertEquals(DEFAULT_HIDDEN_FILTERS, old.hiddenFilters)
        assertEquals(DEFAULT_FILTER_BAR_ORDER, old.filterBarOrder)
    }

    @Test
    fun orderAndHidden_surviveSaveAndLoad_evenWhenNothingIsHidden() {
        val cfg = HomeAppearanceConfig(
            filterBarOrder = listOf("list:abc", "PEOPLE", "GROUPS"),
            hiddenFilters = emptySet()
        )
        val back = deserializeHomeAppearance(serializeHomeAppearance(cfg))
        assertEquals(emptySet<String>(), back.hiddenFilters)
        assertEquals(listOf("list:abc", "PEOPLE", "GROUPS"), back.filterBarOrder.take(3))
        assertEquals(DEFAULT_FILTER_BAR_ORDER.size + 1, back.filterBarOrder.size)
    }

    @Test
    fun resolveOrder_dropsDeletedListsAndAppendsNewOnes() {
        val order = listOf("list:gone", "PEOPLE", "list:keep", "GROUPS")
        val resolved = resolveFilterBarOrder(order, listOf("keep", "new"))
        assertEquals(listOf("PEOPLE", "list:keep", "GROUPS"), resolved.take(3))
        assertEquals("list:new", resolved.last())
        assertTrue("list:gone" !in resolved)
    }

    @Test
    fun mergeSubset_leavesFiltersTheEditorDidNotShowInPlace() {
        val full = listOf("GROUPS", "PEOPLE", "LOCKED", "list:a")
        // On the Groups tab the editor hides Groups and People, so only these two move.
        assertEquals(listOf("GROUPS", "PEOPLE", "list:a", "LOCKED"), mergeFilterBarSubset(full, listOf("list:a", "LOCKED")))
    }

    @Test
    fun savedFilterNames_matchTheFilterEnum() {
        // The saved order stores enum names as text: a rename must not make a filter vanish.
        DEFAULT_FILTER_BAR_ORDER.forEach { key -> assertTrue(key, builtInFilterFor(key) != null) }
        val everyButAll = HomeFilterChip.entries.filter { it != HomeFilterChip.ALL }.map { it.name }
        assertEquals(everyButAll.toSet(), DEFAULT_FILTER_BAR_ORDER.toSet())
    }

    @Test
    fun barKeys_leaveOutHiddenAndOffTabFilters() {
        val keys = filterBarKeys(
            DEFAULT_FILTER_BAR_ORDER, DEFAULT_HIDDEN_FILTERS, listOf("fam"),
            groupFilterMode = null, hasLockedChats = false
        )
        assertEquals(listOf("GROUPS", "PEOPLE", "list:fam"), keys)
        // On a split tab Groups and People are meaningless.
        assertEquals(
            listOf("list:fam"),
            filterBarKeys(DEFAULT_FILTER_BAR_ORDER, DEFAULT_HIDDEN_FILTERS, listOf("fam"), groupFilterMode = false, hasLockedChats = false)
        )
    }

    @Test
    fun barKeys_keepAPickedHiddenFilterSoItCanBeTappedOff() {
        val keys = filterBarKeys(
            DEFAULT_FILTER_BAR_ORDER, DEFAULT_HIDDEN_FILTERS, emptyList(),
            groupFilterMode = null, hasLockedChats = false, selected = HomeFilterChip.FAVORITES
        )
        assertTrue("FAVORITES" in keys)
        assertTrue("UNREAD" !in keys)
    }

    @Test
    fun editorKeys_includeHiddenButNotLockedWithoutLockedChats() {
        val keys = filterBarKeys(
            DEFAULT_FILTER_BAR_ORDER, DEFAULT_HIDDEN_FILTERS, emptyList(),
            groupFilterMode = null, hasLockedChats = false, includeHidden = true
        )
        assertEquals(DEFAULT_FILTER_BAR_ORDER - "LOCKED", keys)
    }

    @Test
    fun accountFilters_canBeReorderedHiddenAndPersisted() {
        val cfg = HomeAppearanceConfig(
            filterBarOrder = listOf("account:acc_2", "GROUPS", "account:default", "PEOPLE"),
            hiddenFilters = setOf("UNREAD", "account:acc_2")
        )
        val back = deserializeHomeAppearance(serializeHomeAppearance(cfg))
        assertEquals(listOf("account:acc_2", "GROUPS", "account:default", "PEOPLE"), back.filterBarOrder.take(4))
        assertTrue("account:acc_2" in back.hiddenFilters)

        val visible = filterBarKeys(
            order = back.filterBarOrder,
            hiddenFilters = back.hiddenFilters,
            listIds = emptyList(),
            groupFilterMode = null,
            hasLockedChats = false,
            accountIds = listOf("default", "acc_2")
        )
        assertEquals(listOf("GROUPS", "account:default", "PEOPLE", "FAVORITES", "DELETED", "EDITED"), visible)

        // When a hidden account filter is currently selected, it stays visible so it can be tapped off.
        val visibleWithSelected = filterBarKeys(
            order = back.filterBarOrder,
            hiddenFilters = back.hiddenFilters,
            listIds = emptyList(),
            groupFilterMode = null,
            hasLockedChats = false,
            accountIds = listOf("default", "acc_2"),
            selectedAccountId = "acc_2"
        )
        assertEquals("account:acc_2", visibleWithSelected.first())

        // In the editor, all connected accounts appear in their saved order so they can be rearranged or toggled.
        val editorKeys = filterBarKeys(
            order = back.filterBarOrder,
            hiddenFilters = back.hiddenFilters,
            listIds = emptyList(),
            groupFilterMode = null,
            hasLockedChats = false,
            includeHidden = true,
            accountIds = listOf("default", "acc_2")
        )
        assertEquals(listOf("account:acc_2", "GROUPS", "account:default", "PEOPLE"), editorKeys.take(4))

        // Single-account setups never emit account filter buttons.
        val singleAccount = filterBarKeys(
            order = back.filterBarOrder,
            hiddenFilters = emptySet(),
            listIds = emptyList(),
            groupFilterMode = null,
            hasLockedChats = false,
            accountIds = listOf("default")
        )
        assertTrue(singleAccount.none { it.startsWith("account:") })
    }
}
