import org.jetbrains.kotlin.gradle.dsl.JvmTarget

object Config {
    const val versionName = "1.2.2"
    const val migrationCode = 13

    const val minSdk = 26
    const val compileSdk = 36
    const val targetSdk = 36

    val androidJvmTarget = JvmTarget.JVM_17
}
