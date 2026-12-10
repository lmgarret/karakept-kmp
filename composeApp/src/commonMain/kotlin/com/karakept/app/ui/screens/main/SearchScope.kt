package com.karakept.app.ui.screens.main

import com.karakept.api.model.KarakeepList
import com.karakept.app.data.model.ContentFilter
import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import com.karakept.app.data.model.ReadFilter

/**
 * What a search opened from [viewFilter] starts out searching: the view itself, except that a
 * search never hides archived bookmarks unless asked to — the All view's "not archived" is what
 * made a bookmark unfindable once archived.
 */
fun initialSearchScope(viewFilter: FilterConfig): FilterConfig =
    if (viewFilter.status == FilterStatus.ALL) viewFilter.copy(status = FilterStatus.ALL_INCLUDING_ARCHIVED)
    else viewFilter

/** The scope with nothing narrowing it, keeping [current]'s sort. */
fun everythingScope(current: FilterConfig): FilterConfig =
    FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, sort = current.sort)

/** The search scope as the filter panel shows it: its "All" is the scope's everything. */
fun searchScopeToPanel(scope: FilterConfig): FilterConfig =
    if (scope.status == FilterStatus.ALL_INCLUDING_ARCHIVED) scope.copy(status = FilterStatus.ALL) else scope

/** A filter panel edit, back as a search scope. */
fun searchScopeFromPanel(filter: FilterConfig): FilterConfig = initialSearchScope(filter)

/** What a chip stands for. Each maps to the icon the drawer or the filter panel gives it. */
enum class SearchScopeKind {
    LIST, FAVORITES, ARCHIVED, OFFLINE, TAG, UNREAD, IN_PROGRESS, READ, DOWNLOADED, NOT_DOWNLOADED
}

/**
 * One removable part of a search scope. [key] tells chips of one kind apart (a list's id, a tag);
 * [emoji] is a list's own icon, as the drawer shows it.
 */
data class SearchScopeChip(
    val label: String,
    val kind: SearchScopeKind,
    val key: String = kind.name,
    val emoji: String? = null
)

/** One chip per thing narrowing [scope], in the filter panel's order; empty when it searches everything. */
fun searchScopeChips(scope: FilterConfig, lists: List<KarakeepList>): List<SearchScopeChip> = buildList {
    when (scope.status) {
        FilterStatus.FAVORITES -> add(SearchScopeChip("Favorites", SearchScopeKind.FAVORITES))
        FilterStatus.ARCHIVED -> add(SearchScopeChip("Archived", SearchScopeKind.ARCHIVED))
        FilterStatus.OFFLINE -> add(SearchScopeChip("Offline", SearchScopeKind.OFFLINE))
        FilterStatus.ALL, FilterStatus.ALL_INCLUDING_ARCHIVED -> Unit
    }
    when (scope.readFilter) {
        ReadFilter.UNREAD -> add(SearchScopeChip("Unread", SearchScopeKind.UNREAD))
        ReadFilter.IN_PROGRESS -> add(SearchScopeChip("In progress", SearchScopeKind.IN_PROGRESS))
        ReadFilter.READ -> add(SearchScopeChip("Read", SearchScopeKind.READ))
        ReadFilter.ALL -> Unit
    }
    when (scope.contentFilter) {
        ContentFilter.DOWNLOADED -> add(SearchScopeChip("Downloaded", SearchScopeKind.DOWNLOADED))
        ContentFilter.NOT_DOWNLOADED -> add(SearchScopeChip("Not downloaded", SearchScopeKind.NOT_DOWNLOADED))
        ContentFilter.ALL -> Unit
    }
    scope.lists.forEach { id ->
        val list = lists.firstOrNull { it.id == id } ?: return@forEach
        val name = list.name ?: return@forEach
        add(SearchScopeChip(name, SearchScopeKind.LIST, key = id, emoji = list.icon?.takeIf { it.isNotBlank() }))
    }
    scope.tags.forEach { add(SearchScopeChip("#$it", SearchScopeKind.TAG, key = it)) }
}

/** [scope] without what [chip] stands for. */
fun withoutChip(scope: FilterConfig, chip: SearchScopeChip): FilterConfig = when (chip.kind) {
    SearchScopeKind.FAVORITES, SearchScopeKind.ARCHIVED, SearchScopeKind.OFFLINE ->
        scope.copy(status = FilterStatus.ALL_INCLUDING_ARCHIVED)
    SearchScopeKind.UNREAD, SearchScopeKind.IN_PROGRESS, SearchScopeKind.READ -> scope.copy(readFilter = ReadFilter.ALL)
    SearchScopeKind.DOWNLOADED, SearchScopeKind.NOT_DOWNLOADED -> scope.copy(contentFilter = ContentFilter.ALL)
    SearchScopeKind.LIST -> scope.copy(lists = scope.lists - chip.key)
    SearchScopeKind.TAG -> scope.copy(tags = scope.tags - chip.key)
}
