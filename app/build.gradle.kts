plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val releaseTasksRequested = gradle.startParameter.taskNames.any { taskName ->
    val task = taskName.substringAfterLast(':').lowercase()
    "release" in task || task in setOf("assemble", "build", "check")
}

android {
    namespace = "com.blkfinch.pulse"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.blkfinch.pulse"
        minSdk = 34
        targetSdk = 37
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (releaseTasksRequested) {
                storeFile = file(System.getenv("PULSE_KEYSTORE_PATH")
                    ?: throw GradleException("PULSE_KEYSTORE_PATH is required for release signing"))
                keyAlias = System.getenv("PULSE_KEY_ALIAS")
                    ?: throw GradleException("PULSE_KEY_ALIAS is required for release signing")
                storePassword = System.getenv("PULSE_KEYSTORE_PASSWORD")
                    ?: throw GradleException("PULSE_KEYSTORE_PASSWORD is required for release signing")
                keyPassword = System.getenv("PULSE_KEY_PASSWORD")
                    ?: throw GradleException("PULSE_KEY_PASSWORD is required for release signing")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isDebuggable = false
        }
    }

    buildFeatures {
        compose = true
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.room.testing)

    constraints {
        // room-testing 2.8.5 reads schemas with kotlinx-serialization-json 1.8.1, but
        // androidx.savedstate pulls kotlinx-serialization-bom 1.7.3. Align both to 1.8.1 so
        // androidTest consistent resolution does not downgrade serialization-core.
        implementation(libs.kotlinx.serialization.core)
        implementation(libs.kotlinx.serialization.json)
    }
}
