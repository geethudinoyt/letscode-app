plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.letscode.buddy"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.letscode.buddy"
        minSdk = 26
        targetSdk = 36
        versionCode = 21
        versionName = "4.4.1"
        // Built-in Control Room: every install joins this Worker automatically (no pairing codes).
        buildConfigField("String", "DEFAULT_WORKER_URL", "\"https://letscode-buddy.djalokyt27.workers.dev\"")
        // Both feeds are static files (Cloudflare Pages primary, raw GitHub fallback) — no Worker quota.
        buildConfigField("String", "UPDATE_FEED_URL", "\"https://letscode-app-site.pages.dev/release.json\"")
        buildConfigField("String", "UPDATE_FEED_FALLBACK_URL", "\"https://raw.githubusercontent.com/geethudinoyt/letscode-app/main/release.json\"")
        // Which APK variant this build is; the updater picks the matching entry from release.json variants.
        buildConfigField("String", "APK_ABI", "\"arm64-v8a\"")
    }

    buildTypes {
        release {
            // Lightweight core APK: R8-minified, resource-shrunk, arm64-v8a only (modern Android
            // phones) and compressed native libs so the download stays small. The on-device AI
            // model itself is never bundled â€” it is an optional download inside the app.
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
        // Separate lightweight APK for 32-bit-only ARM phones (armeabi-v7a) such as the Samsung
        // Galaxy M13 (SM-M135F / Exynos 850), which runs a 32-bit Android userspace on a 64-bit chip.
        create("release32") {
            initWith(getByName("release"))
            buildConfigField("String", "APK_ABI", "\"armeabi-v7a\"")
            ndk {
                abiFilters.clear()
                abiFilters += listOf("armeabi-v7a")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    packaging {
        jniLibs {
            // Compress native libraries inside the APK (smaller download for participants on
            // limited data); Android extracts them on install.
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/INDEX.LIST"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")

    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")

    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation(platform("androidx.compose:compose-bom:2025.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
