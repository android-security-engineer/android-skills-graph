package com.codegraph.web;

import com.codegraph.model.CrossKbLink;
import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphRepository;
import com.codegraph.store.Neo4jClient;
import com.skillsgraph.importer.SkillImporter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Connectivity-gated end-to-end proof that the import format can now <em>declare</em> the graph's
 * cross-KB layer (skips when no Neo4j is reachable). A relation carrying {@code target_project} is
 * parsed by {@link SkillImporter} into {@link SkillGraph#crossKbLinks()} rather than an in-graph
 * edge, and materialised after import via {@code linkNodesAcrossKnowledgeBases} — exactly what the
 * real pipeline ({@code ImportTaskService}/{@code GraphSeeder}) does.
 *
 * <p>Topology: KB&nbsp;B holds {@code android-fundamentals}; KB&nbsp;A's {@code unpacking} declares a
 * cross-KB {@code COMPLEMENTS} into KB&nbsp;B. We assert the link surfaces in {@code getCrossKbLinks}
 * and that the just-completed {@code projectId} scoping still keeps A's scoped neighbour walk inside
 * KB&nbsp;A (the cross-KB target is not leaked), while the global walk does reach it.
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to throwaway projects, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CrossKbImportNeo4jTest {

    private static final String KB_A = "it-crosskb-import-A";
    private static final String KB_B = "it-crosskb-import-B";

    private Neo4jClient client;
    private GraphRepository repo;
    private boolean connected;
    private SkillGraph graphA;

    @BeforeAll
    void setUp() throws Exception {
        String uri = envOrDefault("NEO4J_TEST_URI", "bolt://localhost:7687");
        String user = envOrDefault("NEO4J_TEST_USER", "neo4j");
        String password = envOrDefault("NEO4J_TEST_PASSWORD", "password");
        try {
            client = new Neo4jClient(uri, user, password);
            connected = client.verifyConnectivity();
        } catch (Exception e) {
            connected = false;
        }
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping cross-KB import test");
        repo = new GraphRepository(client);
        repo.deleteProject(KB_A);
        repo.deleteProject(KB_B);
        repo.ensureSchema();

        SkillImporter importer = new SkillImporter();

        // KB B first, so the cross-KB target node exists before A's link is materialised.
        SkillGraph graphB = importer.importFromFile(skillFile("""
            [{"id": "android-fundamentals", "name": "Android Fundamentals",
              "description": "core", "category": "android-dev"}]
            """), KB_B);
        repo.importNodes(graphB.nodes(), KB_B);
        repo.importEdges(graphB.edges(), KB_B);

        // KB A declares a cross-KB COMPLEMENTS into KB B via target_project.
        graphA = importer.importFromFile(skillFile("""
            [{"id": "unpacking", "name": "Unpacking", "description": "apk", "category": "re",
              "relations": [
                {"type": "COMPLEMENTS", "target": "android-fundamentals",
                 "target_project": "%s", "description": "needs platform knowledge"}
              ]}]
            """.formatted(KB_B)), KB_A);
        repo.importNodes(graphA.nodes(), KB_A);
        repo.importEdges(graphA.edges(), KB_A);

        // Materialise exactly as the production pipeline does.
        assertEquals(1, graphA.crossKbLinks().size(), "import should declare one cross-KB link");
        for (CrossKbLink link : graphA.crossKbLinks()) {
            Map<String, Object> created = repo.linkNodesAcrossKnowledgeBases(
                KB_A, link.sourceId(), link.targetProjectId(), link.targetId(),
                link.type(), link.description());
            assertNotNull(created, "both endpoints exist, so the cross-KB link must be created");
        }
    }

    @AfterAll
    void tearDown() {
        if (connected && repo != null) {
            repo.deleteProject(KB_A);
            repo.deleteProject(KB_B);
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void crossKbLinkIsDeclaredWithResolvedIds() {
        CrossKbLink link = graphA.crossKbLinks().get(0);
        assertEquals("Skill:skill:unpacking", link.sourceId());
        assertEquals(KB_B, link.targetProjectId());
        assertEquals("Skill:skill:android-fundamentals", link.targetId());
        assertEquals("COMPLEMENTS", link.type());
        // and it must NOT have leaked into KB A's ordinary edges
        assertTrue(graphA.edges().stream().noneMatch(e -> e.getType().equals("COMPLEMENTS")),
            "cross-KB relation must not be an in-graph edge of KB A");
    }

    @Test
    void materializedLinkSurfacesInCrossKbListing() {
        List<Map<String, Object>> links = repo.getCrossKbLinks(KB_A);
        assertTrue(links.stream().anyMatch(l ->
                "Skill:skill:android-fundamentals".equals(l.get("otherId"))
                    && KB_B.equals(l.get("otherProjectId"))
                    && "COMPLEMENTS".equals(l.get("type"))),
            "cross-KB COMPLEMENTS link to KB B's node must be listed for KB A: " + links);
    }

    @Test
    void scopedNeighborWalkDoesNotLeakAcrossTheImportedCrossKbLink() {
        Map<String, Object> scoped = repo.findNeighbors("Skill:skill:unpacking", 3, KB_A);
        assertFalse(containsId(scoped, "nodes", "Skill:skill:android-fundamentals"),
            "scoped neighbour walk must stay inside KB A");

        Map<String, Object> global = repo.findNeighbors("Skill:skill:unpacking", 3, null);
        assertTrue(containsId(global, "nodes", "Skill:skill:android-fundamentals"),
            "global neighbour walk must reach the cross-KB target");
    }

    private static File skillFile(String json) throws Exception {
        File f = File.createTempFile("crosskb-it-", ".json");
        f.deleteOnExit();
        Files.writeString(f.toPath(), json);
        return f;
    }

    @SuppressWarnings("unchecked")
    private static boolean containsId(Map<String, Object> result, String listKey, String id) {
        Object raw = result.get(listKey);
        if (!(raw instanceof List)) return false;
        for (Object o : (List<Object>) raw) {
            if (o instanceof Map && id.equals(((Map<String, Object>) o).get("id"))) {
                return true;
            }
        }
        return false;
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v;
    }
}
