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
 * Connectivity-gated proof of weighted transitive dependency strength in {@code findSkillDependencies}:
 * each {@code DEPENDS_ON} hop's {@code weight} multiplies along the path (decay), the strongest path to
 * a dep wins (max), and a path with any unweighted hop yields no {@code pathStrength} (honest null
 * propagation). Skips when no Neo4j is reachable.
 *
 * <p>Topology (weights via numeric strength strings): a→b 0.5, b→c 0.8, a→c 0.3 (a second path to c),
 * a→d (no strength → no weight), d→e 0.9. Expected:
 * <ul>
 *   <li>b: 0.5 (single hop)</li>
 *   <li>c: max(a→b→c = 0.5·0.8 = 0.4, a→c = 0.3) = 0.4</li>
 *   <li>d: absent — its only path a→d has no weight (null propagates)</li>
 *   <li>e: absent — a→d→e includes the unweighted a→d hop</li>
 * </ul>
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WeightedDependencyPathNeo4jTest {

    private static final String PROJECT_ID = "it-weighted-dep-path";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping weighted-dependency-path test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);
        repo.ensureSchema();

        List<BaseNode> nodes = List.of(
            skill("wd-a", "Skill A"), skill("wd-b", "Skill B"), skill("wd-c", "Skill C"),
            skill("wd-d", "Skill D"), skill("wd-e", "Skill E")
        );
        List<BaseEdge> edges = List.of(
            new SkillRelationEdge("DEPENDS_ON", "wd-a", "wd-b", "a->b", "0.5"),
            new SkillRelationEdge("DEPENDS_ON", "wd-b", "wd-c", "b->c", "0.8"),
            new SkillRelationEdge("DEPENDS_ON", "wd-a", "wd-c", "a->c", "0.3"),
            new SkillRelationEdge("DEPENDS_ON", "wd-a", "wd-d", "a->d unweighted", null),
            new SkillRelationEdge("DEPENDS_ON", "wd-d", "wd-e", "d->e", "0.9")
        );
        assertEquals(5, repo.importNodes(nodes, PROJECT_ID));
        assertEquals(5, repo.importEdges(edges, PROJECT_ID));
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
    void weightsDecayMultiplicativelyAndStrongestPathWins() {
        Map<String, Object> result = repo.findSkillDependencies("wd-a", 5, PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) result.get("nodes");

        assertEquals(0.5, pathStrength(nodes, "wd-b"), 1e-9, "single hop a→b = 0.5");
        assertEquals(0.4, pathStrength(nodes, "wd-c"), 1e-9,
            "max(a→b→c = 0.4, a→c = 0.3) = 0.4 — strongest path wins");
    }

    @Test
    void unweightedHopYieldsNoPathStrength() {
        Map<String, Object> result = repo.findSkillDependencies("wd-a", 5, PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) result.get("nodes");

        // d and e are reachable (still returned as dependency nodes) but have no computable strength.
        assertNotNull(node(nodes, "wd-d"), "d is still a dependency node");
        assertNotNull(node(nodes, "wd-e"), "e is still a dependency node");
        assertFalse(node(nodes, "wd-d").containsKey("pathStrength"),
            "a→d has no weight → null propagates → no pathStrength");
        assertFalse(node(nodes, "wd-e").containsKey("pathStrength"),
            "a→d→e includes the unweighted a→d hop → no pathStrength");
    }

    private static double pathStrength(List<Map<String, Object>> nodes, String id) {
        Object ps = node(nodes, id).get("pathStrength");
        assertNotNull(ps, "expected a pathStrength on " + id);
        return ((Number) ps).doubleValue();
    }

    private static Map<String, Object> node(List<Map<String, Object>> nodes, String id) {
        return nodes.stream()
            .filter(n -> id.equals(String.valueOf(n.get("id"))))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no node with id " + id + " in " + nodes));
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
