package com.codegraph.store;

import java.util.*;

/**
 * Interface defining the graph query operations used by the web controller layer.
 * Supports generic graph operations and Skill-specific knowledge graph queries.
 */
public interface GraphStore {

    // ==================== Generic Graph Operations ====================

    Map<String, Object> getStats(String projectId);

    Map<String, Object> findNodesPaged(String type, String layer, String search, String projectId, int limit, int offset);

    Optional<Map<String, Object>> findNodeById(String id);

    Map<String, Object> findNeighbors(String nodeId, int depth);

    Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId);

    Map<String, Object> findCallChain(String startNodeId, int maxDepth, List<String> edgeTypes, String projectId);

    Map<String, Object> findCallers(String nodeId, int maxDepth, List<String> edgeTypes, String projectId);

    Map<String, Object> findReachabilityPaths(String sourceId, String targetId, int maxDepth, String projectId);

    Map<String, Object> findFullGraph(int nodeLimit, String projectId);

    void clearAll();

    List<Map<String, Object>> searchNodes(String query, int limit, String projectId);

    Map<String, Object> searchStrings(String query, String projectId, int limit, int offset);

    List<Map<String, Object>> findMethodPatterns(String methodPattern, String projectId, int limit);

    Map<String, Object> exportGraph(String format, String projectId, int limit);

    boolean renameNode(String nodeId, String displayName);

    boolean annotateNode(String nodeId, String key, String value);

    Map<String, Object> batchQuery(List<Map<String, Object>> queries);

    // ==================== Project CRUD ====================

    Map<String, Object> createProject(String name, String description);

    List<Map<String, Object>> listProjects();

    Map<String, Object> getProject(String projectId);

    boolean deleteProject(String projectId);

    // ==================== Data Import ====================

    int importNodes(List<com.codegraph.model.BaseNode> nodes, String projectId);

    int importEdges(List<com.codegraph.model.edges.BaseEdge> edges, String projectId);

    // ==================== Skill-Specific Operations ====================

    Map<String, Object> findSkillDependencies(String skillId, int maxDepth);

    Map<String, Object> findSkillConflicts(String skillId);

    Map<String, Object> findSkillComplements(String skillId);

    Map<String, Object> analyzeSkillCoverage(String projectId);

    Map<String, Object> findSkillsByCategory(String category, String projectId);

    Map<String, Object> findSkillImpact(String skillId, int maxDepth);

    Map<String, Object> findSkillSubstitutes(String skillId);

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

    Map<String, Object> getClassHierarchy(String nodeId);

    Map<String, Object> analyzeStringIntelligence(String projectId);
}
