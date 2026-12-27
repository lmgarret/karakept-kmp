package com.karakept.app.data.local

import com.karakept.api.model.Highlight
import com.karakept.app.data.local.entity.PendingActionEntity
import com.karakept.app.data.model.Server
import com.karakept.app.data.remote.ApiException
import com.karakept.app.data.remote.RemoteDataSource
import com.karakept.app.data.repository.BookmarkActionsRepository
import com.karakept.app.data.repository.HighlightRepository
import com.karakept.app.data.repository.ServerRepository
import com.karakept.app.data.repository.SettingsRepository
import com.karakept.app.data.repository.processPendingActions
import com.karakept.app.utils.DefaultAppDispatchers
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Editing or deleting a highlight the server has not been told about yet: the queued edit names a
 * temporary id, which must never reach the server.
 */
internal class OfflineHighlightEditTest : InMemoryDatabaseTest() {
    private val server = Server("s1", "https://keep.example.com", "key", "Test")
    private val remote = mockk<RemoteDataSource>(relaxed = true)
    private lateinit var actions: BookmarkActionsRepository
    private lateinit var highlights: HighlightRepository

    @Before
    fun createRepositories() {
        val servers = mockk<ServerRepository> { every { servers } returns flowOf(listOf(server)) }
        // Offline: edits are queued, and only an explicit processPendingActions pushes them.
        val settings = mockk<SettingsRepository> { every { offlineMode } returns flowOf(true) }
        actions = BookmarkActionsRepository(
            db.bookmarkDao(), db.pendingActionDao(), remote, servers, settings, DefaultAppDispatchers()
        )
        actions.setHighlightDao(db.highlightDao())
        highlights = HighlightRepository(db.highlightDao(), remote, actions)
        coEvery { remote.createHighlight(any(), any(), any(), any(), any(), any(), any()) } returns
            Highlight(id = "hl-1", bookmarkId = "b1", text = "word", startOffset = 0.0, endOffset = 4.0,
                color = Highlight.Color.YELLOW, note = null)
    }

    private suspend fun createOffline() = highlights.createHighlight(server, "b1", "word", 0, 4)

    private suspend fun queue() = db.pendingActionDao().getPendingActionsList(server.id)

    @Test
    fun recolouringAnUnsyncedHighlight_updatesItUnderItsServerId() = runBlocking<Unit> {
        val tempId = createOffline()
        highlights.updateHighlight(server, "b1", tempId, note = "mine", color = "blue")

        actions.processPendingActions(server)

        coVerifyOrder {
            remote.createHighlight(server, "b1", "word", 0, 4, null, null)
            remote.updateHighlight(server, "hl-1", "mine", "blue")
        }
        val stored = highlights.getHighlightsForBookmark("b1", server.id).first().single()
        assertEquals("hl-1", stored.id)
        assertEquals("blue", stored.color)
        assertEquals("mine", stored.note)
        assertTrue(queue().isEmpty())
    }

    @Test
    fun deletingAnUnsyncedHighlight_deletesItOnTheServerToo() = runBlocking<Unit> {
        val tempId = createOffline()
        highlights.deleteHighlight(server, "b1", tempId)

        actions.processPendingActions(server)

        coVerify { remote.deleteHighlight(server, "hl-1") }
        assertTrue(highlights.getHighlightsForBookmark("b1", server.id).first().isEmpty())
        assertTrue(queue().isEmpty())
    }

    @Test
    fun anEditWaitsWhileItsHighlightCannotBeCreated() = runBlocking<Unit> {
        coEvery { remote.createHighlight(any(), any(), any(), any(), any(), any(), any()) } throws
            ApiException("unreachable")
        val tempId = createOffline()
        highlights.updateHighlight(server, "b1", tempId, color = "blue")

        actions.processPendingActions(server)

        coVerify(exactly = 0) { remote.updateHighlight(any(), any(), any(), any()) }
        assertEquals(2, queue().size)
        assertTrue(queue().all { it.status == PendingActionEntity.STATUS_PENDING })
    }

    @Test
    fun anEditOfAHighlightThatNoLongerExistsAnywhere_isDropped() = runBlocking<Unit> {
        highlights.updateHighlight(server, "b1", "temp_1", color = "blue")

        actions.processPendingActions(server)

        coVerify(exactly = 0) { remote.updateHighlight(any(), any(), any(), any()) }
        assertTrue(queue().isEmpty())
    }
}
