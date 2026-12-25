import com.android.build.gradle.internal.tasks.CompileArtProfileTask
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    android {
        namespace = "org.simpmusic.fork.addons"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }
    jvm()
    applyDefaultHierarchyTemplate()

    sourceSets {
        // Android and the PC are both JVM and share every line. No iOS target: addons aren't offered there.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.kotlin.stdlib)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.coroutines.android.get().let { "org.jetbrains.kotlinx:kotlinx-coroutines-core:${it.version}" })
                api(libs.okhttp3.okhttp)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        jvmMain.get().dependsOn(jvmSharedMain)
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.junit)
        }
    }
}

tasks.withType<CompileArtProfileTask> { enabled = false }

tasks.withType<Test> {
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        // The "RULEBOOK <list> <passed>/<all>" lines.
        showStandardStreams = true
    }
    // -PrulebookSpec=<folder>: the rulebook; its tests are skipped without it.
    providers.gradleProperty("rulebookSpec").orNull?.let {
        environment("RULEBOOK_SPEC", it)
        // Else Gradle knows only the folder's name, and takes an old result after a rule changed.
        inputs.dir(it).withPropertyName("rulebook").withPathSensitivity(PathSensitivity.RELATIVE)
    }
}
