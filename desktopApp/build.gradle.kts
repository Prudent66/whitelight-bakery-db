import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Monotonic CI build number. The stable upgradeUuid below lets Windows install
// the new EXE directly over the previous version.
val ciBuildNumber = providers.environmentVariable("GITHUB_RUN_NUMBER")
    .orNull
    ?.toIntOrNull()
    ?.coerceAtLeast(1)
    ?: 1

// Values are injected by CI from the SUPABASE_URL / SUPABASE_ANON_KEY secrets.
// The generated source lives only in build/, so no credentials are ever committed.
val generatedConfigDir = layout.buildDirectory.dir("generated/source/whitelight/main/kotlin")

fun escapeKotlinString(value: String): String = buildString {
    append('"')
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '$' -> append("\\$")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
    append('"')
}

val generateDesktopConfig by tasks.registering {
    val url = providers.environmentVariable("SUPABASE_URL")
        .orElse(providers.gradleProperty("SUPABASE_URL"))
        .orElse("")
    val key = providers.environmentVariable("SUPABASE_ANON_KEY")
        .orElse(providers.gradleProperty("SUPABASE_ANON_KEY"))
        .orElse("")

    inputs.property("supabaseUrl", url)
    inputs.property("supabaseAnonKey", key)
    outputs.dir(generatedConfigDir)

    doLast {
        val file = generatedConfigDir.get().file("com/whitelight/bakery/desktop/BuildTimeConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            // Generated at build time from SUPABASE_URL / SUPABASE_ANON_KEY. Do not edit.
            package com.whitelight.bakery.desktop

            internal object BuildTimeConfig {
                const val SUPABASE_URL: String = ${escapeKotlinString(url.get())}
                const val SUPABASE_ANON_KEY: String = ${escapeKotlinString(key.get())}
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }
}

kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir(generatedConfigDir)
    }
}

tasks.withType<KotlinCompile>().configureEach {
    dependsOn(generateDesktopConfig)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    // Shared models / Supabase REST repository (config is resolved by DesktopAppContainer).
    implementation(project(":shared"))
    implementation(compose.materialIconsExtended)
    implementation("io.ktor:ktor-client-core:2.3.12")
    implementation("io.ktor:ktor-client-cio:2.3.12")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
}

compose.desktop {
    application {
        mainClass = "com.whitelight.bakery.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe) // Windows installer
            packageName = "WhitelightBakery"
            packageVersion = "1.0.$ciBuildNumber"
            vendor = "Whitelight Bakery"
            description = "Owner-only desktop dashboard for Whitelight Bakery"

            windows {
                menu = true
                shortcut = true
                upgradeUuid = "6E7F4B2A-1C93-4D52-9A6B-0F8D3B1E7C24"
                iconFile.set(project.file("icons/icon.ico"))
            }
        }
    }
}
