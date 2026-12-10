plugins {
    id("cale.android.library")
    id("cale.android.hilt")
}

android {
    namespace = "com.gabrielifrim.cale.core.data"
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
