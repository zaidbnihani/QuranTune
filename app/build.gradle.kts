import java.security.KeyStore

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.quranplayer.shmrzp"
    minSdk = 24
    targetSdk = 36
    versionCode = 42
    versionName = "2.9.5"

    buildConfigField("boolean", "IS_DEFAULT_AD_FREE", "false")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
    create("release") {
      val envKeystorePath = System.getenv("KEYSTORE_PATH") ?: ""
      val keystoreFile = if (envKeystorePath.isNotEmpty()) file(envKeystorePath) else file("${rootDir}/debug.keystore")
      val storePass = System.getenv("STORE_PASSWORD")?.takeIf { it.isNotEmpty() }
        ?: System.getenv("KEYSTORE_PASSWORD")?.takeIf { it.isNotEmpty() }
        ?: "android"
      val keyPass = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotEmpty() } ?: storePass

      val resolvedAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotEmpty() } ?: run {
        if (keystoreFile.exists()) {
          try {
            val ks = KeyStore.getInstance(keystoreFile, storePass.toCharArray())
            val aliases = ks.aliases()
            if (aliases.hasMoreElements()) aliases.nextElement() else "androiddebugkey"
          } catch (_: Exception) {
            "androiddebugkey"
          }
        } else {
          "androiddebugkey"
        }
      }

      if (keystoreFile.exists()) {
        storeFile = keystoreFile
        storePassword = storePass
        keyAlias = resolvedAlias
        keyPassword = keyPass
      } else {
        storeFile = file("${rootDir}/debug.keystore")
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    debug {
      isDebuggable = false
      isMinifyEnabled = false
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    release {
      isCrunchPngs = true
      isDebuggable = false
      isMinifyEnabled = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
      signingConfig = signingConfigs.getByName("release")
    }
  }

  lint {
    checkReleaseBuilds = false
    abortOnError = false
    disable += "InvalidFragmentVersionForActivityResult"
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  packaging {
    jniLibs {
      useLegacyPackaging = false
      excludes += "**/*.so"
    }
    resources {
      excludes += "META-INF/INDEX.LIST"
      excludes += "META-INF/io.netty.versions.properties"
      excludes += "META-INF/*.version"
      excludes += "META-INF/com.android.tools/**"
      excludes += "DebugProbesKt.bin"
      excludes += "kotlin-tooling-metadata.json"
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation("androidx.security:security-crypto:1.1.0-alpha06")
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.zxing.core)
  implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.guava)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.messaging)
  implementation(libs.firebase.database)
  // implementation(libs.firebase.analytics)
  // implementation(libs.firebase.firestore)
  implementation(libs.hivemq.mqtt.client)
  implementation(libs.kotlinx.coroutines.android)
  // implementation(libs.kotlinx.coroutines.play.services)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.okhttp.sse)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  // implementation(libs.gson)
  // implementation(libs.converter.gson)
  implementation(libs.androidx.media3.exoplayer)
  // implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.session)
  // implementation(libs.play.services.ads)
  implementation(libs.appodeal.core)
  implementation(libs.appodeal.iab)
  implementation(libs.appodeal.bidon)
  implementation(libs.appodeal.bidmachine)
  implementation(libs.appodeal.unity.ads)
  implementation(libs.appodeal.vungle)
  implementation(libs.appodeal.dt.exchange)
  implementation(libs.appodeal.mobilefuse)
  implementation(libs.appodeal.chartboost)
  // implementation(libs.appodeal.admob)
  implementation(libs.play.app.update)
  implementation(libs.play.billing)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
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
