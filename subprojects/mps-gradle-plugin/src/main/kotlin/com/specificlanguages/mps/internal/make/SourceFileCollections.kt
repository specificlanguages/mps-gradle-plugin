package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.ModuleId
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory

/** Caches per-module source [FileCollection]s (JAR files and directory file trees) shared across make and Ant tasks. */
internal class SourceFileCollections(private val objects: ObjectFactory) {
    private val byModule = mutableMapOf<ModuleId, FileCollection>()

    fun of(sources: ModuleSourceFiles): FileCollection =
        byModule.getOrPut(sources.moduleId) {
            objects
                .fileCollection()
                .from(
                    sources.locations.map { location ->
                        if (location.name.endsWith(".jar")) location else objects.fileTree().from(location)
                    }
                )
        }
}
