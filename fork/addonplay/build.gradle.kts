import com.android.build.gradle.internal.tasks.CompileArtProfileTask
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "org.simpmusic.fork.addonplay"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }
    jvm()

    sourceSets {
        // The phone's and the PC's player use the same rules; each brings its own way to swap a source.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                api(projects.forkAddons)
                api(projects.domain)
                implementation(projects.common)
                implementation(projects.ktorExt)
                // The cipher its accounts are kept with.
                implementation(projects.forkSources)
                implementation(libs.kotlinx.serialization.json)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:${libs.versions.coroutines.android.get()}")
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
    testLogging.exceptionFormat = TestExceptionFormat.FULL
}
