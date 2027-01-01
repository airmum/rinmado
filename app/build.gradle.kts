import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    // applicationId / namespace は旧版と同じ値を維持する（指示書 §14.1）。変えると別アプリになり設定が引き継げない。
    namespace = "app.rinmado.palette"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.rinmado.palette"
        minSdk = 33
        targetSdk = 36
        versionCode = 108
        versionName = "0.3.1-preview.15"
        resValue("string", "app_name", "Rinmado")
        resValue("string", "notice_listener_label", "Rinmado 通知プレビュー")
    }

    flavorDimensions += "variant"
    productFlavors {
        create("standard") {
            dimension = "variant"
            isDefault = true
        }
        // 旧 preview.py 相当。既存ホームと並行導入できる検証用（旧名 designb は紛らわしいため trial に）。
        create("trial") {
            dimension = "variant"
            applicationIdSuffix = ".trial"
            resValue("string", "app_name", "Rinmado 試用版")
            resValue("string", "notice_listener_label", "Rinmado 試用版 通知プレビュー")
            // Opt in only for local or pre-release trials. Standard remains unsigned.
            if (providers.gradleProperty("signTrialForTesting").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // 旧 build.sh の aapt2 -0 rmd 相当。辞書をページ単位で mmap できるよう無圧縮で格納する。
        noCompress += "rmd"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Keep the normal Android lint task unrestricted outside the dedicated CI check.
    if (providers.gradleProperty("securityLint").isPresent) {
        lint {
            // checkOnly expects issue IDs in this AGP version. Match the category in XML.
            lintConfig = file("security-lint.xml")
            warningsAsErrors = true
            abortOnError = true
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Dfile.encoding=UTF-8")
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.roborazzi)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}


// Preview baselines are checked by default. Recording is always an explicit action.
val recordPreviews = providers.gradleProperty("recordPreviews").map(String::toBoolean).orElse(false)
val previewCandidates = providers.gradleProperty("previewCandidates")
tasks.withType<Test>().configureEach {
    // Render Japanese fixtures consistently on developer machines and CI.
    systemProperty("user.language", "ja")
    systemProperty("user.country", "JP")
    systemProperty("user.timezone", "Asia/Tokyo")
    val record = recordPreviews.get()
    previewCandidates.orNull?.let { directory ->
        require(record) { "previewCandidates requires recordPreviews=true" }
        val destination = rootProject.file(directory).canonicalFile
        require(!destination.toPath().startsWith(project.file("src/test/screenshots").canonicalFile.toPath())) {
            "previewCandidates must be outside the committed baselines"
        }
        systemProperty("rinmado.previewCandidates", destination.absolutePath)
    }
    systemProperty("roborazzi.test.record", record)
    systemProperty("roborazzi.test.verify", !record)
    if (record) {
        outputs.upToDateWhen { false }
        outputs.doNotCacheIf("Recording preview baselines") { true }
    } else {
        inputs.dir("src/test/screenshots").withPathSensitivity(PathSensitivity.RELATIVE)
    }
    inputs.files(fileTree("src/main/java") { include("**/*.java", "**/*.kt") }, "src/main/AndroidManifest.xml", "src/test/data")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// Lock the runtime graph for both distributable variants, including transitive dependencies.
configurations.configureEach {
    if (name == "standardReleaseRuntimeClasspath" || name == "trialReleaseRuntimeClasspath") {
        resolutionStrategy.activateDependencyLocking()
    }
}

// Check complete release artifact sets before packaging. No absolute paths or host tools.
val verifyReleaseArtifacts by tasks.registering {
    val checksums = rootProject.file("gradle/release-artifacts.sha256")
    val variants = listOf("standard", "trial").map { configurations.named(it + "ReleaseRuntimeClasspath") }
    val lock = file("gradle.lockfile")
    val notices = file("src/main/assets/THIRD-PARTY.txt")
    doLast {
        val expected = checksums.readLines().sorted()
        for (variant in variants) {
            val actual = variant.get().resolvedConfiguration.resolvedArtifacts.map { artifact ->
                val hash = MessageDigest.getInstance("SHA-256")
                artifact.file.inputStream().buffered().use { stream ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count == -1) break
                        hash.update(buffer, 0, count)
                    }
                }
                val sha = hash.digest().joinToString("") { "%02x".format(it) }
                "$sha  ${artifact.moduleVersion.id}  ${artifact.file.name}"
            }.sorted()
            check(actual == expected) { "Release dependencies changed: ${variant.name}. Review gradle/release-artifacts.sha256." }
        }
        val listed = notices.readLines().filter { it.matches(Regex("[^ ]+:[^ ]+:[^ ]+")) }
        val modules = lock.readLines().filter { '=' in it && ':' in it }.map { it.substringBefore('=') }
        check(modules.isNotEmpty() && modules == listed) { "Update THIRD-PARTY.txt and check dependency licenses." }
    }
}

tasks.matching { it.name == "preStandardReleaseBuild" || it.name == "preTrialReleaseBuild" }
    .configureEach { dependsOn(verifyReleaseArtifacts) }
