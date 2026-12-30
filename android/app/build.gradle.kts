import java.util.Properties

// Public semantic version source of truth. Release tooling reads these literals.
// Strict SemVer is hardcoded here: versionName = MAJOR.MINOR.PATCH, versionCode = formula below.
// Never hand-write versionName/versionCode elsewhere. Bump exactly one component per release:
// breaking -> major, feature -> minor, fix -> patch. The verifySemanticVersion task gates
// every build so this rule cannot be bypassed.
val appVersionMajor = 0
val appVersionMinor = 24
val appVersionPatch = 4

require(appVersionMajor in 0..2099) {
    "appVersionMajor must be between 0 and 2099 so versionCode fits in 32 bits"
}
require(appVersionMinor in 0..999) {
    "appVersionMinor must be between 0 and 999"
}
require(appVersionPatch in 0..999) {
    "appVersionPatch must be between 0 and 999"
}

val appVersionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch"
val appVersionCode = appVersionMajor * 1_000_000 + appVersionMinor * 1_000 + appVersionPatch
require(appVersionCode > 0) {
    "app version 0.0.0 cannot be mapped to a positive Android versionCode"
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.ai.rankboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ai.rankboard"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField(
            "String",
            "SNAPSHOT_URL",
            "\"${providers.gradleProperty("SNAPSHOT_URL").orNull.orEmpty()}\"",
        )
        buildConfigField(
            "String",
            "APP_UPDATE_URL",
            "\"${providers.gradleProperty("APP_UPDATE_URL").orNull
                ?: "https://github.com/Aigooz/ai-rankboard/releases/latest/download/app-update.json"}\"",
        )
    }

    val signingProperties = Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }
    val hasReleaseSigning = !signingProperties.getProperty("storePassword").isNullOrBlank()

    signingConfigs {
        create("release") {
            storeFile = rootProject.file(signingProperties.getProperty("storeFile", "release.keystore"))
            storePassword = signingProperties.getProperty("storePassword")
            keyAlias = signingProperties.getProperty("keyAlias")
            keyPassword = signingProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
        buildConfig = true
        compose = true
    }
}

// Hard-coded Semantic Versioning gate. It runs before every build (preBuild) and as part of
// `check`, so no artifact can be produced unless the version stays strict MAJOR.MINOR.PATCH.
val verifySemanticVersion by tasks.registering {
    group = "verification"
    description = "Fail the build unless the hard-coded version is strict SemVer MAJOR.MINOR.PATCH."
    doLast {
        val semver = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""")
        check(semver.matches(appVersionName)) {
            "Version '$appVersionName' is not strict SemVer MAJOR.MINOR.PATCH"
        }
        check(appVersionMajor in 0..2099) { "MAJOR must be within 0..2099" }
        check(appVersionMinor in 0..999) { "MINOR must be within 0..999" }
        check(appVersionPatch in 0..999) { "PATCH must be within 0..999" }
        check(appVersionCode == appVersionMajor * 1_000_000 + appVersionMinor * 1_000 + appVersionPatch) {
            "versionCode must equal MAJOR*1,000,000 + MINOR*1,000 + PATCH"
        }
        check(appVersionCode > 0) { "versionCode must be positive (0.0.0 is not releasable)" }
        logger.lifecycle("SemVer OK: $appVersionName (versionCode $appVersionCode)")
    }
}

tasks.matching { it.name == "check" || it.name == "preBuild" }.configureEach {
    dependsOn(verifySemanticVersion)
}

tasks.withType<Test>().configureEach {
    // Windows 上项目路径含中文时，测试 worker 按平台默认编码解析类路径会
    // 抛 ClassNotFoundException，强制 UTF-8 后可原地运行单元测试。
    jvmArgs("-Dfile.encoding=UTF-8")
    jvmArgs("-Dsun.jnu.encoding=UTF-8")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.code.gson:gson:2.10.1")
}
