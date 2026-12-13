package com.example.geckobrowser.engine

import android.net.Uri

/** Local start page served from app assets (GeckoView maps assets to resource://android/assets/). */
const val START_PAGE = "resource://android/assets/start.html"

/** Our page for network / certificate errors. The failed address is passed in the "url" parameter. */
const val ERROR_PAGE = "resource://android/assets/error.html"

/** Settings that URL helpers need (kept here so plain functions can use them). */
object BrowserConfig {
    @Volatile
    var searchTemplate: String = "https://duckduckgo.com/?q=%s"
}

/** Turns whatever the user typed into a loadable URL: address or web search. */
fun resolveInput(raw: String): String {
    val s = raw.trim()
    return when {
        s.isEmpty() -> START_PAGE
        s.startsWith("http://") || s.startsWith("https://") || s.startsWith("about:") ||
            s.startsWith("resource://") || s.startsWith("data:") -> s
        !s.contains(' ') && (s.contains('.') || s.startsWith("localhost")) -> "https://$s"
        else -> BrowserConfig.searchTemplate.replace("%s", Uri.encode(s))
    }
}

fun isStartPage(url: String): Boolean = url.startsWith(START_PAGE)

/** If [url] is our error page, the address that failed to load; otherwise null. */
fun errorPageTarget(url: String): String? =
    if (url.startsWith(ERROR_PAGE)) Uri.parse(url).getQueryParameter("url") else null

fun isInternalPage(url: String): Boolean =
    url.isEmpty() || url.startsWith("resource://") || url == "about:blank"

/** Short form shown in the address bar when it is not being edited. */
fun displayUrl(url: String): String {
    val u = errorPageTarget(url) ?: url
    return if (isInternalPage(u)) ""
    else u.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
}

/** Text placed into the address bar when the user starts editing. */
fun editableUrl(url: String): String {
    val u = errorPageTarget(url) ?: url
    return if (isInternalPage(u)) "" else u
}

/** Only real web pages are stored in history and bookmarks. */
fun isWebUrl(url: String): Boolean = url.startsWith("http://") || url.startsWith("https://")

/** Host part of a URL ("" if there is none). */
fun siteHost(url: String): String = Uri.parse(url).host.orEmpty()
