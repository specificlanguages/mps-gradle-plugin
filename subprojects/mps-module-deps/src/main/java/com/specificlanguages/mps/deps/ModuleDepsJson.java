package com.specificlanguages.mps.deps;

import com.eclipsesource.json.Json;
import com.eclipsesource.json.JsonArray;
import com.eclipsesource.json.JsonObject;
import com.eclipsesource.json.JsonValue;
import com.eclipsesource.json.ParseException;
import com.eclipsesource.json.PrettyPrint;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Reads and writes canonical {@code <descriptor>.deps.json} files. */
public final class ModuleDepsJson {
    private ModuleDepsJson() {}

    /** Reads a {@link ModuleDepsFile} from disk. */
    public static ModuleDepsFile read(Path file) {
        try {
            return read(Files.readAllBytes(file), file.toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /** Reads a {@link ModuleDepsFile} from UTF-8 bytes. */
    public static ModuleDepsFile read(byte[] content, String sourceName) {
        return read(new String(content, StandardCharsets.UTF_8), sourceName);
    }

    /** Reads a {@link ModuleDepsFile} from a JSON string. */
    public static ModuleDepsFile read(String json, String sourceName) {
        JsonValue parsed;
        try {
            parsed = Json.parse(json);
        } catch (ParseException e) {
            throw new ModuleDepsFormatException(sourceName + " is not valid JSON: " + e.getMessage(), e);
        }
        if (!parsed.isObject()) {
            throw new ModuleDepsFormatException(sourceName + ": root must be a JSON object");
        }
        JsonObject root = parsed.asObject();
        int schemaVersion = requiredInt(root, "schemaVersion", sourceName);
        if (schemaVersion != ModuleDepsFile.SCHEMA_VERSION) {
            throw new ModuleDepsFormatException(sourceName + ": unsupported schemaVersion " + schemaVersion
                    + " (expected " + ModuleDepsFile.SCHEMA_VERSION
                    + "). Regenerate module deps files with './gradlew updateModuleDeps'.");
        }
        JsonArray modulesArray = requiredArray(root, "modules", sourceName);
        List<ModuleDeps> modules = new ArrayList<>(modulesArray.size());
        for (int i = 0; i < modulesArray.size(); i++) {
            JsonValue entry = modulesArray.get(i);
            if (!entry.isObject()) {
                throw new ModuleDepsFormatException(sourceName + ": modules[" + i + "] must be an object");
            }
            modules.add(readModule(entry.asObject(), sourceName + ": modules[" + i + "]"));
        }
        return new ModuleDepsFile(schemaVersion, modules);
    }

    /** Serializes {@code file} to canonical pretty-printed JSON with a trailing newline. */
    public static String write(ModuleDepsFile file) {
        JsonObject root = new JsonObject();
        root.add("schemaVersion", file.schemaVersion());
        JsonArray modules = new JsonArray();
        for (ModuleDeps module : file.modules()) {
            modules.add(writeModule(module));
        }
        root.add("modules", modules);
        StringWriter writer = new StringWriter();
        try {
            root.writeTo(writer, PrettyPrint.indentWithSpaces(2));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return writer + "\n";
    }

    /** Writes {@code file} to {@code path} as UTF-8, creating parent directories if needed. */
    public static void write(Path path, ModuleDepsFile file) {
        writeToDisk(path, write(file));
    }

    /** Writes all extracted {@code .deps.json} files to disk, returning the paths written or updated. */
    public static List<Path> writeAll(Map<Path, ModuleDepsFile> extracted) {
        List<Path> written = new ArrayList<>();
        for (Map.Entry<Path, ModuleDepsFile> entry : extracted.entrySet()) {
            Path target = entry.getKey();
            String expected = write(entry.getValue());
            try {
                if (Files.isRegularFile(target) && expected.equals(Files.readString(target, StandardCharsets.UTF_8))) {
                    continue;
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + target, e);
            }
            writeToDisk(target, expected);
            written.add(target);
        }
        return written;
    }

    private static void writeToDisk(Path target, String content) {
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(target, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write " + target, e);
        }
    }

    /**
     * Checks all extracted {@code .deps.json} files against what is currently on disk and returns human-readable
     * mismatch descriptions including the first differing line (empty list when everything is up to date).
     */
    public static List<String> diffAll(Map<Path, ModuleDepsFile> extracted) {
        List<String> diffs = new ArrayList<>();
        for (Map.Entry<Path, ModuleDepsFile> entry : extracted.entrySet()) {
            Path target = entry.getKey();
            String expected = write(entry.getValue());
            if (!Files.isRegularFile(target)) {
                diffs.add("Missing module deps file: " + target);
                continue;
            }
            try {
                String actual = Files.readString(target, StandardCharsets.UTF_8);
                if (!expected.equals(actual)) {
                    diffs.add("Out-of-date module deps file: " + target + "\n" + firstDifferenceSummary(actual, expected));
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + target, e);
            }
        }
        return diffs;
    }

    private static String firstDifferenceSummary(String actual, String expected) {
        String[] actualLines = actual.split("\n", -1);
        String[] expectedLines = expected.split("\n", -1);
        int max = Math.max(actualLines.length, expectedLines.length);
        for (int i = 0; i < max; i++) {
            String act = i < actualLines.length ? actualLines[i] : "<EOF>";
            String exp = i < expectedLines.length ? expectedLines[i] : "<EOF>";
            if (!act.equals(exp)) {
                return "    line " + (i + 1) + ":\n      - " + act + "\n      + " + exp;
            }
        }
        return "    (content differs)";
    }

    private record ModelModuleFields(
            boolean made,
            List<PathSpec> sources,
            @Nullable PathSpec outputRoot,
            List<PathSpec> outputs,
            Map<String, List<ModuleId>> dependencies,
            List<ModuleId> usedLanguages,
            List<ModuleId> importedDevKits,
            List<ModuleId> engagedLanguages) {
        static ModelModuleFields read(JsonObject obj, String ctx) {
            return new ModelModuleFields(
                    optionalBoolean(obj, "made", ctx),
                    optionalPaths(obj, "sources", ctx),
                    optionalPath(obj, "outputRoot", ctx),
                    optionalPaths(obj, "outputs", ctx),
                    optionalDependencies(obj, ctx),
                    optionalIds(obj, "usedLanguages", ctx),
                    optionalIds(obj, "importedDevKits", ctx),
                    optionalIds(obj, "engagedLanguages", ctx));
        }
    }

    private static ModuleDeps readModule(JsonObject obj, String ctx) {
        String kind = requiredString(obj, "kind", ctx);
        ModuleId id = new ModuleId(requiredString(obj, "id", ctx));
        String name = requiredString(obj, "name", ctx);
        return switch (kind) {
            case "solution" -> {
                ModelModuleFields m = ModelModuleFields.read(obj, ctx);
                yield new SolutionDeps(
                        name,
                        id,
                        m.made(),
                        m.sources(),
                        m.outputRoot(),
                        m.outputs(),
                        m.dependencies(),
                        m.usedLanguages(),
                        m.importedDevKits(),
                        m.engagedLanguages(),
                        optionalBuildProjects(obj, ctx));
            }
            case "language" -> {
                ModelModuleFields m = ModelModuleFields.read(obj, ctx);
                yield new LanguageDeps(
                        name,
                        id,
                        m.made(),
                        m.sources(),
                        m.outputRoot(),
                        m.outputs(),
                        m.dependencies(),
                        m.usedLanguages(),
                        m.importedDevKits(),
                        m.engagedLanguages(),
                        optionalIds(obj, "extendedLanguages", ctx),
                        optionalIds(obj, "runtimes", ctx),
                        optionalIds(obj, "generators", ctx));
            }
            case "generator" -> {
                ModelModuleFields m = ModelModuleFields.read(obj, ctx);
                yield new GeneratorDeps(
                        name,
                        id,
                        new ModuleId(requiredString(obj, "sourceLanguage", ctx)),
                        m.made(),
                        m.sources(),
                        m.outputRoot(),
                        m.outputs(),
                        m.dependencies(),
                        m.usedLanguages(),
                        m.importedDevKits(),
                        m.engagedLanguages(),
                        optionalIds(obj, "externalTemplateGenerators", ctx));
            }
            case "devkit" -> new DevKitDeps(
                    name,
                    id,
                    optionalIds(obj, "exportedLanguages", ctx),
                    optionalIds(obj, "exportedSolutions", ctx),
                    optionalIds(obj, "extendedDevKits", ctx),
                    optionalGenerationPlan(obj, ctx));
            default -> throw new ModuleDepsFormatException(ctx + ": unknown module kind '" + kind + "'");
        };
    }

    private static JsonObject writeModule(ModuleDeps module) {
        JsonObject obj = new JsonObject();
        obj.add("kind", module.kind());
        obj.add("id", module.id().value());
        obj.add("name", module.name());
        if (module instanceof GeneratorDeps g) {
            obj.add("sourceLanguage", g.sourceLanguage().value());
        }
        if (module instanceof ModelModuleDeps m) {
            if (m.made()) {
                obj.add("made", true);
            }
            addNonEmptyPaths(obj, "sources", m.sources());
            PathSpec outputRoot = m.outputRoot();
            if (outputRoot != null) {
                obj.add("outputRoot", writePathSpec(outputRoot));
            }
            addNonEmptyPaths(obj, "outputs", m.outputs());
            addNonEmptyDependencies(obj, m.dependencies());
            addNonEmptyIds(obj, "usedLanguages", m.usedLanguages());
            addNonEmptyIds(obj, "importedDevKits", m.importedDevKits());
            addNonEmptyIds(obj, "engagedLanguages", m.engagedLanguages());
        }
        if (module instanceof LanguageDeps l) {
            addNonEmptyIds(obj, "extendedLanguages", l.extendedLanguages());
            addNonEmptyIds(obj, "runtimes", l.runtimes());
            addNonEmptyIds(obj, "generators", l.generators());
        } else if (module instanceof GeneratorDeps g) {
            addNonEmptyIds(obj, "externalTemplateGenerators", g.externalTemplateGenerators());
        } else if (module instanceof DevKitDeps d) {
            addNonEmptyIds(obj, "exportedLanguages", d.exportedLanguages());
            addNonEmptyIds(obj, "exportedSolutions", d.exportedSolutions());
            addNonEmptyIds(obj, "extendedDevKits", d.extendedDevKits());
            GenerationPlanDeps plan = d.generationPlan();
            if (plan != null) {
                JsonObject planObj = new JsonObject();
                addNonEmptyIds(planObj, "planModules", plan.planModules());
                addNonEmptyIds(planObj, "requiredLanguages", plan.requiredLanguages());
                addNonEmptyIds(planObj, "requiredGenerators", plan.requiredGenerators());
                obj.add("generationPlan", planObj);
            }
        } else if (module instanceof SolutionDeps s) {
            addNonEmptyArray(obj, "buildProjects", s.buildProjects(), ModuleDepsJson::writeBuildProject);
        }
        return obj;
    }

    private static JsonObject writeBuildProject(BuildProjectDeps bp) {
        JsonObject obj = new JsonObject();
        obj.add("nodeRef", bp.reference().format());
        obj.add("name", bp.name());
        obj.add("antBuildScript", bp.antBuildScript());
        if (bp.testBuild()) {
            obj.add("testBuild", true);
        }
        if (bp.useMakeTask()) {
            obj.add("useMakeTask", true);
        }
        addNonEmptyArray(obj, "dependencies", bp.dependencies(), ref -> Json.value(ref.format()));
        BuildGeneratorOptionsDeps opts = bp.generatorOptions();
        if (opts != null) {
            JsonObject optsObj = new JsonObject();
            optsObj.add("strict", opts.strict());
            optsObj.add("parallelThreads", opts.parallelThreads());
            optsObj.add("inplace", opts.inplace());
            optsObj.add("hideWarnings", opts.hideWarnings());
            optsObj.add("createStaticRefs", opts.createStaticRefs());
            obj.add("generatorOptions", optsObj);
        }
        if (bp.javaLevel() != null) {
            obj.add("javaLevel", bp.javaLevel());
        }
        if (!bp.macros().isEmpty()) {
            JsonObject macrosObj = new JsonObject();
            for (Map.Entry<String, PathSpec> entry : bp.macros().entrySet()) {
                macrosObj.add(entry.getKey(), writePathSpec(entry.getValue()));
            }
            obj.add("macros", macrosObj);
        }
        addNonEmptyArray(obj, "listedModules", bp.listedModules(), lm -> {
            JsonObject lmObj = new JsonObject();
            lmObj.add("id", lm.id().value());
            lmObj.add("name", lm.name());
            lmObj.add("kind", lm.kind().jsonValue());
            lmObj.add("descriptor", writePathSpec(lm.descriptor()));
            addNonEmptyIds(lmObj, "generators", lm.generators());
            return lmObj;
        });
        addNonEmptyArray(obj, "buildInputs", bp.buildInputs(), input -> {
            JsonObject inObj = new JsonObject();
            if (input instanceof BuildInputDeps.SingleFile singleFile) {
                inObj.add("file", writePathSpec(singleFile.path()));
            } else if (input instanceof BuildInputDeps.Fileset fileset) {
                inObj.add("dir", writePathSpec(fileset.directory()));
                addNonEmptyStrings(inObj, "includes", fileset.includes());
                addNonEmptyStrings(inObj, "excludes", fileset.excludes());
            } else {
                throw new AssertionError("Unexpected BuildInputDeps: " + input);
            }
            return inObj;
        });
        addNonEmptyArray(obj, "testReports", bp.testReports(), report -> {
            JsonObject repObj = new JsonObject();
            repObj.add("reportsDir", writePathSpec(report.reportsDir()));
            if (report.openTestReport() != BuildTestReportDeps.OpenTestReportMode.LEGACY) {
                repObj.add("openTestReport", report.openTestReport().jsonValue());
            }
            return repObj;
        });
        addNonEmptyStrings(obj, "unknownConcepts", bp.unknownConcepts());
        return obj;
    }

    private static List<BuildProjectDeps> optionalBuildProjects(JsonObject obj, String ctx) {
        return optionalObjectArray(obj, "buildProjects", ctx, ModuleDepsJson::readBuildProject);
    }

    private static BuildProjectDeps readBuildProject(JsonObject obj, String ctx) {
        NodeReference reference = NodeReference.parse(requiredString(obj, "nodeRef", ctx));
        String name = requiredString(obj, "name", ctx);
        String antBuildScript = requiredString(obj, "antBuildScript", ctx);
        boolean testBuild = optionalBoolean(obj, "testBuild", ctx);
        boolean useMakeTask = optionalBoolean(obj, "useMakeTask", ctx);
        List<NodeReference> dependencies = optionalStrings(obj, "dependencies", ctx).stream()
                .map(NodeReference::parse)
                .toList();
        BuildGeneratorOptionsDeps generatorOptions = optionalGeneratorOptions(obj, ctx);
        String javaLevel = optionalString(obj, "javaLevel", ctx);
        Map<String, PathSpec> macros = optionalMacros(obj, ctx);
        List<ListedModuleDeps> listedModules = optionalListedModules(obj, ctx);
        List<BuildInputDeps> buildInputs = optionalBuildInputs(obj, ctx);
        List<BuildTestReportDeps> testReports = optionalTestReports(obj, ctx);
        List<String> unknownConcepts = optionalStrings(obj, "unknownConcepts", ctx);
        return new BuildProjectDeps(
                reference,
                name,
                antBuildScript,
                testBuild,
                useMakeTask,
                dependencies,
                generatorOptions,
                javaLevel,
                macros,
                listedModules,
                buildInputs,
                testReports,
                unknownConcepts);
    }

    private static List<BuildInputDeps> optionalBuildInputs(JsonObject obj, String ctx) {
        return optionalObjectArray(obj, "buildInputs", ctx, (inObj, inCtx) -> {
            JsonValue fileVal = inObj.get("file");
            JsonValue dirVal = inObj.get("dir");
            boolean hasFile = fileVal != null && !fileVal.isNull();
            boolean hasDir = dirVal != null && !dirVal.isNull();
            if (hasFile && hasDir) {
                throw new ModuleDepsFormatException(inCtx + " must not have both 'file' and 'dir'");
            }
            if (hasFile) {
                return new BuildInputDeps.SingleFile(readPathSpec(fileVal, inCtx + ".file"));
            }
            if (hasDir) {
                return new BuildInputDeps.Fileset(
                        readPathSpec(dirVal, inCtx + ".dir"),
                        optionalStrings(inObj, "includes", inCtx),
                        optionalStrings(inObj, "excludes", inCtx));
            }
            throw new ModuleDepsFormatException(inCtx + " must have either 'file' or 'dir'");
        });
    }

    private static List<BuildTestReportDeps> optionalTestReports(JsonObject obj, String ctx) {
        return optionalObjectArray(obj, "testReports", ctx, (repObj, repCtx) -> {
            PathSpec reportsDir = readPathSpec(requiredValue(repObj, "reportsDir", repCtx), repCtx + ".reportsDir");
            String modeRaw = optionalString(repObj, "openTestReport", repCtx);
            BuildTestReportDeps.OpenTestReportMode mode = modeRaw == null
                    ? BuildTestReportDeps.OpenTestReportMode.LEGACY
                    : BuildTestReportDeps.OpenTestReportMode.fromJsonValue(modeRaw);
            return new BuildTestReportDeps(reportsDir, mode);
        });
    }

    private static @Nullable BuildGeneratorOptionsDeps optionalGeneratorOptions(JsonObject obj, String ctx) {
        JsonObject opts = optionalObject(obj, "generatorOptions", ctx);
        if (opts == null) {
            return null;
        }
        String optsCtx = ctx + ".generatorOptions";
        return new BuildGeneratorOptionsDeps(
                requiredBoolean(opts, "strict", optsCtx),
                requiredInt(opts, "parallelThreads", optsCtx),
                requiredBoolean(opts, "inplace", optsCtx),
                requiredBoolean(opts, "hideWarnings", optsCtx),
                requiredBoolean(opts, "createStaticRefs", optsCtx));
    }

    private static Map<String, PathSpec> optionalMacros(JsonObject obj, String ctx) {
        JsonObject macrosObj = optionalObject(obj, "macros", ctx);
        if (macrosObj == null) {
            return Map.of();
        }
        Map<String, PathSpec> result = new LinkedHashMap<>();
        for (JsonObject.Member member : macrosObj) {
            result.put(member.getName(), readPathSpec(member.getValue(), ctx + ".macros." + member.getName()));
        }
        return Collections.unmodifiableMap(result);
    }

    private static List<ListedModuleDeps> optionalListedModules(JsonObject obj, String ctx) {
        return optionalObjectArray(obj, "listedModules", ctx, (lm, lmCtx) -> new ListedModuleDeps(
                new ModuleId(requiredString(lm, "id", lmCtx)),
                requiredString(lm, "name", lmCtx),
                ListedModuleKind.fromJsonValue(requiredString(lm, "kind", lmCtx)),
                readPathSpec(requiredValue(lm, "descriptor", lmCtx), lmCtx + ".descriptor"),
                optionalIds(lm, "generators", lmCtx)));
    }

    private static @Nullable GenerationPlanDeps optionalGenerationPlan(JsonObject obj, String ctx) {
        JsonObject plan = optionalObject(obj, "generationPlan", ctx);
        if (plan == null) {
            return null;
        }
        String planCtx = ctx + ".generationPlan";
        return new GenerationPlanDeps(
                optionalIds(plan, "planModules", planCtx),
                optionalIds(plan, "requiredLanguages", planCtx),
                optionalIds(plan, "requiredGenerators", planCtx));
    }

    private static Map<String, List<ModuleId>> optionalDependencies(JsonObject obj, String ctx) {
        JsonObject depsObj = optionalObject(obj, "dependencies", ctx);
        if (depsObj == null) {
            return Map.of();
        }
        Map<String, List<ModuleId>> result = new LinkedHashMap<>();
        for (JsonObject.Member member : depsObj) {
            String scope = member.getName();
            String scopeCtx = ctx + ".dependencies." + scope;
            List<ModuleId> ids = readStringArray(member.getValue(), scopeCtx).stream()
                    .map(ModuleId::new)
                    .toList();
            result.put(scope, ids);
        }
        return Collections.unmodifiableMap(result);
    }

    private static <T> List<T> optionalObjectArray(
            JsonObject obj, String key, String ctx, BiFunction<JsonObject, String, T> reader) {
        return optionalArray(obj, key, ctx, (item, itemCtx) -> {
            if (!item.isObject()) {
                throw new ModuleDepsFormatException(itemCtx + " must be an object");
            }
            return reader.apply(item.asObject(), itemCtx);
        });
    }

    private static <T> List<T> optionalArray(
            JsonObject obj, String key, String ctx, BiFunction<JsonValue, String, T> reader) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            return List.of();
        }
        if (!value.isArray()) {
            throw new ModuleDepsFormatException(ctx + ": " + key + " must be an array");
        }
        JsonArray array = value.asArray();
        List<T> result = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            result.add(reader.apply(array.get(i), ctx + "." + key + "[" + i + "]"));
        }
        return Collections.unmodifiableList(result);
    }

    private static @Nullable JsonObject optionalObject(JsonObject obj, String key, String ctx) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isObject()) {
            throw new ModuleDepsFormatException(ctx + ": " + key + " must be an object");
        }
        return value.asObject();
    }

    private static JsonValue writePathSpec(PathSpec spec) {
        if (spec instanceof PathSpec.Relative relative) {
            return Json.value(relative.path());
        }
        if (spec instanceof PathSpec.MacroRelative macroRel) {
            JsonObject obj = new JsonObject();
            obj.add("macro", macroRel.macro());
            obj.add("path", macroRel.path());
            return obj;
        }
        throw new AssertionError("Unexpected PathSpec: " + spec);
    }

    private static PathSpec readPathSpec(JsonValue value, String ctx) {
        if (value.isString()) {
            return new PathSpec.Relative(value.asString());
        }
        if (value.isObject()) {
            JsonObject obj = value.asObject();
            String path = optionalString(obj, "path", ctx);
            return new PathSpec.MacroRelative(requiredString(obj, "macro", ctx), path == null ? "" : path);
        }
        throw new ModuleDepsFormatException(ctx + " must be a string or {macro, path} object");
    }

    private static <T> void addNonEmptyArray(
            JsonObject obj, String key, List<T> items, Function<T, JsonValue> mapper) {
        if (items.isEmpty()) {
            return;
        }
        JsonArray arr = new JsonArray();
        for (T item : items) {
            arr.add(mapper.apply(item));
        }
        obj.add(key, arr);
    }

    private static void addNonEmptyIds(JsonObject obj, String key, List<ModuleId> ids) {
        addNonEmptyArray(obj, key, ids, id -> Json.value(id.value()));
    }

    private static void addNonEmptyStrings(JsonObject obj, String key, List<String> strings) {
        addNonEmptyArray(obj, key, strings, Json::value);
    }

    private static void addNonEmptyPaths(JsonObject obj, String key, List<PathSpec> paths) {
        addNonEmptyArray(obj, key, paths, ModuleDepsJson::writePathSpec);
    }

    private static void addNonEmptyDependencies(JsonObject obj, Map<String, List<ModuleId>> dependencies) {
        if (dependencies.isEmpty()) {
            return;
        }
        JsonObject depsObj = new JsonObject();
        for (Map.Entry<String, List<ModuleId>> entry : dependencies.entrySet()) {
            addNonEmptyIds(depsObj, entry.getKey(), entry.getValue());
        }
        obj.add("dependencies", depsObj);
    }

    private static List<ModuleId> optionalIds(JsonObject obj, String key, String ctx) {
        return optionalStrings(obj, key, ctx).stream().map(ModuleId::new).toList();
    }

    private static List<String> optionalStrings(JsonObject obj, String key, String ctx) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            return List.of();
        }
        return readStringArray(value, ctx + ": " + key);
    }

    private static List<String> readStringArray(JsonValue value, String ctx) {
        if (!value.isArray()) {
            throw new ModuleDepsFormatException(ctx + " must be an array");
        }
        JsonArray array = value.asArray();
        List<String> result = new ArrayList<>(array.size());
        for (JsonValue item : array) {
            if (!item.isString()) {
                throw new ModuleDepsFormatException(ctx + " elements must be strings");
            }
            result.add(item.asString());
        }
        return result;
    }

    private static @Nullable PathSpec optionalPath(JsonObject obj, String key, String ctx) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        return readPathSpec(value, ctx + "." + key);
    }

    private static List<PathSpec> optionalPaths(JsonObject obj, String key, String ctx) {
        return optionalArray(obj, key, ctx, ModuleDepsJson::readPathSpec);
    }

    private static JsonValue requiredValue(JsonObject obj, String key, String ctx) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            throw new ModuleDepsFormatException(ctx + ": missing required field '" + key + "'");
        }
        return value;
    }

    private static String requiredString(JsonObject obj, String key, String ctx) {
        JsonValue value = requiredValue(obj, key, ctx);
        if (!value.isString()) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be a string");
        }
        return value.asString();
    }

    private static @Nullable String optionalString(JsonObject obj, String key, String ctx) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be a string");
        }
        return value.asString();
    }

    private static int requiredInt(JsonObject obj, String key, String ctx) {
        JsonValue value = requiredValue(obj, key, ctx);
        if (!value.isNumber()) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be an integer");
        }
        try {
            return value.asInt();
        } catch (NumberFormatException e) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be an integer", e);
        }
    }

    private static boolean requiredBoolean(JsonObject obj, String key, String ctx) {
        JsonValue value = requiredValue(obj, key, ctx);
        if (!value.isBoolean()) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be a boolean");
        }
        return value.asBoolean();
    }

    private static boolean optionalBoolean(JsonObject obj, String key, String ctx) {
        JsonValue value = obj.get(key);
        if (value == null || value.isNull()) {
            return false;
        }
        if (!value.isBoolean()) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be a boolean");
        }
        return value.asBoolean();
    }

    private static JsonArray requiredArray(JsonObject obj, String key, String ctx) {
        JsonValue value = requiredValue(obj, key, ctx);
        if (!value.isArray()) {
            throw new ModuleDepsFormatException(ctx + ": '" + key + "' must be an array");
        }
        return value.asArray();
    }
}
