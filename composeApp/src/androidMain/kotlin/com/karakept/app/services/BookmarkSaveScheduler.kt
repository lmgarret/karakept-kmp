package com.karakept.app.services

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object BookmarkSaveScheduler {
    fun buildRequest(url: String): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<SaveBookmarkWorker>()
            .setInputData(workDataOf(SaveBookmarkWorker.KEY_URL to url))
            .build()

    /**
     * A save that failed because the server could not be reached: runs once there is a network and
     * keeps retrying. The first attempt has no such constraint, because Android only counts a
     * network with internet access and a self-hosted server may be on one without.
     */
    fun buildDeferredRequest(url: String, notificationId: Int): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<SaveBookmarkWorker>()
            .setInputData(
                workDataOf(
                    SaveBookmarkWorker.KEY_URL to url,
                    SaveBookmarkWorker.KEY_DEFERRED to true,
                    SaveBookmarkWorker.KEY_NOTIFICATION_ID to notificationId
                )
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

    fun enqueueDeferred(context: Context, url: String, notificationId: Int) {
        WorkManager.getInstance(context).enqueue(buildDeferredRequest(url, notificationId))
    }

    fun enqueue(context: Context, url: String) {
        WorkManager.getInstance(context).enqueue(buildRequest(url))
    }
}
