plugins { id("com.android.library") }
android {
    namespace = "com.domenota.arcanum.pdf"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig { minSdk = 26 }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    // Verified Kotlin metadata 2.0 and 16 KiB native LOAD alignment; no compiler upgrade.
    implementation("io.legere:pdfiumandroid:1.0.32")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
    // Verified-candidate page-object writer. Runtime/release qualification is still required.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
    implementation("org.bouncycastle:bcutil-jdk15to18:1.87")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
