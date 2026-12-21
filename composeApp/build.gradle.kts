import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.api.attributes.Usage
import org.gradle.api.tasks.testing.Test
import java.net.URI
import java.net.URL
import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val sherpaAar = layout.projectDirectory.file("libs/sherpa-onnx-1.13.8.aar")
val downloadSherpaAar by tasks.registering {
    outputs.file(sherpaAar)
    doLast {
        val target = sherpaAar.asFile
        if (!target.exists()) {
            target.parentFile.mkdirs()
            val part = target.resolveSibling(target.name + ".part")
            URL("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar").openStream().use { input -> part.outputStream().use(input::copyTo) }
            part.renameTo(target)
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(sherpaAar.asFile.readBytes()).joinToString("") { "%02x".format(it) }
        check(hash == "633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96") { "sherpa-onnx AAR SHA-256 mismatch: $hash" }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(downloadSherpaAar) }

kotlin {
    // litertlm 0.21.0 is compiled with Kotlin 2.4 metadata; our compiler is 2.2.
    compilerOptions { freeCompilerArgs.add("-Xskip-metadata-version-check") }
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            implementation("com.squareup.okio:okio:3.9.1")
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation("org.jetbrains.compose.ui:ui-backhandler:${libs.versions.compose.multiplatform.get()}")
            implementation(compose.components.resources)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.runtime.compose)
            implementation(libs.navigation.compose)
            implementation(libs.room.runtime)
            implementation(libs.sqlite.bundled)
            implementation(libs.datastore.preferences)
            implementation(libs.ktor.client.core)
            implementation("io.ktor:ktor-client-websockets:${libs.versions.ktor.get()}")
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
        }
        androidMain.dependencies {
            implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
            implementation("org.apache.commons:commons-compress:1.27.1")
            implementation(files("libs/sherpa-onnx-1.13.8.aar"))
            // Apache-2.0 Vosk native runtime, shared; language models download separately (~40 MB).
            implementation("com.alphacephei:vosk-android:0.3.47")
            implementation("androidx.work:work-runtime-ktx:2.10.1")
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.ui)
            implementation(libs.androidx.activity.compose)
            implementation(libs.pdfbox.android)
            implementation(libs.mlkit.text.recognition)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidUnitTest.dependencies {
            implementation("androidx.test:core-ktx:1.6.1")
            implementation("org.robolectric:robolectric:4.14.1")
        }
        iosTest.dependencies {
            @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
            implementation(compose.uiTest)
        }
    }
}

val feedbackEndpoint = providers.environmentVariable("ZABANKHAN_FEEDBACK_ENDPOINT")
    .getOrElse("").trim().takeIf { it.isNotEmpty() }?.let { value ->
        val uri = URI(value)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null) {
            "ZABANKHAN_FEEDBACK_ENDPOINT must be an HTTPS URL without credentials, a query, or a fragment"
        }
        uri.toASCIIString()
    }.orEmpty()

android {
    buildFeatures { buildConfig = true }
    namespace = "com.ziaee.zabankhan"
    providers.gradleProperty("zabankhanDictionaryPreviewAssets").orNull?.let { directory ->
        sourceSets.getByName("debug").assets.srcDir(file(directory))
    }
    compileSdk = 36
    defaultConfig {
        applicationId = "com.ziaee.zabankhan"
        buildConfigField("String", "FEEDBACK_ENDPOINT", "\"$feedbackEndpoint\"")
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("APP_VERSION_CODE").get().toInt()
        versionName = providers.gradleProperty("APP_VERSION_NAME").get()
    }
    val signingPropsFile = file(providers.gradleProperty("zabankhanSigningProps").getOrElse(
        "${System.getProperty("user.home")}/.android/zabankhan-release.properties"
    ))
    if (signingPropsFile.exists()) {
        val props = Properties().apply { signingPropsFile.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Debug and release are signed with different keys, so each needs its own signature permission.
            manifestPlaceholders["dictionaryPermission"] = "com.ziaee.zabankhan.permission.DICTIONARY_FILES_DEBUG"
            versionNameSuffix = "-dev"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            manifestPlaceholders["dictionaryPermission"] = "com.ziaee.zabankhan.permission.DICTIONARY_FILES"
            isMinifyEnabled = true
            isShrinkResources = true
            // Phones are ARM; x86 libs only serve the emulator (debug) and doubled the APK size.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    flavorDimensions += "store"
    productFlavors {
        // play: may use Google Play services (Drive backup).
        create("play") { dimension = "store" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Shared Compose runtime tests use Android Trace markers without a device runtime.
    testOptions.unitTests.isReturnDefaultValues = true
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    listOf("kspAndroid", "kspIosArm64", "kspIosSimulatorArm64").forEach { add(it, libs.room.compiler) }
    // Google sign-in for Drive backup ships only in the Play flavour.
    add("playImplementation", "com.google.android.gms:play-services-auth:21.4.0")
}

// Android's SQLite AAR contains device JNI libraries. Unit tests need the host
// loader and native library; keep this configuration out of every APK dependency graph.
val sqliteHostTestRuntime by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
}
dependencies {
    add(sqliteHostTestRuntime.name, "androidx.sqlite:sqlite-bundled-jvm:${libs.versions.sqlite.get()}")
}
tasks.withType<Test>().matching { it.name.endsWith("UnitTest") }.configureEach {
    inputs.files(sqliteHostTestRuntime)
    // AGP assigns the final unit-test classpath after task configuration.
    // Prepend at execution time so the host loader wins over the Android one.
    doFirst { classpath = files(sqliteHostTestRuntime) + classpath }
}

compose.resources {
    packageOfResClass = "com.ziaee.zabankhan.resources"
}

// iOS simulator tests read fixtures from the host filesystem (simctl forwards SIMCTL_CHILD_* vars).
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
    environment("SIMCTL_CHILD_PDF_FIXTURE", file("src/iosTest/resources/fr-sample.pdf").absolutePath)
}

// Keep stdlib/reflect at the project Kotlin version; litertlm pulls 2.4.0 transitively.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name in setOf("kotlin-stdlib", "kotlin-reflect", "kotlin-stdlib-jdk7", "kotlin-stdlib-jdk8"))
            useVersion(libs.versions.kotlin.get())
    }
}
