/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:A6FCED4B4E | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

val experimentalEnabled = !project.hasProperty("noExperimental")
val experimentalCoreMain = rootProject.file("../SolaGod/core/src/main/java")
val experimentalCoreTest = rootProject.file("../SolaGod/core/src/test/java")
if (experimentalEnabled && experimentalCoreMain.isDirectory) {
    sourceSets {
        getByName("main") {
            java.srcDir(experimentalCoreMain)
        }
        if (experimentalCoreTest.isDirectory) {
            getByName("test") {
                java.srcDir(experimentalCoreTest)
            }
        }
    }
}

dependencies {
    // SOLA-PROV:A6FCED4B4E | Sola proprietary code; reuse requires written permission (see LICENSE).
    implementation("io.grpc:grpc-okhttp:1.68.1")
    implementation("io.grpc:grpc-stub:1.68.1")
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
