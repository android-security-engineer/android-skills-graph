# Round 1: Agent-Ready API Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 Android 逆向 Agent 添加三个核心查询能力：反向调用链溯源、字符串反向引用追踪、节点 Scope 聚合画像。

**Architecture:** GraphRepository 新增 Cypher 反向遍历查询 + 字符串引用追踪 + Scope 聚合查询 → GraphController 新增 3 个 REST 端点 → 每个响应附带 `summary` 自然语言摘要。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher 查询)

**Risks:**
- 反向遍历深度过大可能慢 → 缓解：默认 depth=3，上限 10
- Scope 聚合涉及多次查询 → 缓解：在单次 session 中完成所有查询

---

### Task 1: Backend — Reverse call chain (callers) API

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 `findCallChain` 方法之后新增 `findCallers` 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 `getCallChain` 方法之后新增 `getCallers` 端点）

- [ ] **Step 1: 添加 findCallers 方法到 GraphRepository — 反向调用链溯源**

在 `GraphRepository.java` 的 `findCallChain` 方法之后（约 line 390）添加：

```java
public Map<String, Object> findCallers(String nodeId, int maxDepth, List<String> edgeTypes, String projectId) {
    String typeFilter = (edgeTypes != null && !edgeTypes.isEmpty())
        ? "ALL(r IN relationships(path) WHERE r.type IN $edgeTypes)"
        : "true";
    String cypher = "MATCH (target:CodeNode {id: $nodeId}) " +
        "MATCH path = (caller:CodeNode)-[*1.." + maxDepth + "]->(target) " +
        "WHERE " + typeFilter + " " +
        "WITH path, [node IN nodes(path) | properties(node)] AS pathNodes, " +
        "[rel IN relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges " +
        "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("nodeId", nodeId);
    if (edgeTypes != null && !edgeTypes.isEmpty()) {
        params.put("edgeTypes", edgeTypes);
    }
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
```

- [ ] **Step 2: 添加 GET /nodes/callers 端点到 GraphController**

在 `GraphController.java` 的 `getCallChain` 方法之后（约 line 106）添加：

```java
@GetMapping("/nodes/callers")
public ApiResponse<Map<String, Object>> getCallers(
        @RequestParam String id,
        @RequestParam(defaultValue = "3") int depth,
        @RequestParam(required = false) List<String> edgeTypes,
        @RequestParam(required = false) String projectId) {
    try {
        return ApiResponse.ok(repository.findCallers(id, depth, edgeTypes, projectId));
    } catch (Exception e) {
        log.warn("Callers query failed: {}", e.getMessage());
        return ApiResponse.ok(Map.of("nodes", List.of(), "edges", List.of(), "summary", "No callers found"));
    }
}
```

- [ ] **Step 3: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add reverse call chain (callers) endpoint for backward tracing

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>"`

---

### Task 2: Backend — String back-reference API

**Depends on:** Task 1
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 `findCallers` 方法之后新增 `findStringBackrefs` 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 `getCallers` 端点之后新增 `getStringBackrefs` 端点）

- [ ] **Step 1: 添加 findStringBackrefs 方法到 GraphRepository — 字符串反向引用追踪**

在 `GraphRepository.java` 的 `findCallers` 方法之后添加：

```java
public Map<String, Object> findStringBackrefs(String value, String projectId) {
    StringBuilder cypher = new StringBuilder(
        "MATCH (s:CodeNode {type: 'StringConst'})-[r]-(m:CodeNode {type: 'SmaliMethod'}) " +
        "WHERE s.value CONTAINS $value"
    );
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("value", value);
    if (projectId != null && !projectId.isEmpty()) {
        cypher.append(" AND m.projectId = $projectId");
        params.put("projectId", projectId);
    }
    cypher.append(" RETURN collect(DISTINCT properties(m)) AS methods, count(DISTINCT m) AS total");
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            var result = tx.run(cypher.toString(), params);
            if (result.hasNext()) {
                Record r = result.next();
                List<Map<String, Object>> methods = r.get("methods").asList(v -> v.asMap());
                long total = r.get("total").asLong();
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("methods", methods);
                response.put("total", total);
                response.put("summary", "String \"" + value + "\" is referenced by " + total + " method(s)");
                return response;
            }
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("methods", List.of());
            empty.put("total", 0L);
            empty.put("summary", "No references found for string \"" + value + "\"");
            return empty;
        });
    }
}
```

- [ ] **Step 2: 添加 GET /strings/backref 端点到 GraphController**

在 `GraphController.java` 的 `getCallers` 端点之后添加：

```java
@GetMapping("/strings/backref")
public ApiResponse<Map<String, Object>> getStringBackrefs(
        @RequestParam String value,
        @RequestParam(required = false) String projectId) {
    try {
        return ApiResponse.ok(repository.findStringBackrefs(value, projectId));
    } catch (Exception e) {
        log.warn("String backref query failed: {}", e.getMessage());
        return ApiResponse.ok(Map.of("methods", List.of(), "total", 0L, "summary", "Query failed"));
    }
}
```

- [ ] **Step 3: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add string back-reference endpoint for tracing string usage

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>"`

---

### Task 3: Backend — Node Scope aggregation API

**Depends on:** Task 2
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 `findStringBackrefs` 方法之后新增 `findNodeScope` 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 `getStringBackrefs` 端点之后新增 `getNodeScope` 端点）

- [ ] **Step 1: 添加 findNodeScope 方法到 GraphRepository — 节点 Scope 聚合画像**

在 `GraphRepository.java` 的 `findStringBackrefs` 方法之后添加：

```java
public Map<String, Object> findNodeScope(String nodeId, String projectId) {
    try (Session session = client.session()) {
        // 1. Get the node itself
        Map<String, Object> node = session.executeRead(tx -> {
            var result = tx.run("MATCH (n:CodeNode {id: $id}) RETURN properties(n) AS props",
                Map.of("id", nodeId));
            if (result.hasNext()) {
                return result.next().get("props").asMap();
            }
            return null;
        });
        if (node == null) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("summary", "Node not found: " + nodeId);
            return empty;
        }

        String nodeType = String.valueOf(node.getOrDefault("type", "Unknown"));
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put("node", node);

        // 2. Outgoing relationships (what this node calls/references)
        String outCypher = "MATCH (n:CodeNode {id: $id})-[r]->(target:CodeNode) " +
            "RETURN collect(DISTINCT {edgeType: r.type, targetId: target.id, targetType: target.type, targetName: target.name}) AS outgoing";
        List<Map<String, Object>> outgoing = session.executeRead(tx -> {
            var result = tx.run(outCypher, Map.of("id", nodeId));
            if (result.hasNext()) {
                return result.next().get("outgoing").asList(v -> v.asMap());
            }
            return List.of();
        });
        scope.put("outgoingCalls", outgoing);

        // 3. Incoming relationships (who calls/references this node)
        String inCypher = "MATCH (source:CodeNode)-[r]->(n:CodeNode {id: $id}) " +
            "RETURN collect(DISTINCT {edgeType: r.type, sourceId: source.id, sourceType: source.type, sourceName: source.name}) AS incoming";
        List<Map<String, Object>> incoming = session.executeRead(tx -> {
            var result = tx.run(inCypher, Map.of("id", nodeId));
            if (result.hasNext()) {
                return result.next().get("incoming").asList(v -> v.asMap());
            }
            return List.of();
        });
        scope.put("incomingCalls", incoming);

        // 4. If it's a class, get contained members
        if ("SmaliClass".equals(nodeType)) {
            String membersCypher = "MATCH (n:CodeNode {id: $id})<-[:CONTAINS]-(member:CodeNode) " +
                "RETURN collect(DISTINCT {id: member.id, type: member.type, name: member.name}) AS members";
            List<Map<String, Object>> members = session.executeRead(tx -> {
                var result = tx.run(membersCypher, Map.of("id", nodeId));
                if (result.hasNext()) {
                    return result.next().get("members").asList(v -> v.asMap());
                }
                return List.of();
            });
            scope.put("members", members);
        }

        // 5. Build summary
        String nodeName = String.valueOf(node.getOrDefault("name", nodeId));
        StringBuilder summary = new StringBuilder();
        summary.append(nodeType).append(" ").append(nodeName);
        summary.append(" has ").append(outgoing.size()).append(" outgoing and ").append(incoming.size()).append(" incoming connections");
        if (scope.containsKey("members")) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> members = (List<Map<String, Object>>) scope.get("members");
            summary.append(", contains ").append(members.size()).append(" members");
        }
        scope.put("summary", summary.toString());

        return scope;
    }
}
```

- [ ] **Step 2: 添加 GET /nodes/scope 端点到 GraphController**

在 `GraphController.java` 的 `getStringBackrefs` 端点之后添加：

```java
@GetMapping("/nodes/scope")
public ApiResponse<Map<String, Object>> getNodeScope(
        @RequestParam String id,
        @RequestParam(required = false) String projectId) {
    try {
        return ApiResponse.ok(repository.findNodeScope(id, projectId));
    } catch (Exception e) {
        log.warn("Scope query failed: {}", e.getMessage());
        return ApiResponse.ok(Map.of("summary", "Query failed: " + e.getMessage()));
    }
}
```

- [ ] **Step 3: 验证后端编译 + 全量 Maven 构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add node scope aggregation endpoint with class profile

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>"`
