plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "cc.cppdesigns.ripples"
    compileSdk = 36

    defaultConfig {
        applicationId = "cc.cppdesigns.ripples"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // On-device TTS models are large (300-500MB). We never bundle them into
        // the APK — they are user-imported at runtime (see ModelRepository).

        ndk {
            // ONNX Runtime ships native .so for every ABI (~84MB APK otherwise).
            // Keep arm64 (modern phones) + x86_64 (emulator). Add "armeabi-v7a"
            // for older 32-bit devices if needed.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // The sherpa-onnx AAR's x86 build (alone among its ABIs) is not
            // static-linked and ships its own libonnxruntime.so, which clashes
            // with onnxruntime-android's at merge time. We only ship
            // arm64-v8a + x86_64 (see abiFilters), so drop x86 libs entirely.
            excludes += "lib/x86/**"
        }
    }
}

dependencies {
    // --- AndroidX / Compose ---
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.documentfile)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)

    // --- On-device inference (ONNX Runtime Mobile) ---
    implementation(libs.onnxruntime.android)
    // sherpa-onnx TTS runtime (VITS / ZipVoice engines). Not on Maven Central —
    // the AAR comes from its GitHub releases. The static-link-onnxruntime
    // variant embeds ORT inside libsherpa-onnx-jni.so, so it cannot clash with
    // the libonnxruntime.so shipped by the dependency above.
    implementation(files("libs/sherpa-onnx-static-link-onnxruntime-1.13.4.aar"))

    // --- Test ---
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
}
