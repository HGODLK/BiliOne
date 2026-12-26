import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.biliss.app"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.shuyunr.bilione"
        minSdk = 23
        // 目标 API 37 不再支持大屏方向兼容开关，平板全屏需要系统转屏。
        targetSdk = 36
        versionCode = 13
        versionName = "0.7.0"
    }
    buildFeatures { compose = true; buildConfig = true }
    signingConfigs {
        create("release") {
            val config = rootProject.file(providers.environmentVariable("BILIONE_SIGNING_PROPERTIES")
                .orElse("keystore.properties").get())
            val keys = Properties()
            if (config.isFile) config.inputStream().use { keys.load(it) }
            // 未配置时也走正式签名校验，绝不回退到调试密钥。
            storeFile = config.parentFile.resolve(keys.getProperty("storeFile", "keystore/bilione.jks"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) {
    it.applicationId.set("io.github.shuyunr.biliss")
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(project(":feature:home"))
    implementation(project(":feature:account"))
    implementation(project(":feature:dynamic"))
    implementation(project(":feature:live"))
    implementation(project(":feature:bangumi"))
    implementation(project(":feature:settings"))
    implementation(project(":core:offline"))
    implementation(project(":feature:offline"))
    implementation(project(":feature:article"))
    implementation(project(":feature:library"))
    implementation(project(":feature:space"))
    implementation(project(":feature:search"))
    implementation(project(":feature:video"))
    implementation(project(":feature:controller"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.coil.gif)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.coroutines.test)
}
