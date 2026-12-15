package com.example.geckobrowser.engine

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

/**
 * One browser tab = one GeckoSession + observable state for Compose.
 * Delegate signatures can differ slightly between GeckoView versions;
 * if the compiler complains, use the IDE's "implement members" to see the exact shape.
 *
 * @param openImmediately false for tabs created by a page (window.open / target=_blank):
 *        in that case GeckoView itself opens the session and loads the URL.
 */
class TabState(
    val id: String,
    runtime: GeckoRuntime,
    initialUrl: String,
    val isPrivate: Boolean,
    openImmediately: Boolean = true,
    trackingProtection: Boolean = true,
) {
    val session: GeckoSession = GeckoSession(
        GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            // Tracking protection must also be switched on for every session, not only in the runtime
            .useTrackingProtection(trackingProtection)
            .build()
    )

    /** Turns tracking protection on or off for the pages of this tab. */
    fun setTrackingProtection(enabled: Boolean) {
        session.settings.setUseTrackingProtection(enabled)
    }

    var url by mutableStateOf(initialUrl)
        private set
    var title by mutableStateOf("")
        private set
    var progress by mutableIntStateOf(0)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set
    var isFullscreen by mutableStateOf(false)
        private set

    /** Find in page: number of the current match and total matches (0 / 0 = none). */
    var findCurrent by mutableIntStateOf(0)
        private set
    var findTotal by mutableIntStateOf(0)
        private set

    /** Desktop version of sites (desktop user agent and viewport). */
    var isDesktop by mutableStateOf(false)
        private set

    /** Requests blocked by the ad blocker on the current page. */
    var blockedCount by mutableIntStateOf(0)
        private set

    /** True once the ad blocker extension has been connected to this tab's session. */
    var adBlockAttached = false

    fun updateBlockedCount(count: Int) {
        blockedCount = count
    }

    /** Dialog (alert/confirm/prompt) currently requested by the page, if any. */
    var pagePrompt by mutableStateOf<PagePrompt?>(null)
        private set

    /** File picker requested by the page (<input type="file">), if any. */
    var filePicker by mutableStateOf<FilePickerRequest?>(null)
        private set

    /** Android runtime permissions (location, camera, mic) waiting for the system dialog. */
    var androidPermissionRequest by mutableStateOf<AndroidPermissionRequest?>(null)
        private set

    /** Set by the view model: a page started loading (the session is open by now). */
    var onPageStarted: ((TabState) -> Unit)? = null

    /** Set by the view model: a page finished loading successfully (history, saving tabs). */
    var onPageVisited: ((TabState) -> Unit)? = null

    /** Set by the view model: the page title changed. */
    var onTitleChanged: ((TabState) -> Unit)? = null

    /** Set by the view model: the page started a file download. */
    var onDownloadRequested: ((WebResponse) -> Unit)? = null

    /** Set by the view model: is there an internet connection right now (used to word error pages)? */
    var isOnline: (() -> Boolean)? = null

    /** Set by the view model: a page asked for a new window. Returns the new tab or null to deny. */
    var onNewTabRequested: ((parent: TabState, uri: String) -> TabState?)? = null

    /** Set by the view model: the page called window.close(). */
    var onCloseRequested: ((TabState) -> Unit)? = null

    init {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                url?.let { this@TabState.url = it }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@TabState.canGoBack = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                this@TabState.canGoForward = canGoForward
            }

            // Network / certificate errors: show our own page instead of a blank screen
            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                val type = when (error.code) {
                    WebRequestError.ERROR_UNKNOWN_HOST -> "dns"
                    WebRequestError.ERROR_OFFLINE -> "offline"
                    WebRequestError.ERROR_NET_TIMEOUT -> "timeout"
                    WebRequestError.ERROR_CONNECTION_REFUSED -> "refused"
                    WebRequestError.ERROR_NET_INTERRUPT -> "interrupted"
                    WebRequestError.ERROR_NET_RESET -> "interrupted"
                    WebRequestError.ERROR_SECURITY_BAD_CERT -> "cert"
                    WebRequestError.ERROR_BAD_HSTS_CERT -> "hsts"
                    WebRequestError.ERROR_SECURITY_SSL -> "ssl"
                    WebRequestError.ERROR_HTTPS_ONLY -> "httpsonly"
                    WebRequestError.ERROR_MALFORMED_URI -> "malformed"
                    else -> when (error.category) {
                        WebRequestError.ERROR_CATEGORY_SECURITY -> "ssl"
                        WebRequestError.ERROR_CATEGORY_NETWORK -> "network"
                        else -> "generic"
                    }
                }
                // Started without internet: Gecko does not know the network is down and reports
                // "server not found" or a timeout. Ask Android and say "offline" instead.
                val networkTypes = setOf("dns", "timeout", "refused", "interrupted", "network")
                val shownType = if (type in networkTypes && isOnline?.invoke() == false) "offline" else type
                Log.i("TabState", "onLoadError uri=$uri code=0x${Integer.toHexString(error.code)} category=${error.category} -> $shownType")
                val page = ERROR_PAGE + "?type=" + shownType + "&url=" + Uri.encode(uri.orEmpty()) +
                    "&code=" + Integer.toHexString(error.code) + "&cat=" + error.category
                return GeckoResult.fromValue(page)
            }

            // target="_blank" links and window.open()
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val child = onNewTabRequested?.invoke(this@TabState, uri) ?: return null
                return GeckoResult.fromValue(child.session)
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                isLoading = true
                blockedCount = 0
                onPageStarted?.invoke(this@TabState)
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                isLoading = false
                if (success) onPageVisited?.invoke(this@TabState)
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                this@TabState.progress = progress
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                this@TabState.title = title.orEmpty()
                onTitleChanged?.invoke(this@TabState)
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                isFullscreen = fullScreen
            }

            override fun onCloseRequest(session: GeckoSession) {
                onCloseRequested?.invoke(this@TabState)
            }

            // File downloads
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                onDownloadRequested?.invoke(response)
            }
        }

        session.promptDelegate = object : PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.AlertPrompt,
            ): GeckoResult<PromptDelegate.PromptResponse>? {
                val result = GeckoResult<PromptDelegate.PromptResponse>()
                pagePrompt = PagePrompt.Alert(prompt.title.orEmpty(), prompt.message.orEmpty()) {
                    pagePrompt = null
                    result.complete(prompt.dismiss())
                }
                return result
            }

            // confirm()
            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.ButtonPrompt,
            ): GeckoResult<PromptDelegate.PromptResponse>? {
                val result = GeckoResult<PromptDelegate.PromptResponse>()
                pagePrompt = PagePrompt.Confirm(prompt.title.orEmpty(), prompt.message.orEmpty()) { ok ->
                    pagePrompt = null
                    result.complete(
                        prompt.confirm(
                            if (ok) PromptDelegate.ButtonPrompt.Type.POSITIVE
                            else PromptDelegate.ButtonPrompt.Type.NEGATIVE
                        )
                    )
                }
                return result
            }

            // prompt()
            override fun onTextPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.TextPrompt,
            ): GeckoResult<PromptDelegate.PromptResponse>? {
                val result = GeckoResult<PromptDelegate.PromptResponse>()
                pagePrompt = PagePrompt.Text(
                    prompt.title.orEmpty(),
                    prompt.message.orEmpty(),
                    prompt.defaultValue.orEmpty(),
                ) { value ->
                    pagePrompt = null
                    result.complete(if (value == null) prompt.dismiss() else prompt.confirm(value))
                }
                return result
            }

            // <select> dropdowns and menus
            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: PromptDelegate.ChoicePrompt,
            ): GeckoResult<PromptDelegate.PromptResponse>? {
                val result = GeckoResult<PromptDelegate.PromptResponse>()
                val multiple = prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE
                pagePrompt = PagePrompt.Choice(
                    prompt.title.orEmpty(),
                    prompt.message.orEmpty(),
                    multiple,
                    flattenChoices(prompt.choices),
                ) { ids ->
                    pagePrompt = null
                    result.complete(
                        if (ids == null || (ids.isEmpty() && !multiple)) {
                            prompt.dismiss()
                        } else if (multiple) {
                            prompt.confirm(ids.toTypedArray())
                        } else {
                            prompt.confirm(ids.first())
                        }
                    )
                }
                return result
            }

            // <input type="file">
            override fun onFilePrompt(
                session: GeckoSession,
                prompt: PromptDelegate.FilePrompt,
            ): GeckoResult<PromptDelegate.PromptResponse>? {
                val result = GeckoResult<PromptDelegate.PromptResponse>()
                val multiple = prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE
                filePicker = FilePickerRequest(prompt.mimeTypes?.toList().orEmpty(), multiple) { context, uris ->
                    filePicker = null
                    result.complete(
                        when {
                            uris.isEmpty() -> prompt.dismiss()
                            multiple -> prompt.confirm(context, uris.toTypedArray())
                            else -> prompt.confirm(context, uris.first())
                        }
                    )
                }
                return result
            }

            // HTTP basic / digest authentication
            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: PromptDelegate.AuthPrompt,
            ): GeckoResult<PromptDelegate.PromptResponse>? {
                val result = GeckoResult<PromptDelegate.PromptResponse>()
                val options = prompt.authOptions
                val onlyPassword =
                    (options.flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
                pagePrompt = PagePrompt.Auth(
                    prompt.title.orEmpty(),
                    prompt.message.orEmpty(),
                    options.uri.orEmpty(),
                    onlyPassword,
                    options.username.orEmpty(),
                ) { credentials ->
                    pagePrompt = null
                    result.complete(
                        when {
                            credentials == null -> prompt.dismiss()
                            onlyPassword -> prompt.confirm(credentials.password)
                            else -> prompt.confirm(credentials.username, credentials.password)
                        }
                    )
                }
                return result
            }
        }

        session.permissionDelegate = object : PermissionDelegate {
            // Android system permissions needed by a site feature (location, camera, microphone)
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<String>?,
                callback: PermissionDelegate.Callback,
            ) {
                val list = permissions?.toList().orEmpty()
                if (list.isEmpty()) {
                    callback.reject()
                    return
                }
                androidPermissionRequest = AndroidPermissionRequest(list) { granted ->
                    androidPermissionRequest = null
                    if (granted) callback.grant() else callback.reject()
                }
            }

            // Location, protected content, notifications, autoplay, storage
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: PermissionDelegate.ContentPermission,
            ): GeckoResult<Int>? {
                val allow = GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_ALLOW)
                val deny = GeckoResult.fromValue(PermissionDelegate.ContentPermission.VALUE_DENY)
                val host = hostOf(perm.uri)

                val what = when (perm.permission) {
                    PermissionDelegate.PERMISSION_GEOLOCATION -> "know your location"
                    PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "play protected (DRM) content"
                    PermissionDelegate.PERMISSION_PERSISTENT_STORAGE ->
                        return if (isPrivate) deny else allow
                    PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> return allow
                    // Site notifications, audible autoplay and everything else: blocked for now
                    else -> return deny
                }

                SitePermissions.get(host, perm.permission)?.let { return if (it) allow else deny }

                val result = GeckoResult<Int>()
                pagePrompt = PagePrompt.SitePermission("", "", host, what) { allowed ->
                    pagePrompt = null
                    SitePermissions.remember(host, perm.permission, allowed)
                    result.complete(
                        if (allowed) PermissionDelegate.ContentPermission.VALUE_ALLOW
                        else PermissionDelegate.ContentPermission.VALUE_DENY
                    )
                }
                return result
            }

            // Camera and microphone
            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<PermissionDelegate.MediaSource>?,
                audio: Array<PermissionDelegate.MediaSource>?,
                callback: PermissionDelegate.MediaCallback,
            ) {
                val what = when {
                    video != null && audio != null -> "use your camera and microphone"
                    video != null -> "use your camera"
                    audio != null -> "use your microphone"
                    else -> {
                        callback.reject()
                        return
                    }
                }
                pagePrompt = PagePrompt.SitePermission("", "", hostOf(uri), what) { allowed ->
                    pagePrompt = null
                    if (allowed) callback.grant(video?.firstOrNull(), audio?.firstOrNull())
                    else callback.reject()
                }
            }
        }

        if (openImmediately) {
            session.open(runtime)
            session.loadUri(initialUrl)
        }
    }

    fun load(input: String) = session.loadUri(resolveInput(input))

    /** Searches the page. The same text again goes to the next match; [backwards] to the previous one. */
    fun find(query: String, backwards: Boolean = false) {
        if (query.isEmpty()) {
            clearFind()
            return
        }
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else 0
        session.finder.find(query, flags).accept(
            { result ->
                if (result != null) {
                    findCurrent = result.current
                    findTotal = result.total
                }
            },
            { },
        )
    }

    fun clearFind() {
        session.finder.clear()
        findCurrent = 0
        findTotal = 0
    }

    /** Switches between the mobile and the desktop version of sites and reloads the page. */
    fun setDesktopMode(enabled: Boolean) {
        isDesktop = enabled
        session.settings.setUserAgentMode(
            if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        )
        session.settings.setViewportMode(
            if (enabled) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        )
        reload()
    }

    /** Reload; on our error page this retries the address that failed. */
    fun reload() {
        val failed = errorPageTarget(url)
        if (failed != null) session.loadUri(failed) else session.reload()
    }

    fun close() = session.close()
}

/** Turns GeckoView's nested choice tree (groups of options) into a flat list for the dialog. */
private fun flattenChoices(
    choices: Array<PromptDelegate.ChoicePrompt.Choice>,
    depth: Int = 0,
): List<ChoiceItem> = choices.flatMap { choice ->
    val children = choice.items
    if (children != null) {
        listOf(ChoiceItem(choice.id, choice.label, isHeader = true, depth = depth)) +
            flattenChoices(children, depth + 1)
    } else {
        listOf(
            ChoiceItem(
                id = choice.id,
                label = choice.label,
                disabled = choice.disabled,
                selected = choice.selected,
                separator = choice.separator,
                depth = depth,
            )
        )
    }
}

private fun hostOf(uri: String): String = Uri.parse(uri).host ?: uri
