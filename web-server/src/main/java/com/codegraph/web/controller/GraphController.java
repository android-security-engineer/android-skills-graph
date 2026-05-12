package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.exception.NodeNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/graph")
@Validated
@Tag(name = "Graph API", description = "Code knowledge graph query endpoints for Android reverse engineering agents")
public class GraphController {

    private static final Logger log = LoggerFactory.getLogger(GraphController.class);
    private final GraphStore repository;

    public GraphController(GraphStore repository) {
        this.repository = repository;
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
            if (data.containsKey("riskLevel")) summaryOnlyResponse.put("riskLevel", data.get("riskLevel"));
            if (data.containsKey("tags")) summaryOnlyResponse.put("tags", data.get("tags"));
            return summaryOnlyResponse;
        }
        return data;
    }

    @Operation(summary = "Get graph statistics", description = "Returns total node/edge counts, distribution by type and layer. Use summaryOnly=true to reduce response size for agents.")
    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> getStats(
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "false") boolean summaryOnly) {
        return ApiResponse.ok(summarizeIfRequested(enrichWithSummary(repository.getStats(projectId), "Graph stats"), summaryOnly));
    }

    @Operation(summary = "Search nodes with pagination", description = "Find nodes by type, layer, or name pattern. Supports pagination for large result sets.")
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

    @Operation(summary = "Find shortest path", description = "Find the shortest path between two nodes in the code graph.")
    @GetMapping("/nodes/path")
    public ApiResponse<Map<String, Object>> findPath(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(enrichWithSummary(repository.findShortestPath(sourceId, targetId, projectId), "Path"));
    }

    @Operation(summary = "Trace forward call chain", description = "Follow method calls from a starting node within the specified depth.")
    @GetMapping("/nodes/callchain")
    public ApiResponse<Map<String, Object>> getCallChain(
            @RequestParam String id,
            @RequestParam(defaultValue = "5") @Min(1) @Max(20) int depth,
            @RequestParam(required = false) List<String> edgeTypes) {
        return ApiResponse.ok(enrichWithSummary(repository.findCallChain(id, depth, edgeTypes, null), "Call chain"));
    }

    @Operation(summary = "Find callers (reverse trace)", description = "Find all methods that call the target method. Use for trace-back analysis: who calls X?")
    @GetMapping("/nodes/callers")
    public ApiResponse<Map<String, Object>> getCallers(
            @RequestParam String id,
            @RequestParam(defaultValue = "3") @Min(1) @Max(20) int depth,
            @RequestParam(required = false) List<String> edgeTypes,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findCallers(id, depth, edgeTypes, projectId));
    }

    @Operation(summary = "Find string usage", description = "Find all methods that reference a specific string constant. Trace URLs, keys, and identifiers.")
    @GetMapping("/strings/backref")
    public ApiResponse<Map<String, Object>> getStringBackrefs(
            @RequestParam String value,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findStringBackrefs(value, projectId));
    }

    @Operation(summary = "Get node scope/profile", description = "Complete profile: methods, fields, outgoing/incoming calls, string references. Single-request class overview.")
    @GetMapping("/nodes/scope")
    public ApiResponse<Map<String, Object>> getNodeScope(
            @RequestParam String id,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findNodeScope(id, projectId));
    }

    @Operation(summary = "Analyze Android permissions", description = "Analyze which Android permissions are required by the methods in a given call chain.")
    @GetMapping("/chain/permissions")
    public ApiResponse<Map<String, Object>> getPermissionAnalysis(
            @RequestParam String ids,
            @RequestParam(required = false) String projectId) {
        List<String> nodeIdList = Arrays.stream(ids.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
        return ApiResponse.ok(repository.analyzePermissions(nodeIdList, projectId));
    }

    @Operation(summary = "Semantic call chain analysis", description = "Label each node with semantic roles (entry_point, network_io, crypto_operation) and assess risk.")
    @GetMapping("/nodes/semantics")
    public ApiResponse<Map<String, Object>> getChainSemantics(
            @RequestParam String id,
            @RequestParam(defaultValue = "5") @Min(1) @Max(20) int depth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeChainSemantics(id, depth, projectId));
    }

    @Operation(summary = "Batch query execution", description = "Execute multiple queries in one request to reduce roundtrips. Supports: stats, callchain, callers, scope, reachability, permissions, semantics, search.")
    @PostMapping("/batch")
    public ApiResponse<Map<String, Object>> batchQuery(@RequestBody Map<String, Object> body) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> queries = (List<Map<String, Object>>) body.getOrDefault("queries", List.of());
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
            return ApiResponse.ok(results);
        } catch (Exception e) {
            log.warn("Batch query failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("error", e.getMessage(), "summary", "Batch query failed"));
        }
    }

    private Object executeBatchQuery(String type, Map<String, Object> params) {
        return switch (type) {
            case "stats" -> repository.getStats((String) params.get("projectId"));
            case "callchain" -> repository.findCallChain(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 5,
                (List<String>) params.get("edgeTypes"),
                (String) params.get("projectId"));
            case "callers" -> repository.findCallers(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 3,
                (List<String>) params.get("edgeTypes"),
                (String) params.get("projectId"));
            case "scope" -> repository.findNodeScope(
                (String) params.get("id"),
                (String) params.get("projectId"));
            case "reachability" -> repository.findReachabilityPaths(
                (String) params.get("sourceId"),
                (String) params.get("targetId"),
                params.containsKey("maxDepth") ? ((Number) params.get("maxDepth")).intValue() : 6,
                (String) params.get("projectId"));
            case "permissions" -> repository.analyzePermissions(
                (List<String>) params.get("ids"),
                (String) params.get("projectId"));
            case "semantics" -> repository.analyzeChainSemantics(
                (String) params.get("id"),
                params.containsKey("depth") ? ((Number) params.get("depth")).intValue() : 5,
                (String) params.get("projectId"));
            case "search" -> repository.searchNodes(
                (String) params.get("q"),
                params.containsKey("limit") ? ((Number) params.get("limit")).intValue() : 20,
                (String) params.get("projectId"));
            default -> Map.of("error", "Unknown query type: " + type);
        };
    }

    @Operation(summary = "Reachability analysis", description = "Find all paths from source to target node, not just the shortest one.")
    @GetMapping("/nodes/reachability")
    public ApiResponse<Map<String, Object>> getReachability(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(defaultValue = "6") @Min(1) @Max(20) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findReachabilityPaths(sourceId, targetId, maxDepth, projectId));
    }

    @Operation(summary = "Export full graph", description = "Return the entire graph or a large subset. Use limit to control size.")
    @GetMapping("/full")
    public ApiResponse<Map<String, Object>> getFullGraph(
            @RequestParam(defaultValue = "500") @Min(1) @Max(500) int limit,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(enrichWithSummary(repository.findFullGraph(limit, projectId), "Full graph"));
    }

    @Operation(summary = "Global node search", description = "Search for nodes by name or ID. Primary search endpoint for agents.")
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

    @Operation(summary = "Annotate node", description = "Add a custom key-value annotation to any node. Agents can use this to mark analysis findings.")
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

    @Operation(summary = "Search string constants", description = "Search string constants in the APK code. Find URLs, keys, error messages.")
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

    @Operation(summary = "Export graph data", description = "Export graph data in JSON or CSV format for offline analysis.")
    @GetMapping("/export")
    public ApiResponse<Map<String, Object>> exportGraph(
            @RequestParam(defaultValue = "json") String format,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "5000") @Min(1) @Max(50000) int limit) {
        return ApiResponse.ok(enrichWithSummary(repository.exportGraph(format, projectId, limit), "Graph export"));
    }

    @Operation(summary = "Analyze app entry points", description = "Identify Android app entry points: activities, services, receivers, providers with reachable call chains.")
    @GetMapping("/entrypoints")
    public ApiResponse<Map<String, Object>> getEntryPoints(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findEntryPoints(projectId));
    }

    @Operation(summary = "Compare two APK versions", description = "Compare two project versions to identify added, removed, and common code nodes.")
    @GetMapping("/diff")
    public ApiResponse<Map<String, Object>> getCrossProjectDiff(
            @RequestParam String projectA,
            @RequestParam String projectB) {
        return ApiResponse.ok(repository.findCrossProjectDiff(projectA, projectB));
    }

    @Operation(summary = "Security risk assessment", description = "Run security vulnerability scan: hardcoded keys, insecure networking, WebView issues, dynamic loading, anti-debugging.")
    @GetMapping("/security/assessment")
    public ApiResponse<Map<String, Object>> getSecurityAssessment(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.assessSecurity(projectId));
    }

    @Operation(summary = "Detect frameworks and libraries", description = "Identify Android frameworks and libraries: OkHttp, Retrofit, Gson, Dagger, Room, and anti-analysis techniques.")
    @GetMapping("/patterns/detect")
    public ApiResponse<Map<String, Object>> detectFrameworkPatterns(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.detectFrameworkPatterns(projectId));
    }

    @Operation(summary = "Trace data flow", description = "Trace how a specific field or variable flows through method calls. Find all paths from methods referencing the field name.")
    @GetMapping("/dataflow")
    public ApiResponse<Map<String, Object>> traceDataFlow(
            @RequestParam String sourceId,
            @RequestParam String fieldName,
            @RequestParam(defaultValue = "5") @Min(1) @Max(20) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.traceDataFlow(sourceId, fieldName, maxDepth, projectId));
    }

    @Operation(summary = "Clear graph data", description = "Delete all graph data. Use with caution.")
    @DeleteMapping("/clear")
    public ApiResponse<String> clearGraph(
            @RequestParam(required = false) String projectId) {
        repository.clearAll();
        return ApiResponse.ok("Graph cleared");
    }

    // ==================== Round 18: Advanced RE Chain Analysis ====================

    @Operation(summary = "Taint analysis", description = "Trace data flow from a source node (user input, Intent, network response) to dangerous sinks (command exec, file write, network send, crypto, SQL). Identifies security vulnerabilities.")
    @GetMapping("/taint")
    public ApiResponse<Map<String, Object>> analyzeTaint(
            @RequestParam String sourceId,
            @RequestParam(required = false) List<String> sinkTypes,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.traceTaintFlow(sourceId, sinkTypes, maxDepth, projectId));
    }

    @Operation(summary = "Class inheritance hierarchy", description = "Get complete class hierarchy: supertypes, subtypes, implemented interfaces, and implementing classes.")
    @GetMapping("/hierarchy")
    public ApiResponse<Map<String, Object>> getHierarchy(
            @RequestParam String id,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findClassHierarchy(id, projectId));
    }

    @Operation(summary = "Method override chain", description = "Find parent methods overridden by this method and subclass methods that override it.")
    @GetMapping("/overrides")
    public ApiResponse<Map<String, Object>> getOverrides(
            @RequestParam String methodId,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findOverrideChain(methodId, projectId));
    }

    @Operation(summary = "Virtual dispatch resolution", description = "Resolve an interface or abstract method call to all concrete implementations via class hierarchy.")
    @GetMapping("/dispatch")
    public ApiResponse<Map<String, Object>> resolveDispatch(
            @RequestParam String methodId,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.resolveVirtualDispatch(methodId, projectId));
    }

    @Operation(summary = "ICC analysis", description = "Analyze Android inter-component communication: Intent flows, exported components, data flow between Activities/Services/Receivers.")
    @GetMapping("/icc")
    public ApiResponse<Map<String, Object>> analyzeIcc(
            @RequestParam String projectId) {
        return ApiResponse.ok(repository.analyzeIcc(projectId));
    }

    @Operation(summary = "Feature chain analysis", description = "Analyze end-to-end feature chains using templates: authentication, network_request, crypto, data_persistence, dynamic_loading.")
    @GetMapping("/chains/{template}")
    public ApiResponse<Map<String, Object>> analyzeFeatureChain(
            @PathVariable String template,
            @RequestParam String projectId,
            @RequestParam(defaultValue = "15") @Min(1) @Max(20) int maxDepth) {
        return ApiResponse.ok(repository.findFeatureChain(template, projectId, maxDepth));
    }

    @Operation(summary = "Obfuscation analysis", description = "Detect obfuscation techniques (ProGuard/DexGuard), infer purpose of obfuscated methods, suggest human-readable names.")
    @GetMapping("/deobfuscation")
    public ApiResponse<Map<String, Object>> analyzeObfuscation(
            @RequestParam String projectId) {
        return ApiResponse.ok(repository.analyzeObfuscation(projectId));
    }

    @Operation(summary = "Infer node purpose", description = "Infer the purpose of a single obfuscated node based on its call targets and callers.")
    @GetMapping("/deobfuscation/infer")
    public ApiResponse<Map<String, Object>> inferNodePurpose(
            @RequestParam String id,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.inferNodePurpose(id, projectId));
    }

    @Operation(summary = "Dead code detection", description = "Detect unreachable code, reflection targets, dynamically loaded classes, and suspicious hidden functionality (potential backdoors).")
    @GetMapping("/deadcode")
    public ApiResponse<Map<String, Object>> detectDeadCode(
            @RequestParam String projectId) {
        return ApiResponse.ok(repository.detectDeadCode(projectId));
    }

    // ==================== Round 19: Deep Chain Analysis ====================

    @Operation(summary = "Analyze crypto operation chains", description = "Trace complete crypto operations: key source, algorithm, encryption/decryption, output. Detect weak algorithms and configurations.")
    @GetMapping("/crypto/chain")
    public ApiResponse<Map<String, Object>> analyzeCryptoChains(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeCryptoChains(projectId));
    }

    @Operation(summary = "Network endpoint inventory", description = "Discover all network endpoints (URLs/domains) in the APK, detect insecure HTTP, sensitive API endpoints, and map to network framework usage.")
    @GetMapping("/network/endpoints")
    public ApiResponse<Map<String, Object>> analyzeNetworkEndpoints(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeNetworkEndpoints(projectId));
    }

    @Operation(summary = "Semantic version diff", description = "Compare two APK versions with semantic analysis: permission changes, network endpoint changes, security pattern changes, crypto changes.")
    @GetMapping("/semantic-diff")
    public ApiResponse<Map<String, Object>> semanticDiff(
            @RequestParam String projectA,
            @RequestParam String projectB) {
        return ApiResponse.ok(repository.semanticDiff(projectA, projectB));
    }

    @Operation(summary = "Comprehensive analysis report", description = "One-click full analysis: stats, security, entry points, frameworks, crypto chains, network endpoints, ICC, obfuscation, dead code. Complete APK security assessment.")
    @GetMapping("/report")
    public ApiResponse<Map<String, Object>> generateReport(
            @RequestParam String projectId) {
        return ApiResponse.ok(repository.generateAnalysisReport(projectId));
    }

    // ==================== Round 20: RE Defense & Attack Surface ====================

    @Operation(summary = "Anti-RE defense analysis", description = "Detect anti-reverse engineering techniques: anti-debug, anti-hook (Frida/Xposed), root detection, emulator detection, certificate pinning, integrity checks. Provides bypass suggestions.")
    @GetMapping("/anti-re")
    public ApiResponse<Map<String, Object>> analyzeAntiRE(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeAntiRE(projectId));
    }

    @Operation(summary = "Attack surface analysis", description = "Analyze exported Android components (Activities, Services, Providers, Receivers) for attack surface risks: unauthorized access, SQL injection, intent injection, data leakage.")
    @GetMapping("/attack-surface")
    public ApiResponse<Map<String, Object>> analyzeAttackSurface(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeAttackSurface(projectId));
    }

    @Operation(summary = "String intelligence analysis", description = "Auto-classify APK string constants: URLs, IPs, file paths, Base64, credentials, config keys. Risk-score each string and correlate with code context.")
    @GetMapping("/strings/intelligence")
    public ApiResponse<Map<String, Object>> analyzeStringIntelligence(
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
        return ApiResponse.ok(repository.analyzeStringIntelligence(projectId, limit));
    }

    // ==================== Round 21: Malware Config Library ====================

    @Operation(summary = "Malware pattern scan", description = "Scan APK code against known Android malware family signatures (DroidKungFu, Pegasus, Joker, etc.) and detect behavioral indicators (SMS fraud, data exfiltration, root exploits).")
    @GetMapping("/malware/scan")
    public ApiResponse<Map<String, Object>> scanMalware(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.scanMalware(projectId));
    }

    @Operation(summary = "Config security audit", description = "Audit AndroidManifest security settings: debuggable, allowBackup, cleartext traffic, exported components, dangerous permissions, WebView security.")
    @GetMapping("/config/security")
    public ApiResponse<Map<String, Object>> auditConfigSecurity(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.auditConfigSecurity(projectId));
    }

    @Operation(summary = "Library vulnerability scan", description = "Identify third-party libraries and match against known CVEs. Covers OkHttp, Retrofit, Gson, Jackson, WebView, Apache HttpClient, BouncyCastle and more.")
    @GetMapping("/libraries/vulnerabilities")
    public ApiResponse<Map<String, Object>> scanLibraryVulnerabilities(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.scanLibraryVulnerabilities(projectId));
    }

    // ==================== Round 22: Secret Similarity Impact Instruction ====================

    @Operation(summary = "Extract secrets and credentials", description = "Deep extraction of API keys, credentials, tokens (AWS, Firebase, Google, JWT, SSH, Stripe, GitHub, Slack). Detects Base64/Hex encoding, char array obfuscation.")
    @GetMapping("/secrets/extract")
    public ApiResponse<Map<String, Object>> extractSecrets(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.extractSecrets(projectId));
    }

    @Operation(summary = "Code similarity detection", description = "Detect similar/duplicate code blocks via call target signature comparison. Find code clones, malware kit shared code, and library reuse.")
    @GetMapping("/similarity/detect")
    public ApiResponse<Map<String, Object>> detectCodeSimilarity(
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "0.5") double threshold) {
        return ApiResponse.ok(repository.detectCodeSimilarity(projectId, threshold));
    }

    @Operation(summary = "Impact analysis", description = "Analyze the blast radius of modifying or hooking a specific node: direct callers, transitive callers, affected entry points, risk assessment.")
    @GetMapping("/impact/{nodeId}")
    public ApiResponse<Map<String, Object>> analyzeImpact(
            @PathVariable String nodeId,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "5") @Min(1) @Max(15) int maxDepth) {
        return ApiResponse.ok(repository.analyzeImpact(nodeId, projectId, maxDepth));
    }

    @Operation(summary = "Instruction pattern analysis", description = "Detect Smali instruction-level patterns: JNI registration, dynamic DEX loading, reflection, crypto constants, anti-debugging, command execution, WebView JS injection, SMS operations.")
    @GetMapping("/instructions/patterns")
    public ApiResponse<Map<String, Object>> analyzeInstructionPatterns(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeInstructionPatterns(projectId));
    }

    // ==================== Round 23: Background Permission Datastructure Report ====================

    @Operation(summary = "Background task analysis", description = "Detect background tasks: AlarmManager, WorkManager, JobScheduler, boot receivers, periodic tasks, foreground services, sync adapters, Firebase messaging, content observers.")
    @GetMapping("/background/tasks")
    public ApiResponse<Map<String, Object>> analyzeBackgroundTasks(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeBackgroundTasks(projectId));
    }

    @Operation(summary = "Permission flow analysis", description = "Map permission check points to protected API calls. Identify code paths that use protected APIs (SMS, Camera, Location, Contacts) without proper permission checks.")
    @GetMapping("/permissions/flow")
    public ApiResponse<Map<String, Object>> analyzePermissionFlow(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzePermissionFlow(projectId));
    }

    @Operation(summary = "Data structure analysis", description = "Detect data storage patterns: SharedPreferences keys, SQLite operations, Bundle/Intent extras, File I/O, Room/ORM entities. Track read/write operations.")
    @GetMapping("/data/structures")
    public ApiResponse<Map<String, Object>> analyzeDataStructures(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeDataStructures(projectId));
    }

    // ==================== Round 24: Resource JNI Manifest ControlFlow ====================

    @Operation(summary = "Resource reference analysis", description = "Trace resource references (R.string, R.layout, R.id, etc.) to code. Identify suspicious resources that may indicate hidden features, debug menus, or backdoors.")
    @GetMapping("/resource/refs")
    public ApiResponse<Map<String, Object>> analyzeResourceRefs(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeResourceRefs(projectId));
    }

    @Operation(summary = "JNI interaction analysis", description = "Analyze Java-Native interaction: native method declarations, JNI bridges, dynamic registration (JNI_OnLoad/RegisterNatives), and Java callbacks from native code.")
    @GetMapping("/jni/interaction")
    public ApiResponse<Map<String, Object>> analyzeJniInteraction(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeJniInteraction(projectId));
    }

    @Operation(summary = "Manifest deep analysis", description = "Deep analysis of AndroidManifest: component relationships, permission declaration vs usage gaps, task affinity issues, exported component risks.")
    @GetMapping("/manifest/deep")
    public ApiResponse<Map<String, Object>> analyzeManifestDeep(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeManifestDeep(projectId));
    }

    @Operation(summary = "Control flow feature analysis", description = "Detect control flow features: security checks (license validation, root detection, integrity checks), conditional gates (auth, premium, feature flags), try-catch wrapped sensitive operations.")
    @GetMapping("/controlflow/features")
    public ApiResponse<Map<String, Object>> analyzeControlFlowFeatures(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeControlFlowFeatures(projectId));
    }
}
