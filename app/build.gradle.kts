plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    id("com.github.jk1.dependency-license-report") version "2.5"
}

import java.io.FileInputStream
import java.util.Properties

android {
    namespace = "org.tomasino.stutter"
    compileSdk = 36

    val keystorePropsFile = rootProject.file("keystore.properties")
    val releaseSigningConfig = if (keystorePropsFile.exists()) {
        val keystoreProps = Properties().apply {
            FileInputStream(keystorePropsFile).use { load(it) }
        }
        signingConfigs.create("release") {
            storeFile = file(keystoreProps["storeFile"] as String)
            storePassword = keystoreProps["storePassword"] as String
            keyAlias = keystoreProps["keyAlias"] as String
            keyPassword = keystoreProps["keyPassword"] as String
        }
    } else {
        null
    }

    defaultConfig {
        applicationId = "org.tomasino.stutter"
        minSdk = 24
        targetSdk = 36
        versionCode = 30
        versionName = "1.4.4"

        buildConfigField("boolean", "PLAYBACK_TRACE", "false")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val screenshotUiMode = providers.gradleProperty("screenshotUiMode").orNull
        if (!screenshotUiMode.isNullOrBlank()) {
            testInstrumentationRunnerArguments["uiMode"] = screenshotUiMode
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (releaseSigningConfig != null) {
                signingConfig = releaseSigningConfig
            }
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Release code that a shell can profile, for scripts/perf-run.sh. Installs beside the real app.
        create("perf") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".perf"
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "PLAYBACK_TRACE", "true")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

androidComponents {
    // The same code as release, but with tracing that needs a device.
    beforeVariants(selector().withBuildType("perf")) { it.enableUnitTest = false }
}

licenseReport {
    outputDir = layout.buildDirectory.dir("reports/dependency-license").get().asFile.path
    renderers = arrayOf(
        com.github.jk1.license.render.TextReportRenderer("licenses.txt"),
        com.github.jk1.license.render.JsonReportRenderer("licenses.json"),
    )
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)
    implementation(libs.commonmark.ext.task.list.items)
    implementation(libs.commonmark.ext.footnotes)
    implementation(libs.commonmark.ext.yaml.front.matter)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // Android ships org.json; local JVM tests need the real implementation.
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.uiautomator)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
