plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "bb.geo.net.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "bb.geo.net.app"
    minSdk = 29
    targetSdk = 35
    versionCode = 50
    versionName = "5.0"
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  kotlinOptions { jvmTarget = "17" }
  packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
  implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
  implementation("org.mozilla.geckoview:geckoview:159.0.20261022150525")
}
