plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.calculator.gtypxz"
    minSdk = 24
    targetSdk = 36
    val inputVersionCode = (project.findProperty("VERSION_CODE") as? String)?.toIntOrNull()
      ?: (System.getenv("VERSION_CODE")?.toIntOrNull())
    versionCode = inputVersionCode ?: 190902

    val inputVersionName = (project.findProperty("VERSION_NAME") as? String)
      ?: System.getenv("VERSION_NAME")
    versionName = inputVersionName ?: "19.9.2"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    val storeFilePath = (project.findProperty("STORE_FILE") as? String)
      ?: System.getenv("STORE_FILE")
      ?: (project.findProperty("KEYSTORE_PATH") as? String)
      ?: System.getenv("KEYSTORE_PATH")

    val customFile = when {
      storeFilePath != null && file(storeFilePath).exists() -> file(storeFilePath)
      file("${rootDir}/upload-keystore.jks").exists() -> file("${rootDir}/upload-keystore.jks")
      file("${rootDir}/my-upload-key.jks").exists() -> file("${rootDir}/my-upload-key.jks")
      file("${rootDir}/debug.keystore").exists() -> file("${rootDir}/debug.keystore")
      else -> null
    }

    if (customFile != null) {
      create("release") {
        storeFile = customFile
        storePassword = (project.findProperty("STORE_PASSWORD") as? String)
          ?: System.getenv("STORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "android"
        keyAlias = (project.findProperty("KEY_ALIAS") as? String)
          ?: System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "upload"
        keyPassword = (project.findProperty("KEY_PASSWORD") as? String)
          ?: System.getenv("KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "android"
      }
    }
  }

  lint {
    abortOnError = true
    checkReleaseBuilds = true
    textReport = true
    textOutput = file("stdout")
    explainIssues = false
    warningsAsErrors = false
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
      ndk {
        debugSymbolLevel = "FULL"
      }
      val releaseSigning = signingConfigs.findByName("release")
      if (releaseSigning != null) {
        signingConfig = releaseSigning
      }
    }
    debug {
      val debugSigning = signingConfigs.findByName("release")
      if (debugSigning != null) {
        signingConfig = debugSigning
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
  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.testLogging {
          exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
          showExceptions = true
          showCauses = true
          showStackTraces = true
        }
      }
    }
  }
}

tasks.withType<AbstractArchiveTask>().configureEach {
  isPreserveFileTimestamps = false
  isReproducibleFileOrder = true
}

// NOTE: this used to be registered as "testReleaseUnitTest", which shadowed AGP's own
// per-variant unit test task and made `./gradlew testReleaseUnitTest` silently run the
// debug unit tests instead. Renamed so the name no longer lies about what it runs.
tasks.register("unitTestGate") {
  description = "Runs every unit test task in the project (all variants)"
  group = "verification"
  dependsOn("test")
}

tasks.register<Exec>("bundleReleaseDebugSymbols") {
  description = "Packages native debug symbols into native-debug-symbols.zip and embeds them into release AAB metadata"
  group = "bundle"
  workingDir = rootDir
  commandLine = listOf("python3", "${rootDir}/scripts/bundle_debug_symbols.py")
}

tasks.matching { it.name == "bundleRelease" }.configureEach {
  finalizedBy("bundleReleaseDebugSymbols")
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.fragment)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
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
}
