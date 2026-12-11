package com.codegraph.store;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Connectivity-gated proof of the version-timeline model: {@code :Version} release nodes, per-version
 * {@code :Api} snapshots wired via {@code DEFINED_IN}, and cross-version evolution via
 * {@code EVOLVED_FROM} chains (skips when no Neo4j is reachable).
 *
 * <p>Topology — one product KB ({@code PROJECT_ID}) tracks two APIs across three versions:
 * <pre>
 *   v14 ──DEFINED_IN── Activity.onCreate@v14 ──EVOLVED_FROM── Activity.onCreate@v15 ──EVOLVED_FROM── Activity.onCreate@v16
 *   v15 ──DEFINED_IN── PackageManager.getInstalledPackages@v15 ──EVOLVED_FROM── @v16
 *   v16 ──DEFINED_IN── (both APIs)
 * </pre>
 * {@code getInstalledPackages} gains a signature (with a {@code weight} change edge); the other KB
 * {@code OTHER_PROJECT_ID} shadows the same {@code stableKey} with a v1-only snapshot, proving that
 * containment prevents cross-KB leakage.
 *
 * <p>Override target with {@code NEO4J_TEST_URI}/{@code NEO4J_TEST_USER}/{@code NEO4J_TEST_PASSWORD}
 * (defaults bolt://localhost:7687, neo4j/password). Scoped to throwaway projects, cleaned up after.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class VersionTimelineNeo4jTest {

    private static final String PROJECT_ID = "it-version-timeline";
    private static final String OTHER_PROJECT_ID = "it-version-timeline-other";

    private static final String CREATED_KEY = "android.app.Activity.onCreate";
    private static final String PACKAGES_KEY = "android.content.pm.PackageManager.getInstalledPackages";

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
        assumeTrue(connected, "No reachable Neo4j at " + uri + " — skipping version-timeline test");
        repo = new GraphRepository(client);
        repo.deleteProject(PROJECT_ID);
        repo.deleteProject(OTHER_PROJECT_ID);
        repo.ensureSchema();
        seedMainProject();
        seedOtherProject();
    }

    private void seedMainProject() {
        // Three release versions, oldest → newest.
        upsertVersion("Version:android:v14", "Android API 14", "14", "2011-10-18", PROJECT_ID);
        upsertVersion("Version:android:v15", "Android API 15", "15", "2011-12-09", PROJECT_ID);
        upsertVersion("Version:android:v16", "Android API 16", "16", "2012-06-27", PROJECT_ID);

        // Activity.onCreate: stable across all three versions (no signature change edge between 14→15).
        upsertApi("Api:android:Activity.onCreate@v14", CREATED_KEY, "Activity.onCreate",
            "(Bundle savedInstanceState) → void", "14", null, PROJECT_ID);
        upsertApi("Api:android:Activity.onCreate@v15", CREATED_KEY, "Activity.onCreate",
            "(Bundle savedInstanceState) → void", "14", null, PROJECT_ID);
        upsertApi("Api:android:Activity.onCreate@v16", CREATED_KEY, "Activity.onCreate",
            "(Bundle savedInstanceState) → void", "14", null, PROJECT_ID);

        // PackageManager.getInstalledPackages: signature changes at v16 (flags overload, old one deprecated).
        upsertApi("Api:android:pm:getInstalledPackages@v15", PACKAGES_KEY, "getInstalledPackages",
            "(int flags) → List<PackageInfo>", "15", "16", PROJECT_ID);
        upsertApi("Api:android:pm:getInstalledPackages@v16", PACKAGES_KEY, "getInstalledPackages",
            "(int flags) & (PackageInfoFlags flags) → List<PackageInfo>", "15", null, PROJECT_ID);

        // Ownership: every Api snapshot DEFINED_IN its version.
        defineIn("Api:android:Activity.onCreate@v14", "Version:android:v14", PROJECT_ID);
        defineIn("Api:android:Activity.onCreate@v15", "Version:android:v15", PROJECT_ID);
        defineIn("Api:android:Activity.onCreate@v16", "Version:android:v16", PROJECT_ID);
        defineIn("Api:android:pm:getInstalledPackages@v15", "Version:android:v15", PROJECT_ID);
        defineIn("Api:android:pm:getInstalledPackages@v16", "Version:android:v16", PROJECT_ID);

        // Evolution: each newer snapshot EVOLVED_FROM its predecessor; the v16 packages change
        // carries a description + weight (major = "1.0").
        evolveFrom("Api:android:Activity.onCreate@v15", "Api:android:Activity.onCreate@v14",
            "No signature change", null, PROJECT_ID);
        evolveFrom("Api:android:Activity.onCreate@v16", "Api:android:Activity.onCreate@v15",
            "No signature change", null, PROJECT_ID);
        evolveFrom("Api:android:pm:getInstalledPackages@v16", "Api:android:pm:getInstalledPackages@v15",
            "Added PackageInfoFlags overload; old flags-only variant deprecated", "1.0", PROJECT_ID);
    }

    private void seedOtherProject() {
        // A different knowledge base shadows the SAME stableKey — only extractable when scoped to it.
        upsertVersion("Version:other:v1", "Other v1", "1", "2020-01-01", OTHER_PROJECT_ID);
        upsertApi("Api:other:getInstalledPackages@v1", PACKAGES_KEY, "getInstalledPackages",
            "(int flags) → List<PackageInfo>", "1", null, OTHER_PROJECT_ID);
        defineIn("Api:other:getInstalledPackages@v1", "Version:other:v1", OTHER_PROJECT_ID);
    }

    private void upsertVersion(String id, String name, String version, String releasedAt, String projectId) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("name", name);
        props.put("version", version);
        props.put("product", "android");
        props.put("releasedAt", releasedAt);
        props.put("description", "Release " + version);
        repo.upsertNode(projectId, id, "Version", props);
    }

    private void upsertApi(String id, String stableKey, String name, String signature, String apiSince,
                           String deprecatedIn, String projectId) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("name", name);
        props.put("stableKey", stableKey);
        props.put("signature", signature);
        props.put("params", "[{name:a,type:T,required:true}]");
        props.put("apiSince", apiSince);
        if (deprecatedIn != null) {
            props.put("deprecatedIn", deprecatedIn);
        }
        repo.upsertNode(projectId, id, "Api", props);
    }

    private void defineIn(String apiId, String versionId, String projectId) {
        repo.upsertEdge(projectId, apiId, versionId, "DEFINED_IN", null);
    }

    private void evolveFrom(String toId, String fromId, String description, String strength, String projectId) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("description", description);
        if (strength != null) {
            props.put("strength", strength);
        }
        repo.upsertEdge(projectId, toId, fromId, "EVOLVED_FROM", props);
    }

    @AfterAll
    void tearDown() {
        if (connected && repo != null) {
            repo.deleteProject(PROJECT_ID);
            repo.deleteProject(OTHER_PROJECT_ID);
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void listVersionsOrdersOldestFirstScopedToProject() {
        Map<String, Object> result = repo.listVersions(PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> versions = (List<Map<String, Object>>) result.get("versions");
        assertEquals(3, versions.size(), result.get("summary").toString());
        assertEquals(List.of("Version:android:v14", "Version:android:v15", "Version:android:v16"),
            versions.stream().map(v -> v.get("id")).toList(), "must be ascending by numeric version");
        assertEquals("2011-10-18", versions.get(0).get("releasedAt"));
    }

    @Test
    void listVersionsIsolationFromOtherProjects() {
        Map<String, Object> scoped = repo.listVersions(PROJECT_ID);
        Map<String, Object> other = repo.listVersions(OTHER_PROJECT_ID);
        assertEquals(3, ((Number) scoped.get("total")).longValue());
        assertEquals(1, ((Number) other.get("total")).longValue(),
            "the other KB's single version must not leak in");
    }

    @Test
    void listVersionApisReturnsOnlyThatVersionsSurface() {
        Map<String, Object> v15 = repo.listVersionApis("Version:android:v15", PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> apis = (List<Map<String, Object>>) v15.get("apis");
        assertEquals(2, apis.size(), v15.get("summary").toString());
        Map<String, Object> packages = apis.stream().filter(a -> PACKAGES_KEY.equals(a.get("stableKey")))
            .findFirst().orElseThrow();
        assertEquals("16", packages.get("deprecatedIn"), "v15 snapshot is deprecated in v16");
        assertEquals("(int flags) → List<PackageInfo>", packages.get("signature"));
        // v16 does NOT contain the old deprecated variant anymore (it was superseded, not duplicated).
        Map<String, Object> v16 = repo.listVersionApis("Version:android:v16", PROJECT_ID);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> apis16 = (List<Map<String, Object>>) v16.get("apis");
        assertEquals(2, apis16.size(), v16.get("summary").toString());
        Map<String, Object> packages16 = apis16.stream().filter(a -> PACKAGES_KEY.equals(a.get("stableKey")))
            .findFirst().orElseThrow();
        assertNull(packages16.get("deprecatedIn"), "v16 snapshot is the active signature");
    }

    @Test
    void listVersionApisUnknownVersionReturnsNullVersionAndEmptyApis() {
        Map<String, Object> result = repo.listVersionApis("Version:android:v99", PROJECT_ID);
        assertNull(result.get("version"));
        assertEquals(0, ((Number) result.get("total")).longValue());
    }

    @Test
    void getApiTimelineTracesFullChainWithSignatureAndChangeMetadata() {
        Map<String, Object> timeline = repo.getApiTimeline(CREATED_KEY, PROJECT_ID);
        assertEquals(CREATED_KEY, timeline.get("stableKey"));
        assertEquals(3, ((Number) timeline.get("totalVersions")).longValue(), timeline.get("summary").toString());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) timeline.get("nodes");
        assertEquals(List.of("14", "15", "16"),
            nodes.stream().map(n -> String.valueOf(n.get("version"))).toList(),
            "ascending oldest → newest");
        // Signature + params survive onto every snapshot.
        assertTrue(nodes.stream().allMatch(n -> String.valueOf(n.get("signature")).contains("Bundle")));
        assertTrue(nodes.stream().allMatch(n -> n.get("params") != null));
        assertEquals("2011-10-18", nodes.get(0).get("releasedAt"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edges = (List<Map<String, Object>>) timeline.get("edges");
        assertEquals(2, edges.size(), "two EVOLVED_FROM hops between three snapshots");
        Map<String, Object> first = edges.get(0);
        assertEquals("Api:android:Activity.onCreate@v14", first.get("from"));
        assertEquals("Api:android:Activity.onCreate@v15", first.get("to"));
        assertEquals("No signature change", first.get("description"));
    }

    @Test
    void getApiTimelineSurfacesWeightOnChangeEdge() {
        Map<String, Object> timeline = repo.getApiTimeline(PACKAGES_KEY, PROJECT_ID);
        assertEquals(2, ((Number) timeline.get("totalVersions")).longValue(), timeline.get("summary").toString());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edges = (List<Map<String, Object>>) timeline.get("edges");
        assertEquals(1, edges.size());
        Map<String, Object> edge = edges.get(0);
        assertEquals("Added PackageInfoFlags overload; old flags-only variant deprecated", edge.get("description"));
        assertNotNull(edge.get("weight"), "strength 1.0 must normalize onto the edge as weight");
        assertEquals(1.0, ((Number) edge.get("weight")).doubleValue(), 1e-9);
        assertEquals("1.0", edge.get("strength"));
        // The deprecated-in marker travels with the older snapshot.
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) timeline.get("nodes");
        assertEquals("16", nodes.stream().filter(n -> "15".equals(String.valueOf(n.get("version"))))
            .findFirst().map(n -> n.get("deprecatedIn")).orElse(null));
    }

    @Test
    void getApiTimelineDoesNotLeakAcrossKnowledgeBases() {
        // Scoped to the empty-ish KB: the same stableKey exists there with its own 1-version timeline.
        Map<String, Object> other = repo.getApiTimeline(PACKAGES_KEY, OTHER_PROJECT_ID);
        assertEquals(1, ((Number) other.get("totalVersions")).longValue(), other.get("summary").toString());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) other.get("nodes");
        assertEquals("1", String.valueOf(nodes.get(0).get("version")));

        // Scoped to the main KB: the other KB's v1 snapshot must NOT appear.
        Map<String, Object> main = repo.getApiTimeline(PACKAGES_KEY, PROJECT_ID);
        assertEquals(2, ((Number) main.get("totalVersions")).longValue(), main.get("summary").toString());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mainNodes = (List<Map<String, Object>>) main.get("nodes");
        assertTrue(mainNodes.stream().noneMatch(n -> "1".equals(String.valueOf(n.get("version")))),
            "other KB's version-1 snapshot leaked into the main KB timeline");
    }

    @Test
    void getApiTimelineUnknownKeyReturnsEmptyTimeline() {
        Map<String, Object> result = repo.getApiTimeline("no.such.api", PROJECT_ID);
        assertEquals(0, ((Number) result.get("totalVersions")).longValue());
        assertEquals(0, ((List<?>) result.get("nodes")).size());
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v;
    }
}