# GeckoBrowser (working title)

Android browser on Mozilla **GeckoView** · Kotlin · Jetpack Compose.

Planned goals: privacy/anonymity (within the bounds of applicable law), ad blocking, optional sync with a desktop version.

## Stage 1 — visual framework (this commit)

- One `GeckoRuntime` (`BrowserApp`), one `GeckoSession` per tab (`engine/TabState`)
- Tab list + selection in `BrowserViewModel` (survives rotation)
- Compose UI: bottom address bar, progress line, back / forward / reload-stop, tab counter, menu sheet, tab switcher, private tabs (session-level private mode)
- Local start page in `app/src/main/assets/start.html`
- Links from other apps open in a new tab (http/https intent filter)
- Menu placeholders for the next stages: ad blocking, privacy, sync, settings

## Stage 2a — page requests
- New windows from pages (`target=_blank`, `window.open`) open as new tabs next to the parent; `window.close()` closes the tab
- JS `alert` / `confirm` / `prompt` dialogs
- Fullscreen video (system bars hidden, Back exits fullscreen)

## Stage 2b-1 — page elements
- `<select>` dropdowns (single, multiple, groups)
- File picker for `<input type="file">` (single / multiple)
- HTTP authentication dialog (login + password)

## Stage 2b-2 — permissions and downloads
- Site permission prompts: location, camera, microphone, DRM (answers remembered until the app restarts); site notifications blocked
- Android runtime permission requests when a site feature needs them
- File downloads saved to the Downloads folder (MediaStore on Android 10+)

## Stage 2c — history, bookmarks, tab restore
- Local SQLite database (`data/`), accessed only through `BrowserRepository` (can be swapped for Room later)
- History: one entry per page, search, delete one / clear all; private tabs are never recorded
- Bookmarks: add/remove from the menu, list screen
- Open tabs are restored after a restart; private tabs are not saved

## Stage 3 — own ad blocker
- GeckoView gives apps no way to intercept requests, so the engine is our own bundled WebExtension (`app/src/main/assets/adblock/`)
- Network blocking by domain lists (`lists/domains.txt`; hosts / plain domain / `||domain^` formats, `@@||` exceptions), cosmetic hiding of ad containers
- Global switch and per-site exception in the menu, counter of blocked requests next to the address bar
- Works in private tabs too

## Stage 4 — privacy
- Settings screen (menu -> Settings)
- Tracking protection levels Off / Standard / Strict (built-in Gecko protection: trackers, social, cryptominers, fingerprinting scripts in Strict)
- Optional: block all third-party cookies, HTTPS-only mode, no screenshots in private tabs
- "Clear browsing data": history, cookies and site data, cache, site permissions
- Own tracker lists in the blocker extension (`lists/trackers.txt` for Standard, `lists/trackers-strict.txt` for Strict) on top of Gecko's built-in protection
- No network anonymisation features (proxy / VPN) yet

## Stage 5a — error pages, search engine, theme, homepage
- Own error pages (no connection, server not found, timeout, bad certificate with a temporary exception, HTTPS-only fallback)
- Search engine choice (DuckDuckGo, Yandex, Google, Brave, Bing, Ecosia); also used by the start page
- Theme: system / light / dark (web pages follow it too)
- Homepage: built-in start page or any address

## Stage 5b — page tools and filter lists
- Find in page (menu), share the page, desktop version of sites (per tab)
- Filter lists downloaded by the blocker extension (AdGuard DNS / Russian / Tracking lists), updated about once a day or on demand (Settings -> Ads); the bundled lists stay as a fallback

### Not done yet (intentionally)
Popups/new windows, JS dialogs and permission prompts (`PromptDelegate`, `PermissionDelegate`), downloads, fullscreen video, history, bookmarks, persistence of tabs, settings screen, tab thumbnails.

## Build requirements
- JDK 17
- Android SDK with platform 37 and build-tools 36; copy `local.properties.example` to `local.properties` and set `sdk.dir`
- Gradle 9.6.0 (set in the wrapper; AGP 9.5.1 needs Gradle 9.6.0+)
- A real arm64 device is recommended (GeckoView is heavy); x86_64 emulator also works

## GeckoView version
`gradle.properties` -> `geckoviewVersion` is pinned (currently 161.0.20261130185826). Newest releases: https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview/
If Gradle complains that a dependency needs a newer compileSdk / AGP, raise them in `build.gradle.kts` / `app/build.gradle.kts`.

## License note
GeckoView is MPL 2.0. Choose a license for your own code before publishing.
