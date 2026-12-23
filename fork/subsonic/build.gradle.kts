plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "org.simpmusic.fork.subsonic"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }

    jvm()

    sourceSets {
        // Android and the PC run the same code; it uses java.net, java.security and java.time.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                api(libs.ktor.client.core)
                api(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.okhttp)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        jvmMain.get().dependsOn(jvmSharedMain)

        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
