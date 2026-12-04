plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.domenota.arcanum"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "com.domenota.arcanum"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.0-preview.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug"; versionNameSuffix = "-test" }
        release { isMinifyEnabled = false }
    }
    bundle { language { enableSplit = false } }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}
dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:security"))
    implementation(project(":core:storage"))
    implementation(project(":core:pdf"))
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.10.00"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.paging:paging-compose:3.3.2")
    // Same pinned local player engine as ML; no network streaming or floating service.
    implementation("androidx.media3:media3-exoplayer:1.9.0")
    implementation("androidx.media3:media3-ui:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// CI v3: explicit host Compose suite, retained in full Integration/Full.
val arcanumTestSuite = providers.gradleProperty("arcanumTestSuite").orElse("all").get()
require(arcanumTestSuite in setOf("all", "logic", "ui", "ui-import", "ui-wake")) {
    "Unknown arcanumTestSuite: $arcanumTestSuite"
}
val uiImportClasses = listOf("MainActivityImportBusyGateTest",
    "MainActivityImportGateTest", "MainActivityImportReauthorizationGateTest", "PhotoImportFlowTest")
val uiWakeClasses = listOf("MainActivityWakeGateTest")
val uiClasses = uiImportClasses + uiWakeClasses +
    listOf("MainActivityGateTest", "MainActivityPermissionGateTest", "SecuritySurfaceTest")

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    // Preserve isolation of native/legacy SQLite and Compose harnesses.
    forkEvery = 1
    inputs.property("arcanumTestSuite", arcanumTestSuite)
    filter {
        fun qualified(name: String) = "com.domenota.arcanum.$name"
        when (arcanumTestSuite) {
            "logic" -> uiClasses.forEach { excludeTestsMatching(qualified(it)) }
            "ui" -> uiClasses.forEach { includeTestsMatching(qualified(it)) }
            "ui-import" -> uiImportClasses.forEach { includeTestsMatching(qualified(it)) }
            "ui-wake" -> uiWakeClasses.forEach { includeTestsMatching(qualified(it)) }
            "all" -> Unit
        }
    }
}
