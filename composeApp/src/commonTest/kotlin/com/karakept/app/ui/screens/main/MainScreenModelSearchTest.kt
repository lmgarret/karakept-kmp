package com.karakept.app.ui.screens.main

import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import com.karakept.app.data.model.ReadFilter
import com.karakept.app.data.model.SearchSource
import com.karakept.app.data.model.ServerSearchHits
import com.karakept.app.data.model.SwipeAction
import com.karakept.app.ui.screens.main.MainScreenModelHarness.Companion.bookmark
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenModelSearchTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var harness: MainScreenModelHarness
    private val everything = FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED)
    private val inList = FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, lists = listOf("l1"))
    private val r1 = bookmark(1)
    private val r2 = bookmark(2)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        harness = MainScreenModelHarness(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun openSearchFromListScopesToList() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()
        model.applyFilter(inList)
        advanceUntilIdle()

        model.openSearch()

        assertEquals(inList, model.searchScope.value)
    }

    @Test
    fun removingListChipSearchesEverything() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()
        model.applyFilter(inList)
        advanceUntilIdle()
        model.openSearch()

        model.removeSearchScopeChip(SearchScopeChip("Reading list", SearchScopeKind.LIST, key = "l1"))

        assertEquals(everything, model.searchScope.value)
    }

    @Test
    fun filterPanelEditsSearchScopeNotViewWhileSearching() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()
        model.applyFilter(inList)
        advanceUntilIdle()
        model.openSearch()

        model.applyPanelFilter(model.filterPanelFilter.value.copy(readFilter = ReadFilter.UNREAD))
        advanceUntilIdle()

        assertEquals(inList.copy(readFilter = ReadFilter.UNREAD), model.searchScope.value)
        assertEquals(inList, model.currentFilter.value)

        model.resetPanelFilter()
        assertEquals(everything, model.searchScope.value)
        assertEquals(inList, model.currentFilter.value)
    }

    @Test
    fun filterPanelEditsViewOutsideSearch() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()

        model.applyPanelFilter(inList)
        advanceUntilIdle()

        assertEquals(inList, model.currentFilter.value)
        assertNull(model.searchScope.value)
    }

    @Test
    fun pickingAViewClosesSearch() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()
        model.openSearch()
        model.updateSearchQuery("rust")

        model.applyFilter(inList)

        assertNull(model.searchScope.value)
        assertEquals("", model.searchQuery.value)
        assertEquals(inList, model.currentFilter.value)
    }

    @Test
    fun closingSearchResetsScope() = runTest(testDispatcher) {
        val model = harness.createModel()
        model.openSearch()

        model.clearSearch()

        assertNull(model.searchScope.value)
    }

    @Test
    fun serverHitsAreShownAndSourceIsServer() = runTest(testDispatcher) {
        coEvery { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), "rust", any()) } returns
            ServerSearchHits(listOf("remote-2", "remote-1"))
        coEvery { harness.bookmarkRepository.readSearchHits(any(), any(), any()) } returns listOf(r2, r1)
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        model.openSearch()
        model.updateSearchQuery("rust")
        advanceUntilIdle()

        assertEquals(listOf(r2, r1), model.bookmarkWindow.value.loadedRows())
        assertEquals(SearchSource.SERVER, model.searchSource.value)
        coVerify { harness.bookmarkRepository.fetchServerSearchHits(harness.server, everything, "rust", any()) }
        job.cancel()
    }

    @Test
    fun nullHitsUseLocalSearchAndSourceIsLocal() = runTest(testDispatcher) {
        coEvery { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), any(), any()) } returns null
        coEvery { harness.bookmarkRepository.searchBookmarks(any(), any(), "rust", any()) } returns listOf(r1)
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        model.openSearch()
        model.updateSearchQuery("rust")
        advanceUntilIdle()

        assertEquals(listOf(r1), model.bookmarkWindow.value.loadedRows())
        assertEquals(SearchSource.LOCAL, model.searchSource.value)
        coVerify { harness.bookmarkRepository.searchBookmarks(harness.server, everything, "rust", any()) }
        job.cancel()
    }

    @Test
    fun queryIsDebounced400ms() = runTest(testDispatcher) {
        coEvery { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), any(), any()) } returns null
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        model.openSearch()
        advanceUntilIdle()

        model.updateSearchQuery("rust")
        runCurrent()
        advanceTimeBy(399)
        runCurrent()
        coVerify(exactly = 0) { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), any(), any()) }
        advanceTimeBy(1)
        runCurrent()
        coVerify(exactly = 1) { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), any(), any()) }
        job.cancel()
    }

    @Test
    fun staleServerResponseIsDropped() = runTest(testDispatcher) {
        coEvery { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), "ru", any()) } coAnswers {
            delay(5_000)
            ServerSearchHits(listOf("remote-1"))
        }
        coEvery { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), "rust", any()) } returns
            ServerSearchHits(listOf("remote-2"))
        coEvery { harness.bookmarkRepository.readSearchHits(any(), any(), ServerSearchHits(listOf("remote-1"))) } returns listOf(r1)
        coEvery { harness.bookmarkRepository.readSearchHits(any(), any(), ServerSearchHits(listOf("remote-2"))) } returns listOf(r2)
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        model.openSearch()
        model.updateSearchQuery("ru")
        advanceTimeBy(1_000)
        runCurrent()

        model.updateSearchQuery("rust")
        advanceUntilIdle()

        assertEquals(listOf(r2), model.bookmarkWindow.value.loadedRows())
        job.cancel()
    }

    @Test
    fun tableChangeRereadsRowsWithoutRequery() = runTest(testDispatcher) {
        val hits = ServerSearchHits(listOf("remote-1"))
        coEvery { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), any(), any()) } returns hits
        coEvery { harness.bookmarkRepository.readSearchHits(any(), any(), any()) } returns listOf(r1)
        harness.publish(listOf(r1))
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        model.openSearch()
        model.updateSearchQuery("rust")
        advanceUntilIdle()

        harness.publish(listOf(r1.copy(isRead = true)))
        advanceUntilIdle()

        coVerify(exactly = 1) { harness.bookmarkRepository.fetchServerSearchHits(any(), any(), any(), any()) }
        coVerify(exactly = 2) { harness.bookmarkRepository.readSearchHits(any(), any(), hits) }
        job.cancel()
    }

    @Test
    fun scrollActionIsSkippedWhileSearching() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()
        model.openSearch()
        model.updateSearchQuery("rust")

        model.executeScrollAction(r1.copy(isArchived = false), SwipeAction.ARCHIVE, null)
        advanceUntilIdle()

        coVerify(exactly = 0) { harness.bookmarkActionsRepository.archiveBookmark(any(), any()) }
    }

    @Test
    fun scrollActionRunsOutsideSearch() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()

        model.executeScrollAction(r1.copy(isArchived = false), SwipeAction.ARCHIVE, null)
        advanceUntilIdle()

        coVerify(exactly = 1) { harness.bookmarkActionsRepository.archiveBookmark(r1.remoteId, r1.serverId) }
    }
}
