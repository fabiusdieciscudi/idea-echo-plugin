/*
 * © Copyright 2026-present by Fabius Dieciscudi. Licensed under the MIT License, see LICENSE.
 *
 */

import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    // Must be >= the Kotlin used to build everything we compile against: the 2026.3 platform ships Kotlin 2.4.21-RC
    // (stdlib and metadata). A compiler reads its own metadata version or older, never newer, so 2.4.21 is the floor.
    // Not 2.5: the stdlib at run time is the platform's (see gradle.properties), which has no 2.5 API.
    kotlin("jvm") version "2.4.21"
    // 2.20.x is the first line that knows the 2026.3 platform (e.g. its Code Provenance plugin in tests).
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "name.fabius10scudi.ideaecho"
// The single source of truth for the version is gradle.properties, so a release is one line to change there.
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

// Path to an already-installed IDE, used instead of downloading the platform. Keep it out of the repository: set it
// in ~/.gradle/gradle.properties as
//     localIdePath=/Applications/IntelliJ IDEA.app
// When unset (CI, fresh checkout) the build falls back to the remote artifact.
val localIdePath: String? = providers.gradleProperty("localIdePath").orNull

dependencies {
    implementation("com.github.rholder:snowball-stemmer:1.3.0.581.1")
    // SnakeYAML ships with the IntelliJ platform: compile against it, do not bundle it.
    compileOnly("org.yaml:snakeyaml:2.2")

    intellijPlatform {
        if (localIdePath != null) {
            local(localIdePath)
        } else {
            // From 2025.3 IDEA ships as a unified distribution: there is no separate `ideaIC` artifact any more,
            // so the `intellijIdea()` helper is used for both editions. This plugin declares no ultimate-only
            // module dependency, so it still loads in Community.
            intellijIdea("2026.3.2")
        }

        // From 2026.2 JCEF (JBCefBrowser, used by the thesaurus pane) is no longer in the core platform but in the
        // bundled "Web Browser (JCEF)" plugin, whose id is com.intellij.modules.jcef: without this its classes are not
        // on the compile classpath. plugin.xml declares the same dependency for run time.
        bundledPlugin("com.intellij.modules.jcef")

        // Puts the platform, and the Kotlin stdlib it bundles, on the test classpath. Without it the unit tests have
        // no runtime.
        testFramework(TestFrameworkType.Platform)
    }

    testImplementation("junit:junit:4.13.2")
}

// The IntelliJ Platform requires JDK 25 from 2026.2 onwards: its classes are Java 25 bytecode.
kotlin {
    jvmToolchain(25)
}

intellijPlatform {
    pluginConfiguration {
        // plugin.xml carries neither <id> nor <name>, so they are declared here.
        id = "name.fabius10scudi.ideaecho"
        name = "Idea Echo"

        ideaVersion {
            sinceBuild = "263"
            // No upper bound: the plugin keeps working across IDE updates.
            untilBuild = provider { null }
        }
    }
}

tasks {
    // Nothing to index yet, and it is slow.
    buildSearchableOptions {
        enabled = false
    }

    test {
        useJUnit()
    }
}
