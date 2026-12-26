import java.io.ByteArrayOutputStream
import java.net.URI
import java.security.MessageDigest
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
        versionCode = 20
        versionName = "0.13.0"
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true }
    // Compressed in the APK (half the download), extracted at install so startup maps them directly.
    packaging { jniLibs { useLegacyPackaging = true } }
    // The default pattern drops folders starting with "_", which would lose uBlock's _locales.
    androidResources {
        ignoreAssetsPattern = "!.git:!.DS_Store"
        // The engine reads omni.ja in every process it starts. Compressed, each one first unpacks all of it into memory.
        noCompress += "ja"
    }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Android only updates an app signed with the same key, so a release with any other key would strand everyone who installs it.
val signed = System.getenv("PINEAPPLE_KEYSTORE") != null && System.getenv("PINEAPPLE_KEYSTORE_PASSWORD") != null
val tryout = providers.gradleProperty("unsigned").isPresent
tasks.matching { it.name == "packageRelease" }.configureEach {
    doFirst { check(signed || tryout) { "Set PINEAPPLE_KEYSTORE and PINEAPPLE_KEYSTORE_PASSWORD to sign the release, or pass -Punsigned to build one that can't be installed" } }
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
val buildRust = tasks.register<BuildRust>("buildRust") {
    crate = rootDir.resolve("native")
    source.from(fileTree(rootDir.resolve("native")) { include("src/**", "Cargo.*") })
    target = layout.buildDirectory.dir("rust")
    ndk = androidComponents.sdkComponents.ndkDirectory
    abi = providers.gradleProperty("abi").orElse("arm64-v8a")
    api = 29
}
androidComponents { onVariants { it.sources.jniLibs?.addGeneratedSourceDirectory(buildRust, BuildRust::out) } }

/** Compiles whisper.cpp, which listens on the phone. Twice for ARM: once for any chip, once for the faster ones. */
abstract class BuildWhisper @Inject constructor(private val exec: ExecOperations, private val files: FileSystemOperations, private val archives: ArchiveOperations) : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val glue: DirectoryProperty
    @get:Internal abstract val work: DirectoryProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:Input abstract val abi: Property<String>
    @get:Input abstract val api: Property<Int>
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction
    fun run() {
        val w = work.get().asFile.apply { mkdirs() }; val v = version.get(); val pack = w.resolve("$v.tar.gz")
        fun hash() = MessageDigest.getInstance("SHA-256").digest(pack.readBytes()).joinToString("") { "%02x".format(it) }
        if (!pack.exists() || hash() != sha256.get()) pack.writeBytes(URI("https://github.com/ggml-org/whisper.cpp/archive/refs/tags/v$v.tar.gz").toURL().readBytes())
        check(hash() == sha256.get()) { "whisper.cpp $v has checksum ${hash()}" }
        files.sync { from(archives.tarTree(archives.gzip(pack))); into(w.resolve("source")) }
        files.delete { delete(out) }
        for ((name, flags) in listOf("hear" to "") + if (abi.get() == "arm64-v8a") listOf("hear_fast" to "-march=armv8.2-a+dotprod+fp16") else emptyList()) {
            val b = w.resolve("${abi.get()}-$name")
            exec.exec { commandLine("cmake", "-S", glue.get().asFile.path, "-B", b.path, "-DCMAKE_TOOLCHAIN_FILE=${ndk.get().asFile}/build/cmake/android.toolchain.cmake", "-DANDROID_ABI=${abi.get()}", "-DANDROID_PLATFORM=${api.get()}", "-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release", "-DWHISPER=${w.resolve("source/whisper.cpp-$v")}", "-DNAME=$name", "-DCMAKE_C_FLAGS=$flags", "-DCMAKE_CXX_FLAGS=$flags"); standardOutput = ByteArrayOutputStream() }
            exec.exec { commandLine("cmake", "--build", b.path, "-j", "4", "--target", name); standardOutput = ByteArrayOutputStream() }
            b.resolve("lib$name.so").copyTo(out.get().asFile.resolve("${abi.get()}/lib$name.so"), true)
        }
    }
}
val buildWhisper = tasks.register<BuildWhisper>("buildWhisper") {
    version = "1.9.6"
    sha256 = "7ab15dc88022d2425ad94dcffd8abbf1b6d7018089b4e48d6b40780738e0b445"
    glue = rootDir.resolve("native/whisper")
    work = layout.buildDirectory.dir("whisper")
    ndk = androidComponents.sdkComponents.ndkDirectory
    abi = providers.gradleProperty("abi").orElse("arm64-v8a")
    api = 29
}
androidComponents { onVariants { it.sources.jniLibs?.addGeneratedSourceDirectory(buildWhisper, BuildWhisper::out) } }

dependencies {
    implementation(project(":core"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    // The engine already ships these; declaring them only makes their API visible.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    // Software decoders for formats a phone lacks. GPL 3.0, like Pineapple. The middle number must match media3.
    implementation("io.github.anilbeesetti:nextlib-media3ext:1.11.1-0.19.0")
    // Tor itself, from the Tor project and Guardian Project. BSD licensed.
    implementation("info.guardianproject:tor-android:0.4.9.18.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.12.0")
}
