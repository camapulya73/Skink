package com.example.geckobrowser.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.unit.dp
import com.example.geckobrowser.engine.BrowserViewModel
import com.example.geckobrowser.engine.TabState
import com.example.geckobrowser.engine.displayUrl
import com.example.geckobrowser.engine.isWebUrl
import com.example.geckobrowser.engine.siteHost

private enum class Screen { Browser, Tabs, History, Bookmarks, Settings }

@Composable
fun BrowserScreen(viewModel: BrowserViewModel) {
    var screen by remember { mutableStateOf(Screen.Browser) }
    var showMenu by remember { mutableStateOf(false) }
    var findOpen by remember { mutableStateOf(false) }
    val tab = viewModel.selectedTab
    val context = LocalContext.current

    // Find in page belongs to one tab: close it when the tab changes
    LaunchedEffect(tab.id) { findOpen = false }

    FullscreenEffect(tab.isFullscreen)
    SecureWindowEffect(viewModel.privacy.blockPrivateScreenshots && tab.isPrivate)

    // The handler declared last has the highest priority.
    BackHandler(enabled = screen == Screen.Browser && tab.canGoBack) { tab.session.goBack() }
    BackHandler(enabled = screen != Screen.Browser) { screen = Screen.Browser }
    BackHandler(enabled = findOpen && screen == Screen.Browser) { tab.clearFind(); findOpen = false }
    BackHandler(enabled = tab.isFullscreen) { tab.session.exitFullScreen() }

    when (screen) {
        Screen.Tabs -> TabSwitcher(
            tabs = viewModel.tabs,
            selectedId = viewModel.selectedId,
            onSelect = { viewModel.selectTab(it.id); screen = Screen.Browser },
            onClose = viewModel::closeTab,
            onNewTab = { viewModel.newTab(); screen = Screen.Browser },
            onNewPrivateTab = { viewModel.newTab(private = true); screen = Screen.Browser },
            onDone = { screen = Screen.Browser },
        )

        Screen.History -> {
            LaunchedEffect(Unit) { viewModel.loadHistory("") }
            HistoryScreen(
                items = viewModel.historyItems,
                query = viewModel.historyQuery,
                onQueryChange = viewModel::loadHistory,
                onOpen = { tab.load(it.url); screen = Screen.Browser },
                onDelete = viewModel::deleteHistoryEntry,
                onClearAll = viewModel::clearHistory,
                onBack = { screen = Screen.Browser },
            )
        }

        Screen.Settings -> SettingsScreen(
            privacy = viewModel.privacy,
            general = viewModel.general,
            adBlocker = viewModel.adBlocker,
            onClearData = viewModel::clearBrowsingData,
            onBack = { screen = Screen.Browser },
        )

        Screen.Bookmarks -> BookmarksScreen(
            items = viewModel.bookmarks,
            onOpen = { tab.load(it.url); screen = Screen.Browser },
            onRemove = viewModel::removeBookmark,
            onBack = { screen = Screen.Browser },
        )

        Screen.Browser -> Scaffold(
            bottomBar = {
                if (!tab.isFullscreen) {
                    BottomBar(
                        tab = tab,
                        tabCount = viewModel.tabs.size,
                        onSubmit = { tab.load(it) },
                        onTabs = { screen = Screen.Tabs },
                        onMenu = { showMenu = true },
                        findOpen = findOpen,
                        onCloseFind = { tab.clearFind(); findOpen = false },
                    )
                }
            },
        ) { padding ->
            GeckoViewHost(
                session = tab.session,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            )
        }
    }

    // Dialogs (alert / confirm / prompt / permissions) requested by the page in the current tab
    tab.pagePrompt?.let { prompt ->
        PagePromptDialog(prompt = prompt, host = displayUrl(tab.url).substringBefore('/'))
    }

    tab.filePicker?.let { FilePickerHost(it) }
    tab.androidPermissionRequest?.let { AndroidPermissionHost(it) }

    if (showMenu) {
        MenuSheet(
            isLoading = tab.isLoading,
            canBookmark = isWebUrl(tab.url),
            isBookmarked = viewModel.isBookmarked(tab.url),
            onDismiss = { showMenu = false },
            onNewTab = { viewModel.newTab() },
            onNewPrivateTab = { viewModel.newTab(private = true) },
            onHome = { tab.session.loadUri(viewModel.general.homeUrl()) },
            onReload = { if (tab.isLoading) tab.session.stop() else tab.reload() },
            onToggleBookmark = { viewModel.toggleBookmark(tab) },
            onBookmarks = { screen = Screen.Bookmarks },
            onHistory = { screen = Screen.History },
            adBlockEnabled = viewModel.adBlocker.enabled,
            adBlockedCount = tab.blockedCount,
            canToggleSite = isWebUrl(tab.url),
            siteAllowlisted = viewModel.adBlocker.isSiteAllowlisted(siteHost(tab.url)),
            onToggleAdBlock = { viewModel.adBlocker.updateEnabled(!viewModel.adBlocker.enabled) },
            onToggleSite = { viewModel.adBlocker.toggleSite(siteHost(tab.url)) },
            onSettings = { screen = Screen.Settings },
            canUsePage = isWebUrl(tab.url),
            isDesktop = tab.isDesktop,
            onFind = { findOpen = true },
            onShare = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, tab.title)
                    putExtra(Intent.EXTRA_TEXT, tab.url)
                }
                context.startActivity(Intent.createChooser(send, "Share page"))
            },
            onToggleDesktop = { tab.setDesktopMode(!tab.isDesktop) },
        )
    }
}

@Composable
private fun BottomBar(
    tab: TabState,
    tabCount: Int,
    onSubmit: (String) -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    findOpen: Boolean,
    onCloseFind: () -> Unit,
) {
    Surface(
        tonalElevation = 3.dp,
        color = if (tab.isPrivate) MaterialTheme.colorScheme.tertiaryContainer
        else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.imePadding().navigationBarsPadding()) {
            if (tab.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { tab.progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            } else {
                Spacer(Modifier.height(2.dp))
            }

            if (findOpen) {
                FindBar(tab = tab, onClose = onCloseFind)
            } else {
                AddressBar(
                    url = tab.url,
                    isPrivate = tab.isPrivate,
                    onSubmit = onSubmit,
                    blockedCount = tab.blockedCount,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { tab.session.goBack() }, enabled = tab.canGoBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = { tab.session.goForward() }, enabled = tab.canGoForward) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                }
                IconButton(onClick = { if (tab.isLoading) tab.session.stop() else tab.reload() }) {
                    Icon(
                        imageVector = if (tab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                        contentDescription = if (tab.isLoading) "Stop" else "Reload",
                    )
                }
                IconButton(onClick = onTabs) {
                    TabCounter(count = tabCount)
                }
                IconButton(onClick = onMenu) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                }
            }
        }
    }
}

@Composable
private fun TabCounter(count: Int) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Hides the system bars while a page (e.g. a video) is in fullscreen mode. */
@Composable
private fun FullscreenEffect(fullscreen: Boolean) {
    val view = LocalView.current
    DisposableEffect(fullscreen) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** Private tabs: forbid screenshots, screen recording and the preview in the recent-apps list. */
@Composable
private fun SecureWindowEffect(secure: Boolean) {
    val view = LocalView.current
    DisposableEffect(secure) {
        val window = view.context.findActivity()?.window
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
