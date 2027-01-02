import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  alias(libs.plugins.firebase.crashlytics)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    val ciVersionCode = (project.findProperty("versionCode") as? String)?.trim()?.toIntOrNull()?.coerceAtLeast(1)
      ?: (project.findProperty("VERSION_CODE") as? String)?.trim()?.toIntOrNull()?.coerceAtLeast(1)
      ?: 1
    val ciVersionName = (project.findProperty("versionName") as? String)?.trim()?.takeIf { it.isNotEmpty() }
      ?: if (ciVersionCode == 1) "2.1.0" else "2.1.$ciVersionCode"

    applicationId = "com.aistudio.ganonoraagency.gvordx"
    minSdk = 24
    targetSdk = 36
    versionCode = ciVersionCode
    versionName = ciVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    fun loadPropertiesIfPresent(fileName: String): Properties = Properties().apply {
      val propsFile = rootProject.file(fileName)
      if (propsFile.isFile) {
        propsFile.inputStream().use { load(it) }
      }
    }

    val dotEnvProps = loadPropertiesIfPresent(".env")
    val localProps = loadPropertiesIfPresent("local.properties")
    val envExampleProps = loadPropertiesIfPresent(".env.example")

    fun quotedBuildConfigString(key: String, defaultValue: String = ""): String {
      val candidates = listOf(
        providers.environmentVariable(key).orNull,
        providers.gradleProperty(key).orNull,
        dotEnvProps.getProperty(key),
        localProps.getProperty(key),
        envExampleProps.getProperty(key)
      )
      val resolved = candidates
        .asSequence()
        .mapNotNull { it?.trim()?.removeSurrounding("\"")?.trim() }
        .firstOrNull { it.isNotEmpty() && !it.equals("UNSET", ignoreCase = true) }
        ?: defaultValue.trim().removeSurrounding("\"").trim()
      val escaped = resolved.replace("\\", "\\\\").replace("\"", "\\\"")
      return "\"$escaped\""
    }

    buildConfigField("String", "API_KEY", quotedBuildConfigString("API_KEY"))
    buildConfigField("String", "FIREBASE_API_KEY", quotedBuildConfigString("FIREBASE_API_KEY"))
    buildConfigField("String", "FIREBASE_PROJECT_ID", quotedBuildConfigString("FIREBASE_PROJECT_ID"))
    buildConfigField("String", "GOOGLE_DRIVE_CLIENT_ID", quotedBuildConfigString("GOOGLE_DRIVE_CLIENT_ID"))
    buildConfigField("String", "GOOGLE_SHEETS_CLIENT_ID", quotedBuildConfigString("GOOGLE_SHEETS_CLIENT_ID"))
    buildConfigField(
      "String",
      "SHEET_WEBHOOK_URL",
      quotedBuildConfigString("SHEET_WEBHOOK_URL", "UNSET")
    )
    buildConfigField(
      "String",
      "SHEET_WEBHOOK_TOKEN",
      quotedBuildConfigString("SHEET_WEBHOOK_TOKEN", "UNSET")
    )
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
        mappingFileUploadEnabled = (project.findProperty("crashlyticsUpload") as? String)?.toBoolean() ?: false
      }
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.addAll(
    listOf(
      "FIREBASE_APPCHECK_DEBUG_TOKEN",
      "API_KEY",
      "FIREBASE_API_KEY",
      "FIREBASE_PROJECT_ID",
      "GOOGLE_DRIVE_CLIENT_ID",
      "GOOGLE_SHEETS_CLIENT_ID",
      "SHEET_WEBHOOK_URL",
      "SHEET_WEBHOOK_TOKEN"
    )
  )
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.ERROR }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  implementation(libs.firebase.ai)
  // Firestore:
  implementation(libs.firebase.firestore)

  // Firebase Auth and Google Sign-In via Credential Manager:
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.firebase.config)
  implementation(libs.firebase.crashlytics)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  implementation(libs.play.services.location)
  implementation(libs.play.services.auth)
  implementation(libs.kotlinx.serialization.json)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.work.testing)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
}
