package com.karakept.app.data.repository

import com.karakept.app.utils.AppLogger
import com.karakept.app.data.local.dao.ProgressPullTarget
import com.karakept.app.data.local.entity.PendingActionEntity
import com.karakept.app.data.local.entity.PendingActionType
import com.karakept.app.data.model.Server
import com.karakept.app.data.remote.hasHttpStatus
import com.karakept.api.model.*
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * Sync processing for BookmarkActionsRepository.
 * Handles executing pending actions against the remote server.
 * Extracted to reduce BookmarkActionsRepository file size.
 */

/**
 * Outcome of a reading-progress pull. [FAILED] has to stay distinguishable from [SKIPPED]:
 * the sync pipeline advances its rotating cursor on the strength of a pull having actually
 * reached the server, and a failed request that looked like "nothing to apply" would send
 * the bookmark to the back of the queue without anyone having asked the server.
 */
enum class ReadingProgressPullResult {
    /** Server progress was ahead of local and has been written to the DB. */
    APPLIED,

    /** The server answered, but there was nothing newer to apply. */
    SKIPPED,

    /** The server was never asked, or the request failed. */
    FAILED
}

/**
 * Pulls reading progress for many bookmarks in as few requests as the server's URL budget
 * allows, and applies each answer under the same rule the single-bookmark pull uses.
 *
 * Batching is what makes a whole-library pass affordable: one query per bookmark is Karakeep's
 * only shape, but tRPC batches at the transport, so the per-bookmark cost is a few bytes of
 * query string rather than a round trip. Convergence stops depending on the user scrolling
 * past a row for it to be asked about.
 *
 * Returns the outcome per bookmark remoteId. Targets held back by the conflict rule report
 * [ReadingProgressPullResult.SKIPPED] — the server was not asked about them, but nothing is
 * outstanding either, so the caller may advance its cursor past them. A batch that failed
 * reports [ReadingProgressPullResult.FAILED] for its members, which holds the cursor.
 */
internal suspend fun BookmarkActionsRepository.pullReadingProgressForTargets(
    targets: List<ProgressPullTarget>,
    serverId: String
): Map<String, ReadingProgressPullResult> {
    if (targets.isEmpty()) return emptyMap()
    return withContext(appDispatchers.io) {
        val server = serverRepository.servers.first().find { it.id == serverId }
        if (server == null) {
            AppLogger.w("ReadProgressSync", "batch pull ABORT -- no server for serverId=$serverId")
            return@withContext targets.associate { it.remoteId to ReadingProgressPullResult.FAILED }
        }

        // The conflict rule, applied before the request rather than after: a bookmark this
        // device still has something to say about is not asked, so the answer can never arrive
        // and overwrite it. Read in one query — a pass covers hundreds of rows, and the outbox
        // is small because it keeps only the latest push per bookmark and type.
        val unpushed = pendingActionDao.getPendingActionsList(serverId)
            .filter { it.actionType == PendingActionType.UPDATE_READING_PROGRESS }
            .mapTo(mutableSetOf()) { it.bookmarkRemoteId }
        val (blocked, askable) = targets.partition { it.remoteId in unpushed }
        val outcomes = blocked.associateTo(mutableMapOf()) {
            it.remoteId to ReadingProgressPullResult.SKIPPED
        }
        if (askable.isEmpty()) return@withContext outcomes

        val answers = try {
            remoteDataSource.getReadingProgressBatch(server, askable.map { it.remoteId })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("ReadProgressSync", "Batch reading-progress pull failed: ${e.message}")
            askable.forEach { outcomes[it.remoteId] = ReadingProgressPullResult.FAILED }
            return@withContext outcomes
        }

        val applied = mutableListOf<String>()
        for (target in askable) {
            // An id the batch did not come back with was never answered — a chunk that failed —
            // which is not the same as the server holding nothing for it.
            if (!answers.containsKey(target.remoteId)) {
                outcomes[target.remoteId] = ReadingProgressPullResult.FAILED
                continue
            }
            val outcome = applyPulledProgress(target, answers[target.remoteId])
            outcomes[target.remoteId] = outcome
            if (outcome == ReadingProgressPullResult.APPLIED) applied += target.remoteId
        }

        // Only a pull the server actually answered advances the cursor. Stamping a failed one
        // would rotate the bookmark to the back of the queue for a whole cycle with its
        // progress still missing. Stamped here rather than by each caller: the rule belongs
        // with the outcome that decides it, and one statement covers the whole pass.
        val answeredIds = targets.mapNotNull { target ->
            target.localId.takeIf { outcomes[target.remoteId] != ReadingProgressPullResult.FAILED }
        }
        if (answeredIds.isNotEmpty()) {
            bookmarkDao.markProgressSyncedAt(answeredIds, System.currentTimeMillis())
        }

        AppLogger.d(
            "ReadProgressSync",
            "batch pull: ${targets.size} target(s) -> ${applied.size} applied"
        )
        outcomes
    }
}

/**
 * Writes one server answer to [target]'s row, or decides there is nothing to write.
 *
 * [serverPercent] null means the server holds no progress at all for this bookmark. That is
 * never a statement that the bookmark is unread — it is the absence of one — so it must not
 * clear a read flag this device set. The distinction matters most for the bookmarks the
 * server refuses to store progress for at all: everything that is not a link.
 *
 * The write is a compare-and-set against [target]'s own snapshot: [target] was read before
 * the network round trip, which can take seconds, and a scroll-mark landing on the same row
 * in that window must win. [BookmarkDao.applyServerReadingProgress] reports 0 rows changed
 * when the row has moved since, which this treats the same as the server having nothing new —
 * the newer local write (and its own queued push) is left alone rather than reverted (#333).
 */
private suspend fun BookmarkActionsRepository.applyPulledProgress(
    target: ProgressPullTarget,
    serverPercent: Int?
): ReadingProgressPullResult {
    if (serverPercent == null) return ReadingProgressPullResult.SKIPPED
    val serverProgress = serverPercent / 100f
    if (serverProgress == target.readingProgress) return ReadingProgressPullResult.SKIPPED

    val rowsUpdated = bookmarkDao.applyServerReadingProgress(
        localId = target.localId,
        expectedProgress = target.readingProgress,
        progress = serverProgress,
        scrollIndex = 0,
        scrollOffset = 0
    )
    return if (rowsUpdated > 0) ReadingProgressPullResult.APPLIED else ReadingProgressPullResult.SKIPPED
}

/**
 * Fetch reading progress from the server and apply it locally. Used when opening a bookmark
 * on another device to restore the cross-device reading position.
 *
 * The server value wins unless this device has a progress push of its own still queued, which
 * is the one signal that local state is newer. The older rule — apply only a *higher* value —
 * protected the furthest-read position, but it also made "mark as unread" structurally unable
 * to travel: read state is local-only in this app, so the percentage is the only thing
 * carrying it, and a reset to 0% is by definition lower than what the other device holds.
 * Karakeep's `getReadingProgress` returns no timestamp, so there is no way to have both; the
 * cost is that two devices reading the same article settle on the last one to push.
 */
suspend fun BookmarkActionsRepository.pullReadingProgressFromServer(
    bookmarkRemoteId: String,
    serverId: String
): ReadingProgressPullResult {
    val bookmark = bookmarkDao.getBookmarkByRemoteId(bookmarkRemoteId, serverId)
    if (bookmark == null) {
        AppLogger.w("ReadProgressSync", "pull ABORT -- bookmark not found for remoteId=$bookmarkRemoteId")
        return ReadingProgressPullResult.FAILED
    }
    // A batch of one, so the conflict rule and the apply rule live in a single place: this
    // path and the pass differ only in how many rows they ask about.
    val target = ProgressPullTarget(
        localId = bookmark.localId,
        remoteId = bookmark.remoteId,
        readingProgress = bookmark.readingProgress
    )
    return pullReadingProgressForTargets(listOf(target), serverId)[bookmarkRemoteId]
        ?: ReadingProgressPullResult.FAILED
}

/**
 * Process all pending actions for a specific bookmark.
 */
internal suspend fun BookmarkActionsRepository.processPendingActionsForBookmark(serverId: String, bookmarkRemoteId: String) {
    val actions = pendingActionDao.getProcessableActions(serverId, System.currentTimeMillis())
        .filter { it.bookmarkRemoteId == bookmarkRemoteId }

    for (action in actions) {
        executeAction(action, serverId)
    }
}

/**
 * Process all pending actions for a server. Called during sync.
 * Returns list of bookmark remote IDs that were processed.
 */
suspend fun BookmarkActionsRepository.processPendingActions(server: Server): List<String> {
    return actionMutex.withLock {
        withContext(appDispatchers.io) {
            val actions = pendingActionDao.getProcessableActions(server.id, System.currentTimeMillis())
            val processedIds = mutableListOf<String>()
            AppLogger.d("BookmarkActionsRepositorySync", "Found ${actions.size} processable actions for server ${server.id}")

            for (action in actions) {
                executeAction(action, server.id)
                processedIds.add(action.bookmarkRemoteId)
            }

            AppLogger.d("BookmarkActionsRepositorySync", "Finished processing all pending actions")
            processedIds
        }
    }
}

/**
 * Requeue failed actions and immediately attempt to process them.
 */
suspend fun BookmarkActionsRepository.retryFailedActions(server: Server) {
    pendingActionDao.requeueFailedActions(server.id)
    processPendingActions(server)
}

/**
 * Keeps a link the server refused among the failed changes, where the user is told about it and
 * can retry — for a save that had no screen or notification to report its failure on.
 */
suspend fun BookmarkActionsRepository.keepFailedSave(url: String, error: String?) {
    val server = serverRepository.servers.first().firstOrNull() ?: return
    pendingActionDao.insertAction(
        PendingActionEntity(
            bookmarkRemoteId = "",
            serverId = server.id,
            actionType = PendingActionType.CREATE_BOOKMARK,
            actionData = jsonSerializer.encodeToString(mapOf("url" to url)),
            createdAt = System.currentTimeMillis(),
            lastError = error,
            status = PendingActionEntity.STATUS_FAILED
        )
    )
}

/**
 * Discard all failed actions for a server (explicit user choice).
 */
suspend fun BookmarkActionsRepository.discardFailedActions(serverId: String) {
    pendingActionDao.deleteFailedActions(serverId)
}

/**
 * Get list of bookmark remote IDs that have pending actions.
 */
suspend fun BookmarkActionsRepository.getPendingActionBookmarkIds(serverId: String): List<String> {
    return pendingActionDao.getPendingActionsList(serverId).map { it.bookmarkRemoteId }.distinct()
}

/**
 * The two actions that name a highlight rather than a bookmark. Their queued row may carry an
 * empty bookmark id — a highlight whose bookmark row was gone when the v13 migration rebuilt
 * the queue — and they never use it.
 */
private val HIGHLIGHT_ONLY_ACTIONS = setOf(
    PendingActionType.DELETE_HIGHLIGHT,
    PendingActionType.UPDATE_HIGHLIGHT
)

private const val TEMP_HIGHLIGHT_PREFIX = "temp_"

/**
 * The highlight a queued action names, when that is still the temporary id of a highlight created
 * on this device; null for every other action.
 */
private fun BookmarkActionsRepository.tempHighlightIdOf(action: PendingActionEntity): String? {
    val key = when (action.actionType) {
        PendingActionType.CREATE_HIGHLIGHT -> "tempId"
        in HIGHLIGHT_ONLY_ACTIONS -> "highlightId"
        else -> return null
    }
    return runCatching { jsonSerializer.decodeFromString<Map<String, String?>>(action.actionData)[key] }
        .getOrNull()
        ?.takeIf { it.startsWith(TEMP_HIGHLIGHT_PREFIX) }
}

private fun BookmarkActionsRepository.withHighlightId(action: PendingActionEntity, highlightId: String) =
    action.copy(
        actionData = jsonSerializer.encodeToString(
            jsonSerializer.decodeFromString<Map<String, String?>>(action.actionData) +
                ("highlightId" to highlightId)
        )
    )

/**
 * Points the edits queued against [tempId] at [serverHighlightId], in the queue so they survive a
 * restart and in memory for the ones already read from it.
 *
 * @return whether any of them changes the highlight's note or colour.
 */
private suspend fun BookmarkActionsRepository.adoptServerHighlightId(
    serverId: String,
    tempId: String,
    serverHighlightId: String
): Boolean {
    syncedHighlightIds[tempId] = serverHighlightId
    val edits = pendingActionDao.getPendingActionsList(serverId)
        .filter { it.actionType in HIGHLIGHT_ONLY_ACTIONS && tempHighlightIdOf(it) == tempId }
    edits.forEach { pendingActionDao.updateAction(withHighlightId(it, serverHighlightId)) }
    return edits.any { it.actionType == PendingActionType.UPDATE_HIGHLIGHT }
}

/**
 * Execute a single pending action.
 *
 * An edit of a highlight the server does not know yet waits for that highlight's own creation; if
 * nothing is left in the queue to create it, there is nothing to edit and the action is dropped.
 */
internal suspend fun BookmarkActionsRepository.executeAction(queued: PendingActionEntity, serverId: String) {
    var action = queued
    val tempHighlightId = tempHighlightIdOf(queued)
    if (tempHighlightId != null && queued.actionType in HIGHLIGHT_ONLY_ACTIONS) {
        val syncedId = syncedHighlightIds[tempHighlightId]
        if (syncedId == null) {
            val creationQueued = pendingActionDao.getPendingActionsList(serverId).any {
                it.actionType == PendingActionType.CREATE_HIGHLIGHT && tempHighlightIdOf(it) == tempHighlightId
            }
            if (!creationQueued) pendingActionDao.deleteAction(queued)
            return
        }
        action = withHighlightId(queued, syncedId)
    }
    AppLogger.d("BookmarkActionsRepositorySync", "executeAction START ${action.actionType} bookmark=${action.bookmarkRemoteId}")
    try {
        // Get server from repository - collect the flow
        val servers = serverRepository.servers.first()
        val server: Server? = servers.find { it.id == serverId }
        if (server == null) {
            AppLogger.e("BookmarkActionsRepositorySync", "Server not found for action: $serverId")
            return
        }

        // The queued row holds the server's own bookmark id, so it is what the API is called
        // with — including for a DELETE, whose local row is already gone by the time this runs.
        // The highlight actions carry a highlightId in their actionData and never use it.
        //
        // Deliberately no local lookup first: the action is the user's intent, and the row
        // being absent locally is not evidence the server has nothing to act on. A 404 comes
        // back through [recordActionFailure] as a permanent failure, which parks the action
        // for the user rather than discarding it here.
        val bookmarkId: String = action.bookmarkRemoteId
        if (bookmarkId.isEmpty() && action.actionType !in HIGHLIGHT_ONLY_ACTIONS &&
            action.actionType != PendingActionType.CREATE_BOOKMARK
        ) {
            AppLogger.e("BookmarkActionsRepositorySync", "${action.actionType} action has no bookmark id")
            pendingActionDao.deleteAction(action)
            return
        }

        AppLogger.d("BookmarkActionsRepositorySync", "Executing ${action.actionType} on server with bookmark ID $bookmarkId")

        when (action.actionType) {
            PendingActionType.CREATE_BOOKMARK -> {
                val data = jsonSerializer.decodeFromString<Map<String, String>>(action.actionData)
                // The next sync brings the bookmark itself in.
                data["url"]?.let { remoteDataSource.createBookmark(server, it) }
            }
            PendingActionType.ARCHIVE -> {
                remoteDataSource.updateBookmark(server, bookmarkId, BookmarksBookmarkIdPatchRequest(archived = true))
            }
            PendingActionType.UNARCHIVE -> {
                remoteDataSource.updateBookmark(server, bookmarkId, BookmarksBookmarkIdPatchRequest(archived = false))
            }
            PendingActionType.FAVOURITE -> {
                remoteDataSource.updateBookmark(server, bookmarkId, BookmarksBookmarkIdPatchRequest(favourited = true))
            }
            PendingActionType.UNFAVOURITE -> {
                remoteDataSource.updateBookmark(server, bookmarkId, BookmarksBookmarkIdPatchRequest(favourited = false))
            }
            PendingActionType.DELETE -> {
                try {
                    remoteDataSource.deleteBookmark(server, bookmarkId)
                } catch (e: Exception) {
                    // Already gone on the server — the desired end state is achieved.
                    if (e.hasHttpStatus(404)) {
                        AppLogger.w("BookmarkActionsRepositorySync", "Bookmark $bookmarkId not found on server, treating delete as done")
                    } else {
                        throw e
                    }
                }
            }
            PendingActionType.UPDATE_TAGS -> {
                val data = jsonSerializer.decodeFromString<Map<String, List<String>>>(action.actionData)
                val newTags = data["tags"] ?: emptyList()

                // Fetch current bookmark to get existing tags
                val bookmarkDto = remoteDataSource.fetchBookmark(server, bookmarkId, includeContent = false)
                val currentTags = bookmarkDto.tags?.map { it.name ?: "" }?.filter { it.isNotBlank() } ?: emptyList()
                val currentTagIds = bookmarkDto.tags?.associate { (it.name ?: "") to (it.id ?: "") } ?: emptyMap()

                // Determine which tags to add and remove
                val tagsToAdd = newTags.filter { it !in currentTags }
                val tagsToRemove = currentTags.filter { it !in newTags }

                // Remove tags that are no longer in the list
                if (tagsToRemove.isNotEmpty()) {
                    val tagIdsToRemove = tagsToRemove.mapNotNull { currentTagIds[it] }
                    if (tagIdsToRemove.isNotEmpty()) {
                        remoteDataSource.detachTags(server, bookmarkId, tagIdsToRemove)
                    } else {
                        AppLogger.w("BookmarkActionsRepositorySync", "Could not find tag IDs for tags to remove: $tagsToRemove")
                    }
                }

                // Add new tags
                if (tagsToAdd.isNotEmpty()) {
                    remoteDataSource.attachTags(server, bookmarkId, tagsToAdd)
                }
            }
            PendingActionType.MARK_READ, PendingActionType.MARK_UNREAD -> {
                // Legacy actions -- reading progress is now synced via UPDATE_READING_PROGRESS.
                AppLogger.d("BookmarkActionsRepositorySync", "Skipping legacy ${action.actionType} action")
            }
            PendingActionType.UPDATE_READING_PROGRESS -> {
                val data = jsonSerializer.decodeFromString<Map<String, String>>(action.actionData)
                val progressPercent = data["progressPercent"]?.toIntOrNull() ?: 0
                AppLogger.d("ReadProgressSync", "executing pending action -- pushing ${progressPercent}% for bookmark $bookmarkId to server")
                // false means the server will never keep progress for this bookmark (not a
                // link), so the action is dropped below like a successful one. Every other
                // rejection throws and lands in recordActionFailure.
                val stored = remoteDataSource.updateReadingProgress(server, bookmarkId, progressPercent)
                AppLogger.d("ReadProgressSync", "push stored=$stored")
            }
            PendingActionType.MOVE_TO_LIST -> {
                val data = jsonSerializer.decodeFromString<Map<String, String>>(action.actionData)
                val listId = data["listId"] ?: return
                remoteDataSource.addBookmarkToList(server, listId, bookmarkId)
            }
            PendingActionType.REMOVE_FROM_LIST -> {
                val data = jsonSerializer.decodeFromString<Map<String, String>>(action.actionData)
                val listId = data["listId"] ?: return
                remoteDataSource.removeBookmarkFromList(server, listId, bookmarkId)
            }
            PendingActionType.CREATE_HIGHLIGHT -> {
                val data = jsonSerializer.decodeFromString<Map<String, String?>>(action.actionData)
                val text = data["text"] ?: return
                val startOffset = data["startOffset"]?.toInt() ?: 0
                val endOffset = data["endOffset"]?.toInt() ?: 0
                val note = data["note"]
                val color = data["color"]
                val tempId = data["tempId"]  // Get the temp ID we stored
                val result = remoteDataSource.createHighlight(server, bookmarkId, text, startOffset, endOffset, note, color)

                val highlightServerId = result.id

                // Update local DB: Replace temp ID with real server ID
                if (tempId != null && highlightServerId != null && highlightDao != null) {
                    val editedSince = adoptServerHighlightId(serverId, tempId, highlightServerId)
                    try {
                        val existingHighlight = highlightDao?.getHighlightByRemoteId(tempId)
                        if (existingHighlight != null) {
                            // Update the highlight with the real server ID and any other server data
                            highlightDao?.updateHighlight(existingHighlight.copy(
                                remoteId = highlightServerId,
                                text = result.text ?: existingHighlight.text,
                                startOffset = result.startOffset?.toInt() ?: existingHighlight.startOffset,
                                endOffset = result.endOffset?.toInt() ?: existingHighlight.endOffset,
                                note = if (editedSince) existingHighlight.note else result.note,
                                color = if (editedSince) existingHighlight.color else result.color?.value,
                                createdAt = try {
                                    kotlin.time.Instant.parse(result.createdAt ?: "").toEpochMilliseconds()
                                } catch (e: Exception) { existingHighlight.createdAt }
                            ))
                        } else {
                            AppLogger.w("BookmarkActionsRepositorySync", "Could not find highlight with tempId=$tempId")
                        }
                    } catch (e: Exception) {
                        AppLogger.e("BookmarkActionsRepositorySync", "Error updating highlight with server ID: ${e.message}")
                    }
                }
            }
            PendingActionType.DELETE_HIGHLIGHT -> {
                val data = jsonSerializer.decodeFromString<Map<String, String>>(action.actionData)
                val hId = data["highlightId"]
                if (hId == null) {
                    AppLogger.e("BookmarkActionsRepositorySync", "highlightId is null in DELETE_HIGHLIGHT action data")
                    return
                }

                try {
                    remoteDataSource.deleteHighlight(server, hId)
                } catch (e: Exception) {
                    // If highlight doesn't exist on server (404), treat as success
                    // The desired end state (highlight deleted) is already achieved
                    val errorMsg = e.message?.lowercase() ?: ""
                    if (errorMsg.contains("404") || errorMsg.contains("not found")) {
                        AppLogger.w("BookmarkActionsRepositorySync", "Highlight $hId not found on server, treating as already deleted")
                        // Don't rethrow - let it proceed to delete the action from queue
                    } else {
                        throw e
                    }
                }
            }
            PendingActionType.UPDATE_HIGHLIGHT -> {
                val data = jsonSerializer.decodeFromString<Map<String, String?>>(action.actionData)
                val hId = data["highlightId"] ?: return
                val note = data["note"]
                val color = data["color"]
                remoteDataSource.updateHighlight(server, hId, note, color)
            }
        }

        // Delete action after successful execution
        pendingActionDao.deleteAction(action)
        AppLogger.d("BookmarkActionsRepositorySync", "executeAction SUCCESS ${action.actionType} bookmark=${action.bookmarkRemoteId}")

    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLogger.e("BookmarkActionsRepo", "Failed to execute pending action: ${e.message}", e)
        recordActionFailure(action, e)
    }
}

private const val MAX_ACTION_RETRIES = 5
private val PERMANENT_HTTP_STATUSES = listOf(400, 404, 409, 422)

/**
 * Classifies a pending-action failure. Permanent server rejections and exhausted
 * retries mark the action failed — preserved for the user to retry or discard —
 * instead of the old behavior of silently deleting it. Transient failures get an
 * exponential backoff window so a flaky network can't burn through the retry budget.
 */
internal suspend fun BookmarkActionsRepository.recordActionFailure(action: PendingActionEntity, e: Exception) {
    val permanent = PERMANENT_HTTP_STATUSES.any { e.hasHttpStatus(it) }
    // A 401 can't succeed until the user re-authenticates — park the action without
    // burning retries; retryFailedActions() requeues it after re-auth.
    val unauthorized = e.hasHttpStatus(401)

    if (permanent || unauthorized) {
        pendingActionDao.updateAction(
            action.copy(status = PendingActionEntity.STATUS_FAILED, lastError = e.message)
        )
        AppLogger.e(
            "BookmarkActionsRepositorySync",
            "Action ${action.actionType} for bookmark ${action.bookmarkRemoteId} marked failed (${if (unauthorized) "auth" else "permanent"}): ${e.message}"
        )
        return
    }

    val newRetryCount = action.retryCount + 1
    if (newRetryCount >= MAX_ACTION_RETRIES) {
        pendingActionDao.updateAction(
            action.copy(
                retryCount = newRetryCount,
                lastError = e.message,
                status = PendingActionEntity.STATUS_FAILED
            )
        )
        AppLogger.e(
            "BookmarkActionsRepositorySync",
            "Action failed after $newRetryCount retries: ${action.actionType} for bookmark ${action.bookmarkRemoteId}"
        )
    } else {
        val backoffMinutes = minOf(1L shl newRetryCount, 60L)
        pendingActionDao.updateAction(
            action.copy(
                retryCount = newRetryCount,
                lastError = e.message,
                nextAttemptAt = System.currentTimeMillis() + backoffMinutes * 60_000L
            )
        )
    }
}
