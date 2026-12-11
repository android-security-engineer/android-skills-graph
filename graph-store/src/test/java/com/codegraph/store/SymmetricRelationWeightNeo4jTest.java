package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.edges.SkillRelationEdge;
import com.codegraph.model.nodes.SkillNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Connectivity-gated proof that the symmetric relation queries
 * ({@code findSkillComplements}/{@code findSkillConflicts}) now (a) surface each edge's canonical
 * {@code weight} (and original {@code strength}), (b) order results by weight descending, and
 * (c) still match undirected — a relation declared only as {@code X→Y} is found from Y too, carrying
 * the same weight. Skips when no Neo4j is reachable.
 *
 * <p>Topology (all edges declared from X): X-[:COMPLEMENTS "strong"]→Y (w=1.0),
 * X-[:COMPLEMENTS "weak"]→Z (w=0.33), X-[:CONFLICTS_WITH "0.7"]→W (w=0.7).
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SymmetricRelationWeightNeo4jTest {

    private static final String PROJECT_ID = "it-symmetric-weight";

    private Neo4jClient client;
    private GraphRepository repo;
    private boolean connected;

    @BeforeAll
    void setUp() {
        String uri = envOrDefault("NEO4J_TEST_URI", "bolt://localhost:7687");
        String user = envOrDefault("NEO4J_TEST_USER", "neo4j");
        String password = envOrDefault("NEO4J_TEST_PASSWORD", "password");
        try {
            client = new Neo4jClient(uri, user, password);
            connected = client.verifyConnectivity();
        } catch (Exception e) {
            connected = false;
        }
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping symmetric-weight test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);
        repo.ensureSchema();

        List<BaseNode> nodes = List.of(
            skill("sw-x", "Skill X"),
            skill("sw-y", "Skill Y"),
            skill("sw-z", "Skill Z"),
            skill("sw-w", "Skill W")
        );
        // All declared from X; symmetry is a query-time concern, so Y/Z/W must still see them.
        List<BaseEdge> edges = List.of(
            new SkillRelationEdge("COMPLEMENTS", "sw-x", "sw-y", "great pair", "strong"),
            new SkillRelationEdge("COMPLEMENTS", "sw-x", "sw-z", "minor pair", "weak"),
            new SkillRelationEdge("CONFLICTS_WITH", "sw-x", "sw-w", "clash", "0.7")
        );
        assertEquals(4, repo.importNodes(nodes, PROJECT_ID));
        assertEquals(3, repo.importEdges(edges, PROJECT_ID));
    }

    @AfterAll
    void tearDown() {
        if (connected && repo != null) {
            repo.deleteProject(PROJECT_ID);
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void complementsCarryWeightAndAreOrderedDescending() {
        Map<String, Object> result = repo.findSkillComplements("sw-x", PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> complements = (List<Map<String, Object>>) result.get("complements");
        assertEquals(2L, result.get("total"));

        Map<String, Object> toY = byId(complements, "sw-y");
        assertEquals(1.0, ((Number) toY.get("weight")).doubleValue(), 1e-9);
        assertEquals("strong", toY.get("strength"));
        assertEquals("great pair", toY.get("description"));

        Map<String, Object> toZ = byId(complements, "sw-z");
        assertEquals(0.33, ((Number) toZ.get("weight")).doubleValue(), 1e-9);
        assertEquals("weak", toZ.get("strength"));

        // Strongest synergy first: Y (1.0) must precede Z (0.33).
        assertTrue(indexOf(complements, "sw-y") < indexOf(complements, "sw-z"),
            "complements must be ordered by weight descending");
    }

    @Test
    void complementIsFoundFromTheReverseDirectionWithSameWeight() {
        // Edge declared only X→Y; Y must still see X (undirected symmetric match) with weight 1.0.
        Map<String, Object> result = repo.findSkillComplements("sw-y", PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> complements = (List<Map<String, Object>>) result.get("complements");
        Map<String, Object> toX = byId(complements, "sw-x");
        assertEquals(1.0, ((Number) toX.get("weight")).doubleValue(), 1e-9);
        assertEquals("strong", toX.get("strength"));
    }

    @Test
    void conflictsCarryWeight() {
        Map<String, Object> result = repo.findSkillConflicts("sw-x", PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> conflicts = (List<Map<String, Object>>) result.get("conflicts");
        assertEquals(1L, result.get("total"));
        Map<String, Object> toW = byId(conflicts, "sw-w");
        assertEquals(0.7, ((Number) toW.get("weight")).doubleValue(), 1e-9);
        assertEquals("0.7", toW.get("strength"));

        // Reverse direction: W must see X with the same weight.
        Map<String, Object> reverse = repo.findSkillConflicts("sw-w", PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> reverseConflicts = (List<Map<String, Object>>) reverse.get("conflicts");
        assertEquals(0.7, ((Number) byId(reverseConflicts, "sw-x").get("weight")).doubleValue(), 1e-9);
    }

    private static Map<String, Object> byId(List<Map<String, Object>> items, String id) {
        return items.stream()
            .filter(e -> id.equals(String.valueOf(e.get("id"))))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no item with id " + id + " in " + items));
    }

    private static int indexOf(List<Map<String, Object>> items, String id) {
        for (int i = 0; i < items.size(); i++) {
            if (id.equals(String.valueOf(items.get(i).get("id")))) return i;
        }
        return -1;
    }

    private static SkillNode skill(String id, String name) {
        return new SkillNode(id, name, name + " description", "test-category",
            "1.0", List.of(), List.of(), null, "it");
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v;
    }
}
