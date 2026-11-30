import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    // Shared models / Supabase REST repository (config read from the environment).
    implementation(project(":shared"))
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
            packageVersion = "0.1.0"
            vendor = "Whitelight Bakery"
            description = "Owner-only desktop dashboard for Whitelight Bakery"

            windows {
                menu = true
                shortcut = true
                upgradeUuid = "6E7F4B2A-1C93-4D52-9A6B-0F8D3B1E7C24"
                iconFile.set(project.file("icons/whitelight-bakery.ico"))
            }
        }
    }
}
