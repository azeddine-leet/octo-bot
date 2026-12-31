import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Supabase config comes from local.properties (gitignored); empty values are
// harmless at build time but the app shows an error at startup until set.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(name: String): String = localProps.getProperty(name, "")

android {
    namespace = "com.octobot.app"
    // Compose 1.8.x requires compileSdk 35; AGP auto-downloads the platform (licenses accepted).
    compileSdk = 35
    buildToolsVersion = "34.0.0"

    // Stable signing: a shared keystore (gitignored; provided by CI from a
    // secret) so local and CI builds have ONE signature — phone updates
    // install in place instead of hitting a signature mismatch.
    val keystoreFile = rootProject.file("app/octobot-upload.p12")
    if (keystoreFile.exists()) {
        signingConfigs {
            create("stable") {
                storeFile = keystoreFile
                storePassword = localProp("OCTOBOT_STORE_PASSWORD")
                keyAlias = localProp("OCTOBOT_KEY_ALIAS")
                keyPassword = localProp("OCTOBOT_KEY_PASSWORD")
            }
        }
        buildTypes {
            debug {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
    }

    defaultConfig {
        applicationId = "com.octobot.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "SUPABASE_URL", "\"${localProp("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${localProp("SUPABASE_ANON_KEY")}\"")
        // Firebase (FCM). Empty until configured; PushManager disables itself.
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${localProp("FIREBASE_SENDER_ID")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${localProp("FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${localProp("FIREBASE_PROJECT_ID")}\"")
        // The Google App ID (1:...:android:...) — NOT the package name.
        buildConfigField("String", "FIREBASE_APP_ID", "\"${localProp("FIREBASE_APP_ID")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.storage)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.security.crypto)
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.firebase.messaging)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// supabase-kt 3.9.0 pulls androidx deps built for compileSdk 36 / AGP 9.
// Pin them to versions compatible with this project's SDK 35 / AGP 8.7.3
// (supabase only uses these transitively — browser for OAuth, kermit for
// logging, lifecycle for its Compose integration — none of which we use).
configurations.configureEach {
    resolutionStrategy {
        force("androidx.browser:browser:1.8.0")
        force("androidx.lifecycle:lifecycle-viewmodel-compose-android:2.8.7")
        force("androidx.lifecycle:lifecycle-runtime-compose-android:2.8.7")
        force("co.touchlab:kermit-android:2.0.6")
        force("co.touchlab:kermit-core-android:2.0.6")
    }
}
