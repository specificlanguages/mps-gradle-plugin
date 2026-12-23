package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.DevKitDeps
import com.specificlanguages.mps.deps.ModelModuleDeps
import com.specificlanguages.mps.deps.ModuleDeps
import com.specificlanguages.mps.deps.ModuleId
import java.io.File
import java.nio.file.Path

/**
 * A [ModuleDeps] entry paired with the descriptor file on disk ([file]) that owns it. A language and its owned
 * generators share the same `.mpl` descriptor file.
 */
internal data class LoadedModule(val file: Path, val deps: ModuleDeps) {
    val id: ModuleId
        get() = deps.id()

    val name: String
        get() = deps.name()

    val moduleDirectory: Path
        get() = checkNotNull(file.parent) { "Module descriptor $file has no parent directory." }

    val isMade: Boolean
        get() = (deps as? ModelModuleDeps)?.made() ?: false

    fun resolveSources(pathVariables: Map<String, Path>): List<File> =
        when (deps) {
            is DevKitDeps -> emptyList()
            is ModelModuleDeps ->
                ModuleDeps.resolvePaths(deps.sources(), moduleDirectory, pathVariables).map(Path::toFile)
        }

    fun resolveOutputRoot(pathVariables: Map<String, Path>): Path? =
        when (deps) {
            is DevKitDeps -> null
            is ModelModuleDeps -> ModuleDeps.resolvePathOrNull(deps.outputRoot(), moduleDirectory, pathVariables)
        }

    fun resolveOutputs(pathVariables: Map<String, Path>): List<Path> =
        when (deps) {
            is DevKitDeps -> emptyList()
            is ModelModuleDeps -> ModuleDeps.resolvePaths(deps.outputs(), moduleDirectory, pathVariables)
        }
}
