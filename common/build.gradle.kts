plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.shilapi.xcertplay.host"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 24
    }

    // Matches :mobile's "vendor" dimension so `common/src/xpeng/...` can hold XPENG-only code.
    // Local-only: never part of an upstream PR.
    flavorDimensions += "vendor"
    productFlavors {
        // The car-button badge and name a new install shows (see AirPlayPersistence.loadCarBrand), and
        // whether split-screen support starts on (XPeng opens apps in split screen).
        create("upstream") {
            dimension = "vendor"
            buildConfigField("String", "DEFAULT_CAR_BRAND", "\"default\"")
            buildConfigField("String", "DEFAULT_OEM_LABEL", "\"BYD\"")
            buildConfigField("boolean", "DEFAULT_SPLIT_SCREEN", "false")
            buildConfigField("String", "UPDATE_REPOSITORY", "\"shihabal3amri/DiPlay\"")
        }
        create("xpeng") {
            dimension = "vendor"
            buildConfigField("String", "DEFAULT_CAR_BRAND", "\"xpeng\"")
            buildConfigField("String", "DEFAULT_OEM_LABEL", "\"XPeng\"")
            buildConfigField("boolean", "DEFAULT_SPLIT_SCREEN", "true")
            buildConfigField("String", "UPDATE_REPOSITORY", "\"aloaiza-dev/DiPlay\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // The UI suite covers several SDKs and locale-specific resource sandboxes. 1g sat right at the
        // ceiling: adding one more Robolectric class pushed a full run into OutOfMemoryError in
        // unrelated tests, on CI and locally both, which is what BydSettingsDecoyTest measured.
        unitTests.all { it.maxHeapSize = "2g" }
    }
}

dependencies {
    api(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    implementation(libs.zxing.core)
    "xpengImplementation"(libs.dhizuku.api)
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("org.mockito:mockito-core:5.20.0")
    testImplementation(libs.jmdns)
}
