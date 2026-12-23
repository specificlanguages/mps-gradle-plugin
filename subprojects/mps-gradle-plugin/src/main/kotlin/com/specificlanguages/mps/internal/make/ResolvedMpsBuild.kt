package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MainBuild
import com.specificlanguages.mps.MpsBuild
import java.io.File

/** An **MPS build** with the values of its properties that planning the make tasks uses. */
internal class ResolvedMpsBuild(
    val name: String,
    val buildSolutionDescriptor: File,
    /** The `antBuildScript` of the MPS build, if set. Without it, the modules of the MPS build can't be planned. */
    val antBuildScript: File?,
    /** Whether consumers may depend on the build's modules: published main builds only. */
    val published: Boolean = true,
)

/** The **MPS builds** [mpsBuilds] with the values of their properties. */
internal fun resolvedMpsBuilds(mpsBuilds: Collection<MpsBuild>): List<ResolvedMpsBuild> = mpsBuilds.map { build ->
    ResolvedMpsBuild(
        build.name,
        build.buildSolutionDescriptor.get().asFile,
        build.antBuildScript.orNull?.asFile,
        published = (build as? MainBuild)?.published?.get() ?: false,
    )
}
