plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }
  ndkVersion = "28.2.13676358"

  defaultConfig {
    applicationId = "com.veyra.aurastudio"
    minSdk = 26
    targetSdk = 36
    versionCode = 7
    versionName = "1.0.6"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    val envFileWorkerUrl = rootProject.file(".env")
      .takeIf { it.isFile }
      ?.useLines { lines ->
        lines.map { it.trim() }
          .firstOrNull { it.startsWith("VEYRA_WEBMASTER_API_URL=") }
          ?.substringAfter("VEYRA_WEBMASTER_API_URL=")
          ?.trim()
          ?.trim('"')
          ?.trim('\'')
          ?.takeIf { it.isNotEmpty() }
      }
    val webmasterWorkerUrl = listOfNotNull(
      (project.findProperty("VEYRA_WEBMASTER_API_URL") as? String)?.trim()?.trim('"')?.trim('\''),
      System.getenv("VEYRA_WEBMASTER_API_URL")?.trim()?.trim('"')?.trim('\''),
      envFileWorkerUrl
    ).firstOrNull { it.isNotEmpty() }
      ?: "https://veyra-webmaster-api.auralearning.workers.dev"
    val escapedWebmasterWorkerUrl = webmasterWorkerUrl
      .replace("\\", "\\\\")
      .replace("\"", "\\\"")
    buildConfigField("String", "VEYRA_WEBMASTER_API_URL", "\"$escapedWebmasterWorkerUrl\"")

    ndk {
      abiFilters += listOf("arm64-v8a")
    }

    externalNativeBuild {
      cmake {
        cppFlags("-std=c++17", "-O3", "-fexceptions", "-frtti")
        arguments(
          "-DANDROID_STL=c++_shared",
          "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
        )
      }
    }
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
      isMinifyEnabled = false
      buildConfigField("boolean", "ADS_ENABLED", "true")
      buildConfigField("String", "DISTRIBUTION_STORE", "\"play\"")
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      buildConfigField("boolean", "ADS_ENABLED", "true")
      buildConfigField("String", "DISTRIBUTION_STORE", "\"play\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    create("amazonRelease") {
      initWith(getByName("release"))
      matchingFallbacks += listOf("release")
      buildConfigField("boolean", "ADS_ENABLED", "false")
      buildConfigField("String", "DISTRIBUTION_STORE", "\"amazon\"")
      signingConfig = signingConfigs.getByName("release")
    }
    create("amazonDebug") {
      initWith(getByName("debug"))
      matchingFallbacks += listOf("debug")
      buildConfigField("boolean", "ADS_ENABLED", "false")
      buildConfigField("String", "DISTRIBUTION_STORE", "\"amazon\"")
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  sourceSets {
    getByName("debug") {
      java.directories.add("src/playAds/java")
      kotlin.directories.add("src/playAds/java")
      res.directories.add("src/playAds/res")
      manifest.srcFile("src/playAds/AndroidManifest.xml")
    }
    getByName("release") {
      java.directories.add("src/playAds/java")
      kotlin.directories.add("src/playAds/java")
      res.directories.add("src/playAds/res")
      manifest.srcFile("src/playAds/AndroidManifest.xml")
    }
    getByName("amazonDebug") {
      java.directories.add("src/amazon/java")
      kotlin.directories.add("src/amazon/java")
      manifest.srcFile("src/amazon/AndroidManifest.xml")
    }
    getByName("amazonRelease") {
      java.directories.add("src/amazon/java")
      kotlin.directories.add("src/amazon/java")
      manifest.srcFile("src/amazon/AndroidManifest.xml")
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
  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }
  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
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
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("VEYRA_WEBMASTER_API_URL")
}

// googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Defense-in-depth: prevent any advertising, UMP, measurement, or Privacy Sandbox AdServices
// library from ever entering Amazon Appstore build classpaths transitively.
configurations.configureEach {
  if (name.contains("amazon", ignoreCase = true)) {
    exclude(group = "com.google.android.gms", module = "play-services-ads")
    exclude(group = "com.google.android.gms", module = "play-services-ads-lite")
    exclude(group = "com.google.android.gms", module = "play-services-ads-base")
    exclude(group = "com.google.android.gms", module = "play-services-ads-api")
    exclude(group = "com.google.android.gms", module = "play-services-ads-identifier")
    exclude(group = "com.google.android.gms", module = "play-services-appset")
    exclude(group = "com.google.android.play", module = "hsdp")
    exclude(group = "com.google.android.play", module = "app-update")
    exclude(group = "com.google.android.play", module = "app-update-ktx")
    exclude(group = "com.google.android.play", module = "core-common")
    exclude(group = "com.google.android.ump", module = "user-messaging-platform")
    exclude(group = "com.google.android.gms", module = "play-services-measurement")
    exclude(group = "com.google.android.gms", module = "play-services-measurement-api")
    exclude(group = "com.google.android.gms", module = "play-services-measurement-base")
    exclude(group = "com.google.android.gms", module = "play-services-measurement-impl")
    exclude(group = "com.google.android.gms", module = "play-services-measurement-sdk")
    exclude(group = "com.google.android.gms", module = "play-services-measurement-sdk-api")
    exclude(group = "com.google.firebase", module = "firebase-analytics")
    exclude(group = "androidx.privacysandbox.ads", module = "ads-adservices")
    exclude(group = "androidx.privacysandbox.ads", module = "ads-adservices-java")
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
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
  implementation(libs.androidx.sqlite)
  implementation(libs.sqlcipher.android)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.androidx.browser)
  implementation(libs.mozilla.geckoview)
  implementation(libs.play.services.fido)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.androidx.work.runtime.ktx)
  // implementation(libs.razorpay.checkout)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.jsoup)
  implementation(libs.play.services.location)
  "debugImplementation"(libs.play.services.ads)
  "releaseImplementation"(libs.play.services.ads)
  "debugImplementation"(libs.play.app.update)
  "debugImplementation"(libs.play.app.update.ktx)
  "releaseImplementation"(libs.play.app.update)
  "releaseImplementation"(libs.play.app.update.ktx)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.okhttp.mockwebserver)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
