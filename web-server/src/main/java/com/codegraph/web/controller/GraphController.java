package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.exception.NodeNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/graph")
@Validated
@Tag(name = "Graph API", description = "Skill knowledge graph query endpoints")
public class GraphController {

    private static final Logger log = LoggerFactory.getLogger(GraphController.class);
    private final GraphStore repository;

    public GraphController(GraphStore repository) {
        this.repository = repository;
    }

    private Map<String, Object> enrichWithSummary(Map<String, Object> data, String operation) {
        if (data == null || data.containsKey("summary")) return data;
        StringBuilder sb = new StringBuilder();
        sb.append(operation);
        if (data.containsKey("totalNodes")) {
            sb.append(": ").append(data.get("totalNodes")).append(" nodes, ").append(data.get("totalEdges")).append(" edges");
        } else if (data.containsKey("nodes")) {
            int count = ((List<?>) data.get("nodes")).size();
            sb.append(": ").append(count).append(" node(s) found");
        } else if (data.containsKey("total")) {
            sb.append(": ").append(data.get("total")).append(" result(s)");
        } else if (data.containsKey("strings")) {
            int count = ((List<?>) data.get("strings")).size();
            sb.append(": ").append(count).append(" string(s) found");
        } else if (data.containsKey("edges")) {
            int nodes = ((List<?>) data.getOrDefault("nodes", List.of())).size();
            int edges = ((List<?>) data.get("edges")).size();
            sb.append(": ").append(nodes).append(" nodes, ").append(edges).append(" edges");
        }
        data.put("summary", sb.toString());
        return data;
    }

    private Map<String, Object> summarizeIfRequested(Map<String, Object> data, boolean summaryOnly) {
        if (data == null) return data;
        if (summaryOnly) {
            Map<String, Object> summaryOnlyResponse = new LinkedHashMap<>();
            summaryOnlyResponse.put("summary", data.getOrDefault("summary", ""));
            if (data.containsKey("total")) summaryOnlyResponse.put("total", data.get("total"));
            if (data.containsKey("totalNodes")) summaryOnlyResponse.put("totalNodes", data.get("totalNodes"));
            if (data.containsKey("totalEdges")) summaryOnlyResponse.put("totalEdges", data.get("totalEdges"));
            if (data.containsKey("totalPaths")) summaryOnlyResponse.put("totalPaths", data.get("totalPaths"));
            if (data.containsKey("nodesByType")) summaryOnlyResponse.put("nodesByType", data.get("nodesByType"));
            if (data.containsKey("edgesByType")) summaryOnlyResponse.put("edgesByType", data.get("edgesByType"));
            if (data.containsKey("categories")) summaryOnlyResponse.put("categories", data.get("categories"));
            return summaryOnlyResponse;
        }
        return data;
    }

    @Operation(summary = "Health check", description = "Check API and Neo4j database connectivity.")
    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> status = new LinkedHashMap<>();
        try {
            Map<String, Object> stats = repository.getStats(null);
            status.put("neo4j", "UP");
            status.put("totalNodes", stats.getOrDefault("totalNodes", 0));
            status.put("totalEdges", stats.getOrDefault("totalEdges", 0));
        } catch (Exception e) {
            status.put("neo4j", "DOWN");
            status.put("error", e.getMessage());
        }
        return ApiResponse.ok(status);
    }

    @Operation(summary = "Get graph statistics", description = "Returns total node/edge counts, distribution by type and layer.")
    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> getStats(
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "false") boolean summaryOnly) {
        return ApiResponse.ok(summarizeIfRequested(enrichWithSummary(repository.getStats(projectId), "Graph stats"), summaryOnly));
    }

    @Operation(summary = "Search nodes with pagination", description = "Find nodes by type, layer, or name pattern. Supports pagination.")
    @GetMapping("/nodes")
    public ApiResponse<Map<String, Object>> findNodesPaged(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String layer,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(500) int limit,
            @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return ApiResponse.ok(enrichWithSummary(repository.findNodesPaged(type, layer, search, projectId, limit, offset), "Node search"));
    }

    @Operation(summary = "Get node details", description = "Retrieve full details of a specific node by its ID.")
    @GetMapping("/nodes/detail")
    public ApiResponse<Map<String, Object>> getNode(@RequestParam String id) {
        return repository.findNodeById(id)
            .map(ApiResponse::ok)
            .orElseThrow(() -> new NodeNotFoundException(id));
    }

    @Operation(summary = "Get node neighbors", description = "Traverse the graph from a node and return all neighbors up to the specified depth.")
    @GetMapping("/nodes/neighbors")
    public ApiResponse<Map<String, Object>> getNeighbors(
            @RequestParam String id,
            @RequestParam(defaultValue = "1") @Min(1) @Max(20) int depth) {
        return ApiResponse.ok(enrichWithSummary(repository.findNeighbors(id, depth), "Neighbors"));
    }

    @Operation(summary = "Find shortest path", description = "Find the shortest path between two nodes in the graph.")
    @GetMapping("/nodes/path")
    public ApiResponse<Map<String, Object>> findPath(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(enrichWithSummary(repository.findShortestPath(sourceId, targetId, projectId), "Path"));
    }

    @Operation(summary = "Trace forward call chain", description = "Follow edges from a starting node within the specified depth.")
    @GetMapping("/nodes/callchain")
    public ApiResponse<Map<String, Object>> getCallChain(
            @RequestParam String id,
            @RequestParam(defaultValue = "5") @Min(1) @Max(20) int depth,
            @RequestParam(required = false) List<String> edgeTypes) {
        return ApiResponse.ok(enrichWithSummary(repository.findCallChain(id, depth, edgeTypes, null), "Call chain"));
    }

    @Operation(summary = "Find callers (reverse trace)", description = "Find all nodes that connect to the target node.")
    @GetMapping("/nodes/callers")
    public ApiResponse<Map<String, Object>> getCallers(
            @RequestParam String id,
            @RequestParam(defaultValue = "3") @Min(1) @Max(20) int depth,
            @RequestParam(required = false) List<String> edgeTypes,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findCallers(id, depth, edgeTypes, projectId));
    }

    @Operation(summary = "Reachability analysis", description = "Find all paths from source to target node.")
    @GetMapping("/nodes/reachability")
    public ApiResponse<Map<String, Object>> getReachability(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(defaultValue = "6") @Min(1) @Max(20) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findReachabilityPaths(sourceId, targetId, maxDepth, projectId));
    }

    @Operation(summary = "Export full graph", description = "Return the entire graph or a large subset.")
    @GetMapping("/full")
    public ApiResponse<Map<String, Object>> getFullGraph(
            @RequestParam(defaultValue = "500") @Min(1) @Max(500) int limit,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(enrichWithSummary(repository.findFullGraph(limit, projectId), "Full graph"));
    }

    @Operation(summary = "Global node search", description = "Search for nodes by name or ID.")
    @GetMapping("/search")
    public ApiResponse<Map<String, Object>> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "20") @Min(1) @Max(500) int limit,
            @RequestParam(required = false) String projectId) {
        List<Map<String, Object>> results = repository.searchNodes(q, limit, projectId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", results);
        data.put("total", results.size());
        return ApiResponse.ok(enrichWithSummary(data, "Search"));
    }

    @Operation(summary = "Rename node display name", description = "Update the human-readable display name of a node.")
    @PutMapping("/nodes/rename")
    public ApiResponse<String> renameNode(@RequestBody Map<String, String> body) {
        String nodeId = body.get("nodeId");
        String displayName = body.get("displayName");
        if (nodeId == null || nodeId.isBlank()) {
            return ApiResponse.error("nodeId is required");
        }
        if (displayName == null || displayName.isBlank()) {
            return ApiResponse.error("displayName is required");
        }
        boolean updated = repository.renameNode(nodeId, displayName);
        if (!updated) {
            throw new NodeNotFoundException(nodeId);
        }
        return ApiResponse.ok("Renamed to: " + displayName);
    }

    @Operation(summary = "Annotate node", description = "Add a custom key-value annotation to any node.")
    @PutMapping("/nodes/annotate")
    public ApiResponse<String> annotateNode(@RequestBody Map<String, String> body) {
        String nodeId = body.get("nodeId");
        String key = body.get("key");
        String value = body.get("value");
        if (nodeId == null || nodeId.isBlank()) {
            return ApiResponse.error("nodeId is required");
        }
        if (key == null || key.isBlank()) {
            return ApiResponse.error("key is required");
        }
        boolean updated = repository.annotateNode(nodeId, key, value);
        if (!updated) {
            throw new NodeNotFoundException(nodeId);
        }
        return ApiResponse.ok("Annotation saved");
    }

    @Operation(summary = "Search string constants", description = "Search string constants in the graph.")
    @GetMapping("/strings")
    public ApiResponse<Map<String, Object>> searchStrings(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit,
            @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return ApiResponse.ok(enrichWithSummary(repository.searchStrings(query, projectId, limit, offset), "String search"));
    }

    @Operation(summary = "Detect code patterns", description = "Detect specific code patterns: crypto, network, file_io, reflection, native_method.")
    @GetMapping("/patterns/{pattern}")
    public ApiResponse<Map<String, Object>> findMethodPatterns(
            @PathVariable String pattern,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
        List<Map<String, Object>> results = repository.findMethodPatterns(pattern, projectId, limit);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", results);
        data.put("total", results.size());
        return ApiResponse.ok(enrichWithSummary(data, "Pattern detection"));
    }

    @Operation(summary = "Export graph data", description = "Export graph data in JSON or CSV format.")
    @GetMapping("/export")
    public ApiResponse<Map<String, Object>> exportGraph(
            @RequestParam(defaultValue = "json") String format,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "5000") @Min(1) @Max(50000) int limit) {
        return ApiResponse.ok(enrichWithSummary(repository.exportGraph(format, projectId, limit), "Graph export"));
    }

    @Operation(summary = "Clear graph data", description = "Delete all graph data. Use with caution.")
    @DeleteMapping("/clear")
    public ApiResponse<String> clearGraph() {
        repository.clearAll();
        return ApiResponse.ok("Graph cleared");
    }

    @Operation(summary = "Batch query execution", description = "Execute multiple queries in one request to reduce roundtrips.")
    @PostMapping("/batch")
    public ApiResponse<Map<String, Object>> batchQuery(@RequestBody Map<String, Object> body) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> queries = (List<Map<String, Object>>) body.getOrDefault("queries", List.of());
            return ApiResponse.ok(repository.batchQuery(queries));
        } catch (Exception e) {
            log.warn("Batch query failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("error", e.getMessage(), "summary", "Batch query failed"));
        }
    }

    // ==================== Skill-Specific Endpoints ====================

    @Operation(summary = "Find skill dependencies", description = "Trace DEPENDS_ON edges from a skill to discover transitive dependencies.")
    @GetMapping("/skills/{skillId}/dependencies")
    public ApiResponse<Map<String, Object>> getSkillDependencies(
            @PathVariable String skillId,
            @RequestParam(defaultValue = "3") @Min(1) @Max(10) int maxDepth) {
        return ApiResponse.ok(repository.findSkillDependencies(skillId, maxDepth));
    }

    @Operation(summary = "Find skill conflicts", description = "Find skills connected via CONFLICTS_WITH edges to the given skill.")
    @GetMapping("/skills/{skillId}/conflicts")
    public ApiResponse<Map<String, Object>> getSkillConflicts(@PathVariable String skillId) {
        return ApiResponse.ok(repository.findSkillConflicts(skillId));
    }

    @Operation(summary = "Find skill complements", description = "Find skills connected via COMPLEMENTS edges to the given skill.")
    @GetMapping("/skills/{skillId}/complements")
    public ApiResponse<Map<String, Object>> getSkillComplements(@PathVariable String skillId) {
        return ApiResponse.ok(repository.findSkillComplements(skillId));
    }

    @Operation(summary = "Analyze skill coverage", description = "Aggregate dependency, complement, and conflict counts per skill in the project.")
    @GetMapping("/skills/coverage")
    public ApiResponse<Map<String, Object>> getSkillCoverage(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeSkillCoverage(projectId));
    }

    @Operation(summary = "Find skills by category", description = "Find all Skill nodes matching a given category.")
    @GetMapping("/skills/category/{category}")
    public ApiResponse<Map<String, Object>> getSkillsByCategory(
            @PathVariable String category,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findSkillsByCategory(category, projectId));
    }

    @Operation(summary = "Analyze skill impact", description = "Traverse all edge types from a skill and count affected nodes by type. Assess blast radius.")
    @GetMapping("/skills/{skillId}/impact")
    public ApiResponse<Map<String, Object>> getSkillImpact(
            @PathVariable String skillId,
            @RequestParam(defaultValue = "3") @Min(1) @Max(10) int maxDepth) {
        return ApiResponse.ok(repository.findSkillImpact(skillId, maxDepth));
    }

    @Operation(summary = "Find skill substitutes", description = "Find skills sharing an EXTENDS parent with the given skill, indicating potential substitutes.")
    @GetMapping("/skills/{skillId}/substitutes")
    public ApiResponse<Map<String, Object>> getSkillSubstitutes(@PathVariable String skillId) {
        return ApiResponse.ok(repository.findSkillSubstitutes(skillId));
    }

    @Operation(summary = "Analyze skill graph", description = "Overall graph type distribution and skill category breakdown.")
    @GetMapping("/skills/graph")
    public ApiResponse<Map<String, Object>> getSkillGraph(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeSkillGraph(projectId));
    }

    // ==================== Advanced Analysis Endpoints ====================

    @Operation(summary = "Security assessment", description = "Scan for security-relevant nodes and assess risk level")
    @GetMapping("/security")
    public ApiResponse<Map<String, Object>> getSecurityAssessment(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.getSecurityAssessment(projectId));
    }

    @Operation(summary = "Find entry points", description = "Identify potential entry points in the graph")
    @GetMapping("/entrypoints")
    public ApiResponse<Map<String, Object>> getEntryPoints(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.getEntryPoints(projectId));
    }

    @Operation(summary = "Detect framework patterns", description = "Identify framework patterns and node type distribution")
    @GetMapping("/frameworks")
    public ApiResponse<Map<String, Object>> detectFrameworkPatterns(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.detectFrameworkPatterns(projectId));
    }

    @Operation(summary = "Scan for malware indicators", description = "Identify suspicious nodes that may indicate malware")
    @GetMapping("/malware")
    public ApiResponse<Map<String, Object>> scanMalware(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.scanMalware(projectId));
    }

    @Operation(summary = "Extract potential secrets", description = "Find nodes that may contain secrets or credentials")
    @GetMapping("/secrets")
    public ApiResponse<Map<String, Object>> extractSecrets(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.extractSecrets(projectId));
    }

    @Operation(summary = "Analyze anti-RE defenses", description = "Detect anti-reverse-engineering defenses")
    @GetMapping("/anti-re")
    public ApiResponse<Map<String, Object>> analyzeAntiRE(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeAntiRE(projectId));
    }

    @Operation(summary = "Analyze background tasks", description = "Find async, threaded, or scheduled background operations")
    @GetMapping("/background")
    public ApiResponse<Map<String, Object>> analyzeBackgroundTasks(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeBackgroundTasks(projectId));
    }

    @Operation(summary = "Analyze JNI interactions", description = "Identify native/JNI method interactions")
    @GetMapping("/jni-interaction")
    public ApiResponse<Map<String, Object>> analyzeJniInteraction(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeJniInteraction(projectId));
    }

    @Operation(summary = "Get class hierarchy", description = "Traverse EXTENDS/IMPLEMENTS edges for a node")
    @GetMapping("/hierarchy")
    public ApiResponse<Map<String, Object>> getClassHierarchy(@RequestParam String nodeId) {
        return ApiResponse.ok(repository.getClassHierarchy(nodeId));
    }

    @Operation(summary = "Analyze string intelligence", description = "Classify and assess risk of string constants")
    @GetMapping("/strings-intel")
    public ApiResponse<Map<String, Object>> analyzeStringIntelligence(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeStringIntelligence(projectId));
    }
}
