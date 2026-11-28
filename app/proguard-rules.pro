# Nanote ProGuard rules

# --- kotlinx.serialization (official rules) ---
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.nanote.app.**$$serializer { *; }
-keepclassmembers class com.nanote.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.nanote.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# --- PDFBox-Android ---
-keep class org.apache.pdfbox.** { *; }
-dontwarn org.apache.pdfbox.**
-dontwarn com.gemalto.jp2.**
-dontwarn javax.naming.**
