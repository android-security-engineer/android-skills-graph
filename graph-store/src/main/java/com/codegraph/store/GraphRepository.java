package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.edges.RelationSemantics;
import com.codegraph.model.edges.RelationStrength;
import org.neo4j.driver.*;
import org.neo4j.driver.Record;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class GraphRepository implements GraphStore {

    private static final Logger log = LoggerFactory.getLogger(GraphRepository.class);

    private final Neo4jClient client;

    public GraphRepository(Neo4jClient client) {
        this.client = client;
    }

    // ==================== Schema ====================

    /**
     * Idempotently provisions the graph schema. Node identity is the composite
     * {@code (projectId, id)} so the same id can co-exist across projects without
     * collision; the uniqueness constraint also backs MERGE with a range index.
     * Per-type secondary labels (e.g. {@code :Skill}) are backfilled for existing
     * data so label scans light up immediately. All statements use IF NOT EXISTS
     * and are safe to re-run on every startup.
     *
     * <p>Note: a composite {@code IS UNIQUE} constraint (not {@code NODE KEY}) is
     * used deliberately — {@code NODE KEY} and existence constraints are Neo4j
     * Enterprise-only, while composite uniqueness works on Community Edition.
     */
    @Override
    public void ensureSchema() {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("CREATE CONSTRAINT codenode_identity IF NOT EXISTS " +
                    "FOR (n:CodeNode) REQUIRE (n.projectId, n.id) IS UNIQUE");
                tx.run("CREATE INDEX codenode_project_type IF NOT EXISTS " +
                    "FOR (n:CodeNode) ON (n.projectId, n.type)");
                // Range index on name — backs the `ORDER BY n.name` in findNodesPaged and any
                // name equality / STARTS WITH lookup. (Substring/case-insensitive CONTAINS still
                // scans; this index accelerates the ordering + prefix paths that can use it.)
                tx.run("CREATE INDEX codenode_name IF NOT EXISTS " +
                    "FOR (n:CodeNode) ON (n.name)");
                // A knowledge base is a first-class :Project hub keyed by its id.
                tx.run("CREATE CONSTRAINT project_id IF NOT EXISTS " +
                    "FOR (p:Project) REQUIRE p.id IS UNIQUE");
                return null;
            });

            // Backfill knowledge-base hubs + CONTAINS for pre-existing data so each
            // project gets a :Project hub that owns its nodes. The CONTAINS MERGE is
            // guarded by WHERE NOT (p)-[:CONTAINS]->(n) so re-runs touch only new
            // nodes rather than re-MERGEing every edge on each startup.
            List<String> projectIds = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL RETURN DISTINCT n.projectId AS pid");
                List<String> list = new ArrayList<>();
                while (result.hasNext()) {
                    list.add(result.next().get("pid").asString());
                }
                return list;
            });
            for (String pid : projectIds) {
                session.executeWrite(tx -> {
                    tx.run("MERGE (p:Project {id: $pid}) " +
                        "ON CREATE SET p.name = $pid, p.createdAt = datetime(), p.nodeCount = 0, p.edgeCount = 0",
                        Map.of("pid", pid));
                    tx.run("MATCH (p:Project {id: $pid}), (n:CodeNode {projectId: $pid}) " +
                        "WHERE NOT (p)-[:CONTAINS]->(n) MERGE (p)-[:CONTAINS]->(n)",
                        Map.of("pid", pid));
                    return null;
                });
            }

            // Backfill per-type secondary labels onto pre-existing nodes. Labels
            // cannot be parameterized, so each distinct type is sanitized then
            // inlined. The type set is tiny, so this is cheap and idempotent.
            List<String> types = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.type IS NOT NULL RETURN DISTINCT n.type AS type");
                List<String> list = new ArrayList<>();
                while (result.hasNext()) {
                    list.add(result.next().get("type").asString());
                }
                return list;
            });
            for (String type : types) {
                String label = sanitizeLabel(type);
                if (label == null) {
                    continue;
                }
                session.executeWrite(tx -> {
                    tx.run("MATCH (n:CodeNode {type: $type}) SET n:`" + label + "`",
                        Map.of("type", type));
                    return null;
                });
            }
            log.info("Schema ensured: codenode_identity constraint, codenode_project_type + codenode_name indexes, " +
                "{} type label(s) backfilled", types.size());
        }
    }

    // ==================== Project CRUD ====================

    public Map<String, Object> createProject(String name, String description) {
        log.info("Creating project: {}", name);
        String projectId = "project-" + UUID.randomUUID().toString().substring(0, 8);
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                // MERGE (not CREATE) so the call is idempotent and the random-id
                // path can never collide with an existing hub.
                tx.run(
                    "MERGE (p:Project {id: $id}) " +
                    "ON CREATE SET p.name = $name, p.description = $description, " +
                    "p.createdAt = datetime(), p.nodeCount = 0, p.edgeCount = 0",
                    Map.of("id", projectId, "name", name, "description", description != null ? description : "")
                );
                return null;
            });
            return getProject(projectId);
        }
    }

    /**
     * Upserts a knowledge-base hub ({@code :Project}) keyed by an externally-chosen
     * id — used to bridge the JPA {@code Project} entity and the Neo4j graph so both
     * share one id. The hub owns its content via {@code CONTAINS} (see
     * {@link #importNodes}). Idempotent: first call creates the hub and stamps
     * {@code createdAt}/counts; subsequent calls refresh name/description only.
     */
    @Override
    public void upsertKnowledgeBase(String projectId, String name, String description) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId must not be blank");
        }
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run(
                    "MERGE (p:Project {id: $id}) " +
                    "ON CREATE SET p.createdAt = datetime(), p.nodeCount = 0, p.edgeCount = 0 " +
                    "SET p.name = $name, p.description = $description",
                    Map.of(
                        "id", projectId,
                        "name", name != null ? name : projectId,
                        "description", description != null ? description : ""
                    )
                );
                return null;
            });
        }
    }

    public List<Map<String, Object>> listProjects() {
        log.debug("Listing all projects");
        try (Session session = client.session()) {
            // 1. Fetch all projects
            List<Map<String, Object>> projects = session.executeRead(tx -> {
                var result = tx.run("MATCH (p:Project) RETURN properties(p) AS props ORDER BY p.createdAt DESC");
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    list.add(new LinkedHashMap<>(result.next().get("props").asMap()));
                }
                return list;
            });

            // 2. Get node type counts grouped by projectId
            Map<String, List<Map<String, Object>>> typeCounts = new LinkedHashMap<>();
            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL " +
                    "RETURN n.projectId AS pid, n.type AS type, count(*) AS cnt ORDER BY pid, cnt DESC"
                );
                while (result.hasNext()) {
                    Record r = result.next();
                    String pid = r.get("pid").asString();
                    typeCounts.computeIfAbsent(pid, k -> new ArrayList<>()).add(
                        Map.of("type", (Object) r.get("type").asString(), "count", (Object) r.get("cnt").asLong())
                    );
                }
                return null;
            });

            // 3. Get distinct layers grouped by projectId
            Map<String, List<String>> layerMap = new LinkedHashMap<>();
            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL " +
                    "RETURN n.projectId AS pid, collect(DISTINCT n.layer) AS layers"
                );
                while (result.hasNext()) {
                    Record r = result.next();
                    String pid = r.get("pid").asString();
                    layerMap.put(pid, r.get("layers").asList(v -> v.asString()));
                }
                return null;
            });

            // 4. Merge stats into project maps
            for (Map<String, Object> project : projects) {
                String pid = String.valueOf(project.get("id"));
                project.put("nodesByType", typeCounts.getOrDefault(pid, List.of()));
                project.put("layers", layerMap.getOrDefault(pid, List.of()));
            }

            return projects;
        }
    }

    public Map<String, Object> getProject(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (p:Project {id: $id}) RETURN properties(p) AS props",
                    Map.of("id", projectId));
                if (result.hasNext()) {
                    return result.next().get("props").asMap();
                }
                return null;
            });
        }
    }

    public boolean deleteProject(String projectId) {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n:CodeNode {projectId: $id}) DETACH DELETE n", Map.of("id", projectId));
                // DETACH: the hub now carries CONTAINS + inter-KB relationship edges.
                tx.run("MATCH (p:Project {id: $id}) DETACH DELETE p", Map.of("id", projectId));
                return null;
            });
            return true;
        }
    }

    public void updateProjectCounts(String projectId) {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                long nodeCount = tx.run("MATCH (n:CodeNode {projectId: $id}) RETURN count(n) AS c",
                    Map.of("id", projectId)).single().get("c").asLong();
                long edgeCount = tx.run(
                    "MATCH (a:CodeNode {projectId: $id})-[r]->(b:CodeNode {projectId: $id}) RETURN count(r) AS c",
                    Map.of("id", projectId)).single().get("c").asLong();
                tx.run("MATCH (p:Project {id: $id}) SET p.nodeCount = $nc, p.edgeCount = $ec",
                    Map.of("id", projectId, "nc", nodeCount, "ec", edgeCount));
                return null;
            });
        }
    }

    // ==================== Node Import ====================

    public int importNodes(List<BaseNode> nodes, String projectId) {
        int imported = 0;
        try (Session session = client.session()) {
            // Ensure the knowledge-base hub exists once up front; each node is then
            // wired to it with CONTAINS so the library can be traversed to its content.
            if (projectId != null) {
                session.executeWrite(tx -> {
                    tx.run("MERGE (p:Project {id: $id}) " +
                        "ON CREATE SET p.name = $id, p.createdAt = datetime(), p.nodeCount = 0, p.edgeCount = 0",
                        Map.of("id", projectId));
                    return null;
                });
            }
            for (BaseNode node : nodes) {
                Map<String, Object> props = node.toProperties();
                props.put("projectId", projectId);
                // Node identity is the composite (projectId, id): the same id may
                // exist in different projects as distinct nodes. The per-type
                // secondary label (e.g. :Skill) is sanitized + inlined since labels
                // cannot be parameterized; the type property is kept for back-compat.
                String label = sanitizeLabel(node.getType());
                String labelClause = label != null ? " SET n:`" + label + "`" : "";
                final String cypher;
                final Map<String, Object> params = new LinkedHashMap<>();
                params.put("id", node.getId());
                params.put("props", props);
                if (projectId != null) {
                    // Also attach the node to its knowledge-base hub via CONTAINS.
                    cypher = "MERGE (n:CodeNode {id: $id, projectId: $projectId}) SET n += $props" + labelClause +
                        " WITH n MATCH (p:Project {id: $projectId}) MERGE (p)-[:CONTAINS]->(n)";
                    params.put("projectId", projectId);
                } else {
                    cypher = "MERGE (n:CodeNode {id: $id}) SET n += $props" + labelClause;
                }
                session.executeWrite(tx -> {
                    tx.run(cypher, params);
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    // ==================== Edge Import ====================

    public int importEdges(List<BaseEdge> edges, String projectId) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseEdge edge : edges) {
                // Create a native Neo4j relationship type (e.g. DEPENDS_ON) so typed
                // traversals like [:DEPENDS_ON] match. The original type is also kept in
                // the r.type property for stats/backward compatibility.
                String relType = sanitizeRelType(edge.getType());
                session.executeWrite(tx -> {
                    Map<String, Object> params = new LinkedHashMap<>();
                    params.put("sourceId", edge.getSourceId());
                    params.put("targetId", edge.getTargetId());
                    params.put("edgeType", edge.getType());
                    params.put("props", edge.toProperties());
                    if (projectId != null) {
                        params.put("projectId", projectId);
                    }
                    // Endpoints are keyed on the composite (projectId, id) so edges
                    // resolve to the right per-project nodes. Auto-created endpoints
                    // (referenced but not imported) get the :External secondary label.
                    String srcKey = projectId != null ? "{id: $sourceId, projectId: $projectId}" : "{id: $sourceId}";
                    String tgtKey = projectId != null ? "{id: $targetId, projectId: $projectId}" : "{id: $targetId}";
                    tx.run(
                        "MERGE (source:CodeNode " + srcKey + ") " +
                        "ON CREATE SET source.id = $sourceId, source.type = 'External', source.layer = 'external', source.name = $sourceId" +
                        (projectId != null ? ", source.projectId = $projectId" : "") + ", source:External " +
                        "MERGE (target:CodeNode " + tgtKey + ") " +
                        "ON CREATE SET target.id = $targetId, target.type = 'External', target.layer = 'external', target.name = $targetId" +
                        (projectId != null ? ", target.projectId = $projectId" : "") + ", target:External " +
                        "MERGE (source)-[r:`" + relType + "`]->(target) SET r.type = $edgeType, r += $props",
                        params
                    );
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    /**
     * Sanitizes an edge type into a safe Neo4j relationship-type token. Neo4j cannot
     * parameterize relationship types, so the value is inlined into the query; this
     * restricts it to {@code [A-Z0-9_]} (upper-cased) to prevent Cypher injection.
     * Falls back to {@code RELATED} when the input is null/blank/unusable.
     */
    static String sanitizeRelType(String type) {
        if (type == null) {
            return "RELATED";
        }
        String cleaned = type.trim().toUpperCase(java.util.Locale.ROOT)
            .replaceAll("[^A-Z0-9_]", "_")
            .replaceAll("_+", "_")
            .replaceAll("^_|_$", "");
        return cleaned.isEmpty() ? "RELATED" : cleaned;
    }

    /**
     * Builds the Cypher relationship-pattern fragment for {@code relType}, honouring its
     * {@linkplain RelationSemantics directional semantics}: symmetric relations
     * ({@code CONFLICTS_WITH}/{@code COMPLEMENTS}) are matched <b>undirected</b>
     * ({@code -[:`T`]-}) so a relation declared in either direction is found, while
     * directed relations keep their stored direction ({@code -[:`T`]->}). The type is
     * back-quoted (it is inlined, not parameterizable) — callers must pass a value that
     * has already been through {@link #sanitizeRelType} or is a known-safe literal.
     */
    static String relPattern(String relType) {
        return relPattern(relType, "");
    }

    /**
     * Variable-binding variant of {@link #relPattern(String)}: emits the same
     * direction-aware fragment but binds the relationship to {@code varName}
     * ({@code -[r:`T`]-} / {@code -[r:`T`]->}) so callers can project per-edge
     * properties (e.g. {@code weight}/{@code strength}). A null/blank {@code varName}
     * degrades to the anonymous form. {@code relType} must be sanitized/known-safe
     * (it is inlined, back-quoted).
     */
    static String relPattern(String relType, String varName) {
        String v = varName == null ? "" : varName.trim();
        String arrow = RelationSemantics.isSymmetric(relType) ? "-" : "->";
        return "-[" + v + ":`" + relType + "`]" + arrow;
    }

    /** Round a weight/aggregate to 4 decimals to keep summed floating-point noise out of responses. */
    static double round4(double v) {
        return Math.round(v * 10_000.0) / 10_000.0;
    }

    /**
     * Sanitizes a node {@code type} into a safe Neo4j secondary-label token. Like
     * relationship types, labels cannot be parameterized, so the value is inlined
     * into the query; this restricts it to {@code [A-Za-z0-9_]} to prevent Cypher
     * injection. Returns {@code null} when the input is null/blank/unusable, in
     * which case the caller adds no secondary label (the {@code :CodeNode} label
     * and {@code type} property still apply).
     */
    static String sanitizeLabel(String type) {
        if (type == null) {
            return null;
        }
        String cleaned = type.trim()
            .replaceAll("[^A-Za-z0-9_]", "_")
            .replaceAll("_+", "_")
            .replaceAll("^_|_$", "");
        return cleaned.isEmpty() ? null : cleaned;
    }

    // ==================== Knowledge-base relations ====================

    /**
     * Links two knowledge bases with a typed relationship between their {@code :Project}
     * hubs (e.g. {@code (kbA)-[:EXTENDS]->(kbB)}). Both hubs are MERGEd defensively so a
     * relation can be declared even before either library has been populated. The native
     * relationship type is sanitized + inlined ({@link #sanitizeRelType}); a null/blank
     * type falls back to {@code RELATES_TO}. The original type and description are kept as
     * properties for display.
     */
    @Override
    public Map<String, Object> linkKnowledgeBases(String sourceId, String targetId, String type, String description) {
        if (sourceId == null || sourceId.isBlank() || targetId == null || targetId.isBlank()) {
            throw new IllegalArgumentException("sourceId and targetId must not be blank");
        }
        if (sourceId.equals(targetId)) {
            throw new IllegalArgumentException("a knowledge base cannot relate to itself");
        }
        String relType = type == null || type.isBlank() ? "RELATES_TO" : sanitizeRelType(type);
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("sourceId", sourceId);
                params.put("targetId", targetId);
                params.put("type", type != null ? type : relType);
                params.put("description", description != null ? description : "");
                var result = tx.run(
                    "MERGE (s:Project {id: $sourceId}) " +
                    "MERGE (t:Project {id: $targetId}) " +
                    "MERGE (s)-[r:`" + relType + "`]->(t) " +
                    "SET r.type = $type, r.description = $description " +
                    "RETURN s.id AS sourceId, t.id AS targetId, type(r) AS relType, " +
                    "r.type AS declaredType, r.description AS description",
                    params);
                Record rec = result.single();
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("sourceId", rec.get("sourceId").asString());
                out.put("targetId", rec.get("targetId").asString());
                out.put("relType", rec.get("relType").asString());
                out.put("type", rec.get("declaredType").asString());
                out.put("description", rec.get("description").asString());
                return out;
            });
        }
    }

    /**
     * Returns every knowledge-base relationship touching {@code projectId}, in both
     * directions. Each entry is {@code {direction, type, relType, description, otherId,
     * otherName}} where {@code direction} is {@code outgoing}/{@code incoming}.
     */
    @Override
    public List<Map<String, Object>> getKnowledgeBaseRelations(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (p:Project {id: $id})-[r]-(o:Project) " +
                    "RETURN CASE WHEN startNode(r) = p THEN 'outgoing' ELSE 'incoming' END AS direction, " +
                    "type(r) AS relType, r.type AS declaredType, r.description AS description, " +
                    "o.id AS otherId, o.name AS otherName",
                    Map.of("id", projectId));
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record rec = result.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("direction", rec.get("direction").asString());
                    m.put("relType", rec.get("relType").asString());
                    m.put("type", rec.get("declaredType").isNull() ? rec.get("relType").asString()
                        : rec.get("declaredType").asString());
                    m.put("description", rec.get("description").isNull() ? "" : rec.get("description").asString());
                    m.put("otherId", rec.get("otherId").asString());
                    m.put("otherName", rec.get("otherName").isNull() ? rec.get("otherId").asString()
                        : rec.get("otherName").asString());
                    list.add(m);
                }
                return list;
            });
        }
    }

    /**
     * Removes knowledge-base relationships between two hubs. When {@code type} is null/blank
     * any relationship in either direction is deleted; otherwise only the matching native
     * type is removed. Returns the number of relationships deleted.
     */
    @Override
    public boolean unlinkKnowledgeBases(String sourceId, String targetId, String type) {
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                final String cypher;
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("sourceId", sourceId);
                params.put("targetId", targetId);
                if (type == null || type.isBlank()) {
                    cypher = "MATCH (s:Project {id: $sourceId})-[r]-(t:Project {id: $targetId}) " +
                        "DELETE r RETURN count(r) AS c";
                } else {
                    String relType = sanitizeRelType(type);
                    cypher = "MATCH (s:Project {id: $sourceId})-[r:`" + relType + "`]-(t:Project {id: $targetId}) " +
                        "DELETE r RETURN count(r) AS c";
                }
                long deleted = tx.run(cypher, params).single().get("c").asLong();
                return deleted > 0;
            });
        }
    }

    // ==================== Cross-knowledge-base node links ====================

    /**
     * Reports whether a node with {@code id} exists in knowledge base {@code projectId}.
     * Used by the controller to translate a missing cross-KB endpoint into a 404 (it
     * throws the web-layer {@code NodeNotFoundException}); the store stays free of any
     * web dependency.
     */
    @Override
    public boolean nodeExists(String projectId, String id) {
        try (Session session = client.session()) {
            return session.executeRead(tx ->
                tx.run("MATCH (n:CodeNode {id: $id, projectId: $projectId}) RETURN count(n) AS c",
                        Map.of("id", id, "projectId", projectId))
                    .single().get("c").asLong() > 0);
        }
    }

    // ==================== Fine-grained node/edge CRUD ====================
    // These power the "库需要支持更新" story: the human GUI, MCP tools and Claude
    // skills all funnel through this write layer. They reuse the same composite
    // (projectId, id) identity, per-type label and CONTAINS wiring as bulk import,
    // so a single-node create is indistinguishable from an imported one.

    /**
     * Creates or updates a single node (MERGE on the composite {@code (projectId, id)} identity).
     * Mirrors {@link #importNodes}: ensures the {@code :Project} hub, applies the sanitized
     * per-type secondary label, wires {@code (:Project)-[:CONTAINS]->(n)}, and merges the given
     * properties. {@code props} may carry {@code name}/{@code description}/{@code category}/… ;
     * {@code id}, {@code type} and {@code projectId} are set authoritatively from the arguments.
     * Returns the resulting node's properties. When {@code projectId} is blank the node is global
     * (no hub / CONTAINS), matching the legacy unscoped import path.
     */
    @Override
    public Map<String, Object> upsertNode(String projectId, String id, String type, Map<String, Object> props) {
        boolean scoped = projectId != null && !projectId.isBlank();
        Map<String, Object> nodeProps = new LinkedHashMap<>();
        if (props != null) {
            nodeProps.putAll(props);
        }
        nodeProps.put("id", id);
        if (type != null && !type.isBlank()) {
            nodeProps.put("type", type);
        }
        if (scoped) {
            nodeProps.put("projectId", projectId);
        }
        String label = sanitizeLabel(type);
        String labelClause = label != null ? " SET n:`" + label + "`" : "";
        final String cypher;
        final Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", id);
        params.put("props", nodeProps);
        if (scoped) {
            params.put("projectId", projectId);
            cypher = "MERGE (p:Project {id: $projectId}) " +
                "ON CREATE SET p.name = $projectId, p.createdAt = datetime(), p.nodeCount = 0, p.edgeCount = 0 " +
                "MERGE (n:CodeNode {id: $id, projectId: $projectId}) SET n += $props" + labelClause +
                " MERGE (p)-[:CONTAINS]->(n) RETURN n";
        } else {
            cypher = "MERGE (n:CodeNode {id: $id}) SET n += $props" + labelClause + " RETURN n";
        }
        Map<String, Object> result;
        try (Session session = client.session()) {
            result = session.executeWrite(tx ->
                tx.run(cypher, params).single().get("n").asMap());
        }
        if (scoped) {
            updateProjectCounts(projectId);
        }
        return result;
    }

    /**
     * Deletes a single node (and all its relationships via {@code DETACH DELETE}) identified by the
     * composite {@code (projectId, id)}. Returns {@code true} iff a node was actually removed, so the
     * controller can translate a miss into a 404. Refreshes the hub counts when scoped.
     */
    @Override
    public boolean deleteNode(String projectId, String id) {
        boolean scoped = projectId != null && !projectId.isBlank();
        String key = scoped ? "{id: $id, projectId: $projectId}" : "{id: $id}";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", id);
        if (scoped) {
            params.put("projectId", projectId);
        }
        boolean deleted;
        try (Session session = client.session()) {
            deleted = session.executeWrite(tx ->
                tx.run("MATCH (n:CodeNode " + key + ") DETACH DELETE n", params)
                    .consume().counters().nodesDeleted() > 0);
        }
        if (deleted && scoped) {
            updateProjectCounts(projectId);
        }
        return deleted;
    }

    /**
     * Creates or updates a single edge between two <em>existing</em> nodes. Like
     * {@link #linkNodesAcrossKnowledgeBases}, both endpoints are matched with {@code MATCH} (never
     * MERGE) so no phantom node is fabricated — if either endpoint is absent the method returns
     * {@code null} (controller maps to 404). The edge is stored with its native, sanitized Neo4j
     * relationship type (so typed traversals match) and always <b>directed</b> {@code source→target}
     * (symmetry is a query-time concern, per {@link RelationSemantics}). The free-form
     * {@code strength} property (if any) is normalized to a numeric {@code weight ∈ [0,1]} via
     * {@link RelationStrength}, matching the import path. Returns the edge's properties.
     */
    @Override
    public Map<String, Object> upsertEdge(String projectId, String sourceId, String targetId,
                                          String type, Map<String, Object> props) {
        boolean scoped = projectId != null && !projectId.isBlank();
        String relType = sanitizeRelType(type);
        Map<String, Object> edgeProps = new LinkedHashMap<>();
        if (props != null) {
            edgeProps.putAll(props);
        }
        Object rawStrength = edgeProps.get("strength");
        if (rawStrength != null) {
            Double weight = RelationStrength.normalize(String.valueOf(rawStrength));
            if (weight != null) {
                edgeProps.put("weight", weight);
            }
        }
        String srcKey = scoped ? "{id: $sourceId, projectId: $projectId}" : "{id: $sourceId}";
        String tgtKey = scoped ? "{id: $targetId, projectId: $projectId}" : "{id: $targetId}";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sourceId", sourceId);
        params.put("targetId", targetId);
        params.put("edgeType", type);
        params.put("props", edgeProps);
        if (scoped) {
            params.put("projectId", projectId);
        }
        Map<String, Object> result;
        try (Session session = client.session()) {
            result = session.executeWrite(tx -> {
                var res = tx.run(
                    "MATCH (source:CodeNode " + srcKey + ") " +
                    "MATCH (target:CodeNode " + tgtKey + ") " +
                    "MERGE (source)-[r:`" + relType + "`]->(target) SET r.type = $edgeType, r += $props RETURN r",
                    params);
                return res.hasNext() ? res.single().get("r").asMap() : null;
            });
        }
        if (result != null && scoped) {
            updateProjectCounts(projectId);
        }
        return result;
    }

    /**
     * Deletes edge(s) of {@code type} between {@code sourceId} and {@code targetId}. For a
     * {@linkplain RelationSemantics#isSymmetric symmetric} type the match is <b>undirected</b>
     * (so an edge declared in either direction is removed); directed types match {@code source→target}
     * only. Returns {@code true} iff at least one relationship was removed. Refreshes hub counts.
     */
    @Override
    public boolean deleteEdge(String projectId, String sourceId, String targetId, String type) {
        boolean scoped = projectId != null && !projectId.isBlank();
        String relType = sanitizeRelType(type);
        String arrow = RelationSemantics.isSymmetric(relType) ? "-" : "->";
        String srcKey = scoped ? "{id: $sourceId, projectId: $projectId}" : "{id: $sourceId}";
        String tgtKey = scoped ? "{id: $targetId, projectId: $projectId}" : "{id: $targetId}";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sourceId", sourceId);
        params.put("targetId", targetId);
        if (scoped) {
            params.put("projectId", projectId);
        }
        boolean deleted;
        try (Session session = client.session()) {
            deleted = session.executeWrite(tx ->
                tx.run("MATCH (source:CodeNode " + srcKey + ")-[r:`" + relType + "`]" + arrow +
                        "(target:CodeNode " + tgtKey + ") DELETE r", params)
                    .consume().counters().relationshipsDeleted() > 0);
        }
        if (deleted && scoped) {
            updateProjectCounts(projectId);
        }
        return deleted;
    }

    /**
     * Links two nodes that live in <em>different</em> knowledge bases. Unlike intra-KB
     * import, both endpoints are matched with {@code MATCH} (not MERGE): a cross-KB link
     * connects two pre-existing nodes. If either endpoint is absent the method returns
     * {@code null} (the controller has already validated existence and maps this to a
     * 404); no phantom node is ever created. The relationship is tagged {@code crossKb=true}
     * plus the source/target projectIds so it can be listed and is naturally excluded from
     * single-KB edge stats (those match {@code (a {projectId})-[r]->(b {projectId})} with
     * one projectId).
     */
    @Override
    public Map<String, Object> linkNodesAcrossKnowledgeBases(String sourceProjectId, String sourceId,
                                                             String targetProjectId, String targetId,
                                                             String type, String description) {
        if (sourceProjectId == null || targetProjectId == null) {
            throw new IllegalArgumentException("source and target projectId must not be null");
        }
        if (sourceProjectId.equals(targetProjectId)) {
            throw new IllegalArgumentException("cross-KB link requires two different knowledge bases");
        }
        String relType = type == null || type.isBlank() ? "RELATES_TO" : sanitizeRelType(type);
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("sourceProjectId", sourceProjectId);
                params.put("sourceId", sourceId);
                params.put("targetProjectId", targetProjectId);
                params.put("targetId", targetId);
                params.put("type", type != null ? type : relType);
                params.put("description", description != null ? description : "");
                var result = tx.run(
                    "MATCH (s:CodeNode {id: $sourceId, projectId: $sourceProjectId}) " +
                    "MATCH (t:CodeNode {id: $targetId, projectId: $targetProjectId}) " +
                    "MERGE (s)-[r:`" + relType + "`]->(t) " +
                    "SET r.crossKb = true, r.type = $type, r.description = $description, " +
                    "r.sourceProjectId = $sourceProjectId, r.targetProjectId = $targetProjectId " +
                    "RETURN type(r) AS relType, r.type AS declaredType, r.description AS description",
                    params);
                if (!result.hasNext()) {
                    // An endpoint vanished (or never existed) — surface as not-found.
                    return null;
                }
                Record rec = result.single();
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("sourceProjectId", sourceProjectId);
                out.put("sourceId", sourceId);
                out.put("targetProjectId", targetProjectId);
                out.put("targetId", targetId);
                out.put("relType", rec.get("relType").asString());
                out.put("type", rec.get("declaredType").asString());
                out.put("description", rec.get("description").asString());
                out.put("crossKb", true);
                return out;
            });
        }
    }

    /**
     * Lists every cross-KB link with an endpoint in {@code projectId}: relationships
     * flagged {@code crossKb=true} whose other endpoint lives in a different knowledge base.
     */
    @Override
    public List<Map<String, Object>> getCrossKbLinks(String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (a:CodeNode {projectId: $id})-[r]-(b:CodeNode) " +
                    "WHERE r.crossKb = true AND b.projectId <> $id " +
                    "RETURN CASE WHEN startNode(r) = a THEN 'outgoing' ELSE 'incoming' END AS direction, " +
                    "type(r) AS relType, r.type AS declaredType, r.description AS description, " +
                    "a.id AS thisId, b.id AS otherId, b.name AS otherName, b.projectId AS otherProjectId",
                    Map.of("id", projectId));
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record rec = result.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("direction", rec.get("direction").asString());
                    m.put("relType", rec.get("relType").asString());
                    m.put("type", rec.get("declaredType").isNull() ? rec.get("relType").asString()
                        : rec.get("declaredType").asString());
                    m.put("description", rec.get("description").isNull() ? "" : rec.get("description").asString());
                    m.put("thisId", rec.get("thisId").asString());
                    m.put("otherId", rec.get("otherId").asString());
                    m.put("otherName", rec.get("otherName").isNull() ? rec.get("otherId").asString()
                        : rec.get("otherName").asString());
                    m.put("otherProjectId", rec.get("otherProjectId").asString());
                    list.add(m);
                }
                return list;
            });
        }
    }

    // ==================== Stats ====================

    public Map<String, Object> getStats(String projectId) {
        log.debug("Getting graph stats for project: {}", projectId);
        try (Session session = client.session()) {
            final String nodeCypher;
            final String edgeCypher;
            final Map<String, Object> params;
            if (projectId != null && !projectId.isEmpty()) {
                nodeCypher = "MATCH (n:CodeNode {projectId: $projectId}) RETURN n.type AS type, count(*) AS count";
                edgeCypher = "MATCH (a:CodeNode {projectId: $projectId})-[r]->(b:CodeNode {projectId: $projectId}) RETURN r.type AS type, count(*) AS count";
                params = Map.of("projectId", projectId);
            } else {
                nodeCypher = "MATCH (n:CodeNode) RETURN n.type AS type, count(*) AS count";
                edgeCypher = "MATCH ()-[r]->() RETURN r.type AS type, count(*) AS count";
                params = Map.of();
            }

            var nodeResult = session.executeRead(tx ->
                tx.run(nodeCypher, params).list()
            );
            var edgeResult = session.executeRead(tx ->
                tx.run(edgeCypher, params).list()
            );

            Map<String, Object> stats = new LinkedHashMap<>();
            int totalNodes = 0;
            Map<String, Long> nodesByType = new LinkedHashMap<>();
            for (var record : nodeResult) {
                String type = record.get("type").asString();
                long count = record.get("count").asLong();
                nodesByType.put(type, count);
                totalNodes += count;
            }
            int totalEdges = 0;
            Map<String, Long> edgesByType = new LinkedHashMap<>();
            for (var record : edgeResult) {
                String type = record.get("type").asString();
                long count = record.get("count").asLong();
                edgesByType.put(type, count);
                totalEdges += count;
            }
            stats.put("totalNodes", totalNodes);
            stats.put("totalEdges", totalEdges);
            stats.put("nodesByType", nodesByType);
            stats.put("edgesByType", edgesByType);
            return stats;
        }
    }

    // ==================== Paged Node Query ====================

    public Map<String, Object> findNodesPaged(String type, String layer, String search, String projectId, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        StringBuilder countCypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (type != null && !type.isEmpty()) {
            String clause = " AND n.type = $type";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("type", type);
        }
        if (layer != null && !layer.isEmpty()) {
            String clause = " AND n.layer = $layer";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("layer", layer);
        }
        if (search != null && !search.isEmpty()) {
            // Case-insensitive substring match (see searchNodes): lower-case both sides.
            String clause = " AND (toLower(n.name) CONTAINS $search OR toLower(n.displayName) CONTAINS $search)";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("search", search.toLowerCase(java.util.Locale.ROOT));
        }
        if (projectId != null && !projectId.isEmpty()) {
            String clause = " AND n.projectId = $projectId";
            cypher.append(clause);
            countCypher.append(clause);
            params.put("projectId", projectId);
        }

        cypher.append(" RETURN properties(n) AS props ORDER BY n.name SKIP $offset LIMIT $limit");
        countCypher.append(" RETURN count(*) AS total");
        params.put("offset", offset);
        params.put("limit", limit);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var dataResult = tx.run(cypher.toString(), params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (dataResult.hasNext()) {
                    nodes.add(dataResult.next().get("props").asMap());
                }
                var countResult = tx.run(countCypher.toString(), params);
                long total = 0;
                if (countResult.hasNext()) {
                    total = countResult.next().get("total").asLong();
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("total", total);
                return response;
            });
        }
    }

    public Optional<Map<String, Object>> findNodeById(String id, String projectId) {
        log.debug("Finding node by id: {}", id);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $id, projectId: $projectId}" : " {id: $id}";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", id);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (n:CodeNode" + anchor + ") RETURN properties(n) AS props", params);
                if (result.hasNext()) {
                    return Optional.of(result.next().get("props").asMap());
                }
                return Optional.empty();
            });
        }
    }

    public Map<String, Object> findNeighbors(String nodeId, int depth, String projectId) {
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $nodeId, projectId: $projectId}" : " {id: $nodeId}";
        String containment = scoped ? " WHERE ALL(x IN nodes(path) WHERE x.projectId = $projectId) " : " ";
        String cypher = "MATCH (center:CodeNode" + anchor + ") " +
            "OPTIONAL MATCH path = (center)-[*1.." + depth + "]-(neighbor:CodeNode)" + containment +
            "RETURN collect(DISTINCT properties(neighbor)) AS nodes, " +
            "collect(DISTINCT {source: startNode(last(relationships(path))).id, " +
            "target: endNode(last(relationships(path))).id, type: last(relationships(path)).type}) AS edges";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("nodeId", nodeId);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                if (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("nodes", record.get("nodes").asList(v -> v.asMap()));
                    response.put("edges", record.get("edges").asList(v -> v.asMap()));
                    return response;
                }
                return Map.of("nodes", List.of(), "edges", List.of());
            });
        }
    }

    public Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId) {
        log.info("Finding path from {} to {}", sourceId, targetId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $sourceId, projectId: $projectId}" : " {id: $sourceId}";
        String targetAnchor = scoped ? " {id: $targetId, projectId: $projectId}" : " {id: $targetId}";
        String containment = scoped ? " WHERE ALL(x IN nodes(path) WHERE x.projectId = $projectId) " : " ";
        String cypher = "MATCH (source:CodeNode" + anchor + "), (target:CodeNode" + targetAnchor + ") " +
            "MATCH path = shortestPath((source)-[*]-(target))" + containment +
            "RETURN [node in nodes(path) | properties(node)] AS pathNodes, " +
            "[rel in relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sourceId", sourceId);
        params.put("targetId", targetId);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                if (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("nodes", record.get("pathNodes").asList(v -> v.asMap()));
                    response.put("edges", record.get("pathEdges").asList(v -> v.asMap()));
                    return response;
                }
                return Map.of("nodes", List.of(), "edges", List.of());
            });
        }
    }

    public Map<String, Object> findCallChain(String startNodeId, int maxDepth, List<String> edgeTypes, String projectId) {
        boolean scoped = projectId != null && !projectId.isEmpty();
        String typeFilter = (edgeTypes != null && !edgeTypes.isEmpty())
            ? "ALL(r IN relationships(path) WHERE r.type IN $edgeTypes)"
            : "true";
        String containment = scoped ? " AND ALL(x IN nodes(path) WHERE x.projectId = $projectId)" : "";
        String anchor = scoped ? " {id: $startId, projectId: $projectId}" : " {id: $startId}";
        String cypher = "MATCH (start:CodeNode" + anchor + ") " +
            "MATCH path = (start)-[*1.." + maxDepth + "]->(neighbor:CodeNode) " +
            "WHERE " + typeFilter + containment + " " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("startId", startNodeId);
        if (edgeTypes != null && !edgeTypes.isEmpty()) {
            params.put("edgeTypes", edgeTypes);
        }
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                List<Map<String, Object>> allEdges = new ArrayList<>();
                Set<String> seenNodeIds = new HashSet<>();
                Set<String> seenEdgeKeys = new HashSet<>();
                while (result.hasNext()) {
                    var chains = result.next().get("chains").asList(v -> v.asMap());
                    for (var chain : chains) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cNodes = (List<Map<String, Object>>) chain.get("nodes");
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cEdges = (List<Map<String, Object>>) chain.get("edges");
                        for (var node : cNodes) {
                            String nid = String.valueOf(node.get("id"));
                            if (seenNodeIds.add(nid)) allNodes.add(node);
                        }
                        for (var edge : cEdges) {
                            String key = edge.get("source") + "-" + edge.get("target");
                            if (seenEdgeKeys.add(key)) allEdges.add(edge);
                        }
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", allNodes);
                response.put("edges", allEdges);
                return response;
            });
        }
    }

    public Map<String, Object> findCallers(String nodeId, int maxDepth, List<String> edgeTypes, String projectId) {
        boolean scoped = projectId != null && !projectId.isEmpty();
        String typeFilter = (edgeTypes != null && !edgeTypes.isEmpty())
            ? "ALL(r IN relationships(path) WHERE r.type IN $edgeTypes)"
            : "true";
        String containment = scoped ? " AND ALL(x IN nodes(path) WHERE x.projectId = $projectId)" : "";
        String anchor = scoped ? " {id: $nodeId, projectId: $projectId}" : " {id: $nodeId}";
        String cypher = "MATCH (target:CodeNode" + anchor + ") " +
            "MATCH path = (caller:CodeNode)-[*1.." + maxDepth + "]->(target) " +
            "WHERE " + typeFilter + containment + " " +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("nodeId", nodeId);
        if (edgeTypes != null && !edgeTypes.isEmpty()) {
            params.put("edgeTypes", edgeTypes);
        }
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                List<Map<String, Object>> allEdges = new ArrayList<>();
                Set<String> seenNodeIds = new HashSet<>();
                Set<String> seenEdgeKeys = new HashSet<>();
                while (result.hasNext()) {
                    var chains = result.next().get("chains").asList(v -> v.asMap());
                    for (var chain : chains) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cNodes = (List<Map<String, Object>>) chain.get("nodes");
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cEdges = (List<Map<String, Object>>) chain.get("edges");
                        for (var node : cNodes) {
                            String nid = String.valueOf(node.get("id"));
                            if (seenNodeIds.add(nid)) allNodes.add(node);
                        }
                        for (var edge : cEdges) {
                            String key = edge.get("source") + "-" + edge.get("target");
                            if (seenEdgeKeys.add(key)) allEdges.add(edge);
                        }
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", allNodes);
                response.put("edges", allEdges);
                response.put("summary", "Found " + allNodes.size() + " callers of node " + nodeId + " within depth " + maxDepth);
                return response;
            });
        }
    }

    public Map<String, Object> findReachabilityPaths(String sourceId, String targetId, int maxDepth, String projectId) {
        log.info("Analyzing reachability: {} -> {}, maxDepth={}", sourceId, targetId, maxDepth);
        int safeDepth = Math.min(maxDepth, 10);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String sourceAnchor = scoped ? " {id: $sourceId, projectId: $projectId}" : " {id: $sourceId}";
        String targetAnchor = scoped ? " {id: $targetId, projectId: $projectId}" : " {id: $targetId}";
        String containment = scoped ? "WHERE ALL(x IN nodes(path) WHERE x.projectId = $projectId) " : "";
        String cypher = "MATCH (source:CodeNode" + sourceAnchor + "), (target:CodeNode" + targetAnchor + ") " +
            "MATCH path = (source)-[*1.." + safeDepth + "]->(target) " +
            containment +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
            "RETURN {nodes: pathNodes, edges: pathEdges} AS pathData LIMIT $limit";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sourceId", sourceId);
        params.put("targetId", targetId);
        params.put("limit", 20);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allPaths = new ArrayList<>();
                Set<String> seenPathKeys = new HashSet<>();
                while (result.hasNext()) {
                    Map<String, Object> pathData = result.next().get("pathData").asMap();
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> edges = (List<Map<String, Object>>) pathData.get("edges");
                    String pathKey = edges.stream()
                        .map(e -> String.valueOf(e.get("source")) + "-" + String.valueOf(e.get("target")))
                        .reduce("", (a, b) -> a + "|" + b);
                    if (seenPathKeys.add(pathKey)) {
                        allPaths.add(pathData);
                    }
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("paths", allPaths);
                response.put("totalPaths", allPaths.size());
                response.put("summary", "Found " + allPaths.size() + " path(s) from " + sourceId + " to " + targetId + " within depth " + safeDepth);
                return response;
            });
        }
    }

    public Map<String, Object> findFullGraph(int nodeLimit, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String nodeCypher;
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) {
                    nodeCypher = "MATCH (n:CodeNode {projectId: $projectId}) RETURN properties(n) AS props LIMIT $limit";
                    params.put("projectId", projectId);
                } else {
                    nodeCypher = "MATCH (n:CodeNode) RETURN properties(n) AS props LIMIT $limit";
                }
                params.put("limit", nodeLimit);

                var nodeResult = tx.run(nodeCypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                Set<String> nodeIds = new HashSet<>();
                while (nodeResult.hasNext()) {
                    Map<String, Object> props = nodeResult.next().get("props").asMap();
                    nodes.add(props);
                    if (props.containsKey("id")) {
                        nodeIds.add(String.valueOf(props.get("id")));
                    }
                }

                var edgeResult = tx.run(
                    "MATCH (a:CodeNode)-[r]->(b:CodeNode) " +
                    "WHERE a.id IN $ids AND b.id IN $ids " +
                    "RETURN collect(DISTINCT {source: a.id, target: b.id, type: r.type, " +
                    "weight: r.weight, strength: r.strength, description: r.description}) AS edges",
                    Map.of("ids", new ArrayList<>(nodeIds))
                );
                List<Map<String, Object>> edges = new ArrayList<>();
                if (edgeResult.hasNext()) {
                    edges = edgeResult.next().get("edges").asList(v -> v.asMap());
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("edges", edges);
                return response;
            });
        }
    }

    /**
     * Deletes only the given project's nodes (and their edges) plus its {@code :Project} hub.
     * Scoped to {@code (projectId)} so a clear can never wipe out other projects sharing this
     * Neo4j instance (the old whole-database {@code MATCH (n) DETACH DELETE n} was a cross-project
     * hazard). Mirrors {@link #deleteProject}.
     */
    public void clearProject(String projectId) {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n:CodeNode {projectId: $id}) DETACH DELETE n", Map.of("id", projectId));
                tx.run("MATCH (p:Project {id: $id}) DETACH DELETE p", Map.of("id", projectId));
                return null;
            });
        }
    }

    public List<Map<String, Object>> searchNodes(String query, int limit, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String cypher;
                Map<String, Object> params = new LinkedHashMap<>();
                // Case-insensitive substring match: lower-case the needle in Java and the haystack
                // columns in Cypher, so "frida" matches "Frida". CONTAINS already scans (no index),
                // so folding case costs nothing and only ever returns a superset of the old results.
                params.put("query", query == null ? "" : query.toLowerCase(java.util.Locale.ROOT));
                params.put("limit", limit);
                if (projectId != null && !projectId.isEmpty()) {
                    cypher = "MATCH (n:CodeNode) WHERE n.projectId = $projectId AND (toLower(n.name) CONTAINS $query OR toLower(n.id) CONTAINS $query OR toLower(n.displayName) CONTAINS $query) RETURN properties(n) AS props LIMIT $limit";
                    params.put("projectId", projectId);
                } else {
                    cypher = "MATCH (n:CodeNode) WHERE toLower(n.name) CONTAINS $query OR toLower(n.id) CONTAINS $query OR toLower(n.displayName) CONTAINS $query RETURN properties(n) AS props LIMIT $limit";
                }
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (result.hasNext()) {
                    nodes.add(result.next().get("props").asMap());
                }
                return nodes;
            });
        }
    }

    public Map<String, Object> searchStrings(String query, String projectId, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode {type: 'StringConst'}) WHERE 1=1");
        StringBuilder countCypher = new StringBuilder("MATCH (n:CodeNode {type: 'StringConst'}) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (query != null && !query.isEmpty()) {
            cypher.append(" AND n.value CONTAINS $query");
            countCypher.append(" AND n.value CONTAINS $query");
            params.put("query", query);
        }
        if (projectId != null && !projectId.isEmpty()) {
            cypher.append(" AND n.projectId = $projectId");
            countCypher.append(" AND n.projectId = $projectId");
            params.put("projectId", projectId);
        }
        cypher.append(" RETURN properties(n) AS props ORDER BY n.name SKIP $offset LIMIT $limit");
        countCypher.append(" RETURN count(*) AS total");
        params.put("offset", offset);
        params.put("limit", limit);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var dataResult = tx.run(cypher.toString(), params);
                List<Map<String, Object>> strings = new ArrayList<>();
                while (dataResult.hasNext()) {
                    strings.add(dataResult.next().get("props").asMap());
                }
                var countResult = tx.run(countCypher.toString(), params);
                long total = countResult.hasNext() ? countResult.next().get("total").asLong() : 0;
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("strings", strings);
                response.put("total", total);
                return response;
            });
        }
    }

    public List<Map<String, Object>> findMethodPatterns(String methodPattern, String projectId, int limit) {
        String cypher;
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("limit", limit);
        List<String> invokeTypes = List.of("INVOKE_VIRTUAL", "INVOKE_STATIC", "INVOKE_DIRECT", "INVOKE_INTERFACE");
        params.put("invokeTypes", invokeTypes);

        switch (methodPattern) {
            case "crypto":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'encrypt' OR t.name CONTAINS 'decrypt' OR t.name CONTAINS 'Cipher' OR t.name CONTAINS 'getInstance' OR t.name CONTAINS 'doFinal' OR t.name CONTAINS 'MessageDigest' OR t.name CONTAINS 'SecretKey') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "network":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'openConnection' OR t.name CONTAINS 'getInputStream' OR t.name CONTAINS 'getOutputStream' OR t.name CONTAINS 'execute' OR t.name CONTAINS 'HttpURLConnection' OR t.name CONTAINS 'URLConnection') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "file_io":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'readFile' OR t.name CONTAINS 'writeFile' OR t.name CONTAINS 'getOutputStream' OR t.name CONTAINS 'getInputStream' OR t.name CONTAINS 'FileInputStream' OR t.name CONTAINS 'FileOutputStream' OR t.name CONTAINS 'BufferedReader' OR t.name CONTAINS 'BufferedWriter') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "reflection":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[r:RELATED]->(t:CodeNode) " +
                    "WHERE r.type IN $invokeTypes AND (t.name CONTAINS 'forName' OR t.name CONTAINS 'getDeclaredMethod' OR t.name CONTAINS 'invoke' OR t.name CONTAINS 'setAccessible' OR t.name CONTAINS 'getDeclaredField' OR t.name CONTAINS 'ClassLoader') " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "native_method":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod', isNative: true}) " +
                    "RETURN properties(m) AS props LIMIT $limit";
                break;
            default:
                return List.of();
        }

        if (projectId != null && !projectId.isEmpty()) {
            cypher = cypher.replace("RETURN", "AND m.projectId = $projectId RETURN");
            params.put("projectId", projectId);
        }

        final String finalCypher = cypher;
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(finalCypher, params);
                List<Map<String, Object>> methods = new ArrayList<>();
                while (result.hasNext()) {
                    methods.add(result.next().get("props").asMap());
                }
                return methods;
            });
        }
    }

    public Map<String, Object> exportGraph(String format, String projectId, int limit) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                StringBuilder nodeCypher = new StringBuilder("MATCH (n:CodeNode)");
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) {
                    nodeCypher.append(" WHERE n.projectId = $projectId");
                    params.put("projectId", projectId);
                }
                nodeCypher.append(" RETURN properties(n) AS props LIMIT $limit");
                params.put("limit", limit);

                var nodeResult = tx.run(nodeCypher.toString(), params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                Set<String> nodeIds = new HashSet<>();
                while (nodeResult.hasNext()) {
                    Map<String, Object> props = nodeResult.next().get("props").asMap();
                    nodes.add(props);
                    if (props.containsKey("id")) {
                        nodeIds.add(String.valueOf(props.get("id")));
                    }
                }

                var edgeResult = tx.run(
                    "MATCH (a:CodeNode)-[r]->(b:CodeNode) WHERE a.id IN $ids AND b.id IN $ids " +
                    "RETURN collect(DISTINCT {source: a.id, target: b.id, type: r.type, properties: properties(r)}) AS edges",
                    Map.of("ids", new ArrayList<>(nodeIds))
                );
                List<Map<String, Object>> edges = new ArrayList<>();
                if (edgeResult.hasNext()) {
                    edges = edgeResult.next().get("edges").asList(v -> v.asMap());
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("edges", edges);
                response.put("format", format);
                response.put("totalNodes", nodes.size());
                response.put("totalEdges", edges.size());
                return response;
            });
        }
    }

    public boolean renameNode(String nodeId, String displayName, String projectId) {
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $nodeId, projectId: $projectId}" : " {id: $nodeId}";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("nodeId", nodeId);
        params.put("displayName", displayName);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode" + anchor + ") SET n.displayName = $displayName RETURN n",
                    params
                );
                return result.hasNext();
            });
        }
    }

    public boolean annotateNode(String nodeId, String key, String value, String projectId) {
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $nodeId, projectId: $projectId}" : " {id: $nodeId}";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("nodeId", nodeId);
        params.put("value", value);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode" + anchor + ") SET n.`annotation_" + key + "` = $value RETURN n",
                    params
                );
                return result.hasNext();
            });
        }
    }

    // ==================== Batch Query ====================

    public Map<String, Object> batchQuery(List<Map<String, Object>> queries) {
        Map<String, Object> results = new LinkedHashMap<>();
        int success = 0;
        int failed = 0;
        for (int i = 0; i < queries.size(); i++) {
            Map<String, Object> query = queries.get(i);
            String type = String.valueOf(query.getOrDefault("type", ""));
            @SuppressWarnings("unchecked")
            Map<String, Object> params = (Map<String, Object>) query.getOrDefault("params", Map.of());
            String key = "query_" + i + "_" + type;
            try {
                Object result = executeBatchQuery(type, params);
                results.put(key, result);
                success++;
            } catch (Exception e) {
                results.put(key, Map.of("error", e.getMessage()));
                failed++;
            }
        }
        results.put("summary", "Executed " + queries.size() + " queries: " + success + " succeeded, " + failed + " failed");
        return results;
    }

    private Object executeBatchQuery(String type, Map<String, Object> params) {
        return switch (type) {
            case "stats" -> getStats((String) params.get("projectId"));
            case "callchain" -> findCallChain(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 5,
                (List<String>) params.get("edgeTypes"),
                (String) params.get("projectId"));
            case "callers" -> findCallers(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 3,
                (List<String>) params.get("edgeTypes"),
                (String) params.get("projectId"));
            case "reachability" -> findReachabilityPaths(
                (String) params.get("sourceId"),
                (String) params.get("targetId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 6,
                (String) params.get("projectId"));
            case "search" -> searchNodes(
                (String) params.get("q"),
                params.containsKey("limit") ? ((Number) params.get("limit")).intValue() : 20,
                (String) params.get("projectId"));
            case "skillDependencies" -> findSkillDependencies(
                (String) params.get("skillId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 3,
                (String) params.get("projectId"));
            case "skillConflicts" -> findSkillConflicts(
                (String) params.get("skillId"),
                (String) params.get("projectId"));
            case "skillComplements" -> findSkillComplements(
                (String) params.get("skillId"),
                (String) params.get("projectId"));
            case "skillCoverage" -> analyzeSkillCoverage(
                (String) params.get("projectId"));
            case "skillsByCategory" -> findSkillsByCategory(
                (String) params.get("category"),
                (String) params.get("projectId"));
            case "skillImpact" -> findSkillImpact(
                (String) params.get("skillId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 3,
                (String) params.get("projectId"));
            case "skillSubstitutes" -> findSkillSubstitutes(
                (String) params.get("skillId"),
                (String) params.get("projectId"));
            case "skillGraph" -> analyzeSkillGraph(
                (String) params.get("projectId"));
            default -> Map.of("error", "Unknown query type: " + type);
        };
    }

    // ==================== Skill-Specific Operations ====================

    @Override
    public Map<String, Object> findSkillDependencies(String skillId, int maxDepth, String projectId) {
        log.info("Finding dependencies for skill: {}", skillId);
        int safeDepth = Math.min(maxDepth, 10);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $skillId, projectId: $projectId}" : " {id: $skillId}";
        String containment = scoped ? " WHERE ALL(x IN nodes(path) WHERE x.projectId = $projectId) " : " ";
        String cypher = "MATCH (skill:CodeNode" + anchor + ") " +
            "MATCH path = (skill)-[:DEPENDS_ON*1.." + safeDepth + "]->(dep:CodeNode)" + containment +
            "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
            "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: type(rel), " +
            "weight: rel.weight, strength: rel.strength, description: rel.description}] AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        // Weighted transitive strength: each DEPENDS_ON hop's weight multiplied along the path
        // (decay — indirect deps are weaker), max across paths reaching the same dep. reduce()
        // propagates null when ANY hop lacks weight (honest "unknown"), and max() ignores those null
        // rows, so a dep keeps its strongest fully-weighted path's strength — or none if no path to it
        // is fully weighted. First use of weight in multi-hop traversal semantics.
        String strengthCypher = "MATCH (skill:CodeNode" + anchor + ") " +
            "MATCH path = (skill)-[:DEPENDS_ON*1.." + safeDepth + "]->(dep:CodeNode)" + containment +
            "WITH dep, reduce(s = 1.0, rel IN relationships(path) | s * rel.weight) AS pathStrength " +
            "WITH dep.id AS depId, max(pathStrength) AS strength " +
            "RETURN collect({id: depId, pathStrength: strength}) AS strengths";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("skillId", skillId);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allNodes = new ArrayList<>();
                List<Map<String, Object>> allEdges = new ArrayList<>();
                Set<String> seenNodeIds = new HashSet<>();
                Set<String> seenEdgeKeys = new HashSet<>();
                while (result.hasNext()) {
                    var chains = result.next().get("chains").asList(v -> v.asMap());
                    for (var chain : chains) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cNodes = (List<Map<String, Object>>) chain.get("nodes");
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> cEdges = (List<Map<String, Object>>) chain.get("edges");
                        for (var node : cNodes) {
                            String nid = String.valueOf(node.get("id"));
                            if (seenNodeIds.add(nid)) allNodes.add(node);
                        }
                        for (var edge : cEdges) {
                            String key = edge.get("source") + "-" + edge.get("target");
                            if (seenEdgeKeys.add(key)) allEdges.add(edge);
                        }
                    }
                }
                // Enrich each dependency node with its weighted transitive pathStrength when computable.
                Map<String, Double> depStrength = new LinkedHashMap<>();
                var strengthResult = tx.run(strengthCypher, params);
                if (strengthResult.hasNext()) {
                    var rows = strengthResult.next().get("strengths").asList(v -> v.asMap());
                    for (var row : rows) {
                        Object ps = row.get("pathStrength");
                        if (ps instanceof Number n) {
                            depStrength.put(String.valueOf(row.get("id")), n.doubleValue());
                        }
                    }
                }
                List<Map<String, Object>> enrichedNodes = new ArrayList<>(allNodes.size());
                for (var node : allNodes) {
                    Map<String, Object> m = new LinkedHashMap<>(node);
                    Double s = depStrength.get(String.valueOf(m.get("id")));
                    if (s != null) m.put("pathStrength", s);
                    enrichedNodes.add(m);
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", enrichedNodes);
                response.put("edges", allEdges);
                response.put("totalDependencies", enrichedNodes.size() - 1);
                response.put("summary", "Skill " + skillId + " has " + (allNodes.size() - 1) +
                    " transitive dependenc(ies) via DEPENDS_ON edges within depth " + safeDepth);
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillConflicts(String skillId, String projectId) {
        log.info("Finding conflicts for skill: {}", skillId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $skillId, projectId: $projectId}" : " {id: $skillId}";
        String filter = scoped ? " WHERE conflict.projectId = $projectId " : " ";
        // Bind the (symmetric, undirected) edge so its weight surfaces and orders the result —
        // strongest conflicts first. Map projection flattens edge weight/strength/description
        // onto the node's own properties (nodes never carry those keys, so it's non-destructive).
        String cypher = "MATCH (skill:CodeNode" + anchor + ")" + relPattern("CONFLICTS_WITH", "r") + "(conflict:CodeNode)" + filter +
            "WITH conflict, r ORDER BY coalesce(r.weight, 0) DESC " +
            "RETURN collect(DISTINCT conflict{.*, weight: r.weight, strength: r.strength, description: r.description}) AS conflicts, " +
            "count(DISTINCT conflict) AS total";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("skillId", skillId);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> conflicts = r.get("conflicts").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("conflicts", conflicts);
                    response.put("total", total);
                    response.put("summary", "Skill " + skillId + " conflicts with " + total + " other skill(s)");
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("conflicts", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No conflicts found for skill " + skillId);
                return empty;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillComplements(String skillId, String projectId) {
        log.info("Finding complements for skill: {}", skillId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $skillId, projectId: $projectId}" : " {id: $skillId}";
        String filter = scoped ? " WHERE complement.projectId = $projectId " : " ";
        // Bind the (symmetric, undirected) edge so its weight surfaces and orders the result —
        // strongest synergies first. Map projection flattens edge weight/strength/description
        // onto the node's own properties (nodes never carry those keys, so it's non-destructive).
        String cypher = "MATCH (skill:CodeNode" + anchor + ")" + relPattern("COMPLEMENTS", "r") + "(complement:CodeNode)" + filter +
            "WITH complement, r ORDER BY coalesce(r.weight, 0) DESC " +
            "RETURN collect(DISTINCT complement{.*, weight: r.weight, strength: r.strength, description: r.description}) AS complements, " +
            "count(DISTINCT complement) AS total";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("skillId", skillId);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> complements = r.get("complements").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("complements", complements);
                    response.put("total", total);
                    response.put("summary", "Skill " + skillId + " is complemented by " + total + " other skill(s)");
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("complements", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No complements found for skill " + skillId);
                return empty;
            });
        }
    }

    @Override
    public Map<String, Object> analyzeSkillCoverage(String projectId) {
        log.info("Analyzing skill coverage for project: {}", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " AND n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Aggregate stats per skill node: dependency count, complement count, conflict count
                // DEPENDS_ON is directed (out-edges = this skill's own dependencies); COMPLEMENTS and
                // CONFLICTS_WITH are symmetric, so they are matched undirected via relPattern — otherwise a
                // node only declared as the *target* of a complement/conflict would under-count (the bug
                // RelationSemantics centralises away).
                String cypher =
                    "MATCH (n:CodeNode) WHERE n.type = 'Skill'" + projectFilter + " " +
                    "OPTIONAL MATCH (n)" + relPattern("DEPENDS_ON") + "(dep:CodeNode) " +
                    "WITH n, count(DISTINCT dep) AS depCount " +
                    "OPTIONAL MATCH (n)" + relPattern("COMPLEMENTS") + "(comp:CodeNode) " +
                    "WITH n, depCount, count(DISTINCT comp) AS compCount " +
                    "OPTIONAL MATCH (n)" + relPattern("CONFLICTS_WITH") + "(conflict:CodeNode) " +
                    "WITH n, depCount, compCount, count(DISTINCT conflict) AS conflictCount " +
                    "RETURN n.id AS id, n.name AS name, n.category AS category, " +
                    "depCount, compCount, conflictCount " +
                    "ORDER BY depCount DESC, compCount DESC";

                var result = tx.run(cypher, params);
                List<Map<String, Object>> skills = new ArrayList<>();
                int totalDeps = 0;
                int totalComps = 0;
                int totalConflicts = 0;
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> skill = new LinkedHashMap<>();
                    skill.put("id", r.get("id").asString(""));
                    skill.put("name", r.get("name").asString(""));
                    skill.put("category", r.get("category").isNull() ? null : r.get("category").asString(""));
                    long depCnt = r.get("depCount").asLong();
                    long compCnt = r.get("compCount").asLong();
                    long confCnt = r.get("conflictCount").asLong();
                    skill.put("dependencyCount", depCnt);
                    skill.put("complementCount", compCnt);
                    skill.put("conflictCount", confCnt);
                    totalDeps += depCnt;
                    totalComps += compCnt;
                    totalConflicts += confCnt;
                    skills.add(skill);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("skills", skills);
                response.put("totalSkills", skills.size());
                response.put("totalDependencies", totalDeps);
                response.put("totalComplements", totalComps);
                response.put("totalConflicts", totalConflicts);
                response.put("summary", "Coverage analysis: " + skills.size() + " skill(s), " +
                    totalDeps + " total dependencies, " + totalComps + " complements, " +
                    totalConflicts + " conflicts");
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillsByCategory(String category, String projectId) {
        log.info("Finding skills by category: {}", category);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                StringBuilder cypher = new StringBuilder(
                    "MATCH (n:CodeNode) WHERE n.type = 'Skill' AND n.category = $category");
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("category", category);
                if (projectId != null && !projectId.isEmpty()) {
                    cypher.append(" AND n.projectId = $projectId");
                    params.put("projectId", projectId);
                }
                cypher.append(" RETURN properties(n) AS props ORDER BY n.name");

                var result = tx.run(cypher.toString(), params);
                List<Map<String, Object>> skills = new ArrayList<>();
                while (result.hasNext()) {
                    skills.add(result.next().get("props").asMap());
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("skills", skills);
                response.put("category", category);
                response.put("total", skills.size());
                response.put("summary", "Found " + skills.size() + " skill(s) in category '" + category + "'");
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillImpact(String skillId, int maxDepth, String projectId) {
        log.info("Analyzing impact for skill: {}", skillId);
        int safeDepth = Math.min(maxDepth, 10);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $skillId, projectId: $projectId}" : " {id: $skillId}";
        String containment = scoped ? " AND ALL(x IN nodes(path) WHERE x.projectId = $projectId)" : "";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("skillId", skillId);
                if (scoped) params.put("projectId", projectId);

                // Get all connected nodes (within the knowledge base when scoped) and aggregate by type.
                String impactCypher =
                    "MATCH path = (skill:CodeNode" + anchor + ")-[*1.." + safeDepth + "]-(affected:CodeNode) " +
                    "WHERE affected.id <> $skillId" + containment + " " +
                    "RETURN affected.type AS nodeType, labels(affected) AS labels, count(DISTINCT affected) AS affectedCount";

                var result = tx.run(impactCypher, params);
                List<Map<String, Object>> affectedByType = new ArrayList<>();
                int totalAffected = 0;
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> entry = new LinkedHashMap<>();
                    String nodeType = r.get("nodeType").isNull() ? "Unknown" : r.get("nodeType").asString("");
                    long count = r.get("affectedCount").asLong();
                    entry.put("nodeType", nodeType);
                    entry.put("count", count);
                    affectedByType.add(entry);
                    totalAffected += count;
                }

                // Also collect edge-type breakdown, weight-aware. We aggregate over DISTINCT edges
                // in the impact subgraph (the old `UNWIND rels ... count(*)` path-multiplied an edge
                // once per path it appeared on — an over-count); `usageCount` is now the true number
                // of distinct edges of that type. Per type we also surface how many of those edges
                // carry a canonical `weight` and their total/average strength, so impact reflects not
                // just how many relations a change touches but how *strong* they are. Null weights are
                // excluded (honest "unknown" — same no-fabricated-default rule as pathStrength).
                String edgeCypher =
                    "MATCH path = (skill:CodeNode" + anchor + ")-[*1.." + safeDepth + "]-(affected:CodeNode) " +
                    "WHERE affected.id <> $skillId" + containment + " " +
                    "UNWIND relationships(path) AS rel " +
                    "WITH DISTINCT rel " +
                    "RETURN type(rel) AS edgeType, count(rel) AS usageCount, " +
                    "count(rel.weight) AS weightedCount, " +
                    "sum(coalesce(rel.weight, 0.0)) AS totalWeight, " +
                    "avg(rel.weight) AS avgWeight " +
                    "ORDER BY usageCount DESC";

                var edgeResult = tx.run(edgeCypher, params);
                List<Map<String, Object>> edgeBreakdown = new ArrayList<>();
                long weightedEdgeCount = 0;
                double totalEdgeWeight = 0.0;
                while (edgeResult.hasNext()) {
                    Record r = edgeResult.next();
                    long weighted = r.get("weightedCount").asLong(0);
                    double typeWeight = round4(r.get("totalWeight").asDouble(0.0));
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("edgeType", r.get("edgeType").asString(""));
                    entry.put("usageCount", r.get("usageCount").asLong());
                    entry.put("weightedCount", weighted);
                    entry.put("totalWeight", typeWeight);
                    // avgWeight is null when no edge of this type carries a weight — omit it then.
                    if (weighted > 0 && !r.get("avgWeight").isNull()) {
                        entry.put("avgWeight", round4(r.get("avgWeight").asDouble()));
                    }
                    edgeBreakdown.add(entry);
                    weightedEdgeCount += weighted;
                    totalEdgeWeight += typeWeight;
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("skillId", skillId);
                response.put("affectedByType", affectedByType);
                response.put("edgeBreakdown", edgeBreakdown);
                response.put("totalAffectedNodes", totalAffected);
                // Aggregate weighted "blast mass": how many touched edges carry a weight and their sum.
                response.put("weightedEdgeCount", weightedEdgeCount);
                response.put("totalEdgeWeight", round4(totalEdgeWeight));
                response.put("maxDepth", safeDepth);
                String riskLevel = totalAffected >= 20 ? "high" : totalAffected >= 10 ? "medium" : "low";
                response.put("riskLevel", riskLevel);
                response.put("summary", "Skill " + skillId + " impacts " + totalAffected +
                    " node(s) across " + affectedByType.size() + " type(s) within depth " + safeDepth +
                    ", risk: " + riskLevel);
                return response;
            });
        }
    }

    @Override
    public Map<String, Object> findSkillSubstitutes(String skillId, String projectId) {
        log.info("Finding substitutes for skill: {}", skillId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $skillId, projectId: $projectId}" : " {id: $skillId}";
        String parentAnchor = scoped ? " {projectId: $projectId}" : "";
        String substituteFilter = scoped ? " AND substitute.projectId = $projectId" : "";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("skillId", skillId);
                if (scoped) params.put("projectId", projectId);

                // Find skills that share an EXTENDS parent with this skill
                String cypher =
                    "MATCH (skill:CodeNode" + anchor + ")-[:EXTENDS]->(parent:CodeNode" + parentAnchor + ") " +
                    "MATCH (substitute:CodeNode)-[:EXTENDS]->(parent) " +
                    "WHERE substitute.id <> $skillId" + substituteFilter + " " +
                    "RETURN collect(DISTINCT {id: substitute.id, name: substitute.name, " +
                    "type: substitute.type, category: substitute.category}) AS substitutes, " +
                    "collect(DISTINCT {id: parent.id, name: parent.name}) AS sharedParents, " +
                    "count(DISTINCT substitute) AS total";

                var result = tx.run(cypher, params);
                if (result.hasNext()) {
                    Record r = result.next();
                    List<Map<String, Object>> substitutes = r.get("substitutes").asList(v -> v.asMap());
                    List<Map<String, Object>> sharedParents = r.get("sharedParents").asList(v -> v.asMap());
                    long total = r.get("total").asLong();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("substitutes", substitutes);
                    response.put("sharedParents", sharedParents);
                    response.put("total", total);
                    response.put("summary", "Found " + total + " substitute skill(s) sharing " +
                        sharedParents.size() + " parent(s) with skill " + skillId);
                    return response;
                }
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("substitutes", List.of());
                empty.put("sharedParents", List.of());
                empty.put("total", 0L);
                empty.put("summary", "No substitutes found for skill " + skillId);
                return empty;
            });
        }
    }

    @Override
    public Map<String, Object> analyzeSkillGraph(String projectId) {
        log.info("Analyzing skill graph for project: {}", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String projectFilter = projectId != null && !projectId.isEmpty()
                    ? " WHERE n.projectId = $projectId" : "";
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

                // Node type distribution
                String nodeTypeCypher = "MATCH (n:CodeNode)" + projectFilter +
                    " RETURN n.type AS type, count(*) AS count ORDER BY count DESC";
                var nodeResult = tx.run(nodeTypeCypher, params);
                Map<String, Long> nodesByType = new LinkedHashMap<>();
                long totalNodes = 0;
                while (nodeResult.hasNext()) {
                    Record r = nodeResult.next();
                    String type = r.get("type").asString("Unknown");
                    long count = r.get("count").asLong();
                    nodesByType.put(type, count);
                    totalNodes += count;
                }

                // Edge type distribution
                String edgeTypeCypher = "MATCH ()-[r]->()" +
                    (projectId != null && !projectId.isEmpty() ? " WHERE startNode(r).projectId = $projectId" : "") +
                    " RETURN type(r) AS type, count(*) AS count ORDER BY count DESC";
                var edgeResult = tx.run(edgeTypeCypher, params);
                Map<String, Long> edgesByType = new LinkedHashMap<>();
                long totalEdges = 0;
                while (edgeResult.hasNext()) {
                    Record r = edgeResult.next();
                    String type = r.get("type").asString("Unknown");
                    long count = r.get("count").asLong();
                    edgesByType.put(type, count);
                    totalEdges += count;
                }

                // Category distribution among Skill nodes
                String categoryCypher = "MATCH (n:CodeNode) WHERE n.type = 'Skill'" +
                    (projectId != null && !projectId.isEmpty() ? " AND n.projectId = $projectId" : "") +
                    " RETURN n.category AS category, count(*) AS count ORDER BY count DESC";
                var categoryResult = tx.run(categoryCypher, params);
                Map<String, Long> categories = new LinkedHashMap<>();
                while (categoryResult.hasNext()) {
                    Record r = categoryResult.next();
                    String cat = r.get("category").isNull() ? "uncategorized" : r.get("category").asString("uncategorized");
                    long count = r.get("count").asLong();
                    categories.put(cat, count);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("totalNodes", totalNodes);
                response.put("totalEdges", totalEdges);
                response.put("nodesByType", nodesByType);
                response.put("edgesByType", edgesByType);
                response.put("categories", categories);
                response.put("summary", "Skill graph: " + totalNodes + " nodes, " + totalEdges +
                    " edges, " + categories.size() + " skill categories");
                return response;
            });
        }
    }

    // ==================== Advanced Analysis Operations ====================

    @Override
    public Map<String, Object> getSecurityAssessment(String projectId) {
        log.info("Getting security assessment for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            long totalNodes = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE $projectId IS NULL OR n.projectId = $projectId RETURN count(n) AS cnt",
                    params);
                return result.hasNext() ? result.next().get("cnt").asLong() : 0L;
            });

            List<Map<String, Object>> findings = new ArrayList<>();
            long[] severities = {0L, 0L}; // [high, medium]

            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'crypto' OR n.name CONTAINS 'encrypt' OR n.name CONTAINS 'decrypt' " +
                    "OR n.name CONTAINS 'password' OR n.name CONTAINS 'secret' OR n.name CONTAINS 'token' " +
                    "OR n.name CONTAINS 'auth' OR n.name CONTAINS 'ssl' OR n.name CONTAINS 'tls') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type, n.layer AS layer LIMIT 100",
                    params);
                while (result.hasNext()) {
                    Record r = result.next();
                    String name = r.get("name").asString("").toLowerCase();
                    String severity = (name.contains("password") || name.contains("secret") || name.contains("token")) ? "high" : "medium";
                    if ("high".equals(severity)) severities[0]++;
                    else severities[1]++;
                    findings.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString(""),
                        "layer", r.get("layer").asString(""),
                        "severity", severity,
                        "category", "security"
                    )));
                }
                return null;
            });

            String riskLevel = severities[0] > 0 ? "high" : severities[1] > 0 ? "medium" : "clean";
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("findings", findings);
            response.put("riskLevel", riskLevel);
            response.put("highSeverityCount", severities[0]);
            response.put("mediumSeverityCount", severities[1]);
            response.put("totalFindings", findings.size());
            response.put("totalScanned", totalNodes);
            response.put("summary", String.format("Security assessment: %s risk, %d findings (%d high, %d medium)",
                riskLevel, findings.size(), severities[0], severities[1]));
            return response;
        }
    }

    @Override
    public Map<String, Object> getEntryPoints(String projectId) {
        log.info("Getting entry points for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> entryPoints = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.type = 'Skill' OR n.name STARTS WITH 'onCreate' OR n.name STARTS WITH 'main' " +
                    "OR n.name STARTS WITH 'init' OR n.name STARTS WITH 'start' OR n.name STARTS WITH 'handle') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 100",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "nodeType", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Long> countByType = new LinkedHashMap<>();
            entryPoints.forEach(ep -> countByType.merge(String.valueOf(ep.get("nodeType")), 1L, Long::sum));

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("entryPoints", entryPoints);
            response.put("totalEntryPoints", entryPoints.size());
            response.put("countByType", countByType);
            response.put("summary", String.format("%d entry points found", entryPoints.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> detectFrameworkPatterns(String projectId) {
        log.info("Detecting framework patterns for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<String> categories = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "RETURN DISTINCT n.type AS type", params);
                List<String> cats = new ArrayList<>();
                while (result.hasNext()) {
                    cats.add(result.next().get("type").asString(""));
                }
                return cats;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("frameworks", List.of());
            response.put("totalFrameworks", categories.size());
            response.put("categories", categories);
            response.put("summary", String.format("%d framework patterns detected", categories.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> scanMalware(String projectId) {
        log.info("Scanning for malware indicators in project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            long suspiciousNodes = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'exec' OR n.name CONTAINS 'runtime' OR n.name CONTAINS 'process' " +
                    "OR n.name CONTAINS 'shell' OR n.name CONTAINS 'command' OR n.name CONTAINS 'reflect') " +
                    "RETURN count(n) AS cnt", params);
                return result.hasNext() ? result.next().get("cnt").asLong() : 0L;
            });

            long totalNodes = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) RETURN count(n) AS cnt",
                    params);
                return result.hasNext() ? result.next().get("cnt").asLong() : 0L;
            });

            int riskScore = totalNodes > 0 ? (int) Math.min(100, (suspiciousNodes * 100 / totalNodes)) : 0;

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("riskScore", riskScore);
            response.put("suspiciousNodeCount", suspiciousNodes);
            response.put("totalNodes", totalNodes);
            response.put("summary", String.format("Malware scan: risk score %d, %d suspicious nodes", riskScore, suspiciousNodes));
            return response;
        }
    }

    @Override
    public Map<String, Object> extractSecrets(String projectId) {
        log.info("Extracting secrets for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> secrets = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'key' OR n.name CONTAINS 'password' OR n.name CONTAINS 'secret' " +
                    "OR n.name CONTAINS 'token' OR n.name CONTAINS 'credential' OR n.name CONTAINS 'api_key') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("secrets", secrets);
            response.put("totalSecrets", secrets.size());
            response.put("summary", String.format("%d potential secrets found", secrets.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeAntiRE(String projectId) {
        log.info("Analyzing anti-RE defenses for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> defenses = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'debug' OR n.name CONTAINS 'emulator' OR n.name CONTAINS 'root' " +
                    "OR n.name CONTAINS 'tamper' OR n.name CONTAINS 'obfusc') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("defenses", defenses);
            response.put("totalDefenses", defenses.size());
            response.put("hasAntiDebug", defenses.stream().anyMatch(d -> String.valueOf(d.get("name")).toLowerCase().contains("debug")));
            response.put("hasAntiEmulator", defenses.stream().anyMatch(d -> String.valueOf(d.get("name")).toLowerCase().contains("emulator")));
            response.put("summary", String.format("%d anti-RE defenses found", defenses.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeBackgroundTasks(String projectId) {
        log.info("Analyzing background tasks for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> tasks = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'async' OR n.name CONTAINS 'thread' OR n.name CONTAINS 'schedule' " +
                    "OR n.name CONTAINS 'background' OR n.name CONTAINS 'timer' OR n.name CONTAINS 'worker') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("tasks", tasks);
            response.put("totalTasks", tasks.size());
            response.put("summary", String.format("%d background tasks found", tasks.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeJniInteraction(String projectId) {
        log.info("Analyzing JNI interactions for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> nativeMethods = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND (n.name CONTAINS 'native' OR n.name CONTAINS 'jni' OR n.name CONTAINS 'Native' " +
                    "OR n.layer = 'Native') " +
                    "RETURN n.id AS id, n.name AS name, n.type AS type LIMIT 50",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "type", r.get("type").asString("")
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("nativeMethods", nativeMethods);
            response.put("nativeMethodCount", nativeMethods.size());
            response.put("dynamicRegistrationCount", 0);
            response.put("summary", String.format("%d JNI/native methods found", nativeMethods.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> getClassHierarchy(String nodeId, String projectId) {
        log.info("Getting class hierarchy for node: {}", nodeId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        String anchor = scoped ? " {id: $id, projectId: $projectId}" : " {id: $id}";
        String upFilter = scoped ? " WHERE target.projectId = $projectId" : "";
        String downFilter = scoped ? " WHERE source.projectId = $projectId" : "";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", nodeId);
        if (scoped) params.put("projectId", projectId);
        try (Session session = client.session()) {
            List<Map<String, Object>> superTypes = new ArrayList<>();
            List<Map<String, Object>> subTypes = new ArrayList<>();
            List<Map<String, Object>> interfaces = new ArrayList<>();

            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode" + anchor + ")-[r:EXTENDS|IMPLEMENTS]->(target)" + upFilter + " " +
                    "RETURN target.id AS id, target.name AS name, target.type AS type, type(r) AS relType",
                    params);
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> node = new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "nodeType", r.get("type").asString("")
                    ));
                    String relType = r.get("relType").asString("");
                    if (relType.contains("IMPLEMENTS")) interfaces.add(node);
                    else superTypes.add(node);
                }
                return null;
            });

            session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (source)-[r:EXTENDS|IMPLEMENTS]->(n:CodeNode" + anchor + ")" + downFilter + " " +
                    "RETURN source.id AS id, source.name AS name, source.type AS type",
                    params);
                while (result.hasNext()) {
                    Record r = result.next();
                    subTypes.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "name", r.get("name").asString(""),
                        "nodeType", r.get("type").asString("")
                    )));
                }
                return null;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("superTypes", superTypes);
            response.put("subTypes", subTypes);
            response.put("interfaces", interfaces);
            response.put("summary", String.format("Hierarchy: %d supertypes, %d subtypes, %d interfaces",
                superTypes.size(), subTypes.size(), interfaces.size()));
            return response;
        }
    }

    @Override
    public Map<String, Object> analyzeStringIntelligence(String projectId) {
        log.info("Analyzing string intelligence for project: {}", projectId);
        try (Session session = client.session()) {
            Map<String, Object> params = projectId != null ? Map.of("projectId", (Object) projectId) : Map.of();

            List<Map<String, Object>> classifiedStrings = session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE ($projectId IS NULL OR n.projectId = $projectId) " +
                    "AND n.type = 'Parameter' " +
                    "RETURN n.id AS id, n.name AS value, n.paramType AS category LIMIT 200",
                    params);
                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    String category = r.get("category").asString("general");
                    String risk = "low";
                    if (category.contains("credential") || category.contains("password")) risk = "high";
                    else if (category.contains("url") || category.contains("config")) risk = "medium";
                    list.add(new LinkedHashMap<>(Map.of(
                        "nodeId", (Object) r.get("id").asString(""),
                        "value", r.get("value").asString(""),
                        "category", category,
                        "risk", risk
                    )));
                }
                return list;
            });

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("strings", classifiedStrings);
            response.put("totalClassified", classifiedStrings.size());
            response.put("summary", String.format("%d strings classified", classifiedStrings.size()));
            return response;
        }
    }

    // ==================== Version Timeline Operations ====================
    // A versioned knowledge base (one product = one projectId) tracks its release
    // history as :Version nodes, the API surface of each release as :Api snapshot
    // nodes (id carries the version suffix), wired via (:Api)-[:DEFINED_IN]->(:Version)
    // and (:Api@vN)-[:EVOLVED_FROM]->(:Api@vN-1). These three reads back that model.

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /** Extracts the trailing {@code @vN} version suffix from a namespaced Api snapshot id. */
    private static int apiIdVersion(String apiId) {
        if (apiId == null) return Integer.MAX_VALUE;
        int at = apiId.lastIndexOf('@');
        if (at < 0 || at + 1 >= apiId.length()) return Integer.MAX_VALUE;
        String suffix = apiId.substring(at + 1); // "v14" (or bare "14")
        return parseIntSafe(suffix.startsWith("v") ? suffix.substring(1) : suffix);
    }

    /**
     * Lists every {@code :Version} node in a knowledge base, ordered by numeric version
     * ascending (oldest first). Purely single-KB — matched on {@code projectId} so a
     * shared Neo4j instance never leaks another project's versions.
     */
    @Override
    public Map<String, Object> listVersions(String projectId) {
        log.info("Listing versions for project: {}", projectId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        Map<String, Object> params = new LinkedHashMap<>();
        if (scoped) params.put("projectId", projectId);
        String match = scoped ? "MATCH (v:Version {projectId: $projectId})" : "MATCH (v:Version)";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(match +
                    " RETURN v.id AS id, v.name AS name, v.version AS version, v.product AS product, " +
                    "v.releasedAt AS releasedAt, v.description AS description", params);
                List<Map<String, Object>> versions = new ArrayList<>();
                while (result.hasNext()) {
                    Record r = result.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString());
                    m.put("name", r.get("name").asString(""));
                    m.put("version", r.get("version").asString(""));
                    m.put("product", r.get("product").asString(""));
                    m.put("releasedAt", r.get("releasedAt").asString(""));
                    m.put("description", r.get("description").asString(""));
                    versions.add(m);
                }
                versions.sort(Comparator.comparingInt(v -> parseIntSafe(String.valueOf(v.get("version")))));
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("versions", versions);
                response.put("total", versions.size());
                response.put("summary", versions.size() + " version(s) tracked in project " + projectId);
                return response;
            });
        }
    }

    /**
     * Returns the API surface of a single {@code :Version}: every {@code :Api} node wired to it via
     * {@code DEFINED_IN}. Includes the version itself (or {@code null} when the versionId is unknown)
     * plus each API snapshot's id/name/stableKey/signature/params/apiSince/deprecatedIn.
     */
    @Override
    public Map<String, Object> listVersionApis(String versionId, String projectId) {
        log.info("Listing APIs for version {} in project {}", versionId, projectId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("versionId", versionId);
        if (scoped) params.put("projectId", projectId);
        String versionAnchor = scoped
            ? " {id: $versionId, projectId: $projectId}"
            : " {id: $versionId}";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                Map<String, Object> version = null;
                var versionResult = tx.run("MATCH (v:Version" + versionAnchor + ")" +
                    " RETURN v.id AS id, v.name AS name, v.version AS version, v.releasedAt AS releasedAt, v.description AS description",
                    params);
                if (versionResult.hasNext()) {
                    Record vr = versionResult.next();
                    version = new LinkedHashMap<>();
                    version.put("id", vr.get("id").asString());
                    version.put("name", vr.get("name").asString(""));
                    version.put("version", vr.get("version").asString(""));
                    version.put("releasedAt", vr.get("releasedAt").asString(""));
                    version.put("description", vr.get("description").asString(""));
                }
                List<Map<String, Object>> apis = new ArrayList<>();
                var apiResult = tx.run("MATCH (v:Version" + versionAnchor + ")<-[:DEFINED_IN]-(api:Api)" +
                    " RETURN api.id AS id, api.name AS name, api.stableKey AS stableKey, api.signature AS signature, " +
                    "api.params AS params, api.apiSince AS apiSince, api.deprecatedIn AS deprecatedIn",
                    params);
                while (apiResult.hasNext()) {
                    Record r = apiResult.next();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.get("id").asString());
                    m.put("name", r.get("name").asString(""));
                    m.put("stableKey", r.get("stableKey").asString(""));
                    m.put("signature", r.get("signature").asString(""));
                    m.put("params", r.get("params").asString());
                    m.put("apiSince", r.get("apiSince").asString(""));
                    // deprecatedIn is genuinely optional — null means "no deprecation marker".
                    m.put("deprecatedIn", r.get("deprecatedIn").asString(null));
                    apis.add(m);
                }
                apis.sort(Comparator.comparing(a -> String.valueOf(a.get("name"))));
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("version", version);
                response.put("apis", apis);
                response.put("total", apis.size());
                response.put("summary", (version != null ? version.get("name") : versionId) + " defines " + apis.size() + " API(s)");
                return response;
            });
        }
    }

    /**
     * Builds the cross-version evolution timeline for one logical API, identified by its
     * {@code stableKey}. Every {@code :Api} snapshot with that key (one per version) is
     * returned along with its owning {@code :Version} and its {@code EVOLVED_FROM}
     * predecessor edge (description = change summary, weight = change magnitude).
     * Nodes are ordered oldest → newest by numeric version. Both endpoints of the
     * timeline edge are {@code projectId}-anchored, so traversal cannot leak across KBs.
     */
    @Override
    public Map<String, Object> getApiTimeline(String stableKey, String projectId) {
        log.info("Building timeline for stableKey {} in project {}", stableKey, projectId);
        boolean scoped = projectId != null && !projectId.isEmpty();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("stableKey", stableKey);
        if (scoped) params.put("projectId", projectId);
        String apiAnchor = scoped
            ? " {stableKey: $stableKey, projectId: $projectId}"
            : " {stableKey: $stableKey}";
        String versionFilter = scoped ? " {projectId: $projectId}" : "";
        String prevFilter = scoped ? " {projectId: $projectId}" : "";
        String cypher = "MATCH (api:Api" + apiAnchor + ") " +
            "OPTIONAL MATCH (api)-[:DEFINED_IN]->(v:Version" + versionFilter + ") " +
            "OPTIONAL MATCH (api)-[ev:EVOLVED_FROM]->(prev:Api" + prevFilter + ") " +
            "WITH api, v, ev, prev " +
            "RETURN collect(DISTINCT {id: api.id, name: api.name, stableKey: api.stableKey, " +
            "signature: api.signature, params: api.params, apiSince: api.apiSince, deprecatedIn: api.deprecatedIn, " +
            "versionId: v.id, version: v.version, releasedAt: v.releasedAt}) AS nodes, " +
            "collect(DISTINCT {from: endNode(ev).id, to: startNode(ev).id, description: ev.description, weight: ev.weight, strength: ev.strength}) AS edges";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                if (!result.hasNext()) {
                    Map<String, Object> empty = new LinkedHashMap<>();
                    empty.put("stableKey", stableKey);
                    empty.put("nodes", List.of());
                    empty.put("edges", List.of());
                    empty.put("totalVersions", 0);
                    empty.put("summary", "No API snapshots found for " + stableKey);
                    return empty;
                }
                Record r = result.next();
                // asList() returns an immutable driver-backed list — copy into ArrayList before
                // mutating (removeIf/sort), otherwise UnsupportedOperationException.
                List<Map<String, Object>> nodes = new ArrayList<>(r.get("nodes").asList(v -> v.asMap()));
                List<Map<String, Object>> edges = new ArrayList<>(r.get("edges").asList(v -> v.asMap()));
                // OPTIONAL MATCH can produce null-filled map entries when a snapshot lacks a version/edge.
                nodes.removeIf(n -> n.get("id") == null);
                edges.removeIf(e -> e.get("from") == null);
                nodes.sort(Comparator.comparingInt(n -> parseIntSafe(String.valueOf(n.get("version")))));
                // EVOLVED_FROM points newer→older (from = predecessor). Order edges oldest→newest by
                // the predecessor's version so the timeline reads left-to-right.
                edges.sort(Comparator.comparingInt(e -> apiIdVersion(String.valueOf(e.get("from")))));
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("stableKey", stableKey);
                response.put("nodes", nodes);
                response.put("edges", edges);
                response.put("totalVersions", nodes.size());
                response.put("summary", stableKey + " tracked across " + nodes.size() + " version(s)");
                return response;
            });
        }
    }
}
