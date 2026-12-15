package com.example.geckobrowser.engine

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.geckobrowser.BrowserApp
import com.example.geckobrowser.data.Bookmark
import com.example.geckobrowser.data.BrowserDatabase
import com.example.geckobrowser.data.BrowserRepository
import com.example.geckobrowser.data.HistoryEntry
import com.example.geckobrowser.data.SavedTab
import org.mozilla.geckoview.StorageController
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.UUID
import java.util.concurrent.Executors

/** Holds the tab list, history and bookmarks. Survives configuration changes, owns every GeckoSession. */
class BrowserViewModel(app: Application) : AndroidViewModel(app) {

    private val runtime get() = getApplication<BrowserApp>().runtime

    private val repository = BrowserRepository(BrowserDatabase(app))

    val adBlocker = AdBlocker(app)

    val privacy: PrivacySettings get() = getApplication<BrowserApp>().privacy

    val general: GeneralSettings get() = getApplication<BrowserApp>().general

    // One thread for all database work: writes are executed in the order they were requested.
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private val dbDispatcher = dbExecutor.asCoroutineDispatcher()

    val tabs = mutableStateListOf<TabState>()

    var selectedId by mutableStateOf<String?>(null)
        private set

    val selectedTab: TabState
        get() = tabs.firstOrNull { it.id == selectedId } ?: tabs.first()

    var bookmarks by mutableStateOf<List<Bookmark>>(emptyList())
        private set

    var historyItems by mutableStateOf<List<HistoryEntry>>(emptyList())
        private set

    var historyQuery by mutableStateOf("")
        private set

    init {
        // Tracking protection is a per-session switch: keep open tabs in sync with the setting
        privacy.onTrackingProtectionToggled = { enabled -> tabs.forEach { it.setTrackingProtection(enabled) } }
        // The start page carries the search engine in its address: refresh open start pages when it changes
        general.onSearchEngineChanged = { engine ->
            tabs.filter { isStartPage(it.url) }.forEach { it.session.loadUri(general.startPageUrl()) }
            Toast.makeText(getApplication<Application>(), "Search engine: " + engine.title, Toast.LENGTH_SHORT).show()
        }
        // Our own tracker blocking (extension) follows the same level
        adBlocker.updateTrackerLevel(privacy.trackerBlockLevel)
        privacy.onTrackerLevelChanged = { level -> adBlocker.updateTrackerLevel(level) }
        restoreTabs()
        refreshBookmarks()
        adBlocker.install(runtime) { tabs.forEach(adBlocker::attach) }
    }

    // ---------- tabs ----------

    private fun restoreTabs() {
        val saved = try {
            repository.loadTabs()
        } catch (e: Exception) {
            emptyList()
        }
        if (saved.isEmpty()) {
            newTab()
            return
        }
        saved.forEach { st ->
            // A saved start page may carry an outdated search engine in its address
            val restoredUrl = if (isStartPage(st.url)) general.startPageUrl() else st.url
            val tab = TabState(
                UUID.randomUUID().toString(), runtime, restoredUrl, isPrivate = false,
                trackingProtection = privacy.trackingProtectionEnabled,
            )
            register(tab)
            tabs.add(tab)
            if (st.selected) selectedId = tab.id
        }
        if (selectedId == null) selectedId = tabs.first().id
    }

    fun newTab(url: String = general.homeUrl(), private: Boolean = false): TabState {
        val tab = TabState(
            UUID.randomUUID().toString(), runtime, url, private,
            trackingProtection = privacy.trackingProtectionEnabled,
        )
        register(tab)
        tabs.add(tab)
        selectedId = tab.id
        persistTabs()
        return tab
    }

    /** Hooks a tab up to everything it can report or request (new window, close, history, downloads). */
    private fun register(tab: TabState) {
        tab.onNewTabRequested = { parent, uri -> openChildTab(parent, uri) }
        tab.onCloseRequested = { closeTab(it) }
        tab.onDownloadRequested = { response -> Downloader.save(getApplication(), response) }
        tab.onPageVisited = {
            recordVisit(it)
            persistTabs()
        }
        tab.onTitleChanged = { updateHistoryTitle(it) }
        tab.isOnline = { hasInternet() }
        tab.onPageStarted = { adBlocker.attach(it) }
        adBlocker.attach(tab)
    }

    /**
     * A page asked for a new window. The session is created closed: GeckoView opens it itself
     * and loads the requested URL into it.
     */
    private fun openChildTab(parent: TabState, uri: String): TabState {
        val child = TabState(
            id = UUID.randomUUID().toString(),
            runtime = runtime,
            initialUrl = uri,
            isPrivate = parent.isPrivate,
            openImmediately = false,
            trackingProtection = privacy.trackingProtectionEnabled,
        )
        register(child)
        val parentIndex = tabs.indexOf(parent)
        if (parentIndex >= 0) tabs.add(parentIndex + 1, child) else tabs.add(child)
        selectedId = child.id
        persistTabs()
        return child
    }

    fun selectTab(id: String) {
        selectedId = id
        persistTabs()
    }

    fun closeTab(tab: TabState) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        tab.close()
        tabs.removeAt(index)
        when {
            tabs.isEmpty() -> newTab()
            selectedId == tab.id -> selectedId = tabs[index.coerceAtMost(tabs.lastIndex)].id
        }
        persistTabs()
    }

    /** A link opened from another app: reuse the untouched start tab, otherwise open a new one. */
    fun openExternal(url: String) {
        val current = selectedTab
        if (isStartPage(current.url) && !current.isPrivate) current.load(url) else newTab(url)
    }

    /** True if Android reports an active network that can reach the internet. */
    private fun hasInternet(): Boolean {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Stores the open (non-private) tabs so they come back after a restart. */
    fun persistTabs() {
        val snapshot = tabs.filter { !it.isPrivate }.map {
            SavedTab(url = it.url, title = it.title, selected = it.id == selectedId)
        }
        viewModelScope.launch(dbDispatcher) {
            try {
                repository.saveTabs(snapshot)
            } catch (_: Exception) {
            }
        }
    }

    // ---------- history ----------

    private fun recordVisit(tab: TabState) {
        if (tab.isPrivate || !isWebUrl(tab.url)) return
        val url = tab.url
        val title = tab.title
        viewModelScope.launch(dbDispatcher) {
            try {
                repository.recordVisit(url, title)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateHistoryTitle(tab: TabState) {
        if (tab.isPrivate || !isWebUrl(tab.url) || tab.title.isBlank()) return
        val url = tab.url
        val title = tab.title
        viewModelScope.launch(dbDispatcher) {
            try {
                repository.updateHistoryTitle(url, title)
            } catch (_: Exception) {
            }
        }
    }

    fun loadHistory(query: String = historyQuery) {
        historyQuery = query
        viewModelScope.launch(dbDispatcher) {
            val list = try {
                repository.history(query)
            } catch (e: Exception) {
                emptyList()
            }
            withContext(Dispatchers.Main) { historyItems = list }
        }
    }

    fun deleteHistoryEntry(entry: HistoryEntry) {
        viewModelScope.launch(dbDispatcher) {
            try {
                repository.deleteHistoryEntry(entry.id)
            } catch (_: Exception) {
            }
        }
        loadHistory()
    }

    fun clearHistory() {
        viewModelScope.launch(dbDispatcher) {
            try {
                repository.clearHistory()
            } catch (_: Exception) {
            }
        }
        loadHistory()
    }

    // ---------- bookmarks ----------

    private fun refreshBookmarks() {
        viewModelScope.launch(dbDispatcher) {
            val list = try {
                repository.bookmarks()
            } catch (e: Exception) {
                emptyList()
            }
            withContext(Dispatchers.Main) { bookmarks = list }
        }
    }

    fun isBookmarked(url: String): Boolean = bookmarks.any { it.url == url }

    fun toggleBookmark(tab: TabState) {
        val url = tab.url
        if (!isWebUrl(url)) return
        val title = tab.title.ifBlank { displayUrl(url) }
        val exists = isBookmarked(url)
        viewModelScope.launch(dbDispatcher) {
            try {
                if (exists) repository.removeBookmark(url) else repository.addBookmark(url, title)
            } catch (_: Exception) {
            }
        }
        refreshBookmarks()
    }

    fun removeBookmark(bookmark: Bookmark) {
        viewModelScope.launch(dbDispatcher) {
            try {
                repository.removeBookmarkById(bookmark.id)
            } catch (_: Exception) {
            }
        }
        refreshBookmarks()
    }

    // ---------- privacy ----------

    /** "Clear browsing data": history is ours, cookies / cache / permissions belong to the engine. */
    fun clearBrowsingData(options: ClearOptions) {
        val app = getApplication<Application>()
        var flags = 0L
        if (options.cookies) {
            flags = flags or StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES
        }
        if (options.cache) flags = flags or StorageController.ClearFlags.ALL_CACHES
        if (options.permissions) {
            flags = flags or StorageController.ClearFlags.PERMISSIONS
            SitePermissions.clear()
        }
        if (options.history) clearHistory()

        if (flags != 0L) {
            runtime.storageController.clearData(flags).accept(
                { Toast.makeText(app, "Browsing data cleared", Toast.LENGTH_SHORT).show() },
                { Toast.makeText(app, "Could not clear all data", Toast.LENGTH_SHORT).show() },
            )
        } else if (options.history) {
            Toast.makeText(app, "History cleared", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCleared() {
        tabs.forEach { it.close() }
        tabs.clear()
        dbDispatcher.close()
    }
}
