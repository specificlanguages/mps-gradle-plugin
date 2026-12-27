plugins {
    `bundled-libraries`
    `null-checking-conventions`
}

repositories {
    maven { url = uri("https://artifacts.itemis.cloud/repository/maven-mps/") }
}

// Code that runs in the processes of the make worker. It is compiled against MPS and project-loader, but neither
// is bundled: the worker loads MPS from the MPS home and gets project-loader from the `mpsMakeWorker` configuration.
// Its classes are packaged into the plugin jar.
val worker: SourceSet = sourceSets.create("worker")

// Types that the plugin and the worker exchange, loaded by the plugin's class loader for both. Plain Java without
// dependencies, compiled for both and packaged into the plugin jar.
val protocol: SourceSet = sourceSets.create("protocol")

val mpsForWorkerCompilation: Configuration =
    configurations.create("mpsForWorkerCompilation") {
        isCanBeConsumed = false
    }

// Optional dependencies are compileOnly but the tests exercise the integrations they enable.
configurations.testImplementation.configure { extendsFrom(configurations.compileOnly.get()) }

dependencies {
    implementation(project(":mps-platform-cache"))
    implementation(project(":jbr-toolchain"))
    implementation(libs.mps.launcher)
    bundled(project(":mps-module-deps"))
    bundled(project(":mps-product-info-parser"))

    // mbeddr plugin is an optional dependency, used only when the user opts in by applying it.
    compileOnly(libs.mbeddr.plugin)

    mpsForWorkerCompilation(libs.mps.worker.compilation) { artifact { type = "zip" } }
    "workerCompileOnly"(
        files(
            provider {
                zipTree(mpsForWorkerCompilation.singleFile).matching { include("lib/*.jar") }
            }
        )
    )
    "workerCompileOnly"(libs.mps.project.loader) { isTransitive = false }
    "workerCompileOnly"(project(":mps-module-deps"))
    "workerCompileOnly"(protocol.output)
    compileOnly(protocol.output)

    testImplementation(libs.hamcrest)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotest.property)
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

// The worker runs in the JVM of the MPS it makes, which can be a Java 17 one.
for (sourceSet in listOf(worker, protocol)) {
    tasks.named<JavaCompile>(sourceSet.compileJavaTaskName) {
        options.release = 17
    }
}

tasks.jar {
    from(worker.output, protocol.output)
}

tasks.shadowJar {
    from(worker.output, protocol.output)
}

// The project-loader dependency that the `mpsMakeWorker` configuration declares by default.
val workerPropertiesDirectory = layout.buildDirectory.dir("generated/worker-properties")
val generateWorkerProperties =
    tasks.register<WriteProperties>("generateWorkerProperties") {
        description = "Generate worker.properties for the Gradle worker"
        destinationFile = workerPropertiesDirectory.map { it.file("com/specificlanguages/mps/worker.properties") }
        property("projectLoader", libs.mps.project.loader.map { "${it.module}:${it.version}" })
        property("executeGenerators", libs.mps.execute.generators.map { "${it.module}:${it.version}" })
    }

sourceSets.main {
    resources.srcDir(generateWorkerProperties.map { workerPropertiesDirectory })
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(worker.output, protocol.output)
}

sourceSets.test {
    runtimeClasspath += worker.output
}

// Passes the MPS platform cache location as an internal JVM argument so its absolute path does not enter the test
// task's build cache key and prevent cache hits across checkouts.
class PlatformCacheRootArgumentProvider(@get:Internal val cacheRoot: Provider<Directory>) :
    CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-Dtest.mps-platform-cache.cacheRoot=${cacheRoot.get().asFile.absolutePath}")
}

tasks.test {
    inputs
        .dir(layout.projectDirectory.dir("etc/test-projects"))
        .withPropertyName("testProjects")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    jvmArgumentProviders.add(
        PlatformCacheRootArgumentProvider(rootProject.layout.buildDirectory.dir("mps-platform-cache"))
    )
    providers.systemProperty("kotest.proptest.default.seed").orNull?.let {
        systemProperty("kotest.proptest.default.seed", it)
    }
}
