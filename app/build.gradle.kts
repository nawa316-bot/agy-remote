import org.gradle.api.GradleException

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val semVerPattern = Regex("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$")

fun resolveVersionCode(): Int {
    if (!project.hasProperty("agy.versionCode")) {
        return 1
    }
    val raw = project.property("agy.versionCode")?.toString()?.trim().orEmpty()
    val parsed = raw.toIntOrNull()
        ?: throw GradleException("Invalid -Pagy.versionCode='$raw': must be an integer between 1 and 2100000000.")
    if (parsed !in 1..2_100_000_000) {
        throw GradleException("Invalid -Pagy.versionCode='$raw': must be between 1 and 2100000000.")
    }
    return parsed
}

fun resolveVersionName(): String {
    if (!project.hasProperty("agy.versionName")) {
        return "1.0.0"
    }
    val raw = project.property("agy.versionName")?.toString()?.trim().orEmpty()
    if (!semVerPattern.matches(raw)) {
        throw GradleException("Invalid -Pagy.versionName='$raw': must match strict SemVer MAJOR.MINOR.PATCH.")
    }
    return raw
}

android {
    namespace = "com.agy.remote"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.agy.remote"
        minSdk = 21
        targetSdk = 35
        versionCode = resolveVersionCode()
        versionName = resolveVersionName()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val keystorePath = System.getenv("AGY_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
    val keystorePassword = System.getenv("AGY_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
    val keyAlias = System.getenv("AGY_KEY_ALIAS")?.takeIf { it.isNotBlank() }
    val keyPassword = System.getenv("AGY_KEY_PASSWORD")?.takeIf { it.isNotBlank() }

    signingConfigs {
        if (keystorePath != null && keystorePassword != null && keyAlias != null && keyPassword != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfigs.findByName("release")?.let { releaseSigning ->
                signingConfig = releaseSigning
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = true
        error += "NewApi"
        checkReleaseBuilds = false
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.coordinatorlayout:coordinatorlayout:1.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
