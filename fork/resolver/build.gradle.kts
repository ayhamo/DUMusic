import com.android.build.gradle.internal.tasks.CompileArtProfileTask

// Fork: YouTube streams through InnerTubeX, asked before SimpMusic's own extractors. Android and JVM only.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    android {
        namespace = "com.maxrave.fork.resolver"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(projects.domain)
            implementation(projects.common)
            implementation(projects.ktorExt)
            implementation(libs.okio)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            // The commit Metrolist 14.2.1 ships; there is no release after v0.14.0.
            implementation("com.github.MetrolistGroup.innertubex:innertubex:c49be6d7f7e00763bbe2879e0e16c0ef01ab3b2e")
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(projects.kotlinYtmusicScraper) // the live check asks through YouTube.player, as the app does
            runtimeOnly(libs.org.json) // PipePipe needs it; the desktop app adds it too
        }
    }
}

tasks.withType<CompileArtProfileTask> {
    enabled = false
}

// The live check only runs when asked for: -PliveStreams
tasks.withType<Test> {
    val live = providers.gradleProperty("liveStreams").isPresent
    systemProperty("liveStreams", live)
    outputs.upToDateWhen { !live }
    testLogging.showStandardStreams = true
}
