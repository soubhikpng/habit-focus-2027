# Habit & Focus 2027 — R8 / ProGuard rules
-keepattributes *Annotation*
-keepattributes Signature

# Keep Room database & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Keep BroadcastReceivers declared in manifest
-keep public class * extends android.content.BroadcastReceiver

# Strip debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
}
