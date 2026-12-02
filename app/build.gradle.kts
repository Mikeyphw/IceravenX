plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "io.github.mikeyphw.iceravenx"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "io.github.mikeyphw.iceravenx"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.10.0"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.merges += "META-INF/xposed/*"
    buildTypes { release { isMinifyEnabled = false } }
    lint { abortOnError = true; checkReleaseBuilds = false }
}
dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    implementation("org.luckypray:dexkit:2.3.1")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.foundation:foundation:1.13.0")
    implementation("androidx.compose.ui:ui:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
