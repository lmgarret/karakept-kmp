package com.karakept.app.data.repository

import com.karakept.app.data.local.entity.PendingActionEntity
import com.karakept.app.data.local.entity.PendingActionType
import com.karakept.app.data.model.SyncProgress
import com.karakept.app.testing.testBookmarkEntity
import io.mockk.coEvery
import io.mockk.coVerify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

internal class BookmarkSyncPipelineSearchHitsTest : BookmarkSyncPipelineTestBase() {

    private fun pipeline() = createPipeline(SyncConfiguration.Filtered(testServer))

    @Test
    fun commitFetchedInsertsUnknownBookmark() = runTest(testDispatcher) {
        coEvery { bookmarkDao.insertBookmarks(any()) } returns listOf(7L)

        val committed = pipeline().commitFetched(listOf(makeBookmarkDto(id = "r1", title = "Found")))

        coVerify { bookmarkDao.insertBookmarks(match { it.single().remoteId == "r1" }) }
        assertEquals(7L, committed.single().localId)
    }

    @Test
    fun commitFetchedKeepsRowsWithPendingActions() = runTest(testDispatcher) {
        val local = testBookmarkEntity(localId = 5L, remoteId = "r1", isArchived = true)
        coEvery { bookmarkDao.getBookmarksForServerWithContentInfo("server1") } returns listOf(local)
        coEvery { pendingActionDao.getPendingActionsList("server1") } returns listOf(
            PendingActionEntity(
                id = 1L,
                bookmarkRemoteId = "r1",
                serverId = "server1",
                actionType = PendingActionType.ARCHIVE,
                actionData = "",
                createdAt = 0L,
                retryCount = 0
            )
        )

        pipeline().commitFetched(listOf(makeBookmarkDto(id = "r1", archived = false)))

        coVerify(exactly = 0) { bookmarkDao.updateBookmarks(any()) }
        coVerify(exactly = 0) {
            bookmarkDao.updateBookmarkMetadata(
                localId = 5L, title = any(), url = any(), description = any(), imageUrl = any(),
                bannerImageAssetId = any(), screenshotAssetId = any(), tags = any(), listIds = any(),
                isStarred = any(), isArchived = any(), isRead = any(), readingTimeMinutes = any(),
                modifiedAt = any(), crawlStatus = any(), crawledAt = any(), summary = any(),
                summarizationStatus = any()
            )
        }
        coVerify(exactly = 0) { bookmarkDao.insertBookmarks(any()) }
    }

    @Test
    fun commitFetchedDoesNotTouchSyncProgress() = runTest(testDispatcher) {
        val before = syncProgress.value
        val seen = mutableListOf<SyncProgress>()
        coEvery { bookmarkDao.insertBookmarks(any()) } answers { seen += syncProgress.value; listOf(1L) }

        pipeline().commitFetched(listOf(makeBookmarkDto(id = "r1")))

        assertEquals(before, syncProgress.value)
        assertEquals(listOf(before), seen)
    }

    @Test
    fun commitFetchedDoesNotProcessPendingActions() = runTest(testDispatcher) {
        val queued = PendingActionEntity(
            id = 1L,
            bookmarkRemoteId = "other",
            serverId = "server1",
            actionType = PendingActionType.ARCHIVE,
            actionData = "",
            createdAt = 0L,
            retryCount = 0
        )
        coEvery { pendingActionDao.getPendingActionsList("server1") } returns listOf(queued)
        coEvery { pendingActionDao.getProcessableActions("server1", any()) } returns listOf(queued)

        pipeline().commitFetched(listOf(makeBookmarkDto(id = "r1")))

        coVerify(exactly = 0) { remoteDataSource.updateBookmark(any(), any(), any()) }
        coVerify(exactly = 0) { pendingActionDao.deleteAction(any()) }
    }

    @Test
    fun commitFetchedDoesNotReviveBookmarkWithPendingDelete() = runTest(testDispatcher) {
        coEvery { pendingActionDao.getPendingActionsList("server1") } returns listOf(
            PendingActionEntity(
                id = 1L,
                bookmarkRemoteId = "r1",
                serverId = "server1",
                actionType = PendingActionType.DELETE,
                actionData = "",
                createdAt = 0L,
                retryCount = 0
            )
        )

        pipeline().commitFetched(listOf(makeBookmarkDto(id = "r1")))

        coVerify(exactly = 0) { bookmarkDao.insertBookmarks(any()) }
    }

    @Test
    fun commitFetchedStoresGivenListMembership() = runTest(testDispatcher) {
        coEvery { bookmarkDao.insertBookmarks(any()) } returns listOf(1L)

        pipeline().commitFetched(listOf(makeBookmarkDto(id = "r1")), mapOf("r1" to listOf("l1", "l2")))

        coVerify { bookmarkDao.insertBookmarks(match { it.single().listIds == "l1,l2" }) }
    }
}
