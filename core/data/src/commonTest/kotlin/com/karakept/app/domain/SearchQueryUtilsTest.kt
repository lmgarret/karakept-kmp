package com.karakept.app.domain

import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchQueryUtilsTest {

    private fun build(text: String, scope: FilterConfig, listNames: Map<String, String> = emptyMap()) =
        SearchQueryUtils.buildServerQuery(text, scope, listNames)

    @Test
    fun plainTextWithNoScope() = assertEquals(
        "rust async",
        build("rust async", FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED))
    )

    @Test
    fun textIsTrimmed() = assertEquals(
        "rust",
        build("  rust  ", FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED))
    )

    @Test
    fun favoritesAddsIsFav() = assertEquals("rust is:fav", build("rust", FilterConfig(status = FilterStatus.FAVORITES)))

    @Test
    fun archivedAddsIsArchived() =
        assertEquals("rust is:archived", build("rust", FilterConfig(status = FilterStatus.ARCHIVED)))

    @Test
    fun allViewExcludesArchived() =
        assertEquals("rust -is:archived", build("rust", FilterConfig(status = FilterStatus.ALL)))

    @Test
    fun singleListAppliesNoStatus() = assertEquals(
        "rust list:\"L\"",
        build("rust", FilterConfig(status = FilterStatus.ALL, lists = listOf("l")), mapOf("l" to "L"))
    )

    @Test
    fun severalListsKeepStatus() = assertEquals(
        "rust -is:archived (list:\"A\" or list:\"B\")",
        build("rust", FilterConfig(status = FilterStatus.ALL, lists = listOf("a", "b")), mapOf("a" to "A", "b" to "B"))
    )

    @Test
    fun offlineAddsNothing() = assertEquals("rust", build("rust", FilterConfig(status = FilterStatus.OFFLINE)))

    @Test
    fun singleListIsQuoted() = assertEquals(
        "rust list:\"Reading list\"",
        build("rust", FilterConfig(lists = listOf("l1")), mapOf("l1" to "Reading list"))
    )

    @Test
    fun severalListsAreOred() = assertEquals(
        "rust (list:\"A\" or list:\"B\")",
        build("rust", FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, lists = listOf("a", "b")), mapOf("a" to "A", "b" to "B"))
    )

    @Test
    fun tagWithSpacesIsQuoted() =
        assertEquals("rust #\"to read\"", build("rust", FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, tags = listOf("to read"))))

    @Test
    fun severalTagsAreOred() =
        assertEquals("rust (#\"a\" or #\"b\")", build("rust", FilterConfig(status = FilterStatus.ALL_INCLUDING_ARCHIVED, tags = listOf("a", "b"))))

    @Test
    fun listNameWithQuoteIsOmitted() = assertEquals(
        "rust",
        build("rust", FilterConfig(lists = listOf("l1")), mapOf("l1" to "My \"best\""))
    )

    @Test
    fun unknownListIdIsOmitted() = assertEquals("rust", build("rust", FilterConfig(lists = listOf("gone"))))

    @Test
    fun statusListAndTagCombine() = assertEquals(
        "rust is:fav (list:\"L\" or list:\"M\") #\"t\"",
        build(
            "rust",
            FilterConfig(status = FilterStatus.FAVORITES, lists = listOf("l", "m"), tags = listOf("t")),
            mapOf("l" to "L", "m" to "M")
        )
    )
}
