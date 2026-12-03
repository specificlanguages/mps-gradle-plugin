plugins {
    `plugin-conventions`
}

repositories {
    maven { url = uri("https://artifacts.itemis.cloud/repository/maven-mps/") }
}

// Code that runs in the worker processes of module makes. It is compiled against MPS and project-loader, but neither
// is bundled: the worker loads MPS from the MPS home and gets project-loader from the `mpsMakeWorker` configuration.
// Its classes are packaged into the plugin jar.
val worker: SourceSet = sourceSets.create("worker")

val mpsForWorkerCompilation: Configuration = configurations.create("mpsForWorkerCompilation") {
    isCanBeConsumed = false
}

// Optional dependencies are compileOnly but the tests exercise the integrations they enable.
configurations.testImplementation.configure { extendsFrom(configurations.compileOnly.get()) }

dependencies {
    implementation(project(":mps-platform-cache"))
    implementation(project(":jbr-toolchain"))
    implementation(libs.mps.launcher)

    // mbeddr plugin is an optional dependency, used only when the user opts in by applying it.
    compileOnly(libs.mbeddr.plugin)

    mpsForWorkerCompilation("com.jetbrains:mps:2025.1.5@zip")
    "workerCompileOnly"(files(provider { zipTree(mpsForWorkerCompilation.singleFile).matching { include("lib/*.jar") } }))
    "workerCompileOnly"("de.itemis.mps.build-backends:project-loader:6.1.0.239.aeb5185") { isTransitive = false }

    testImplementation(libs.hamcrest)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

gradlePlugin {
    plugins {
        register("mps") {
            id = "com.specificlanguages.mps"
            implementationClass = "com.specificlanguages.mps.MpsPlugin"
            displayName = "MPS Build Plugin"
            description = "Build JetBrains MPS projects using a simple declarative configuration model"
            tags = listOf("jetbrainsMps")
        }
    }
}

// MPS 2025.1 runs on Java 21; its class files can only be read by a Java 21 compiler.
tasks.named<JavaCompile>(worker.compileJavaTaskName) {
    javaCompiler = javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(21) }
    options.release = 21
}

tasks.jar {
    from(worker.output)
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(worker.output)
}

sourceSets.test {
    runtimeClasspath += worker.output
}

tasks.test {
    useJUnitPlatform()
    systemProperty(
        "test.mps-platform-cache.cacheRoot",
        rootProject.layout.buildDirectory.dir("mps-platform-cache").get().asFile.absolutePath
    )
}
