package com.karakept.app.ui.components.bookmark

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.karakept.app.data.model.Bookmark
import com.karakept.app.ui.icons.AppIcons

/**
 * Whether bookmark rows mark which ones are archived or favorited. Off in a view, where the view
 * already says it; on in search results, which mix every view and where that is the context the
 * user has forgotten.
 */
val LocalShowBookmarkStateMarkers = staticCompositionLocalOf { false }

/** Small archived / favorite icons for a row's metadata band, under [LocalShowBookmarkStateMarkers]. */
@Composable
fun BookmarkStateMarkers(bookmark: Bookmark, modifier: Modifier = Modifier) {
    if (!LocalShowBookmarkStateMarkers.current) return
    if (!bookmark.isArchived && !bookmark.isStarred) return
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = modifier.padding(end = 8.dp)) {
        if (bookmark.isStarred) {
            Icon(AppIcons.Default.Star, contentDescription = "Favorite", tint = tint, modifier = Modifier.size(16.dp))
        }
        if (bookmark.isArchived) {
            Icon(AppIcons.Default.Archive, contentDescription = "Archived", tint = tint, modifier = Modifier.size(16.dp))
        }
    }
}
