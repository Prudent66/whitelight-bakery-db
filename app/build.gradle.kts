plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val supabaseUrl = System.getenv("SUPABASE_URL").orEmpty()
val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY").orEmpty()

// GitHub Actions supplies a monotonically increasing run number. Local builds
// keep a deterministic fallback so the APK remains installable over CI builds.
val ciBuildNumber = providers.environmentVariable("GITHUB_RUN_NUMBER")
    .orNull
    ?.toIntOrNull()
    ?.coerceAtLeast(1)
    ?: 1

android {
    namespace = "com.whitelight.bakery"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.whitelight.bakery"
        minSdk = 23
        targetSdk = 34
        // Offset keeps CI builds above the old 0.1.0 (versionCode 1) baseline.
        versionCode = 100_000 + ciBuildNumber
        versionName = "1.0.$ciBuildNumber"

        // Values are injected from the shell environment (see .env.example and README.md).
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
    }

    signingConfigs {
        // A committed debug keystore keeps CI APK signatures stable, which is
        // required for installing a newer build directly over an older one.
        create("ciDebug") {
            storeFile = file("whitelight-debug.keystore")
            storePassword = "whitelight"
            keyAlias = "whitelight"
            keyPassword = "whitelight"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("ciDebug")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Shared models / Supabase REST repository (no keys in source).
    implementation(project(":shared"))
    implementation("io.ktor:ktor-client-core:2.3.12")
    implementation("io.ktor:ktor-client-okhttp:2.3.12")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
