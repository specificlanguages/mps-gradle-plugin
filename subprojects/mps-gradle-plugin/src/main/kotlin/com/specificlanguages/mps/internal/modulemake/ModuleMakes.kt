package com.specificlanguages.mps.internal.modulemake

import com.specificlanguages.mps.BundledDependency
import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import com.specificlanguages.mps.MpsDefaultsExtension
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ResolvableConfiguration
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import java.io.File
import java.util.concurrent.Callable

internal const val MODULE_MAKE_GROUP = "mps make"
private const val CLEAN_MPS_GENERATED_TASK_NAME = "cleanMpsGenerated"
private const val MODULE_MAKE_SLOTS_SERVICE = "mpsModuleMakeSlots"

/** Default worker heap, matching the `-Xmx2024m` that MPS-generated Ant scripts pass to their `generate` task. */
private const val DEFAULT_WORKER_MAX_HEAP = "2g"

/**
 * Module makes of a Gradle project: replaces the Ant `generate` step of the project's main builds with one task per
 * module (or module cycle) once the project opts in with [MpsDefaultsExtension.makeModulesSeparately].
 */
internal class ModuleMakes(
    private val project: Project,
    private val mpsBuilds: Collection<MpsBuild>,
    private val mpsDefaults: MpsDefaultsExtension,
    private val bundledDependencies: Collection<BundledDependency>,
    private val resolveMpsLibraries: TaskProvider<Sync>,
    private val generateBuildScripts: TaskProvider<out Task>,
    private val mpsLibraries: NamedDomainObjectProvider<ResolvableConfiguration>,
    private val workerConfiguration: NamedDomainObjectProvider<Configuration>,
    /** Fingerprint of the MPS distribution, see [MpsModuleMake.mpsDistribution]. */
    private val mpsDistribution: FileCollection,
) {
    private var enabled = false
    private val makeTasksByBuild = mutableMapOf<String, List<TaskProvider<MpsModuleMake>>>()
    private val buildsWithBuildSolutions = mutableSetOf<String>()
    /** Resources declared for modules in the build models, by module UUID. */
    private val resourcesByModule = mutableMapOf<String, List<BuildFileSet>>()

    /** The tasks the `generate<Name>` lifecycle task of [build] depends on. */
    fun generateDependencies(build: MpsBuild): List<TaskProvider<out Task>> =
        if (enabled && build is MainBuild) {
            makeTasksByBuild[build.name].orEmpty() +
                    listOfNotNull(generateBuildScripts.takeIf { build.name in buildsWithBuildSolutions })
        } else {
            listOf(build.antGenerateTask)
        }

    fun enable(freeze: () -> Unit) {
        if (enabled) throw GradleException("makeModulesSeparately() was already called in ${project.path}.")
        freeze()
        enabled = true

        val modulesByBuild = linkedMapOf<String, List<ModuleDescriptor>>()
        val buildProjects = mutableMapOf<String, BuildProjectInfo>()
        for (build in mpsBuilds.filterIsInstance<MainBuild>().sortedBy { it.name }) {
            val buildProject = readBuildProject(build)
            buildProjects[build.name] = buildProject
            modulesByBuild[build.name] = buildProject.modules.map { entry ->
                readDescriptor(entry.descriptor, "module ${entry.name} of build ${build.name}").also {
                    resourcesByModule[it.uuid] = entry.resources
                }
            }
        }

        // `generateBuildScripts` generates the build solutions of all builds, so they get no make of their own.
        val buildSolutions = mpsBuilds.mapNotNull { build ->
            build.buildSolutionDescriptor.orNull?.asFile?.let { readDescriptor(it, "build solution of build ${build.name}").uuid }
        }.toSet()
        modulesByBuild.filterValues { modules -> modules.any { it.uuid in buildSolutions } }
            .keys.forEach { buildsWithBuildSolutions.add(it) }

        val graph = try {
            ModuleGraph(modulesByBuild, buildSolutions)
        } catch (e: IllegalStateException) {
            throw GradleException(e.message ?: e.toString(), e)
        }

        val allOutputDirectories = graph.allModules.flatMap { it.allModules }.flatMap { it.outputDirectories() }.toSet()
        val libraryRoots = libraryRoots()
        val workerClasspath = project.files(workerCodeLocation(), workerConfiguration)
        val workerTemporaryDirectory = project.layout.buildDirectory.dir("tmp/mpsModuleMake")
        val slots = project.gradle.sharedServices.registerIfAbsent(MODULE_MAKE_SLOTS_SERVICE, ModuleMakeSlots::class.java) {
            maxParallelUsages.set(1)
        }

        val tasks = graph.units.associateWith { unit ->
            val buildProject = buildProjects.getValue(unit.buildName)
            project.tasks.register(unit.taskName, MpsModuleMake::class.java) {
                group = MODULE_MAKE_GROUP
                description = "Generates and compiles ${unit.targets.joinToString { it.name }}."

                targetDescriptors.from(unit.targets.map { it.file })
                targetSources.from(sources(unit.targets, allOutputDirectories))
                closureDescriptors.from(unit.closure.map { it.file }.distinct())
                closureSources.from(sources(unit.closure, allOutputDirectories))
                closureOutputs.from(unit.closure.flatMap { it.allModules }.flatMap { it.outputDirectories() })
                outputDirectories.set(unit.targets.flatMap { it.allModules }.fold(mapOf<String, File>()) { result, module ->
                    result + module.namedOutputDirectories()
                })

                generatorOptions.set(buildProject.generatorOptions)
                javaLevel.set(buildProject.javaLevel)

                mpsHome.set(mpsDefaults.mpsHome)
                mpsDistribution.from(this@ModuleMakes.mpsDistribution)
                javaLauncher.set(mpsDefaults.javaLauncher)
                pathVariables.set(mpsDefaults.pathVariables)
                this.libraryRoots.from(libraryRoots)
                this.workerClasspath.from(workerClasspath)
                this.workerTemporaryDirectory.set(workerTemporaryDirectory)
                maxHeapSize.convention(DEFAULT_WORKER_MAX_HEAP)
                usesService(slots)

                dependsOn(resolveMpsLibraries)
                if (unit.closure.any { it.uuid in buildSolutions }) dependsOn(generateBuildScripts)
                val moduleDirectories = (unit.targets + unit.closure).map { it.moduleDirectory }
                dependsOn(Callable {
                    bundledDependencies.filter { dependency ->
                        val destination = dependency.destinationDir.orNull?.asFile ?: return@filter false
                        moduleDirectories.any { destination.startsWith(it) }
                    }.map { it.resolveTask }
                })
                mustRunAfter(BasePlugin.CLEAN_TASK_NAME, CLEAN_MPS_GENERATED_TASK_NAME)
            }
        }
        for ((unit, task) in tasks) {
            task.configure { dependsOn(unit.dependencies.map { tasks.getValue(it) }) }
        }
        // `generateBuildScripts` may run at the same time as other makes, but needs the modules its build solutions use.
        val makesForBuildSolutions = buildSolutions.filter { it in graph.moduleIds }
            .flatMap { graph.makesNeededBy(it) }.distinct().map { tasks.getValue(it) }
        generateBuildScripts.configure { dependsOn(makesForBuildSolutions) }
        tasks.entries.groupBy({ it.key.buildName }, { it.value }).forEach { (build, buildTasks) ->
            makeTasksByBuild[build] = buildTasks
        }
    }

    private fun readBuildProject(build: MainBuild): BuildProjectInfo {
        val solutionDescriptor = build.buildSolutionDescriptor.orNull?.asFile
            ?: throw GradleException("Build ${build.name} has no buildSolutionDescriptor.")
        val solution = readDescriptor(solutionDescriptor, "build solution of build ${build.name}")
        val modelFiles = solution.modelRootDirectories.flatMap(::modelFiles).distinct()
        val overrides = mpsDefaults.pathVariables.getOrElse(emptyMap())

        val projects = modelFiles.flatMap { modelFile ->
            val model = try {
                parseModelXml(readBytes(modelFile), modelFile.path)
            } catch (e: MpsFileFormatException) {
                throw GradleException(e.message ?: e.toString(), e)
            }
            try {
                readBuildProjects(model, modelFile.path, solutionDescriptor.parentFile, overrides)
            } catch (e: MpsFileFormatException) {
                throw GradleException(e.message ?: e.toString(), e)
            }
        }
        val buildFile = build.buildFile.orNull?.asFile?.normalize()
            ?: throw GradleException("Build ${build.name} has no buildFile.")
        return projects.firstOrNull { it.buildFile == buildFile } ?: throw GradleException(
            "None of the build projects in the models of ${solutionDescriptor.path} generates ${buildFile.path}, the " +
                    "buildFile of build ${build.name}. Build projects found: " +
                    projects.joinToString { "${it.name} (${it.buildFile.path})" }.ifEmpty { "none" }
        )
    }

    /**
     * Model files in [directory]. Lists folders with `File.listFiles` so that Gradle records the listing as a
     * configuration cache input.
     */
    private fun modelFiles(directory: File): List<File> {
        val result = mutableListOf<File>()
        val children = directory.listFiles() ?: return result
        for (child in children.sortedBy { it.name }) {
            when {
                child.isDirectory && child.resolve(".model").isFile -> throw GradleException(
                    "${child.path} is a model in file-per-root persistence, which is not supported for build models."
                )
                child.isDirectory -> result += modelFiles(child)
                child.name.endsWith(".mpb") -> throw GradleException(
                    "${child.path} is a model in binary persistence, which is not supported for build models."
                )
                child.name.endsWith(".mps") -> result += child
            }
        }
        return result
    }

    private fun readDescriptor(file: File, what: String): ModuleDescriptor {
        if (!file.isFile) throw GradleException("Descriptor of $what not found: ${file.path}")
        return try {
            parseModuleDescriptor(file.normalize(), readBytes(file))
        } catch (e: MpsFileFormatException) {
            throw GradleException(e.message ?: e.toString(), e)
        } catch (e: org.xml.sax.SAXException) {
            throw GradleException("Could not parse ${file.path} ($what): ${e.message}", e)
        }
    }

    private val sourcesByModule = mutableMapOf<String, FileCollection>()

    /**
     * Model roots and Java libraries of [modules] and their generators, and the resources the build models declare for
     * [modules]. Output folders of any module are left out.
     */
    private fun sources(modules: List<ModuleDescriptor>, outputDirectories: Set<File>): FileCollection =
        project.files(modules.flatMap { it.allModules }.map { module ->
            sourcesByModule.getOrPut(module.uuid) {
                fun tree(directory: File, includes: List<String> = emptyList(), excludes: List<String> = emptyList()) =
                    project.fileTree(directory) {
                        include(includes)
                        exclude(excludes)
                        outputDirectories.filter { it != directory && it.startsWith(directory) }
                            .forEach { exclude(it.relativeTo(directory).invariantSeparatorsPath + "/**") }
                    }

                val modelRoots = module.modelRootDirectories.map { root -> if (root.name.endsWith(".jar")) root else tree(root) }
                val resources = resourcesByModule[module.uuid].orEmpty().map { tree(it.directory, it.includes, it.excludes) }
                project.files(modelRoots + module.libraries + resources)
            }
        })

    /** Reads [file] through Gradle so that it becomes a configuration cache input. */
    private fun readBytes(file: File): ByteArray =
        project.providers.fileContents(project.objects.fileProperty().fileValue(file)).asBytes.get()

    /**
     * Packaged artifacts: the external libraries extracted by `resolveMpsLibraries` and the artifacts folders of builds
     * of other projects.
     */
    private fun libraryRoots(): FileCollection {
        val extracted = resolveMpsLibraries.flatMap { it.destinationDirectory }.map { directory ->
            directory.asFile.listFiles()?.filter { it.isDirectory }.orEmpty()
        }
        val otherProjectsArtifacts = mpsLibraries.map { cfg ->
            cfg.incoming.artifactView {
                componentFilter { it is ProjectComponentIdentifier }
                attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
            }.files
        }
        return project.files(extracted, otherProjectsArtifacts)
    }
}

/**
 * The folder or jar that holds the worker code: the classes of the plugin's `worker` source set, packaged into the
 * plugin jar.
 */
private fun workerCodeLocation(): File {
    val resource = WORKER_CLASS_NAME.replace('.', '/') + ".class"
    val url = ModuleMakes::class.java.classLoader.getResource(resource)
        ?: throw GradleException("The MPS module make worker ($resource) is missing from the plugin classpath.")
    return when (url.protocol) {
        "jar" -> File(java.net.URI(url.path.substringBefore("!/")))
        "file" -> File(url.toURI()).path.removeSuffix(File(resource).path).let(::File)
        else -> throw GradleException("Cannot locate the MPS module make worker from $url.")
    }
}
