import groovy.json.JsonSlurper
import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Read optional build-time defaults from CYBR_CONFIG_DIR into BuildConfig (NEVER written to tracked files)
fun loadBuildTimeBridgeDefaults(): Triple<String, String, String> {
    val cfgDir = System.getenv("CYBR_CONFIG_DIR")?.trim().orEmpty()
    if (cfgDir.isEmpty()) return Triple("", "", "")
    val cfgFile = File(cfgDir, "bridge-config.json")
    if (!cfgFile.isFile) return Triple("", "", "")
    return try {
        @Suppress("UNCHECKED_CAST")
        val map = JsonSlurper().parse(cfgFile) as? Map<String, Any?> ?: return Triple("", "", "")
        val port = (map["port"] as? Number)?.toInt() ?: 4420
        val lanHost = (map["lanHost"] as? String).orEmpty().trim()
        val lanUrl = if (lanHost.isNotEmpty()) {
            if (lanHost.startsWith("http://") || lanHost.startsWith("https://")) lanHost else "http://$lanHost:$port"
        } else ""
        val tsRaw = (map["tailscaleUrl"] as? String)?.trim().orEmpty()
        val tsHost = (map["tailscaleHost"] as? String)?.trim().orEmpty()
        val tsUrl = when {
            tsRaw.isNotEmpty() -> tsRaw
            tsHost.isNotEmpty() -> if (tsHost.startsWith("http://") || tsHost.startsWith("https://")) tsHost else "http://$tsHost:$port"
            else -> ""
        }
        val token = (map["token"] as? String).orEmpty().trim()
        Triple(lanUrl, tsUrl, token)
    } catch (_: Throwable) {
        Triple("", "", "")
    }
}

fun escapeBuildConfig(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val (defaultLanUrl, defaultTsUrl, defaultToken) = loadBuildTimeBridgeDefaults()
val externalDebugKeystore = File(
    (System.getenv("ANDROID_BUILD_ROOT") ?: "D:\\android-build"),
    "debug.keystore",
)

android {
    namespace = "com.cybrdelic.antigravity"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cybrdelic.antigravity"
        minSdk = 29
        targetSdk = 35
        versionCode = 27
        versionName = "6.0.3"

        buildConfigField("String", "DEFAULT_LAN_URL", escapeBuildConfig(defaultLanUrl))
        buildConfigField("String", "DEFAULT_TAILSCALE_URL", escapeBuildConfig(defaultTsUrl))
        buildConfigField("String", "DEFAULT_BRIDGE_TOKEN", escapeBuildConfig(defaultToken))
    }

    signingConfigs {
        if (externalDebugKeystore.isFile) {
            getByName("debug") {
                storeFile = externalDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:design"))
    implementation(project(":feature:home"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:files"))
    implementation(project(":feature:terminal"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:media"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
}
