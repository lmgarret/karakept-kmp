# Shrink and optimize only. Stack traces, logged class names and crash reports stay readable
# without a mapping file, and F-Droid's rebuild has no mapping to publish anyway.
-dontobfuscate

# Called by name from the reader's WebView JavaScript.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
