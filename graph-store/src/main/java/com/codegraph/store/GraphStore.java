package com.codegraph.store;

import java.util.*;

/**
 * Interface defining the graph query operations used by the web controller layer.
 * Extracted to enable easy mocking in unit tests without Mockito inline-agent requirements.
 */
public interface GraphStore {

    Map<String, Object> getStats(String projectId);

    Map<String, Object> findNodesPaged(String type, String layer, String search, String projectId, int limit, int offset);

    Optional<Map<String, Object>> findNodeById(String id);

    Map<String, Object> findNeighbors(String nodeId, int depth);

    Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId);

    Map<String, Object> findCallChain(String startNodeId, int maxDepth, List<String> edgeTypes, String projectId);

    Map<String, Object> findCallers(String nodeId, int maxDepth, List<String> edgeTypes, String projectId);

    Map<String, Object> findStringBackrefs(String value, String projectId);

    Map<String, Object> findNodeScope(String nodeId, String projectId);

    Map<String, Object> analyzePermissions(List<String> nodeIds, String projectId);

    Map<String, Object> analyzeChainSemantics(String startNodeId, int maxDepth, String projectId);

    Map<String, Object> findReachabilityPaths(String sourceId, String targetId, int maxDepth, String projectId);

    Map<String, Object> findFullGraph(int nodeLimit, String projectId);

    void clearAll();

    List<Map<String, Object>> searchNodes(String query, int limit, String projectId);

    Map<String, Object> searchStrings(String query, String projectId, int limit, int offset);

    List<Map<String, Object>> findMethodPatterns(String methodPattern, String projectId, int limit);

    Map<String, Object> exportGraph(String format, String projectId, int limit);

    boolean renameNode(String nodeId, String displayName);

    boolean annotateNode(String nodeId, String key, String value);

    Map<String, Object> findEntryPoints(String projectId);

    Map<String, Object> assessSecurity(String projectId);

    Map<String, Object> detectFrameworkPatterns(String projectId);

    Map<String, Object> findCrossProjectDiff(String projectA, String projectB);

    Map<String, Object> traceDataFlow(String sourceNodeId, String fieldName, int maxDepth, String projectId);

    // Round 18: Advanced RE chain analysis
    Map<String, Object> traceTaintFlow(String sourceId, List<String> sinkTypes, int maxDepth, String projectId);
    Map<String, Object> findClassHierarchy(String classId, String projectId);
    Map<String, Object> findOverrideChain(String methodId, String projectId);
    Map<String, Object> resolveVirtualDispatch(String methodId, String projectId);
    Map<String, Object> analyzeIcc(String projectId);
    Map<String, Object> findFeatureChain(String templateName, String projectId, int maxDepth);
    Map<String, Object> analyzeObfuscation(String projectId);
    Map<String, Object> inferNodePurpose(String nodeId, String projectId);
    Map<String, Object> detectDeadCode(String projectId);

    // Round 19: Deep chain analysis
    Map<String, Object> analyzeCryptoChains(String projectId);
    Map<String, Object> analyzeNetworkEndpoints(String projectId);
    Map<String, Object> semanticDiff(String projectA, String projectB);
    Map<String, Object> generateAnalysisReport(String projectId);

    // Round 20: RE defense & attack surface
    Map<String, Object> analyzeAntiRE(String projectId);
    Map<String, Object> analyzeAttackSurface(String projectId);
    Map<String, Object> analyzeStringIntelligence(String projectId, int limit);

    // Round 21: Malware config library
    Map<String, Object> scanMalware(String projectId);
    Map<String, Object> auditConfigSecurity(String projectId);
    Map<String, Object> scanLibraryVulnerabilities(String projectId);

    // Round 22: Secret similarity impact instruction
    Map<String, Object> extractSecrets(String projectId);
    Map<String, Object> detectCodeSimilarity(String projectId, double threshold);
    Map<String, Object> analyzeImpact(String nodeId, String projectId, int maxDepth);
    Map<String, Object> analyzeInstructionPatterns(String projectId);

    // Round 23: Background permission datastructure report
    Map<String, Object> analyzeBackgroundTasks(String projectId);
    Map<String, Object> analyzePermissionFlow(String projectId);
    Map<String, Object> analyzeDataStructures(String projectId);

    // Round 24: Resource JNI Manifest ControlFlow
    Map<String, Object> analyzeResourceRefs(String projectId);
    Map<String, Object> analyzeJniInteraction(String projectId);
    Map<String, Object> analyzeManifestDeep(String projectId);
    Map<String, Object> analyzeControlFlowFeatures(String projectId);
}
