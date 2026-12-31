package com.specificlanguages.mps.deps.xml;

import com.specificlanguages.mps.deps.NodeReference;
import java.nio.file.Path;
import java.util.List;

/**
 * The minimal metadata of an MPS build project parsed directly from build-solution XML for
 * {@code mps.buildsFromBuildSolutions(...)}.
 *
 * @param reference node reference of the {@code BuildProject} root in its build model
 * @param name verbatim {@code BuildProject.name}
 * @param antBuildScript path to the generated Ant build script
 * @param testBuild whether the MPS build project applies {@code jetbrains.mps.build.mps.tests}
 * @param dependencies target node references of {@code BuildProjectDependency} children, in model order
 */
public record XmlBuildProject(
        NodeReference reference,
        String name,
        Path antBuildScript,
        boolean testBuild,
        List<NodeReference> dependencies) {
    public XmlBuildProject {
        dependencies = List.copyOf(dependencies);
    }
}
