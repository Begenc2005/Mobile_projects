plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// CI passes a stable key so updates install over older versions; otherwise the debug key is used.
val keystorePath: String? = System.getenv("PERDE_KEYSTORE")

android {
    namespace = "tm.perde"
    defaultConfig {
        applicationId = "tm.perde"
        versionCode = 5
        versionName = "2.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (keystorePath != null) {
            create("stable") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("PERDE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PERDE_KEY_ALIAS") ?: "perde"
                keyPassword = System.getenv("PERDE_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "stable" else "debug")
        }
    }
    buildFeatures { compose = true }
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "ru", "tr", "tk")
        noCompress += "sf3" // already compressed, and read in place without copying
    }
    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(project(":core-audio"))
    implementation(project(":core-midi"))
    implementation(project(":core-ui"))
    implementation(project(":feature-piano"))
    implementation(project(":feature-learn"))
    implementation(project(":feature-studio"))
    implementation(project(":feature-settings"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.runner)
}
