plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.gross.aidreamcommunicator"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.gross.aidreamcommunicator"
        // Go device reports API 25 (Android 7.1), not 26 — §3.2 requires minSdk ≤26, so use 25 and desugar java.time
        minSdk = 25
        targetSdk = 34
        versionCode = 5
        versionName = "1.1-beta2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "device"
    productFlavors {
        create("quest") {
            dimension = "device"
            resValue("string", "app_name", "AI Dream Deluxe B2")
            // Quest line: modern WebView, arm64-v8a (universal fallback retained for compatibility)
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
        create("go32") {
            dimension = "device"
            resValue("string", "app_name", "Dream TV")
            versionNameSuffix = "-go32"
            // Go constraint §3.1 — armeabi-v7a only, no arm64
            ndk { abiFilters += "armeabi-v7a" }
            // Same minSdk 26 floor; no SDK bump
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".beta2" }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.webkit:webkit:1.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")

    // Room - replaces SQLite DocumentStore + search_time_machine.db
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Networking - replaces requests / urllib
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.0.0")
    implementation("com.google.android.material:material:1.11.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // android.jar ships org.json as throwing stubs; unit tests need a real one.
    testImplementation("org.json:json:20231013")
    testImplementation("androidx.room:room-testing:2.6.1")
    androidTestImplementation("androidx.test:core:1.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
}
