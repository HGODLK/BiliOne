plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
}

subprojects {
    tasks.withType<Test>().configureEach {
        maxParallelForks = 3
        maxHeapSize = "768m"
    }
}
