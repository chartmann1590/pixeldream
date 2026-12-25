plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.hartmann.pixeldream.model"
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 29
    }

    androidResources {
        // The image safety model is read whole into memory; keep it uncompressed in the APK.
        noCompress += "onnx"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":stablediffusion"))
    implementation(libs.androidx.core.ktx)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Current Google runtime for Gemma 4 .litertlm artifacts.
    // 0.21.0: the 0.14.x JNI callback classes were renamed (LiteRtLmJni$
    // JniMessageCallback / $JniInferenceCallback -> internal callback wrappers),
    // so the old callback-specific keep rules kept renamed methods alive under
    // dead names while the native side looked up the new ones -> JNI
    // NewObject with pending exception (Play "Broken Functionality" removal).
    // Keep rules now cover the whole library surface; see app/proguard-rules.pro.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    // On-device image safety check for every generated picture (see model/safety).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")

    testImplementation(libs.junit)
}
