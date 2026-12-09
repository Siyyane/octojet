# ---- Compose / Kotlin ----
-dontwarn org.jetbrains.annotations.**
-dontwarn kotlinx.**
-dontwarn io.ktor.**
-dontwarn org.slf4j.impl.StaticLoggerBinder

# kotlinx.serialization：保留生成的 serializer
-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class com.octojet.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.octojet.app.**$$serializer { *; }

# 多平台 settings / 协程反射兜底
-keep class com.russhwolf.settings.** { *; }
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
