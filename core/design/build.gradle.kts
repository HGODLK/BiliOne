plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.biliss.core.design"
    compileSdk = 37
    defaultConfig { minSdk = 23 }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:motion"))
    api(project(":core:settings"))
    api(libs.coil.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    // 等级图标是矢量图。
    implementation(libs.coil.svg)
    api(libs.compose.material3)
    api(libs.compose.icons)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.coroutines.test)
}
