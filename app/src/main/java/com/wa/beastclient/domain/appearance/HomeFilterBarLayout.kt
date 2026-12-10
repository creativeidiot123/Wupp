package com.wa.beastclient.domain.appearance

/**
 * Order and visibility of the filter buttons above the chat list.
 *
 * Built-in filters use their chip name (GROUPS, PEOPLE, ...). Your own lists use "list:<id>".
 * Nothing is selected by default: no filter picked means every chat shows, so there's no "All"
 * button to place.
 */

/** Prefix of a chat list's key in the filter order. */
const val FILTER_LIST_KEY_PREFIX = "list:"

/** Prefix of an account filter's key in the filter order and hidden-filters set. */
const val FILTER_ACCOUNT_KEY_PREFIX = "account:"

/** Built-in filters in their default order. */
val DEFAULT_FILTER_BAR_ORDER: List<String> =
    listOf("GROUPS", "PEOPLE", "LOCKED", "UNREAD", "FAVORITES", "DELETED", "EDITED")

/** Built-ins that start hidden. Unread and Favorites can be turned back on, or made as your own list. */
val DEFAULT_HIDDEN_FILTERS: Set<String> = setOf("UNREAD", "FAVORITES", "DELETED", "EDITED")

private val BUILT_IN_FILTER_KEYS = DEFAULT_FILTER_BAR_ORDER.toSet()

internal fun isFilterListKey(key: String): Boolean =
    key.startsWith(FILTER_LIST_KEY_PREFIX) && key.length > FILTER_LIST_KEY_PREFIX.length

fun isFilterAccountKey(key: String): Boolean =
    key.startsWith(FILTER_ACCOUNT_KEY_PREFIX) && key.length > FILTER_ACCOUNT_KEY_PREFIX.length

/** Keeps known keys once each, in the saved order, and appends any missing built-ins. */
internal fun sanitizeFilterBarOrder(raw: List<String>): List<String> {
    val clean = LinkedHashSet<String>()
    raw.forEach { key ->
        val k = key.trim()
        val isDynamic = (isFilterListKey(k) || isFilterAccountKey(k)) && ',' !in k && '\n' !in k
        if (k in BUILT_IN_FILTER_KEYS || isDynamic) clean.add(k)
    }
    DEFAULT_FILTER_BAR_ORDER.forEach { clean.add(it) }
    return clean.toList()
}

/** Built-in filters and individual account filters can be hidden; lists are deleted instead. */
internal fun sanitizeHiddenFilters(raw: Set<String>): Set<String> =
    raw.mapNotNullTo(LinkedHashSet()) {
        val k = it.trim()
        val ok = k in BUILT_IN_FILTER_KEYS || (isFilterAccountKey(k) && ',' !in k && '\n' !in k)
        if (ok) k else null
    }

/**
 * Every filter key in bar order: the saved order, without lists or accounts that no longer exist,
 * then any new lists and connected accounts (when more than one account is connected) at the end.
 */
fun resolveFilterBarOrder(
    order: List<String>,
    listIds: List<String>,
    accountIds: List<String> = emptyList()
): List<String> {
    val listKeys = listIds.map { FILTER_LIST_KEY_PREFIX + it }
    val accountKeys = if (accountIds.size > 1) accountIds.map { FILTER_ACCOUNT_KEY_PREFIX + it } else emptyList()
    val knownLists = listKeys.toSet()
    val knownAccounts = accountKeys.toSet()
    val saved = sanitizeFilterBarOrder(order).filter {
        (!isFilterListKey(it) || it in knownLists) &&
            (!isFilterAccountKey(it) || it in knownAccounts)
    }
    return saved + listKeys.filter { it !in saved } + accountKeys.filter { it !in saved }
}

/**
 * Writes a reordered subset (the rows shown in the editor) back into the full order. The subset
 * takes the slots its keys held, so keys outside it (filters the editor didn't show) stay put.
 */
fun mergeFilterBarSubset(fullOrder: List<String>, reorderedSubset: List<String>): List<String> {
    val full = fullOrder.toMutableList()
    val subset = reorderedSubset.filter { it in full }.distinct()
    val slots = full.indices.filter { full[it] in subset }
    if (slots.size != subset.size) return full
    slots.forEachIndexed { i, slot -> full[slot] = subset[i] }
    return full
}
