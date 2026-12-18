# Skink

A private, ad-free mobile browser for Android, built on Mozilla's **GeckoView** engine (not Chromium).

Skink keeps everything on your phone: no accounts, no analytics, no sync servers.

## Features

- **Own ad blocker**: blocks ad requests and hides ad containers; domain lists are updated from public AdGuard lists (can be switched off)
- **Tracking protection**: Off / Standard / Strict, with Skink's own tracker lists, cookie isolation, optional blocking of all third-party cookies, fingerprinting protection in Strict
- **HTTPS-only mode**, Global Privacy Control signal
- **Private tabs** (not saved, no screenshots), "Clear browsing data" (history, cookies, cache, site permissions)
- Tabs (restored after a restart), bookmarks, history, find in page, share, desktop version of sites
- Site permission prompts (location, camera, microphone), downloads, file picker, HTTP login dialogs
- Own error pages (offline, bad certificate, HTTPS-only fallback)
- Search engine choice (DuckDuckGo, Yandex, Google, Brave, Bing, Ecosia), light / dark theme, custom homepage

## Install

Download the APK from [Releases](../../releases) (arm64 phones, Android 8.0 or newer) or get it from RuStore.

## Build from source

Requirements: JDK 17, Android SDK (platform 37.2, build-tools 36), Gradle wrapper included.

1. Copy `local.properties.example` to `local.properties` and set `sdk.dir`.
2. Debug build: `gradlew assembleDebug` (arm64 and x86_64).
3. Release build: see [RELEASING.md](RELEASING.md).

GeckoView is downloaded from `https://maven.mozilla.org/maven2/` (the version is pinned in `gradle.properties`).

## Project layout

```
app/src/main/java/.../engine   tabs, settings, ad blocker (app side), downloads
app/src/main/java/.../data     local SQLite storage: history, bookmarks, open tabs
app/src/main/java/.../ui       Jetpack Compose screens
app/src/main/assets/adblock    the blocker WebExtension (own code) and its filter lists
app/src/main/assets            start page, error page
docs                           privacy policy and test pages (GitHub Pages)
```

## Privacy

See [PRIVACY.md](PRIVACY.md). Short version: Skink does not collect or send any personal data.

## License and third-party software

See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). GeckoView is licensed under MPL 2.0.
