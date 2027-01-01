# AGY Remote — R8 / ProGuard Keep Rules (ADR-006 §5)
# Policy:
# - Minimal, targeted keep rules only.
# - No global `-keep class ** { *; }`, no `-dontwarn **`, no global optimization disabling.
# - No `@JavascriptInterface` keep rules (zero JS-native bridge in v1 baseline).
# - LocalJsonCodec uses org.json.JSONObject directly (no reflective serialization).

# Preserve line numbers for crash diagnostics while stripping local file paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Entry-point Activity declared in AndroidManifest.xml
-keep public class com.agy.remote.MainActivity

# Custom WebView subclass inflated from XML layout (activity_main.xml)
-keep class com.agy.remote.core.RemoteWebView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# BottomSheetDialogFragment subclasses instantiated by FragmentManager on state restoration
-keep class com.agy.remote.ui.sheets.PromptSnippetsBottomSheet {
    public <init>();
}
-keep class com.agy.remote.ui.sheets.SessionBookmarksBottomSheet {
    public <init>();
}
-keep class com.agy.remote.ui.sheets.SettingsBottomSheet {
    public <init>();
}
