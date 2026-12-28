package com.specificlanguages.mps.deps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleDepsJsonTest {
    @Test
    void roundTripsSolutionWithBuildProjectsInputsTestReportsAndUnknownConcepts() {
        BuildProjectDeps buildProject = new BuildProjectDeps(
                new NodeReference("r:11111111-1111-1111-1111-111111111111", "42"),
                "com.example.build",
                "../../build.xml",
                true,
                true,
                List.of(new NodeReference("r:22222222-2222-2222-2222-222222222222", "7")),
                new BuildGeneratorOptionsDeps(true, 4, false, true, false),
                "17",
                Map.of("mps_home", new PathSpec.Relative("../mps"), "ext", new PathSpec.MacroRelative("root", "ext")),
                List.of(new ListedModuleDeps(
                        new ModuleId("lang-1"),
                        "com.example.lang",
                        ListedModuleKind.LANGUAGE,
                        new PathSpec.MacroRelative("ext", "languages/lang/lang.mpl"),
                        List.of(new ModuleId("gen-2"), new ModuleId("gen-1")))),
                List.of(
                        new BuildInputDeps.Fileset(
                                new PathSpec.Relative("../../icons"),
                                List.of("**/*.svg", "**/*.png"),
                                List.of("**/*.tmp")),
                        new BuildInputDeps.SingleFile(new PathSpec.Relative("../../LICENSE")),
                        new BuildInputDeps.SingleFile(new PathSpec.MacroRelative("ext", "lib/a.jar"))),
                List.of(
                        new BuildTestReportDeps(
                                new PathSpec.Relative("../../build/reports"),
                                BuildTestReportDeps.OpenTestReportMode.LEGACY),
                        new BuildTestReportDeps(
                                new PathSpec.MacroRelative("ext", "reports"),
                                BuildTestReportDeps.OpenTestReportMode.DYNAMIC),
                        new BuildTestReportDeps(
                                new PathSpec.Relative("../.."),
                                BuildTestReportDeps.OpenTestReportMode.OPENTEST)),
                List.of("com.example.custom.structure.ZPlugin", "com.example.custom.structure.APlugin"));

        SolutionDeps solution = new SolutionDeps(
                "com.example.build",
                new ModuleId("sol-1"),
                true,
                List.of(new PathSpec.Relative("models"), new PathSpec.MacroRelative("libs", "a.jar")),
                new PathSpec.Relative("source_gen"),
                List.of(new PathSpec.Relative("source_gen"), new PathSpec.Relative("source_gen.caches")),
                Map.of("default", List.of(new ModuleId("dep-2"), new ModuleId("dep-1"))),
                List.of(new ModuleId("lang-b"), new ModuleId("lang-a")),
                List.of(new ModuleId("dk-1")),
                List.of(new ModuleId("eng-1")),
                List.of(buildProject));

        ModuleDepsFile file = ModuleDepsFile.v1(List.of(solution));
        String json = ModuleDepsJson.write(file);
        ModuleDepsFile parsed = ModuleDepsJson.read(json, "test.msd.deps.json");

        assertEquals(file, parsed);
        assertEquals(json, ModuleDepsJson.write(parsed));
        assertTrue(json.endsWith("\n"));
    }

    @Test
    void resolvesBuildInputsAndTestReportsWithMacrosAndExternallyTrackedMacros(@TempDir Path dir) {
        Path buildSolDir = dir.resolve("solutions/build");
        BuildProjectDeps bp = new BuildProjectDeps(
                new NodeReference("r:1", "1"),
                "my.tests",
                "../../tests.xml",
                true,
                false,
                List.of(),
                null,
                null,
                Map.of("ext", new PathSpec.Relative("../../ext-default")),
                List.of(),
                List.of(
                        new BuildInputDeps.SingleFile(new PathSpec.Relative("../../LICENSE")),
                        new BuildInputDeps.SingleFile(new PathSpec.MacroRelative("mps_home", "lib/mps.jar")),
                        new BuildInputDeps.Fileset(
                                new PathSpec.MacroRelative("ext", "res"), List.of("*.png"), List.of("*.tmp"))),
                List.of(
                        new BuildTestReportDeps(
                                new PathSpec.Relative("../../build/reports"),
                                BuildTestReportDeps.OpenTestReportMode.LEGACY),
                        new BuildTestReportDeps(
                                new PathSpec.Relative("../../build/open"),
                                BuildTestReportDeps.OpenTestReportMode.OPENTEST),
                        new BuildTestReportDeps(
                                new PathSpec.MacroRelative("ext", "dyn"),
                                BuildTestReportDeps.OpenTestReportMode.DYNAMIC)),
                List.of());

        assertThrows(ModuleDepsFormatException.class, () -> bp.resolveBuildInputs(buildSolDir, Map.of(), Set.of()));
        assertEquals(
                List.of(
                        new ResolvedBuildInput.SingleFile(dir.resolve("LICENSE")),
                        new ResolvedBuildInput.Fileset(
                                dir.resolve("ext-default/res"), List.of("*.png"), List.of("*.tmp"))),
                bp.resolveBuildInputs(buildSolDir, Map.of(), Set.of("mps_home")));

        assertEquals(
                List.of(
                        dir.resolve("build/open/open-test-report.xml"),
                        dir.resolve("build/reports/TEST-junit-jupiter-my.tests.xml"),
                        dir.resolve("build/reports/TEST-junit-vintage-my.tests.xml"),
                        dir.resolve("ext-default/dyn/TEST-junit-jupiter-my.tests.xml"),
                        dir.resolve("ext-default/dyn/TEST-junit-vintage-my.tests.xml"),
                        dir.resolve("ext-default/dyn/open-test-report.xml")),
                bp.resolveTestReportFiles(buildSolDir, Map.of()));
    }

    @Test
    void roundTripsLanguageWithGeneratorsInCanonicalOrder() {
        GeneratorDeps genB = new GeneratorDeps(
                "lang.genB",
                new ModuleId("gen-b"),
                new ModuleId("lang-1"),
                true,
                List.of(new PathSpec.Relative("generator/template")),
                new PathSpec.Relative("generator/source_gen"),
                List.of(new PathSpec.Relative("generator/source_gen")),
                Map.of("design", List.of(new ModuleId("other-gen"))),
                List.of(new ModuleId("l-used")),
                List.of(),
                List.of(new ModuleId("l-eng")),
                List.of(new ModuleId("ext-gen")));
        GeneratorDeps genA = new GeneratorDeps(
                "lang.genA",
                new ModuleId("gen-a"),
                new ModuleId("lang-1"),
                false,
                List.of(),
                null,
                List.of(),
                Map.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
        LanguageDeps lang = new LanguageDeps(
                "com.example.lang",
                new ModuleId("lang-1"),
                true,
                List.of(new PathSpec.Relative("models")),
                new PathSpec.Relative("source_gen"),
                List.of(new PathSpec.Relative("classes_gen"), new PathSpec.Relative("source_gen")),
                Map.of("generate-into", List.of(new ModuleId("target-lang"))),
                List.of(new ModuleId("l1")),
                List.of(),
                List.of(),
                List.of(new ModuleId("base-lang")),
                List.of(new ModuleId("rt-sol")),
                List.of(new ModuleId("gen-b"), new ModuleId("gen-a")));

        ModuleDepsFile file = ModuleDepsFile.v1(List.of(genB, lang, genA));
        assertEquals(List.of(lang, genA, genB), file.modules());

        String json = ModuleDepsJson.write(file);
        assertEquals(file, ModuleDepsJson.read(json, "lang.mpl.deps.json"));
    }

    @Test
    void roundTripsDevKitWithGenerationPlan() {
        DevKitDeps devkit = new DevKitDeps(
                "com.example.devkit",
                new ModuleId("dk-1"),
                List.of(new ModuleId("lang-2"), new ModuleId("lang-1")),
                List.of(new ModuleId("sol-1")),
                List.of(new ModuleId("base-dk")),
                new GenerationPlanDeps(
                        List.of(new ModuleId("plan-sol-2"), new ModuleId("plan-sol-1")),
                        List.of(new ModuleId("plan-lang")),
                        List.of(new ModuleId("plan-gen"))));

        ModuleDepsFile file = ModuleDepsFile.v1(List.of(devkit));
        String json = ModuleDepsJson.write(file);
        assertEquals(file, ModuleDepsJson.read(json, "dk.devkit.deps.json"));
    }

    @Test
    void rejectsUnsupportedSchemaVersion() {
        ModuleDepsFormatException ex = assertThrows(
                ModuleDepsFormatException.class,
                () -> ModuleDepsJson.read("""
                        {"schemaVersion": 99, "modules": []}
                        """, "bad.deps.json"));
        assertThat(ex.getMessage(), containsString("unsupported schemaVersion 99"));
        assertThat(ex.getMessage(), containsString("updateModuleDeps"));
    }

    @Test
    void rejectsBuildInputWithBothFileAndDirAndResolvesPathSpecSubpaths() {
        String invalidJson = """
                {
                  "schemaVersion": 1,
                  "modules": [
                    {
                      "kind": "solution",
                      "id": "sol-1",
                      "name": "b",
                      "buildProjects": [
                        {
                          "nodeRef": "r:1/1",
                          "name": "bp",
                          "antBuildScript": "build.xml",
                          "buildInputs": [{"file": "a", "dir": "b"}]
                        }
                      ]
                    }
                  ]
                }
                """;
        ModuleDepsFormatException ex = assertThrows(
                ModuleDepsFormatException.class, () -> ModuleDepsJson.read(invalidJson, "both.deps.json"));
        assertThat(ex.getMessage(), containsString("must not have both 'file' and 'dir'"));

        assertEquals(new PathSpec.Relative("../a/b"), new PathSpec.Relative("../a").resolve("b"));
        assertEquals(new PathSpec.MacroRelative("ext", "a/b"), new PathSpec.MacroRelative("ext", "a").resolve("b"));
        assertEquals(new PathSpec.Relative("../a"), new PathSpec.Relative("../a").resolve(""));
    }

    @Test
    void resolvesBuildProjectMacrosAndDetectsCyclesAndMissingDefaults(@TempDir Path dir) {
        BuildProjectDeps bp = new BuildProjectDeps(
                new NodeReference("r:1", "1"),
                "proj",
                "../build.xml",
                false,
                List.of(),
                null,
                null,
                Map.of(
                        "base", new PathSpec.Relative(".."),
                        "sub", new PathSpec.MacroRelative("base", "sub"),
                        "cycleA", new PathSpec.MacroRelative("cycleB", "a"),
                        "cycleB", new PathSpec.MacroRelative("cycleA", "b")),
                List.of(new ListedModuleDeps(
                        new ModuleId("m1"),
                        "m1",
                        ListedModuleKind.SOLUTION,
                        new PathSpec.MacroRelative("sub", "m1/m1.msd"),
                        List.of())));

        Path buildSolDir = dir.resolve("solutions/build");
        List<ResolvedListedModule> resolved = bp.resolveListedModules(buildSolDir, Map.of());
        assertEquals(dir.resolve("solutions/sub/m1/m1.msd").normalize(), resolved.get(0).descriptor());

        Path override = dir.resolve("custom");
        List<ResolvedListedModule> overridden = bp.resolveListedModules(buildSolDir, Map.of("sub", override));
        assertEquals(override.resolve("m1/m1.msd").normalize(), overridden.get(0).descriptor());

        BuildProjectDeps cyclic = new BuildProjectDeps(
                new NodeReference("r:1", "1"),
                "cyclic",
                "build.xml",
                false,
                List.of(),
                null,
                null,
                Map.of(
                        "a", new PathSpec.MacroRelative("b", ""),
                        "b", new PathSpec.MacroRelative("a", "")),
                List.of(new ListedModuleDeps(
                        new ModuleId("m1"),
                        "m1",
                        ListedModuleKind.SOLUTION,
                        new PathSpec.MacroRelative("a", "m1.msd"),
                        List.of())));
        assertThrows(ModuleDepsFormatException.class, () -> cyclic.resolveListedModules(buildSolDir, Map.of()));

        BuildProjectDeps missing = new BuildProjectDeps(
                new NodeReference("r:1", "1"),
                "missing",
                "build.xml",
                false,
                List.of(),
                null,
                null,
                Map.of(),
                List.of(new ListedModuleDeps(
                        new ModuleId("m1"),
                        "m1",
                        ListedModuleKind.SOLUTION,
                        new PathSpec.MacroRelative("unknown", "m1.msd"),
                        List.of())));
        assertThrows(ModuleDepsFormatException.class, () -> missing.resolveListedModules(buildSolDir, Map.of()));
    }

    @Test
    void computesSiblingDepsFileName() {
        assertEquals(
                Path.of("languages/foo/foo.mpl.deps.json"),
                ModuleDepsFile.depsFileFor(Path.of("languages/foo/foo.mpl")));
    }

    @Test
    void diffAllReportsMissingAndLineLevelDifferences(@TempDir Path dir) throws IOException {
        Path descriptor = dir.resolve("foo.msd");
        Path depsFile = ModuleDepsFile.depsFileFor(descriptor);
        ModuleDepsFile expected = ModuleDepsFile.v1(List.of(new SolutionDeps(
                "com.example.foo",
                new ModuleId("sol-1"),
                true,
                List.of(new PathSpec.Relative("models")),
                new PathSpec.Relative("source_gen"),
                List.of(new PathSpec.Relative("source_gen")),
                Map.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of())));
        Map<Path, ModuleDepsFile> extracted = Map.of(depsFile, expected);

        List<String> missingDiffs = ModuleDepsJson.diffAll(extracted);
        assertEquals(1, missingDiffs.size());
        assertTrue(missingDiffs.get(0).contains("Missing module deps file"));

        Files.writeString(depsFile, ModuleDepsJson.write(expected));
        assertEquals(List.of(), ModuleDepsJson.diffAll(extracted));

        Files.writeString(
                depsFile, ModuleDepsJson.write(expected).replace("\"com.example.foo\"", "\"com.example.stale\""));
        List<String> driftDiffs = ModuleDepsJson.diffAll(extracted);
        assertEquals(1, driftDiffs.size());
        assertTrue(driftDiffs.get(0).contains("Out-of-date module deps file"));
        assertTrue(driftDiffs.get(0).contains("line "));
        assertTrue(driftDiffs.get(0).contains("\"com.example.stale\""));
        assertTrue(driftDiffs.get(0).contains("\"com.example.foo\""));
    }
}
