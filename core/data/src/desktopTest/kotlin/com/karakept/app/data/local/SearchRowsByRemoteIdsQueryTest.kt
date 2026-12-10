package com.karakept.app.data.local

import com.karakept.app.data.local.entity.BookmarkEntity
import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import com.karakept.app.data.model.ReadFilter
import com.karakept.app.data.repository.BookmarkViewQueries
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals

/** Server search hits read back from the table, through the scope's own view predicate. */
internal class SearchRowsByRemoteIdsQueryTest : InMemoryDatabaseTest() {
    private val serverId = "server-1"
    private val everything = FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED)

    private fun row(id: String, isArchived: Boolean = false, isRead: Boolean = false) = BookmarkEntity(
        remoteId = id,
        serverId = serverId,
        url = "https://example.com/$id",
        title = "Bookmark $id",
        content = null,
        imageUrl = null,
        bannerImageAssetId = null,
        screenshotAssetId = null,
        description = null,
        createdAt = 1_700_000_000_000L,
        isArchived = isArchived,
        isStarred = false,
        isRead = isRead,
        tags = "",
        listIds = ""
    )

    private suspend fun read(scope: FilterConfig, ids: List<String>) =
        BookmarkViewQueries(db.bookmarkDao())
            .readSearchHits(serverId, scope, ids)
            .map { it.remoteId }

    @Test
    fun rowsComeBackInRankOrder() = runBlocking {
        db.bookmarkDao().insertBookmarks(listOf(row("r1"), row("r2"), row("r3")))

        assertEquals(listOf("r3", "r1"), read(everything, listOf("r3", "r1")))
    }

    @Test
    fun scopePredicateFiltersHits() = runBlocking {
        db.bookmarkDao().insertBookmarks(listOf(row("r1", isArchived = true), row("r2")))

        assertEquals(listOf("r1"), read(FilterConfig(status = FilterStatus.ARCHIVED), listOf("r1", "r2")))
    }

    @Test
    fun readFilterAppliesToHits() = runBlocking {
        db.bookmarkDao().insertBookmarks(listOf(row("r1", isRead = true), row("r2")))

        assertEquals(listOf("r2"), read(everything.copy(readFilter = ReadFilter.UNREAD), listOf("r1", "r2")))
    }

    @Test
    fun hitsMissingLocallyAreSkipped() = runBlocking {
        db.bookmarkDao().insertBookmarks(listOf(row("r1")))

        assertEquals(listOf("r1"), read(everything, listOf("gone", "r1")))
    }

    @Test
    fun noHitsReadsNothing() = runBlocking {
        db.bookmarkDao().insertBookmarks(listOf(row("r1")))

        assertEquals(emptyList(), read(everything, emptyList()))
    }
}
