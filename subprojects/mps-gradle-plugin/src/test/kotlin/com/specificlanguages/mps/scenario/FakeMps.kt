package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.internal.worker.protocol.MakeWorker
import com.specificlanguages.mps.internal.worker.protocol.ModuleDepsWorker
import java.io.File
import java.nio.file.Files
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

/**
 * An MPS home without MPS, and a jar for the `mpsMakeWorker` configuration that provides [FakeMakeWorker] as the make
 * worker. Make tasks run with them in a worker process as with MPS, but [FakeMakeWorker] makes the modules. Created
 * once per test JVM.
 */
internal object FakeMps {
    private val root: File by lazy {
        Files.createTempDirectory("fake-mps").toFile().also { directory ->
            Runtime.getRuntime().addShutdownHook(Thread { directory.deleteRecursively() })
        }
    }

    val home: File by lazy {
        root.resolve("mps").apply {
            resolve("lib").mkdirs()
            // The launcher reads the MPS version from build.properties.
            resolve("build.properties").writeText("mps.build.number=MPS-251.23774.1\n")
            // The make tasks fingerprint lib/, plugins/ and languages/ of an MPS home that the build sets.
            resolve("lib/fake-mps.txt").writeText("fake MPS\n")
        }
    }

    private val workerJars = mutableMapOf<List<Class<*>>, File>()
    private val classJars = mutableMapOf<List<Class<*>>, File>()

    val workerJar: File by lazy { workerJar(FakeMakeWorker::class.java) }

    val probeWorkerJar: File by lazy {
        workerJar(
            ProbeMakeWorker::class.java,
            FakeMakeWorker::class.java,
            ConcurrencyProbe::class.java,
            ProbeRecords::class.java,
        )
    }

    val moduleDepsProbeWorkerJar: File by lazy {
        serviceJar(ModuleDepsWorker::class.java, ProbeModuleDepsWorker::class.java, ProbeRecords::class.java)
    }

    val fakeExecuteGeneratorsJar: File by lazy {
        classesJar(de.itemis.mps.gradle.generate.MainKt::class.java, ProbeRecords::class.java)
    }

    /** Packages a jar containing [classes] (including nested/anonymous classes). */
    fun classesJar(vararg classes: Class<*>): File {
        val allClasses = classes.toList()
        return classJars.getOrPut(allClasses) {
            writeClassesJar(
                jar = root.resolve("classes-${allClasses.joinToString("-") { it.simpleName }}.jar"),
                classes = allClasses,
            )
        }
    }

    /**
     * Packages a jar for `mpsMakeWorker` providing [workerClass] as the [MakeWorker] service, along with any
     * [helperClasses] it references.
     */
    fun workerJar(workerClass: Class<out MakeWorker>, vararg helperClasses: Class<*>): File =
        serviceJar(MakeWorker::class.java, workerClass, *helperClasses)

    /**
     * Packages a jar providing [implementationClass] as the [serviceInterface] `ServiceLoader` service, along with any
     * [helperClasses] it references.
     */
    fun <S> serviceJar(
        serviceInterface: Class<S>,
        implementationClass: Class<out S>,
        vararg helperClasses: Class<*>,
    ): File {
        val allClasses = listOf(implementationClass, *helperClasses)
        return workerJars.getOrPut(allClasses) {
            writeClassesJar(
                jar = root.resolve("${allClasses.joinToString("-") { it.simpleName }}.jar"),
                classes = allClasses,
                serviceInterface = serviceInterface,
                serviceImplementation = implementationClass,
            )
        }
    }

    private fun writeClassesJar(
        jar: File,
        classes: List<Class<*>>,
        serviceInterface: Class<*>? = null,
        serviceImplementation: Class<*>? = null,
    ): File {
        JarOutputStream(jar.outputStream()).use { out ->
            for (clazz in classes) {
                val packagePath = clazz.packageName.replace('.', '/')
                val classFiles =
                    File(clazz.protectionDomain.codeSource.location.toURI())
                        .resolve(packagePath)
                        .listFiles { file ->
                            (file.name == "${clazz.simpleName}.class" ||
                                file.name.startsWith("${clazz.simpleName}$")) && file.name.endsWith(".class")
                        }
                        .orEmpty()
                check(classFiles.isNotEmpty()) { "The classes of ${clazz.name} were not found." }
                for (classFile in classFiles) {
                    out.putNextEntry(JarEntry("$packagePath/${classFile.name}"))
                    classFile.inputStream().use { it.copyTo(out) }
                }
            }
            if (serviceInterface != null && serviceImplementation != null) {
                out.putNextEntry(JarEntry("META-INF/services/${serviceInterface.name}"))
                out.write("${serviceImplementation.name}\n".toByteArray())
            }
        }
        return jar
    }
}
