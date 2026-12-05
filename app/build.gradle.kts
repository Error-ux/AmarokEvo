import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// Automatically restore any unmodified base Amarok FOSS resources, drawables, or sources
// from the bundled archive if not yet unpacked on disk (e.g. fresh CI checkout or container reset).
run {
  val archiveFile = rootProject.file("public/assets/aistudio/Amarok.zip_90e22967.txt")
  if (archiveFile.exists()) {
    ZipFile(archiveFile).use { zip ->
      val entries = zip.entries()
      while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        if (entry.isDirectory) continue
        val name = entry.name
        val relPath = when {
          name.startsWith("app/src/foss/java/") ->
            "app/src/main/java/" + name.removePrefix("app/src/foss/java/")
          name.startsWith("app/src/main/") -> name
          else -> null
        } ?: continue
        val destFile = rootProject.file(relPath)
        if (!destFile.exists()) {
          destFile.parentFile?.mkdirs()
          zip.getInputStream(entry).use { input ->
            destFile.outputStream().use { output -> input.copyTo(output) }
          }
        }
      }
    }
  }
}

android {
  namespace = "deltazero.amarok"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.amarok.vxkmpq"
    minSdk = 26
    targetSdk = 36
    versionCode = 200 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
    versionName = "0.10.2-foss"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField(
      "String",
      "GITHUB_CHECK_UPDATE_URL",
      "\"https://api.github.com/repos/deltazefiro/Amarok-Hider/releases\""
    )
    buildConfigField("String", "FLAVOR", "\"foss\"")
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
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = false
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      excludes += "META-INF/DEPENDENCIES"
      excludes += "META-INF/INDEX.LIST"
    }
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

configurations.configureEach {
  exclude(group = "androidx.appcompat", module = "appcompat")
}

dependencies {
  // Core AndroidX & Material 3 (Java/XML)
  implementation("androidx.activity:activity:1.10.1")
  implementation("androidx.core:core:1.15.0")
  implementation("com.google.android.material:material:1.12.0")
  implementation("androidx.constraintlayout:constraintlayout:2.2.1")
  implementation("androidx.coordinatorlayout:coordinatorlayout:1.3.0")
  implementation("androidx.recyclerview:recyclerview:1.4.0")
  implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
  implementation("androidx.viewpager2:viewpager2:1.1.0")
  implementation("androidx.exifinterface:exifinterface:1.3.7")
  implementation("androidx.preference:preference:1.2.1")
  implementation("androidx.biometric:biometric:1.1.0")
  implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
  implementation("androidx.lifecycle:lifecycle-livedata:2.8.7")
  implementation("androidx.lifecycle:lifecycle-runtime:2.8.7")
  implementation("androidx.lifecycle:lifecycle-extensions:2.2.0")
  implementation("androidx.work:work-runtime:2.10.0")
  implementation("androidx.media:media:1.7.0")

  // Embedded mpvEx (marlboro-advance/mpvEx native libmpv engine) & network streaming
  implementation("io.github.marlboro-advance:mpv-android:1.0.0")
  implementation(libs.okhttp)
  implementation("commons-net:commons-net:3.11.1")
  implementation("com.hierynomus:smbj:0.13.0")

  // Amarok FOSS ecosystem dependencies (Shizuku, Dhizuku, LibSU, RikkaX, Xposed, Konfetti)
  implementation("com.github.topjohnwu.libsu:core:6.0.0")
  implementation("dev.rikka.shizuku:api:13.1.5")
  implementation("dev.rikka.shizuku:provider:13.1.5")
  implementation("io.github.iamr0s:Dhizuku-API:2.4")
  implementation("com.github.heruoxin.Delegated-Scopes-Manager:client:master-SNAPSHOT")
  implementation("com.github.kyuubiran:EzXHelper:2.2.1")
  implementation("com.github.takusemba:spotlight:2.0.5")
  implementation("com.github.skydoves:colorpickerview:2.3.0")
  implementation("com.jonathanfinerty.once:once:1.3.1")
  implementation("com.kizitonwose.calendar:view:2.9.0")
  implementation("dev.rikka.rikkax.material:material-preference:2.0.0")
  implementation("dev.rikka.rikkax.appcompat:appcompat:1.6.1")
  implementation("com.github.getActivity:XXPermissions:20.0")
  implementation("com.github.getActivity:EasyWindow:10.62")
  implementation("nl.dionsegijn:konfetti-xml:2.0.4")
  implementation("com.google.code.gson:gson:2.11.0")
  implementation("org.apache.maven:maven-artifact:3.9.9")
  compileOnly("com.github.deltazefiro:XposedBridge:main-SNAPSHOT")

  // Unit & Robolectric testing
  testImplementation(libs.junit)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.robolectric)
}

tasks.register<Copy>("assembleFossDebug") {
  dependsOn("assembleDebug")
  from(layout.buildDirectory.dir("outputs/apk/debug"))
  include("*.apk")
  into(layout.buildDirectory.dir("outputs/apk/foss/debug"))
}

tasks.register<Copy>("assembleFossRelease") {
  dependsOn("assembleRelease")
  from(layout.buildDirectory.dir("outputs/apk/release"))
  include("*.apk")
  into(layout.buildDirectory.dir("outputs/apk/foss/release"))
}
