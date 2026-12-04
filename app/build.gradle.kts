plugins {
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  androidResources {
    localeFilters += listOf("es", "pt")
  }

  // Compress all native libraries in the download; Android extracts the same
  // binaries for the installed device. Keep every supported architecture.
  packaging { jniLibs.useLegacyPackaging = true }

  namespace = "com.example"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.wrcoach"
    minSdk = 24
    targetSdk = 36
    versionCode = 1380
    versionName = "0.0.1.1380"
    ndk {
      abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86_64"))
    }
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    getByName("debug") {
      val customStore = when {
        file("${rootDir}/github.keystore").exists() -> file("${rootDir}/github.keystore")
        file("${rootDir}/debug.keystore").exists() -> file("${rootDir}/debug.keystore")
        else -> null
      }
      if (customStore != null) {
        storeFile = customStore
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
      enableV2Signing = true
      enableV3Signing = true
    }
    create("release") {
      // Pull-request APKs may use the deliberately ephemeral test identity
      // prepared by the workflow. Production/main must provide the explicit
      // production keystore and credentials below; it never falls back to it.
      val ephemeralTestSigning = System.getenv("COACH_ALLOW_EPHEMERAL_TEST_SIGNING") == "true"
      val persistentSigning = System.getenv("COACH_REQUIRE_PERSISTENT_SIGNING") == "true"
      val configuredKeystorePath = System.getenv("KEYSTORE_PATH")
      val keystorePath = if (ephemeralTestSigning || persistentSigning) {
        configuredKeystorePath ?: "${rootDir}/github.keystore"
      } else {
        System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      }
      val releaseKeystore = file(keystorePath)
      val storePassword = if (ephemeralTestSigning) "android" else System.getenv("STORE_PASSWORD")
      val keyPassword = if (ephemeralTestSigning) "android" else System.getenv("KEY_PASSWORD")
      val releaseTaskRequested = gradle.startParameter.taskNames.any { task ->
        task.contains("Release", ignoreCase = true)
      }
      if (releaseKeystore.exists() && !storePassword.isNullOrBlank() && !keyPassword.isNullOrBlank()) {
        storeFile = releaseKeystore
        this.storePassword = storePassword
        keyAlias = System.getenv("COACH_SIGNING_KEY_ALIAS")
          ?: if (ephemeralTestSigning) "androiddebugkey" else "upload"
        this.keyPassword = keyPassword
      } else if (releaseTaskRequested) {
        error(
          "No se puede compilar release: falta KEYSTORE_PATH/STORE_PASSWORD/KEY_PASSWORD " +
            "o el keystore de producción no existe. Nunca se usará una clave de debug."
        )
      }
      enableV2Signing = true
      enableV3Signing = true
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      isMinifyEnabled = false
      isShrinkResources = false
      signingConfig = signingConfigs.getByName("debug")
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

  // Instrument the same R8 variant delivered to users. AGP rewrites test
  // references with the release mapping; debug tests cannot target it safely.
  testBuildType = providers.gradleProperty("coachInstrumentedBuildType").getOrElse("debug")

  // Fixtures and the measured plan belong to the test APK, never the shipped APK.
  sourceSets.getByName("androidTest").assets.srcDirs("src/test/resources", "build/generated/scanner-sequence-assets")
  sourceSets.getByName("test").kotlin.directories += "src/sharedTest/java"
  sourceSets.getByName("androidTest").kotlin.directories += "src/sharedTest/java"

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty("robolectric.sqliteMode", "LEGACY")
        // El alias repo1 puede responder 429 durante las descargas runtime de Robolectric.
        it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        // Robolectric's Compose idler can retain a pending frame between test classes.
        it.forkEvery = 1L
        it.testLogging {
          events("failed", "standard_out", "standard_error")
          exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
          showStandardStreams = true
        }
      }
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
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(libs.androidx.security.crypto)
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.auth)
  implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
  implementation(libs.firebase.functions)
  implementation(libs.firebase.appcheck.playintegrity)
  implementation(libs.kotlinx.serialization.json)
  implementation(platform(libs.androidx.compose.bom))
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
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.androidx.billing.ktx)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.play.services)
  implementation(libs.jsoup)
  implementation(libs.okhttp)

  testImplementation(libs.mockwebserver)
  testImplementation("org.mockito:mockito-core:5.14.2")
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation("org.json:json:20240303")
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
  // Keep the test classpath aligned with the strict debug-runtime version.
  androidTestImplementation("com.google.errorprone:error_prone_annotations:2.26.0")
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)

  "ksp"(libs.androidx.room.compiler)
}


tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-Xannotation-default-target=param-property")
    }
}
