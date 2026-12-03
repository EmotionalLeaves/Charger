import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val versionProps = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
val appVersionName: String = versionProps.getProperty("VERSION_NAME") ?: error("VERSION_NAME missing")

// Must stay above every build of the old Python app (its codes were the CI run number, well under 1000),
// so this native app installs over it and keeps your data.
val appVersionCode: Int = 1000 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)

fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

android {
    namespace = "com.emotionalleaves.gamelibrary"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.emotionalleaves.gamelibrary"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "UPDATE_REPO", "\"EmotionalLeaves/Charger\"")
    }

    signingConfigs {
        create("release") {
            // The same key the app has always been signed with (repo secrets), so updates install over it.
            env("SIGNING_KEYSTORE_PATH")?.let { storeFile = file(it) }
            storePassword = env("SIGNING_STORE_PASSWORD")
            keyAlias = env("SIGNING_KEY_ALIAS")
            keyPassword = env("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (env("SIGNING_KEYSTORE_PATH") != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        // Release-like (minified, not debuggable, profileable) and signed with the debug key, with the demo library
        // (src/demo): what the jank workflow measures on an emulator. Never published.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }

    // The demo library seeder (adb: --ez gl_demo true) is compiled into debug and benchmark builds only; release builds
    // get a no-op (src/release), so it can never run on a real install.
    sourceSets {
        getByName("debug") { java.srcDir("src/demo/kotlin"); assets.srcDir("src/demo/assets") }
        getByName("benchmark") { java.srcDir("src/demo/kotlin"); assets.srcDir("src/demo/assets") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("user.timezone", "America/Chicago") }
        }
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/previous-compilation-data.bin")
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

val robolectricRuntime: Configuration by configurations.creating { isTransitive = false }

tasks.withType<Test>().configureEach {
    val jars = robolectricRuntime
    inputs.files(jars).withPropertyName("robolectricJars").withNormalizer(ClasspathNormalizer::class.java)
    doFirst {
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", jars.singleFile.parentFile.absolutePath)
    }
    providers.gradleProperty("gl.screens").orNull?.let { systemProperty("gl.screens", it) }
    // Optional ScreenTour configuration, e.g. -Pgl.qualifiers=w360dp-h640dp-xhdpi -Pgl.fontScale=1.3
    providers.gradleProperty("gl.qualifiers").orNull?.let { systemProperty("gl.qualifiers", it) }
    providers.gradleProperty("gl.fontScale").orNull?.let { systemProperty("gl.fontScale", it) }
    // ScreenTour in another light setting: -Pgl.brightness=light (or amoled, system).
    providers.gradleProperty("gl.brightness").orNull?.let { systemProperty("gl.brightness", it) }
    maxHeapSize = "2g"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.glance.appwidget)
    // Game trailers (Steam serves HLS streams).
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)
    implementation(libs.work.runtime)
    // Installs Compose's ahead-of-time compiled code paths for sideloaded installs: much less jank in the first minutes.
    implementation(libs.profileinstaller)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    robolectricRuntime(libs.robolectric.android.all)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
