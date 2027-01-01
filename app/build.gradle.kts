import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val robolectricRuntime: Configuration by configurations.creating

/**
 * Release signing, read from a file that is never committed.
 *
 * Create keystore.properties next to this file with storeFile, storePassword,
 * keyAlias and keyPassword, or set the same values as the environment
 * variables OPENASSIST_STORE_FILE, OPENASSIST_STORE_PASSWORD,
 * OPENASSIST_KEY_ALIAS and OPENASSIST_KEY_PASSWORD. Without either, the
 * release build still assembles and is simply left unsigned, so a missing key
 * cannot silently produce a debug-signed release.
 */
val signingProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(key: String, environmentName: String): String? =
    signingProperties.getProperty(key) ?: System.getenv(environmentName)

val releaseStoreFile = signingValue("storeFile", "OPENASSIST_KEYSTORE_FILE")
    ?: System.getenv("OPENASSIST_STORE_FILE")
val releaseStorePassword = signingValue("storePassword", "OPENASSIST_KEYSTORE_PASSWORD")
    ?: System.getenv("OPENASSIST_STORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "OPENASSIST_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "OPENASSIST_KEY_PASSWORD")

val hasReleaseSigning = listOf(
    releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword,
).all { !it.isNullOrBlank() } && file(releaseStoreFile!!).exists()

android {
    namespace = "dev.openassist"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.openassist"
        // API 31 is the floor: on-device speech recognition
        // (SpeechRecognizer.createOnDeviceSpeechRecognizer) arrived in S, and
        // without it there is no offline recognition to build on.
        minSdk = 31
        targetSdk = 34
        // CI passes -PversionCode=<run number> -PversionName=<tag without v>.
        // The defaults are for local builds only.
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 2
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Never fall back to the debug key. A release signed with it
            // cannot be published, and anyone who installed it could not
            // upgrade to a properly signed build afterwards.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                null
            }
        }

        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    // The intent engine and skills are plain Kotlin with no Android
    // dependencies, so they are tested on the JVM without a device.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test:1.9.24")

    // Runs real Android view code on the JVM. Used to render the orb and
    // check it actually draws, since this is a view whose whole job is
    // visual and a unit test of its state machine would prove nothing.
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.6.1")

    // Robolectric fetches its Android runtime with its own HTTP client, which
    // ignores proxy settings and needs network during the test run. Resolving
    // it as an ordinary dependency and pointing Robolectric at the result
    // keeps the tests hermetic and lets them run behind a proxy or offline.
    robolectricRuntime("org.robolectric:android-all-instrumented:14-robolectric-10818077-i6")
}

// Stage the Android runtime where Robolectric expects it, then tell it not to
// reach for the network.
val robolectricRuntimeDir = layout.buildDirectory.dir("robolectric-runtime")

val stageRobolectricRuntime by tasks.registering(Copy::class) {
    from(robolectricRuntime)
    into(robolectricRuntimeDir)
    // A public mirror that rate-limits, or no network at all, should not stop
    // the rest of the suite running. The orb tests are skipped in that case
    // and the test task says so, rather than failing for an unrelated reason.
    onlyIf {
        val resolved = runCatching { robolectricRuntime.resolve() }
        if (resolved.isFailure) {
            // Say why rather than reporting success with an empty directory.
            logger.warn(
                "Could not fetch the Robolectric Android runtime, so the orb " +
                    "rendering tests will be skipped: " +
                    (resolved.exceptionOrNull()?.message?.lines()?.firstOrNull()
                        ?: "unknown reason"),
            )
        }
        resolved.isSuccess
    }
}

// Only the variant suites exclude the orb: orbPreview below is the task that
// runs it, and an exclusion applied to every Test task would silence it there
// too, reporting success while running nothing.
tasks.matching { it.name.startsWith("test") && it.name.endsWith("UnitTest") }
    .configureEach {
        (this as Test).filter {
            excludeTestsMatching("dev.openassist.ui.*")
            isFailOnNoMatchingTests = false
        }
    }

tasks.withType<Test>().configureEach {

    systemProperty("robolectric.offline", "true")
    systemProperty(
        "robolectric.dependency.dir",
        layout.buildDirectory.dir("robolectric-runtime").get().asFile.absolutePath,
    )
    systemProperty(
        "orb.preview.dir",
        layout.buildDirectory.dir("orb-preview").get().asFile.absolutePath,
    )
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

/**
 * Fails the build if the merged manifest asks for network access.
 *
 * The app's strongest privacy claim is that Android itself refuses it the
 * network, not that the code politely declines to use it. A dependency added
 * later can introduce INTERNET through manifest merging without anyone
 * noticing, which would quietly turn that claim into a lie. This makes it a
 * build error instead.
 */
val checkNoInternetPermission by tasks.registering {
    val manifests = layout.buildDirectory.dir("intermediates/merged_manifests")
    inputs.dir(manifests).optional()
    doLast {
        val offenders = manifests.get().asFile
            .walkTopDown()
            .filter { it.name == "AndroidManifest.xml" }
            .filter { it.readText().contains("android.permission.INTERNET") }
            .toList()

        if (offenders.isNotEmpty()) {
            throw GradleException(
                "The merged manifest requests android.permission.INTERNET.\n" +
                    "OpenAssist processes everything on the device and must not hold it.\n" +
                    "Found in:\n" + offenders.joinToString("\n") { "  $it" } + "\n" +
                    "A dependency probably added it. Remove the dependency, or strip the\n" +
                    "permission with tools:node=\"remove\" and say so in the README.",
            )
        }
        logger.lifecycle("No INTERNET permission in the merged manifest.")
    }
}

tasks.matching { it.name == "assembleDebug" || it.name == "assembleRelease" }
    .configureEach { finalizedBy(checkNoInternetPermission) }

/**
 * Renders the orb and checks its pixels.
 *
 * Separate from the main suite because it needs Robolectric's Android runtime,
 * a large download that a rate-limited or offline machine cannot get. Run
 * deliberately, it fails loudly when that runtime is missing, which is the
 * right behaviour for a task whose whole purpose is to produce the images.
 *
 * It must be a second Gradle invocation after ':app:stageRobolectricRuntime',
 * or a separate task as here: Gradle resolves a test task's filters during
 * configuration, so anything that inspects the staged directory decides before
 * staging has run.
 */
val orbPreview by tasks.registering(Test::class) {
    group = "verification"
    description = "Renders the orb through Robolectric and writes preview images."

    dependsOn(stageRobolectricRuntime, "assembleDebugUnitTest")

    val source = tasks.named<Test>("testDebugUnitTest")
    testClassesDirs = files({ source.get().testClassesDirs })
    classpath = files({ source.get().classpath })

    filter {
        includeTestsMatching("dev.openassist.ui.*")
        // Matching nothing means the orb was not rendered, which is a failure
        // for this task however green it looks.
        isFailOnNoMatchingTests = true
    }

    val previewDir = layout.buildDirectory.dir("orb-preview")
    doLast {
        val written = previewDir.get().asFile.listFiles()
            ?.filter { it.name.endsWith(".png") }
            .orEmpty()
        check(written.isNotEmpty()) {
            "The orb tests ran but wrote no images to ${previewDir.get().asFile}."
        }
        logger.lifecycle("Wrote ${written.size} orb previews:")
        written.sortedBy { it.name }.forEach {
            logger.lifecycle("  ${it.name}  ${it.length() / 1024} KiB")
        }
    }

    doFirst {
        val staged = robolectricRuntimeDir.get().asFile
        val jar = staged.listFiles()?.firstOrNull { it.name.endsWith(".jar") }
        check(jar != null) {
            "The Robolectric Android runtime is not staged, so the orb cannot be " +
                "rendered. ':app:stageRobolectricRuntime' needs network access to " +
                "repo1.maven.org."
        }
        logger.lifecycle("Rendering the orb with ${jar.name}")
    }
}
