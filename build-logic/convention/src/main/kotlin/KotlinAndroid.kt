import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project

/**
 * Configuration Android commune à tous les modules.
 * AGP 9 compile lui-même le Kotlin (built-in Kotlin) : aucun plugin
 * org.jetbrains.kotlin.android n'est appliqué.
 */
internal fun Project.configureKotlinAndroid(commonExtension: CommonExtension) {
    commonExtension.apply {
        compileSdk = libs.versionInt("compileSdk")

        defaultConfig.apply {
            minSdk = libs.versionInt("minSdk")
        }

        compileOptions.apply {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
}
