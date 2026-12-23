plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.serialization)
}

// CI passes a stable key so updates install over older versions; otherwise the debug key is used.
val keystorePath: String? = System.getenv("YAKYN_KEYSTORE")

android {
    namespace = "tm.yakyn"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "tm.yakyn"
        minSdk = 26
        // From 37 on Android asks for a permission before an app may use the local network at all.
        // The app is nothing without the network, so it stays one level below that question.
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        // Phones. The emulator of the device test asks for its own with -Pyakyn.abis=x86_64.
        ndk { abiFilters += providers.gradleProperty("yakyn.abis").getOrElse("arm64-v8a,armeabi-v7a").split(",") }
    }
    signingConfigs {
        if (keystorePath != null) {
            create("stable") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("YAKYN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("YAKYN_KEY_ALIAS") ?: "yakyn"
                keyPassword = System.getenv("YAKYN_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "stable" else "debug")
        }
        // The released app again under other names: several people on one phone, for the device test.
        for (person in listOf("twin", "third")) {
            create(person) {
                initWith(getByName("release"))
                applicationIdSuffix = ".$person"
                matchingFallbacks += "release"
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
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "tr")
    }
    packaging {
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin")
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric renders real pixels, so the UI tests can also save screenshots.
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("yakyn.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
            it.maxHeapSize = "2g"
        }
    }
    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.haze.glass)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.webrtc)

    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
