plugins { id("com.android.application") }
android {
  namespace = "bb.geo.net.app"
  compileSdk {
    version = release(37) {
      minorApiLevel = 2
    }
  }
  defaultConfig {
    applicationId = "bb.geo.net.app"
    minSdk = 29
    targetSdk = 35
    versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)
    versionName = "5.0"
  }
  // One APK per processor type, plus a universal APK for any of them.
  splits {
    abi {
      isEnable = true
      reset()
      include("arm64-v8a", "armeabi-v7a", "x86_64")
      isUniversalApk = true
    }
  }
  signingConfigs {
    create("geonet") {
      storeFile = file("geonet.p12")
      storeType = "PKCS12"
      storePassword = System.getenv("KEYSTORE_PASSWORD")
      keyAlias = "geonet"
      keyPassword = System.getenv("KEYSTORE_PASSWORD")
    }
  }
  buildTypes {
    getByName("debug") { signingConfig = signingConfigs.getByName("geonet") }
    getByName("release") {
      signingConfig = signingConfigs.getByName("geonet")
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  lint { checkReleaseBuilds = false }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  packaging {
    resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    jniLibs.useLegacyPackaging = true // compress native libraries for a smaller APK
  }
}
dependencies {
  implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
  implementation("org.mozilla.geckoview:geckoview:159.0.20261022150525")
}

dependencies {
  val media3 = "1.10.0"
  implementation("androidx.media3:media3-exoplayer:$media3")
  implementation("androidx.media3:media3-exoplayer-hls:$media3")
  implementation("androidx.media3:media3-exoplayer-dash:$media3")
  implementation("androidx.media3:media3-ui:$media3")
}
