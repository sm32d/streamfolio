import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.android.legacy.kapt)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)

}

kapt {
    arguments {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

android {
    namespace = "uk.sume.streamfolio"
    compileSdk = 36

    // Release signing is optional: set STREAMFOLIO_KEYSTORE_PATH, STREAMFOLIO_KEYSTORE_PASSWORD,
    // STREAMFOLIO_KEY_ALIAS and STREAMFOLIO_KEY_PASSWORD (or the same four values as keystorePath,
    // keystorePassword, keyAlias, keyPassword in a git-ignored keystore.properties at the repo root).
    // When they are missing, assembleRelease and bundleRelease still build, but unsigned.
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun signingValue(env: String, prop: String): String? =
        System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)
    val releaseKeystorePath = signingValue("STREAMFOLIO_KEYSTORE_PATH", "keystorePath")
    if (releaseKeystorePath != null && signingValue("STREAMFOLIO_KEYSTORE_PASSWORD", "keystorePassword") != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = signingValue("STREAMFOLIO_KEYSTORE_PASSWORD", "keystorePassword")
                keyAlias = signingValue("STREAMFOLIO_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("STREAMFOLIO_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "uk.sume.streamfolio"
        minSdk = 26
        targetSdk = 36
        versionCode = 30
        versionName = "1.6.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // Installs next to the Play/release build (which is signed with a different key).
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Release candidate: the release build (minified, not debuggable) for testing on a device.
        // It installs next to the debug and release apps and is signed with the debug key, so it is
        // never a build to publish.
        create("rc") {
            initWith(getByName("release"))
            applicationIdSuffix = ".rc"
            versionNameSuffix = "-rc"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    lint {
        // Existing findings (4 errors on 2026-12-11) are recorded here so CI fails only on NEW issues.
        // Regenerate with ./gradlew updateLintBaseline after fixing some of them.
        baseline = file("lint-baseline.xml")
    }
    sourceSets {
        // Exported Room schemas, so MigrationTestHelper can create old-version databases in androidTest.
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
}

// CI passes -PskipLiveFeedTests so the unit-test run never depends on third-party publisher sites.
// These three tests fetch the real curated feeds; run them on demand (see docs/09-testing-and-quality.md).
tasks.withType<Test>().configureEach {
    if (project.hasProperty("skipLiveFeedTests")) {
        filter {
            excludeTestsMatching("uk.sume.news.DefaultFeedsTest.allDefaultFeedsShouldReturnArticles")
            excludeTestsMatching("uk.sume.news.DefaultFeedsTest.noFeedShouldRedirectToCleartextHttp")
            excludeTestsMatching("uk.sume.news.DefaultFeedsTest.noFeedShouldBeEmpty")
        }
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    
    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    kapt(libs.androidx.room.compiler)
    
    // Navigation & Image Loading
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.media)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    
    // Parsing & Networking
    implementation(libs.jsoup)
    implementation(libs.okhttp)
    
    // On-Device GenAI Summarization (Gemini Nano via AICore)
    implementation("com.google.mlkit:genai-summarization:1.0.0-beta1")
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    
    // WorkManager Background Sync
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Installs the checked-in Baseline Profile (generated by :baselineprofile) so ART compiles
    // the app's hot paths ahead-of-time instead of interpreting/JIT-warming them on first run.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation("xmlpull:xmlpull:1.1.3.4a")
    testImplementation("xpp3:xpp3:1.1.4c")
    // Real org.json for JVM unit tests (android.jar only ships non-functional stubs).
    testImplementation("org.json:json:20231013")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(libs.androidx.room.testing)
    // room-testing needs serialization 1.8.1, and androidTest is held to the version the debug app resolves.
    constraints { debugImplementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.8.1") }
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
