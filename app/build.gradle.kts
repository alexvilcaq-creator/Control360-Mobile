import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services) apply false
}

if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

val localProperties =
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText
        .orElse("")
        .map { text -> Properties().apply { load(text.reader()) } }
val mapsKey = providers.gradleProperty("CONTROL360_MAPS_API_KEY")
    .orElse(providers.environmentVariable("CONTROL360_MAPS_API_KEY"))
    .orElse(localProperties.map { it.getProperty("CONTROL360_MAPS_API_KEY").orEmpty() })
    .get().trim()
val aiModel = providers.gradleProperty("VENDIA_AI_MODEL")
    .orElse(localProperties.map { it.getProperty("VENDIA_AI_MODEL").orEmpty() })
    .get().trim().takeIf { it.matches(Regex("gemini-[a-z0-9.-]+")) }.orEmpty()
val aiAppCheckDebug = providers.gradleProperty("VENDIA_AI_APP_CHECK_DEBUG")
    .orElse(localProperties.map { it.getProperty("VENDIA_AI_APP_CHECK_DEBUG").orEmpty() })
    .get().trim().equals("true", ignoreCase = true)

android {
    namespace = "com.tecsup.control360mobile"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.tecsup.control360mobile"
        minSdk = 26
        targetSdk = 37
        versionCode = 4
        versionName = "1.2.1"
        manifestPlaceholders["control360MapsKey"] = mapsKey
        buildConfigField("boolean", "MAPS_CONFIGURED", mapsKey.isNotBlank().toString())
        buildConfigField("String", "VENDIA_AI_MODEL", "\"$aiModel\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "VENDIA_AI_APP_CHECK_DEBUG", aiAppCheckDebug.toString())
        }
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.path)
}

dependencies {
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.google.maps.compose)
    implementation(libs.zxing.embedded)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.ai)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp.core)
    implementation(libs.gson)
    testImplementation(libs.okhttp.test)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.firebase.appcheck.debug)
}
