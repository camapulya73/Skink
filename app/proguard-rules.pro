# GeckoView ships its own consumer rules; these are a safety net for release builds.
-keep class org.mozilla.gecko.** { *; }
-keep class org.mozilla.geckoview.** { *; }
-dontwarn org.mozilla.**
