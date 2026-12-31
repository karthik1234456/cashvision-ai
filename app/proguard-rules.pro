# CashVision ProGuard / R8 keep rules (Phase 11).
# Currently release has isMinifyEnabled = false for first-release safety.
# If you enable minification later, re-test the signed release APK on real notes!

# LiteRT JNI runtime
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn com.google.ai.edge.litert.**

# Room entities and database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }

# Kotlin serialization navigation keys
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
