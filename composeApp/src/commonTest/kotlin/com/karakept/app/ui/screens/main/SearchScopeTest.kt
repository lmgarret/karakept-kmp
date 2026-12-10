package com.karakept.app.ui.screens.main

import com.karakept.api.model.KarakeepList
import com.karakept.app.data.model.ContentFilter
import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import com.karakept.app.data.model.ReadFilter
import com.karakept.app.data.model.SortOption
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchScopeTest {

    @Test
    fun plainAllViewSearchesEverything() {
        val scope = initialSearchScope(FilterConfig(sort = SortOption.OLDEST))
        assertEquals(FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, sort = SortOption.OLDEST), scope)
    }

    @Test
    fun listViewKeepsList() {
        val view = FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, lists = listOf("l1"))
        assertEquals(view, initialSearchScope(view))
    }

    @Test
    fun filteredAllViewKeepsFiltersButIncludesArchived() {
        val view = FilterConfig(readFilter = ReadFilter.UNREAD)
        assertEquals(view.copy(status = FilterStatus.ALL_INCLUDING_ARCHIVED), initialSearchScope(view))
    }

    private val readingList = KarakeepList(id = "l1", name = "Reading list", icon = "📚", type = KarakeepList.Type.MANUAL)
    private val work = KarakeepList(id = "l2", name = "Work", type = KarakeepList.Type.MANUAL)
    private val lists = listOf(readingList, work)

    @Test
    fun chipsPerFacetInPanelOrder() = assertEquals(
        listOf(
            SearchScopeChip("Favorites", SearchScopeKind.FAVORITES),
            SearchScopeChip("Unread", SearchScopeKind.UNREAD),
            SearchScopeChip("Downloaded", SearchScopeKind.DOWNLOADED),
            SearchScopeChip("Reading list", SearchScopeKind.LIST, key = "l1", emoji = "📚"),
            SearchScopeChip("Work", SearchScopeKind.LIST, key = "l2"),
            SearchScopeChip("#rust", SearchScopeKind.TAG, key = "rust"),
        ),
        searchScopeChips(
            FilterConfig(
                status = FilterStatus.FAVORITES, readFilter = ReadFilter.UNREAD,
                contentFilter = ContentFilter.DOWNLOADED, lists = listOf("l1", "l2"), tags = listOf("rust")
            ),
            lists
        )
    )

    @Test
    fun noChipsForEverything() =
        assertEquals(emptyList(), searchScopeChips(FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED), lists))

    @Test
    fun unknownListHasNoChip() =
        assertEquals(emptyList(), searchScopeChips(FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, lists = listOf("gone")), lists))

    @Test
    fun removingAChipDropsOnlyItsPart() {
        val scope = FilterConfig(
            status = FilterStatus.ARCHIVED, readFilter = ReadFilter.READ,
            lists = listOf("l1", "l2"), tags = listOf("rust", "kotlin")
        )
        val chips = searchScopeChips(scope, lists)
        fun without(kind: SearchScopeKind, key: String = kind.name) =
            withoutChip(scope, chips.single { it.kind == kind && it.key == key })

        assertEquals(scope.copy(status = FilterStatus.ALL_INCLUDING_ARCHIVED), without(SearchScopeKind.ARCHIVED))
        assertEquals(scope.copy(readFilter = ReadFilter.ALL), without(SearchScopeKind.READ))
        assertEquals(scope.copy(lists = listOf("l2")), without(SearchScopeKind.LIST, "l1"))
        assertEquals(scope.copy(tags = listOf("rust")), without(SearchScopeKind.TAG, "kotlin"))
    }

    @Test
    fun panelShowsEverythingAsAllAndMapsItBack() {
        val scope = FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, tags = listOf("t"))
        val panel = searchScopeToPanel(scope)
        assertEquals(FilterStatus.ALL, panel.status)
        assertEquals(scope, searchScopeFromPanel(panel))
        assertEquals(FilterStatus.FAVORITES, searchScopeFromPanel(panel.copy(status = FilterStatus.FAVORITES)).status)
    }
}
