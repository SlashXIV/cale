plugins {
    id("cale.android.library")
    id("cale.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.gabrielifrim.cale.core.fs"
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.commons.compress)
    implementation(libs.tukaani.xz)
    implementation(libs.junrar)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
