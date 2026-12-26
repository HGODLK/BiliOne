plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.biliss.core.player"
    compileSdk = 37
    defaultConfig { minSdk = 23 }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
    api(project(":core:bili"))
    api(project(":core:settings"))
    api(libs.media3.exoplayer)
    implementation(libs.media3.dash)
    implementation(libs.media3.hls)
    api(libs.media3.datasource)
    implementation(libs.media3.database)
    api(libs.media3.session)
    implementation(libs.androidx.core)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
}
