package com.specificlanguages.mps.modelparser.build;

import com.specificlanguages.mps.modelparser.MetaId;
import com.specificlanguages.mps.modelparser.ModelNode;
import com.specificlanguages.mps.modelparser.ModuleId;
import com.specificlanguages.mps.modelparser.MpsFileFormatException;
import com.specificlanguages.mps.modelparser.NodeReference;
import com.specificlanguages.mps.modelparser.ParsedModel;
import com.specificlanguages.mps.modelparser.build.BuildProject.FolderMacro;
import com.specificlanguages.mps.modelparser.build.BuildProject.PathSpec;
import com.specificlanguages.mps.modelparser.build.BuildProject.UnresolvedListedModule;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Reads the build projects of MPS build models ({@code jetbrains.mps.build} and {@code jetbrains.mps.build.mps}). */
public final class BuildProjects {
    private static final String LANG_BUILD = "798100da-4f0a-421a-b991-71f8c50ce5d2";
    private static final String LANG_BUILD_MPS = "0cf935df-4699-4e9c-a132-fa109541cba3";
    private static final String LANG_BUILD_MPS_TESTS = "3600cb0a-44dd-4a5b-9968-22924406419e";
    /** {@code name} of {@code jetbrains.mps.lang.core.structure.INamedConcept}. */
    private static final long INAMED_NAME = 1169194664001L;

    private static final MetaId BUILD_PROJECT = new MetaId(LANG_BUILD, 5617550519002745363L);
    private static final long BUILD_PROJECT_INTERNAL_BASE_DIRECTORY = 5204048710541015587L;
    private static final long BUILD_PROJECT_SCRIPTS_DIR = 4796668409958418110L;
    private static final long BUILD_PROJECT_FILE_NAME = 4915877860348071612L;
    private static final long BUILD_PROJECT_PLUGINS = 6647099934206700656L;
    private static final long BUILD_PROJECT_PARTS = 7389400916848080626L;
    private static final long BUILD_PROJECT_MACROS = 5617550519002745378L;
    private static final long BUILD_PROJECT_DEPENDENCIES = 5617550519002745381L;

    private static final MetaId BUILD_PROJECT_DEPENDENCY = new MetaId(LANG_BUILD, 4993211115183325728L);
    private static final long BUILD_PROJECT_DEPENDENCY_SCRIPT = 5617550519002745380L;

    private static final MetaId BUILD_FOLDER_MACRO = new MetaId(LANG_BUILD, 7389400916848136194L);
    private static final long BUILD_FOLDER_MACRO_DEFAULT_PATH = 7389400916848144618L;

    private static final MetaId BUILD_SOURCE_PROJECT_RELATIVE_PATH = new MetaId(LANG_BUILD, 5481553824944787378L);
    private static final MetaId BUILD_SOURCE_MACRO_RELATIVE_PATH = new MetaId(LANG_BUILD, 7389400916848153117L);
    private static final long BUILD_SOURCE_MACRO_RELATIVE_PATH_MACRO = 7389400916848153130L;
    private static final long BUILD_RELATIVE_PATH_COMPOSITE_PART = 7321017245477039051L;
    private static final long BUILD_COMPOSITE_PATH_HEAD = 8618885170173601779L;
    private static final long BUILD_COMPOSITE_PATH_TAIL = 8618885170173601778L;

    private static final MetaId BUILD_SOURCE_JAVA_OPTIONS = new MetaId(LANG_BUILD, 927724900262033858L);
    private static final long BUILD_SOURCE_JAVA_OPTIONS_JAVA_LEVEL = 6998860900671147996L;

    private static final MetaId BUILD_MPS_GROUP = new MetaId(LANG_BUILD_MPS, 1500819558095907805L);
    private static final long BUILD_MPS_GROUP_MODULES = 1500819558095907806L;
    private static final long BUILD_MPS_ABSTRACT_MODULE_PATH = 322010710375956261L;
    private static final long BUILD_MPS_ABSTRACT_MODULE_UUID = 322010710375892619L;
    private static final long BUILD_MPS_LANGUAGE_GENERATOR = 9200313594498201639L;
    private static final MetaId BUILD_MPS_SOLUTION = new MetaId(LANG_BUILD_MPS, 3189788309731840247L);
    private static final MetaId BUILD_MPS_LANGUAGE = new MetaId(LANG_BUILD_MPS, 3189788309731840248L);
    private static final MetaId BUILD_MPS_DEVKIT = new MetaId(LANG_BUILD_MPS, 322010710375794190L);

    private static final MetaId BUILD_MPS_GENERATOR_OPTIONS = new MetaId(LANG_BUILD_MPS, 4297162197620964123L);
    private static final long GENERATOR_OPTIONS_STRICT = 4297162197620978188L;
    private static final long GENERATOR_OPTIONS_PARALLEL = 4297162197620978190L;
    private static final long GENERATOR_OPTIONS_PARALLEL_THREADS = 4297162197620978193L;
    private static final long GENERATOR_OPTIONS_INPLACE = 4297162197621031140L;
    private static final long GENERATOR_OPTIONS_HIDE_WARNINGS = 3938719774425307123L;
    private static final long GENERATOR_OPTIONS_CREATE_STATIC_REFS = 6535001758416941941L;

    private static final MetaId BUILD_MODULE_TESTS_PLUGIN = new MetaId(LANG_BUILD_MPS_TESTS, 4005526075820600484L);

    private BuildProjects() {}

    /**
     * Reads the build projects of a parsed build model without resolving folder macro values.
     *
     * @param modelFileName the name of the model file, used in messages
     * @param buildSolutionDirectory the directory of the build solution that owns the model; the
     *     {@code internalBaseDirectory} of a build project is relative to it
     * @throws MpsFileFormatException if a build project lacks a name, a dependency lacks a target script,
     *     {@code scriptsDir} or a module/macro path uses an unsupported path, a macro reference is invalid, or a
     *     listed module lacks a path or a module ID
     */
    public static List<BuildProject> read(ParsedModel model, String modelFileName, Path buildSolutionDirectory) {
        List<BuildProject> result = new ArrayList<>();
        for (ModelNode root : model.roots()) {
            if (root.concept().equals(BUILD_PROJECT)) {
                result.add(new ProjectReader(root, model.modelId(), modelFileName, buildSolutionDirectory).read());
            }
        }
        return result;
    }

    private static final class ProjectReader {
        private final ModelNode project;
        private final String modelId;
        private final String modelFileName;
        private final String name;
        private final Path baseDirectory;
        private final Map<String, ModelNode> macroNodesById;

        ProjectReader(ModelNode project, String modelId, String modelFileName, Path buildSolutionDirectory) {
            this.project = project;
            this.modelId = modelId;
            this.modelFileName = modelFileName;
            String name = project.property(INAMED_NAME);
            if (name == null || name.isEmpty()) {
                throw new MpsFileFormatException(modelFileName + ": build project " + project.id() + " has no name");
            }
            this.name = name;
            this.baseDirectory = buildSolutionDirectory
                    .resolve(Objects.requireNonNullElse(project.property(BUILD_PROJECT_INTERNAL_BASE_DIRECTORY), ""))
                    .normalize();
            this.macroNodesById = project.children(BUILD_PROJECT_MACROS).stream()
                    .filter(node -> node.concept().equals(BUILD_FOLDER_MACRO))
                    .collect(Collectors.toMap(
                            ModelNode::id, Function.identity(), (first, second) -> first, LinkedHashMap::new));
        }

        BuildProject read() {
            String fileNameProperty = project.property(BUILD_PROJECT_FILE_NAME);
            String fileName = fileNameProperty == null || fileNameProperty.isEmpty() ? "build.xml" : fileNameProperty;
            Path scriptsDirectory = resolveScriptsDirectory(project.child(BUILD_PROJECT_SCRIPTS_DIR));
            List<NodeReference> dependencies = readDependencies();
            Map<String, FolderMacro> macrosById = readFolderMacros();
            List<ModelNode> parts = project.children(BUILD_PROJECT_PARTS);
            List<UnresolvedListedModule> listedModules = readListedModules(parts);

            ModelNode generatorOptionsNode = firstPart(parts, BUILD_MPS_GENERATOR_OPTIONS);
            BuildGeneratorOptions generatorOptions =
                    generatorOptionsNode == null ? null : generatorOptions(generatorOptionsNode);

            ModelNode javaOptions = firstPart(parts, BUILD_SOURCE_JAVA_OPTIONS);
            String javaLevel = javaOptions == null ? null : javaOptions.property(BUILD_SOURCE_JAVA_OPTIONS_JAVA_LEVEL);

            boolean appliesModuleTestsPlugin = project.children(BUILD_PROJECT_PLUGINS).stream()
                    .anyMatch(plugin -> plugin.concept().equals(BUILD_MODULE_TESTS_PLUGIN));

            return new BuildProject(
                    new NodeReference(modelId, project.id()),
                    name,
                    scriptsDirectory.resolve(fileName).normalize(),
                    dependencies,
                    generatorOptions,
                    javaLevel,
                    appliesModuleTestsPlugin,
                    modelFileName,
                    baseDirectory,
                    macrosById,
                    listedModules);
        }

        private List<NodeReference> readDependencies() {
            List<NodeReference> dependencies = new ArrayList<>();
            for (ModelNode dependency : project.children(BUILD_PROJECT_DEPENDENCIES)) {
                if (!dependency.concept().equals(BUILD_PROJECT_DEPENDENCY)) {
                    continue;
                }
                NodeReference target = dependency.reference(BUILD_PROJECT_DEPENDENCY_SCRIPT);
                if (target == null) {
                    throw new MpsFileFormatException(modelFileName + ": build project dependency " + dependency.id()
                            + " of build project " + name + " has no target script");
                }
                dependencies.add(target);
            }
            return dependencies;
        }

        private Map<String, FolderMacro> readFolderMacros() {
            Map<String, FolderMacro> macrosById = new LinkedHashMap<>();
            for (Map.Entry<String, ModelNode> entry : macroNodesById.entrySet()) {
                ModelNode node = entry.getValue();
                String macroName = Objects.requireNonNullElse(node.property(INAMED_NAME), node.id());
                ModelNode defaultPath = node.child(BUILD_FOLDER_MACRO_DEFAULT_PATH);
                macrosById.put(
                        entry.getKey(),
                        new FolderMacro(
                                macroName,
                                defaultPath == null ? null : pathSpecOf(defaultPath, "folder macro " + macroName)));
            }
            return macrosById;
        }

        private Path resolveScriptsDirectory(@Nullable ModelNode scriptsDirNode) {
            if (scriptsDirNode == null) {
                return baseDirectory;
            }
            if (!scriptsDirNode.concept().equals(BUILD_SOURCE_PROJECT_RELATIVE_PATH)) {
                throw unsupportedPathException(
                        "scripts directory of build project " + name, scriptsDirNode.concept());
            }
            return baseDirectory.resolve(compositePath(scriptsDirNode)).normalize();
        }

        private List<UnresolvedListedModule> readListedModules(List<ModelNode> parts) {
            List<UnresolvedListedModule> listedModules = new ArrayList<>();
            for (ModelNode part : parts) {
                List<ModelNode> moduleNodes =
                        part.concept().equals(BUILD_MPS_GROUP) ? part.children(BUILD_MPS_GROUP_MODULES) : List.of(part);
                for (ModelNode node : moduleNodes) {
                    ListedModuleKind kind = moduleKind(node.concept());
                    if (kind == null) {
                        continue;
                    }
                    String moduleName = Objects.requireNonNullElse(node.property(INAMED_NAME), node.id());
                    ModelNode pathNode = node.child(BUILD_MPS_ABSTRACT_MODULE_PATH);
                    if (pathNode == null) {
                        throw new MpsFileFormatException(modelFileName + ": module " + moduleName
                                + " of build project " + name + " has no path");
                    }
                    List<ModuleId> generators = node.children(BUILD_MPS_LANGUAGE_GENERATOR).stream()
                            .map(generator -> id(generator, "generator of module " + moduleName))
                            .toList();
                    listedModules.add(new UnresolvedListedModule(
                            id(node, "module " + moduleName),
                            moduleName,
                            kind,
                            pathSpecOf(pathNode, "module " + moduleName),
                            generators));
                }
            }
            return listedModules;
        }

        private PathSpec pathSpecOf(ModelNode pathNode, String context) {
            if (pathNode.concept().equals(BUILD_SOURCE_PROJECT_RELATIVE_PATH)) {
                return new PathSpec.ProjectRelative(compositePath(pathNode));
            }
            if (pathNode.concept().equals(BUILD_SOURCE_MACRO_RELATIVE_PATH)) {
                NodeReference macroRef = pathNode.reference(BUILD_SOURCE_MACRO_RELATIVE_PATH_MACRO);
                if (macroRef == null
                        || !macroRef.modelId().equals(modelId)
                        || !macroNodesById.containsKey(macroRef.nodeId())) {
                    throw new MpsFileFormatException(modelFileName + ": " + context
                            + " refers to a macro that is not a folder macro of build project " + name);
                }
                return new PathSpec.MacroRelative(macroRef.nodeId(), compositePath(pathNode));
            }
            throw unsupportedPathException(context, pathNode.concept());
        }

        private MpsFileFormatException unsupportedPathException(String context, MetaId concept) {
            return new MpsFileFormatException(modelFileName + ": " + context + " has an unsupported path (concept "
                    + concept.concept() + " of language " + concept.language() + ")");
        }

        private static @Nullable ModelNode firstPart(List<ModelNode> parts, MetaId concept) {
            for (ModelNode part : parts) {
                if (part.concept().equals(concept)) {
                    return part;
                }
            }
            return null;
        }

        private static @Nullable ListedModuleKind moduleKind(MetaId concept) {
            if (concept.equals(BUILD_MPS_LANGUAGE)) {
                return ListedModuleKind.LANGUAGE;
            } else if (concept.equals(BUILD_MPS_SOLUTION)) {
                return ListedModuleKind.SOLUTION;
            } else if (concept.equals(BUILD_MPS_DEVKIT)) {
                return ListedModuleKind.DEVKIT;
            }
            return null;
        }

        private static BuildGeneratorOptions generatorOptions(ModelNode options) {
            String threadsValue = options.property(GENERATOR_OPTIONS_PARALLEL_THREADS);
            int threads;
            try {
                threads = threadsValue == null ? 0 : Integer.parseInt(threadsValue);
            } catch (NumberFormatException e) {
                threads = 0;
            }
            return new BuildGeneratorOptions(
                    flag(options, GENERATOR_OPTIONS_STRICT),
                    flag(options, GENERATOR_OPTIONS_PARALLEL) ? Math.max(threads, 1) : 1,
                    flag(options, GENERATOR_OPTIONS_INPLACE),
                    flag(options, GENERATOR_OPTIONS_HIDE_WARNINGS),
                    flag(options, GENERATOR_OPTIONS_CREATE_STATIC_REFS));
        }

        private ModuleId id(ModelNode module, String context) {
            String id = module.property(BUILD_MPS_ABSTRACT_MODULE_UUID);
            if (id == null || id.isEmpty()) {
                throw new MpsFileFormatException(
                        modelFileName + ": " + context + " of build project " + name + " has no module ID (uuid)");
            }
            return new ModuleId(id);
        }

        private static boolean flag(ModelNode node, long propertyId) {
            return Boolean.parseBoolean(node.property(propertyId));
        }

        private static String compositePath(ModelNode pathNode) {
            List<String> segments = new ArrayList<>();
            for (ModelNode part = pathNode.child(BUILD_RELATIVE_PATH_COMPOSITE_PART);
                    part != null;
                    part = part.child(BUILD_COMPOSITE_PATH_TAIL)) {
                String head = part.property(BUILD_COMPOSITE_PATH_HEAD);
                if (head != null && !head.isEmpty()) {
                    segments.add(head);
                }
            }
            return String.join("/", segments);
        }
    }
}
