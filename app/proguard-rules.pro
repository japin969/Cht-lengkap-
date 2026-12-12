# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.

# Preserve source file & line numbers for readable crash stack traces via ErrorHandler/Timber
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# 1. Jayra Data & Domain Models (Firestore POJO serialization & Moshi DTOs)
-keep class com.jayra.app.model.** { *; }
-keep class com.jayra.app.data.** { *; }

# 2. WebRTC (JNI / native reflection callbacks if present)
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# 3. Moshi & Retrofit JSON Serialization
-keep class com.squareup.moshi.** { *; }
-keepclasseswithmembers class * {
    @com.squareup.moshi.* <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-dontwarn com.squareup.moshi.**
-keep class retrofit2.** { *; }
-dontwarn retrofit2.**

# 4. Media3 ExoPlayer & HLS/OkHttp DataSource (reflection-loaded media source factories)
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# 5. OkHttp & Coil
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class coil.** { *; }
-dontwarn coil.**

# 6. Firebase (Auth, Firestore, Messaging, AI Logic, App Check)
-keep class com.google.firebase.** { *; }
-keepnames class * implements java.io.Serializable
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# 7. Kotlin Metadata & Coroutines
-keep class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

# Signal Protocol (libsignal-android)
-keep class org.signal.libsignal.** { *; }
-dontwarn org.signal.libsignal.**


# 8. Preserve Enums & No-Arg Constructors for Firestore / R8
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers class com.jayra.app.model.** {
    public <init>(...);
}
