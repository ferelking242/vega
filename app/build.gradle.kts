import java.io.FileInputStream
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val hasKeystore = keystorePropsFile.exists()
val keystoreProps = Properties().apply {
    if (hasKeystore) FileInputStream(keystorePropsFile).use { load(it) }
}

android {
    namespace = "app.vega.browser"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.vega.browser"
        minSdk = 23
        targetSdk = 34
        // A new applicationId: Vega installs beside mrowser, with its own data and settings.
        versionCode = 1
        versionName = "1.0.0"
        // The TV boxes this ships to are 32-bit ARM. There is no native code today; the
        // filter keeps a future dependency from turning the APK into a 64-bit one.
        // `-Pvega.tvArmv7`: one 32-bit ARM APK for the TV box. `-Pmrowser.tvArmv7` is the
        // same switch under its old name, kept so an existing script keeps working.
        if (project.hasProperty("vega.tvArmv7") || project.hasProperty("mrowser.tvArmv7")) {
            ndk { abiFilters += listOf("armeabi-v7a") }
        }
    }

    signingConfigs {
        if (hasKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasKeystore) signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
