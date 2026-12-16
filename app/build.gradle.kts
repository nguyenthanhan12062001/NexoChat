buildscript {
    dependencies {
        constraints {
            // Everything AGP pulls in for its own tooling: crypto for apksig,
            // HTTP for the SDK loader, XML for proguard, and the rest. None of
            // it reaches the app, so lifting these touches no shipped code.
            listOf(
                "org.bouncycastle:bcprov-jdk18on:1.85" to "CVE-2026-8763 and the 1.85 cert name-constraints bypass",
                "org.bouncycastle:bcpkix-jdk18on:1.85" to "aligned with bcprov",
                "org.bouncycastle:bcutil-jdk18on:1.85" to "aligned with bcprov",
                "org.jdom:jdom2:2.0.6.1" to "CVE-2021-33813",
                "org.bitbucket.b_c:jose4j:0.9.6" to "CVE-2024-29371",
                "org.apache.httpcomponents:httpclient:4.5.14" to "CVE-2020-13956",
                "org.apache.commons:commons-lang3:3.18.0" to "CVE-2025-48924",
                "com.google.guava:guava:33.7.2-jre" to "CVE-2026-102554 deserialization heap exhaustion",
            ).forEach { (gav, cve) ->
                add("classpath", gav) { because(cve) }
            }
        }
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.nexochat.an"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.nexochat.an"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        // BuildConfig fields for runtime configuration
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"\"")
        buildConfigField("boolean", "PLAY_DISTRIBUTION", "false")
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
            val keystoreFile = keystorePath?.takeIf { it.isNotBlank() }?.let { file(it) }
            val storePass = System.getenv("RELEASE_STORE_PASSWORD")
            val keyPass = System.getenv("RELEASE_KEY_PASSWORD")
            val alias = System.getenv("RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "upload"
            if (keystoreFile != null && keystoreFile.exists() && !storePass.isNullOrEmpty() && !keyPass.isNullOrEmpty()) {
                storeFile = keystoreFile
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            val releaseSigning = signingConfigs.getByName("release")
            if (releaseSigning.storeFile != null) {
                signingConfig = releaseSigning
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "2.4.10"
    }

    buildFeatures {
        buildConfig = true
        compose = true
        aidl = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1,LGPL3.0,LGPL3.0-LICENSE,NOTICE,LICENSE}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/LICENSE.md",
                "META-INF/LICENSE-notice.md",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/NOTICE.md",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Ensure AIDL compiles before Kotlin
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    val variantName = name.removePrefix("compile").removeSuffix("Kotlin")
    if (variantName.isNotEmpty()) {
        val aidlTaskName = "generate${variantName}Aidl"
        dependsOn(tasks.matching { it.name == aidlTaskName })
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.compose.bom)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.coroutines.android)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.sora.editor)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.backdrop)
    implementation(libs.documentfile)
    implementation(libs.fragment.ktx)
    implementation(libs.browser)
    implementation(libs.webkit)
    implementation(libs.security.crypto)
    implementation(libs.biometric)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    implementation(libs.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.commons.compress)
    implementation(libs.commons.net)
    implementation(libs.xz)

    // New dependencies from AndroidHarness-4.1-release reference
    implementation(libs.jsch)
    implementation(libs.javascript.engine)
    implementation(libs.materialkolor)
    implementation(libs.dhizuku.api)
    implementation(libs.libsu.core)
    implementation(libs.libsu.service)
    implementation(libs.cel)
    implementation(libs.guava)
    implementation(libs.appcompat)
    implementation(libs.bouncycastle.prov)
    implementation(libs.bouncycastle.pkix)
    implementation(libs.conscrypt)
    implementation(libs.boringssl)

    debugImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.test.core)
    debugImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)

    ksp(libs.room.compiler)

    constraints {
        implementation("com.google.guava:guava:33.7.2-jre")
        ksp("com.google.guava:guava:33.7.2-jre")
    }
}
