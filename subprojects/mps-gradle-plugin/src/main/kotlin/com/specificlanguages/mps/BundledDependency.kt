package com.specificlanguages.mps

import javax.inject.Inject
import org.gradle.api.Named
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.dsl.Dependencies
import org.gradle.api.artifacts.dsl.DependencyCollector
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Sync

abstract class BundledDependency
@Inject
constructor(
    private val name: String,
    val configuration: NamedDomainObjectProvider<Configuration>,
    val resolveTask: NamedDomainObjectProvider<Sync>,
) : Named, Dependencies {
    override fun getName(): String = name

    abstract val destinationDir: DirectoryProperty

    abstract val dependency: DependencyCollector
}
