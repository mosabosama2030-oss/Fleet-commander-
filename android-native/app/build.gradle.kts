plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mosaabai.fleetcommander"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mosaabai.fleetcommander"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            // Robolectric needs the debug variant's merged resources and manifest so the
            // JVM screenshot tests can render the real Compose screens.
            isIncludeAndroidResources = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("com.uber:h3-android:4.5.1")
    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")

    // JVM screenshot tests: Robolectric renders the real Compose UI, the Compose test rule
    // captures it to a bitmap. Test-only dependencies; no application code is changed.
    testImplementation("org.robolectric:robolectric:4.19")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.11.3")
    testImplementation("androidx.compose.ui:ui-test-manifest:1.11.3")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.11.3")
}

// Robolectric captures real pixels only through the hardware PixelCopy path; without this
// the screenshot comes out empty.
tasks.withType<Test>().configureEach {
    systemProperty("robolectric.pixelCopyRenderMode", "hardware")
    maxHeapSize = "2g"
}
