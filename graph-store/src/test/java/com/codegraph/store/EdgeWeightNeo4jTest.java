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
 * Connectivity-gated proof that relation {@code strength} is now modelled as a first-class numeric
 * {@code weight} edge property and surfaced by edge-returning queries (skips when no Neo4j is
 * reachable).
 *
 * <p>Imports two {@code DEPENDS_ON} edges with different strength encodings — an ordinal label
 * ({@code "strong"}) and a numeric string ({@code "0.4"}) — and asserts {@code findSkillDependencies}
 * returns each edge carrying both the canonical {@code weight} (1.0 / 0.4) and the original
 * {@code strength} string. Proves the {@code SkillRelationEdge.toProperties} → {@code SET r += $props}
 * → query-time projection path end-to-end.
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EdgeWeightNeo4jTest {

    private static final String PROJECT_ID = "it-edge-weight";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping edge-weight test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);
        repo.ensureSchema();

        List<BaseNode> nodes = List.of(
            skill("ew-a", "Skill A"),
            skill("ew-b", "Skill B"),
            skill("ew-c", "Skill C")
        );
        // A -> B with ordinal "strong" (→1.0); A -> C with numeric "0.4". SkillRelationEdge is what
        // the importer emits and what carries weight via toProperties().
        List<BaseEdge> edges = List.of(
            new SkillRelationEdge("DEPENDS_ON", "ew-a", "ew-b", "needs platform", "strong"),
            new SkillRelationEdge("DEPENDS_ON", "ew-a", "ew-c", "loosely uses", "0.4")
        );
        assertEquals(3, repo.importNodes(nodes, PROJECT_ID));
        assertEquals(2, repo.importEdges(edges, PROJECT_ID));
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
    void dependencyEdgesCarryCanonicalWeightAndOriginalStrength() {
        Map<String, Object> result = repo.findSkillDependencies("ew-a", 3, PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edges = (List<Map<String, Object>>) result.get("edges");

        Map<String, Object> toB = edgeTo(edges, "ew-b");
        assertEquals("strong", toB.get("strength"), "original ordinal strength must be preserved");
        assertEquals(1.0, ((Number) toB.get("weight")).doubleValue(), 1e-9,
            "ordinal 'strong' must normalize to weight 1.0");
        assertEquals("needs platform", toB.get("description"));

        Map<String, Object> toC = edgeTo(edges, "ew-c");
        assertEquals("0.4", toC.get("strength"), "original numeric strength string must be preserved");
        assertEquals(0.4, ((Number) toC.get("weight")).doubleValue(), 1e-9,
            "numeric '0.4' must normalize to weight 0.4");
    }

    private static Map<String, Object> edgeTo(List<Map<String, Object>> edges, String targetId) {
        return edges.stream()
            .filter(e -> targetId.equals(e.get("target")))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no edge to " + targetId + " in " + edges));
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
