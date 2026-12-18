# Third-party software

Skink uses the following components. Each keeps its own license.

| Component | License |
|---|---|
| GeckoView (Mozilla) | MPL 2.0 |
| AndroidX, Jetpack Compose, Material 3 | Apache 2.0 |
| Kotlin, kotlinx.coroutines | Apache 2.0 |

Source of GeckoView: https://github.com/mozilla-firefox/firefox (mobile/android).

## Filter lists

The ad blocker can download public filter lists at run time (AdGuard DNS filter, AdGuard Russian filter,
AdGuard Tracking Protection filter). They are not part of the app and are not redistributed with it;
their own licenses apply. The built-in starter lists in `app/src/main/assets/adblock/lists` were written for this project.

"Firefox", "Mozilla" and "Gecko" are trademarks of the Mozilla Foundation. Skink is an independent project
and is not affiliated with or endorsed by Mozilla.
