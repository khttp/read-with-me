import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localConfig = Properties().apply {
    val localConfigFile = rootProject.file("local.properties")
    if (localConfigFile.exists()) {
        localConfigFile.inputStream().use { input -> load(input) }
    }
}

/** Reads a backend setting from local.properties, or from the environment on CI. */
fun backendSetting(property: String, environment: String): String =
    localConfig.getProperty(property) ?: System.getenv(environment).orEmpty()

/** Reads a release signing value from keystore.properties, or from the environment on CI. */
val releaseSigning = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { input -> load(input) }
}

fun signingSetting(property: String, environment: String): String? =
    (releaseSigning.getProperty(property) ?: System.getenv(environment))
        ?.takeIf(String::isNotBlank)

val releaseStoreFile = signingSetting("storeFile", "SIGNING_STORE_FILE")

fun String.asBuildConfigLiteral(): String =
    "\"${replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "com.example.musamer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.musamer"
        minSdk = 28
        targetSdk = 37
        versionCode = libs.versions.appVersionCode.get().toInt()
        versionName = libs.versions.appVersionName.get()
        buildConfigField(
            "String",
            "SUPABASE_URL",
            backendSetting("supabase.url", "SUPABASE_URL").asBuildConfigLiteral()
        )
        buildConfigField(
            "String",
            "SUPABASE_PUBLISHABLE_KEY",
            backendSetting("supabase.publishableKey", "SUPABASE_PUBLISHABLE_KEY").asBuildConfigLiteral()
        )
        buildConfigField(
            "String",
            "CLOUDFLARE_WORKER_URL",
            backendSetting("cloudflare.workerUrl", "CLOUDFLARE_WORKER_URL").asBuildConfigLiteral()
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Shared by every machine and CI, so a debug build always updates another debug build.
        getByName("debug") {
            storeFile = rootProject.file("config/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingSetting("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingSetting("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingSetting("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Installs beside the release app: own id, name (src/debug/res), icon, and data.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // Without a keystore the release APK is built unsigned.
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlinx.**", "com.google.android.material.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }
    packaging {
        // Releases are downloaded as APK files, so keep the code compressed in them.
        dex.useLegacyPackaging = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Known issues live in the baseline; new errors fail the build.
        baseline = file("lint-baseline.xml")
        abortOnError = true
    }
}

dependencies {
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.ktor.client.android)
    implementation(libs.androidx.core.splashscreen)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.pdf.viewer)
    implementation(libs.androidx.pdf.document.service)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.uiautomator)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
