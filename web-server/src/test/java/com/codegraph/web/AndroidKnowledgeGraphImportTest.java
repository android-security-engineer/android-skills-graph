package com.codegraph.web;

import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphRepository;
import com.codegraph.store.Neo4jClient;
import com.skillsgraph.importer.SkillImporter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.io.ClassPathResource;

import java.io.File;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Connectivity-gated end-to-end test of the shipped Android knowledge-graph dataset
 * ({@code seed/android-knowledge-graph.json}) against a live Neo4j (skips when none reachable).
 *
 * <p>Runs the real pipeline — {@link SkillImporter} parse → {@link GraphRepository#importNodes}/
 * {@link GraphRepository#importEdges importEdges} → typed skill-relation queries — on the actual
 * deliverable data, without the Spring context (so it does not require the relational DB that
 * {@code Project}/{@code ImportJob} JPA entities use). This is the highest-fidelity proof that the
 * dataset imports and that {@code DEPENDS_ON}/{@code COMPLEMENTS}/{@code CONFLICTS_WITH} queries
 * return real results.
 *
 * <p>Override the target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to a throwaway project, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AndroidKnowledgeGraphImportTest {

    private static final String PROJECT_ID = "it-android-kg";

    private Neo4jClient client;
    private GraphRepository repo;
    private boolean connected;

    @BeforeAll
    void setUp() throws Exception {
        String uri = envOrDefault("NEO4J_TEST_URI", "bolt://localhost:7687");
        String user = envOrDefault("NEO4J_TEST_USER", "neo4j");
        String password = envOrDefault("NEO4J_TEST_PASSWORD", "password");
        try {
            client = new Neo4jClient(uri, user, password);
            connected = client.verifyConnectivity();
        } catch (Exception e) {
            connected = false;
        }
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping end-to-end import test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);

        File seed = new ClassPathResource("seed/android-knowledge-graph.json").getFile();
        SkillGraph graph = new SkillImporter().importFromFile(seed, PROJECT_ID);
        int nodes = repo.importNodes(graph.nodes(), PROJECT_ID);
        int edges = repo.importEdges(graph.edges(), PROJECT_ID);
        assertTrue(nodes >= 80, "expected the full dataset's nodes to import, got " + nodes);
        assertTrue(edges >= 80, "expected the full dataset's edges to import, got " + edges);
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
    void statsReflectImportedKnowledgeGraph() {
        Map<String, Object> stats = repo.getStats(PROJECT_ID);
        long totalNodes = ((Number) stats.get("totalNodes")).longValue();
        long totalEdges = ((Number) stats.get("totalEdges")).longValue();
        // Lower bound: the bundled KB grows over time (scripts/build_android_re_kb.py). ~145 nodes today.
        assertTrue(totalNodes >= 140L, "expected the full knowledge base to import, got " + totalNodes + " nodes");
        assertTrue(totalEdges >= 120, "expected a richly connected graph, got " + totalEdges + " edges");
    }

    @Test
    void deepTransitiveDependencyChainResolves() {
        // unpacking -> dynamic-frida -> static-analysis-jadx -> {android-manifest, smali-bytecode}
        //          -> native-jni;  several of those -> android-fundamentals
        Map<String, Object> deps = repo.findSkillDependencies("Skill:skill:unpacking", 6, PROJECT_ID);
        long total = ((Number) deps.get("totalDependencies")).longValue();
        assertTrue(total >= 6,
            "unpacking should have a deep transitive DEPENDS_ON closure, got " + total + ": " + deps.get("summary"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) deps.get("nodes");
        boolean reachesFundamentals = nodes.stream()
            .anyMatch(n -> "Skill:skill:android-fundamentals".equals(n.get("id")));
        assertTrue(reachesFundamentals,
            "transitive closure of unpacking should reach android-fundamentals via the dev/RE bridge");
    }

    @Test
    void complementsRelationIsUndirectedAcrossDevAndRe() {
        // dynamic-frida COMPLEMENTS smali-bytecode (outgoing); native-jni / protocol-analysis /
        // adb-tooling COMPLEMENTS dynamic-frida (incoming). The query is direction-agnostic.
        Map<String, Object> result = repo.findSkillComplements("Skill:skill:dynamic-frida", PROJECT_ID);
        long total = ((Number) result.get("total")).longValue();
        assertTrue(total >= 3,
            "dynamic-frida should be complemented by several skills (undirected), got " + total);
    }

    @Test
    void conflictRelationsAreQueryable() {
        // app-hardening CONFLICTS_WITH static-analysis-jadx (outgoing);
        // unpacking CONFLICTS_WITH app-hardening (incoming).
        Map<String, Object> result = repo.findSkillConflicts("Skill:skill:app-hardening", PROJECT_ID);
        long total = ((Number) result.get("total")).longValue();
        assertTrue(total >= 2, "app-hardening should conflict with at least 2 skills, got " + total);
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v;
    }
}
