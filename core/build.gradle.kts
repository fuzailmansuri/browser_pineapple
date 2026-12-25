plugins { kotlin("jvm") }
kotlin { jvmToolchain(21); compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies { testImplementation(kotlin("test")) }
tasks.test { useJUnitPlatform(); testLogging { events("passed", "failed"); showStandardStreams = true }; maxHeapSize = "1g"
  systemProperty("fixtures", System.getenv("FIXTURES") ?: "") }

// The Rust library for this computer, so tests run the same code as phones do.
val hostRust = tasks.register<Exec>("hostRust") {
    workingDir = rootDir.resolve("native")
    inputs.files(fileTree(workingDir) { include("src/**", "Cargo.*") })
    outputs.dir(layout.buildDirectory.dir("rust/release"))
    commandLine("cargo", "build", "--release", "--locked", "--quiet", "--target-dir", layout.buildDirectory.dir("rust").get().asFile.path)
}
tasks.test { dependsOn(hostRust); systemProperty("java.library.path", layout.buildDirectory.dir("rust/release").get().asFile.path) }
