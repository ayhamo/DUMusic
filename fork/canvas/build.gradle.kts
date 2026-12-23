import com.android.build.gradle.internal.tasks.CompileArtProfileTask

// Fork: loops cut from a song's own music video, which source a song's canvas comes from, and its best part.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    android {
        namespace = "com.maxrave.fork.canvas"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }
    jvm()
    // As in :composeApp. iOS gets the rules only; nothing there cuts loops.
    if (providers.gradleProperty("enableIos").map(String::toBoolean).getOrElse(false)) {
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        // Android and the PC run the same search; only reading pictures differs.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(projects.common)
                api(projects.domain)
                implementation(projects.ktorExt)
                implementation(libs.okhttp3.okhttp)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        jvmMain.get().dependsOn(jvmSharedMain)

        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

tasks.withType<CompileArtProfileTask> {
    enabled = false
}

// The check against YouTube only runs when asked for: -PliveCanvas
tasks.withType<Test> {
    val live = providers.gradleProperty("liveCanvas").isPresent
    systemProperty("liveCanvas", live)
    outputs.upToDateWhen { !live }
    testLogging.showStandardStreams = true
}
