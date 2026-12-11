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
 * Connectivity-gated proof that the query layer honours {@link com.codegraph.model.edges.RelationSemantics
 * relation directional semantics} (skips when no Neo4j is reachable).
 *
 * <p>Topology — every edge is stored in <b>one</b> direction, all pointing <em>into</em> A:
 * <pre>
 *   A -[:DEPENDS_ON]-> B        (directed: A's own dependency)
 *   B -[:CONFLICTS_WITH]-> A    (symmetric, declared from B's side)
 *   B -[:COMPLEMENTS]-> A       (symmetric, declared from B's side)
 * </pre>
 *
 * <p>The interesting node is A, which is only ever the <em>target</em> of the two symmetric relations.
 * Before the fix {@code analyzeSkillCoverage} counted out-edges only, so A's conflict/complement counts
 * were a spurious {@code 0}. With symmetric relations matched undirected they are {@code 1}. Meanwhile
 * {@code DEPENDS_ON} must stay directed — A (the source) has depCount 1, B has depCount 0.
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RelationDirectionNeo4jTest {

    private static final String PROJECT_ID = "it-relation-direction";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping relation-direction test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);
        repo.ensureSchema();

        List<BaseNode> nodes = List.of(
            skill("rd-a", "Skill A"),
            skill("rd-b", "Skill B")
        );
        // All three edges point into A; only DEPENDS_ON originates from A.
        List<BaseEdge> edges = List.of(
            new BaseEdge("DEPENDS_ON", "rd-a", "rd-b"),
            new BaseEdge("CONFLICTS_WITH", "rd-b", "rd-a"),
            new BaseEdge("COMPLEMENTS", "rd-b", "rd-a")
        );
        assertEquals(2, repo.importNodes(nodes, PROJECT_ID));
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
    void symmetricConflictIsFoundFromEitherEndpoint() {
        // A only ever appears as the TARGET of the CONFLICTS_WITH edge — undirected match must still find B.
        Map<String, Object> fromA = repo.findSkillConflicts("rd-a", PROJECT_ID);
        assertEquals(1L, ((Number) fromA.get("total")).longValue(),
            "A is the target of B's conflict; symmetric query must surface it: " + fromA.get("summary"));

        Map<String, Object> fromB = repo.findSkillConflicts("rd-b", PROJECT_ID);
        assertEquals(1L, ((Number) fromB.get("total")).longValue(), "B declared the conflict");
    }

    @Test
    void symmetricComplementIsFoundFromEitherEndpoint() {
        Map<String, Object> fromA = repo.findSkillComplements("rd-a", PROJECT_ID);
        assertEquals(1L, ((Number) fromA.get("total")).longValue(),
            "A is the target of B's complement; symmetric query must surface it");

        Map<String, Object> fromB = repo.findSkillComplements("rd-b", PROJECT_ID);
        assertEquals(1L, ((Number) fromB.get("total")).longValue());
    }

    @Test
    void coverageCountsSymmetricRelationsUndirectedButDependsOnDirected() {
        Map<String, Object> coverage = repo.analyzeSkillCoverage(PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> skills = (List<Map<String, Object>>) coverage.get("skills");

        Map<String, Object> a = skills.stream().filter(s -> "rd-a".equals(s.get("id"))).findFirst().orElseThrow();
        Map<String, Object> b = skills.stream().filter(s -> "rd-b".equals(s.get("id"))).findFirst().orElseThrow();

        // Symmetric: both endpoints count the relation regardless of stored direction (the fix —
        // previously A would have reported 0 because it is only the target).
        assertEquals(1L, ((Number) a.get("conflictCount")).longValue(), "A must count the inbound conflict");
        assertEquals(1L, ((Number) b.get("conflictCount")).longValue());
        assertEquals(1L, ((Number) a.get("complementCount")).longValue(), "A must count the inbound complement");
        assertEquals(1L, ((Number) b.get("complementCount")).longValue());

        // Directed: DEPENDS_ON is the source's own dependency. A (source) = 1, B (target) = 0.
        assertEquals(1L, ((Number) a.get("dependencyCount")).longValue(), "A depends on B");
        assertEquals(0L, ((Number) b.get("dependencyCount")).longValue(),
            "DEPENDS_ON must stay directed — B is the target, not a dependant");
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
