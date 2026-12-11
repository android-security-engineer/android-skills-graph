package com.codegraph.store;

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
 * Connectivity-gated integration test for the fine-grained node/edge <b>CRUD</b> write layer
 * ({@link GraphRepository#upsertNode}/{@link GraphRepository#deleteNode upsertEdge}/
 * {@code upsertEdge}/{@code deleteEdge}) that powers the "库需要支持更新" story — the human GUI,
 * MCP tools and Claude skills all funnel through it. Skips cleanly when no Neo4j is reachable.
 *
 * <p>Proves: single-node upsert creates then updates on the composite {@code (projectId, id)}
 * identity (with the per-type label + CONTAINS wiring), edge upsert refuses to fabricate a phantom
 * endpoint (missing node → {@code null}), free-form {@code strength} is normalized to a numeric
 * {@code weight}, symmetric-type deletion is direction-agnostic, and hub counts stay in sync.
 *
 * <p>Point at a DB via {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NodeEdgeCrudNeo4jTest {

    private static final String KB = "it-crud-kb";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping node/edge CRUD test");
        repo = new GraphRepository(client);
        repo.deleteProject(KB);
        repo.ensureSchema();
        // Two seed nodes to hang edges off of.
        repo.importNodes(List.of(skill("src", "Source"), skill("dst", "Dest")), KB);
    }

    @AfterAll
    void tearDown() {
        if (connected && repo != null) {
            repo.deleteProject(KB);
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void upsertNodeCreatesThenUpdates() {
        Map<String, Object> created = repo.upsertNode(KB, "crud-n1", "Skill",
            Map.of("name", "Fresh Node", "description", "v1"));
        assertEquals("crud-n1", created.get("id"));
        assertEquals("Fresh Node", created.get("name"));
        assertEquals(KB, created.get("projectId"), "scoped upsert must stamp the projectId");

        // Same (projectId, id) → update, not a second node.
        Map<String, Object> updated = repo.upsertNode(KB, "crud-n1", "Skill",
            Map.of("name", "Renamed Node", "description", "v2"));
        assertEquals("Renamed Node", updated.get("name"));
        assertEquals("v2", updated.get("description"));

        Map<String, Object> fetched = repo.findNodeById("crud-n1", KB).orElseThrow();
        assertEquals("Renamed Node", fetched.get("name"), "upsert on same id must mutate in place");
    }

    @Test
    void upsertNodeIsContainedByHubAndCounted() {
        long before = nodeCount();
        repo.upsertNode(KB, "crud-contained", "Concept", Map.of("name", "Contained"));
        assertEquals(before + 1, nodeCount(), "hub nodeCount must reflect the new node");
        // The CONTAINS wiring means the node is discoverable inside its KB.
        assertTrue(repo.findNodeById("crud-contained", KB).isPresent());
    }

    @Test
    void deleteNodeRemovesItAndReportsMiss() {
        repo.upsertNode(KB, "crud-doomed", "Skill", Map.of("name", "Doomed"));
        assertTrue(repo.deleteNode(KB, "crud-doomed"), "delete of an existing node returns true");
        assertTrue(repo.findNodeById("crud-doomed", KB).isEmpty(), "node must be gone");
        assertFalse(repo.deleteNode(KB, "crud-doomed"), "second delete (miss) returns false → 404 upstream");
    }

    @Test
    void upsertEdgeNormalizesStrengthToWeight() {
        Map<String, Object> edge = repo.upsertEdge(KB, "src", "dst", "DEPENDS_ON",
            Map.of("strength", "strong", "description", "core dep"));
        assertNotNull(edge, "edge between two existing nodes must be created");
        assertEquals("DEPENDS_ON", edge.get("type"));
        assertEquals(1.0, ((Number) edge.get("weight")).doubleValue(), 1e-9,
            "ordinal 'strong' must normalize to weight 1.0");
        assertEquals("strong", edge.get("strength"), "raw strength is preserved alongside weight");
    }

    @Test
    void upsertEdgeWithMissingEndpointReturnsNull() {
        Map<String, Object> edge = repo.upsertEdge(KB, "src", "does-not-exist", "DEPENDS_ON", Map.of());
        assertNull(edge, "edge to a non-existent node must NOT fabricate a phantom node → null (404 upstream)");
        assertTrue(repo.findNodeById("does-not-exist", KB).isEmpty(), "no phantom node was created");
    }

    @Test
    void deleteDirectedEdgeIsDirectionSensitive() {
        repo.upsertEdge(KB, "src", "dst", "EXTENDS", Map.of());
        // Wrong direction on a directed type deletes nothing.
        assertFalse(repo.deleteEdge(KB, "dst", "src", "EXTENDS"),
            "directed EXTENDS must not be deleted from the reverse direction");
        assertTrue(repo.deleteEdge(KB, "src", "dst", "EXTENDS"), "correct direction deletes the edge");
    }

    @Test
    void deleteSymmetricEdgeIsDirectionAgnostic() {
        // Stored src→dst, but COMPLEMENTS is symmetric — delete from the reverse direction must work.
        repo.upsertEdge(KB, "src", "dst", "COMPLEMENTS", Map.of("strength", "0.7"));
        assertTrue(repo.deleteEdge(KB, "dst", "src", "COMPLEMENTS"),
            "symmetric COMPLEMENTS must be deletable irrespective of stored direction");
        assertFalse(repo.deleteEdge(KB, "src", "dst", "COMPLEMENTS"), "already gone → false");
    }

    private long nodeCount() {
        Map<String, Object> stats = repo.getStats(KB);
        return ((Number) stats.get("totalNodes")).longValue();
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
