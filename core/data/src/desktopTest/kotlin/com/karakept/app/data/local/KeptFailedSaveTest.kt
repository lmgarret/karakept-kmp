package com.karakept.app.data.local

import com.karakept.app.data.model.Server
import com.karakept.app.data.remote.RemoteDataSource
import com.karakept.app.data.repository.BookmarkActionsRepository
import com.karakept.app.data.repository.ServerRepository
import com.karakept.app.data.repository.SettingsRepository
import com.karakept.app.data.repository.keepFailedSave
import com.karakept.app.data.repository.retryFailedActions
import com.karakept.app.utils.DefaultAppDispatchers
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

internal class KeptFailedSaveTest : InMemoryDatabaseTest() {

    @Test
    fun aKeptSave_isReportedAsFailed_andSentOnRetry() = runBlocking<Unit> {
        val server = Server("s1", "https://keep.example.com", "key", "Test")
        val remote = mockk<RemoteDataSource>(relaxed = true)
        val servers = mockk<ServerRepository> { every { servers } returns flowOf(listOf(server)) }
        val settings = mockk<SettingsRepository> { every { offlineMode } returns flowOf(true) }
        val actions = BookmarkActionsRepository(
            db.bookmarkDao(), db.pendingActionDao(), remote, servers, settings, DefaultAppDispatchers()
        )

        actions.keepFailedSave("https://example.com/a", "HTTP 401")
        assertEquals(1, actions.failedActionsCount("s1").first())
        coVerify(exactly = 0) { remote.createBookmark(any(), any()) }

        actions.retryFailedActions(server)

        coVerify(exactly = 1) { remote.createBookmark(server, "https://example.com/a") }
        assertEquals(0, db.pendingActionDao().countPendingActions("s1"))
    }
}
