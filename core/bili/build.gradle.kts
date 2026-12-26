plugins {
    alias(libs.plugins.android.library)
}

// 移动端授权签名可选走自建后端；未配置时使用本地签名。
val signerEndpoint = providers.gradleProperty("BILI_APP_SIGNER_ENDPOINT")
    .orElse(providers.environmentVariable("BILI_APP_SIGNER_ENDPOINT"))
    .orElse("")

android {
    namespace = "com.biliss.core.bili"
    compileSdk = 37
    defaultConfig {
        minSdk = 23
        buildConfigField("String", "BILI_APP_SIGNER_ENDPOINT", "\"${signerEndpoint.get()}\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
    api(libs.okhttp)
    api(libs.coroutines.android)
    implementation(libs.androidx.core)
    implementation(libs.androidx.webkit)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
}
