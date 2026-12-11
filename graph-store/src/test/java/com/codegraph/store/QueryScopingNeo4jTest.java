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
 * Connectivity-gated integration test proving the <em>query-layer {@code projectId} scoping</em>
 * (skips when no Neo4j is reachable). Once knowledge bases can be cross-linked
 * ({@code crossKb=true} edges between {@code :CodeNode}s in different libraries), any multi-hop
 * read that anchors a node by {@code id} alone will happily traverse across that cross-KB edge and
 * return nodes from the <em>wrong</em> library. This test pins down the fix:
 *
 * <ul>
 *   <li><b>Scoped</b> (a {@code projectId} is supplied): traversals stay inside the library — the
 *       cross-KB neighbour is never returned, and there is no in-library path to it.</li>
 *   <li><b>Global</b> ({@code projectId == null}): behaviour is unchanged — the cross-KB neighbour
 *       is reachable, so existing callers that omit the parameter keep seeing the whole graph.</li>
 * </ul>
 *
 * <p>Topology: KB&nbsp;A holds {@code a1 -[:DEPENDS_ON]-> a2}; KB&nbsp;B holds {@code b1}; a single
 * cross-KB {@code a1 -[:DEPENDS_ON]-> b1} edge bridges them. The cross-KB edge deliberately reuses
 * {@code DEPENDS_ON} so it would pollute both the generic neighbour walk and the typed
 * skill-dependency walk if scoping were absent.
 *
 * <p>Point at a DB via {@code NEO4J_TEST_URI} / {@code NEO4J_TEST_USER} / {@code NEO4J_TEST_PASSWORD}
 * (defaults: bolt://localhost:7687, neo4j/password). Everything is scoped to throwaway project ids.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QueryScopingNeo4jTest {

    private static final String KB_A = "it-scope-projA";
    private static final String KB_B = "it-scope-projB";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping query-scoping test");
        repo = new GraphRepository(client);
        repo.deleteProject(KB_A);
        repo.deleteProject(KB_B);
        repo.ensureSchema();

        // KB A: a1 -[:DEPENDS_ON]-> a2 (the only intra-KB edge). Plus a "dup" node whose id also
        // exists in KB B — exercises single-node-op id-ambiguity under composite (projectId, id).
        repo.importNodes(List.of(skill("a1", "A One"), skill("a2", "A Two"), skill("dup", "Dup in A")), KB_A);
        repo.importEdges(List.of(new BaseEdge("DEPENDS_ON", "a1", "a2")), KB_A);
        // KB B: b1, the cross-KB leakage target; and the same "dup" id, a distinct node.
        repo.importNodes(List.of(skill("b1", "B One"), skill("dup", "Dup in B")), KB_B);
        // Bridge: a1 -[:DEPENDS_ON]-> b1 across libraries. Same rel type as the intra-KB edge so it
        // would be picked up by both the neighbour walk and the typed dependency walk if unscoped.
        Map<String, Object> link =
            repo.linkNodesAcrossKnowledgeBases(KB_A, "a1", KB_B, "b1", "DEPENDS_ON", "bridge");
        assertNotNull(link, "cross-KB bridge edge must be created for the test to be meaningful");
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
    void scopedNeighborsStayInsideLibrary() {
        Map<String, Object> scoped = repo.findNeighbors("a1", 3, KB_A);
        assertTrue(containsId(scoped, "nodes", "a2"), "in-library neighbour a2 must be present");
        assertFalse(containsId(scoped, "nodes", "b1"),
            "scoped neighbour walk must NOT cross the cross-KB edge into b1");
    }

    @Test
    void globalNeighborsStillSeeCrossKbEdge() {
        Map<String, Object> global = repo.findNeighbors("a1", 3, null);
        assertTrue(containsId(global, "nodes", "b1"),
            "global (unscoped) neighbour walk must still reach the cross-KB neighbour b1");
    }

    @Test
    void scopedShortestPathHasNoCrossKbRoute() {
        Map<String, Object> scoped = repo.findShortestPath("a1", "b1", KB_A);
        @SuppressWarnings("unchecked")
        List<Object> nodes = (List<Object>) scoped.get("nodes");
        assertTrue(nodes == null || nodes.isEmpty(),
            "there must be no in-library path from a1 to the other library's b1");
    }

    @Test
    void globalShortestPathTraversesCrossKbEdge() {
        Map<String, Object> global = repo.findShortestPath("a1", "b1", null);
        assertTrue(containsId(global, "nodes", "b1"),
            "global shortest path must traverse the cross-KB edge to reach b1");
    }

    @Test
    void scopedSkillDependenciesExcludeCrossKbTarget() {
        Map<String, Object> scoped = repo.findSkillDependencies("a1", 5, KB_A);
        assertEquals(1L, ((Number) scoped.get("totalDependencies")).longValue(),
            "scoped DEPENDS_ON closure of a1 is only a2: " + scoped.get("summary"));
        assertTrue(containsId(scoped, "nodes", "a2"), "in-library dependency a2 must be present");
        assertFalse(containsId(scoped, "nodes", "b1"),
            "scoped dependency walk must NOT follow the cross-KB DEPENDS_ON edge into b1");
    }

    @Test
    void globalSkillDependenciesIncludeCrossKbTarget() {
        Map<String, Object> global = repo.findSkillDependencies("a1", 5, null);
        assertTrue(containsId(global, "nodes", "b1"),
            "global dependency walk must follow the cross-KB DEPENDS_ON edge into b1");
    }

    @Test
    void scopedFindNodeByIdResolvesTheRightKbForADuplicatedId() {
        Map<String, Object> inA = repo.findNodeById("dup", KB_A).orElseThrow();
        assertEquals("Dup in A", inA.get("name"), "scoped lookup must return KB A's node for the shared id");

        Map<String, Object> inB = repo.findNodeById("dup", KB_B).orElseThrow();
        assertEquals("Dup in B", inB.get("name"), "scoped lookup must return KB B's node for the shared id");
    }

    @Test
    void scopedRenameTouchesOnlyTheTargetKbsNode() {
        assertTrue(repo.renameNode("dup", "Renamed in A", KB_A), "rename must hit the KB A node");

        assertEquals("Renamed in A", repo.findNodeById("dup", KB_A).orElseThrow().get("displayName"),
            "KB A's dup must carry the new display name");
        assertNull(repo.findNodeById("dup", KB_B).orElseThrow().get("displayName"),
            "KB B's same-id node must be untouched by a KB-A-scoped rename");
    }

    @Test
    void scopedAnnotateTouchesOnlyTheTargetKbsNode() {
        assertTrue(repo.annotateNode("dup", "risk", "high", KB_B), "annotate must hit the KB B node");

        assertEquals("high", repo.findNodeById("dup", KB_B).orElseThrow().get("annotation_risk"),
            "KB B's dup must carry the annotation");
        assertNull(repo.findNodeById("dup", KB_A).orElseThrow().get("annotation_risk"),
            "KB A's same-id node must be untouched by a KB-B-scoped annotate");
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

    private static SkillNode skill(String id, String name) {
        return new SkillNode(id, name, name + " description", "test-category",
            "1.0", List.of(), List.of(), null, "it");
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v;
    }
}
