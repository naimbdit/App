# Preserve line numbers for release crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Moshi / Retrofit API DTOs & generated adapters
-keepclassmembers class com.example.data.remote.** { *; }
-keep class com.example.data.remote.**JsonAdapter { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,Signature

# Room entities and DAOs
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep @androidx.room.Dao interface com.example.data.local.** { *; }

# Google Mobile Ads SDK
-keep public class com.google.android.gms.ads.** { public *; }
-keep public class com.google.ads.** { public *; }
