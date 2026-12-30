import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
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

val desktopOsName = System.getProperty("os.name").lowercase(Locale.ROOT)
val desktopArm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
val desktopMac = desktopOsName.startsWith("mac")
val desktopWindows = desktopOsName.startsWith("win")
val desktopArchitecture = if (desktopArm) "arm64" else "x64"
val desktopPlatform = when {
    desktopMac -> "macos"
    desktopWindows && !desktopArm -> "windows"
    desktopOsName.startsWith("linux") -> "linux"
    else -> error("Unsupported desktop build host: " + System.getProperty("os.name") + " " + System.getProperty("os.arch"))
}
val cefPlatform = (if (desktopMac) "macosx" else desktopPlatform) + "-" + if (desktopArm) "arm64" else "amd64"
val sherpaNativePlatform = when (desktopPlatform) {
    "macos" -> if (desktopArm) "osx-aarch64" else "osx-x64"
    "windows" -> "win-x64"
    else -> if (desktopArm) "linux-aarch64" else "linux-x64"
}
val sherpaNativeHash = when (sherpaNativePlatform) {
    "osx-aarch64" -> "42e272180c8836127f024f3335d7afcdfb30fe0164b78330d5d449034e34ce34"
    "osx-x64" -> "9190c28951d85efdbd376bae6b6dff12993311ad605945289e8459bf9c886a96"
    "linux-x64" -> "30c93b59381113f9c20aedbbf9fc1ad399158f6bc03dddc0f8934a6e28e069ba"
    "linux-aarch64" -> "5123d2e48ae1a7ce82ba89ce153906c651bf418a63db2f7dff82265e6d49c104"
    else -> "33fbdbd5410e9ba9bdda94aa164ec8f7825bb49246420d8ce9bdd88219d97039"
}

fun downloadVerified(url: String, destination: File, expectedHash: String) {
    fun verify(file: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        check(digest.digest().joinToString("") { "%02x".format(it) } == expectedHash) {
            "SHA-256 mismatch for ${destination.name}"
        }
    }
    if (destination.isFile) {
        verify(destination)
        return
    }
    destination.parentFile.mkdirs()
    val part = destination.resolveSibling(destination.name + ".part")
    try {
        URI(url).toURL().openConnection().apply {
            connectTimeout = 30_000
            readTimeout = 60_000
        }.getInputStream().use { input -> part.outputStream().use(input::copyTo) }
        verify(part)
        Files.move(part.toPath(), destination.toPath())
    } finally { part.delete() }
}

val sherpaJvmFiles = mapOf(
    "sherpa-onnx-jvm-1.13.8.jar" to "77b7b047fade4eadada96b568eb92615049aaf1dc317c7244e46c1ea38b9a63b",
    "sherpa-onnx-native-lib-$sherpaNativePlatform-1.13.8.jar" to sherpaNativeHash,
).mapKeys { (name, _) -> layout.projectDirectory.file("libs/$name").asFile }
val downloadSherpaJvm by tasks.registering {
    outputs.files(sherpaJvmFiles.keys)
    doLast {
        sherpaJvmFiles.forEach { (file, hash) ->
            downloadVerified("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/${file.name}", file, hash)
        }
    }
}
val desktopResources = layout.buildDirectory.dir("desktopResources")
val llamaDirectory = desktopResources.map { it.dir("$desktopPlatform-$desktopArchitecture/llama") }
val downloadDesktopLlama by tasks.registering {
    // llama.cpp publishes no Intel Mac build; there the app hides the offline assistant.
    onlyIf { !desktopMac || desktopArm }
    outputs.dir(llamaDirectory)
    doLast {
        val (archive, hash) = when {
            desktopMac && desktopArm -> "macos-arm64.tar.gz" to "39eb218b6bc096a6697427407d19c45969eb9e2f7eb4e1d1bb767f7807746c0a"
            desktopWindows -> "win-vulkan-x64.zip" to "3fcf65cb3fcf67e4d8f5aef195891af0b5f789bd2da34deddda16f36cd773b05"
            desktopArm -> "ubuntu-vulkan-arm64.tar.gz" to "eee926fc11d1ca41446ff7be91ed1aabf872b8d7d5ab72085a4e0c582c5c8b55"
            else -> "ubuntu-vulkan-x64.tar.gz" to "e5cccb60b9e434a8a45cd838684c584ea2aa761d6d855e194241283645d9095d"
        }
        val name = "llama-b13638-bin-$archive"
        val downloaded = layout.buildDirectory.file("desktopDownloads/$name").get().asFile
        downloadVerified("https://github.com/ggml-org/llama.cpp/releases/download/b13638/$name", downloaded, hash)
        val stage = temporaryDir.resolve("unpacked").apply { deleteRecursively(); mkdirs() }
        if (desktopWindows) copy { from(zipTree(downloaded)); into(stage) }
        else {
            // Let the host tar retain executable modes and resolve versioned libraries.
            val extract = ProcessBuilder("tar", "-xzf", downloaded.absolutePath, "-C", stage.absolutePath)
                .inheritIO().start()
            check(extract.waitFor() == 0) { "Could not unpack $name" }
        }
        val target = llamaDirectory.get().asFile
        target.deleteRecursively()
        target.mkdirs()
        stage.walkTopDown().filter { it.isFile }.forEach { input ->
            val output = target.resolve(input.name)
            check(!output.exists()) { "Duplicate llama.cpp resource: ${input.name}" }
            // Compose's resource copier does not guarantee that link targets survive.
            Files.copy(input.toPath().toRealPath(), output.toPath(), StandardCopyOption.COPY_ATTRIBUTES)
        }
        check(target.resolve(if (desktopWindows) "llama-server.exe" else "llama-server").isFile) {
            "llama-server is missing from $name"
        }
    }
}

val desktopMetadata = layout.buildDirectory.dir("generated/desktopMetadata")
val googleClientJson = providers.environmentVariable("ZABANKHAN_DESKTOP_GOOGLE_CLIENT_JSON")
val googleClientFile = file(System.getProperty("user.home")).resolve(".config/zabankhan/google-desktop-client.json")
val desktopVersion = providers.gradleProperty("APP_VERSION_NAME")
val runtimeIcon = layout.projectDirectory.file("desktop-icons/zabankhan.png")
val grammarFont = layout.projectDirectory.file("src/commonMain/composeResources/font/vazirmatn_regular.ttf")
val generateDesktopMetadata by tasks.registering {
    outputs.dir(desktopMetadata)
    inputs.property("appVersion", desktopVersion)
    inputs.files(runtimeIcon, grammarFont)
    // Keep the OAuth JSON out of Gradle's input history and cache.
    outputs.upToDateWhen { false }
    doLast {
        val directory = desktopMetadata.get().asFile.apply { mkdirs() }
        directory.resolve("desktop-version.txt").writeText(desktopVersion.get())
        runtimeIcon.asFile.copyTo(directory.resolve("desktop-icon.png"), overwrite = true)
        grammarFont.asFile.copyTo(directory.resolve("desktop-grammar.ttf"), overwrite = true)
        val json = googleClientJson.orNull ?: googleClientFile.takeIf(File::isFile)?.readText()
        val properties = Properties()
        if (json != null) {
            val client = runCatching {
                val root = groovy.json.JsonSlurper().parseText(json) as Map<*, *>
                root["installed"] as Map<*, *>
            }.getOrNull()
            val id = client?.get("client_id") as? String
            val secret = client?.get("client_secret") as? String
            require(!id.isNullOrBlank() && !secret.isNullOrBlank()) { "Invalid Google desktop OAuth client JSON" }
            properties.setProperty("client_id", id)
            properties.setProperty("client_secret", secret)
        }
        directory.resolve("google-oauth.properties").outputStream().use { if (json != null) properties.store(it, null) }
    }
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmShared") {
                withAndroidTarget()
                withJvm()
            }
        }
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
        named("desktopMain") {
            resources.srcDir(generateDesktopMetadata)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.ktor.client.okhttp)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
                implementation("io.github.kdroidfilter:composemediaplayer:0.8.7")
                implementation("org.apache.pdfbox:pdfbox:2.0.33")
                // Not 0.3.45: its macOS library lacks vosk_recognizer_set_grm, so no recognizer loads there.
                implementation("com.alphacephei:vosk:0.3.38")
                implementation("javazoom:jlayer:1.0.1")
                implementation("com.github.javakeyring:java-keyring:1.0.4")
                implementation("org.apache.commons:commons-compress:1.28.0")
                implementation("me.friwi:jcefmaven:152.0.6")
                runtimeOnly("me.friwi:jcef-natives-$cefPlatform:jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83")
                implementation(files(sherpaJvmFiles.keys).builtBy(downloadSherpaJvm))
            }
        }
        named("desktopTest") {
            resources.srcDir("src/iosTest/resources")
            dependencies {
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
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
            // -PreleaseAbi=arm64-v8a builds the smaller single-ABI APK.
            ndk { abiFilters += providers.gradleProperty("releaseAbi").orNull?.let(::listOf) ?: listOf("arm64-v8a", "armeabi-v7a") }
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
    listOf("kspAndroid", "kspIosArm64", "kspIosSimulatorArm64", "kspDesktop").forEach { add(it, libs.room.compiler) }
    // Google sign-in for Drive backup ships only in the Play flavour.
    add("playImplementation", "com.google.android.gms:play-services-auth:21.4.0")
    // Google ID token for the league.
    add("playImplementation", "androidx.credentials:credentials:1.5.0")
    add("playImplementation", "androidx.credentials:credentials-play-services-auth:1.5.0")
    add("playImplementation", "com.google.android.libraries.identity.googleid:googleid:1.1.1")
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
// Tests must never open the data of the app installed on this computer.
tasks.withType<Test>().matching { it.name == "desktopTest" }.configureEach {
    systemProperty("zabankhan.home", layout.buildDirectory.dir("desktop-test-home").get().asFile.absolutePath)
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


// scripts/install.sh mac debug: a second app beside the real one, with its own data folder.
val desktopDev = providers.gradleProperty("zabankhanDesktopDev").isPresent
compose.desktop.application {
    mainClass = "com.ziaee.zabankhan.DesktopMainKt"
    buildTypes.release.proguard.isEnabled.set(false)
    jvmArgs(
        "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
        "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED",
    )
    if (desktopMac) jvmArgs(
        "--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED",
        "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED",
    )
    if (desktopDev) jvmArgs("-Dzabankhan.home=" + System.getProperty("user.home") + "/Library/Application Support/Zabankhan Dev")
    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
        packageName = if (desktopDev) "Zabankhan Dev" else "Zabankhan"
        packageVersion = desktopVersion.get()
        vendor = "Abolfazl Ziaee Mehr"
        includeAllModules = true
        appResourcesRootDir.set(desktopResources)
        fileAssociation("application/pdf", "pdf", "PDF document")
        fileAssociation("application/epub+zip", "epub", "EPUB book")
        fileAssociation("text/plain", "txt", "Text document")
        fileAssociation("text/markdown", "md", "Markdown document")
        macOS {
            bundleID = if (desktopDev) "com.ziaee.zabankhan.debug" else "com.ziaee.zabankhan"
            // Chromium, which plays the videos, needs macOS 13.
            minimumSystemVersion = "13.0"
            iconFile.set(project.file("desktop-icons/zabankhan.icns"))
            // Without the audio-input entitlement macOS gives the signed app silence and never asks for permission.
            entitlementsFile.set(project.file("desktop-entitlements.plist"))
            runtimeEntitlementsFile.set(project.file("desktop-entitlements.plist"))
            infoPlist {
                extraKeysRawXml = """
                    <key>NSMicrophoneUsageDescription</key>
                    <string>Zabankhan uses the microphone for pronunciation practice and dictation.</string>
                """.trimIndent()
            }
        }
        windows {
            iconFile.set(project.file("desktop-icons/zabankhan.ico"))
            menu = true
            shortcut = true
            upgradeUuid = "54de4cb3-87be-45e9-8a8c-495da573a79b"
        }
        linux {
            iconFile.set(project.file("desktop-icons/zabankhan.png"))
            packageName = "zabankhan"
        }
    }
}
// Built by scripts/build-llama-compat.sh; without it the package has no offline assistant before Ubuntu 22.04.
val copyLlamaCompat by tasks.registering(Sync::class) {
    onlyIf { desktopPlatform == "linux" }
    from(layout.buildDirectory.dir("llamaCompat"))
    into(desktopResources.map { it.dir("$desktopPlatform-$desktopArchitecture/llama-compat") })
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(downloadDesktopLlama, copyLlamaCompat) }
// Packaging copies resources without their executable bit, which would hide the offline assistant once installed.
tasks.matching { it.name == "createDistributable" }.configureEach {
    doLast {
        fileTree(layout.buildDirectory.dir("compose/binaries/main/app")) { include("**/resources/llama/*", "**/resources/llama-compat/*") }
            .filterNot { it.name == "LICENSE" }.forEach { it.setExecutable(true, false) }
    }
}
// jpackage builds the deb from its own copy of the resources, so the bit is restored inside the package.
tasks.matching { it.name == "packageDeb" }.configureEach {
    doLast {
        fun run(vararg command: String) =
            check(ProcessBuilder(*command).inheritIO().start().waitFor() == 0) { "Failed: ${command.joinToString(" ")}" }
        fileTree(layout.buildDirectory.dir("compose/binaries/main/deb")) { include("*.deb") }.forEach { deb ->
            val root = temporaryDir.resolve("deb").apply { deleteRecursively() }
            run("dpkg-deb", "-R", deb.path, root.path)
            val servers = root.walkTopDown().filter { it.name == "llama-server" }.toList()
            check(servers.isNotEmpty() && servers.all { it.setExecutable(true, false) }) { "Could not make llama-server executable" }
            // jpackage's script calls xdg-desktop-menu, which fails on systems without a legacy menu folder and
            // aborts the whole installation. The menu entry is shipped as a normal file instead.
            root.walkTopDown().single { it.name == "zabankhan-Zabankhan.desktop" }
                .copyTo(root.resolve("usr/share/applications/zabankhan-Zabankhan.desktop"))
            listOf("postinst", "prerm").map { root.resolve("DEBIAN/$it") }.forEach { script ->
                val lines = script.readLines()
                check(lines.any { it.startsWith("xdg-desktop-menu ") }) { "Unexpected ${script.name}" }
                script.writeText(lines.filterNot { it.startsWith("xdg-desktop-menu ") }
                    .joinToString("\n", postfix = "\n") { if (it.startsWith("xdg-mime ")) "$it || true" else it })
            }
            // The built-in browser is downloaded on first start, so jpackage cannot see which libraries it needs.
            // Ubuntu 24.04 also offers an incomplete substitute under the name libasound2; the version rules it out.
            val control = root.resolve("DEBIAN/control")
            val browser = "libatk-bridge2.0-0, libatk1.0-0, libcairo2, libcups2, libdbus-1-3, libdrm2, libgbm1, libglib2.0-0, " +
                "libgtk-3-0, libnspr4, libnss3, libpango-1.0-0, libxcomposite1, libxdamage1, libxfixes3, libxkbcommon0, libxrandr2"
            check(control.readLines().any { it.startsWith("Depends:") && "libasound2," in it && "libssl3," in it }) { "Unexpected dependencies" }
            control.writeText(control.readLines().joinToString("\n", postfix = "\n") {
                if (it.startsWith("Depends:")) it.trim().replace("libasound2,", "libasound2t64 | libasound2 (>= 1.0.17),")
                    // Only the llama.cpp build for newer systems uses OpenSSL 3; Ubuntu 20.04 does not have it.
                    .replace("libssl3,", "libssl3 | libssl1.1,") + ", $browser" else it
            })
            // Newer systems compress with zstd by default, which dpkg on Debian 11 cannot read.
            run("dpkg-deb", "--root-owner-group", "-Zxz", "-b", root.path, deb.path)
            root.deleteRecursively()
        }
    }
}
