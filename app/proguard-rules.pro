# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep data classes
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
}

# Compose
-dontwarn androidx.compose.**

# Coil
-keep class coil.** { *; }

# General
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
