plugins {
    id("com.android.application") version "8.13.2"
    kotlin("android") version "2.3.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
    id("com.google.gms.google-services") version "4.6.0" apply false
    id("com.google.devtools.ksp") version "2.3.9"
    id("com.google.dagger.hilt.android") version "2.58"
    id("androidx.room") version "2.8.5"
}

if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.sangeeta.careersync.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sangeeta.careersync.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        debug {
            buildConfigField("String", "BACKEND_URL", "\"http://localhost:8080/api/me\"")
        }
        release {
            val url = providers.gradleProperty("careersyncBackendUrl").orElse("").get()
            require(url.none { it == '"' || it == '\\' || it.code < 32 }) { "Invalid careersyncBackendUrl" }
            // Opt in only for a local demo upgrade over the existing debug installation.
            if (providers.gradleProperty("careersyncDemoSigning").orNull == "true") {
                require(url.startsWith("https://")) { "The demo requires an HTTPS backend" }
                signingConfig = signingConfigs.getByName("debug")
            }
            buildConfigField("String", "BACKEND_URL", "\"$url\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation("com.google.dagger:hilt-android:2.58")
    ksp("com.google.dagger:hilt-compiler:2.58")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation(platform("com.google.firebase:firebase-bom:34.19.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.7.8")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.7.8")
}

androidComponents {
    onVariants { variant ->
        val testTask = "test${variant.name.replaceFirstChar { it.uppercaseChar() }}UnitTest"
        val manifest = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        tasks.withType<Test>().matching { it.name == testTask }.configureEach {
            inputs.file(manifest)
            doFirst {
                systemProperty("careersync.mergedManifest", manifest.get().asFile.absolutePath)
            }
        }
    }
}
