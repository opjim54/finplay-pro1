# =====================================================================
# FynPlay Pro — Release R8 / ProGuard Hardening & Keep Rules
# =====================================================================

# Hide original source file names while preserving clean stack lines
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-repackageclasses 'o'
-allowaccessmodification

# Preserve security audit model fields for runtime integrity inspection
-keep class com.example.security.SecurityAuditReport { *; }
-keep class com.example.security.PasswordStrengthResult { *; }

# Strip verbose debug logs in Release builds so internal URLs/diagnostics never leak
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Preserve WebView @JavascriptInterface bridges (War Land 3D, Ludo, Carrom, Fruit Slash, Voice, PipraPay)
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class com.example.ui.screens.games.** {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class com.example.ui.payment.** {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve Firebase Firestore & Auth reflection models (@Keep / @IgnoreExtraProperties / @DocumentId)
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclasseswithmembers class * {
    @androidx.annotation.Keep <methods>;
}
-keepclasseswithmembers class * {
    @androidx.annotation.Keep <fields>;
}
-keep @com.google.firebase.firestore.IgnoreExtraProperties class * { *; }
-keep class com.example.data.backup.** { *; }
-keep class com.example.data.games.** { *; }
-keep class com.example.payment.piprapay.** { *; }
-keep class com.example.update.** { *; }

# Preserve Kotlinx Serialization (@Serializable classes & generated $$serializer companions)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve Room entities, DAOs, and generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep class com.example.data.local.** { *; }

# Preserve Glance AppWidget & WorkManager workers
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }
-keep class * extends androidx.work.Worker { *; }

# Preserve OkHttp / Conscrypt / PDFBox / ZXing optional platform refs cleanly
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.google.zxing.**
