plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val requiredSigningEnvs = listOf(
    "KEYSTORE_FILE",
    "KEYSTORE_PASSWORD",
    "KEY_ALIAS",
    "KEY_PASSWORD"
)
val missingSigningEnvs = requiredSigningEnvs.filter { System.getenv(it).isNullOrBlank() }
val hasReleaseKeystore = missingSigningEnvs.isEmpty()

// Tang baseVersionCode neu ban nang cap de len 1 APK da cai san co versionCode lon hon
val baseVersionCode = 110
val ciRunNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
val appVersionName = "1.1.${ciRunNumber}"

android {
    namespace = "vn.lichviet.offline"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.lichviet.offline"
        minSdk = 26
        targetSdk = 35
        versionCode = baseVersionCode + ciRunNumber
        versionName = appVersionName
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(System.getenv("KEYSTORE_FILE"))
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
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
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
        textReport = true
        textOutput = file("stdout")
    }
}

base {
    archivesName.set("LichViet-v${appVersionName}")
}

// Chan build Release neu thieu thong tin khoa ky co dinh (tuyet doi khong tu dong lui ve debug key)
gradle.taskGraph.whenReady {
    val isReleaseBuild = allTasks.any { task ->
        task.project == project &&
            task.name.contains("Release", ignoreCase = true) &&
            !task.name.startsWith("lint", ignoreCase = true)
    }
    if (isReleaseBuild && !hasReleaseKeystore) {
        throw GradleException(
            "Dừng build Release: Thiếu biến môi trường khóa ký cố định (${missingSigningEnvs.joinToString(", ")}). " +
                "Vui lòng cấu hình đủ 4 GitHub Secrets hoặc biến môi trường trước khi xuất APK Release."
        )
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
}
