plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.biliss.core.offline"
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
    api(libs.media3.exoplayer)
    api(project(":core:player"))
    api(libs.media3.datasource)
    implementation(libs.media3.database)
    implementation(libs.androidx.core)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
}
