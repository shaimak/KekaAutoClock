# Keep WebView JS interface (none used here, but safe) and app classes.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
