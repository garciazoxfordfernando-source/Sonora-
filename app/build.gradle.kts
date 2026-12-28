import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.hilt.android)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.sonora.musiclocal"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.sonora.musiclocal"
    minSdk = 26
    targetSdk = 35
    versionCode = 1
    versionName = "1.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
      isDebuggable = false
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      isDebuggable = false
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
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  androidResources {
    noCompress += "apk"
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Copia el APK Debug NO depurable (isDebuggable = false) de :sonora-system hacia:
// app/src/main/assets/Assistant Sonora/SonoraSystem.apk cuando no hay credenciales Release.
tasks.register("bundleSonoraSystemDebugAsset") {
  group = "sonora"
  description = "Copies non-debuggable Debug SonoraSystem.apk into app/src/main/assets/Assistant Sonora/"
  dependsOn(":sonora-system:assembleDebug")
  val buildCfgFile = rootProject.file("sonora-system/build/generated/source/buildConfig/debug/com/sonora/system/BuildConfig.java")
  val srcApkFile = rootProject.file("sonora-system/build/outputs/apk/debug/sonora-system-debug.apk")
  val dstApkFile = file("src/main/assets/Assistant Sonora/SonoraSystem.apk")
  doLast {
    if (buildCfgFile.exists() && buildCfgFile.readText().contains("DEBUG = true")) {
      throw GradleException("Sonora System debe compilarse con isDebuggable = false antes de empaquetarse.")
    }
    if (!srcApkFile.exists()) {
      throw GradleException("No se encontró el APK Debug (isDebuggable = false) en ${srcApkFile.path}.")
    }
    dstApkFile.parentFile?.mkdirs()
    srcApkFile.copyTo(dstApkFile, overwrite = true)
    logger.lifecycle("SonoraSystem.apk (Debug, isDebuggable=false) copiado a ${dstApkFile.path} (${dstApkFile.length()} bytes)")
  }
}

// Copia exclusivamente el artefacto RELEASE firmado de :sonora-system hacia:
// app/src/main/assets/Assistant Sonora/SonoraSystem.apk cuando existen credenciales Release.
tasks.register("bundleSonoraSystemReleaseAsset") {
  group = "sonora"
  description = "Copies signed Release SonoraSystem.apk into app/src/main/assets/Assistant Sonora/"
  dependsOn(":sonora-system:assembleRelease")
  val srcApkFile = rootProject.file("sonora-system/build/outputs/apk/release/sonora-system-release.apk")
  val dstApkFile = file("src/main/assets/Assistant Sonora/SonoraSystem.apk")
  doLast {
    if (!srcApkFile.exists()) {
      throw GradleException(
        "No se encontró el APK Release firmado de Sonora System en ${srcApkFile.path}. " +
          "Configura STORE_PASSWORD y KEY_PASSWORD para compilar Release."
      )
    }
    dstApkFile.parentFile?.mkdirs()
    srcApkFile.copyTo(dstApkFile, overwrite = true)
    logger.lifecycle("SonoraSystem.apk (Release) copiado a ${dstApkFile.path} (${dstApkFile.length()} bytes)")
  }
}

// Unused template dependencies are commented out to minimize APK size and build times.
dependencies {
  implementation(project(":sonora-contract"))
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // Media3 (ExoPlayer + MediaSessionService)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.common)
  // Hilt DI
  implementation(libs.hilt.android)
  implementation(libs.androidx.hilt.navigation.compose)
  // Coroutines
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.guava)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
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
  "ksp"(libs.hilt.compiler)
}
