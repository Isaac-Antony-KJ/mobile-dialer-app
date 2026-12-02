# Queue Dialer ProGuard Rules
# Keep models for serialization
-keep class com.example.dialer.Contact { *; }
-keep class com.example.dialer.QueueItem { *; }
-keep class com.example.dialer.SessionStore { *; }
-keep class com.example.dialer.SessionStore$UndoEntry { *; }
-keep class com.example.dialer.GroupStore { *; }
-keep class com.example.dialer.GroupStore$SavedGroup { *; }
-keep class com.example.dialer.HistoryStore { *; }
-keep class com.example.dialer.HistoryStore$HistorySession { *; }

# Keep Java reflection used by SharedPreferences JSON serialization
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Suppress warnings for standard libs
-dontwarn java.nio.file.**
-dontwarn java.lang.module.**
-dontwarn **$Companion
-dontwarn kotlin.**

# Apache POI / xmlbeans / saxon / log4j transitive deps
-dontwarn org.apache.xmlbeans.**
-dontwarn org.apache.poi.**
-dontwarn net.sf.saxon.**
-dontwarn org.apache.logging.log4j.**

# Material components
-keep class com.google.android.material.** { *; }
-dontwarn com.google.android.material.**

# AndroidX core
-keep class androidx.core.** { *; }
-dontwarn androidx.core.**