package com.karakept.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Says what connecting to an `http://` server exposes. Draws nothing for any other [url]. */
@Composable
fun InsecureUrlWarning(url: String, modifier: Modifier = Modifier) {
    if (!url.trim().startsWith("http://", ignoreCase = true)) return
    Text(
        text = "This connection is not encrypted: anyone on the network can read your API key " +
            "and bookmarks. Use https:// outside a network you trust.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier
    )
}
