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
        versionCode = 31
        versionName = "3.1.0"
    }

    // Editions can update one another when signed with the same key. Each
    // service must also be individually enabled by the user in Android.
    flavorDimensions += "edition"
    productFlavors {
        create("standard") {
            dimension = "edition"
            isDefault = true
            buildConfigField("boolean", "NOTIFICATIONS", "false")
            buildConfigField("boolean", "GESTURES", "false")
        }
        create("notch") {
            dimension = "edition"
            buildConfigField("boolean", "NOTIFICATIONS", "true")
            versionNameSuffix = "-notch"
            buildConfigField("boolean", "GESTURES", "false")
        }
        create("full") {
            dimension = "edition"
            buildConfigField("boolean", "NOTIFICATIONS", "true")
            versionNameSuffix = "-full"
            buildConfigField("boolean", "GESTURES", "true")
        }
    }

    signingConfigs {
        // The preview never needs the production signing key. Build hosts can
        // supply the path of their existing Android debug keystore explicitly.
        getByName("debug") {
            providers.gradleProperty("previewDebugKey").orNull?.let { storeFile = file(it) }
        }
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
        // An installable side-by-side preview, with debugging disabled even on test devices.
        create("preview") {
            applicationIdSuffix = ".preview"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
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
