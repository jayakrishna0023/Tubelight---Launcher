import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.nimbus.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nimbus.launcher"
        // Realme Narzo 50 Pro 5G ships with Android 12 (API 31), upgradable to Android 13.
        minSdk = 31
        targetSdk = 35
        versionCode = 30
        versionName = "3.0.0"
    }

    // "standard": installable from WhatsApp / Files (no accessibility service, which Google Play Protect's
    // India fraud-protection blocks for internet-sideloaded apps). "full": adds the accessibility service
    // for double-tap lock / screenshot / recents; install it over USB with adb. Same package + key, so the
    // full edition updates the standard one in place and keeps the layout.
    flavorDimensions += "edition"
    productFlavors {
        create("standard") {
            dimension = "edition"
            isDefault = true
            buildConfigField("boolean", "GESTURES", "false")
        }
        create("full") {
            dimension = "edition"
            versionNameSuffix = "-full"
            buildConfigField("boolean", "GESTURES", "true")
        }
    }

    signingConfigs {
        create("release") {
            // Private signing details live in keystore.properties (never committed). Without it, release builds use the debug key.
            val props = Properties()
            val f = rootProject.file("keystore.properties")
            if (f.exists()) {
                f.inputStream().use { props.load(it) }
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            } else {
                storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
                storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
            // ./gradlew assembleStandardDebug -PsideBySide installs next to an existing Tubelight (for testing)
            if (project.hasProperty("sideBySide")) applicationIdSuffix = ".preview"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions { unitTests.isReturnDefaultValues = true }

    packaging {
        resources.excludes += "/META-INF/*"
    }
}

dependencies {
    // Tests only: nothing here ends up in the app
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
