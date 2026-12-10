package com.karakept.app.domain

import com.karakept.app.data.model.FilterConfig
import com.karakept.app.data.model.FilterStatus

/**
 * Turns a search scope into Karakeep's search query language (`is:fav`, `list:"…"`, `#"…"`).
 *
 * The qualifiers only narrow the server's top hits; the local view predicate decides what is
 * shown. So anything the language cannot express — read state, offline copies, a name holding a
 * `"` (the parser has no escape) — is left out rather than approximated.
 */
object SearchQueryUtils {

    fun buildServerQuery(text: String, scope: FilterConfig, listNames: Map<String, String>): String {
        val parts = mutableListOf(text.trim())
        // Mirrors the view predicate: a single-list view applies no status at all.
        if (scope.lists.size != 1) {
            when (scope.status) {
                FilterStatus.ALL -> parts += "-is:archived"
                FilterStatus.FAVORITES -> parts += "is:fav"
                FilterStatus.ARCHIVED -> parts += "is:archived"
                FilterStatus.ALL_INCLUDING_ARCHIVED, FilterStatus.OFFLINE -> Unit
            }
        }
        orGroup(scope.lists.mapNotNull { listNames[it] }, "list:")?.let(parts::add)
        orGroup(scope.tags, "#")?.let(parts::add)
        return parts.filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun orGroup(values: List<String>, qualifier: String): String? {
        val terms = values.filterNot { '"' in it }.map { "$qualifier\"$it\"" }
        return when (terms.size) {
            0 -> null
            1 -> terms.single()
            else -> terms.joinToString(" or ", "(", ")")
        }
    }
}
