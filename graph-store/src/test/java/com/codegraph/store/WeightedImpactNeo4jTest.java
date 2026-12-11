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
 * Connectivity-gated proof that {@code findSkillImpact} is now weight-aware: each {@code edgeBreakdown}
 * entry surfaces, alongside the existing {@code usageCount}, how many of that edge type carry a canonical
 * {@code weight} ({@code weightedCount}), their {@code totalWeight} and {@code avgWeight}; and the response
 * carries an aggregate {@code weightedEdgeCount} / {@code totalEdgeWeight} "blast mass". Also proves the
 * over-count fix: {@code usageCount} is now distinct edges, not path-multiplied occurrences. Skips when no
 * Neo4j is reachable.
 *
 * <p>Topology (impact traverses ALL relationship types, undirected): from anchor {@code wi-a} —
 * a-[:DEPENDS_ON "strong"]→b (w=1.0), b-[:DEPENDS_ON "0.5"]→c (w=0.5), a-[:DEPENDS_ON, no strength]→d
 * (no weight), a-[:USES_TOOL]→t (USES_TOOL has no strength → no weight). The two-hop path a→b→c makes the
 * a→b edge appear on multiple paths; distinct-edge counting must still report exactly one DEPENDS_ON×3.
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WeightedImpactNeo4jTest {

    private static final String PROJECT_ID = "it-weighted-impact";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping weighted-impact test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);
        repo.ensureSchema();

        List<BaseNode> nodes = List.of(
            skill("wi-a", "Skill A"), skill("wi-b", "Skill B"), skill("wi-c", "Skill C"),
            skill("wi-d", "Skill D"), skill("wi-t", "Tool T")
        );
        List<BaseEdge> edges = List.of(
            new SkillRelationEdge("DEPENDS_ON", "wi-a", "wi-b", "a->b", "strong"), // w=1.0
            new SkillRelationEdge("DEPENDS_ON", "wi-b", "wi-c", "b->c", "0.5"),     // w=0.5
            new SkillRelationEdge("DEPENDS_ON", "wi-a", "wi-d", "a->d", null),       // no weight
            new SkillRelationEdge("USES_TOOL", "wi-a", "wi-t", "a uses t", null)     // no weight
        );
        assertEquals(5, repo.importNodes(nodes, PROJECT_ID));
        assertEquals(4, repo.importEdges(edges, PROJECT_ID));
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
    void edgeBreakdownSurfacesPerTypeWeightStats() {
        Map<String, Object> result = repo.findSkillImpact("wi-a", 5, PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> breakdown = (List<Map<String, Object>>) result.get("edgeBreakdown");

        Map<String, Object> dependsOn = byEdgeType(breakdown, "DEPENDS_ON");
        // 3 distinct DEPENDS_ON edges (a→b, b→c, a→d) — NOT path-multiplied.
        assertEquals(3L, ((Number) dependsOn.get("usageCount")).longValue(),
            "usageCount must be distinct edges, not path-multiplied occurrences");
        // 2 of them carry a weight (a→b=1.0, b→c=0.5); a→d has none.
        assertEquals(2L, ((Number) dependsOn.get("weightedCount")).longValue());
        assertEquals(1.5, ((Number) dependsOn.get("totalWeight")).doubleValue(), 1e-9);
        assertEquals(0.75, ((Number) dependsOn.get("avgWeight")).doubleValue(), 1e-9,
            "avg over weighted edges only = (1.0+0.5)/2");

        Map<String, Object> usesTool = byEdgeType(breakdown, "USES_TOOL");
        assertEquals(1L, ((Number) usesTool.get("usageCount")).longValue());
        assertEquals(0L, ((Number) usesTool.get("weightedCount")).longValue());
        assertEquals(0.0, ((Number) usesTool.get("totalWeight")).doubleValue(), 1e-9);
        assertFalse(usesTool.containsKey("avgWeight"),
            "no weighted edge of this type → avgWeight omitted (no fabricated default)");
    }

    @Test
    void responseCarriesAggregateWeightedBlastMass() {
        Map<String, Object> result = repo.findSkillImpact("wi-a", 5, PROJECT_ID);
        // Only the 2 weighted DEPENDS_ON edges contribute: count 2, mass 1.0+0.5 = 1.5.
        assertEquals(2L, ((Number) result.get("weightedEdgeCount")).longValue());
        assertEquals(1.5, ((Number) result.get("totalEdgeWeight")).doubleValue(), 1e-9);
    }

    private static Map<String, Object> byEdgeType(List<Map<String, Object>> items, String edgeType) {
        return items.stream()
            .filter(e -> edgeType.equals(String.valueOf(e.get("edgeType"))))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no edgeBreakdown entry for " + edgeType + " in " + items));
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
