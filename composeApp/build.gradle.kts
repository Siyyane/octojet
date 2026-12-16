import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    applyDefaultHierarchyTemplate()
    androidTarget {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.ktor.client.logging)
            implementation(libs.multiplatform.settings)
            // 服务器常常无视 Accept-Encoding 强回 br；Ktor 2.x 只解 gzip/deflate，
            // 所以这里自己拿 brotli 解码，否则 body 会被当成 UTF-8 读成空串
            implementation(libs.brotli.dec)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation("androidx.core:core-ktx:1.12.0")
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.ktor.client.okhttp)
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.ktor.client.cio)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
            }
        }
        val iosMain by getting {
            dependencies {
                implementation(libs.ktor.client.darwin)
            }
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.octojet.app.resources"
    generateResClass = auto
}

android {
    namespace = "com.octojet.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.octojet.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "1.0.6"
    }
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/{NOTICE,NOTICE.txt,LICENSE,LICENSE.txt,*.kotlin_module}",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
    signingConfigs {
        create("selfSigned") {
            storeFile = File(System.getProperty("user.home"), ".android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("selfSigned")
        }
        // debug 也开裁剪：
        //  1. material-icons-extended 里一万多枚图标，项目实际只引用 35 枚，
        //     不裁剪时 classes.dex 单个就 43 MB，APK 18 MB，装了还占更多运行时内存；
        //  2. 调试包和发布包行为一致，测出来的体积和性能才有参考价值。
        // 保留调试信息但不开 debuggable 以外的额外膨胀。
        getByName("debug") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("selfSigned")
            isDebuggable = true
        }
    }

    // 只打包用得到的 ABI/语言资源，去掉无关的 license 文案
    androidResources {
        generateLocaleConfig = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

compose.desktop {
    application {
        mainClass = "com.octojet.app.MainKt"
    }
}

/**
 * 离屏渲染三个页面为 PNG（设计走查用，不参与 APK 打包）。
 *   ./gradlew :composeApp:renderPreview -Doctojet.previewDir=preview
 */
tasks.register<JavaExec>("renderPreview") {
    group = "verification"
    description = "把三个页面渲染成 PNG，用于界面走查"
    dependsOn("desktopMainClasses")
    val desktopMain = kotlin.jvm("desktop").compilations.getByName("main")
    mainClass.set("com.octojet.app.PreviewRendererKt")
    classpath = desktopMain.output.allOutputs + desktopMain.runtimeDependencyFiles
    jvmArgs("-Djava.awt.headless=true")
    if (System.getProperty("octojet.previewDir") != null) {
        systemProperty("octojet.previewDir", System.getProperty("octojet.previewDir"))
    }
}

tasks.register<JavaExec>("smokeTest") {
    group = "verification"
    dependsOn("desktopMainClasses")
    val desktopMain = kotlin.jvm("desktop").compilations.getByName("main")
    mainClass.set("com.octojet.app.SmokeMainKt")
    classpath = desktopMain.output.allOutputs + desktopMain.runtimeDependencyFiles
    environment("SMOKE_THREADS", System.getenv("SMOKE_THREADS") ?: "4")
    environment("SMOKE_URL", System.getenv("SMOKE_URL") ?: "http://127.0.0.1:8899/file.bin")
}

tasks.register<JavaExec>("uiProgressTest") {
    group = "verification"
    dependsOn("desktopMainClasses")
    val desktopMain = kotlin.jvm("desktop").compilations.getByName("main")
    mainClass.set("com.octojet.app.UiProgressSmokeKt")
    classpath = desktopMain.output.allOutputs + desktopMain.runtimeDependencyFiles
    jvmArgs("-Djava.awt.headless=true")
}
