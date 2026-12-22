package com.specificlanguages.mps.deps.extractor;

import com.specificlanguages.mps.deps.BuildProjectDeps;
import com.specificlanguages.mps.deps.DevKitDeps;
import com.specificlanguages.mps.deps.GenerationPlanDeps;
import com.specificlanguages.mps.deps.GeneratorDeps;
import com.specificlanguages.mps.deps.LanguageDeps;
import com.specificlanguages.mps.deps.ModuleDeps;
import com.specificlanguages.mps.deps.ModuleDepsFile;
import com.specificlanguages.mps.deps.ModuleDepsJson;
import com.specificlanguages.mps.deps.ModuleId;
import com.specificlanguages.mps.deps.PathSpec;
import com.specificlanguages.mps.deps.SolutionDeps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import jetbrains.mps.generator.impl.GenPlanTranslator;
import jetbrains.mps.generator.impl.plan.DependencyCollectorPlanBuilder;
import jetbrains.mps.project.AbstractModule;
import jetbrains.mps.project.DevKit;
import jetbrains.mps.project.Project;
import jetbrains.mps.project.Solution;
import jetbrains.mps.project.facets.DocumentationFacet;
import jetbrains.mps.project.facets.GenerationTargetFacet;
import jetbrains.mps.project.facets.JavaModuleFacet;
import jetbrains.mps.project.facets.PlainTextTargetFacet;
import jetbrains.mps.project.facets.TestsFacet;
import jetbrains.mps.project.structure.model.ModelRootDescriptor;
import jetbrains.mps.project.structure.modules.Dependency;
import jetbrains.mps.project.structure.modules.DevkitDescriptor;
import jetbrains.mps.project.structure.modules.GeneratorDescriptor;
import jetbrains.mps.project.structure.modules.LanguageDescriptor;
import jetbrains.mps.project.structure.modules.ModuleDescriptor;
import jetbrains.mps.smodel.Generator;
import jetbrains.mps.smodel.Language;
import jetbrains.mps.smodel.ModelAccessHelper;
import jetbrains.mps.smodel.SModelInternal;
import jetbrains.mps.smodel.SModelStereotype;
import jetbrains.mps.smodel.adapter.ids.MetaIdHelper;
import jetbrains.mps.vfs.IFile;
import org.jetbrains.mps.openapi.language.SLanguage;
import org.jetbrains.mps.openapi.model.SModel;
import org.jetbrains.mps.openapi.model.SModelReference;
import org.jetbrains.mps.openapi.model.SNode;
import org.jetbrains.mps.openapi.model.SReference;
import org.jetbrains.mps.openapi.module.SDependencyScope;
import org.jetbrains.mps.openapi.module.SModule;
import org.jetbrains.mps.openapi.module.SModuleFacet;
import org.jetbrains.mps.openapi.module.SModuleReference;
import org.jetbrains.mps.openapi.module.SRepository;
import org.jetbrains.mps.openapi.persistence.Memento;
import org.jspecify.annotations.Nullable;

/**
 * Extracts {@code <descriptor>.deps.json} files for MPS project modules using MPS's own OpenAPI and core APIs.
 *
 * <p>Safe to invoke from both headless {@code EnvironmentKind.MPS} workers and an MPS design-time plugin: all extracted
 * paths are normalized relative to the module directory (or shrunk against {@code pathVariables}), and runtime-only
 * model root factories are bypassed so both worlds produce byte-identical output.
 */
public final class MpsModuleDepsExtractor {
    private static final String GENPLAN_LANGUAGE_ID = "7ab1a6fa-0a11-4b95-9e48-75f363d6cb00";

    private MpsModuleDepsExtractor() {}

    /** Stub and synthetic {@code @descriptor} models are not authored models and are excluded from extraction. */
    static boolean isIgnoredModel(SModel model) {
        return SModelStereotype.isStubModel(model) || SModelStereotype.isDescriptorModel(model);
    }

    /**
     * Extracts {@link ModuleDepsFile} entries for every module of {@code project} (including generators of languages),
     * keyed by the target {@code <descriptor>.deps.json} path in deterministic sorted order.
     *
     * @param project open MPS project
     * @param projectDir optional MPS project root directory used to expand {@code ${project}} path variables
     * @param pathVariables named path variables used to shrink non-module-local paths portably
     * @param mpsHome optional MPS home directory; Java libraries inside {@code mpsHome} are omitted from {@code sources}
     *     because the MPS distribution is fingerprinted separately
     */
    public static Map<Path, ModuleDepsFile> extractProject(
            Project project,
            @Nullable Path projectDir,
            Map<String, Path> pathVariables,
            @Nullable Path mpsHome) {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(pathVariables, "pathVariables");
        ModelAccessHelper modelAccess = new ModelAccessHelper(project.getModelAccess());
        return modelAccess.runReadAction(() -> extractModules(
                project.getProjectModulesWithGenerators(),
                project.getRepository(),
                projectDir,
                pathVariables,
                mpsHome));
    }

    /**
     * Extracts {@link ModuleDepsFile} entries for {@code modules}, grouped by descriptor file. Must run inside a model
     * read action.
     */
    public static Map<Path, ModuleDepsFile> extractModules(
            Collection<? extends SModule> modules,
            SRepository repository,
            @Nullable Path projectDir,
            Map<String, Path> pathVariables,
            @Nullable Path mpsHome) {
        Map<String, Path> normalizedVariables = normalizeVariableMap(pathVariables);
        List<Map.Entry<String, Path>> sortedPathVariables = sortPathVariables(normalizedVariables);
        Path normalizedMpsHome = mpsHome == null ? null : normalizePath(mpsHome);
        Path normalizedProjectDir = projectDir == null ? null : normalizePath(projectDir);

        Map<Path, List<ModuleDeps>> byDescriptor = new TreeMap<>();
        for (SModule module : modules) {
            if (!(module instanceof AbstractModule abstractModule)) {
                continue;
            }
            IFile descriptorIFile = abstractModule.getDescriptorFile();
            if (descriptorIFile == null) {
                continue;
            }
            Path descriptorPath = normalizePath(Path.of(descriptorIFile.getPath()));
            Path moduleDirectory = descriptorPath.getParent();
            if (moduleDirectory == null) {
                continue;
            }
            PathShrinker shrinker = new PathShrinker(
                    moduleDirectory, normalizedVariables, sortedPathVariables, normalizedMpsHome, normalizedProjectDir);
            ModuleDeps extracted = extractModule(abstractModule, repository, shrinker);
            if (extracted != null) {
                byDescriptor.computeIfAbsent(descriptorPath, ignored -> new ArrayList<>()).add(extracted);
            }
        }

        Map<Path, ModuleDepsFile> result = new TreeMap<>();
        for (Map.Entry<Path, List<ModuleDeps>> entry : byDescriptor.entrySet()) {
            Path depsFile = ModuleDepsFile.depsFileFor(entry.getKey());
            result.put(depsFile, ModuleDepsFile.v1(entry.getValue()));
        }
        return result;
    }

    /** Writes all extracted {@code .deps.json} files to disk, returning the paths written or updated. */
    public static List<Path> writeAll(Map<Path, ModuleDepsFile> extracted) {
        return ModuleDepsJson.writeAll(extracted);
    }

    /**
     * Checks all extracted {@code .deps.json} files against what is currently on disk and returns human-readable
     * mismatch descriptions (empty list when everything is up to date).
     */
    public static List<String> diffAll(Map<Path, ModuleDepsFile> extracted) {
        return ModuleDepsJson.diffAll(extracted);
    }

    private static @Nullable ModuleDeps extractModule(
            AbstractModule module, SRepository repository, PathShrinker shrinker) {
        ModuleDescriptor descriptor = module.getModuleDescriptor();
        if (descriptor == null) {
            return null;
        }
        ModuleId id = new ModuleId(module.getModuleReference().getModuleId().toString());
        String name = module.getModuleName();
        if (name == null) {
            name = id.value();
        }

        if (module instanceof DevKit && descriptor instanceof DevkitDescriptor dd) {
            return extractDevKit(name, id, dd, repository);
        }

        ModelImports imports = collectModelImports(module);
        Map<String, List<ModuleId>> dependencies = collectDependencies(descriptor);
        List<PathSpec> sources = collectSources(module, descriptor, shrinker);
        OutputInfo outputInfo = collectOutputs(module, shrinker);

        if (module instanceof Language && descriptor instanceof LanguageDescriptor ld) {
            List<ModuleId> extended = moduleIdsOf(ld.getExtendedLanguages());
            List<ModuleId> runtimes = moduleIdsOf(ld.getRuntimeModules());
            List<ModuleId> generators = ld.getGenerators().stream()
                    .map(g -> new ModuleId(g.getId().toString()))
                    .toList();
            return new LanguageDeps(
                    name,
                    id,
                    outputInfo.made,
                    sources,
                    outputInfo.outputRoot,
                    outputInfo.outputs,
                    dependencies,
                    imports.usedLanguages,
                    imports.importedDevKits,
                    imports.engagedLanguages,
                    extended,
                    runtimes,
                    generators);
        }

        if (module instanceof Generator generator && descriptor instanceof GeneratorDescriptor gd) {
            ModuleId sourceLanguage = languageModuleId(generator.sourceLanguage());
            List<ModuleId> externalTemplates = moduleIdsOf(gd.getDepGenerators());
            return new GeneratorDeps(
                    name,
                    id,
                    sourceLanguage,
                    outputInfo.made,
                    sources,
                    outputInfo.outputRoot,
                    outputInfo.outputs,
                    dependencies,
                    imports.usedLanguages,
                    imports.importedDevKits,
                    imports.engagedLanguages,
                    externalTemplates);
        }

        if (module instanceof Solution) {
            List<BuildProjectDeps> buildProjects = BuildProjectNodeExtractor.extractFrom(module);
            return new SolutionDeps(
                    name,
                    id,
                    outputInfo.made,
                    sources,
                    outputInfo.outputRoot,
                    outputInfo.outputs,
                    dependencies,
                    imports.usedLanguages,
                    imports.importedDevKits,
                    imports.engagedLanguages,
                    buildProjects);
        }

        return null;
    }

    private static DevKitDeps extractDevKit(
            String name, ModuleId id, DevkitDescriptor dd, SRepository repository) {
        List<ModuleId> exportedLanguages = moduleIdsOf(dd.getExportedLanguages());
        List<ModuleId> exportedSolutions = moduleIdsOf(dd.getExportedSolutions());
        List<ModuleId> extendedDevKits = moduleIdsOf(dd.getExtendedDevkits());
        GenerationPlanDeps generationPlan = extractGenerationPlan(dd, repository);
        return new DevKitDeps(name, id, exportedLanguages, exportedSolutions, extendedDevKits, generationPlan);
    }

    private static @Nullable GenerationPlanDeps extractGenerationPlan(DevkitDescriptor dd, SRepository repository) {
        SModelReference planRef = dd.getAssociatedGenPlan();
        if (planRef == null) {
            return null;
        }
        Set<ModuleId> planModules = new LinkedHashSet<>();
        SModuleReference planRefModule = planRef.getModuleReference();
        if (planRefModule != null && planRefModule.getModuleId() != null) {
            planModules.add(new ModuleId(planRefModule.getModuleId().toString()));
        }

        SModel planModel = planRef.resolve(repository);
        if (planModel == null) {
            throw new IllegalStateException("Devkit '" + dd.getNamespace() + "' references generation plan model '"
                    + planRef.getName().getValue() + "', which could not be resolved in the MPS repository.");
        }
        SModule owner = planModel.getModule();
        if (owner != null) {
            planModules.add(new ModuleId(owner.getModuleReference().getModuleId().toString()));
        }

        collectTransitivePlanModules(dd.getNamespace(), planModel, repository, planModules);

        List<ModuleId> requiredLanguages = new ArrayList<>();
        List<ModuleId> requiredGenerators = new ArrayList<>();
        GenPlanTranslator translator = GenPlanTranslator.fromGenPlanModel(planModel);
        if (translator != null) {
            DependencyCollectorPlanBuilder collector = new DependencyCollectorPlanBuilder();
            translator.feed(collector);
            for (SLanguage lang : collector.getRequiredLanguages()) {
                requiredLanguages.add(languageModuleId(lang));
            }
            for (SModuleReference genRef : collector.getRequiredGenerators()) {
                if (genRef.getModuleId() != null) {
                    requiredGenerators.add(new ModuleId(genRef.getModuleId().toString()));
                }
            }
        }
        return new GenerationPlanDeps(new ArrayList<>(planModules), requiredLanguages, requiredGenerators);
    }

    /**
     * Walks node references from {@code rootPlanModel} to find any other models defining referenced generation plans
     * (via {@code IncludePlan}, {@code Fork}, {@code PlanContribution}, or cross-plan checkpoint declarations) and
     * records their owning module IDs in {@code planModules}.
     */
    private static void collectTransitivePlanModules(
            @Nullable String devkitName, SModel rootPlanModel, SRepository repository, Set<ModuleId> planModules) {
        Set<SModelReference> visited = new HashSet<>();
        Deque<SModel> pending = new ArrayDeque<>();
        visited.add(rootPlanModel.getReference());
        pending.add(rootPlanModel);

        while (!pending.isEmpty()) {
            SModel model = pending.removeFirst();
            for (SNode root : model.getRootNodes()) {
                collectReferencedPlanModels(devkitName, model, root, repository, visited, pending, planModules);
            }
        }
    }

    private static void collectReferencedPlanModels(
            @Nullable String devkitName,
            SModel sourceModel,
            SNode node,
            SRepository repository,
            Set<SModelReference> visited,
            Deque<SModel> pending,
            Set<ModuleId> planModules) {
        boolean isGenPlanNode = GENPLAN_LANGUAGE_ID.equals(
                MetaIdHelper.getLanguage(node.getConcept().getLanguage()).getIdValue().toString());
        for (SReference ref : node.getReferences()) {
            SModelReference targetRef = ref.getTargetSModelReference();
            if (targetRef == null || !visited.add(targetRef)) {
                continue;
            }
            SModel targetModel = targetRef.resolve(repository);
            if (targetModel == null) {
                if (isGenPlanNode) {
                    throw new IllegalStateException("Devkit '" + devkitName + "' generation plan model '"
                            + sourceModel.getName().getValue() + "' references model '"
                            + targetRef.getName().getValue()
                            + "', which could not be resolved in the MPS repository.");
                }
                continue;
            }
            if (containsGenPlanNodes(targetModel)) {
                SModule owner = targetModel.getModule();
                if (owner != null) {
                    planModules.add(new ModuleId(owner.getModuleReference().getModuleId().toString()));
                }
                pending.add(targetModel);
            }
        }
        for (SNode child : node.getChildren()) {
            collectReferencedPlanModels(devkitName, sourceModel, child, repository, visited, pending, planModules);
        }
    }

    private static boolean containsGenPlanNodes(SModel model) {
        for (SNode root : model.getRootNodes()) {
            if (GENPLAN_LANGUAGE_ID.equals(
                    MetaIdHelper.getLanguage(root.getConcept().getLanguage()).getIdValue().toString())) {
                return true;
            }
        }
        return false;
    }

    private record ModelImports(
            List<ModuleId> usedLanguages, List<ModuleId> importedDevKits, List<ModuleId> engagedLanguages) {}

    private static ModelImports collectModelImports(SModule module) {
        List<ModuleId> usedLanguages = new ArrayList<>();
        List<ModuleId> importedDevKits = new ArrayList<>();
        List<ModuleId> engagedLanguages = new ArrayList<>();
        for (SModel model : module.getModels()) {
            if (isIgnoredModel(model) || !(model instanceof SModelInternal internal)) {
                continue;
            }
            for (SLanguage lang : internal.importedLanguageIds()) {
                usedLanguages.add(languageModuleId(lang));
            }
            for (SModuleReference devkit : internal.importedDevkits()) {
                if (devkit.getModuleId() != null) {
                    importedDevKits.add(new ModuleId(devkit.getModuleId().toString()));
                }
            }
            for (SLanguage lang : internal.getLanguagesEngagedOnGeneration()) {
                engagedLanguages.add(languageModuleId(lang));
            }
        }
        return new ModelImports(usedLanguages, importedDevKits, engagedLanguages);
    }

    private static Map<String, List<ModuleId>> collectDependencies(ModuleDescriptor descriptor) {
        Map<String, List<ModuleId>> byScope = new LinkedHashMap<>();
        for (Dependency dep : descriptor.getDependencies()) {
            SModuleReference target = dep.getModuleRef();
            if (target.getModuleId() == null) {
                continue;
            }
            String scope = scopeName(dep.getScope());
            byScope.computeIfAbsent(scope, ignored -> new ArrayList<>())
                    .add(new ModuleId(target.getModuleId().toString()));
        }
        return byScope;
    }

    private static String scopeName(SDependencyScope scope) {
        return switch (scope) {
            case DEFAULT -> ModuleDeps.SCOPE_DEFAULT;
            case DESIGN -> ModuleDeps.SCOPE_DESIGN;
            case GENERATES_INTO -> ModuleDeps.SCOPE_GENERATE_INTO;
            default -> scope.identify();
        };
    }

    private static List<PathSpec> collectSources(
            AbstractModule module, ModuleDescriptor descriptor, PathShrinker shrinker) {
        List<PathSpec> result = new ArrayList<>();
        for (ModelRootDescriptor root : descriptor.getModelRootDescriptors()) {
            for (String rawRoot : modelRootRawPaths(root)) {
                PathSpec spec = shrinker.toPathSpec(rawRoot, true);
                if (spec != null) {
                    result.add(spec);
                }
            }
        }
        JavaModuleFacet javaFacet = module.getFacet(JavaModuleFacet.class);
        if (javaFacet != null) {
            for (String libPath : javaFacet.getLibraryClassPath()) {
                if (libPath == null || libPath.isEmpty()) {
                    continue;
                }
                PathSpec spec = shrinker.toPathSpec(libPath, true);
                if (spec != null) {
                    result.add(spec);
                }
            }
        }
        return result;
    }

    /**
     * Reads raw model root paths from {@link ModelRootDescriptor} mementos (preserving path-variable expressions like
     * {@code ${module}} or {@code ${my.var}}) so design-time and headless {@code MpsEnvironment} extraction agree even
     * for model root types whose factories are IDEA-only (such as {@code java_source_stubs}).
     */
    private static List<String> modelRootRawPaths(ModelRootDescriptor root) {
        Memento memento = root.getMemento();
        String contentPath = memento.get("contentPath");
        if (contentPath == null || contentPath.isEmpty()) {
            return List.of();
        }
        String normalizedBase = contentPath.replace('\\', '/');
        if (normalizedBase.endsWith("/") && normalizedBase.length() > 1) {
            normalizedBase = normalizedBase.substring(0, normalizedBase.length() - 1);
        }
        List<String> dirs = new ArrayList<>();
        for (Memento child : memento.getChildren("sourceRoot")) {
            String location = child.get("location");
            if (location != null) {
                String cleanLoc = location.replace('\\', '/');
                if (cleanLoc.isEmpty() || ".".equals(cleanLoc)) {
                    dirs.add(normalizedBase);
                } else {
                    dirs.add(normalizedBase + "/" + cleanLoc);
                }
            } else {
                String path = child.get("path");
                if (path != null && !path.isEmpty()) {
                    dirs.add(path.replace('\\', '/'));
                }
            }
        }
        if (dirs.isEmpty()) {
            dirs.add(normalizedBase);
        }
        return dirs;
    }

    private record OutputInfo(boolean made, @Nullable PathSpec outputRoot, List<PathSpec> outputs) {}

    private static OutputInfo collectOutputs(AbstractModule module, PathShrinker shrinker) {
        JavaModuleFacet javaFacet = module.getFacet(JavaModuleFacet.class);
        boolean hasGenerationTarget = false;
        Set<Path> outputDirs = new LinkedHashSet<>();

        IFile primaryOutputRoot = javaFacet != null ? javaFacet.getOutputRoot() : module.getOutputPath();
        PathSpec outputRootSpec = primaryOutputRoot == null
                ? null
                : shrinker.shrink(Path.of(primaryOutputRoot.getPath()), false);

        for (SModuleFacet facet : module.getFacets()) {
            if (facet instanceof GenerationTargetFacet gtf) {
                hasGenerationTarget = true;
                collectFacetOutputs(gtf, module, outputDirs);
            }
        }

        if (javaFacet != null && javaFacet.getCompile() == JavaModuleFacet.Compile.MPS) {
            IFile classesGen = javaFacet.getClassesGen();
            if (classesGen != null) {
                outputDirs.add(Path.of(classesGen.getPath()));
            }
        }

        boolean made =
                hasGenerationTarget && (javaFacet == null || javaFacet.getCompile() != JavaModuleFacet.Compile.External);

        List<PathSpec> outputSpecs = new ArrayList<>();
        for (Path dir : outputDirs) {
            PathSpec spec = shrinker.shrink(dir, false);
            if (spec != null) {
                outputSpecs.add(spec);
            }
        }
        return new OutputInfo(made, outputRootSpec, outputSpecs);
    }

    private static void collectFacetOutputs(
            GenerationTargetFacet facet, AbstractModule module, Set<Path> outputDirs) {
        if (facet instanceof JavaModuleFacet jmf) {
            addIfNonNull(outputDirs, jmf.getOutputRoot());
            addIfNonNull(outputDirs, jmf.getOutputCacheRoot());
        } else if (facet instanceof TestsFacet tf) {
            addIfNonNull(outputDirs, tf.getTestsOutputPath());
            addIfNonNull(outputDirs, tf.getOutputCacheRoot());
        } else if (facet instanceof PlainTextTargetFacet ptf) {
            addIfNonNull(outputDirs, ptf.location());
            addIfNonNull(outputDirs, ptf.locationCache());
        } else if (facet instanceof DocumentationFacet df) {
            addIfNonNull(outputDirs, df.getLocation());
        }
        // Also inspect per-model outputs (catches custom GenerationTargetFacets and per-model output overrides).
        for (SModel model : module.getModels()) {
            if (isIgnoredModel(model)) {
                continue;
            }
            addIfNonNull(outputDirs, facet.getOutputRoot(model));
            addIfNonNull(outputDirs, facet.getOutputCacheRoot(model));
        }
    }

    private static void addIfNonNull(Set<Path> target, @Nullable IFile file) {
        if (file != null) {
            String path = file.getPath();
            if (!path.isEmpty()) {
                target.add(Path.of(path));
            }
        }
    }

    private record PathShrinker(
            Path moduleDirectory,
            Map<String, Path> pathVariables,
            List<Map.Entry<String, Path>> sortedPathVariables,
            @Nullable Path mpsHome,
            @Nullable Path projectDir) {

        @Nullable PathSpec toPathSpec(String rawPath, boolean omitMpsHome) {
            String normalized = rawPath.replace('\\', '/');
            if (normalized.startsWith("${")) {
                int close = normalized.indexOf('}');
                if (close > 2) {
                    String variable = normalized.substring(2, close);
                    String rest = normalized.substring(close + 1);
                    if (rest.startsWith("/")) {
                        rest = rest.substring(1);
                    }
                    if ("mps_home".equals(variable)) {
                        return null;
                    }
                    Path base = resolveVariableBase(variable);
                    if (base != null) {
                        Path resolved = rest.isEmpty() ? base : base.resolve(rest);
                        return shrink(resolved, omitMpsHome);
                    }
                    return new PathSpec.MacroRelative(variable, rest);
                }
            }
            Path path = Path.of(normalized);
            Path resolved = path.isAbsolute() ? path : moduleDirectory.resolve(path);
            return shrink(resolved, omitMpsHome);
        }

        private @Nullable Path resolveVariableBase(String variable) {
            if ("module".equals(variable)) {
                return moduleDirectory;
            }
            if ("project".equals(variable)) {
                return projectDir;
            }
            return pathVariables.get(variable);
        }

        @Nullable PathSpec shrink(Path rawTarget, boolean omitMpsHome) {
            Path target = normalizePath(rawTarget);
            if (omitMpsHome && mpsHome != null && target.startsWith(mpsHome)) {
                return null;
            }
            if (target.startsWith(moduleDirectory)) {
                String rel = moduleDirectory.relativize(target).toString().replace('\\', '/');
                return new PathSpec.Relative(rel);
            }
            for (Map.Entry<String, Path> variable : sortedPathVariables) {
                if (target.startsWith(variable.getValue())) {
                    String rel = variable.getValue().relativize(target).toString().replace('\\', '/');
                    return new PathSpec.MacroRelative(variable.getKey(), rel);
                }
            }
            if (Objects.equals(moduleDirectory.getRoot(), target.getRoot())) {
                String rel = moduleDirectory.relativize(target).toString().replace('\\', '/');
                return new PathSpec.Relative(rel);
            }
            return null;
        }
    }

    private static Map<String, Path> normalizeVariableMap(Map<String, Path> pathVariables) {
        Map<String, Path> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Path> entry : pathVariables.entrySet()) {
            normalized.put(entry.getKey(), normalizePath(entry.getValue()));
        }
        return normalized;
    }

    private static List<Map.Entry<String, Path>> sortPathVariables(Map<String, Path> normalizedVariables) {
        return normalizedVariables.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Path>>comparingInt(e -> e.getValue().getNameCount())
                        .reversed()
                        .thenComparing(Map.Entry::getKey))
                .toList();
    }

    private static Path normalizePath(Path path) {
        Path abs = path.toAbsolutePath().normalize();
        if (Files.exists(abs)) {
            try {
                return abs.toRealPath();
            } catch (IOException ignored) {
                return abs;
            }
        }
        // Resolve symlinks on the nearest existing ancestor (important on macOS where /var -> /private/var).
        Path cur = abs;
        List<Path> tail = new ArrayList<>();
        while (cur != null && !Files.exists(cur)) {
            Path fileName = cur.getFileName();
            if (fileName != null) {
                tail.add(fileName);
            }
            cur = cur.getParent();
        }
        if (cur != null) {
            try {
                Path resolved = cur.toRealPath();
                for (int i = tail.size() - 1; i >= 0; i--) {
                    resolved = resolved.resolve(tail.get(i));
                }
                return resolved.normalize();
            } catch (IOException ignored) {
                return abs;
            }
        }
        return abs;
    }

    private static List<ModuleId> moduleIdsOf(Collection<SModuleReference> refs) {
        List<ModuleId> result = new ArrayList<>(refs.size());
        for (SModuleReference ref : refs) {
            if (ref.getModuleId() != null) {
                result.add(new ModuleId(ref.getModuleId().toString()));
            }
        }
        return result;
    }

    private static ModuleId languageModuleId(SLanguage language) {
        SModuleReference ref = language.getSourceModuleReference();
        if (ref != null && ref.getModuleId() != null) {
            return new ModuleId(ref.getModuleId().toString());
        }
        return new ModuleId(MetaIdHelper.getLanguage(language).getIdValue().toString());
    }
}
