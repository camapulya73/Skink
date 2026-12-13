package com.example.geckobrowser

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import com.example.geckobrowser.engine.GeneralSettings
import com.example.geckobrowser.engine.PrivacySettings
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

class BrowserApp : Application() {

    /** Privacy settings, shared by the settings screen and the engine. */
    val privacy: PrivacySettings by lazy {
        PrivacySettings(this).also { it.onChanged = { applyToEngine() } }
    }

    /** General settings (search engine, theme, homepage). */
    val general: GeneralSettings by lazy {
        GeneralSettings(this).also { it.onChanged = { applyToEngine() } }
    }

    /**
     * One GeckoRuntime per app. Created lazily on first use (from the main process),
     * because Android also instantiates Application in Gecko's child processes.
     */
    private val runtimeHolder = lazy {
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val settings = GeckoRuntimeSettings.Builder()
            .remoteDebuggingEnabled(debuggable)
            .consoleOutput(debuggable) // extension console.log -> logcat (debug builds only)
            // Given at creation, so it is already in force for the very first page load
            .allowInsecureConnections(privacy.insecureConnectionsMode)
            .build()
        GeckoRuntime.create(this, settings).also {
            privacy.apply(it)
            general.apply(it)
            // Apply once more when the engine has finished starting (values set too early can be overwritten)
            Handler(Looper.getMainLooper()).postDelayed({ applyToEngine() }, 1500)
        }
    }

    val runtime: GeckoRuntime get() = runtimeHolder.value

    private fun applyToEngine() {
        if (runtimeHolder.isInitialized()) {
            privacy.apply(runtimeHolder.value)
            general.apply(runtimeHolder.value)
        }
    }
}
