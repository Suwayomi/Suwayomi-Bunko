import com.android.build.api.dsl.LibraryExtension

fun LibraryExtension.appBuildConfig() {
    buildFeatures.buildConfig = true
    defaultConfig {
        buildConfigField("String", "VERSION", "\"${Config.versionName}\"")
        buildConfigField("int", "MIGRATION_CODE", Config.migrationCode.toString())
    }
}
