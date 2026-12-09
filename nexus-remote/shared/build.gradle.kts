plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// TURN opsional: isi lewat gradle property (nexusTurnUrl, ...) atau env var NEXUS_TURN_*.
fun turnValue(property: String, env: String): String =
    (providers.gradleProperty(property).orNull ?: System.getenv(env) ?: "")
        .replace("\"", "")
        .replace("\\", "")

android {
    namespace = "id.nexus.shared"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        buildConfigField("String", "TURN_URL", "\"${turnValue("nexusTurnUrl", "NEXUS_TURN_URL")}\"")
        buildConfigField("String", "TURN_USER", "\"${turnValue("nexusTurnUser", "NEXUS_TURN_USER")}\"")
        buildConfigField("String", "TURN_PASS", "\"${turnValue("nexusTurnPass", "NEXUS_TURN_PASS")}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.webrtc.android)
    implementation(libs.zxing.core)
    implementation(libs.mlkit.code.scanner)
}
