package com.specificlanguages.mps.internal

import com.specificlanguages.mps.MpsExtension
import de.itemis.mps.gradle.tasks.MpsCheck
import de.itemis.mps.gradle.tasks.MpsExecute
import de.itemis.mps.gradle.tasks.MpsGenerate
import de.itemis.mps.gradle.tasks.MpsMigrate
import de.itemis.mps.gradle.tasks.Remigrate
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.JavaExec
import org.gradle.jvm.toolchain.JavaLauncher

private const val MBEDDR_PLUGIN_ID = "de.itemis.mps.gradle.common"

/**
 * Configures the optional integration with the mbeddr plugin (`de.itemis.mps.gradle.common`, coords
 * `de.itemis.mps:mps-gradle-plugin`). When the user applies it alongside this plugin, its tasks get the same defaults
 * as the tasks this plugin owns:
 * - `mpsHome` and `javaLauncher` conventions from [mps],
 * - the MPS `plugins` directory as a plugin root,
 * - `mps.pathVariables` as folder macros / macros,
 * - `mps.parallelismService` to share the MPS task concurrency cap.
 *
 * Gated by `withPlugin` so users who do not apply the mbeddr plugin never load its task types.
 */
internal fun configureMbeddrIntegration(
    project: Project,
    mps: MpsExtension,
) {
    project.pluginManager.withPlugin(MBEDDR_PLUGIN_ID) {
        applyMbeddrTaskDefaults(project, mps)
    }
}

@Suppress("UnstableApiUsage")
private fun applyMbeddrTaskDefaults(project: Project, mps: MpsExtension) {
    // JavaExec-based tasks inherit javaLauncher from JavaExec; MpsMigrate declares its own.
    val layout = project.layout
    val pathVariablesAsDirectories =
        mps.pathVariables.map { map -> map.mapValues { (_, file) -> layout.projectDirectory.dir(file.path) } }
    project.tasks.withType(MpsCheck::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.convention(mps.mpsHome)
        setJavaLauncherConvention(mps.javaLauncher)
        pluginRoots.add(mpsHome.dir("plugins"))
        folderMacros.putAll(pathVariablesAsDirectories)
    }
    project.tasks.withType(MpsExecute::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.convention(mps.mpsHome)
        setJavaLauncherConvention(mps.javaLauncher)
        pluginRoots.add(mpsHome.dir("plugins"))
        // MpsExecute takes macro values as strings rather than as directories.
        macros.putAll(pathVariablesAsDirectories.map { map -> map.mapValues { it.value.asFile.path } })
    }
    project.tasks.withType(MpsGenerate::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.convention(mps.mpsHome)
        setJavaLauncherConvention(mps.javaLauncher)
        pluginRoots.from(mpsHome.dir("plugins"))
        folderMacros.putAll(pathVariablesAsDirectories)
    }
    project.tasks.withType(MpsMigrate::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.convention(mps.mpsHome)
        javaLauncher.convention(mps.javaLauncher)
        pluginRoots.from(mpsHome.dir("plugins"))
        folderMacros.putAll(pathVariablesAsDirectories)
    }
    project.tasks.withType(Remigrate::class.java).configureEach {
        usesService(mps.parallelismService)
        mpsHome.convention(mps.mpsHome)
        setJavaLauncherConvention(mps.javaLauncher)
        pluginRoots.from(mpsHome.dir("plugins"))
        folderMacros.putAll(pathVariablesAsDirectories)
    }
}

/**
 * Clears the explicit `javaLauncher` set by `MpsBackendBuilder.configure(this)` in the constructor of `JavaExec`-based
 * mbeddr tasks so that [launcher] applies as a convention while remaining overridable per task.
 */
private fun JavaExec.setJavaLauncherConvention(launcher: Provider<JavaLauncher>) {
    javaLauncher.unset()
    javaLauncher.convention(launcher)
}
