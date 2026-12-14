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

# ---- Compose / Android ViewModel / Activity ----
-keep class androidx.activity.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.compose.runtime.** { *; }
-dontwarn androidx.compose.**

# ---- Ktor / OkHttp ----
-keep class io.ktor.client.engine.okhttp.** { *; }
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ---- kotlinx.serialization 运行时反射 ----
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 枚举序列化依赖 valueOf/values，不能被裁掉
-keepclassmembers enum com.octojet.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
