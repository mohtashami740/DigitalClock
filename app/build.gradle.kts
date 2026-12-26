import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.minimal.digitalclock"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.minimal.digitalclock"
        minSdk = 24 // Android 7
        targetSdk = 35
        // Bump both for every release: versionCode must always increase.
        versionCode = 24
        versionName = "1.12.0"
        // Test builds (.github/workflows/test-build.yml) get their own numbers, above the release's.
        (findProperty("testVersionCode") as String?)?.let { versionCode = it.toInt() }
        (findProperty("testVersionName") as String?)?.let { versionName = it }

        buildConfigField("long", "BUILD_TIME", "${System.currentTimeMillis()}L")
        buildConfigField("String", "GITHUB_URL", "\"https://github.com/mohtashami740/DigitalClock\"")
    }

    // Release signing. On GitHub (automatic releases) the key comes from encrypted secrets via
    // environment variables; locally from keystore/keystore.properties, which is not in the repository:
    //   storeFile=release.jks
    //   storePassword=...
    //   keyAlias=...
    //   keyPassword=...
    // Without either, the release APK is unsigned (use assembleDebug for a test build).
    val keystoreProps = rootProject.file("keystore/keystore.properties")
    val ciKeystore = System.getenv("KEYSTORE_FILE")
    signingConfigs {
        if (ciKeystore != null) create("release") {
            storeFile = file(ciKeystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        } else if (keystoreProps.exists()) create("release") {
            val props = Properties().apply { keystoreProps.inputStream().use { load(it) } }
            storeFile = rootProject.file("keystore/" + props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        // java.time on Android 7 (built in only from Android 8): bundled, using the phone's own time zone data.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Robolectric's own downloader can't use the build proxy; let Gradle fetch the runtime jar instead.
// Two versions of the same artifact: each needs its own configuration, or Gradle keeps only the newer one.
val robolectricRuntime14: Configuration by configurations.creating
val robolectricRuntime15: Configuration by configurations.creating
dependencies {
    robolectricRuntime14("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
    robolectricRuntime15("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
}
val copyRobolectricRuntime by tasks.registering(Copy::class) {
    from(robolectricRuntime14, robolectricRuntime15)
    into(layout.buildDirectory.dir("robolectric-deps"))
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricRuntime)
    // -PskipScreenshots runs only the logic tests (the screenshot tests take a long time).
    if (project.hasProperty("skipScreenshots")) filter { excludeTestsMatching("*ScreenshotTest") }
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-deps").get().asFile.absolutePath)
}
