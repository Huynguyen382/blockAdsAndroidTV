# Keep @JavascriptInterface methods and @Keep annotated members for WebView JS bridge
-keepattributes JavascriptInterface
-keepattributes *Annotation*

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
    @androidx.annotation.Keep <fields>;
}

-keep class com.blockadstv.bridge.** { *; }

# OkHttp / Kotlin coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
