import org.jetbrains.compose.compose

plugins {
    id(libs.plugins.android.library.get().pluginId)
    id(libs.plugins.kotlin.android.get().pluginId)
    id(libs.plugins.kotlin.compose.get().pluginId)
    id(libs.plugins.compose.get().pluginId)
    id(libs.plugins.ksp.get().pluginId)
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "kotlin.RequiresOptIn",
            "kotlin.time.ExperimentalTime",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "androidx.compose.animation.ExperimentalAnimationApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.ui.ExperimentalComposeUiApi",
        )
    }
}

dependencies {
    implementation(libs.coroutines.core)
    implementation(libs.imageloader.core)
    implementation(libs.imageloader.moko)
    implementation(libs.voyager.core)
    implementation(libs.voyager.navigation)
    implementation(libs.voyager.transitions)
    implementation(libs.voyager.screenmodel)
    implementation(libs.dateTime)
    implementation(libs.immutableCollections)
    implementation(libs.aboutLibraries.core)
    implementation(libs.aboutLibraries.ui)

    implementation(projects.core)
    implementation(projects.i18n)
    implementation(projects.domain)
    implementation(projects.uiCore)
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.material3)
    implementation(compose.animationGraphics)
    implementation(compose("org.jetbrains.compose.ui:ui-util"))
    implementation(compose.materialIconsExtended)

    implementation(libs.androidx.core)
    implementation(libs.androidx.appCompat)
    implementation(libs.androidx.activity.compose)

    ksp(libs.kotlinInject.compiler)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.serialization.json.core)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4)
}

android {
    namespace = "dev.bunko.presentation"
    sourceSets.getByName("test").resources.srcDir("../ui-core/src/test/resources")
    testOptions.unitTests.isIncludeAndroidResources = true
    appBuildConfig()
}
