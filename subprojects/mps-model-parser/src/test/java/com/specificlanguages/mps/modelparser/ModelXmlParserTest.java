package com.specificlanguages.mps.modelparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
              </node>
              <node concept="it" id="second" />
            </model>
            """;

    @Test
    void resolvesConceptsAndFeaturesThroughTheRegistry() {
        ParsedModel model = parse(MODEL);

        assertEquals(List.of("root", "second"), model.roots().stream().map(ModelNode::id).collect(Collectors.toList()));
        ModelNode root = model.roots().get(0);
        assertEquals(new MetaId(LANGUAGE, 10), root.concept());
        assertEquals(Map.of(11L, "Root"), root.properties());
        assertEquals(Optional.of("Root"), root.property(11));
        assertEquals(Optional.empty(), root.property(99));
        assertEquals(List.of("a", "b"), root.children(12).stream().map(ModelNode::id).collect(Collectors.toList()));
        assertEquals(Optional.of("x1"), root.child(13).map(ModelNode::id));
        assertEquals(Optional.empty(), root.child(99));
        assertEquals(Optional.of("b"), root.localReference(14));
    }

    @Test
    void leavesOutReferencesToOtherModels() {
        ModelNode b = parse(MODEL).node("b").orElseThrow();

        assertEquals(Map.of(), b.localReferences());
    }

    @Test
    void findsNodesByIdAndListsDescendantsInModelOrder() {
        ParsedModel model = parse(MODEL);

        assertEquals(
                List.of("a", "x1", "b", "c"),
                model.roots().get(0).descendants().map(ModelNode::id).collect(Collectors.toList()));
        assertEquals(Optional.of(new MetaId(LANGUAGE, 20)), model.node("c").map(ModelNode::concept));
        assertEquals(Optional.empty(), model.node("missing"));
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

    private static ParsedModel parse(String content) {
        return parse(content, "sample.mps");
    }

    private static ParsedModel parse(String content, String fileName) {
        return ModelXmlParser.parse(content.getBytes(StandardCharsets.UTF_8), fileName);
    }
}
