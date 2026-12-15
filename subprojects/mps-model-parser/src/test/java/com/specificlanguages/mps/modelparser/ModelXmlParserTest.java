package com.specificlanguages.mps.modelparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ModelXmlParserTest {
    private static final String LANGUAGE = "00000000-0000-0000-0000-000000000001";

    private static final String MODEL = """
            <?xml version="1.0" encoding="UTF-8"?>
            <model ref="r:00000000-0000-0000-0000-000000000000(sample)">
              <persistence version="9" />
              <imports>
                <import index="other" ref="r:00000000-0000-0000-0000-000000000002(other)" />
                <import index="prefixed" ref="11111111-1111-1111-1111-111111111111/r:00000000-0000-0000-0000-000000000003(prefixed)" />
                <import index="foreign" ref="11111111-1111-1111-1111-111111111111/f:path/r:segment(foreign)" />
              </imports>
              <registry>
                <language id="00000000-0000-0000-0000-000000000001" name="sample">
                  <concept id="10" name="Container" index="c">
                    <property id="11" name="label" index="l" />
                    <child id="12" name="items" index="i" />
                    <child id="13" name="extra" index="x" />
                    <reference id="14" name="target" index="t" />
                  </concept>
                  <concept id="20" name="Item" index="it" />
                </language>
              </registry>
              <node concept="c" id="root">
                <property role="l" value="Root" />
                <property role="unknown" value="ignored" />
                <ref role="t" node="b" resolve="b" />
                <node concept="it" id="a" role="i" />
                <node concept="it" id="x1" role="x" />
                <node concept="c" id="b" role="i">
                  <ref role="t" to="other:42" resolve="elsewhere" />
                  <node concept="it" id="c" role="i" />
                </node>
                <node concept="c" id="p" role="i">
                  <ref role="t" to="prefixed:n1" resolve="prefixedTarget" />
                </node>
                <node concept="c" id="f" role="i">
                  <ref role="t" to="foreign:n2" resolve="foreignTarget" />
                </node>
                <node concept="c" id="u" role="i">
                  <ref role="t" to="missing:99" resolve="unknownImport" />
                </node>
                <node concept="c" id="m1" role="i">
                  <ref role="t" to=":42" resolve="missingIndex" />
                </node>
                <node concept="c" id="m2" role="i">
                  <ref role="t" to="other:" resolve="missingNode" />
                </node>
              </node>
              <node concept="it" id="second" />
            </model>
            """;

    @Test
    void resolvesConceptsAndFeaturesThroughTheRegistry() {
        ParsedModel model = parse(MODEL);

        assertEquals("r:00000000-0000-0000-0000-000000000000", model.modelId());
        assertEquals(List.of("root", "second"), model.roots().stream().map(ModelNode::id).collect(Collectors.toList()));
        ModelNode root = model.roots().get(0);
        assertEquals(new MetaId(LANGUAGE, 10), root.concept());
        assertEquals(Map.of(11L, "Root"), root.properties());
        assertEquals("Root", root.property(11));
        assertNull(root.property(99));
        assertEquals(List.of("a", "b", "p", "f", "u", "m1", "m2"), root.children(12).stream().map(ModelNode::id).collect(Collectors.toList()));
        assertEquals("x1", Objects.requireNonNull(root.child(13)).id());
        assertNull(root.child(99));
        NodeReference localRef = new NodeReference("r:00000000-0000-0000-0000-000000000000", "b");
        assertEquals(localRef, root.reference(14));
        assertEquals(Map.of(14L, localRef), root.references());
    }

    @Test
    void parsesCrossModelReferences() {
        ParsedModel model = parse(MODEL);
        ModelNode b = Objects.requireNonNull(model.node("b"));
        ModelNode p = Objects.requireNonNull(model.node("p"));
        ModelNode f = Objects.requireNonNull(model.node("f"));
        ModelNode u = Objects.requireNonNull(model.node("u"));
        ModelNode m1 = Objects.requireNonNull(model.node("m1"));
        ModelNode m2 = Objects.requireNonNull(model.node("m2"));

        assertEquals(new NodeReference("r:00000000-0000-0000-0000-000000000002", "42"), b.reference(14));
        assertEquals(Map.of(14L, new NodeReference("r:00000000-0000-0000-0000-000000000002", "42")), b.references());
        assertEquals(new NodeReference("r:00000000-0000-0000-0000-000000000003", "n1"), p.reference(14));
        assertEquals(
                new NodeReference("11111111-1111-1111-1111-111111111111/f:path/r:segment", "n2"), f.reference(14));
        assertNull(u.reference(14));
        assertEquals(Map.of(), u.references());
        assertNull(m1.reference(14));
        assertNull(m2.reference(14));
    }

    @Test
    void findsNodesByIdAndListsDescendantsInModelOrder() {
        ParsedModel model = parse(MODEL);

        assertEquals(
                List.of("a", "x1", "b", "c", "p", "f", "u", "m1", "m2"),
                model.roots().get(0).descendants().map(ModelNode::id).collect(Collectors.toList()));
        assertEquals(new MetaId(LANGUAGE, 20), Objects.requireNonNull(model.node("c")).concept());
        assertNull(model.node("missing"));
    }

    @Test
    void failsOnUnsupportedPersistence() {
        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> parse(
                        MODEL.replace("<persistence version=\"9\" />", "<persistence version=\"8\" />"),
                        "old.mps"));

        assertTrue(e.getMessage().contains("old.mps"), e.getMessage());
        assertTrue(e.getMessage().contains("version 8"), e.getMessage());
    }

    @Test
    void failsOnAFileThatIsNotAModel() {
        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class, () -> parse("<solution name=\"s\" />", "s.msd"));

        assertTrue(e.getMessage().contains("<solution>"), e.getMessage());
    }

    @Test
    void failsOnAConceptMissingFromTheRegistry() {
        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> parse(MODEL.replace("concept=\"it\" id=\"c\"", "concept=\"zz\" id=\"c\"")));

        assertTrue(e.getMessage().contains("concept index zz"), e.getMessage());
    }

    @Test
    void failsOnMalformedXml() {
        assertThrows(MpsFileFormatException.class, () -> parse("<model>", "broken.mps"));
    }

    @Test
    void rejectsDocumentTypeDeclarations() {
        assertThrows(
                MpsFileFormatException.class,
                () -> parse("<?xml version=\"1.0\"?><!DOCTYPE model [<!ENTITY e \"x\">]><model/>", "doctype.mps"));
    }

    @Test
    void readsTheLanguagesDevkitsAndEngagedLanguagesInTheHeader() {
        // The body after the header is not well-formed: reading stops before it.
        String model = """
                <?xml version="1.0" encoding="UTF-8"?>
                <model ref="r:00000000-0000-0000-0000-000000000000(sample)">
                  <persistence version="9" />
                  <languages>
                    <use id="lang-1" name="first" version="1" />
                    <use id="lang-2" name="second" version="0" />
                    <devkit ref="kit-1(first.devkit)" />
                    <engage id="engaged" name="engaged" />
                  </languages>
                  <imports>
                    <import index="x" ref="r:00000000-0000-0000-0000-000000000002(other)" />
                  </imports>
                  <registry>
                """;

        ModelLanguageImports languages = readLanguageImports(model);

        assertEquals(new ModelLanguageImports(ids("lang-1", "lang-2"), ids("kit-1"), ids("engaged")), languages);
    }

    @Test
    void readsTheLanguagesOfAHeaderWithAttributes() {
        // The header file of the file-per-root persistence, and models with attributes such as doNotGenerate.
        String header = """
                <?xml version="1.0" encoding="UTF-8"?>
                <model ref="r:00000000-0000-0000-0000-000000000000(sample)" content="header">
                  <persistence version="9" />
                  <attribute name="content" value="header" />
                  <languages>
                    <use id="lang-1" name="first" version="1" />
                    <devkit ref="kit-1(first.devkit)" />
                  </languages>
                </model>
                """;

        assertEquals(new ModelLanguageImports(ids("lang-1"), ids("kit-1"), ids()), readLanguageImports(header));
    }

    @Test
    void aModelWithoutLanguagesUsesNone() {
        assertEquals(ModelLanguageImports.NONE, readLanguageImports(MODEL));
    }

    @Test
    void failsOnAMalformedHeader() {
        assertThrows(MpsFileFormatException.class, () -> readLanguageImports("<model><languages><use id=\"a\">"));
    }

    private static ModelLanguageImports readLanguageImports(String content) {
        return ModelXmlParser.readLanguageImports(
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)), "sample.mps");
    }

    private static ParsedModel parse(String content) {
        return parse(content, "sample.mps");
    }

    private static ParsedModel parse(String content, String fileName) {
        return ModelXmlParser.parse(content.getBytes(StandardCharsets.UTF_8), fileName);
    }

    private static SortedSet<ModuleId> ids(String... ids) {
        return Arrays.stream(ids).map(ModuleId::new).collect(Collectors.toCollection(TreeSet::new));
    }
}
