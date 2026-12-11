package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.nodes.SkillNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.neo4j.driver.Session;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Connectivity-gated integration test for the <em>knowledge-base layer</em> of the graph model
 * (skips when no Neo4j is reachable). Proves, against a live database, that a knowledge base is a
 * first-class citizen and that libraries can be related to each other:
 *
 * <ul>
 *   <li>Each imported knowledge base gets a {@code :Project} hub that owns its nodes via
 *       {@code CONTAINS}, and the {@code project_id} uniqueness constraint exists.</li>
 *   <li>Two knowledge bases can be linked with a typed {@code (:Project)-[:TYPE]->(:Project)}
 *       relationship, queryable in both directions.</li>
 *   <li>Nodes in different knowledge bases can be cross-linked ({@code crossKb=true}) without
 *       polluting either library's single-KB edge statistics.</li>
 *   <li>{@code deleteProject} DETACH-deletes the hub along with its CONTAINS/relationship edges.</li>
 * </ul>
 *
 * <p>Point at a DB via {@code NEO4J_TEST_URI} / {@code NEO4J_TEST_USER} / {@code NEO4J_TEST_PASSWORD}
 * (defaults: bolt://localhost:7687, neo4j/password). Everything is scoped to throwaway project ids.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KnowledgeBaseGraphNeo4jTest {

    private static final String KB_A = "it-kb-projA";
    private static final String KB_B = "it-kb-projB";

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
        repo.deleteProject(KB_A);
        repo.deleteProject(KB_B);

        repo.ensureSchema();

        // KB A: two skills + one intra-KB edge between them.
        repo.importNodes(List.of(skill("a1", "A One"), skill("a2", "A Two")), KB_A);
        repo.importEdges(List.of(new BaseEdge("DEPENDS_ON", "a1", "a2")), KB_A);
        // KB B: one skill.
        repo.importNodes(List.of(skill("b1", "B One")), KB_B);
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
    void projectConstraintExistsAndHubOwnsNodes() {
        try (Session session = client.session()) {
            boolean hasConstraint = session.executeRead(tx ->
                tx.run("SHOW CONSTRAINTS YIELD name WHERE name = 'project_id' RETURN count(*) AS c")
                    .single().get("c").asLong() > 0);
            assertTrue(hasConstraint, "project_id uniqueness constraint must exist");

            // The hub CONTAINS every node in its knowledge base.
            long contained = session.executeRead(tx ->
                tx.run("MATCH (p:Project {id: $id})-[:CONTAINS]->(n:CodeNode) RETURN count(n) AS c",
                        org.neo4j.driver.Values.parameters("id", KB_A))
                    .single().get("c").asLong());
            assertEquals(2L, contained, "hub must CONTAIN all nodes of its knowledge base");
        }
    }

    @Test
    void knowledgeBasesCanBeLinkedBidirectionally() {
        repo.linkKnowledgeBases(KB_A, KB_B, "EXTENDS", "A extends B");

        List<Map<String, Object>> fromA = repo.getKnowledgeBaseRelations(KB_A);
        assertEquals(1, fromA.size(), "KB A must see one relation");
        assertEquals("outgoing", fromA.get(0).get("direction"));
        assertEquals("EXTENDS", fromA.get(0).get("relType"));
        assertEquals(KB_B, fromA.get(0).get("otherId"));

        List<Map<String, Object>> fromB = repo.getKnowledgeBaseRelations(KB_B);
        assertEquals(1, fromB.size(), "KB B must see the same relation, incoming");
        assertEquals("incoming", fromB.get(0).get("direction"));
        assertEquals(KB_A, fromB.get(0).get("otherId"));

        assertTrue(repo.unlinkKnowledgeBases(KB_A, KB_B, null), "unlink should remove the relation");
        assertEquals(0, repo.getKnowledgeBaseRelations(KB_A).size(), "relation should be gone after unlink");
    }

    @Test
    void crossKbLinkDoesNotPolluteSingleKbStats() {
        // Baseline: KB A has exactly its one intra-KB edge.
        long edgesBefore = totalEdges(repo.getStats(KB_A));
        assertEquals(1L, edgesBefore, "KB A starts with one intra-KB edge");

        Map<String, Object> link = repo.linkNodesAcrossKnowledgeBases(KB_A, "a1", KB_B, "b1", "RELATES_TO", "x");
        assertNotNull(link, "cross-KB link between two existing nodes must succeed");
        assertEquals(Boolean.TRUE, link.get("crossKb"));

        // The cross-KB edge must NOT count toward KB A's single-KB edge stats.
        long edgesAfter = totalEdges(repo.getStats(KB_A));
        assertEquals(edgesBefore, edgesAfter, "cross-KB edge must not pollute single-KB edge stats");

        List<Map<String, Object>> links = repo.getCrossKbLinks(KB_A);
        assertEquals(1, links.size(), "getCrossKbLinks must surface the cross-KB edge");
        assertEquals(KB_B, links.get(0).get("otherProjectId"));
    }

    @Test
    void linkAcrossKnowledgeBasesReturnsNullForMissingEndpoint() {
        assertNull(repo.linkNodesAcrossKnowledgeBases(KB_A, "ghost", KB_B, "b1", "RELATES_TO", null),
            "missing endpoint must yield null (controller maps to 404)");
    }

    @Test
    void deleteProjectDetachDeletesHub() {
        String kbC = "it-kb-projC";
        repo.deleteProject(kbC);
        repo.importNodes(List.of(skill("c1", "C One")), kbC);
        repo.linkKnowledgeBases(kbC, KB_A, "DEPENDS_ON", "c depends a");

        // Hub exists and carries edges (CONTAINS + DEPENDS_ON) — DETACH DELETE must still remove it.
        repo.deleteProject(kbC);
        try (Session session = client.session()) {
            long hubs = session.executeRead(tx ->
                tx.run("MATCH (p:Project {id: $id}) RETURN count(p) AS c",
                        org.neo4j.driver.Values.parameters("id", kbC))
                    .single().get("c").asLong());
            assertEquals(0L, hubs, "deleteProject must DETACH DELETE the hub even with edges attached");
        }
    }

    @SuppressWarnings("unchecked")
    private static long totalEdges(Map<String, Object> stats) {
        Object total = stats.get("totalEdges");
        return total instanceof Number ? ((Number) total).longValue() : 0L;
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
