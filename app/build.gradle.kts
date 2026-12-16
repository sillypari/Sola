plugins {
    id("com.android.application")
}

android {
    namespace = "dev.sola"
    compileSdk = 36
    buildToolsVersion = "34.0.0"

    defaultConfig {
        applicationId = "dev.sola"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "1.0.6"
    }

    signingConfigs {
        create("release") {
            val keystoreFile = rootProject.file("keystore/sola-release.jks")
            if (!keystoreFile.exists()) {
                throw GradleException("Missing release keystore at ${keystoreFile.absolutePath}")
            }
            storeFile = keystoreFile
            storePassword = "sola2026release"
            keyAlias = "sola"
            keyPassword = "sola2026release"
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    flavorDimensions += "target"
    productFlavors {
        create("standard") {
            dimension = "target"
            targetSdk = 34
        }
        create("android10") {
            dimension = "target"
            minSdk = 26
            targetSdk = 29
            versionNameSuffix = "-android10"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/INDEX.LIST",
                "META-INF/*.kotlin_module",
                "META-INF/versions/**",
                "DebugProbesKt.bin",
                "org/bouncycastle/pqc/**"
            )
        }
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation("com.flyfishxu:kadb:2.1.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")
    testImplementation("junit:junit:4.13.2")
}
