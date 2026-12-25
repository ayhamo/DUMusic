plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// Pure Kotlin: the planner and the mixer. Android uses the JVM variant, so there is no Android target.
kotlin {
    jvmToolchain(21)
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.android.get()}")
        }
        jvmTest.dependencies {
            implementation(kotlin("test-junit"))
        }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "3g"
    testLogging.showStandardStreams = true
    // The planner's rulebook (the extension's spec/ folder); its tests are skipped without it.
    providers.gradleProperty("rulebookSpec").orNull?.let {
        environment("RULEBOOK_SPEC", it)
        // Else Gradle knows only the folder's name, and takes an old result after a rule changed.
        inputs.dir(it).withPropertyName("rulebook").withPathSensitivity(PathSensitivity.RELATIVE)
    }
}
