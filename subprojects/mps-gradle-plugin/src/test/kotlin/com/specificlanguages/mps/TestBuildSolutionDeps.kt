package com.specificlanguages.mps

import com.specificlanguages.mps.deps.BuildGeneratorOptionsDeps
import com.specificlanguages.mps.deps.BuildProjectDeps
import com.specificlanguages.mps.deps.ListedModuleDeps
import com.specificlanguages.mps.deps.ListedModuleKind
import com.specificlanguages.mps.deps.ModuleDepsFile
import com.specificlanguages.mps.deps.ModuleDepsJson
import com.specificlanguages.mps.deps.ModuleId
import com.specificlanguages.mps.deps.NodeReference
import com.specificlanguages.mps.deps.PathSpec
import com.specificlanguages.mps.deps.SolutionDeps
import com.specificlanguages.mps.scenario.BuildModelXml
import java.io.File
import java.nio.file.Path

internal fun writeSolutionDescriptor(descriptor: File, name: String) {
    descriptor.parentFile.mkdirs()
    descriptor.writeText(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <solution name="$name" uuid="$name">
          <models><modelRoot contentPath="${'$'}{module}" type="default"><sourceRoot location="models" /></modelRoot></models>
        </solution>
        """
            .trimIndent()
    )
}

internal fun writeSolutionDeps(
    descriptor: File,
    name: String,
    modelId: String? = null,
    projects: List<BuildModelXml.MpsBuildProject> = emptyList(),
    imports: Map<String, String> = emptyMap(),
) {
    val effectiveModelId = modelId ?: "r:$name"
    val buildProjects = projects.mapIndexed { idx, bp -> toBuildProjectDeps(effectiveModelId, idx, bp, imports) }
    writeSolutionDeps(descriptor, name, buildProjects)
}

internal fun writeSolutionDeps(descriptor: File, name: String, buildProjects: List<BuildProjectDeps>) {
    val solution =
        SolutionDeps(
            name,
            ModuleId(name),
            true,
            listOf(PathSpec.Relative("models")),
            PathSpec.Relative("source_gen"),
            listOf(
                PathSpec.Relative("classes_gen"),
                PathSpec.Relative("source_gen"),
                PathSpec.Relative("source_gen.caches"),
            ),
            emptyMap(),
            emptyList(),
            emptyList(),
            emptyList(),
            buildProjects,
        )
    ModuleDepsJson.write(ModuleDepsFile.depsFileFor(descriptor.toPath()), ModuleDepsFile.v1(listOf(solution)))
}

private fun toBuildProjectDeps(
    modelId: String,
    index: Int,
    bp: BuildModelXml.MpsBuildProject,
    imports: Map<String, String>,
): BuildProjectDeps {
    val base = Path.of(bp.baseDirectory)
    val scriptsBase = bp.scriptsDir?.let { base.resolve(it) } ?: base
    val antScript = scriptsBase.resolve(bp.antBuildScript ?: "build.xml").normalize().toString().replace('\\', '/')
    val deps = bp.dependencies.mapNotNull { toNodeReference(modelId, it, imports) }
    val listed = bp.modules.map { toListedModuleDeps(base, it) }
    val genOpts = bp.parallelThreads?.let { BuildGeneratorOptionsDeps(true, it, false, false, false) }
    return BuildProjectDeps(
        NodeReference(modelId, bp.id ?: "bp-$index"),
        bp.name,
        antScript,
        bp.moduleTestsPlugin,
        deps,
        genOpts,
        bp.javaLevel,
        emptyMap(),
        listed,
    )
}

private fun toNodeReference(
    modelId: String,
    dep: BuildModelXml.Dependency,
    imports: Map<String, String>,
): NodeReference? =
    when (dep) {
        is BuildModelXml.Dependency.SameModel -> NodeReference(modelId, dep.nodeId)
        is BuildModelXml.Dependency.ExternalBuildProject -> {
            val prefix = dep.ref.substringBefore(':')
            val targetNode = dep.ref.substringAfter(':')
            val targetModel = imports[prefix]?.substringBefore('(') ?: prefix
            NodeReference(targetModel, targetNode)
        }
        is BuildModelXml.Dependency.ExternalLayout -> null
    }

private fun toListedModuleDeps(base: Path, module: BuildModelXml.ListedModule): ListedModuleDeps {
    val kind =
        when (module.kind) {
            BuildModelXml.ListedModule.Kind.SOLUTION -> ListedModuleKind.SOLUTION
            BuildModelXml.ListedModule.Kind.LANGUAGE -> ListedModuleKind.LANGUAGE
            BuildModelXml.ListedModule.Kind.DEVKIT -> ListedModuleKind.DEVKIT
        }
    val pathSpec: PathSpec =
        if (module.folderMacro != null) {
            PathSpec.MacroRelative(module.folderMacro, module.descriptorPath)
        } else {
            PathSpec.Relative(base.resolve(module.descriptorPath).normalize().toString().replace('\\', '/'))
        }
    return ListedModuleDeps(
        ModuleId(module.id),
        module.name,
        kind,
        pathSpec,
        module.generators.map(::ModuleId),
    )
}
