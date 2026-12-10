plugins {
    id("cale.android.library")
    id("cale.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.gabrielifrim.cale.core.data"
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
