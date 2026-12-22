package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.ExtractModuleDeps
import com.specificlanguages.mps.MpsExtension
import com.specificlanguages.mps.internal.MpsLibraries
import java.io.File
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.language.base.plugins.LifecycleBasePlugin

/** Registers `updateModuleDeps` and `checkModuleDeps` for the MPS projects of this Gradle project. */
internal fun Project.registerModuleDepsTasks(
    mps: MpsExtension,
    libraries: MpsLibraries,
    mpsMakeWorkerConfiguration: NamedDomainObjectProvider<Configuration>,
    discoveredMpsProjects: Set<File>,
) {
    val projectDirsProvider = providers.provider {
        val dirs = linkedSetOf<File>()
        for (build in mps.builds) {
            dirs.add(build.mpsProjectDirectory.get().asFile)
        }
        dirs.addAll(discoveredMpsProjects)
        if (dirs.isEmpty()) {
            val rootDir = layout.projectDirectory.asFile
            if (rootDir.resolve(".mps").isDirectory) {
                dirs.add(rootDir)
            }
        }
        dirs.toList()
    }

    tasks.withType(ExtractModuleDeps::class.java).configureEach { usesService(mps.parallelismService) }

    fun ExtractModuleDeps.configureCommon(check: Boolean) {
        dependsOn(libraries.setupTask)
        mpsProjectDirectories.convention(projectDirsProvider)
        checkOnly.set(check)
        mpsHome.set(mps.mpsHome)
        artifactRoots.from(libraries.externalLibraryDirectories)
        pathVariables.set(mps.pathVariables)
        workerClasspath.from(moduleDepsWorkerCodeLocations(), mpsMakeWorkerConfiguration)
        javaLauncher.convention(mps.javaLauncher)
        maxHeapSize.convention("2g")
        workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsModuleDepsWorker"))
    }

    val updateTask =
        tasks.register("updateModuleDeps", ExtractModuleDeps::class.java) {
            group = "build setup"
            description = "Extracts and updates checked-in <descriptor>.deps.json files for all MPS projects."
            configureCommon(check = false)
        }

    tasks.register("checkModuleDeps", ExtractModuleDeps::class.java) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Verifies that checked-in <descriptor>.deps.json files match the MPS projects."
        mustRunAfter(updateTask)
        configureCommon(check = true)
    }
}
