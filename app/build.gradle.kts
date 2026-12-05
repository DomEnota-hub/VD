import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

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
        versionCode = 9
        versionName = "0.1.0-preview.8"
        // Owner-approved capability for Arcanum private builds; independent of version metadata.
        buildConfigField("boolean", "CONFIRMED_FILE_OPERATIONS_ENABLED", "true")
        val sourceCommit = providers.environmentVariable("GITHUB_SHA").orNull
            ?.takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) } ?: "unknown"
        buildConfigField("String", "SOURCE_COMMIT", "\"$sourceCommit\"")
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
// Native runtime font ZIP state is process-wide. The busy-gate scenario's API26
// and API35 executions must use separate classes with forkEvery=1 below.
val uiImportClasses = listOf("MainActivityImportBusyGateTest", "MainActivityImportBusyGateApi35Test",
    "MainActivityImportGateTest", "MainActivityImportReauthorizationGateTest", "PhotoImportFlowTest")
val uiWakeClasses = listOf("MainActivityWakeGateTest")
val uiClasses = uiImportClasses + uiWakeClasses + listOf("ViewerOverlayLayoutTest","AssignmentDialogLayoutTest","ArcanumControlsTest") +
    listOf("MainActivityGateTest", "MainActivityPermissionGateTest", "SecuritySurfaceTest")

// Robolectric 4.14.1 DefaultSdkProvider pins preinstrumented revision 7.
// API 26 and 35 are the existing App and UI suites' SDKs. Keep these out of
// testRuntimeClasspath and all production configurations.
// These are two versions of the same module. Resolve independently so Gradle
// cannot silently select only the newer Android platform jar.
val robolectricSdkCoordinates = listOf(
    "8.0.0_r4-robolectric-r1-i7", "15-robolectric-12650502-i7"
)
val robolectricSdkFiles = robolectricSdkCoordinates.map { version ->
    configurations.detachedConfiguration(
        dependencies.create("org.robolectric:android-all-instrumented:$version")
    ).apply { isTransitive = false }
}
val localRobolectricDir = layout.buildDirectory.dir("robolectric-sdk")
val prepareRobolectricSdk = tasks.register<Sync>("prepareRobolectricSdk") {
    from(robolectricSdkFiles)
    into(localRobolectricDir)
    doLast {
        robolectricSdkCoordinates.forEach { version ->
            val jar = localRobolectricDir.get().asFile.resolve("android-all-instrumented-$version.jar")
            check(jar.isFile && jar.length() > 0) { "Missing Robolectric SDK: $version" }
            ZipFile(jar).use { check(it.size() > 0) { "Empty Robolectric SDK: $version" } }
        }
    }
}
val arcanumLocalRobolectric = providers.gradleProperty("arcanumLocalRobolectric").orElse("false").get().toBooleanStrict()

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    if (arcanumLocalRobolectric) {
        dependsOn(prepareRobolectricSdk)
        inputs.dir(localRobolectricDir)
        systemProperty("robolectric.dependency.dir", localRobolectricDir.get().asFile.absolutePath)
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.usePreinstrumentedJars", "true")
        testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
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


// Offline notices generated from the exact selected external runtime artifacts.
// Never resolve runtime dependencies at app launch or add network permissions.
val generatedNotices = layout.buildDirectory.dir("generated/thirdPartyNotices")
fun releaseNoticeArtifacts() = configurations.getByName("releaseRuntimeClasspath")
    .incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier }
    }.artifacts
val generateThirdPartyNotices = tasks.register("generateThirdPartyNotices") {
    inputs.files(provider { releaseNoticeArtifacts().artifactFiles })
    outputs.dir(generatedNotices)
    doLast {
        val out = generatedNotices.get().asFile.resolve("licenses")
        out.mkdirs()
        val inventory = sortedSetOf<String>()
        val notices = linkedMapOf<String, MutableList<String>>()
        fun isNotice(name: String): Boolean {
            val base=name.substringAfterLast('/').uppercase(Locale.ROOT)
            return listOf("LICENSE","LICENCE","NOTICE","COPYING","COPYRIGHT","THIRD_PARTY_LICENSES","THIRD_PARTY_NOTICES")
                .any {base==it || base.startsWith("$it.")}
        }
        fun collect(name: String, source: String, input: InputStream) {
            val bytes=input.readNBytes(2*1024*1024+1)
            check(bytes.size<=2*1024*1024) {"Oversized notice: $source/$name"}
            val content=bytes.toString(Charsets.UTF_8).trim()
            if(content.isNotEmpty())notices.getOrPut(content){mutableListOf()}.add("$source/$name")
        }
        releaseNoticeArtifacts().artifacts.sortedBy {it.id.componentIdentifier.displayName}.forEach { artifact ->
            val coordinate=artifact.id.componentIdentifier.displayName
            inventory.add(coordinate)
            val file=artifact.file
            if(file.isFile && file.extension.lowercase() in setOf("aar","jar","zip")) {
                ZipFile(file).use { archive ->
                    archive.entries().asSequence().filterNot {it.isDirectory}.forEach { entry ->
                        if(isNotice(entry.name))archive.getInputStream(entry).use {collect(entry.name,coordinate,it)}
                        else if(entry.name=="classes.jar" || (entry.name.startsWith("libs/") && entry.name.endsWith(".jar"))) {
                            ZipInputStream(archive.getInputStream(entry)).use { nested ->
                                while(true) {
                                    val child=nested.nextEntry ?: break
                                    if(!child.isDirectory && isNotice(child.name))collect(child.name,"$coordinate/${entry.name}",nested)
                                    nested.closeEntry()
                                }
                            }
                        }
                    }
                }
            }
        }
        check(inventory.any {it.startsWith("io.legere:pdfiumandroid:1.0.32")}) {"Expected PDF dependency absent"}
        out.resolve("dependencies.txt").writeText("Resolved release runtime dependencies\n\n"+inventory.joinToString("\n")+"\n")
        out.resolve("archive-notices.txt").bufferedWriter().use { writer ->
            writer.appendLine("Embedded LICENSE / NOTICE / COPYING / COPYRIGHT files from resolved runtime archives.")
            writer.appendLine("Identical text is grouped with its artifact provenance.")
            for((content,sources) in notices) {
                writer.appendLine("\n============================================================")
                writer.appendLine(sources.distinct().sorted().joinToString("\n"))
                writer.appendLine(content)
            }
        }
    }
}
// Carry the producer dependency with the generated asset directory. Some AGP
// Lint model tasks also read the raw source-set path directly.
android.sourceSets.getByName("main").assets.srcDir(files(generatedNotices).builtBy(generateThirdPartyNotices))
tasks.matching {
    it.name=="mergeDebugAssets" || it.name=="mergeReleaseAssets" ||
        it.name.contains("lint",ignoreCase=true)
}.configureEach {
    dependsOn(generateThirdPartyNotices)
}
