package com.specificlanguages.mps.internal.modulemake

import org.gradle.api.GradleException
import org.gradle.api.logging.Logging
import org.xml.sax.SAXException
import java.io.File

/** Reads the MPS files that makes are planned from. */
internal interface MpsFiles {
    /** The module descriptor [file]; [what] describes the module in messages. */
    fun moduleDescriptor(file: File, what: String): ModuleDescriptor

    /**
     * The modules listed in `.mps/modules.xml` of the MPS project in [projectDirectory]. Modules whose descriptors can't
     * be read are left out: no build lists them, and a make that needs one fails when MPS can't find it.
     */
    fun projectModules(projectDirectory: File): List<ModuleDescriptor>
}

/** Reads MPS files from the file system. */
internal class FileSystemMpsFiles : MpsFiles {
    private val logger = Logging.getLogger(FileSystemMpsFiles::class.java)

    override fun moduleDescriptor(file: File, what: String): ModuleDescriptor {
        if (!file.isFile) throw GradleException("Descriptor of $what not found: ${file.path}")
        return try {
            parseModuleDescriptor(file.normalize(), readBytes(file))
        } catch (e: MpsFileFormatException) {
            throw GradleException(e.message ?: e.toString(), e)
        } catch (e: SAXException) {
            throw GradleException("Could not parse ${file.path} ($what): ${e.message}", e)
        }
    }

    override fun projectModules(projectDirectory: File): List<ModuleDescriptor> {
        val modulesFile = projectDirectory.resolve(".mps/modules.xml")
        if (!modulesFile.isFile) return emptyList()
        return readProjectModulePaths(readBytes(modulesFile), projectDirectory).mapNotNull { file ->
            if (!file.isFile) return@mapNotNull null
            try {
                parseModuleDescriptor(file.normalize(), readBytes(file))
            } catch (e: MpsFileFormatException) {
                logger.info("Ignoring module {} of the MPS project: {}", file, e.message)
                null
            } catch (e: SAXException) {
                logger.info("Ignoring module {} of the MPS project: {}", file, e.message)
                null
            }
        }
    }

    private fun readBytes(file: File): ByteArray = file.readBytes()
}
