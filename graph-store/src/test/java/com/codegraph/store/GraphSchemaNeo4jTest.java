package com.codegraph.store;

import com.codegraph.model.BaseNode;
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
 * Connectivity-gated integration test for the graph-DB modeling foundation (skips when no Neo4j
 * is reachable). Proves three things end-to-end against a live database:
 *
 * <ul>
 *   <li>{@code ensureSchema()} provisions the composite {@code (projectId, id)} uniqueness
 *       constraint and the {@code (projectId, type)} index, idempotently.</li>
 *   <li>Node identity is the composite {@code (projectId, id)}: the same id imported under two
 *       different projects yields two <em>distinct</em> nodes (no cross-project collision).</li>
 *   <li>Imported nodes carry their per-type secondary label (e.g. {@code :Skill}) in addition to
 *       {@code :CodeNode}, and re-import is idempotent.</li>
 * </ul>
 *
 * <p>Point at a DB via {@code NEO4J_TEST_URI} / {@code NEO4J_TEST_USER} / {@code NEO4J_TEST_PASSWORD}
 * (defaults: bolt://localhost:7687, neo4j/password). Everything is scoped to throwaway project ids
 * and cleaned up afterwards.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GraphSchemaNeo4jTest {

    private static final String PROJECT_A = "it-schema-projA";
    private static final String PROJECT_B = "it-schema-projB";
    private static final String SHARED_ID = "shared-skill";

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
        repo.deleteProject(PROJECT_A);
        repo.deleteProject(PROJECT_B);

        repo.ensureSchema();

        // Same id under two different projects — must NOT collide.
        List<BaseNode> a = List.of(skill(SHARED_ID, "Skill in A"));
        List<BaseNode> b = List.of(skill(SHARED_ID, "Skill in B"));
        repo.importNodes(a, PROJECT_A);
        repo.importNodes(b, PROJECT_B);
        // Idempotency: re-import A's node — should MERGE onto the same node, not duplicate.
        repo.importNodes(a, PROJECT_A);
    }

    @AfterAll
    void tearDown() {
        if (connected && repo != null) {
            repo.deleteProject(PROJECT_A);
            repo.deleteProject(PROJECT_B);
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void ensureSchemaCreatesCompositeConstraintAndIndex() {
        try (Session session = client.session()) {
            boolean hasConstraint = session.executeRead(tx ->
                tx.run("SHOW CONSTRAINTS YIELD name WHERE name = 'codenode_identity' RETURN count(*) AS c")
                    .single().get("c").asLong() > 0);
            assertTrue(hasConstraint, "codenode_identity uniqueness constraint must exist");

            boolean hasIndex = session.executeRead(tx ->
                tx.run("SHOW INDEXES YIELD name WHERE name = 'codenode_project_type' RETURN count(*) AS c")
                    .single().get("c").asLong() > 0);
            assertTrue(hasIndex, "codenode_project_type index must exist");

            boolean hasNameIndex = session.executeRead(tx ->
                tx.run("SHOW INDEXES YIELD name WHERE name = 'codenode_name' RETURN count(*) AS c")
                    .single().get("c").asLong() > 0);
            assertTrue(hasNameIndex, "codenode_name index must exist (backs ORDER BY n.name)");
        }
    }

    @Test
    void searchIsCaseInsensitive() {
        // The node was imported as "Skill in A"; searching with a differently-cased needle
        // ("SKILL IN") must still find it now that CONTAINS folds case on both sides.
        List<Map<String, Object>> upper = repo.searchNodes("SKILL IN", 10, PROJECT_A);
        assertTrue(upper.stream().anyMatch(n -> SHARED_ID.equals(n.get("id"))),
            "upper-cased query must match the mixed-case name (case-insensitive search)");

        List<Map<String, Object>> lower = repo.searchNodes("skill in", 10, PROJECT_A);
        assertTrue(lower.stream().anyMatch(n -> SHARED_ID.equals(n.get("id"))),
            "lower-cased query must match the mixed-case name too");
    }

    @Test
    void sameIdAcrossProjectsYieldsTwoDistinctNodes() {
        try (Session session = client.session()) {
            long count = session.executeRead(tx ->
                tx.run("MATCH (n:CodeNode {id: $id}) WHERE n.projectId IN [$a, $b] RETURN count(n) AS c",
                        org.neo4j.driver.Values.parameters("id", SHARED_ID, "a", PROJECT_A, "b", PROJECT_B))
                    .single().get("c").asLong());
            assertEquals(2L, count, "same id under two projects must be two distinct nodes (composite identity)");

            // And each project sees exactly one — re-import did not duplicate.
            long inA = session.executeRead(tx ->
                tx.run("MATCH (n:CodeNode {id: $id, projectId: $p}) RETURN count(n) AS c",
                        org.neo4j.driver.Values.parameters("id", SHARED_ID, "p", PROJECT_A))
                    .single().get("c").asLong());
            assertEquals(1L, inA, "re-import under the same project must be idempotent (no duplicate)");
        }
    }

    @Test
    void importedNodesCarrySecondaryTypeLabel() {
        try (Session session = client.session()) {
            long skillLabelled = session.executeRead(tx ->
                tx.run("MATCH (n:Skill {id: $id, projectId: $p}) RETURN count(n) AS c",
                        org.neo4j.driver.Values.parameters("id", SHARED_ID, "p", PROJECT_A))
                    .single().get("c").asLong());
            assertEquals(1L, skillLabelled, "imported Skill node must carry the :Skill secondary label");
        }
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
