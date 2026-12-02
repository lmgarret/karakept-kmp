package com.karakept.app.ui.screens.main

import com.karakept.app.data.model.BookmarkCursor
import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import com.karakept.app.data.model.SYNC_KEY_ARCHIVED
import com.karakept.app.data.model.SortOption
import com.karakept.app.ui.screens.main.MainScreenModelHarness.Companion.bookmark
import io.mockk.coVerify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Two things the list has to get right about the view it is showing: that the sort it was asked
 * for is the sort the rows are read with, and that the "N new" pill counts what actually arrived
 * above the user.
 *
 * The sort half used to be about a walk carrying its sort across pages. The rows are read by
 * offset now, and the sort is part of the view's own definition, so what is left to check is that
 * it reaches the query at all — and keeps reaching it, since a page read with a different sort
 * would return rows belonging at other indices.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenModelPaginationSortingTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var harness: MainScreenModelHarness

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        harness = MainScreenModelHarness(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ── the sort reaches the query ─────────────────────────────

    @Test
    fun `the default sort is the one the first page is read with`() = runTest(testDispatcher) {
        harness.publish((1L..20L).map(::bookmark))
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()

        assertTrue(harness.readFilters.isNotEmpty())
        assertTrue(harness.readFilters.all { it.sort == SortOption.NEWEST })
        job.cancel()
    }

    @Test
    fun `changing the sort re-reads the view with it`() = runTest(testDispatcher) {
        harness.publish((1L..20L).map(::bookmark))
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()

        for (sort in listOf(SortOption.OLDEST, SortOption.TITLE_AZ, SortOption.READING_TIME_LONG)) {
            harness.clearReads()
            model.applyFilter(FilterConfig(sort = sort))
            advanceUntilIdle()

            assertTrue(harness.readFilters.isNotEmpty(), "$sort: the view was re-read")
            assertTrue(
                harness.readFilters.all { it.sort == sort },
                "$sort: a page read with another sort holds rows belonging at other indices"
            )
        }
        job.cancel()
    }

    @Test
    fun `every page of a view is read with the same sort`() = runTest(testDispatcher) {
        harness.publish((1L..300L).map(::bookmark))
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        model.applyFilter(FilterConfig(sort = SortOption.TITLE_AZ))
        advanceUntilIdle()
        harness.clearReads()

        model.reportVisibleSlots(200..210)
        advanceUntilIdle()

        assertTrue(harness.readFilters.isNotEmpty())
        assertTrue(harness.readFilters.all { it.sort == SortOption.TITLE_AZ })
        job.cancel()
    }

    // ── the list version, which decides whether the viewport is re-pinned ──

    @Test
    fun `a write re-reads the list without bumping its version`() = runTest(testDispatcher) {
        // The version is what makes PreserveListScrollAnchor drop its anchor and scroll to the
        // top. A sync landing rows must not do that, or the list blinks away from where the user
        // was reading.
        harness.publish((1L..20L).map(::bookmark))
        val model = harness.createModel()
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        val versionBefore = model.bookmarkListVersion.value
        harness.clearReads()

        harness.publish((1L..30L).map(::bookmark))
        advanceUntilIdle()

        assertEquals(30, model.bookmarkWindow.value.total, "the rows arrived")
        assertEquals(versionBefore, model.bookmarkListVersion.value, "and the viewport held")
        job.cancel()
    }

    @Test
    fun `switching view bumps the version so the list scrolls to the top`() =
        runTest(testDispatcher) {
            harness.publish((1L..20L).map(::bookmark))
            val model = harness.createModel()
            val job = launch { model.bookmarkWindow.collect {} }
            advanceUntilIdle()
            val versionBefore = model.bookmarkListVersion.value

            model.applyFilter(FilterConfig(status = FilterStatus.ARCHIVED))
            advanceUntilIdle()

            assertTrue(
                model.bookmarkListVersion.value > versionBefore,
                "a different view is not the same list changed"
            )
            job.cancel()
        }

    // ── the "N new" pill ───────────────────────────────────────

    /** A model showing a 200-row view, with the user scrolled to slot 40. */
    private suspend fun modelScrolledTo(slot: Int): MainScreenModel {
        harness.publish((1L..200L).map(::bookmark))
        val model = harness.createModel()
        model.reportVisibleSlots(slot..(slot + 9))
        return model
    }

    @Test
    fun `scrolling without a sync never raises the pill`() = runTest(testDispatcher) {
        // The bug this replaces: the count was taken by looking for an anchor row among the
        // loaded rows, and the list drops the pages it has scrolled away from. The anchor was
        // then usually missing, the walk moved it down to whatever was on screen, and scrolling
        // back up reported those rows as new — with no sync anywhere in sight.
        val model = modelScrolledTo(0)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()

        for (slot in listOf(0, 40, 120, 60, 10, 90, 5)) {
            model.reportVisibleSlots(slot..(slot + 9))
            advanceUntilIdle()
            assertEquals(0, model.newBookmarksAbove.value, "scrolled to $slot, no sync")
        }
        job.cancel()
    }

    @Test
    fun `a sync reports what landed above where the user was`() = runTest(testDispatcher) {
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()

        harness.arrivedAbove = 12
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()

        assertEquals(12, model.newBookmarksAbove.value)
        assertTrue(harness.countedBefore.isNotEmpty(), "the count was asked of the database")
        job.cancel()
    }

    @Test
    fun `the position the count is taken from is where the user was, not where they end up`() =
        runTest(testDispatcher) {
            val model = modelScrolledTo(40)
            val job = launch { model.bookmarkWindow.collect {} }
            advanceUntilIdle()
            val standingOn = model.bookmarkWindow.value.bookmarkAt(40)

            harness.setSyncing(true)
            advanceUntilIdle()
            // The list moves under the user while the sync runs.
            model.reportVisibleSlots(80..89)
            harness.setSyncing(false)
            advanceUntilIdle()

            assertEquals(standingOn?.localId, harness.countedBefore.last().localId)
            job.cancel()
        }

    @Test
    fun `scrolling up through the arrivals retires them`() = runTest(testDispatcher) {
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        harness.arrivedAbove = 10
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()
        assertEquals(10, model.newBookmarksAbove.value)

        model.reportVisibleSlots(6..15)
        advanceUntilIdle()
        assertEquals(6, model.newBookmarksAbove.value, "four of the ten have been scrolled past")

        model.reportVisibleSlots(0..9)
        advanceUntilIdle()
        assertEquals(0, model.newBookmarksAbove.value, "reaching the top retires all of them")
        job.cancel()
    }

    @Test
    fun `scrolling back down does not re-raise what was seen`() = runTest(testDispatcher) {
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        harness.arrivedAbove = 10
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()

        model.reportVisibleSlots(3..12)
        advanceUntilIdle()
        assertEquals(3, model.newBookmarksAbove.value)

        model.reportVisibleSlots(90..99)
        advanceUntilIdle()
        assertEquals(3, model.newBookmarksAbove.value, "the mark only ever falls")
        job.cancel()
    }

    @Test
    fun `a sync landing while the user is at the top raises nothing`() = runTest(testDispatcher) {
        val model = modelScrolledTo(0)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()

        harness.arrivedAbove = 8
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()

        assertEquals(
            0,
            model.newBookmarksAbove.value,
            "they are on screen, so the user is not being offered a trip to them"
        )
        job.cancel()
    }

    @Test
    fun `the pill leaves out bookmarks already read while they are faded`() =
        runTest(testDispatcher) {
            // Whether a row already read counts is decided by the query; what matters here is
            // that the list's own fading setting is what it is asked with.
            val model = modelScrolledTo(40)
            val job = launch { model.bookmarkWindow.collect {} }
            advanceUntilIdle()

            harness.setSyncing(true)
            advanceUntilIdle()
            harness.setSyncing(false)
            advanceUntilIdle()

            coVerify {
                harness.bookmarkRepository.countBookmarksBefore(any(), any(), any(), excludeRead = true, newerThanLocalId = any())
            }
            job.cancel()
        }

    @Test
    fun `tapping the pill empties it`() = runTest(testDispatcher) {
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        harness.arrivedAbove = 5
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()
        assertEquals(5, model.newBookmarksAbove.value)

        model.clearNewBookmarksAbove()
        advanceUntilIdle()

        assertEquals(0, model.newBookmarksAbove.value)
        job.cancel()
    }

    @Test
    fun `switching view forgets what a previous sync reported`() = runTest(testDispatcher) {
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        harness.arrivedAbove = 7
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()
        assertEquals(7, model.newBookmarksAbove.value)

        model.applyFilter(FilterConfig(status = FilterStatus.ARCHIVED))
        advanceUntilIdle()

        assertEquals(
            0,
            model.newBookmarksAbove.value,
            "a different view is a different question"
        )
        job.cancel()
    }

    @Test
    fun `a sync started in another view does not raise the pill in this one`() =
        runTest(testDispatcher) {
            val model = modelScrolledTo(40)
            val job = launch { model.bookmarkWindow.collect {} }
            advanceUntilIdle()
            harness.arrivedAbove = 9
            harness.setSyncing(true)
            advanceUntilIdle()

            model.applyFilter(FilterConfig(status = FilterStatus.ARCHIVED))
            advanceUntilIdle()
            model.reportVisibleSlots(40..49)
            advanceUntilIdle()
            harness.setSyncing(false)
            advanceUntilIdle()

            assertEquals(
                0,
                model.newBookmarksAbove.value,
                "the count was about the view the sync started in"
            )
            assertTrue(
                harness.countedIn.none { it.status == FilterStatus.ARCHIVED },
                "a cursor from the view left behind was never counted in this one"
            )
            job.cancel()
        }

    @Test
    fun `a view syncing when the user arrives counts from where they stand in it`() =
        runTest(testDispatcher) {
            val model = modelScrolledTo(40)
            val job = launch { model.bookmarkWindow.collect {} }
            advanceUntilIdle()
            harness.setSyncing(true)
            advanceUntilIdle()

            // The list switched to is already syncing, so isSyncing never falls in between.
            model.applyFilter(FilterConfig(status = FilterStatus.ARCHIVED))
            harness.setSyncing(true, key = SYNC_KEY_ARCHIVED)
            advanceUntilIdle()
            val topOfNewView = model.bookmarkWindow.value.bookmarkAt(0)!!
            model.reportVisibleSlots(5..14)
            advanceUntilIdle()

            harness.arrivedAbove = 3
            harness.setSyncing(false, key = SYNC_KEY_ARCHIVED)
            advanceUntilIdle()

            val countedInNewView = harness.countedBefore
                .filterIndexed { i, _ -> harness.countedIn[i].status == FilterStatus.ARCHIVED }
            assertEquals(
                listOf(BookmarkCursor.of(topOfNewView)),
                countedInNewView,
                "anchored on the row the user stood on in this view, not the one they left"
            )
            assertEquals(3, model.newBookmarksAbove.value)
            job.cancel()
        }

    @Test
    fun `only bookmarks inserted since the sync started are counted`() = runTest(testDispatcher) {
        // A list's sync also records which bookmarks belong to it, so bookmarks long on the
        // device can enter its view mid-sync. Those are not new; only rows inserted are.
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()

        harness.maxLocalId = 500
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.maxLocalId = 520
        harness.arrivedAbove = 2
        harness.setSyncing(false)
        advanceUntilIdle()

        assertEquals(listOf<Long?>(500), harness.countedNewerThan)
        assertEquals(2, model.newBookmarksAbove.value)
        job.cancel()
    }

    @Test
    fun `a later pass of the same refresh adds to the pill rather than emptying it`() =
        runTest(testDispatcher) {
            val model = modelScrolledTo(40)
            val job = launch { model.bookmarkWindow.collect {} }
            advanceUntilIdle()

            harness.maxLocalId = 500
            harness.setSyncing(true)
            advanceUntilIdle()
            harness.arrivedAbove = 3
            harness.setSyncing(false)
            advanceUntilIdle()
            assertEquals(3, model.newBookmarksAbove.value)

            // The view is synced again before the user has looked; this pass brings nothing.
            harness.maxLocalId = 503
            harness.setSyncing(true)
            advanceUntilIdle()
            harness.setSyncing(false)
            advanceUntilIdle()

            assertEquals(3, model.newBookmarksAbove.value, "the first pass's arrivals are still unseen")
            assertEquals(
                setOf(harness.countedBefore.first()),
                harness.countedBefore.toSet(),
                "both passes count from where the user stood when the first began"
            )
            assertEquals(listOf<Long?>(500, 500), harness.countedNewerThan)
            job.cancel()
        }

    @Test
    fun `a sync after the pill was emptied starts a count of its own`() = runTest(testDispatcher) {
        val model = modelScrolledTo(40)
        val job = launch { model.bookmarkWindow.collect {} }
        advanceUntilIdle()
        harness.maxLocalId = 500
        harness.arrivedAbove = 3
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()
        model.clearNewBookmarksAbove()

        harness.maxLocalId = 503
        harness.arrivedAbove = 1
        harness.setSyncing(true)
        advanceUntilIdle()
        harness.setSyncing(false)
        advanceUntilIdle()

        assertEquals(listOf<Long?>(500, 503), harness.countedNewerThan)
        assertEquals(1, model.newBookmarksAbove.value)
        job.cancel()
    }
}
