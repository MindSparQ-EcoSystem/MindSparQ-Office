# MindSparQ Office — Enterprise R8 / ProGuard Release Rules
# Preserves stack traces, SQLCipher JNI bindings, PDFBox-Android reflection,
# Room database entities/DAOs, OkHttp, and Firebase / Credential Manager.

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# SQLCipher for Android (JNI native bindings)
-keep class net.zetetic.** { *; }
-keep class net.sqlcipher.** { *; }

# Apache PDFBox-Android
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**

# Room Entities & DAOs
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Firebase & Jetpack Credential Manager
-keep class com.google.firebase.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
