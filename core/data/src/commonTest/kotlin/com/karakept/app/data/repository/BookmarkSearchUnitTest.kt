package com.karakept.app.data.repository

import com.karakept.api.model.Bookmark
import com.karakept.api.model.BookmarkContent
import com.karakept.api.model.KarakeepList
import com.karakept.app.data.cache.ImageCacheManager
import com.karakept.app.data.local.dao.AssetDao
import com.karakept.app.data.local.dao.BookmarkDao
import com.karakept.app.data.local.dao.ListDao
import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import com.karakept.app.data.model.Server
import com.karakept.app.data.model.ServerSearchHits
import com.karakept.app.data.model.SyncStrategy
import com.karakept.app.data.remote.ApiException
import com.karakept.app.data.remote.RemoteDataSource
import com.karakept.app.testing.testBookmarkEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class BookmarkSearchUnitTest : BaseRepositoryTest() {

    private val bookmarkDao = mockk<BookmarkDao>(relaxed = true)
    private val remoteDataSource = mockk<RemoteDataSource>(relaxed = true)
    private val settingsRepository = mockk<SettingsRepository>(relaxed = true)

    private val repository = BookmarkRepository(
        bookmarkDao,
        mockk<AssetDao>(relaxed = true),
        remoteDataSource,
        mockk<BookmarkActionsRepository>(relaxed = true),
        settingsRepository,
        mockk<ServerRepository>(relaxed = true),
        mockk<HighlightRepository>(relaxed = true),
        mockk<ImageCacheManager>(relaxed = true),
        mockk<ListDao>(relaxed = true),
        testAppDispatchers
    )

    private val server = Server("server1", "https://example.com", "key", "Label")
    private val everything = FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED)

    private fun dto(id: String) = Bookmark(
        id = id,
        title = "Title $id",
        content = BookmarkContent(type = BookmarkContent.Type.LINK, url = "https://example.com/$id"),
        createdAt = "2026-01-01T00:00:00Z"
    )

    @BeforeTest
    fun stubs() {
        coEvery { settingsRepository.offlineMode } returns flowOf(false)
        coEvery { settingsRepository.contentSyncStrategy } returns flowOf(SyncStrategy.NEVER)
        coEvery { bookmarkDao.getBookmarksForServerWithContentInfo(any()) } returns emptyList()
        coEvery { bookmarkDao.getBookmarksByRemoteIds(any(), any()) } returns emptyList()
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } returns emptyList()
    }

    @Test
    fun offlineModeReturnsNullWithoutRequest() = runTest(testDispatcher) {
        coEvery { settingsRepository.offlineMode } returns flowOf(true)

        assertNull(repository.fetchServerSearchHits(server, everything, "rust", emptyMap()))
        coVerify(exactly = 0) { remoteDataSource.searchBookmarks(any(), any(), any()) }
    }

    @Test
    fun serverFailureFallsBackToLocal() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } throws ApiException("boom")

        assertNull(repository.fetchServerSearchHits(server, everything, "rust", emptyMap()))
    }

    @Test
    fun cancellationIsRethrown() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } throws CancellationException("gone")

        assertFailsWith<CancellationException> {
            repository.fetchServerSearchHits(server, everything, "rust", emptyMap())
        }
    }

    @Test
    fun sendsBuiltQueryAndLimit() = runTest(testDispatcher) {
        repository.fetchServerSearchHits(server, FilterConfig(status = FilterStatus.FAVORITES), "rust", emptyMap())

        coVerify { remoteDataSource.searchBookmarks(server, "rust is:fav", 100) }
    }

    @Test
    fun unknownHitsAreUpsertedKnownAreNot() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } returns listOf(dto("r1"), dto("r2"))
        coEvery { bookmarkDao.getBookmarksByRemoteIds("server1", listOf("r1", "r2")) } returns
            listOf(testBookmarkEntity(localId = 1L, remoteId = "r1", serverId = "server1"))

        repository.fetchServerSearchHits(server, everything, "rust", emptyMap())

        coVerify(exactly = 1) { bookmarkDao.insertBookmarks(match { rows -> rows.map { it.remoteId } == listOf("r2") }) }
    }

    @Test
    fun hitsKeepServerOrder() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } returns listOf(dto("r2"), dto("r1"))

        val hits = repository.fetchServerSearchHits(server, everything, "rust", emptyMap())

        assertEquals(ServerSearchHits(listOf("r2", "r1")), hits)
    }

    @Test
    fun slowServerFallsBackAfterTimeout() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } coAnswers {
            kotlinx.coroutines.delay(60_000)
            listOf(dto("r1"))
        }

        assertNull(repository.fetchServerSearchHits(server, everything, "rust", emptyMap()))
        assertEquals(BookmarkRepository.SERVER_SEARCH_TIMEOUT_MS, testScheduler.currentTime)
    }

    @Test
    fun databaseFailureFallsBackToLocal() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } returns listOf(dto("r1"))
        coEvery { bookmarkDao.getBookmarksByRemoteIds(any(), any()) } throws IllegalStateException("db")

        assertNull(repository.fetchServerSearchHits(server, everything, "rust", emptyMap()))
    }

    @Test
    fun unknownHitsGetTheirManualLists() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } returns listOf(dto("r2"))
        coEvery { remoteDataSource.fetchListsForBookmark(server, "r2") } returns
            listOf(KarakeepList(id = "l1", name = "Recipes"))

        repository.fetchServerSearchHits(server, everything, "rust", emptyMap())

        coVerify { bookmarkDao.insertBookmarks(match { it.single().listIds == "l1" }) }
    }

    @Test
    fun listLookupFailureStillStoresHit() = runTest(testDispatcher) {
        coEvery { remoteDataSource.searchBookmarks(any(), any(), any()) } returns listOf(dto("r2"))
        coEvery { remoteDataSource.fetchListsForBookmark(any(), any()) } throws ApiException("boom")

        val hits = repository.fetchServerSearchHits(server, everything, "rust", emptyMap())

        assertEquals(ServerSearchHits(listOf("r2")), hits)
        coVerify { bookmarkDao.insertBookmarks(match { it.single().remoteId == "r2" }) }
    }
}
