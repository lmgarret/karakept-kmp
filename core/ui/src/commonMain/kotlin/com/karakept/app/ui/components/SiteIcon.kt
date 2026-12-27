package com.karakept.app.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.karakept.app.ui.icons.AppIcons
import com.karakept.app.ui.theme.LocalEinkMode
import com.karakept.app.utils.FaviconUtils

/**
 * Whether the user agreed to fetch site icons. They come from a third party, which learns every
 * domain it is asked about, so this is off unless the setting is on.
 */
val LocalSiteIconsEnabled = staticCompositionLocalOf { false }

/** The icon of the site [url] is on, or a globe when site icons are off. */
@Composable
fun SiteIcon(
    url: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val iconUrl = if (LocalSiteIconsEnabled.current) FaviconUtils.getFaviconUrl(url) else ""
    if (iconUrl.isBlank()) {
        Icon(
            imageVector = AppIcons.Default.Language,
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
    } else {
        AsyncImage(
            model = ImageRequest.Builder(LocalPlatformContext.current)
                .data(iconUrl)
                .crossfade(!LocalEinkMode.current.animationsDisabled)
                .build(),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    }
}
