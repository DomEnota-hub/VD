plugins { id("com.android.library") }
android {
    namespace = "com.domenota.arcanum.pdf"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    // Verified Kotlin metadata 2.0 and 16 KiB native LOAD alignment; no compiler upgrade.
    implementation("io.legere:pdfiumandroid:1.0.32")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
}
