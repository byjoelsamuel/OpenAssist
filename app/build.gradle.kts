plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val robolectricRuntime: Configuration by configurations.creating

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
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

tasks.withType<Test>().configureEach {
    dependsOn(stageRobolectricRuntime)

    // Robolectric needs a real Android runtime jar. Without it the view tests
    // cannot run at all, so they are excluded rather than left to fail with an
    // error about downloads that says nothing about the code.
    doFirst {
        val staged = robolectricRuntimeDir.get().asFile
        val available = staged.isDirectory && staged.listFiles()?.any {
            it.name.endsWith(".jar")
        } == true
        if (!available) {
            logger.warn(
                "Robolectric runtime not staged, so the orb rendering tests are " +
                    "skipped. Run ':app:stageRobolectricRuntime' with network access " +
                    "to include them.",
            )
        }
    }

    systemProperty("robolectric.offline", "true")
    systemProperty(
        "robolectric.dependency.dir",
        layout.buildDirectory.dir("robolectric-runtime").get().asFile.absolutePath,
    )
    systemProperty(
        "orb.preview.dir",
        layout.buildDirectory.dir("orb-preview").get().asFile.absolutePath,
    )
    filter {
        val staged = robolectricRuntimeDir.get().asFile
        val available = staged.isDirectory && staged.listFiles()?.any {
            it.name.endsWith(".jar")
        } == true
        if (!available) excludeTestsMatching("dev.openassist.ui.*")
        isFailOnNoMatchingTests = false
    }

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
