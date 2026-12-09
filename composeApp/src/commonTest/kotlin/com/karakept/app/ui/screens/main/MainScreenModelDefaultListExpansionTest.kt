package com.karakept.app.ui.screens.main

import com.karakept.app.data.model.DefaultListType
import com.karakept.api.model.KarakeepList
import io.mockk.every
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenModelDefaultListExpansionTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var harness: MainScreenModelHarness
    private val lists = MutableStateFlow<List<KarakeepList>>(emptyList())

    private val hierarchy = listOf(
        KarakeepList(id = "root", name = "Root", type = KarakeepList.Type.MANUAL),
        KarakeepList(id = "mid", name = "Mid", type = KarakeepList.Type.MANUAL, parentId = "root"),
        KarakeepList(id = "leaf", name = "Leaf", type = KarakeepList.Type.MANUAL, parentId = "mid"),
        KarakeepList(id = "other", name = "Other", type = KarakeepList.Type.MANUAL)
    )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        harness = MainScreenModelHarness(testDispatcher)
        every { harness.listRepository.lists } returns lists
        every { harness.settingsRepository.defaultListType } returns flowOf(DefaultListType.SPECIFIC_LIST)
        every { harness.settingsRepository.defaultListId } returns flowOf("leaf")
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `default list's parents expand once the lists load after startup`() = runTest(testDispatcher) {
        val model = harness.createModel()
        advanceUntilIdle()
        assertEquals(emptySet(), model.expandedLists.value)

        lists.value = hierarchy
        advanceUntilIdle()

        assertEquals(setOf("root", "mid"), model.expandedLists.value)
    }

    @Test
    fun `default list's parents expand when the lists are already loaded`() = runTest(testDispatcher) {
        lists.value = hierarchy

        val model = harness.createModel()
        advanceUntilIdle()

        assertEquals(setOf("root", "mid"), model.expandedLists.value)
    }
}
