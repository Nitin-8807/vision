import java.net.HttpURLConnection
import java.net.URL

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val sherpaVersion = "2.0.4"
val sherpaAarFile = layout.projectDirectory.file("libs/sherpa-onnx-$sherpaVersion.aar").asFile
val sherpaAarUrl =
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/sherpa-onnx-$sherpaVersion.aar"

tasks.register("downloadSherpaAar") {
    outputs.file(sherpaAarFile)
    doLast {
        if (!sherpaAarFile.exists() || sherpaAarFile.length() < 10_000_000L) {
            sherpaAarFile.parentFile.mkdirs()
            logger.lifecycle("Downloading sherpa-onnx-$sherpaVersion.aar ...")
            var conn = URL(sherpaAarUrl).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 30_000
            conn.readTimeout = 180_000
            var redirects = 0
            while (conn.responseCode in listOf(301, 302, 303, 307, 308) && redirects < 6) {
                val next = conn.getHeaderField("Location") ?: break
                conn.disconnect()
                conn = URL(next).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 30_000
                conn.readTimeout = 180_000
                redirects++
            }
            if (conn.responseCode !in 200..299) {
                throw GradleException("Failed to download sherpa-onnx AAR: HTTP ${conn.responseCode}")
            }
            conn.inputStream.use { input ->
                sherpaAarFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            conn.disconnect()
            logger.lifecycle("Downloaded sherpa-onnx-$sherpaVersion.aar (${sherpaAarFile.length()} bytes)")
        }
    }
}

tasks.named("preBuild") {
    dependsOn("downloadSherpaAar")
}

android {
    namespace = "com.vision.ai"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vision.ai"
        minSdk = 26
        targetSdk = 34
        versionCode = 20
        versionName = "4.0.0-jarvis-core"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }
}

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation(files("libs/sherpa-onnx-$sherpaVersion.aar"))
    implementation("org.apache.commons:commons-compress:1.27.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.activity:activity-compose:1.9.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
