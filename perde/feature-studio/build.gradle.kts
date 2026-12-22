plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.serialization)
}

android {
    namespace = "tm.perde.feature.studio"
}

dependencies {
    implementation(libs.androidx.navigation.compose)
}
