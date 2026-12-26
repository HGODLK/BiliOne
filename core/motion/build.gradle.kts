plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.biliss.core.motion"
    compileSdk = 37
    defaultConfig { minSdk = 23 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// 动效模块不依赖任何业务模块，业务概念（视频、番剧、歌单）不得进入这里。
dependencies {
    implementation(libs.androidx.core)
    implementation(libs.lifecycle.runtime.compose)
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.animation)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
