plugins {
    id("com.android.application")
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

    buildTypes {
        release {
            isMinifyEnabled = false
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
