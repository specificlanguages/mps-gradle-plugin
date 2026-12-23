package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.MakeModuleCycle
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction

/** Internal implementation of [MakeModuleCycle], carrying the owning MPS build's generator options and Java level. */
@CacheableTask
internal abstract class DefaultMakeModuleCycle : DefaultMakeTask(), MakeModuleCycle {
    /** The generator options of the MPS build, read from its MPS build project. */
    @get:Nested abstract val generatorOptions: MakeGeneratorOptions

    /** The Java language level to compile for, from the Java options of the MPS build. */
    @get:Input @get:Optional abstract val javaLevel: Property<String>

    @TaskAction fun make() = make(generatorOptions.toProtocol(), javaLevel.orNull)
}
