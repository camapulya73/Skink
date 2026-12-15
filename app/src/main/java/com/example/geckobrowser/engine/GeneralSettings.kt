package com.example.geckobrowser.engine

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

enum class SearchEngine(val title: String, val template: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    YANDEX("Yandex", "https://yandex.ru/search/?text=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    ECOSIA("Ecosia", "https://www.ecosia.org/search?q=%s"),
}

enum class ThemeMode(val title: String) {
    SYSTEM("Same as system"),
    LIGHT("Light"),
    DARK("Dark"),
}

/** General browser settings: search engine, theme, homepage. Stored in SharedPreferences. */
class GeneralSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("general", Context.MODE_PRIVATE)

    var searchEngine by mutableStateOf(
        runCatching { SearchEngine.valueOf(prefs.getString(KEY_SEARCH, null) ?: "") }
            .getOrDefault(SearchEngine.DUCKDUCKGO)
    )
        private set

    var theme by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM)
    )
        private set

    /** Empty = the built-in start page. */
    var homepage by mutableStateOf(prefs.getString(KEY_HOMEPAGE, "").orEmpty())
        private set

    /** Set by the application: re-applies the settings to the running engine. */
    var onChanged: (() -> Unit)? = null

    /** Set by the view model: the search engine was changed. */
    var onSearchEngineChanged: ((SearchEngine) -> Unit)? = null

    init {
        BrowserConfig.searchTemplate = searchEngine.template
    }

    /** The built-in start page; the selected search engine travels in the hash. */
    fun startPageUrl(): String = START_PAGE + "#" + Uri.encode(searchEngine.template)

    /** The address that new tabs and the "Start page" menu item open. */
    fun homeUrl(): String = if (homepage.isBlank()) startPageUrl() else homepage

    fun updateSearchEngine(engine: SearchEngine) {
        searchEngine = engine
        BrowserConfig.searchTemplate = engine.template
        prefs.edit().putString(KEY_SEARCH, engine.name).apply()
        onSearchEngineChanged?.invoke(engine)
    }

    fun updateTheme(mode: ThemeMode) {
        theme = mode
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        onChanged?.invoke()
    }

    /** Accepts an address ("example.com", "https://...") or an empty string for the start page. */
    fun updateHomepage(input: String) {
        val value = input.trim()
        homepage = when {
            value.isEmpty() -> ""
            value.startsWith("http://") || value.startsWith("https://") -> value
            else -> "https://$value"
        }
        prefs.edit().putString(KEY_HOMEPAGE, homepage).apply()
    }

    /** Web pages follow the chosen theme too (prefers-color-scheme). */
    fun apply(runtime: GeckoRuntime) {
        runtime.settings.setPreferredColorScheme(
            when (theme) {
                ThemeMode.SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
                ThemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                ThemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
            }
        )
    }

    private companion object {
        const val KEY_SEARCH = "search_engine"
        const val KEY_THEME = "theme"
        const val KEY_HOMEPAGE = "homepage"
    }
}
