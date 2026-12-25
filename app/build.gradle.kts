import com.android.build.api.artifact.SingleArtifact
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val gecko = "162.0.20261218144139"

android {
    namespace = "app.pineapple"
    ndkVersion = "29.0.14206865"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.pineapple"
        minSdk = 29
        targetSdk = 36
        versionCode = 11
        versionName = "0.7.0"
    }
    // One engine binary per APK: -Pabi=x86_64 builds for emulators.
    val abi = providers.gradleProperty("abi").getOrElse("arm64-v8a")
    defaultConfig { ndk { abiFilters += abi } }
    dependencies { "implementation"("org.mozilla.geckoview:geckoview-$abi:$gecko") }

    signingConfigs {
        System.getenv("PINEAPPLE_KEYSTORE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("PINEAPPLE_KEYSTORE_PASSWORD")
                keyAlias = "pineapple"
                keyPassword = System.getenv("PINEAPPLE_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    // Compressed in the APK (half the download), extracted at install so startup maps them directly.
    packaging { jniLibs { useLegacyPackaging = true } }
    // The default pattern drops folders starting with "_", which would lose uBlock's _locales.
    androidResources { ignoreAssetsPattern = "!.git:!.DS_Store" }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

/** Downloads the official signed uBlock Origin build and unpacks it as a bundled extension. */
abstract class FetchUblock : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction
    fun run() {
        val v = version.get()
        val bytes = URI("https://github.com/gorhill/uBlock/releases/download/$v/uBlock0_$v.firefox.signed.xpi").toURL().readBytes()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(hash == sha256.get()) { "uBlock Origin $v has checksum $hash" }
        val root = out.get().asFile.resolve("ublock").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.filter { !it.isDirectory && !it.name.startsWith("META-INF/") }.forEach { e ->
                val f = root.resolve(e.name).canonicalFile
                check(f.path.startsWith(root.canonicalPath + File.separator))
                f.parentFile.mkdirs()
                f.outputStream().use { zip.copyTo(it) }
            }
        }
    }
}
val fetchUblock = tasks.register<FetchUblock>("fetchUblock") {
    version = "1.78.2"
    sha256 = "8e2ab7a53250b3543318fe5bf98c5017333296b5d24d6070add67142818d10fe"
}
androidComponents { onVariants { it.sources.assets?.addGeneratedSourceDirectory(fetchUblock, FetchUblock::out) } }

/** Compiles `native/` for the phone. Needs Rust with the Android target: see the README. */
abstract class BuildRust @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val source: ConfigurableFileCollection
    @get:Internal abstract val crate: DirectoryProperty
    @get:Internal abstract val target: DirectoryProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:Input abstract val abi: Property<String>
    @get:Input abstract val api: Property<Int>
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction
    fun run() {
        val triple = (if (abi.get() == "arm64-v8a") "aarch64" else "x86_64") + "-linux-android"
        val tools = ndk.get().asFile.resolve("toolchains/llvm/prebuilt").listFiles()!!.first { it.isDirectory }.resolve("bin")
        exec.exec {
            workingDir = crate.get().asFile
            environment("CARGO_TARGET_${triple.uppercase().replace('-', '_')}_LINKER", tools.resolve("$triple${api.get()}-clang").path)
            commandLine("cargo", "build", "--release", "--locked", "--quiet", "--target", triple, "--target-dir", target.get().asFile.path)
        }
        target.get().file("$triple/release/libpineapple.so").asFile.copyTo(out.get().asFile.resolve("${abi.get()}/libpineapple.so"), true)
    }
}
val phoneAbi = providers.gradleProperty("abi").orElse("arm64-v8a")
val buildRust = tasks.register<BuildRust>("buildRust") {
    crate = rootDir.resolve("native")
    source.from(fileTree(rootDir.resolve("native")) { include("src/**", "Cargo.*", "rust-toolchain.toml") })
    target = layout.buildDirectory.dir("rust")
    ndk = androidComponents.sdkComponents.ndkDirectory
    abi = phoneAbi
    api = 29
}

/** The same library in Blood, for phones only: see docs/specs/blood-search.md. */
abstract class BuildBlood @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val source: ConfigurableFileCollection
    @get:Internal abstract val script: RegularFileProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction
    fun run() { exec.exec {
        environment("ANDROID_NDK_HOME", ndk.get().asFile.path)
        commandLine(script.get().asFile.path, "android-arm64", out.get().asFile.resolve("arm64-v8a/libpineapple.so").path)
    } }
}
val buildBlood = tasks.register<BuildBlood>("buildBlood") {
    source.from(fileTree(rootDir.resolve("native")) { include("blood/src/**", "blood/package.blood", "blood/build.sh", "check.sh") })
    script = rootDir.resolve("native/blood/build.sh")
    ndk = androidComponents.sdkComponents.ndkDirectory
}
val inBlood = providers.gradleProperty("native").orNull == "blood" && phoneAbi.get() == "arm64-v8a"

/** `History.kt` hides a library that won't load, so a missing or unexpected one has to stop the build. */
abstract class CheckNative @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputDirectory abstract val apks: DirectoryProperty
    @get:Input abstract val abi: Property<String>
    @get:Input abstract val language: Property<String>
    @get:InputFile abstract val script: RegularFileProperty
    @get:Internal abstract val ndk: DirectoryProperty

    @TaskAction
    fun run() = apks.get().asFile.walk().filter { it.extension == "apk" }.toList().also { check(it.isNotEmpty()) { "No APK was built" } }.forEach { apk ->
        val library = temporaryDir.resolve("libpineapple.so")
        ZipFile(apk).use { zip ->
            val found = zip.entries().asSequence().filter { it.name.endsWith("/libpineapple.so") }.toList()
            check(found.map { it.name } == listOf("lib/${abi.get()}/libpineapple.so")) { "${apk.name} should hold one libpineapple.so but has $found" }
            zip.getInputStream(found.single()).use { from -> library.outputStream().use { from.copyTo(it) } }
        }
        if (abi.get() == "arm64-v8a") exec.exec {
            environment("ANDROID_NDK_HOME", ndk.get().asFile.path)
            commandLine(script.get().asFile.path, language.get(), library.path)
        }
    }
}
androidComponents { onVariants { variant ->
    if (inBlood) variant.sources.jniLibs?.addGeneratedSourceDirectory(buildBlood, BuildBlood::out)
    else variant.sources.jniLibs?.addGeneratedSourceDirectory(buildRust, BuildRust::out)
    val name = variant.name.replaceFirstChar { it.uppercase() }
    val checkNative = tasks.register<CheckNative>("check${name}Native") {
        apks = variant.artifacts.get(SingleArtifact.APK)
        abi = phoneAbi
        language = if (inBlood) "blood" else "rust"
        script = rootDir.resolve("native/check.sh")
        ndk = androidComponents.sdkComponents.ndkDirectory
    }
    tasks.matching { it.name == "assemble$name" }.configureEach { dependsOn(checkNative) }
} }

dependencies {
    implementation(project(":core"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    // The engine already ships these; declaring them only makes their API visible.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.12.0")
}
