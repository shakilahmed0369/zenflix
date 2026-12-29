# Keep Kotlinx Serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.zenflix.**$$serializer { *; }
-keepclassmembers class com.zenflix.** {
    *** Companion;
}
-keepclasseswithmembers class com.zenflix.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kotlinx.coroutines.** { *; }
-dontwarn org.jsoup.**
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
