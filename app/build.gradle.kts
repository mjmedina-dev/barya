import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_stability.conf")
    )
}

android {
    namespace = "com.dime.tracker"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.barya.tracker"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "25.21.11.11"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Only the test copy can fill itself with sample entries.
        buildConfigField("boolean", "SAMPLE_DATA", "false")
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    androidResources {
        // The app ships English only; drop the translated strings bundled by libraries.
        localeFilters += listOf("en")
    }

    // Release signing reads a local, uncommitted keystore.properties (see README):
    //   storeFile=/path/to/barya-release.jks
    //   storePassword=...   keyAlias=...   keyPassword=...
    // Environment variables BARYA_STORE_FILE / BARYA_STORE_PASSWORD / BARYA_KEY_ALIAS /
    // BARYA_KEY_PASSWORD work too (CI). Without either, release builds are left unsigned
    // instead of silently using the debug key.
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun signingValue(key: String, env: String): String? =
        keystoreProps.getProperty(key) ?: System.getenv(env)
    val releaseStoreFile = signingValue("storeFile", "BARYA_STORE_FILE")

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("storePassword", "BARYA_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "BARYA_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "BARYA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // Installs beside the release build, so testing never touches real data.
            applicationIdSuffix = ".debug"
            buildConfigField("boolean", "SAMPLE_DATA", "true")
        }
        // The test app at release speed: debug builds of Compose stutter whatever the code does. Installs over the
        // debug app, keeping its data.
        create("smooth") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "SAMPLE_DATA", "true")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/*.kotlin_module",
                "/META-INF/androidx/**",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "kotlin/**/*.kotlin_builtins"
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.02.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("dev.chrisbanes.haze:haze:1.7.3")

    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
