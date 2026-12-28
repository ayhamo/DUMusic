plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "org.simpmusic.fork.sources"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }

    jvm()

    sourceSets {
        // Android and the PC run the same code; only MediaStore, the folder watcher and the ciphers differ.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                api(projects.forkSubsonic)
                api(libs.okhttp3.okhttp)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.smbj)
                // Without jellyfin-core, which adds only server discovery and a second way to build the client.
                implementation(libs.jellyfin.api)
                implementation(libs.jellyfin.api.okhttp)
                implementation(libs.jellyfin.model)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        jvmMain.get().dependsOn(jvmSharedMain)

        jvmMain.dependencies {
            implementation(libs.jna.platform)
        }

        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.junit)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}

tasks.withType<Test> {
    // -PrulebookSpec=<folder>: the rulebook; its tests are skipped without it.
    providers.gradleProperty("rulebookSpec").orNull?.let {
        environment("RULEBOOK_SPEC", it)
        // Else Gradle knows only the folder's name, and takes an old result after a rule changed.
        inputs.dir(it).withPropertyName("rulebook").withPathSensitivity(PathSensitivity.RELATIVE)
    }
}
