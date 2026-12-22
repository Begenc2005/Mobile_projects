plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "tm.perde.core.midi"
}

dependencies {
    testImplementation(libs.junit)
}
