package com.karakept.app.services

import androidx.work.NetworkType
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BookmarkSaveSchedulerTest {

    @Test
    fun `buildRequest carries the url as worker input`() {
        val url = "https://example.com/article"
        val request = BookmarkSaveScheduler.buildRequest(url)
        assertEquals(url, request.workSpec.input.getString(SaveBookmarkWorker.KEY_URL))
    }

    @Test
    fun `buildRequest targets the SaveBookmarkWorker`() {
        val request = BookmarkSaveScheduler.buildRequest("https://example.com")
        assertEquals(SaveBookmarkWorker::class.java.name, request.workSpec.workerClassName)
    }

    // The network constraint needs internet access, which a LAN-only server does not have.
    @Test
    fun `the first attempt does not wait for a network`() {
        val request = BookmarkSaveScheduler.buildRequest("https://example.com")
        assertEquals(NetworkType.NOT_REQUIRED, request.workSpec.constraints.requiredNetworkType)
    }

    @Test
    fun `a deferred save keeps the url and its notification and waits for a network`() {
        val request = BookmarkSaveScheduler.buildDeferredRequest("https://example.com", 42)
        assertEquals("https://example.com", request.workSpec.input.getString(SaveBookmarkWorker.KEY_URL))
        assertEquals(42, request.workSpec.input.getInt(SaveBookmarkWorker.KEY_NOTIFICATION_ID, 0))
        assertTrue(request.workSpec.input.getBoolean(SaveBookmarkWorker.KEY_DEFERRED, false))
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
    }
}
