import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension

buildscript {
    dependencies {
        // AGP's built-in Kotlin support uses whichever Kotlin Gradle plugin is on this classpath.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose) apply false
    alias(libs.plugins.serialization) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
}

// SDK levels and Java version live here once instead of in all eight modules. The app needs the NDK
// version too: without its strip tool the native libraries ship with their debug symbols.
val ndk = "30.0.16248370"

subprojects {
    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk { version = release(37) { minorApiLevel = 1 } }
            ndkVersion = ndk
            defaultConfig { minSdk = 26 }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            testOptions { unitTests.isIncludeAndroidResources = true }
        }
    }
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            compileSdk { version = release(37) { minorApiLevel = 1 } }
            ndkVersion = ndk
            defaultConfig {
                minSdk = 26
                targetSdk = 37
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
    }
    tasks.withType<Test>().configureEach {
        // Robolectric renders real pixels, so the UI tests can also save screenshots.
        systemProperty("robolectric.graphicsMode", "NATIVE")
        systemProperty("robolectric.pixelCopyRenderMode", "hardware")
        systemProperty("perde.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
        maxHeapSize = "1536m"
    }
}
