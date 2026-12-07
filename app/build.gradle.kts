plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing comes from the developer's ~/.gradle/gradle.properties (never from the repo):
//   SMSFWD_STORE_FILE=/abs/path/to/key.jks
//   SMSFWD_STORE_PASSWORD=...  SMSFWD_KEY_ALIAS=...  SMSFWD_KEY_PASSWORD=...
val storeFilePath = providers.gradleProperty("SMSFWD_STORE_FILE").orNull

android {
    namespace = "dev.anndev.smsforwarder"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.anndev.smsforwarder"
        // 31+: expedited WorkManager jobs need no foreground-service plumbing, and the
        // call-screening role API is available.
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        if (storeFilePath != null) {
            create("release") {
                storeFile = file(storeFilePath)
                storePassword = providers.gradleProperty("SMSFWD_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("SMSFWD_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("SMSFWD_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            // libphonenumber loads its metadata as Java resources; keep the build simple and
            // un-shrunk rather than maintaining keep rules for it.
            isMinifyEnabled = false
            if (storeFilePath != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")

    // Offline caller identification: number type, region and original carrier.
    implementation("com.googlecode.libphonenumber:libphonenumber:9.0.45")
    implementation("com.googlecode.libphonenumber:geocoder:3.45")
    implementation("com.googlecode.libphonenumber:carrier:2.45")

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests (android.jar only ships stubs).
    testImplementation("org.json:json:20250517")
}
