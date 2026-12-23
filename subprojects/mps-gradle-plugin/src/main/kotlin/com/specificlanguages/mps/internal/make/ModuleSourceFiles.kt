package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleId
import java.io.File

/**
 * The source files of a module: the model roots and the Java libraries, each a directory taken whole or a jar. Other
 * files in the module directory, such as icons or `.deps.json` files, are not part of them.
 */
internal data class ModuleSourceFiles(
    /** The ID of the module, which identifies its source files among those of other make tasks. */
    val moduleId: ModuleId,
    val locations: List<File>,
)
