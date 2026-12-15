package com.example.geckobrowser.engine

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension

/** State of the downloaded filter lists, reported by the extension. */
data class ListsStatus(
    val ads: Int,
    val trackers: Int,
    val updatedAt: Long,
    val error: String,
)

/**
 * The app side of the ad blocker. The filtering itself runs inside our own bundled WebExtension
 * (app/src/main/assets/adblock/), because GeckoView lets only extensions look at network requests.
 * This class installs the extension, sends it the settings (on/off, per-site exceptions)
 * and receives the "blocked requests" counter of every tab.
 */
class AdBlocker(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("adblock", Context.MODE_PRIVATE)

    /** Global switch. */
    var enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, true))
        private set

    /** Sites where blocking is switched off (host without "www."). */
    var allowlist by mutableStateOf(prefs.getStringSet(KEY_ALLOWLIST, emptySet())?.toSet().orEmpty())
        private set

    /** Tracker lists used by the extension: 0 off, 1 standard, 2 strict (follows the tracking protection level). */
    private var trackerLevel = 1

    /** Download fresh filter lists about once a day. */
    var listsAutoUpdate by mutableStateOf(prefs.getBoolean(KEY_LISTS_AUTO, true))
        private set

    /** What the extension reports about the downloaded lists (null until it has connected). */
    var listsStatus by mutableStateOf<ListsStatus?>(null)
        private set

    var listsUpdating by mutableStateOf(false)
        private set

    private var extension: WebExtension? = null
    private var port: WebExtension.Port? = null

    // Messages from the extension's background script (settings channel)
    private val backgroundDelegate = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            this@AdBlocker.port = port
            Log.i(TAG, "Ad blocker background script connected")
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, port: WebExtension.Port) {
                    if (message is JSONObject && message.optString("type") == "listsStatus") {
                        listsUpdating = message.optBoolean("updating")
                        listsStatus = ListsStatus(
                            ads = message.optInt("ads"),
                            trackers = message.optInt("trackers"),
                            updatedAt = message.optLong("updatedAt"),
                            error = message.optString("error"),
                        )
                    }
                }

                override fun onDisconnect(port: WebExtension.Port) {
                    if (this@AdBlocker.port === port) this@AdBlocker.port = null
                }
            })
            pushConfig()
        }
    }

    /** Installs the bundled extension. [onReady] runs on success (attach it to the open tabs there). */
    fun install(runtime: GeckoRuntime, onReady: () -> Unit) {
        val controller = runtime.webExtensionController
        // installBuiltIn on every start: an updated extension in a new app version replaces the old one.
        controller.installBuiltIn(EXTENSION_LOCATION).accept(
            { ext ->
                if (ext != null) {
                    extension = ext
                    Log.i(TAG, "Ad blocker extension installed: " + ext.id)
                    ext.setMessageDelegate(backgroundDelegate, NATIVE_APP)
                    // Ad blocking must work in private tabs too
                    controller.setAllowedInPrivateBrowsing(ext, true)
                    onReady()
                }
            },
            { error -> Log.e(TAG, "Could not install the ad blocker extension", error) },
        )
    }

    /** Lets a tab receive the blocked-requests counter from the content script of its pages. */
    fun attach(tab: TabState) {
        val ext = extension ?: return
        if (tab.adBlockAttached) return
        tab.adBlockAttached = true
        tab.session.webExtensionController.setMessageDelegate(
            ext,
            object : WebExtension.MessageDelegate {
                override fun onMessage(
                    nativeApp: String,
                    message: Any,
                    sender: WebExtension.MessageSender,
                ): GeckoResult<Any>? {
                    if (message is JSONObject && message.optString("type") == "count") {
                        tab.updateBlockedCount(message.optInt("count"))
                    }
                    return null
                }
            },
            NATIVE_APP,
        )
    }

    // ---------- settings ----------

    fun updateEnabled(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        pushConfig()
    }

    fun updateListsAutoUpdate(value: Boolean) {
        listsAutoUpdate = value
        prefs.edit().putBoolean(KEY_LISTS_AUTO, value).apply()
        pushConfig()
    }

    /** Asks the extension to download the public filter lists now. */
    fun updateListsNow() {
        val p = port ?: return
        listsUpdating = true
        try {
            p.postMessage(JSONObject().put("type", "updateLists"))
        } catch (e: Exception) {
            listsUpdating = false
            Log.e(TAG, "Could not ask for a list update", e)
        }
    }

    fun updateTrackerLevel(level: Int) {
        trackerLevel = level
        pushConfig()
    }

    fun isSiteAllowlisted(host: String): Boolean {
        val h = normalize(host)
        return h.isNotEmpty() && allowlist.any { h == it || h.endsWith(".$it") }
    }

    /** Turns blocking off / on for one site. */
    fun toggleSite(host: String) {
        val h = normalize(host)
        if (h.isEmpty()) return
        allowlist = if (isSiteAllowlisted(h)) {
            allowlist.filterNot { h == it || h.endsWith(".$it") }.toSet()
        } else {
            allowlist + h
        }
        prefs.edit().putStringSet(KEY_ALLOWLIST, allowlist).apply()
        pushConfig()
    }

    private fun normalize(host: String) = host.lowercase().removePrefix("www.")

    private fun pushConfig() {
        val p = port ?: return
        try {
            p.postMessage(
                JSONObject()
                    .put("type", "config")
                    .put("enabled", enabled)
                    .put("trackerLevel", trackerLevel)
                    .put("autoUpdate", listsAutoUpdate)
                    .put("allowlist", JSONArray(allowlist.toList()))
            )
        } catch (e: Exception) {
            Log.e(TAG, "Could not send the settings to the ad blocker", e)
        }
    }

    private companion object {
        const val TAG = "AdBlocker"
        const val EXTENSION_LOCATION = "resource://android/assets/adblock/"
        const val NATIVE_APP = "browser"
        const val KEY_ENABLED = "enabled"
        const val KEY_ALLOWLIST = "allowlist"
        const val KEY_LISTS_AUTO = "lists_auto_update"
    }
}
