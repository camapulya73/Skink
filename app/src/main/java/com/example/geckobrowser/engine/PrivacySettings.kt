package com.example.geckobrowser.engine

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

enum class TrackingLevel { OFF, STANDARD, STRICT }

/** What the "Clear browsing data" dialog asks for. */
data class ClearOptions(
    val history: Boolean,
    val cookies: Boolean,
    val cache: Boolean,
    val permissions: Boolean,
)

/**
 * Privacy settings of the browser. Values are stored in SharedPreferences,
 * exposed to Compose as state, and pushed into the GeckoView runtime by [apply].
 */
class PrivacySettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("privacy", Context.MODE_PRIVATE)

    var trackingLevel by mutableStateOf(
        runCatching { TrackingLevel.valueOf(prefs.getString(KEY_TRACKING, null) ?: "") }
            .getOrDefault(TrackingLevel.STANDARD)
    )
        private set

    var blockThirdPartyCookies by mutableStateOf(prefs.getBoolean(KEY_THIRD_PARTY, false))
        private set

    var httpsOnly by mutableStateOf(prefs.getBoolean(KEY_HTTPS_ONLY, false))
        private set

    var blockPrivateScreenshots by mutableStateOf(prefs.getBoolean(KEY_SCREENSHOTS, true))
        private set

    /** Tells sites not to sell or share your data (Global Privacy Control signal). */
    var globalPrivacyControl by mutableStateOf(prefs.getBoolean(KEY_GPC, true))
        private set

    /** Set by the application: re-applies the settings to the running engine. */
    var onChanged: (() -> Unit)? = null

    /** Set by the view model: tracking protection was switched on / off (it is a per-session setting). */
    var onTrackingProtectionToggled: ((enabled: Boolean) -> Unit)? = null

    /** Set by the view model: the level of our own tracker blocking changed (0 off, 1 standard, 2 strict). */
    var onTrackerLevelChanged: ((level: Int) -> Unit)? = null

    /** True when tracking protection is active (Standard or Strict). */
    val trackingProtectionEnabled: Boolean get() = trackingLevel != TrackingLevel.OFF

    /** Engine value for HTTPS-only mode (also used when the engine is created). */
    val insecureConnectionsMode: Int
        get() = if (httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL

    /** Level of the tracker lists used by our own blocker. */
    val trackerBlockLevel: Int
        get() = when (trackingLevel) {
            TrackingLevel.OFF -> 0
            TrackingLevel.STANDARD -> 1
            TrackingLevel.STRICT -> 2
        }

    fun updateTrackingLevel(level: TrackingLevel) {
        trackingLevel = level
        prefs.edit().putString(KEY_TRACKING, level.name).apply()
        onChanged?.invoke()
        onTrackingProtectionToggled?.invoke(trackingProtectionEnabled)
        onTrackerLevelChanged?.invoke(trackerBlockLevel)
    }

    fun updateBlockThirdPartyCookies(value: Boolean) {
        blockThirdPartyCookies = value
        prefs.edit().putBoolean(KEY_THIRD_PARTY, value).apply()
        onChanged?.invoke()
    }

    fun updateHttpsOnly(value: Boolean) {
        httpsOnly = value
        prefs.edit().putBoolean(KEY_HTTPS_ONLY, value).apply()
        onChanged?.invoke()
    }

    fun updateGlobalPrivacyControl(value: Boolean) {
        globalPrivacyControl = value
        prefs.edit().putBoolean(KEY_GPC, value).apply()
        onChanged?.invoke()
    }

    fun updateBlockPrivateScreenshots(value: Boolean) {
        blockPrivateScreenshots = value
        prefs.edit().putBoolean(KEY_SCREENSHOTS, value).apply()
    }

    /** Pushes the settings into GeckoView. Called when the runtime is created and on every change. */
    fun apply(runtime: GeckoRuntime) {
        val blocking = runtime.settings.contentBlocking

        when (trackingLevel) {
            TrackingLevel.OFF -> {
                blocking.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
                blocking.setAntiTracking(ContentBlocking.AntiTracking.NONE)
            }
            TrackingLevel.STANDARD -> {
                blocking.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                blocking.setAntiTracking(ContentBlocking.AntiTracking.DEFAULT)
            }
            TrackingLevel.STRICT -> {
                blocking.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
                blocking.setAntiTracking(ContentBlocking.AntiTracking.STRICT)
            }
        }

        val cookies = when {
            trackingLevel == TrackingLevel.OFF -> ContentBlocking.CookieBehavior.ACCEPT_ALL
            blockThirdPartyCookies -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
            else -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        }
        blocking.setCookieBehavior(cookies)
        blocking.setCookieBehaviorPrivateMode(cookies)

        // Strict level: also randomise canvas data and hide system details from fingerprinting scripts
        runtime.settings.setFingerprintingProtection(trackingLevel == TrackingLevel.STRICT)
        runtime.settings.setGlobalPrivacyControl(globalPrivacyControl)

        runtime.settings.setAllowInsecureConnections(insecureConnectionsMode)
    }

    private companion object {
        const val KEY_TRACKING = "tracking_level"
        const val KEY_THIRD_PARTY = "block_third_party_cookies"
        const val KEY_HTTPS_ONLY = "https_only"
        const val KEY_SCREENSHOTS = "block_private_screenshots"
        const val KEY_GPC = "global_privacy_control"
    }
}
