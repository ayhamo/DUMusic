import com.android.build.gradle.internal.tasks.CompileArtProfileTask

// Fork: joins :fork-spotify to SimpMusic: its sign-ins, database, YouTube client and background work.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "org.simpmusic.fork.spotifyapp"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }
    jvm()
    // As in :composeApp. iOS gets what the screens need to compile; nothing there reads Spotify.
    if (providers.gradleProperty("enableIos").map(String::toBoolean).getOrElse(false)) {
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.domain)
            implementation(libs.kotlinx.serialization.json)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
        }
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(projects.common)
                implementation(projects.data)
                implementation(projects.forkSpotify)
                implementation(projects.kotlinYtmusicScraper)
                implementation(projects.ktorExt)
                implementation(projects.spotify)
                implementation(libs.androidx.sqlite.bundled)
                implementation(libs.room.runtime)
                implementation(libs.ktor.client.okhttp)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        jvmMain.get().dependsOn(jvmSharedMain)

        androidMain.dependencies {
            implementation(libs.work.runtime.ktx)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

tasks.withType<CompileArtProfileTask> {
    enabled = false
}
