package com.example.geckobrowser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(
    isLoading: Boolean,
    canBookmark: Boolean,
    isBookmarked: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onHome: () -> Unit,
    onReload: () -> Unit,
    onToggleBookmark: () -> Unit,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    adBlockEnabled: Boolean,
    adBlockedCount: Int,
    canToggleSite: Boolean,
    siteAllowlisted: Boolean,
    onToggleAdBlock: () -> Unit,
    onToggleSite: () -> Unit,
    onSettings: () -> Unit,
    canUsePage: Boolean,
    isDesktop: Boolean,
    onFind: () -> Unit,
    onShare: () -> Unit,
    onToggleDesktop: () -> Unit,
) {
    // The menu is longer than a phone screen: open it fully and let it scroll
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        fun run(action: () -> Unit): () -> Unit = { action(); onDismiss() }

        MenuItem("New tab", Icons.Default.Add, onClick = run(onNewTab))
        MenuItem("New private tab", Icons.Default.Add, onClick = run(onNewPrivateTab))
        MenuItem("Start page", Icons.Default.Home, onClick = run(onHome))
        MenuItem(
            title = if (isLoading) "Stop loading" else "Reload",
            icon = if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
            onClick = run(onReload),
        )

        HorizontalDivider()

        MenuItem("Find in page", Icons.Default.Search, enabled = canUsePage, onClick = run(onFind))
        MenuItem("Share", Icons.Default.Share, enabled = canUsePage, onClick = run(onShare))
        MenuItem(
            title = "Desktop site",
            icon = Icons.Default.Info,
            enabled = canUsePage,
            onClick = run(onToggleDesktop),
            trailing = { Switch(checked = isDesktop, onCheckedChange = null, enabled = canUsePage) },
        )

        HorizontalDivider()

        MenuItem(
            title = if (isBookmarked) "Remove bookmark" else "Add bookmark",
            icon = if (isBookmarked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            enabled = canBookmark,
            onClick = run(onToggleBookmark),
        )
        MenuItem("Bookmarks", Icons.Default.Star, onClick = run(onBookmarks))
        MenuItem("History", Icons.Default.DateRange, onClick = run(onHistory))

        HorizontalDivider()

        // Placeholders for the next stages of the project
        MenuItem(
            title = "Ad blocker",
            icon = Icons.Default.Lock,
            subtitle = if (adBlockedCount > 0) "$adBlockedCount blocked on this page" else null,
            onClick = onToggleAdBlock,
            trailing = { Switch(checked = adBlockEnabled, onCheckedChange = null) },
        )
        MenuItem(
            title = "Ad blocker on this site",
            icon = Icons.Default.Lock,
            enabled = adBlockEnabled && canToggleSite,
            onClick = onToggleSite,
            trailing = { Switch(checked = !siteAllowlisted, onCheckedChange = null, enabled = adBlockEnabled && canToggleSite) },
        )
        MenuItem("Sync with desktop", Icons.Default.Info, subtitle = "Coming soon", enabled = false)
        MenuItem("Settings", Icons.Default.Settings, subtitle = "Privacy, tracking protection, data", onClick = run(onSettings))

        Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MenuItem(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = trailing,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
    )
}
