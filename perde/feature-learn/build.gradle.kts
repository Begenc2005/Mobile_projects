plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.serialization)
}

android {
    namespace = "tm.perde.feature.learn"
}

dependencies {
    implementation(libs.androidx.navigation.compose)
}
