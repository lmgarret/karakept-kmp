package com.karakept.app.ui.screens.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.karakept.app.data.model.SearchSource
import com.karakept.app.ui.components.FloatingBusyCard
import com.karakept.app.ui.components.LoadingDotsIndicator
import com.karakept.app.ui.icons.AppIcons
import com.karakept.app.ui.theme.LocalEinkMode

internal const val SEARCH_SCOPE_EMOJI_TAG = "search_scope_emoji"
internal const val SEARCH_PROGRESS_TAG = "search_progress"
internal const val SEARCH_BUSY_CARD_TAG = "search_busy_card"

internal const val OFFLINE_SEARCH_HINT = "Offline: searching titles and links only"

/**
 * What a search covers, under the search field: a removable chip per thing narrowing it (none when
 * it covers everything), a hint when the results are the local fallback, and off e-ink a progress
 * strip while the server is asked. On e-ink that busy state is [SearchBusyOverlay]'s. Tapping a
 * chip opens the filter panel, which edits the same scope.
 */
@Composable
fun SearchScopeBar(
    chips: List<SearchScopeChip>,
    source: SearchSource?,
    isSearching: Boolean,
    onRemoveChip: (SearchScopeChip) -> Unit,
    onEditScope: () -> Unit,
    modifier: Modifier = Modifier
) {
    val eink = LocalEinkMode.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (isSearching && !eink.animationsDisabled) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag(SEARCH_PROGRESS_TAG))
        }
        if (chips.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                chips.forEach { chip ->
                    SearchScopeChipItem(chip, onClick = onEditScope, onRemove = { onRemoveChip(chip) })
                }
            }
        }
        if (source == SearchSource.LOCAL) {
            Text(
                text = OFFLINE_SEARCH_HINT,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun SearchScopeChipItem(chip: SearchScopeChip, onClick: () -> Unit, onRemove: () -> Unit) {
    val eink = LocalEinkMode.current
    InputChip(
        selected = true,
        onClick = onClick,
        label = { Text(chip.label) },
        leadingIcon = { SearchScopeIcon(chip) },
        trailingIcon = {
            Icon(
                AppIcons.Default.Close,
                contentDescription = "Remove ${chip.label}",
                modifier = Modifier.size(InputChipDefaults.IconSize).clickable(onClick = onRemove)
            )
        },
        // Its selected fill is the page colour under highContrast, so the outline is what makes it
        // a chip.
        border = if (eink.highContrast) {
            InputChipDefaults.inputChipBorder(
                enabled = true,
                selected = true,
                selectedBorderColor = MaterialTheme.colorScheme.outline,
                selectedBorderWidth = 1.dp
            )
        } else null,
        modifier = Modifier.testTag(searchScopeChipTag(chip))
    )
}

/** The icon the drawer or the filter panel gives the same thing, so a chip says what it is. */
@Composable
private fun SearchScopeIcon(chip: SearchScopeChip) {
    if (chip.emoji != null) {
        Text(chip.emoji, modifier = Modifier.testTag(SEARCH_SCOPE_EMOJI_TAG))
        return
    }
    val icon = when (chip.kind) {
        SearchScopeKind.LIST -> AppIcons.AutoMirrored.Filled.List
        SearchScopeKind.FAVORITES -> AppIcons.Default.Star
        SearchScopeKind.ARCHIVED -> AppIcons.Default.Archive
        SearchScopeKind.OFFLINE -> AppIcons.Default.CloudDone
        SearchScopeKind.TAG -> AppIcons.AutoMirrored.Filled.Label
        SearchScopeKind.UNREAD -> AppIcons.Default.Circle
        SearchScopeKind.IN_PROGRESS -> AppIcons.AutoMirrored.Outlined.MenuBook
        SearchScopeKind.READ -> AppIcons.Default.DoneAll
        SearchScopeKind.DOWNLOADED -> AppIcons.Default.OfflinePin
        SearchScopeKind.NOT_DOWNLOADED -> AppIcons.Outlined.CloudOff
    }
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier.size(InputChipDefaults.IconSize).testTag(searchScopeIconTag(chip.kind))
    )
}

internal fun searchScopeChipTag(chip: SearchScopeChip) = "search_scope_chip_${chip.kind.name}_${chip.key}"
internal fun searchScopeIconTag(kind: SearchScopeKind) = "search_scope_icon_${kind.name}"

/** The e-ink form of a search's busy state: a screen-level card rather than a sweeping strip. */
@Composable
fun SearchBusyOverlay(isSearching: Boolean, modifier: Modifier = Modifier) {
    if (!isSearching || !LocalEinkMode.current.animationsDisabled) return
    FloatingBusyCard(modifier = modifier.testTag(SEARCH_BUSY_CARD_TAG)) {
        LoadingDotsIndicator(label = "Searching…", dotSize = 8.dp)
    }
}
