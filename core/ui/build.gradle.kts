plugins {
    id("cale.android.library")
    id("cale.android.compose")
}

android {
    namespace = "com.gabrielifrim.cale.core.ui"
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
