package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.internal.worker.protocol.MakeWorker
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

    val workerJar: File by lazy {
        val jar = root.resolve("fake-make-worker.jar")
        val workerClass = FakeMakeWorker::class.java
        val packagePath = workerClass.packageName.replace('.', '/')
        val classes =
            File(workerClass.protectionDomain.codeSource.location.toURI())
                .resolve(packagePath)
                .listFiles { file -> file.name.startsWith(workerClass.simpleName) && file.name.endsWith(".class") }
                .orEmpty()
        check(classes.isNotEmpty()) { "The classes of ${workerClass.name} were not found." }
        JarOutputStream(jar.outputStream()).use { out ->
            for (classFile in classes) {
                out.putNextEntry(JarEntry("$packagePath/${classFile.name}"))
                classFile.inputStream().use { it.copyTo(out) }
            }
            out.putNextEntry(JarEntry("META-INF/services/${MakeWorker::class.java.name}"))
            out.write("${workerClass.name}\n".toByteArray())
        }
        jar
    }
}
