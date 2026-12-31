package com.specificlanguages.mps.deps.extractor;

import com.specificlanguages.mps.deps.BuildGeneratorOptionsDeps;
import com.specificlanguages.mps.deps.BuildLanguageIds;
import com.specificlanguages.mps.deps.BuildProjectDeps;
import com.specificlanguages.mps.deps.ListedModuleDeps;
import com.specificlanguages.mps.deps.ListedModuleKind;
import com.specificlanguages.mps.deps.ModuleDepsFormatException;
import com.specificlanguages.mps.deps.ModuleId;
import com.specificlanguages.mps.deps.NodeReference;
import com.specificlanguages.mps.deps.PathSpec;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import jetbrains.mps.smodel.adapter.structure.MetaAdapterFactory;
import org.jetbrains.mps.openapi.language.SAbstractConcept;
import org.jetbrains.mps.openapi.language.SConcept;
import org.jetbrains.mps.openapi.language.SContainmentLink;
import org.jetbrains.mps.openapi.language.SProperty;
import org.jetbrains.mps.openapi.language.SReferenceLink;
import org.jetbrains.mps.openapi.model.SModel;
import org.jetbrains.mps.openapi.model.SModelReference;
import org.jetbrains.mps.openapi.model.SNode;
import org.jetbrains.mps.openapi.model.SNodeId;
import org.jetbrains.mps.openapi.model.SReference;
import org.jetbrains.mps.openapi.module.SModule;
import org.jspecify.annotations.Nullable;

/**
 * Extracts {@link BuildProjectDeps} from {@code jetbrains.mps.build.structure.BuildProject} root nodes in a build
 * solution's models.
 */
final class BuildProjectNodeExtractor {
    private static final UUID LANG_CORE = BuildLanguageIds.LANG_CORE;
    static final UUID LANG_BUILD = BuildLanguageIds.LANG_BUILD;
    static final UUID LANG_BUILD_MPS = BuildLanguageIds.LANG_BUILD_MPS;
    static final UUID LANG_BUILD_MPS_TESTS = BuildLanguageIds.LANG_BUILD_MPS_TESTS;

    private static final SProperty INAMED_NAME = prop(
            LANG_CORE,
            BuildLanguageIds.INAMED_CONCEPT_ID,
            BuildLanguageIds.INAMED_NAME_PROPERTY_ID,
            "name");

    private static final SConcept BUILD_PROJECT = concept(
            LANG_BUILD, BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID, "jetbrains.mps.build.structure.BuildProject");
    private static final SProperty BUILD_PROJECT_INTERNAL_BASE_DIRECTORY = prop(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID,
            BuildLanguageIds.BUILD_PROJECT_INTERNAL_BASE_DIRECTORY_PROPERTY_ID,
            "internalBaseDirectory");
    private static final SContainmentLink BUILD_PROJECT_SCRIPTS_DIR = child(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID,
            BuildLanguageIds.BUILD_PROJECT_SCRIPTS_DIR_LINK_ID,
            "scriptsDir");
    private static final SProperty BUILD_PROJECT_FILE_NAME = prop(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID,
            BuildLanguageIds.BUILD_PROJECT_FILE_NAME_PROPERTY_ID,
            "fileName");
    private static final SContainmentLink BUILD_PROJECT_PLUGINS = child(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID,
            BuildLanguageIds.BUILD_PROJECT_PLUGINS_LINK_ID,
            "plugins");
    private static final SContainmentLink BUILD_PROJECT_PARTS =
            child(LANG_BUILD, BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID, 7389400916848080626L, "parts");
    private static final SContainmentLink BUILD_PROJECT_MACROS =
            child(LANG_BUILD, BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID, 5617550519002745378L, "macros");
    private static final SContainmentLink BUILD_PROJECT_DEPENDENCIES = child(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID,
            BuildLanguageIds.BUILD_PROJECT_DEPENDENCIES_LINK_ID,
            "dependencies");
    private static final SContainmentLink BUILD_PROJECT_LAYOUT =
            child(LANG_BUILD, BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID, 5617550519002745372L, "layout");
    private static final SContainmentLink BUILD_PROJECT_ASPECTS =
            child(LANG_BUILD, BuildLanguageIds.BUILD_PROJECT_CONCEPT_ID, 3542413272732620719L, "aspects");

    private static final SConcept BUILD_JAVA_PLUGIN =
            concept(LANG_BUILD, 6647099934206700647L, "jetbrains.mps.build.structure.BuildJavaPlugin");
    private static final SConcept BUILD_MPS_PLUGIN =
            concept(LANG_BUILD_MPS, 868032131020265945L, "jetbrains.mps.build.mps.structure.BuildMPSPlugin");
    private static final SProperty BUILD_MPS_PLUGIN_USE_MAKE_TASK =
            prop(LANG_BUILD_MPS, 868032131020265945L, 4571516170012626612L, "useMakeTask");

    private static final SConcept BUILD_PROJECT_DEPENDENCY = concept(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_DEPENDENCY_CONCEPT_ID,
            "jetbrains.mps.build.structure.BuildProjectDependency");
    private static final SReferenceLink BUILD_PROJECT_DEPENDENCY_SCRIPT = ref(
            LANG_BUILD,
            BuildLanguageIds.BUILD_PROJECT_DEPENDENCY_CONCEPT_ID,
            BuildLanguageIds.BUILD_PROJECT_DEPENDENCY_SCRIPT_LINK_ID,
            "script");

    private static final SConcept BUILD_FOLDER_MACRO =
            concept(LANG_BUILD, 7389400916848136194L, "jetbrains.mps.build.structure.BuildFolderMacro");
    private static final SContainmentLink BUILD_FOLDER_MACRO_DEFAULT_PATH =
            child(LANG_BUILD, 7389400916848136194L, 7389400916848144618L, "defaultPath");

    private static final SConcept BUILD_SOURCE_PROJECT_RELATIVE_PATH = concept(
            LANG_BUILD,
            BuildLanguageIds.BUILD_SOURCE_PROJECT_RELATIVE_PATH_CONCEPT_ID,
            "jetbrains.mps.build.structure.BuildSourceProjectRelativePath");
    private static final SConcept BUILD_SOURCE_MACRO_RELATIVE_PATH =
            concept(LANG_BUILD, 7389400916848153117L, "jetbrains.mps.build.structure.BuildSourceMacroRelativePath");
    private static final SReferenceLink BUILD_SOURCE_MACRO_RELATIVE_PATH_MACRO =
            ref(LANG_BUILD, 7389400916848153117L, 7389400916848153130L, "macro");
    private static final SContainmentLink BUILD_RELATIVE_PATH_COMPOSITE_PART = child(
            LANG_BUILD,
            BuildLanguageIds.BUILD_RELATIVE_PATH_CONCEPT_ID,
            BuildLanguageIds.BUILD_RELATIVE_PATH_COMPOSITE_PART_LINK_ID,
            "compositePart");
    private static final SProperty BUILD_COMPOSITE_PATH_HEAD = prop(
            LANG_BUILD,
            BuildLanguageIds.BUILD_COMPOSITE_PATH_CONCEPT_ID,
            BuildLanguageIds.BUILD_COMPOSITE_PATH_HEAD_PROPERTY_ID,
            "head");
    private static final SContainmentLink BUILD_COMPOSITE_PATH_TAIL = child(
            LANG_BUILD,
            BuildLanguageIds.BUILD_COMPOSITE_PATH_CONCEPT_ID,
            BuildLanguageIds.BUILD_COMPOSITE_PATH_TAIL_LINK_ID,
            "tail");

    private static final SConcept BUILD_SOURCE_JAVA_OPTIONS =
            concept(LANG_BUILD, 927724900262033858L, "jetbrains.mps.build.structure.BuildSource_JavaOptions");
    private static final SProperty BUILD_SOURCE_JAVA_OPTIONS_JAVA_LEVEL =
            prop(LANG_BUILD, 927724900262033858L, 6998860900671147996L, "javaLevel");

    private static final SConcept BUILD_MPS_GROUP =
            concept(LANG_BUILD_MPS, 1500819558095907805L, "jetbrains.mps.build.mps.structure.BuildMps_Group");
    private static final SContainmentLink BUILD_MPS_GROUP_MODULES =
            child(LANG_BUILD_MPS, 1500819558095907805L, 1500819558095907806L, "modules");
    private static final SContainmentLink BUILD_MPS_ABSTRACT_MODULE_PATH =
            child(LANG_BUILD_MPS, 322010710375871467L, 322010710375956261L, "path");
    private static final SProperty BUILD_MPS_ABSTRACT_MODULE_UUID =
            prop(LANG_BUILD_MPS, 322010710375871467L, 322010710375892619L, "uuid");
    private static final SContainmentLink BUILD_MPS_LANGUAGE_GENERATOR =
            child(LANG_BUILD_MPS, 3189788309731840248L, 9200313594498201639L, "generator");
    private static final SConcept BUILD_MPS_SOLUTION =
            concept(LANG_BUILD_MPS, 3189788309731840247L, "jetbrains.mps.build.mps.structure.BuildMps_Solution");
    private static final SConcept BUILD_MPS_LANGUAGE =
            concept(LANG_BUILD_MPS, 3189788309731840248L, "jetbrains.mps.build.mps.structure.BuildMps_Language");
    private static final SConcept BUILD_MPS_DEVKIT =
            concept(LANG_BUILD_MPS, 322010710375794190L, "jetbrains.mps.build.mps.structure.BuildMps_DevKit");
    private static final SConcept BUILD_MPS_GENERATOR =
            concept(LANG_BUILD_MPS, 5507251971038816436L, "jetbrains.mps.build.mps.structure.BuildMps_Generator");

    private static final SConcept BUILD_MPS_GENERATOR_OPTIONS =
            concept(LANG_BUILD_MPS, 4297162197620964123L, "jetbrains.mps.build.mps.structure.BuildMps_GeneratorOptions");
    private static final SProperty GENERATOR_OPTIONS_STRICT =
            prop(LANG_BUILD_MPS, 4297162197620964123L, 4297162197620978188L, "strict");
    private static final SProperty GENERATOR_OPTIONS_PARALLEL =
            prop(LANG_BUILD_MPS, 4297162197620964123L, 4297162197620978190L, "parallel");
    private static final SProperty GENERATOR_OPTIONS_PARALLEL_THREADS =
            prop(LANG_BUILD_MPS, 4297162197620964123L, 4297162197620978193L, "parallelThreads");
    private static final SProperty GENERATOR_OPTIONS_INPLACE =
            prop(LANG_BUILD_MPS, 4297162197620964123L, 4297162197621031140L, "inplace");
    private static final SProperty GENERATOR_OPTIONS_HIDE_WARNINGS =
            prop(LANG_BUILD_MPS, 4297162197620964123L, 3938719774425307123L, "hideWarnings");
    private static final SProperty GENERATOR_OPTIONS_CREATE_STATIC_REFS =
            prop(LANG_BUILD_MPS, 4297162197620964123L, 6535001758416941941L, "createStaticRefs");

    private static final SConcept BUILD_MODULE_TESTS_PLUGIN = concept(
            LANG_BUILD_MPS_TESTS,
            BuildLanguageIds.BUILD_MODULE_TESTS_PLUGIN_CONCEPT_ID,
            "jetbrains.mps.build.mps.tests.structure.BuildModuleTestsPlugin");

    private BuildProjectNodeExtractor() {}

    /** Extracts all {@code BuildProject} roots from the models of {@code solution}. Must run in a model read action. */
    static List<BuildProjectDeps> extractFrom(SModule solution) {
        List<BuildProjectDeps> result = new ArrayList<>();
        for (SModel model : solution.getModels()) {
            if (MpsModuleDepsExtractor.isIgnoredModel(model)) {
                continue;
            }
            String modelId = model.getModelId().toString();
            for (SNode root : model.getRootNodes()) {
                if (BUILD_PROJECT.equals(root.getConcept())) {
                    result.add(new ProjectReader(root, modelId, model.getName().getValue()).read());
                }
            }
        }
        return result;
    }

    private static final class ProjectReader {
        private record BuildProjectMacro(String name, SNode node) {}

        private final SNode project;
        private final String modelId;
        private final String modelName;
        private final String name;
        private final Path baseRelative;
        private final Map<String, BuildProjectMacro> buildProjectMacrosById;

        ProjectReader(SNode project, String modelId, String modelName) {
            this.project = project;
            this.modelId = modelId;
            this.modelName = modelName;
            String projectName = property(project, INAMED_NAME);
            if (projectName == null || projectName.isEmpty()) {
                throw new ModuleDepsFormatException(
                        modelName + ": build project " + project.getNodeId() + " has no name");
            }
            this.name = projectName;
            this.baseRelative =
                    BuildLanguageIds.baseRelative(property(project, BUILD_PROJECT_INTERNAL_BASE_DIRECTORY));
            this.buildProjectMacrosById = new LinkedHashMap<>();
            for (SNode macro : project.getChildren(BUILD_PROJECT_MACROS)) {
                if (BUILD_FOLDER_MACRO.equals(macro.getConcept())) {
                    String nodeId = macro.getNodeId().toString();
                    String macroName = Objects.requireNonNullElse(property(macro, INAMED_NAME), nodeId);
                    buildProjectMacrosById.put(nodeId, new BuildProjectMacro(macroName, macro));
                }
            }
        }

        BuildProjectDeps read() {
            String scriptsRelative = resolveScriptsDirRelative(firstChild(project, BUILD_PROJECT_SCRIPTS_DIR));
            String antBuildScript = PathSpec.normalizeRelative(BuildLanguageIds.resolveAntBuildScript(
                    baseRelative, scriptsRelative, property(project, BUILD_PROJECT_FILE_NAME)));
            List<NodeReference> dependencies = readDependencies();
            Map<String, PathSpec> macros = readFolderMacros();

            BuildProjectDetailsExtractor detailsExtractor =
                    new BuildProjectDetailsExtractor(baseRelative, pathNode -> pathSpecOf(pathNode, "path"));

            for (SNode macro : project.getChildren(BUILD_PROJECT_MACROS)) {
                if (!BUILD_FOLDER_MACRO.equals(macro.getConcept())) {
                    detailsExtractor.readNonFolderMacro(macro);
                }
            }

            boolean testBuild = false;
            boolean useMakeTask = false;
            for (SNode plugin : project.getChildren(BUILD_PROJECT_PLUGINS)) {
                SAbstractConcept concept = plugin.getConcept();
                if (BUILD_MODULE_TESTS_PLUGIN.equals(concept)) {
                    testBuild = true;
                } else if (BUILD_MPS_PLUGIN.equals(concept)) {
                    useMakeTask = flag(plugin, BUILD_MPS_PLUGIN_USE_MAKE_TASK);
                } else if (!BUILD_JAVA_PLUGIN.equals(concept)) {
                    detailsExtractor.recordUnknownConcept(plugin);
                }
            }

            List<ListedModuleDeps> listedModules = new ArrayList<>();
            SNode generatorOptionsNode = null;
            SNode javaOptions = null;
            for (SNode part : project.getChildren(BUILD_PROJECT_PARTS)) {
                SAbstractConcept concept = part.getConcept();
                if (BUILD_MPS_GROUP.equals(concept)) {
                    for (SNode member : part.getChildren(BUILD_MPS_GROUP_MODULES)) {
                        if (!tryReadModuleNode(member, useMakeTask, listedModules, detailsExtractor)) {
                            detailsExtractor.recordUnknownConcept(member);
                        }
                    }
                } else if (BUILD_MPS_GENERATOR_OPTIONS.equals(concept)) {
                    if (generatorOptionsNode == null) {
                        generatorOptionsNode = part;
                    }
                } else if (BUILD_SOURCE_JAVA_OPTIONS.equals(concept)) {
                    if (javaOptions == null) {
                        javaOptions = part;
                    }
                } else if (!tryReadModuleNode(part, useMakeTask, listedModules, detailsExtractor)) {
                    detailsExtractor.readNonModulePart(part);
                }
            }

            BuildGeneratorOptionsDeps generatorOptions =
                    generatorOptionsNode == null ? null : generatorOptions(generatorOptionsNode);
            String javaLevel = javaOptions == null ? null : property(javaOptions, BUILD_SOURCE_JAVA_OPTIONS_JAVA_LEVEL);

            SNode layout = firstChild(project, BUILD_PROJECT_LAYOUT);
            if (layout != null) {
                detailsExtractor.readLayoutNode(layout);
            }
            for (SNode aspect : project.getChildren(BUILD_PROJECT_ASPECTS)) {
                detailsExtractor.readAspect(aspect);
            }

            return new BuildProjectDeps(
                    new NodeReference(modelId, project.getNodeId().toString()),
                    name,
                    antBuildScript,
                    testBuild,
                    useMakeTask,
                    dependencies,
                    generatorOptions,
                    javaLevel,
                    macros,
                    listedModules,
                    detailsExtractor.buildInputs(),
                    detailsExtractor.testReports(),
                    detailsExtractor.unknownConcepts());
        }

        private List<NodeReference> readDependencies() {
            List<NodeReference> dependencies = new ArrayList<>();
            for (SNode dependency : project.getChildren(BUILD_PROJECT_DEPENDENCIES)) {
                if (!BUILD_PROJECT_DEPENDENCY.equals(dependency.getConcept())) {
                    continue;
                }
                NodeReference target = referenceTarget(dependency, BUILD_PROJECT_DEPENDENCY_SCRIPT);
                if (target == null) {
                    throw new ModuleDepsFormatException(modelName + ": build project dependency "
                            + dependency.getNodeId() + " of build project " + name + " has no target script");
                }
                dependencies.add(target);
            }
            return dependencies;
        }

        private Map<String, PathSpec> readFolderMacros() {
            Map<String, PathSpec> result = new LinkedHashMap<>();
            for (BuildProjectMacro macro : buildProjectMacrosById.values()) {
                SNode defaultPath = firstChild(macro.node(), BUILD_FOLDER_MACRO_DEFAULT_PATH);
                if (defaultPath != null) {
                    result.put(macro.name(), pathSpecOf(defaultPath, "build project macro " + macro.name()));
                }
            }
            return result;
        }

        private @Nullable String resolveScriptsDirRelative(@Nullable SNode scriptsDirNode) {
            if (scriptsDirNode == null) {
                return null;
            }
            if (!BUILD_SOURCE_PROJECT_RELATIVE_PATH.equals(scriptsDirNode.getConcept())) {
                throw unsupportedPathException("scripts directory of build project " + name, scriptsDirNode.getConcept());
            }
            return compositePath(scriptsDirNode);
        }

        private boolean tryReadModuleNode(
                SNode node,
                boolean useMakeTask,
                List<ListedModuleDeps> listedModules,
                BuildProjectDetailsExtractor detailsExtractor) {
            SAbstractConcept concept = node.getConcept();
            if (BUILD_MPS_GENERATOR.equals(concept)) {
                detailsExtractor.addPathAsSingleFile(firstChild(node, BUILD_MPS_ABSTRACT_MODULE_PATH));
                detailsExtractor.readModuleContents(node, useMakeTask);
                return true;
            }
            ListedModuleKind kind = moduleKind(concept);
            if (kind == null) {
                return false;
            }
            String moduleName = Objects.requireNonNullElse(property(node, INAMED_NAME), node.getNodeId().toString());
            SNode pathNode = firstChild(node, BUILD_MPS_ABSTRACT_MODULE_PATH);
            if (pathNode == null) {
                throw new ModuleDepsFormatException(
                        modelName + ": module " + moduleName + " of build project " + name + " has no path");
            }
            List<ModuleId> generators = new ArrayList<>();
            for (SNode generator : node.getChildren(BUILD_MPS_LANGUAGE_GENERATOR)) {
                generators.add(id(generator, "generator of module " + moduleName));
                detailsExtractor.readModuleContents(generator, useMakeTask);
            }
            listedModules.add(new ListedModuleDeps(
                    id(node, "module " + moduleName),
                    moduleName,
                    kind,
                    pathSpecOf(pathNode, "module " + moduleName),
                    generators));
            if (kind != ListedModuleKind.DEVKIT) {
                detailsExtractor.readModuleContents(node, useMakeTask);
            }
            return true;
        }

        private PathSpec pathSpecOf(SNode pathNode, String context) {
            if (!isStandardPathConcept(pathNode.getConcept())) {
                throw unsupportedPathException(context, pathNode.getConcept());
            }
            PathSpec spec = decodeStandardPath(pathNode);
            if (spec == null) {
                throw new ModuleDepsFormatException(modelName + ": " + context
                        + " refers to a macro that is not a build project macro of build project " + name);
            }
            return spec;
        }

        private @Nullable PathSpec decodeStandardPath(SNode pathNode) {
            if (BUILD_SOURCE_PROJECT_RELATIVE_PATH.equals(pathNode.getConcept())) {
                String rel = compositePath(pathNode);
                Path combined = rel.isEmpty() ? baseRelative : baseRelative.resolve(rel);
                return new PathSpec.Relative(PathSpec.normalizeRelative(combined));
            }
            if (BUILD_SOURCE_MACRO_RELATIVE_PATH.equals(pathNode.getConcept())) {
                NodeReference macroRef = referenceTarget(pathNode, BUILD_SOURCE_MACRO_RELATIVE_PATH_MACRO);
                if (macroRef == null || !macroRef.modelId().equals(modelId)) {
                    return null;
                }
                BuildProjectMacro macro = buildProjectMacrosById.get(macroRef.nodeId());
                if (macro == null) {
                    return null;
                }
                return new PathSpec.MacroRelative(macro.name(), compositePath(pathNode));
            }
            return null;
        }

        private ModuleDepsFormatException unsupportedPathException(String context, SAbstractConcept concept) {
            return new ModuleDepsFormatException(
                    modelName + ": " + context + " has an unsupported path (concept " + concept.getName() + ")");
        }

        private ModuleId id(SNode module, String context) {
            String uuid = property(module, BUILD_MPS_ABSTRACT_MODULE_UUID);
            if (uuid == null || uuid.isEmpty()) {
                throw new ModuleDepsFormatException(
                        modelName + ": " + context + " of build project " + name + " has no module ID (uuid)");
            }
            return new ModuleId(uuid);
        }

        private static @Nullable ListedModuleKind moduleKind(SAbstractConcept concept) {
            if (BUILD_MPS_LANGUAGE.equals(concept)) {
                return ListedModuleKind.LANGUAGE;
            }
            if (BUILD_MPS_SOLUTION.equals(concept)) {
                return ListedModuleKind.SOLUTION;
            }
            if (BUILD_MPS_DEVKIT.equals(concept)) {
                return ListedModuleKind.DEVKIT;
            }
            return null;
        }

        private static BuildGeneratorOptionsDeps generatorOptions(SNode options) {
            String threadsValue = property(options, GENERATOR_OPTIONS_PARALLEL_THREADS);
            int threads;
            try {
                threads = threadsValue == null ? 0 : Integer.parseInt(threadsValue);
            } catch (NumberFormatException e) {
                threads = 0;
            }
            return new BuildGeneratorOptionsDeps(
                    flag(options, GENERATOR_OPTIONS_STRICT),
                    flag(options, GENERATOR_OPTIONS_PARALLEL) ? Math.max(threads, 1) : 1,
                    flag(options, GENERATOR_OPTIONS_INPLACE),
                    flag(options, GENERATOR_OPTIONS_HIDE_WARNINGS),
                    flag(options, GENERATOR_OPTIONS_CREATE_STATIC_REFS));
        }

        private static boolean flag(SNode node, SProperty property) {
            return Boolean.parseBoolean(property(node, property));
        }

        private static String compositePath(SNode pathNode) {
            List<String> segments = new ArrayList<>();
            for (SNode part = firstChild(pathNode, BUILD_RELATIVE_PATH_COMPOSITE_PART);
                    part != null;
                    part = firstChild(part, BUILD_COMPOSITE_PATH_TAIL)) {
                String head = property(part, BUILD_COMPOSITE_PATH_HEAD);
                if (head != null && !head.isEmpty()) {
                    segments.add(head);
                }
            }
            return String.join("/", segments);
        }
    }

    static boolean isStandardPathConcept(SAbstractConcept concept) {
        return BUILD_SOURCE_PROJECT_RELATIVE_PATH.equals(concept) || BUILD_SOURCE_MACRO_RELATIVE_PATH.equals(concept);
    }

    static @Nullable String property(SNode node, SProperty property) {
        return node.getProperty(property);
    }

    static @Nullable SNode firstChild(SNode node, SContainmentLink link) {
        for (SNode child : node.getChildren(link)) {
            return child;
        }
        return null;
    }

    private static @Nullable NodeReference referenceTarget(SNode node, SReferenceLink link) {
        SReference reference = node.getReference(link);
        if (reference == null) {
            return null;
        }
        SModelReference targetModel = reference.getTargetSModelReference();
        SNodeId targetNodeId = reference.getTargetNodeId();
        if (targetModel == null || targetNodeId == null) {
            return null;
        }
        return new NodeReference(targetModel.getModelId().toString(), targetNodeId.toString());
    }

    static SConcept concept(UUID lang, long conceptId, String name) {
        return MetaAdapterFactory.getConcept(
                lang.getMostSignificantBits(), lang.getLeastSignificantBits(), conceptId, name);
    }

    static SProperty prop(UUID lang, long conceptId, long propId, String name) {
        return MetaAdapterFactory.getProperty(
                lang.getMostSignificantBits(), lang.getLeastSignificantBits(), conceptId, propId, name);
    }

    static SContainmentLink child(UUID lang, long conceptId, long linkId, String name) {
        return MetaAdapterFactory.getContainmentLink(
                lang.getMostSignificantBits(), lang.getLeastSignificantBits(), conceptId, linkId, name);
    }

    private static SReferenceLink ref(UUID lang, long conceptId, long linkId, String name) {
        return MetaAdapterFactory.getReferenceLink(
                lang.getMostSignificantBits(), lang.getLeastSignificantBits(), conceptId, linkId, name);
    }
}
