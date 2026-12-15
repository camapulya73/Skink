package com.example.geckobrowser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.geckobrowser.engine.AdBlocker
import com.example.geckobrowser.engine.ClearOptions
import com.example.geckobrowser.engine.GeneralSettings
import com.example.geckobrowser.engine.SearchEngine
import com.example.geckobrowser.engine.ThemeMode
import com.example.geckobrowser.engine.PrivacySettings
import com.example.geckobrowser.engine.TrackingLevel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    privacy: PrivacySettings,
    general: GeneralSettings,
    adBlocker: AdBlocker,
    onClearData: (ClearOptions) -> Unit,
    onBack: () -> Unit,
) {
    var showClear by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<GeneralDialog?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).verticalScroll(rememberScrollState())) {

            SectionTitle("General")
            ListItem(
                headlineContent = { Text("Search engine") },
                supportingContent = { Text(general.searchEngine.title) },
                modifier = Modifier.clickable { dialog = GeneralDialog.SEARCH },
            )
            ListItem(
                headlineContent = { Text("Theme") },
                supportingContent = { Text(general.theme.title) },
                modifier = Modifier.clickable { dialog = GeneralDialog.THEME },
            )
            ListItem(
                headlineContent = { Text("Homepage") },
                supportingContent = { Text(general.homepage.ifBlank { "Start page" }) },
                modifier = Modifier.clickable { dialog = GeneralDialog.HOMEPAGE },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionTitle("Tracking protection")
            TrackingOption(
                level = TrackingLevel.STANDARD,
                current = privacy.trackingLevel,
                title = "Standard (recommended)",
                description = "Blocks well-known trackers (analytics, tracking pixels, audience data) and cross-site tracking cookies.",
                onSelect = privacy::updateTrackingLevel,
            )
            TrackingOption(
                level = TrackingLevel.STRICT,
                current = privacy.trackingLevel,
                title = "Strict",
                description = "Also blocks tag managers, social media widgets and session recording, and randomises data used for fingerprinting. A few sites may break.",
                onSelect = privacy::updateTrackingLevel,
            )
            TrackingOption(
                level = TrackingLevel.OFF,
                current = privacy.trackingLevel,
                title = "Off",
                description = "No protection against trackers.",
                onSelect = privacy::updateTrackingLevel,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionTitle("Privacy")
            SwitchRow(
                title = "Block all third-party cookies",
                subtitle = "Stronger, but logins through other sites and some embedded content may stop working.",
                checked = privacy.blockThirdPartyCookies,
                onChange = privacy::updateBlockThirdPartyCookies,
            )
            SwitchRow(
                title = "Send \"Do not sell or share my data\" signal",
                subtitle = "Global Privacy Control: sites that respect it will not sell or share your data.",
                checked = privacy.globalPrivacyControl,
                onChange = privacy::updateGlobalPrivacyControl,
            )
            SwitchRow(
                title = "HTTPS-only mode",
                subtitle = "Opens sites over a secure connection and warns when a site does not support it.",
                checked = privacy.httpsOnly,
                onChange = privacy::updateHttpsOnly,
            )
            SwitchRow(
                title = "Block screenshots in private tabs",
                subtitle = "Also hides private tabs in the recent apps list.",
                checked = privacy.blockPrivateScreenshots,
                onChange = privacy::updateBlockPrivateScreenshots,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionTitle("Ads")
            SwitchRow(
                title = "Ad blocker",
                subtitle = "Blocks ad requests and hides ad containers. Per-site exceptions are in the main menu.",
                checked = adBlocker.enabled,
                onChange = adBlocker::updateEnabled,
            )
            SwitchRow(
                title = "Update filter lists automatically",
                subtitle = "Downloads fresh public lists about once a day (needs internet).",
                checked = adBlocker.listsAutoUpdate,
                onChange = adBlocker::updateListsAutoUpdate,
            )
            ListItem(
                headlineContent = { Text("Update filter lists now") },
                supportingContent = { Text(listsStatusText(adBlocker)) },
                modifier = Modifier.clickable(enabled = !adBlocker.listsUpdating) { adBlocker.updateListsNow() },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionTitle("Data")
            ListItem(
                headlineContent = { Text("Clear browsing data...") },
                supportingContent = { Text("History, cookies, cache, site permissions") },
                modifier = Modifier.clickable { showClear = true },
            )
        }
    }

    when (dialog) {
        GeneralDialog.SEARCH -> RadioDialog(
            title = "Search engine",
            options = SearchEngine.entries.map { it to it.title },
            selected = general.searchEngine,
            onSelect = { general.updateSearchEngine(it); dialog = null },
            onDismiss = { dialog = null },
        )
        GeneralDialog.THEME -> RadioDialog(
            title = "Theme",
            options = ThemeMode.entries.map { it to it.title },
            selected = general.theme,
            onSelect = { general.updateTheme(it); dialog = null },
            onDismiss = { dialog = null },
        )
        GeneralDialog.HOMEPAGE -> HomepageDialog(
            current = general.homepage,
            onSave = { general.updateHomepage(it); dialog = null },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }

    if (showClear) {
        ClearDataDialog(
            onDismiss = { showClear = false },
            onConfirm = { options -> showClear = false; onClearData(options) },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun TrackingOption(
    level: TrackingLevel,
    current: TrackingLevel,
    title: String,
    description: String,
    onSelect: (TrackingLevel) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(level) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        RadioButton(selected = level == current, onClick = null)
        Column(modifier = Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
private fun ClearDataDialog(onDismiss: () -> Unit, onConfirm: (ClearOptions) -> Unit) {
    var history by remember { mutableStateOf(true) }
    var cookies by remember { mutableStateOf(true) }
    var cache by remember { mutableStateOf(true) }
    var permissions by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear browsing data") },
        text = {
            Column {
                CheckRow("Browsing history", history) { history = it }
                CheckRow("Cookies and site data", cookies) { cookies = it }
                CheckRow("Cache", cache) { cache = it }
                CheckRow("Site permissions", permissions) { permissions = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = history || cookies || cache || permissions,
                onClick = { onConfirm(ClearOptions(history, cookies, cache, permissions)) },
            ) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
    }
}

private enum class GeneralDialog { SEARCH, THEME, HOMEPAGE }

@Composable
private fun <T> RadioDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(value) },
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun HomepageDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Homepage") },
        text = {
            Column {
                Text("Opened by new tabs and the \"Start page\" menu item. Leave empty to use the built-in start page.")
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("example.com") },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun listsStatusText(adBlocker: AdBlocker): String {
    if (adBlocker.listsUpdating) return "Updating..."
    val status = adBlocker.listsStatus ?: return "Not connected yet"
    val base = if (status.updatedAt > 0) {
        val date = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(status.updatedAt))
        "Updated $date: ${status.ads + status.trackers} downloaded domains"
    } else {
        "Not downloaded yet (using the built-in lists)"
    }
    return if (status.error.isNotEmpty()) base + "\nLast error: " + status.error else base
}
