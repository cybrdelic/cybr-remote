# Keep kotlinx.serialization generated serializers & core model DTOs
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cybrdelic.antigravity.core.model.** { *; }
-keep,includedescriptorclasses class com.cybrdelic.antigravity.core.model.**$$serializer { *; }

# Silence benign optional platform/TLS warnings from OkHttp & Coroutines in R8
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn kotlin.annotations.jvm.**
