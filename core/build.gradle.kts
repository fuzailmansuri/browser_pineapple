plugins { kotlin("jvm") }
kotlin { jvmToolchain(21); compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies { testImplementation(kotlin("test")) }
tasks.test { useJUnitPlatform(); testLogging { events("passed", "failed"); showStandardStreams = true }; maxHeapSize = "1g"
  systemProperty("fixtures", System.getenv("FIXTURES") ?: "") }

// The native library for this computer, so tests run the same code as phones do: Rust, or Blood with -Pnative=blood.
val hostRust = tasks.register<Exec>("hostRust") {
    workingDir = rootDir.resolve("native")
    inputs.files(fileTree(workingDir) { include("src/**", "Cargo.*", "rust-toolchain.toml") })
    outputs.dir(layout.buildDirectory.dir("rust/release"))
    commandLine("cargo", "build", "--release", "--locked", "--quiet", "--target-dir", layout.buildDirectory.dir("rust").get().asFile.path)
}
val libraryPath = "java.library.path"
if (providers.gradleProperty("native").orNull == "blood") {
    fun hostBlood(name: String, test: String) = tasks.register<Exec>(name) {
        val dir = layout.buildDirectory.dir(name)
        inputs.dir(rootDir.resolve("native/blood/src")); inputs.files(rootDir.resolve("native/blood/build.sh"), rootDir.resolve("native/blood/package.blood"))
        outputs.dir(dir)
        environment("BLOOD_TEST", test); environment("BLOOD_WORK", rootDir.resolve("native/blood/build").path)
        commandLine(rootDir.resolve("native/blood/build.sh").path, "linux-x64", dir.get().file("libpineapple.so").asFile.path)
    }
    val blood = hostBlood("hostBlood", "")
    val trapping = hostBlood("trappingBlood", "trap")
    val trapTest = tasks.register<Test>("trapTest") {
        testClassesDirs = sourceSets.test.get().output.classesDirs; classpath = sourceSets.test.get().runtimeClasspath
        useJUnitPlatform(); filter { includeTestsMatching("*HistoryTrap*") }; forkEvery = 1; testLogging { events("passed", "failed") }
        dependsOn(trapping); systemProperty(libraryPath, trapping.get().outputs.files.singleFile.path)
    }
    tasks.test { dependsOn(blood, trapTest); systemProperty(libraryPath, blood.get().outputs.files.singleFile.path) }
} else tasks.test { dependsOn(hostRust); systemProperty(libraryPath, layout.buildDirectory.dir("rust/release").get().asFile.path) }
tasks.test { filter { excludeTestsMatching("*HistoryTrap*") } }
