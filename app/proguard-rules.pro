# Industry-standard R8 rules for Barya (manual SQLite + org.json, no reflection serialization).
# Manifest components (MainActivity, receivers, widgets, QuickLogTileService) are kept by AAPT2.

# Ensure AndroidViewModel's Application constructor is preserved for viewModels() factory.
-keepclassmembers class com.dime.tracker.DimeViewModel {
    public <init>(android.app.Application);
}

# Flatten obfuscated package names into a single short package to shrink DEX string pool.
-repackageclasses 'b'
-allowaccessmodification

# Strip verbose/debug logging from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
