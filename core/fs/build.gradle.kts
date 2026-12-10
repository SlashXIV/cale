plugins {
    id("cale.android.library")
    id("cale.android.hilt")
}

android {
    namespace = "com.gabrielifrim.cale.core.fs"
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
