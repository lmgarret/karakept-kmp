package com.karakept.app.ui.screens.main

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.karakept.app.data.model.SearchSource
import com.karakept.app.ui.components.bookmark.BookmarkStateMarkers
import com.karakept.app.ui.components.bookmark.LocalShowBookmarkStateMarkers
import com.karakept.app.ui.screens.main.MainScreenModelHarness.Companion.bookmark
import com.karakept.app.ui.theme.EinkMode
import com.karakept.app.ui.theme.LocalEinkMode
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SearchScopeBarTest {

    private val readingList = SearchScopeChip("Reading list", SearchScopeKind.LIST, key = "l1", emoji = "📚")
    private val unread = SearchScopeChip("Unread", SearchScopeKind.UNREAD)

    @Test
    fun eachChipRemovesItselfAndTapOpensPanel() = runComposeUiTest {
        val removed = mutableListOf<SearchScopeChip>()
        var edits = 0
        setContent {
            MaterialTheme {
                SearchScopeBar(
                    chips = listOf(readingList, unread), source = SearchSource.SERVER, isSearching = false,
                    onRemoveChip = { removed += it }, onEditScope = { edits++ }
                )
            }
        }

        onNodeWithContentDescription("Remove Unread").performClick()
        assertEquals(listOf(unread), removed)
        assertEquals(0, edits)

        onNodeWithText("Reading list").performClick()
        assertEquals(1, edits)
    }

    @Test
    fun chipsShowTheDrawerAndPanelIcons() = runComposeUiTest {
        setContent {
            MaterialTheme {
                SearchScopeBar(
                    chips = listOf(readingList, unread, SearchScopeChip("Favorites", SearchScopeKind.FAVORITES)),
                    source = null, isSearching = false, onRemoveChip = {}, onEditScope = {}
                )
            }
        }

        onNodeWithTag(SEARCH_SCOPE_EMOJI_TAG, useUnmergedTree = true).assertExists()
        onNodeWithTag(searchScopeIconTag(SearchScopeKind.LIST), useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(searchScopeIconTag(SearchScopeKind.UNREAD), useUnmergedTree = true).assertExists()
        onNodeWithTag(searchScopeIconTag(SearchScopeKind.FAVORITES), useUnmergedTree = true).assertExists()
    }

    @Test
    fun noChipsWhenSearchingEverything() = runComposeUiTest {
        setContent {
            MaterialTheme {
                SearchScopeBar(chips = emptyList(), source = SearchSource.SERVER, isSearching = false, onRemoveChip = {}, onEditScope = {})
            }
        }

        onNodeWithTag(searchScopeChipTag(unread)).assertDoesNotExist()
        onNodeWithText("Unread").assertDoesNotExist()
    }

    @Test
    fun offlineHintOnLocalSource() = runComposeUiTest {
        setContent {
            MaterialTheme {
                SearchScopeBar(chips = emptyList(), source = SearchSource.LOCAL, isSearching = false, onRemoveChip = {}, onEditScope = {})
            }
        }

        onNodeWithText("Offline: searching titles and links only").assertExists()
    }

    @Test
    fun noHintOnServerSource() = runComposeUiTest {
        setContent {
            MaterialTheme {
                SearchScopeBar(chips = emptyList(), source = SearchSource.SERVER, isSearching = false, onRemoveChip = {}, onEditScope = {})
            }
        }

        onNodeWithText("Offline: searching titles and links only").assertDoesNotExist()
    }

    @Test
    fun progressStripOffEinkWhileSearching() = runComposeUiTest {
        setContent {
            MaterialTheme {
                SearchScopeBar(chips = emptyList(), source = null, isSearching = true, onRemoveChip = {}, onEditScope = {})
                SearchBusyOverlay(isSearching = true)
            }
        }

        onNodeWithTag(SEARCH_PROGRESS_TAG).assertExists()
        onNodeWithTag(SEARCH_BUSY_CARD_TAG).assertDoesNotExist()
    }

    @Test
    fun einkShowsBusyCardWhileSearching() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalEinkMode provides EinkMode(animationsDisabled = true, enabled = true)) {
                MaterialTheme {
                    SearchScopeBar(chips = emptyList(), source = null, isSearching = true, onRemoveChip = {}, onEditScope = {})
                    SearchBusyOverlay(isSearching = true)
                }
            }
        }

        onNodeWithTag(SEARCH_BUSY_CARD_TAG).assertExists()
        onNodeWithTag(SEARCH_PROGRESS_TAG).assertDoesNotExist()
    }

    @Test
    fun stateMarkersShowOnlyWhenEnabled() = runComposeUiTest {
        val archivedFavorite = bookmark(1, isArchived = true).copy(isStarred = true)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalShowBookmarkStateMarkers provides true) {
                    BookmarkStateMarkers(archivedFavorite)
                }
                BookmarkStateMarkers(bookmark(2, isArchived = true))
            }
        }

        // The second, outside the provider, draws nothing.
        onAllNodesWithContentDescription("Archived").assertCountEquals(1)
        onNodeWithContentDescription("Favorite").assertExists()
    }
}
