package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.deps.ModuleDepsFile;
import com.specificlanguages.mps.deps.ModuleDepsJson;
import com.specificlanguages.mps.deps.extractor.MpsModuleDepsExtractor;
import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsRequest;
import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsResult;
import com.specificlanguages.mps.internal.worker.protocol.ModuleDepsWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;
import de.itemis.mps.gradle.logging.IdeaLogKt;
import de.itemis.mps.gradle.project.loader.EnvironmentKind;
import de.itemis.mps.gradle.project.loader.Macro;
import de.itemis.mps.gradle.project.loader.ProjectLoader;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import jetbrains.mps.project.Project;
import kotlin.Unit;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Extracts or checks {@code <descriptor>.deps.json} files inside a fresh {@code EnvironmentKind.MPS} environment using
 * {@link MpsModuleDepsExtractor}.
 */
public final class MpsModuleDepsWorker implements ModuleDepsWorker {
    @Override
    public ExtractModuleDepsResult extract(WorkerIdentity identity, ExtractModuleDepsRequest request) throws Exception {
        Map<String, Path> pathVariables = new LinkedHashMap<>();
        identity.pathVariables().forEach((name, value) -> pathVariables.put(name, Path.of(value)));
        Path mpsHome = Path.of(identity.mpsHome());

        Set<Path> projectLibraryPaths = new LinkedHashSet<>();
        for (String projectDir : request.mpsProjectDirectories()) {
            projectLibraryPaths.addAll(readProjectLibraryPaths(Path.of(projectDir), identity.pathVariables()));
        }

        ProjectLoader loader = ProjectLoader.Companion.build(builder -> {
            builder.setEnvironmentKind(EnvironmentKind.MPS);
            builder.setVerbose(false);
            var envConfig = builder.getEnvironmentConfigBuilder();
            envConfig.addPluginsRecursivelyFrom(mpsHome.resolve("plugins"));
            Set<Path> addedLibs = new LinkedHashSet<>();
            for (Path libPath : projectLibraryPaths) {
                if (Files.exists(libPath)) {
                    Path canonical = canonicalOrNormalized(libPath);
                    if (addedLibs.add(canonical)) {
                        envConfig.getLibraries().add(canonical.toString());
                    }
                }
            }
            for (String root : identity.artifactRoots()) {
                Path rootPath = Path.of(root);
                if (!Files.exists(rootPath)) {
                    continue;
                }
                Path canonical = canonicalOrNormalized(rootPath);
                // Always scan artifact roots for packaged MPS plugins even if the same directory also appears in
                // .mps/libraries.xml, and register it as a library root as well so non-plugin modules load too.
                envConfig.addPluginsRecursivelyFrom(canonical);
                if (addedLibs.add(canonical)) {
                    envConfig.getLibraries().add(canonical.toString());
                }
            }
            identity.pathVariables().forEach((name, value) -> envConfig.getMacros().add(new Macro(name, value)));
            return Unit.INSTANCE;
        });

        Map<Path, ModuleDepsFile> extracted = new TreeMap<>();
        loader.execute(env -> {
            for (String projectDir : request.mpsProjectDirectories()) {
                Project project = env.openProject(new File(projectDir));
                try {
                    extracted.putAll(
                            MpsModuleDepsExtractor.extractProject(project, Path.of(projectDir), pathVariables, mpsHome));
                } finally {
                    env.closeProject(project);
                    env.flushAllEvents();
                }
            }
            return Unit.INSTANCE;
        });

        if (request.checkOnly()) {
            List<String> diffs = ModuleDepsJson.diffAll(extracted);
            return new ExtractModuleDepsResult(List.of(), diffs);
        } else {
            List<String> written =
                    ModuleDepsJson.writeAll(extracted).stream().map(Path::toString).toList();
            return new ExtractModuleDepsResult(written, List.of());
        }
    }

    @Override
    public String logFile() {
        return IdeaLogKt.ideaLogFile().getPath();
    }

    private static List<Path> readProjectLibraryPaths(Path projectDir, Map<String, String> pathVariables)
            throws IOException, ParserConfigurationException, SAXException {
        Path librariesXml = projectDir.resolve(".mps/libraries.xml");
        if (!Files.isRegularFile(librariesXml)) {
            return List.of();
        }
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document = factory.newDocumentBuilder().parse(librariesXml.toFile());
        NodeList options = document.getElementsByTagName("option");
        List<Path> result = new ArrayList<>();
        for (int i = 0; i < options.getLength(); i++) {
            if (!(options.item(i) instanceof Element option)) {
                continue;
            }
            if (!"path".equals(option.getAttribute("name"))) {
                continue;
            }
            String raw = option.getAttribute("value");
            String expanded = expandPathVariables(raw, projectDir, pathVariables);
            if (!expanded.isEmpty()) {
                result.add(Path.of(expanded).normalize());
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static String expandPathVariables(String raw, Path projectDir, Map<String, String> pathVariables) {
        String value = raw.replace("$PROJECT_DIR$", projectDir.toAbsolutePath().normalize().toString());
        if (value.startsWith("${")) {
            int end = value.indexOf('}');
            if (end > 2) {
                String key = value.substring(2, end);
                String replacement = pathVariables.get(key);
                if (replacement != null) {
                    return replacement + value.substring(end + 1);
                }
            }
        }
        return value;
    }

    private static Path canonicalOrNormalized(Path path) {
        Path abs = path.toAbsolutePath().normalize();
        try {
            return abs.toRealPath();
        } catch (IOException ignored) {
            return abs;
        }
    }
}
