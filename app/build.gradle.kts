import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.chaquopy)
}

android {
    namespace = "io.github.cyf112233"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.cyf112233"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        vectorDrawables { useSupportLibrary = true }
        ndk {
            // Real devices are arm64; add "x86_64" here if you need an x86_64 emulator
            // (Chaquopy will download extra native wheels for it on the next build).
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file("jmmochi-release.jks")
            storePassword = "jmmochi"
            keyAlias = "jmmochi"
            keyPassword = "jmmochi"
        }
    }

    buildTypes {
        release {
            // R8 minification needs much more RAM than this build environment has
            // (it thrashes swap for 10+ minutes); enable on a larger machine if desired.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint {
        // lintVitalRelease is very slow in low-memory build environments.
        checkReleaseBuilds = false
        abortOnError = false
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

chaquopy {
    defaultConfig {
        version = "3.11"
        buildPython("/usr/bin/python3")
        pip {
            // PyPI itself is unreliable from the build network; use a fast mirror while
            // keeping Chaquopy's prebuilt Android wheels (Pillow, pycryptodome, PyYAML).
            options("--index-url", "https://mirrors.cloud.tencent.com/pypi/simple")
            options("--extra-index-url", "https://chaquo.com/pypi-13.1")
            options("--timeout", "30")
            install("jmcomic==2.7.9")
            // jmcomic's default "requests" postman needs requests at runtime.
            install("requests==2.32.3")
            install(project.file("python_wheels/curl_cffi-999.0.0-py3-none-any.whl").absolutePath)
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.mochi.compose)
    implementation(libs.mochi.ios)
    implementation(libs.mochi.icons)

    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
}
