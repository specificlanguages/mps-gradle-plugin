package com.specificlanguages.mps.internal

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MpsAttributes
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.internal.make.GENERATE_BUILD_SCRIPTS_TASK_NAME
import com.specificlanguages.mps.internal.make.ModuleVariantPlan
import java.io.File
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.TaskDependency

private const val MODULE_OUTPUT_ARTIFACT_TYPE = "mps-module-output"

/**
 * Adds one secondary variant to [apiElements] per module in [variantPlans]. Each variant exposes the descriptors,
 * sources and make outputs of the module and its export closure, and forwards matching outputs from upstream Gradle
 * project dependencies for transitive 3+ Gradle project chains.
 */
@Suppress("UnstableApiUsage")
internal fun Project.addModuleOutputsVariants(
    apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    variantPlans: List<ModuleVariantPlan>,
    libraries: MpsLibraries,
    bundledDependencies: DomainObjectCollection<BundledDependency>,
) {
    val forwardedCache = ConcurrentHashMap<ModuleId, Lazy<Pair<Set<File>, FileCollection>>>()
    apiElements.configure {
        for (variant in variantPlans) {
            outgoing.variants.create(moduleVariantName(variant.moduleId)) {
                description.set(
                    "Outputs and sources of MPS module ${variant.moduleName} (${variant.moduleId.value()})."
                )
                attributes.attribute(MpsAttributes.CONTENTS, MPS_CONTENTS_MODULE_OUTPUTS)
                attributes.attribute(MPS_MODULE_ATTRIBUTE, variant.moduleId.value())
                val ownBuildDependencies = TaskDependency {
                    buildSet {
                        for (taskName in variant.makeTaskNames) add(tasks.named(taskName).get())
                        if (variant.includesBuildSolutions) add(tasks.named(GENERATE_BUILD_SCRIPTS_TASK_NAME).get())
                        for (resolveTask in variant.bundledDependencyTasks(bundledDependencies)) {
                            add(resolveTask.get())
                        }
                    }
                }
                for (file in variant.files) {
                    artifacts.add(FilePublishArtifact(file, MODULE_OUTPUT_ARTIFACT_TYPE, ownBuildDependencies))
                }
                if (variant.externalModuleIds.isNotEmpty()) {
                    val forwarded: List<PublishArtifact> by lazy {
                        forwardedModuleArtifacts(variant, libraries, objects, forwardedCache)
                    }
                    artifacts.addAllLater(providers.provider { forwarded })
                }
            }
        }
    }
}

private fun forwardedModuleArtifacts(
    variant: ModuleVariantPlan,
    libraries: MpsLibraries,
    objects: ObjectFactory,
    forwardedCache: ConcurrentHashMap<ModuleId, Lazy<Pair<Set<File>, FileCollection>>>,
): List<PublishArtifact> {
    if (!libraries.hasExportedGradleProjectDependencies()) return emptyList()
    val files = linkedSetOf<File>()
    val views = mutableListOf<FileCollection>()
    for (externalId in variant.externalModuleIds) {
        val (resolvedFiles, view) =
            forwardedCache
                .computeIfAbsent(externalId) {
                    lazy {
                        val view = libraries.exportedGradleProjectDependencyModuleOutputs(externalId).get()
                        view.files to view
                    }
                }
                .value
        if (resolvedFiles.isNotEmpty()) {
            files.addAll(resolvedFiles)
            views.add(view)
        }
    }
    return if (files.isEmpty()) {
        emptyList()
    } else {
        val unionDependencies = objects.fileCollection().from(views).buildDependencies
        files.map { FilePublishArtifact(it, MODULE_OUTPUT_ARTIFACT_TYPE, unionDependencies) }
    }
}

private fun moduleVariantName(moduleId: ModuleId): String = buildString {
    val hex = HexFormat.of().withUpperCase()
    append("mpsModule_")
    for (byte in moduleId.value().toByteArray(Charsets.UTF_8)) {
        when (val ch = byte.toInt().toChar()) {
            in 'A'..'Z',
            in 'a'..'z',
            in '0'..'9',
            '_',
            '-' -> append(ch)
            else -> {
                append('%')
                append(hex.toHexDigits(byte))
            }
        }
    }
}
