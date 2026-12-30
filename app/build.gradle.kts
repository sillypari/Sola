/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:8CFF73265A | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

import java.io.File
import java.util.Locale

plugins {
    id("com.android.application")
}

// Load local .env key/value pairs without requiring a Gradle plugin.
// Precedence: environment variable > Gradle property (-P) > root .env file.
val localEnv: Map<String, String> = run {
    val envFile = rootProject.file(".env")
    if (!envFile.exists()) return@run emptyMap()
    buildMap {
        envFile.forEachLine(Charsets.UTF_8) { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            val eq = line.indexOf('=')
            if (eq <= 0) return@forEachLine
            val key = line.substring(0, eq).trim()
            var value = line.substring(eq + 1).trim()
            if (value.length >= 2 &&
                ((value.startsWith("\"") && value.endsWith("\"")) ||
                    (value.startsWith("'") && value.endsWith("'")))
            ) {
                value = value.substring(1, value.length - 1)
            }
            if (key.isNotEmpty()) put(key, value)
        }
    }
}

fun secretOrNull(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }
        ?: localEnv[name]?.takeIf { it.isNotBlank() }

fun buildConfigLiteral(value: String?): String =
    "\"" + (value ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""

fun buildConfigEncoded(value: String?, key: Int): String {
    val bytes = (value ?: "").toByteArray(Charsets.UTF_8)
    val hex = buildString(bytes.size * 2) {
        bytes.forEachIndexed { idx, b ->
            val masked = (b.toInt() and 0xFF) xor ((key + idx * 17) and 0xFF)
            append(String.format(Locale.ROOT, "%02x", masked))
        }
    }
    return "\"$hex\""
}

val releaseRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true)
}

android {
    namespace = "dev.sola"
    compileSdk = 36
    buildToolsVersion = "34.0.0"

    defaultConfig {
        applicationId = "dev.sola"
        minSdk = 26
        targetSdk = 34
        versionCode = 8
        versionName = "1.0.7"
        buildConfigField("String", "OLA_MAPS_OEM_STAGE_TOKEN", buildConfigEncoded(secretOrNull("OLA_MAPS_OEM_STAGE_TOKEN"), 0x5A))
        buildConfigField("String", "OLA_MAPS_AUTH_KEY", buildConfigEncoded(secretOrNull("OLA_MAPS_AUTH_KEY"), 0x3C))
        buildConfigField("String", "OLA_MAPS_BASIC_AUTH", buildConfigEncoded(secretOrNull("OLA_MAPS_BASIC_AUTH"), 0x71))
        buildConfigField("String", "OLA_LOGIN_AUTH_URL", buildConfigEncoded(secretOrNull("OLA_LOGIN_AUTH_URL"), 0x43))
        buildConfigField("String", "OLA_LOGIN_DATA_URL", buildConfigEncoded(secretOrNull("OLA_LOGIN_DATA_URL"), 0x29))
        buildConfigField("String", "OLA_LOGIN_API_KEY", buildConfigEncoded(secretOrNull("OLA_LOGIN_API_KEY"), 0x67))
    }

    // SOLA-PROV:8CFF73265A | Sola proprietary code; reuse requires written permission (see LICENSE).
    signingConfigs {
        create("release") {
            val keystorePath = secretOrNull("SOLA_KEYSTORE_PATH")
            val storePass = secretOrNull("SOLA_KEYSTORE_PASSWORD")
            val alias = secretOrNull("SOLA_KEY_ALIAS")
            val keyPass = secretOrNull("SOLA_KEY_PASSWORD")
            val keystoreFile = keystorePath?.let { path ->
                val raw = File(path)
                if (raw.isAbsolute) raw else rootProject.file(path)
            }

            if (keystoreFile != null && keystoreFile.exists() &&
                storePass != null && alias != null && keyPass != null
            ) {
                storeFile = keystoreFile
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
                enableV1Signing = true
                enableV2Signing = true
            } else if (releaseRequested) {
                val missing = buildList {
                    if (keystorePath == null) add("SOLA_KEYSTORE_PATH")
                    else if (keystoreFile == null || !keystoreFile.exists()) {
                        add("keystore file not found at ${keystoreFile?.absolutePath}")
                    }
                    if (storePass == null) add("SOLA_KEYSTORE_PASSWORD")
                    if (alias == null) add("SOLA_KEY_ALIAS")
                    if (keyPass == null) add("SOLA_KEY_PASSWORD")
                }
                throw GradleException(
                    "Missing release signing config (${missing.joinToString(", ")}). " +
                        "Check environment variables or root .env (see .env.example)."
                )
            }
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

    val experimentalEnabled = !project.hasProperty("noExperimental")
    val experimentalAppJava = rootProject.file("../SolaGod/app/src/main/java")
    val experimentalAppRes = rootProject.file("../SolaGod/app/src/main/res")
    if (experimentalEnabled && (experimentalAppJava.isDirectory || experimentalAppRes.isDirectory)) {
        sourceSets {
            getByName("main") {
                if (experimentalAppJava.isDirectory) java.srcDir(experimentalAppJava)
                if (experimentalAppRes.isDirectory) res.srcDir(experimentalAppRes)
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }

    buildTypes {
        getByName("debug") {
            // Uses the default Android debug keystore so contributors can build
            // and test without release signing credentials.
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
