plugins {
    id("com.android.application")
}

val releaseKeystorePath = System.getenv("TABQP_KEYSTORE_PATH")
val releaseStorePassword = System.getenv("TABQP_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("TABQP_KEY_ALIAS")
val releaseKeyPassword = System.getenv("TABQP_KEY_PASSWORD")

val signingValues = listOf(
    releaseKeystorePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
)
val signingRequested = signingValues.any { !it.isNullOrBlank() }
require(!signingRequested || signingValues.all { !it.isNullOrBlank() }) {
    "Stable release signing requires an existing TABQP_KEYSTORE_PATH and all TABQP_KEY_* environment variables."
}

android {
    namespace = "io.github.hyeokyoo.tabqp"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.hyeokyoo.tabqp"
        minSdk = 34
        targetSdk = 36
        versionCode = 19
        versionName = "0.5.2-s10e"
    }

    signingConfigs {
        create("release") {
            if (signingRequested) {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (signingRequested) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
    implementation("com.google.android.material:material:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
