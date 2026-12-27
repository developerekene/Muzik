# Muzik ProGuard / R8 release keep rules
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep Kotlinx Serialization navigation route models & serializers
-keep class com.devekene.muzik.ui.navigation.** { *; }
-keepclassmembers class com.devekene.muzik.ui.navigation.** {
    *** Companion;
}

# Keep Room database & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }

# Keep AppWidget providers & Media3 service
-keep class com.devekene.muzik.widget.** { *; }
-keep class com.devekene.muzik.playback.MuzikPlaybackService { *; }
