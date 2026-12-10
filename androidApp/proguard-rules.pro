# Shrink and optimize only. Stack traces, logged class names and crash reports stay readable
# without a mapping file, and F-Droid's rebuild has no mapping to publish anyway.
-dontobfuscate

# Called by name from the reader's WebView JavaScript.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# The reader's "Highlight" menu entry finds Compose's internal SelectionManager by class name and
# calls its internal getSelectedText by reflection (HighlightTextToolbar.android.kt). Without this,
# the optimizer inlines that getter away and the entry silently does nothing.
-keep class androidx.compose.foundation.text.selection.SelectionManager { *; }
