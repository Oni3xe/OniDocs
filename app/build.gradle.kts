import java.util.Properties

// Release signing: keystore.properties (untracked) or ONI_KEYSTORE_* env vars. Without either,
// the release build is simply left unsigned, so CI and contributors still build.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? = keystoreProps.getProperty(prop) ?: System.getenv(env)

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.oni3xe.cybrfiles"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.oni3xe.onidocs"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        // Compose brings libandroidx.graphics.path.so; ship only the greenlit device ABI.
        ndk { abiFilters += "arm64-v8a" }
        // The launcher is still signed with the box debug key and ChromeKit has no release pin yet, so release
        // builds must trust that key or theme/wallpaper sync fails closed. Set false once the launcher has a pinned release key.
        buildConfigField("boolean", "TRUST_BOX_SIGNED_LAUNCHER", "true")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        val storePath = signingValue("storeFile", "ONI_KEYSTORE_FILE")
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("storePassword", "ONI_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "ONI_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "ONI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("cybrfiles.screenshotDir", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
        }
    }

    lint {
        // MANAGE_EXTERNAL_STORAGE is the point of a file manager; Play policy review is an owner decision.
        disable += "ScopedStorage"
    }
}

dependencies {
    implementation(project(":chromekit"))
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.16")
}
