import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "org.orynnx.outerview"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "org.orynnx.outerview"
        minSdk = 36
        targetSdk = 36
        versionCode = 15
        versionName = "4.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // OuterView currently ships a Chinese UI; do not package unused locale
    // resources from Compose/Miuix dependencies.
    androidResources {
        localeFilters += setOf("zh", "zh-rCN")
    }

    buildTypes {
        debug { versionNameSuffix = "-dev" }
        release {
            // Release artifacts must use the shrinker and resource optimization;
            // the debug variant is reserved for local/device iteration.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    sourceSets {
        named("main") {
            assets.directories.add(rootProject.file("LICENSES").absolutePath)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
    }
}

dependencies {
    implementation(project(":core"))
    compileOnly(libs.rovo89.xposed.api)
    ksp(libs.yukihookapi.ksp.xposed)
    implementation(libs.yukihookapi)
    implementation(libs.smali.dexlib2)
    implementation(libs.kavaref.core)
    implementation(libs.kavaref.extension)

    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.icons)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.blur)
    implementation(libs.androidx.compose.icons)
    implementation(libs.miuix.preference.android)
    implementation(libs.gson)

    testImplementation(libs.junit)
}

// Miuix's dynamic-color runtime declares Poko annotations transitively. They are
// compile-time annotations only and are not needed by the app at runtime.
configurations.configureEach {
    exclude(group = "dev.drewhamilton.poko", module = "poko-annotations")
}
