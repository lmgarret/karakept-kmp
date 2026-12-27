package com.karakept.app.services

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.karakept.app.data.remote.ApiException
import com.karakept.app.data.repository.BookmarkActionsRepository
import com.karakept.app.data.repository.BookmarkRepository
import com.karakept.app.data.repository.SettingsRepository
import com.karakept.app.data.repository.keepFailedSave
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.assertEquals

/** No notification permission is granted here, as in the reported case. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SaveBookmarkWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val bookmarks = mockk<BookmarkRepository>()
    private val actions = mockk<BookmarkActionsRepository>(relaxed = true)
    private val url = "https://example.com/a"

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
        val settings = mockk<SettingsRepository> { every { notificationsEnabled } returns flowOf(true) }
        startKoin { modules(module { single { bookmarks }; single { actions }; single { settings } }) }
        mockkStatic(SYNC_FILE)
        coEvery { actions.keepFailedSave(any(), any()) } returns Unit
    }

    @After
    fun tearDown() {
        stopKoin()
        unmockkStatic(SYNC_FILE)
    }

    private fun worker(deferred: Boolean): SaveBookmarkWorker {
        val params = mockk<WorkerParameters>(relaxed = true) {
            every { inputData } returns workDataOf(
                SaveBookmarkWorker.KEY_URL to url, SaveBookmarkWorker.KEY_DEFERRED to deferred
            )
        }
        return SaveBookmarkWorker(context, params)
    }

    private fun waitingJobs() = WorkManager.getInstance(context)
        .getWorkInfos(WorkQuery.fromStates(WorkInfo.State.ENQUEUED)).get()
        .filter { it.constraints.requiredNetworkType == NetworkType.CONNECTED }

    private fun serverFails(error: Exception) {
        coEvery { bookmarks.createBookmark(url, any()) } returns Result.failure(error)
    }

    @Test
    fun `an unreachable server hands the link to a job that waits for the network`() = runTest {
        serverFails(ApiException("unreachable", IOException()))
        val before = waitingJobs().size

        assertEquals(ListenableWorker.Result.success(), worker(deferred = false).doWork())

        assertEquals(before + 1, waitingJobs().size)
    }

    @Test
    fun `that job keeps retrying`() = runTest {
        serverFails(ApiException("unreachable", IOException()))
        assertEquals(ListenableWorker.Result.retry(), worker(deferred = true).doWork())
    }

    @Test
    fun `a refused link nobody could be notified about is kept as a failed change`() = runTest {
        serverFails(ApiException("unauthorized", statusCode = 401))

        assertEquals(ListenableWorker.Result.failure(), worker(deferred = false).doWork())

        coVerify(exactly = 1) { actions.keepFailedSave(url, "unauthorized") }
    }

    private companion object {
        const val SYNC_FILE = "com.karakept.app.data.repository.BookmarkActionsRepositorySyncKt"
    }
}
