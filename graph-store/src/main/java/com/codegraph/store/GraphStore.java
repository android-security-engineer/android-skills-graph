package com.codegraph.store;

import java.util.*;

/**
 * Interface defining the graph query operations used by the web controller layer.
 * Supports generic graph operations and Skill-specific knowledge graph queries.
 */
public interface GraphStore {

    // ==================== Schema ====================

    /**
     * Idempotently ensures the Neo4j schema is in place: a composite uniqueness
     * constraint on {@code (:CodeNode {projectId, id})}, supporting indexes, and
     * per-type secondary-label backfill. Safe to call on every startup.
     */
    void ensureSchema();

    // ==================== Generic Graph Operations ====================

    Map<String, Object> getStats(String projectId);

    Map<String, Object> findNodesPaged(String type, String layer, String search, String projectId, int limit, int offset);

    Optional<Map<String, Object>> findNodeById(String id, String projectId);

    Map<String, Object> findNeighbors(String nodeId, int depth, String projectId);

    Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId);

    Map<String, Object> findCallChain(String startNodeId, int maxDepth, List<String> edgeTypes, String projectId);

    Map<String, Object> findCallers(String nodeId, int maxDepth, List<String> edgeTypes, String projectId);

    Map<String, Object> findReachabilityPaths(String sourceId, String targetId, int maxDepth, String projectId);

    Map<String, Object> findFullGraph(int nodeLimit, String projectId);

    /**
     * Deletes <em>only</em> the nodes (and edges) belonging to {@code projectId}, plus its
     * {@code :Project} hub. Never a whole-database delete — isolation against other projects
     * sharing the same Neo4j instance.
     */
    void clearProject(String projectId);

    List<Map<String, Object>> searchNodes(String query, int limit, String projectId);

    Map<String, Object> searchStrings(String query, String projectId, int limit, int offset);

    List<Map<String, Object>> findMethodPatterns(String methodPattern, String projectId, int limit);

    Map<String, Object> exportGraph(String format, String projectId, int limit);

    boolean renameNode(String nodeId, String displayName, String projectId);

    boolean annotateNode(String nodeId, String key, String value, String projectId);

    Map<String, Object> batchQuery(List<Map<String, Object>> queries);

    // ==================== Project CRUD ====================

    Map<String, Object> createProject(String name, String description);

    List<Map<String, Object>> listProjects();

    Map<String, Object> getProject(String projectId);

    boolean deleteProject(String projectId);

    /**
     * Upserts a knowledge-base hub ({@code :Project}) under an externally-chosen id,
     * bridging the JPA {@code Project} entity and the Neo4j graph so both share one id.
     */
    void upsertKnowledgeBase(String projectId, String name, String description);

    // ==================== Knowledge-base relations ====================

    /** Links two knowledge bases with a typed {@code (:Project)-[:TYPE]->(:Project)} relationship. */
    Map<String, Object> linkKnowledgeBases(String sourceId, String targetId, String type, String description);

    /** Returns all knowledge-base relationships touching {@code projectId}, both directions. */
    List<Map<String, Object>> getKnowledgeBaseRelations(String projectId);

    /** Removes KB relationships between two hubs ({@code type} null = any). Returns true if any deleted. */
    boolean unlinkKnowledgeBases(String sourceId, String targetId, String type);

    // ==================== Fine-grained node/edge CRUD ====================

    /**
     * Creates or updates a single node on the composite {@code (projectId, id)} identity
     * (per-type label + {@code CONTAINS} wiring, like bulk import). Returns the node's properties.
     */
    Map<String, Object> upsertNode(String projectId, String id, String type, Map<String, Object> props);

    /** Deletes a node (and its relationships) by {@code (projectId, id)}. Returns true if one was removed. */
    boolean deleteNode(String projectId, String id);

    /**
     * Creates or updates a directed edge between two <em>existing</em> nodes (native relationship type,
     * {@code strength}→{@code weight} normalized). Returns the edge's properties, or {@code null} if an
     * endpoint is missing.
     */
    Map<String, Object> upsertEdge(String projectId, String sourceId, String targetId,
                                   String type, Map<String, Object> props);

    /** Deletes edge(s) of {@code type} between two nodes (undirected for symmetric types). Returns true if any removed. */
    boolean deleteEdge(String projectId, String sourceId, String targetId, String type);

    // ==================== Cross-knowledge-base node links ====================

    /** Reports whether a node with {@code id} exists in knowledge base {@code projectId}. */
    boolean nodeExists(String projectId, String id);

    /**
     * Links two nodes in <em>different</em> knowledge bases (both endpoints must exist).
     * Returns {@code null} if either endpoint is absent.
     */
    Map<String, Object> linkNodesAcrossKnowledgeBases(String sourceProjectId, String sourceId,
                                                      String targetProjectId, String targetId,
                                                      String type, String description);

    /** Lists every cross-KB link with an endpoint in {@code projectId}. */
    List<Map<String, Object>> getCrossKbLinks(String projectId);

    // ==================== Data Import ====================

    int importNodes(List<com.codegraph.model.BaseNode> nodes, String projectId);

    int importEdges(List<com.codegraph.model.edges.BaseEdge> edges, String projectId);

    // ==================== Skill-Specific Operations ====================

    Map<String, Object> findSkillDependencies(String skillId, int maxDepth, String projectId);

    Map<String, Object> findSkillConflicts(String skillId, String projectId);

    Map<String, Object> findSkillComplements(String skillId, String projectId);

    Map<String, Object> analyzeSkillCoverage(String projectId);

    Map<String, Object> findSkillsByCategory(String category, String projectId);

    Map<String, Object> findSkillImpact(String skillId, int maxDepth, String projectId);

    Map<String, Object> findSkillSubstitutes(String skillId, String projectId);

    Map<String, Object> analyzeSkillGraph(String projectId);

    // ==================== Advanced Analysis Operations ====================

    Map<String, Object> getSecurityAssessment(String projectId);

    Map<String, Object> getEntryPoints(String projectId);

    Map<String, Object> detectFrameworkPatterns(String projectId);

    Map<String, Object> scanMalware(String projectId);

    Map<String, Object> extractSecrets(String projectId);

    Map<String, Object> analyzeAntiRE(String projectId);

    Map<String, Object> analyzeBackgroundTasks(String projectId);

    Map<String, Object> analyzeJniInteraction(String projectId);

    Map<String, Object> getClassHierarchy(String nodeId, String projectId);

    Map<String, Object> analyzeStringIntelligence(String projectId);

    // ==================== Version Timeline Operations ====================
    // A versioned knowledge base (one product = one projectId) tracks its release history
    // as :Version nodes, the API surface of each release as :Api snapshot nodes (id carries
    // the version suffix), wired via (:Api)-[:DEFINED_IN]->(:Version) and
    // (:Api@vN)-[:EVOLVED_FROM]->(:Api@vN-1).

    /** Lists every {@code :Version} node in a knowledge base, oldest first. */
    Map<String, Object> listVersions(String projectId);

    /** Returns the {@code :Api} surface of one {@code :Version} (via {@code DEFINED_IN}). */
    Map<String, Object> listVersionApis(String versionId, String projectId);

    /** Builds the cross-version evolution timeline for one logical API by {@code stableKey}. */
    Map<String, Object> getApiTimeline(String stableKey, String projectId);
}
