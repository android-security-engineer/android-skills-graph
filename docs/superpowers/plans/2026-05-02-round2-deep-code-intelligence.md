# Round 2: Deep Code Intelligence Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 Android 逆向 Agent 添加四个深度分析能力：敏感 API 可达性分析、Android 权限边界检测、调用链语义标注、批量查询聚合。

**Architecture:** 新建 AndroidPermissionMapping 静态映射类和 SemanticAnalyzer 工具类 → GraphRepository 新增 3 个 Cypher 查询方法（可达性路径、权限分析、语义链路）→ GraphController 新增 4 个 REST 端点 → 前端添加 TypeScript 类型和 API 调用函数。R2.4 数据流追踪延后（需要静态分析基础设施）。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher 查询), React 19, TypeScript 5

**Risks:**
- 可达性查询路径爆炸 → 缓解：maxDepth 上限 10，Cypher LIMIT 20 条路径
- 权限映射不可能穷举 → 缓解：覆盖 top 30 Android 敏感 API，设计为可扩展的 static mapping
- 语义标注可能误判 → 缓解：基于 name CONTAINS 匹配 + role 置信度，Agent 可结合 summary 判断
- 4 个新端点都修改 GraphRepository 和 GraphController → 缓解：按 Task 顺序执行，每个 Task 完成后编译验证

---

### Task 1: Reachability Analysis API (R2.1)

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:547`（在 findNodeScope 方法之后插入 findReachabilityPaths 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:144`（在 getNodeScope 端点之后插入 getReachability 端点）

- [ ] **Step 1: 添加 findReachabilityPaths 方法到 GraphRepository — 敏感 API 可达性分析**

在 `GraphRepository.java` 的 `findNodeScope` 方法之后（约 line 547）添加：

```java
public Map<String, Object> findReachabilityPaths(String sourceId, String targetId, int maxDepth, String projectId) {
    int safeDepth = Math.min(maxDepth, 10);
    String cypher = "MATCH (source:CodeNode {id: $sourceId}), (target:CodeNode {id: $targetId}) " +
        "MATCH path = (source)-[*1.." + safeDepth + "]->(target) " +
        "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
        "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
        "RETURN {nodes: pathNodes, edges: pathEdges} AS pathData LIMIT $limit";
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("sourceId", sourceId);
    params.put("targetId", targetId);
    params.put("limit", 20);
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
```

- [ ] **Step 2: 添加 GET /nodes/reachability 端点到 GraphController**

在 `GraphController.java` 的 `getNodeScope` 端点之后（约 line 144）添加：

```java
@GetMapping("/nodes/reachability")
public ApiResponse<Map<String, Object>> getReachability(
        @RequestParam String sourceId,
        @RequestParam String targetId,
        @RequestParam(defaultValue = "6") int maxDepth,
        @RequestParam(required = false) String projectId) {
    try {
        return ApiResponse.ok(repository.findReachabilityPaths(sourceId, targetId, maxDepth, projectId));
    } catch (Exception e) {
        log.warn("Reachability query failed: {}", e.getMessage());
        return ApiResponse.ok(Map.of("paths", List.of(), "totalPaths", 0, "summary", "No paths found"));
    }
}
```

- [ ] **Step 3: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add reachability analysis endpoint for multi-path detection

Finds all directed paths between two nodes up to depth 10, limited to 20
unique paths. Returns each path's nodes and edges with deduplication.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: Permission Boundary Analysis API (R2.2)

**Depends on:** None
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/AndroidPermissionMapping.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 findReachabilityPaths 方法之后插入 analyzePermissions 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 getReachability 端点之后插入 getPermissionAnalysis 端点）

- [ ] **Step 1: 创建 AndroidPermissionMapping 类 — Android API 到权限的静态映射**

```java
package com.codegraph.store;

import java.util.*;

public class AndroidPermissionMapping {

    private static final Map<String, List<String>> METHOD_PERMISSIONS = new LinkedHashMap<>();

    static {
        // Network
        add("openConnection", "android.permission.INTERNET");
        add("getInputStream", "android.permission.INTERNET");
        add("getOutputStream", "android.permission.INTERNET");
        add("HttpURLConnection", "android.permission.INTERNET");
        add("URLConnection", "android.permission.INTERNET");

        // File I/O
        add("FileInputStream", "android.permission.READ_EXTERNAL_STORAGE");
        add("FileOutputStream", "android.permission.WRITE_EXTERNAL_STORAGE");
        add("openFileOutput", "android.permission.WRITE_EXTERNAL_STORAGE");
        add("openFileInput", "android.permission.READ_EXTERNAL_STORAGE");
        add("createNewFile", "android.permission.WRITE_EXTERNAL_STORAGE");
        add("deleteFile", "android.permission.WRITE_EXTERNAL_STORAGE");

        // Camera
        add("takePicture", "android.permission.CAMERA");
        add("takeVideo", "android.permission.CAMERA");
        add("Camera.open", "android.permission.CAMERA");

        // Location
        add("getLastKnownLocation", "android.permission.ACCESS_FINE_LOCATION");
        add("requestLocationUpdates", "android.permission.ACCESS_FINE_LOCATION");
        add("getLatitude", "android.permission.ACCESS_FINE_LOCATION");
        add("getLongitude", "android.permission.ACCESS_FINE_LOCATION");
        add("Geocoder", "android.permission.ACCESS_FINE_LOCATION");

        // Phone state
        add("getDeviceId", "android.permission.READ_PHONE_STATE");
        add("getSubscriberId", "android.permission.READ_PHONE_STATE");
        add("getLine1Number", "android.permission.READ_PHONE_STATE");
        add("getSimSerialNumber", "android.permission.READ_PHONE_STATE");

        // Contacts
        add("ContactsContract", "android.permission.READ_CONTACTS");
        add("insert", "android.permission.WRITE_CONTACTS");
        add("delete", "android.permission.WRITE_CONTACTS");

        // SMS
        add("sendTextMessage", "android.permission.SEND_SMS");
        add("sendMultipartTextMessage", "android.permission.SEND_SMS");
        add("getDefault", "android.permission.READ_SMS");

        // Call log
        add("CallLog", "android.permission.READ_CALL_LOG");

        // WiFi
        add("getConnectionInfo", "android.permission.ACCESS_WIFI_STATE");
        add("getScanResults", "android.permission.ACCESS_WIFI_STATE");
        add("startScan", "android.permission.ACCESS_WIFI_STATE");

        // Bluetooth
        add("getDefaultAdapter", "android.permission.BLUETOOTH_CONNECT");
        add("startDiscovery", "android.permission.BLUETOOTH_SCAN");

        // Audio recording
        add("MediaRecorder", "android.permission.RECORD_AUDIO");
        add("startRecording", "android.permission.RECORD_AUDIO");
        add("AudioRecord", "android.permission.RECORD_AUDIO");

        // Calendar
        add("Events", "android.permission.READ_CALENDAR");
        add("CalendarContract", "android.permission.READ_CALENDAR");
    }

    private static void add(String methodPattern, String... permissions) {
        METHOD_PERMISSIONS.put(methodPattern, List.of(permissions));
    }

    public static List<Map<String, Object>> analyze(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> findings = new ArrayList<>();
        Set<String> seenNodeIds = new HashSet<>();
        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String nodeId = String.valueOf(node.getOrDefault("id", ""));
            if (seenNodeIds.contains(nodeId)) continue;
            for (var entry : METHOD_PERMISSIONS.entrySet()) {
                if (name.contains(entry.getKey())) {
                    Map<String, Object> finding = new LinkedHashMap<>();
                    finding.put("nodeId", nodeId);
                    finding.put("nodeName", name);
                    finding.put("nodeType", node.getOrDefault("type", "Unknown"));
                    finding.put("permissions", entry.getValue());
                    finding.put("matchedPattern", entry.getKey());
                    findings.add(finding);
                    seenNodeIds.add(nodeId);
                    break;
                }
            }
        }
        return findings;
    }

    public static Set<String> collectUniquePermissions(List<Map<String, Object>> findings) {
        Set<String> permissions = new LinkedHashSet<>();
        for (Map<String, Object> finding : findings) {
            @SuppressWarnings("unchecked")
            List<String> perms = (List<String>) finding.get("permissions");
            permissions.addAll(perms);
        }
        return permissions;
    }
}
```

- [ ] **Step 2: 添加 analyzePermissions 方法到 GraphRepository — 权限边界分析**

在 `GraphRepository.java` 的 `findReachabilityPaths` 方法之后添加：

```java
public Map<String, Object> analyzePermissions(List<String> nodeIds, String projectId) {
    String cypher = "MATCH (n:CodeNode) WHERE n.id IN $ids " +
        "RETURN collect(DISTINCT properties(n)) AS nodes";
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("ids", nodeIds);
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            var result = tx.run(cypher, params);
            List<Map<String, Object>> nodes = new ArrayList<>();
            if (result.hasNext()) {
                nodes = result.next().get("nodes").asList(v -> v.asMap());
            }
            List<Map<String, Object>> findings = AndroidPermissionMapping.analyze(nodes);
            Set<String> uniquePerms = AndroidPermissionMapping.collectUniquePermissions(findings);
            String riskLevel = uniquePerms.size() >= 5 ? "high" : uniquePerms.size() >= 2 ? "medium" : "low";

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("findings", findings);
            response.put("uniquePermissions", new ArrayList<>(uniquePerms));
            response.put("totalPermissions", uniquePerms.size());
            response.put("riskLevel", riskLevel);
            response.put("summary", "Found " + findings.size() + " permission-sensitive nodes requiring " + uniquePerms.size() + " unique Android permission(s)");
            return response;
        });
    }
}
```

- [ ] **Step 3: 添加 GET /chain/permissions 端点到 GraphController**

在 `GraphController.java` 的 `getReachability` 端点之后添加：

```java
@GetMapping("/chain/permissions")
public ApiResponse<Map<String, Object>> getPermissionAnalysis(
        @RequestParam String ids,
        @RequestParam(required = false) String projectId) {
    try {
        List<String> nodeIdList = Arrays.stream(ids.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
        return ApiResponse.ok(repository.analyzePermissions(nodeIdList, projectId));
    } catch (Exception e) {
        log.warn("Permission analysis failed: {}", e.getMessage());
        return ApiResponse.ok(Map.of("findings", List.of(), "uniquePermissions", List.of(),
            "totalPermissions", 0, "riskLevel", "unknown", "summary", "Analysis failed"));
    }
}
```

- [ ] **Step 4: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/AndroidPermissionMapping.java graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add permission boundary analysis with Android API mapping

New AndroidPermissionMapping class maps 30+ sensitive Android API patterns
to their required permissions. The /chain/permissions endpoint accepts a
comma-separated list of node IDs and returns permission findings with
risk level assessment.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: Chain Semantic Labeling API (R2.3)

**Depends on:** None
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/SemanticAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 analyzePermissions 方法之后插入 analyzeChainSemantics 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 getPermissionAnalysis 端点之后插入 getChainSemantics 端点）

- [ ] **Step 1: 创建 SemanticAnalyzer 类 — 调用链语义标注规则引擎**

```java
package com.codegraph.store;

import java.util.*;

public class SemanticAnalyzer {

    private static final Map<String, String> NAME_RULES = new LinkedHashMap<>();
    private static final Set<String> HIGH_RISK_ROLES = Set.of("crypto_operation", "dynamic_loading", "command_execution");
    private static final Set<String> MEDIUM_RISK_ROLES = Set.of("network_io", "reflection", "file_io");

    static {
        // Entry points
        put("onCreate", "lifecycle");
        put("onStart", "lifecycle");
        put("onResume", "lifecycle");
        put("onPause", "lifecycle");
        put("onStop", "lifecycle");
        put("onDestroy", "lifecycle");

        // User actions
        put("onClick", "user_action");
        put("onItemClick", "user_action");
        put("onLongClick", "user_action");
        put("onTouch", "user_action");

        // Crypto operations
        put("Cipher", "crypto_operation");
        put("doFinal", "crypto_operation");
        put("SecretKey", "crypto_operation");
        put("MessageDigest", "crypto_operation");
        put("SecretKeySpec", "crypto_operation");
        put("IvParameterSpec", "crypto_operation");
        put("KeyGenerator", "crypto_operation");
        put("encrypt", "crypto_operation");
        put("decrypt", "crypto_operation");

        // Network I/O
        put("HttpURLConnection", "network_io");
        put("openConnection", "network_io");
        put("OkHttpClient", "network_io");
        put("Request.Builder", "network_io");

        // File I/O
        put("FileInputStream", "file_io");
        put("FileOutputStream", "file_io");
        put("BufferedReader", "file_io");
        put("BufferedWriter", "file_io");
        put("readFile", "file_io");
        put("writeFile", "file_io");

        // Data storage
        put("SharedPreferences", "data_storage");
        put("SQLiteDatabase", "data_storage");
        put("openOrCreateDatabase", "data_storage");

        // Reflection
        put("forName", "reflection");
        put("getDeclaredMethod", "reflection");
        put("getDeclaredField", "reflection");
        put("setAccessible", "reflection");

        // Dynamic loading
        put("DexClassLoader", "dynamic_loading");
        put("PathClassLoader", "dynamic_loading");
        put("loadClass", "dynamic_loading");
        put("loadLibrary", "dynamic_loading");
        put("System.load", "dynamic_loading");

        // Command execution
        put("Runtime.exec", "command_execution");
        put("ProcessBuilder", "command_execution");
        put("getRuntime", "command_execution");

        // String operations
        put("String.format", "string_operation");
        put("StringBuilder", "string_operation");
        put("split", "string_operation");

        // Type checking
        put("instanceof", "type_check");
        put("getClass", "type_check");
        put("getSimpleName", "type_check");
    }

    private static void put(String pattern, String role) {
        NAME_RULES.put(pattern, role);
    }

    public static List<Map<String, Object>> labelNodes(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> labeled = new ArrayList<>();
        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String type = String.valueOf(node.getOrDefault("type", ""));
            String role = determineRole(name, type);
            Map<String, Object> labeledNode = new LinkedHashMap<>();
            labeledNode.put("nodeId", node.getOrDefault("id", ""));
            labeledNode.put("nodeName", name);
            labeledNode.put("nodeType", type);
            labeledNode.put("role", role);
            labeled.add(labeledNode);
        }
        return labeled;
    }

    private static String determineRole(String name, String type) {
        for (var entry : NAME_RULES.entrySet()) {
            if (name.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        if ("SmaliClass".equals(type)) return "class_definition";
        if ("SmaliField".equals(type)) return "field_access";
        if ("StringConst".equals(type)) return "string_constant";
        return "method_call";
    }

    public static Set<String> collectTags(List<Map<String, Object>> labeledNodes) {
        Set<String> tags = new LinkedHashSet<>();
        for (Map<String, Object> node : labeledNodes) {
            tags.add(String.valueOf(node.get("role")));
        }
        tags.remove("method_call");
        tags.remove("class_definition");
        tags.remove("field_access");
        tags.remove("string_constant");
        return tags;
    }

    public static String assessRisk(List<Map<String, Object>> labeledNodes) {
        Set<String> roles = new HashSet<>();
        for (Map<String, Object> node : labeledNodes) {
            roles.add(String.valueOf(node.get("role")));
        }
        for (String high : HIGH_RISK_ROLES) {
            if (roles.contains(high)) return "high";
        }
        for (String medium : MEDIUM_RISK_ROLES) {
            if (roles.contains(medium)) return "medium";
        }
        return "low";
    }
}
```

- [ ] **Step 2: 添加 analyzeChainSemantics 方法到 GraphRepository — 调用链语义分析**

在 `GraphRepository.java` 的 `analyzePermissions` 方法之后添加：

```java
public Map<String, Object> analyzeChainSemantics(String startNodeId, int maxDepth, String projectId) {
    String cypher = "MATCH (start:CodeNode {id: $startId}) " +
        "MATCH path = (start)-[*1.." + Math.min(maxDepth, 10) + "]->(neighbor:CodeNode) " +
        "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes " +
        "UNWIND pathNodes AS pn " +
        "RETURN collect(DISTINCT pn) AS allNodes";
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("startId", startNodeId);
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            var result = tx.run(cypher, params);
            List<Map<String, Object>> allNodes = new ArrayList<>();
            if (result.hasNext()) {
                allNodes = result.next().get("allNodes").asList(v -> v.asMap());
            }
            List<Map<String, Object>> labeledChain = SemanticAnalyzer.labelNodes(allNodes);
            Set<String> tags = SemanticAnalyzer.collectTags(labeledChain);
            String riskLevel = SemanticAnalyzer.assessRisk(labeledChain);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("chain", labeledChain);
            response.put("tags", new ArrayList<>(tags));
            response.put("riskLevel", riskLevel);
            response.put("totalNodes", labeledChain.size());
            response.put("summary", "Call chain from " + startNodeId + " contains " + labeledChain.size() +
                " nodes, tagged: " + String.join(", ", tags) + ", risk: " + riskLevel);
            return response;
        });
    }
}
```

- [ ] **Step 3: 添加 GET /nodes/semantics 端点到 GraphController**

在 `GraphController.java` 的 `getPermissionAnalysis` 端点之后添加：

```java
@GetMapping("/nodes/semantics")
public ApiResponse<Map<String, Object>> getChainSemantics(
        @RequestParam String id,
        @RequestParam(defaultValue = "5") int depth,
        @RequestParam(required = false) String projectId) {
    try {
        return ApiResponse.ok(repository.analyzeChainSemantics(id, depth, projectId));
    } catch (Exception e) {
        log.warn("Semantic analysis failed: {}", e.getMessage());
        return ApiResponse.ok(Map.of("chain", List.of(), "tags", List.of(),
            "riskLevel", "unknown", "summary", "Analysis failed"));
    }
}
```

- [ ] **Step 4: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/SemanticAnalyzer.java graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add chain semantic labeling with role-based analysis

New SemanticAnalyzer class labels each node in a call chain with roles
(lifecycle, crypto_operation, network_io, etc.), computes aggregate tags
and risk level (high/medium/low) for the entire chain.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: Batch Query API (R2.5)

**Depends on:** Task 1, Task 2, Task 3
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 getChainSemantics 端点之后插入 batchQuery 端点）

- [ ] **Step 1: 添加 POST /batch 端点到 GraphController — 批量查询聚合**

在 `GraphController.java` 的 `getChainSemantics` 端点之后添加：

```java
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
```

- [ ] **Step 2: 验证全量 Maven 构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add batch query endpoint for aggregated multi-query execution

POST /batch accepts an array of query specifications and executes them
in a single request, reducing network roundtrips for Agent workflows.
Supports all existing query types: stats, callchain, callers, scope,
reachability, permissions, semantics, and search.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 5: Frontend TypeScript Integration

**Depends on:** Task 1, Task 2, Task 3, Task 4
**Files:**
- Modify: `frontend/src/types/index.ts`（在 ScopeResult 之后添加 4 个新类型）
- Modify: `frontend/src/services/api.ts`（添加 4 个新 API 函数）

- [ ] **Step 1: 添加 Round 2 TypeScript 类型到 types/index.ts**

在 `frontend/src/types/index.ts` 的 `ScopeResult` 接口之后、`ViewMode` 之前添加：

```typescript
export interface ReachabilityResult {
  paths: Array<{ nodes: GraphNode[]; edges: GraphEdge[] }>;
  totalPaths: number;
  summary: string;
}

export interface PermissionFinding {
  nodeId: string;
  nodeName: string;
  nodeType: string;
  permissions: string[];
  matchedPattern: string;
}

export interface PermissionAnalysisResult {
  findings: PermissionFinding[];
  uniquePermissions: string[];
  totalPermissions: number;
  riskLevel: string;
  summary: string;
}

export interface SemanticNode {
  nodeId: string;
  nodeName: string;
  nodeType: string;
  role: string;
}

export interface SemanticAnalysisResult {
  chain: SemanticNode[];
  tags: string[];
  riskLevel: string;
  totalNodes: number;
  summary: string;
}

export interface BatchQueryItem {
  type: string;
  params: Record<string, unknown>;
}

export interface BatchResult {
  results: Record<string, unknown>;
  summary: string;
}
```

- [ ] **Step 2: 添加 Round 2 API 函数到 api.ts**

在 `frontend/src/services/api.ts` 的 `getNodeScope` 函数之后添加：

```typescript
export async function getReachability(sourceId: string, targetId: string, maxDepth = 6, projectId?: string): Promise<ReachabilityResult> {
  const res = await api.get<ApiResponse<ReachabilityResult>>('/graph/nodes/reachability', {
    params: { sourceId, targetId, maxDepth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzePermissions(ids: string[], projectId?: string): Promise<PermissionAnalysisResult> {
  const res = await api.get<ApiResponse<PermissionAnalysisResult>>('/graph/chain/permissions', {
    params: { ids: ids.join(','), ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeChainSemantics(id: string, depth = 5, projectId?: string): Promise<SemanticAnalysisResult> {
  const res = await api.get<ApiResponse<SemanticAnalysisResult>>('/graph/nodes/semantics', {
    params: { id, depth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function batchQuery(queries: BatchQueryItem[]): Promise<BatchResult> {
  const res = await api.post<ApiResponse<BatchResult>>('/graph/batch', { queries });
  return res.data.data;
}
```

同时在 import 行中添加新类型：

文件: `frontend/src/services/api.ts:1`（替换 import 行）

```typescript
import type { ApiResponse, GraphStats, GraphNode, NeighborResult, Project, PagedNodesResult, StringSearchResult, ExportResult, CallersResult, StringBackrefResult, ScopeResult, ReachabilityResult, PermissionAnalysisResult, SemanticAnalysisResult, BatchQueryItem, BatchResult } from '../types';
```

- [ ] **Step 3: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/types/index.ts frontend/src/services/api.ts && git commit -m "$(cat <<'EOF'
feat(frontend): add TypeScript API functions for Round 2 deep analysis

Add types and API functions for reachability analysis, permission
boundary analysis, chain semantic labeling, and batch query endpoints.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
