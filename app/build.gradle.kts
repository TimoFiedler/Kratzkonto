plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.timofiedler.kratzkonto"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.timofiedler.kratzkonto"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Schlüssel kommt aus der Umgebung, nie aus dem Repo. Ohne ihn bleibt die Release-APK unsigniert.
    val schluessel = System.getenv("KRATZ_KEYSTORE")
    signingConfigs {
        if (!schluessel.isNullOrEmpty()) create("release") {
            storeFile = file(schluessel)
            storePassword = System.getenv("KRATZ_PASSWORT")
            keyAlias = "kratzkonto"
            keyPassword = System.getenv("KRATZ_PASSWORT")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint { disable += "GradleDependency" }
    dependenciesInfo { includeInApk = false }
}

dependencies {
    implementation(project(":kern"))
    val compose = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(compose)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
