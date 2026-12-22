package com.specificlanguages.mps.internal.make

import java.io.File
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ProviderFactory

/** Reads the content of a file, or returns `null` if there is no such file. */
internal typealias FileReader = (File) -> ByteArray?

/** Reads files directly from disk. */
internal val readFromDisk: FileReader = { file -> if (file.isFile) file.readBytes() else null }

/** Reads files through [providers], so that the configuration cache sees them. */
internal fun gradleFileReader(providers: ProviderFactory, objects: ObjectFactory): FileReader = { file ->
    providers.fileContents(objects.fileProperty().fileValue(file)).asBytes.orNull
}
