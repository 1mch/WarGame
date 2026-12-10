plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    signingConfigs {
        getByName("debug") {
            storeFile =
                file("C:\\Users\\tvnov\\Dropbox\\_ANDROID_KEYS\\cdev-aab-keys\\keystore-for-aab.jks")
            storePassword = "kdk??lgh+1475KNR-KEKQEm_vne984"
            keyAlias = "cdev-aab-keys"
            keyPassword = "?.9417fjembvHUKIOSQW(><df"
        }
        create("release") {
            storeFile =
                file("C:\\Users\\tvnov\\Dropbox\\_ANDROID_KEYS\\cdev-aab-keys\\keystore-for-aab.jks")
            keyPassword = "?.9417fjembvHUKIOSQW(><df"
            storePassword = "kdk??lgh+1475KNR-KEKQEm_vne984"
            keyAlias = "cdev-aab-keys"
        }
    }
    namespace = "cdev.wargame"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "cdev.wargame"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
