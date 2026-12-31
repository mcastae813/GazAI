plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.gazai.fuel"
    compileSdk = 37
    compileSdkMinor = 1 // Compose 1.13.1 needs Android 37.1 to compile; this does not change where the app runs

    defaultConfig {
        applicationId = "com.gazai.fuel"
        minSdk = 28
        targetSdk = 35
        versionCode = 8
        versionName = "0.6.0"
    }

    // Releases are signed with one permanent key so new versions install over old ones.
    // CI passes it via the SIGNING_KEYSTORE_B64 / SIGNING_PASSWORD repository secrets.
    val storePath = System.getenv("SIGNING_STORE_FILE")
    signingConfigs {
        create("release") {
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = System.getenv("SIGNING_PASSWORD")
                keyAlias = "gazai"
                keyPassword = System.getenv("SIGNING_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (storePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // ScreenshotTest: write the pictures, drawn the way a phone draws them (shadows, rounded corners).
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.maxHeapSize = "2g"
            if (System.getenv("CI") != null) it.maxParallelForks = 3
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    val room = "2.8.5"
    implementation("androidx.room:room-runtime:$room")
    ksp("androidx.room:room-compiler:$room")

    // On-device text recognition: helps the AI read pump digits and works as a fallback.
    implementation("com.google.mlkit:text-recognition:16.0.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.85.0")
}
