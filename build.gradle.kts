plugins {
    id("com.android.application") version "8.7.3" apply false
    id("com.android.library") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("org.jetbrains.kotlin.kapt") version "2.0.21" apply false
}

subprojects {
    tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
        systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        listOf("http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort").forEach { name ->
            System.getProperty(name)?.let { systemProperty(name, it) }
        }
    }
}

 // Mandatory design policy runs even for direct local Gradle builds/tests.
val verifySliderPolicy by tasks.registering(Exec::class) {
    group = "verification"
    description = "Fail UI-001 before compilation or tests on any forbidden slider"
    workingDir(rootDir)
    val python = if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) "python" else "python3"
    commandLine(python, "tools/check_slider_policy.py")
    outputs.upToDateWhen { false }
}

subprojects {
    tasks.configureEach {
        if (name == "preBuild" || name.startsWith("compile") ||
            name.startsWith("lint") || name == "check" ||
            this is org.gradle.api.tasks.testing.Test) {
            dependsOn(rootProject.tasks.named("verifySliderPolicy"))
        }
    }
}
