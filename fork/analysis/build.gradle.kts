plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// Song analysis for the Automix planner. Android uses the JVM variant, so there is no Android target.
// ONNX Runtime has the same classes on both, in two artifacts: the app that uses this module brings its own.
kotlin {
    jvmToolchain(21)
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(projects.forkAutomix)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.android.get()}")
        }
        jvmMain.dependencies {
            compileOnly(libs.onnxruntime.jvm)
            compileOnly(projects.domain) // the app has it; only its plain Kotlin is used here
            api(projects.forkAddons)
            implementation(libs.okhttp3.okhttp)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.onnxruntime.jvm)
            implementation(projects.domain)
        }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    testLogging.showStandardStreams = true
    // The folder with the two model files; the tests that need them are skipped without it.
    providers.gradleProperty("analysisModels").orNull?.let { environment("ANALYSIS_MODELS", it) }
    providers.gradleProperty("rulebookSpec").orNull?.let { environment("RULEBOOK_SPEC", it) }
}
