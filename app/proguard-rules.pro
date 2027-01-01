# Add project specific ProGuard rules here.
-dontwarn **
-ignorewarnings

# Keep original class names and disable bytecode optimization
# Guarantees zero obfuscation (بدون تشفير) and zero broken reflection/Unsafe offsets (بدون كسر)
-dontobfuscate
-dontoptimize

# Keep Kotlin & Attributes
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}

# Keep 100% of our application code intact (بدون حذف أي ميزة أو كلاس من التطبيق)
-keep class com.example.** { *; }
-keep interface com.example.** { *; }

# Keep Android components
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# HiveMQ, JCTools (uses sun.misc.Unsafe on producerNode/consumerNode fields!), Netty, RxJava, Dagger
-keep class com.hivemq.** { *; }
-keep interface com.hivemq.** { *; }
-keep class org.jctools.** { *; }
-keep interface org.jctools.** { *; }
-keep class io.netty.** { *; }
-keep interface io.netty.** { *; }
-keep class io.reactivex.** { *; }
-keep interface io.reactivex.** { *; }
-keep class org.reactivestreams.** { *; }
-keep interface org.reactivestreams.** { *; }
-keep class dagger.** { *; }
-keep interface dagger.** { *; }
-keep class javax.inject.** { *; }

# Google Play Billing Library & Play App Update
-keep class com.android.billingclient.** { *; }
-keep interface com.android.billingclient.** { *; }
-keep class com.google.android.play.** { *; }
-keep interface com.google.android.play.** { *; }

# Appodeal SDK 4.4.0 & All Mediation Adapters (prevent R8 shrinking reflection/serialization classes)
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,RuntimeVisibleParameterAnnotations
-keep class com.appodeal.** { *; }
-keep interface com.appodeal.** { *; }
-keep class com.stack.** { *; }
-keep interface com.stack.** { *; }
-keep class com.iab.** { *; }
-keep interface com.iab.** { *; }
-keep class io.bidmachine.** { *; }
-keep interface io.bidmachine.** { *; }
-keep class com.explorestack.** { *; }
-keep interface com.explorestack.** { *; }
-keep class org.bidon.** { *; }
-keep interface org.bidon.** { *; }
-keep class com.unity3d.** { *; }
-keep interface com.unity3d.** { *; }
-keep class com.vungle.** { *; }
-keep interface com.vungle.** { *; }
-keep class com.fyber.** { *; }
-keep interface com.fyber.** { *; }
-keep class com.digitalturbine.** { *; }
-keep interface com.digitalturbine.** { *; }
-keep class com.mobilefuse.** { *; }
-keep interface com.mobilefuse.** { *; }
-keep class com.chartboost.** { *; }
-keep interface com.chartboost.** { *; }
-keep class com.google.protobuf.** { *; }
-keep interface com.google.protobuf.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep interface kotlinx.serialization.** { *; }
-keepclassmembers class * {
    *** Companion;
}
-keepclassmembers class **$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class io.ktor.** { *; }
-keep interface io.ktor.** { *; }

# Firebase & Google Play Services used at runtime
-keep class com.google.firebase.** { *; }
-keep interface com.google.firebase.** { *; }
-keep class com.google.android.gms.common.** { *; }
-keep interface com.google.android.gms.common.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep interface com.google.android.gms.tasks.** { *; }
-keep class com.google.android.gms.ads.identifier.** { *; }
-keep interface com.google.android.gms.ads.identifier.** { *; }
-keep class com.google.android.gms.appset.** { *; }
-keep interface com.google.android.gms.appset.** { *; }

# AndroidX Security Crypto & Google Tink (EncryptedSharedPreferences)
-keep class androidx.security.** { *; }
-keep interface androidx.security.** { *; }
-keep class com.google.crypto.tink.** { *; }
-keep interface com.google.crypto.tink.** { *; }

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }

# ZXing QR & OkHttp
-keep class com.google.zxing.** { *; }
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }

# Room Database
-keep class androidx.room.** { *; }
-keep interface androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase

# Keep BuildConfig and R classes
-keep class **.BuildConfig { *; }
-keepclassmembers class **.R$* {
    public static <fields>;
}

# Reactor / Blockhound
-dontwarn reactor.blockhound.**

# Keep META-INF services
-keepdirectories META-INF/services/**
