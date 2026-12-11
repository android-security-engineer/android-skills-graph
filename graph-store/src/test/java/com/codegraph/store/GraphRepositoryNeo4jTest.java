package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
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
 * Connectivity-gated integration test against a live Neo4j (skips when none is reachable).
 *
 * <p>Directly proves the {@code importEdges} fix end-to-end: edges are now stored with their
 * <em>native</em> relationship type (e.g. {@code [:DEPENDS_ON]}) rather than the old generic
 * {@code [:RELATED]}, so the typed skill-relation queries — {@link GraphRepository#findSkillDependencies}
 * and {@link GraphRepository#findSkillComplements} — actually return data. Before the fix these
 * queries silently returned empty results because the edges had the wrong relationship type.
 *
 * <p>Point a test at a DB via {@code NEO4J_TEST_URI} / {@code NEO4J_TEST_USER} /
 * {@code NEO4J_TEST_PASSWORD} (defaults: bolt://localhost:7687, neo4j/password). Everything is
 * scoped to a throwaway project id and cleaned up afterwards.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GraphRepositoryNeo4jTest {

    private static final String PROJECT_ID = "it-graphrepo-typededges";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping integration test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID); // start clean
        seedTypedGraph();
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

    /**
     * A → DEPENDS_ON → B → DEPENDS_ON → C, plus A → COMPLEMENTS → D.
     * Exercises a transitive DEPENDS_ON chain and an undirected COMPLEMENTS relation.
     */
    private void seedTypedGraph() {
        List<BaseNode> nodes = List.of(
            skill("it-a", "Skill A"),
            skill("it-b", "Skill B"),
            skill("it-c", "Skill C"),
            skill("it-d", "Skill D")
        );
        List<BaseEdge> edges = List.of(
            new BaseEdge("DEPENDS_ON", "it-a", "it-b"),
            new BaseEdge("DEPENDS_ON", "it-b", "it-c"),
            new BaseEdge("COMPLEMENTS", "it-a", "it-d")
        );
        int n = repo.importNodes(nodes, PROJECT_ID);
        int e = repo.importEdges(edges, PROJECT_ID);
        assertEquals(4, n, "expected 4 nodes imported");
        assertEquals(3, e, "expected 3 edges imported");
    }

    private static SkillNode skill(String id, String name) {
        return new SkillNode(id, name, name + " description", "test-category",
            "1.0", List.of(), List.of(), null, "it");
    }

    @Test
    void dependsOnEdgesLandWithNativeTypeAndTransitiveQueryReturnsData() {
        Map<String, Object> result = repo.findSkillDependencies("it-a", 5, PROJECT_ID);

        long total = ((Number) result.get("totalDependencies")).longValue();
        // it-a transitively depends on it-b and it-c (depth 1 and 2)
        assertEquals(2L, total, "expected 2 transitive DEPENDS_ON dependencies, got: " + result.get("summary"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edges = (List<Map<String, Object>>) result.get("edges");
        assertTrue(edges.stream().allMatch(edge -> "DEPENDS_ON".equals(edge.get("type"))),
            "every traversed edge must carry the native DEPENDS_ON relationship type");
        assertTrue(edges.stream().anyMatch(edge -> "it-b".equals(edge.get("target"))));
        assertTrue(edges.stream().anyMatch(edge -> "it-c".equals(edge.get("target"))));
    }

    @Test
    void depthLimitBoundsTransitiveDependencyTraversal() {
        Map<String, Object> depth1 = repo.findSkillDependencies("it-a", 1, PROJECT_ID);
        assertEquals(1L, ((Number) depth1.get("totalDependencies")).longValue(),
            "depth 1 should reach only the direct dependency it-b");
    }

    @Test
    void complementsEdgeLandsWithNativeTypeAndQueryReturnsData() {
        Map<String, Object> result = repo.findSkillComplements("it-a", PROJECT_ID);

        assertEquals(1L, ((Number) result.get("total")).longValue(),
            "expected 1 COMPLEMENTS relation, got: " + result.get("summary"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> complements = (List<Map<String, Object>>) result.get("complements");
        assertEquals("it-d", complements.get(0).get("id"));
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v;
    }
}
