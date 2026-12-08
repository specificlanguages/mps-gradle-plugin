package com.specificlanguages.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency

/** The name of the configuration that holds the libraries bundled into a plugin by the bundled-libraries convention. */
const val BUNDLED_CONFIGURATION_NAME = "bundled"

/**
 * The library projects bundled into this project's jar, or none if it does not apply the bundled-libraries convention.
 */
val Project.bundledLibraries: List<Project>
    get() =
        configurations
            .findByName(BUNDLED_CONFIGURATION_NAME)
            ?.dependencies
            .orEmpty()
            .filterIsInstance<ProjectDependency>()
            .map { project(it.path) }
