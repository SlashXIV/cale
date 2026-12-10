plugins {
    id("cale.android.library")
    id("cale.android.compose")
    id("cale.android.hilt")
}

android {
    namespace = "com.gabrielifrim.cale.feature.browser"
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.fs)
    implementation(projects.core.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
}
