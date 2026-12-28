# Sonora System ProGuard / R8 rules
-keep interface com.sonora.contract.** { *; }
-keep class com.sonora.contract.** { *; }
-keep class com.sonora.system.service.SonoraSystemService { *; }
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
