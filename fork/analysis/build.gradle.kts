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
            compileOnly(libs.jna) // the PC app has it, Android doesn't need it
            compileOnly(projects.domain) // the app has it; only its plain Kotlin is used here
            api(projects.forkAddons)
            implementation(libs.okhttp3.okhttp)
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.onnxruntime.jvm)
            implementation(libs.jna)
            implementation(projects.domain)
        }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    testLogging.showStandardStreams = true
    providers.gradleProperty("rulebookSpec").orNull?.let {
        environment("RULEBOOK_SPEC", it)
        // Else Gradle knows only the folder's name, and takes an old result after a rule changed.
        inputs.dir(it).withPropertyName("rulebook").withPathSensitivity(PathSensitivity.RELATIVE)
    }
}
