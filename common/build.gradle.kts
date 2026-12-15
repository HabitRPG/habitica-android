
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import java.io.FileInputStream
import java.util.Properties

plugins {
    id(
        libs.plugins.habitrpg.convention
            .get()
            .pluginId,
    )
    id(
        libs.plugins.android.library
            .get()
            .pluginId,
    )
    id(
        libs.plugins.kotlin.compose
            .get()
            .pluginId,
    )
}

android {
    namespace = "com.habitrpg.common.habitica"

    compileSdk =
        libs.versions.targetSdk
            .get()
            .toInt()

    defaultConfig {
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        val hrpgProps = Properties().apply { load(FileInputStream(File(projectDir.absolutePath + "/../habitica.properties"))) }
        hrpgProps.forEach { key, value -> buildConfigField("String", key as String, "\"${value}\"") }
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = true
        }
        release {
            // Optimized by the consuming app, so the app's R8 run sees the whole program
            isMinifyEnabled = false
        }
        register("debugIAP") {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.useJUnitPlatform() }
        }
        animationsDisabled = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    productFlavors {
        register("dev") {
            dimension = "buildType"
        }

        register("staff") {
            dimension = "buildType"
            buildConfigField("String", "TESTING_LEVEL", "\"staff\"")
        }

        register("setup") {
            dimension = "buildType"
            buildConfigField("String", "TESTING_LEVEL", "\"staff\"")
        }

        register("partners") {
            dimension = "buildType"
            buildConfigField("String", "TESTING_LEVEL", "\"partners\"")
        }

        register("alpha") {
            dimension = "buildType"
            buildConfigField("String", "TESTING_LEVEL", "\"alpha\"")
        }

        register("beta") {
            dimension = "buildType"
            buildConfigField("String", "TESTING_LEVEL", "\"beta\"")
        }

        register("prod") {
            dimension = "buildType"
            buildConfigField("String", "TESTING_LEVEL", "\"production\"")
        }
    }

    flavorDimensions.add("buildType")
}

kotlin {
    jvmToolchain(11)
}

// Robolectric and JUnit need a newer JVM than the one the module compiles with
tasks.withType<Test>().configureEach {
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(projects.shared)

    implementation(fileTree(mapOf("include" to listOf("*.jar"), "dir" to "libs")))

    implementation(libs.core)
    implementation(libs.core.ktx)
    implementation(libs.appcompat)

    // Markdown
    implementation(libs.bundles.markwon)

    // Image Management Library
    implementation(libs.coil)
    implementation(libs.coil.gif)
    implementation(libs.coil.okhttp)
    implementation(libs.coil.cacheControl)

    implementation(libs.navigation.common)
    implementation(libs.navigation.runtime)
    implementation(libs.recyclerview)
    implementation(libs.material)

    testImplementation(libs.bundles.test.implementation)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit4)
    testRuntimeOnly(libs.bundles.robolectric.test.runtime)
    androidTestImplementation(libs.bundles.android.test.implementation)

    implementation(libs.activity.compose)
    implementation(libs.runtime.livedata)
    implementation(libs.compose.animation)
    implementation(libs.ui.tooling)
    implementation(libs.material3)
}
