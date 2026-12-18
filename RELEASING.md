# Releasing Skink

## 1. One-time: signing key

The key signs every release. **If you lose it you can never update the app for your users; if it leaks, anyone
can publish fake updates.** Keep a backup (not in git) and remember the passwords.

```
keytool -genkeypair -v -keystore skink-release.jks -alias skink -keyalg RSA -keysize 4096 -validity 10000
```

(`keytool` is in the `bin` folder of your JDK 17.) Move `skink-release.jks` to a safe place, then create
`keystore.properties` in the project root (it is ignored by git):

```
storeFile=C:/path/to/skink-release.jks
storePassword=...
keyAlias=skink
keyPassword=...
```

## 2. Build

```
gradlew assembleRelease     # APK: app/build/outputs/apk/release/app-release.apk
gradlew bundleRelease       # AAB: app/build/outputs/bundle/release/app-release.aab
```

Without `keystore.properties` the release build is unsigned and cannot be installed.
If the release build behaves differently from debug, try `skink.minify=false` in `gradle.properties`.

Check the signed APK: `apksigner verify --print-certs app-release.apk` (build-tools).

## 3. Test the release build on a phone

Install the APK (`adb install -r app-release.apk`) and go through: start page, search, an HTTPS site,
the ad blocker test (`docs/adtest.html`), tracker test (`docs/trackers.html`), a download, private tab.

## 4. Version

Raise `versionCode` (every upload needs a higher number) and `versionName` in `app/build.gradle.kts`.

## 5. GitHub release

```
git tag -a v0.6 -m "Stage 6: release"
git push origin v0.6
```

On GitHub: Releases -> Draft a new release -> choose the tag -> attach `app-release.apk`
(rename it, for example, to `Skink-0.6.0.apk`) -> publish.

## 6. RuStore

1. Register at https://console.rustore.ru and pass the developer verification.
2. Create an app, package name `io.github.camapulya73.skink`.
3. Upload the signed APK (or AAB), fill in the description, screenshots, age rating and category.
4. Privacy policy URL: `https://camapulya73.github.io/Skink/privacy.html` (needs GitHub Pages, see below).
5. Send for review.

Requirements of the store change; check the current rules in the RuStore console documentation.

## GitHub Pages

Repository -> Settings -> Pages -> Deploy from a branch -> `main` / `/docs`.
If you rename the repository, the Pages address changes to `https://camapulya73.github.io/<new name>/`.
