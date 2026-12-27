plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    // Nom provisoire : voir PLAN.md.
    namespace = "org.moflo.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.moflo.app"
        // Android 7 : les vieux téléphones font partie du public.
        minSdk = 24
        targetSdk = 36
        // Version fixée par la release (-PversionName=1.2.3 -PversionCode=10203).
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "0.0.1"
    }

    // Signature de release : clé fournie par l'environnement, jamais versionnée.
    val keystore = System.getenv("MOFLO_KEYSTORE")
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("MOFLO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MOFLO_KEY_ALIAS")
                keyPassword = System.getenv("MOFLO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // -PdebugSigned=true : le build de release à installer sur un appareil de test.
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug").takeIf { findProperty("debugSigned") == "true" }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    // QR codes des rencontres : écriture et lecture, sans service Google.
    implementation("com.google.zxing:core:3.5.3")
    val camerax = "1.6.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Tests JVM (gradlew testDebugUnitTest).
    testImplementation("junit:junit:4.13.2")
    // org.json n'est qu'une coquille vide dans l'android.jar des tests.
    testImplementation("org.json:json:20250517")
}
