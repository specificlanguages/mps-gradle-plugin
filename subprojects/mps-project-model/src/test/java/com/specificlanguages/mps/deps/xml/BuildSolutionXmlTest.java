package com.specificlanguages.mps.deps.xml;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildSolutionXmlTest {

    @Test
    void readsDefaultModelRootDirectoriesAndSkipsStubAndExternalPathVariableRoots() {
        Path moduleDir = Path.of("/project/solutions/build");
        Path descriptor = moduleDir.resolve("build.msd");
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <solution name="build" uuid="11111111-1111-1111-1111-111111111111">
                  <models>
                    <modelRoot contentPath="${module}" type="default">
                      <sourceRoot location="models" />
                      <sourceRoot location="" />
                      <sourceRoot path="${module}/extra-models" />
                      <sourceRoot path="${other}/ignored" />
                    </modelRoot>
                    <modelRoot contentPath="${module}/direct-models" type="default" />
                    <modelRoot contentPath="${other}/models" type="default">
                      <sourceRoot location="sub" />
                    </modelRoot>
                    <modelRoot contentPath="${module}/lib" type="java_classes">
                      <sourceRoot location="foo.jar" />
                    </modelRoot>
                  </models>
                </solution>
                """;

        List<Path> roots = BuildSolutionXml.defaultModelRootDirectories(
                descriptor, xml.getBytes(StandardCharsets.UTF_8));

        assertEquals(
                List.of(
                        moduleDir.resolve("models"),
                        moduleDir,
                        moduleDir.resolve("extra-models"),
                        moduleDir.resolve("direct-models")),
                roots);
    }

    @Test
    void readsFromDisk(@TempDir Path tempDir) throws IOException {
        Path descriptor = tempDir.resolve("build.msd");
        Files.writeString(
                descriptor,
                """
                <solution name="build" uuid="11111111-1111-1111-1111-111111111111">
                  <models>
                    <modelRoot contentPath="${module}" type="default">
                      <sourceRoot location="models" />
                    </modelRoot>
                  </models>
                </solution>
                """);

        assertEquals(List.of(tempDir.resolve("models")), BuildSolutionXml.defaultModelRootDirectories(descriptor));
    }

    @Test
    void rejectsBinaryModelsWhenReadingBuildProjects(@TempDir Path tempDir) throws IOException {
        Path descriptor = tempDir.resolve("build.msd");
        Files.writeString(
                descriptor,
                """
                <solution name="build" uuid="11111111-1111-1111-1111-111111111111">
                  <models>
                    <modelRoot contentPath="${module}" type="default">
                      <sourceRoot location="models" />
                    </modelRoot>
                  </models>
                </solution>
                """);
        Path modelsDir = Files.createDirectory(tempDir.resolve("models"));
        Files.write(modelsDir.resolve("binary.mpb"), new byte[] {0});

        MpsFileFormatException e =
                assertThrows(MpsFileFormatException.class, () -> BuildSolutionXml.readBuildProjects(descriptor));
        assertThat(e.getMessage(), containsString("binary persistence"));
    }

    @Test
    void readsBuildProjectsFromNestedSubdirectoriesIncludingUnderFilePerRootModel(@TempDir Path tempDir)
            throws IOException {
        Path descriptor = tempDir.resolve("build.msd");
        Files.writeString(
                descriptor,
                """
                <solution name="build" uuid="11111111-1111-1111-1111-111111111111">
                  <models>
                    <modelRoot contentPath="${module}" type="default">
                      <sourceRoot location="models" />
                    </modelRoot>
                  </models>
                </solution>
                """);
        Path parentModelDir = Files.createDirectories(tempDir.resolve("models/com/foo"));
        Files.writeString(
                parentModelDir.resolve(".model"),
                """
                <model ref="r:00000000-0000-0000-0000-000000000001(com.foo)" content="header">
                  <persistence version="9" />
                </model>
                """);
        Files.writeString(
                parentModelDir.resolve("parent.mpsr"),
                """
                <model ref="r:00000000-0000-0000-0000-000000000001(com.foo)" content="root">
                  <persistence version="9" />
                  <registry>
                    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                      <concept id="5617550519002745363" name="BuildProject" index="bp" />
                    </language>
                    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                      <concept id="1169194658468" name="INamedConcept" index="nc">
                        <property id="1169194664001" name="name" index="nn" />
                      </concept>
                    </language>
                  </registry>
                  <node concept="bp" id="p1"><property role="nn" value="parent.build" /></node>
                </model>
                """);
        Path nestedDir = Files.createDirectories(parentModelDir.resolve("bar/example"));
        Files.writeString(
                nestedDir.resolve("nested.mps"),
                """
                <model ref="r:00000000-0000-0000-0000-000000000002(com.foo.bar.example.nested)">
                  <persistence version="9" />
                  <registry>
                    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                      <concept id="5617550519002745363" name="BuildProject" index="bp" />
                    </language>
                    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                      <concept id="1169194658468" name="INamedConcept" index="nc">
                        <property id="1169194664001" name="name" index="nn" />
                      </concept>
                    </language>
                  </registry>
                  <node concept="bp" id="p2"><property role="nn" value="nested.build" /></node>
                </model>
                """);

        List<String> names = BuildSolutionXml.readBuildProjects(descriptor).stream()
                .map(XmlBuildProject::name)
                .toList();
        assertEquals(List.of("parent.build", "nested.build"), names);
    }

    @Test
    void rejectsNonSolutionDescriptor() {
        Path descriptor = Path.of("/project/languages/lang/lang.mpl");
        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> BuildSolutionXml.defaultModelRootDirectories(
                        descriptor, "<language namespace=\"lang\" />".getBytes(StandardCharsets.UTF_8)));

        assertThat(e.getMessage(), containsString("not a solution descriptor"));
        assertThat(e.getMessage(), containsString("<language>"));
    }

    @Test
    void rejectsMalformedXml() {
        assertThrows(
                MpsFileFormatException.class,
                () -> BuildSolutionXml.defaultModelRootDirectories(
                        Path.of("broken.msd"), "<solution>".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsDocumentTypeDeclarations() {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE solution [<!ENTITY e \"x\">]><solution />";
        assertThrows(
                MpsFileFormatException.class,
                () -> BuildSolutionXml.defaultModelRootDirectories(
                        Path.of("doctype.msd"), xml.getBytes(StandardCharsets.UTF_8)));
    }
}
