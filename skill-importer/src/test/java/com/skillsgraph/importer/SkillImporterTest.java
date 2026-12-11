package com.skillsgraph.importer;

import com.codegraph.model.CrossKbLink;
import com.codegraph.model.SkillGraph;
import com.codegraph.model.edges.SkillRelationEdge;
import com.codegraph.model.nodes.CategoryNode;
import com.codegraph.model.nodes.ParameterNode;
import com.codegraph.model.nodes.SkillNode;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkillImporterTest {

    private final SkillImporter importer = new SkillImporter();

    private File getSampleFile() {
        return new File("src/test/resources/sample-skills.json");
    }

    @Test
    void shouldImportJsonFileSuccessfully() throws IOException {
        SkillGraph graph = importer.importFromFile(getSampleFile());

        assertNotNull(graph);
        assertEquals("sample-skills.json", graph.projectName());
        assertNotNull(graph.importedAt());
        assertFalse(graph.nodes().isEmpty());
        assertFalse(graph.edges().isEmpty());
    }

    @Test
    void shouldCreateCategoryNodesForDistinctCategories() throws IOException {
        SkillGraph graph = importer.importFromFile(getSampleFile());

        List<CategoryNode> categories = graph.nodes().stream()
            .filter(node -> node instanceof CategoryNode)
            .map(node -> (CategoryNode) node)
            .toList();

        // sample-skills.json has 3 categories: development, security, design
        assertEquals(3, categories.size());

        List<String> categoryNames = categories.stream().map(CategoryNode::getName).toList();
        assertTrue(categoryNames.contains("development"));
        assertTrue(categoryNames.contains("security"));
        assertTrue(categoryNames.contains("design"));
    }

    @Test
    void shouldCreateParameterNodesWithCorrectProperties() throws IOException {
        SkillGraph graph = importer.importFromFile(getSampleFile());

        List<ParameterNode> params = graph.nodes().stream()
            .filter(node -> node instanceof ParameterNode)
            .map(node -> (ParameterNode) node)
            .toList();

        // Total parameters across all 4 skills: 2 + 1 + 2 + 2 = 7
        assertEquals(7, params.size());

        // Verify the "language" parameter on code-review is required and has no default
        ParameterNode langParam = params.stream()
            .filter(p -> p.getName().equals("language"))
            .findFirst()
            .orElseThrow();
        assertEquals("string", langParam.getParamType());
        assertTrue(langParam.isRequired());
        assertNull(langParam.getDefaultValue());

        // Verify the "severity" parameter on code-review is optional with default
        ParameterNode severityParam = params.stream()
            .filter(p -> p.getName().equals("severity"))
            .findFirst()
            .orElseThrow();
        assertFalse(severityParam.isRequired());
        assertEquals("medium", severityParam.getDefaultValue());
    }

    @Test
    void shouldCreateRelationEdgesWithCorrectTypes() throws IOException {
        SkillGraph graph = importer.importFromFile(getSampleFile());

        List<SkillRelationEdge> relationEdges = graph.edges().stream()
            .filter(edge -> edge instanceof SkillRelationEdge)
            .map(edge -> (SkillRelationEdge) edge)
            .toList();

        // Check DEPENDS_ON edges exist
        long dependsOnCount = relationEdges.stream()
            .filter(e -> e.getType().equals("DEPENDS_ON"))
            .count();
        assertTrue(dependsOnCount >= 2, "Expected at least 2 DEPENDS_ON edges");

        // Check CONFLICTS_WITH edge exists
        long conflictsCount = relationEdges.stream()
            .filter(e -> e.getType().equals("CONFLICTS_WITH"))
            .count();
        assertEquals(1, conflictsCount);

        // Check COMPLEMENTS edges exist
        long complementsCount = relationEdges.stream()
            .filter(e -> e.getType().equals("COMPLEMENTS"))
            .count();
        assertTrue(complementsCount >= 2, "Expected at least 2 COMPLEMENTS edges");

        // Verify a specific relation: code-review DEPENDS_ON git-commit-smart
        SkillRelationEdge dependsEdge = relationEdges.stream()
            .filter(e -> e.getType().equals("DEPENDS_ON")
                && e.getSourceId().equals("Skill:skill:code-review"))
            .findFirst()
            .orElseThrow();
        assertEquals("Skill:skill:git-commit-smart", dependsEdge.getTargetId());
        assertEquals("0.8", dependsEdge.getStrength());
    }

    @Test
    void shouldRouteCrossProjectRelationToCrossKbLinkNotEdge() throws IOException {
        // Two relations on one skill: a same-KB DEPENDS_ON and a cross-KB COMPLEMENTS that names
        // another project via target_project. Only the latter must become a cross-KB declaration.
        String json = """
            [{
              "id": "unpacking",
              "name": "Unpacking",
              "description": "APK unpacking",
              "category": "reverse-engineering",
              "relations": [
                {"type": "DEPENDS_ON", "target": "frida", "description": "same-kb"},
                {"type": "COMPLEMENTS", "target": "android-fundamentals",
                 "target_project": "android-dev", "description": "cross-kb"}
              ]
            }]
            """;
        File tempFile = File.createTempFile("crosskb-skill", ".json");
        tempFile.deleteOnExit();
        java.nio.file.Files.writeString(tempFile.toPath(), json);

        SkillGraph graph = importer.importFromFile(tempFile, "re-kb");

        // the cross-project relation is NOT emitted as an in-graph edge
        assertTrue(graph.edges().stream().noneMatch(e -> e.getType().equals("COMPLEMENTS")),
            "cross-KB relation must not become a normal edge");
        // it IS captured as a cross-KB link declaration with resolved namespaced ids
        assertEquals(1, graph.crossKbLinks().size());
        CrossKbLink link = graph.crossKbLinks().get(0);
        assertEquals("Skill:skill:unpacking", link.sourceId());
        assertEquals("android-dev", link.targetProjectId());
        assertEquals("Skill:skill:android-fundamentals", link.targetId());
        assertEquals("COMPLEMENTS", link.type());
        // the same-KB relation still becomes an ordinary edge
        assertTrue(graph.edges().stream().anyMatch(e ->
                e.getType().equals("DEPENDS_ON") && e.getTargetId().equals("Skill:skill:frida")),
            "same-KB relation must remain an in-graph edge");
    }

    @Test
    void shouldThrowOnMissingSkillId() throws IOException {
        // Create a temporary file with a skill definition missing the id
        String invalidJson = """
            [{
                "name": "Missing ID Skill",
                "description": "A skill with no id",
                "category": "test"
            }]
            """;
        File tempFile = File.createTempFile("invalid-skill", ".json");
        tempFile.deleteOnExit();
        java.nio.file.Files.writeString(tempFile.toPath(), invalidJson);

        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> importer.importFromFile(tempFile)
        );
        assertTrue(exception.getMessage().contains("Skill id is required"));
    }
}
