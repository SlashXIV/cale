plugins {
    id("cale.android.library")
    id("cale.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.gabrielifrim.cale.core.shizuku"

    buildFeatures {
        aidl = true
    }
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
