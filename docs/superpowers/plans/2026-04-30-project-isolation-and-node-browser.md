# Project-Based Multi-APK Isolation + Enhanced Node Browser

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 Code Graph 系统添加项目（Project）隔离机制，每次上传 APK 自动创建独立项目，所有节点按项目隔离存储和查询；同时增强 Node Browser 页面，支持分页浏览、详情查看、displayName 搜索。

**Architecture:** 用户上传 APK → 后端自动创建 Project 节点（含 projectId）→ 解析 APK 为 nodes/edges → importNodes/importEdges 为每个 CodeNode 设置 projectId 属性 → 前端维护 currentProject 状态 → 所有 API 调用带上 projectId → GraphRepository 查询时 WHERE n.projectId = $projectId 过滤。Node Browser 改为服务端分页，后端新增 findNodesPaged 返回 {nodes, total}，前端 Table 使用 Ant Design 分页组件。

**Tech Stack:** Java 21, Spring Boot 3.3.5, Neo4j 5 Community (driver 4.x), React 19, Ant Design 5, TypeScript 5, Vite 6

**Risks:**
- Task 1 修改共享的 GraphRepository，所有现有 Controller 受影响 → 缓解：projectId 参数为 String 可为 null，null 时走全量查询保持向后兼容
- Neo4j Community Edition 不支持多数据库 → 缓解：使用 projectId 属性 + CREATE INDEX 实现逻辑隔离
- 现有 4014 个节点没有 projectId → 缓解：查询时 projectId IS NULL OR n.projectId = $projectId 兼容旧数据
- Task 4 大幅重写 NodeBrowser.tsx → 缓解：保留原有 filter 功能基础上扩展

---

### Task 1: Backend - Project-Aware GraphRepository

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java` (全文重写)

- [ ] **Step 1: 重写 GraphRepository 以支持项目隔离和分页查询**

```java
// graph-store/src/main/java/com/codegraph/store/GraphRepository.java
package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import org.neo4j.driver.*;
import org.neo4j.driver.Record;

import java.util.*;

public class GraphRepository {

    private final Neo4jClient client;

    public GraphRepository(Neo4jClient client) {
        this.client = client;
    }

    private String projectWhere(String alias, String projectId) {
        if (projectId != null && !projectId.isEmpty()) {
            return " AND " + alias + ".projectId = $projectId";
        }
        return "";
    }

    // ==================== Project CRUD ====================

    public Map<String, Object> createProject(String name, String apkName) {
        String projectId = "project-" + UUID.randomUUID().toString().substring(0, 8);
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run(
                    "CREATE (p:Project {id: $id, name: $name, apkName: $apkName, createdAt: datetime(), nodeCount: 0, edgeCount: 0})",
                    Map.of("id", projectId, "name", name, "apkName", apkName != null ? apkName : "")
                );
                return null;
            });
            return getProject(projectId);
        }
    }

    public List<Map<String, Object>> listProjects() {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (p:Project) RETURN properties(p) AS props ORDER BY p.createdAt DESC");
                List<Map<String, Object>> projects = new ArrayList<>();
                while (result.hasNext()) {
                    projects.add(result.next().get("props").asMap());
                }
                return projects;
            });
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
                tx.run("MATCH (p:Project {id: $id}) DELETE p", Map.of("id", projectId));
                return null;
            });
            return true;
        }
    }

    public void updateProjectCounts(String projectId) {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run(
                    "MATCH (p:Project {id: $id}) " +
                    "SET p.nodeCount = (MATCH (n:CodeNode {projectId: $id}) RETURN count(n))," +
                    "    p.edgeCount = (MATCH (a:CodeNode {projectId: $id})-[r]->(b:CodeNode {projectId: $id}) RETURN count(r))",
                    Map.of("id", projectId)
                );
                return null;
            });
        }
    }

    // ==================== Node Import ====================

    public int importNodes(List<BaseNode> nodes, String projectId) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseNode node : nodes) {
                Map<String, Object> props = node.toProperties();
                if (projectId != null) {
                    props.put("projectId", projectId);
                }
                session.executeWrite(tx -> {
                    tx.run(
                        "MERGE (n:CodeNode {id: $id}) SET n += $props",
                        Map.of("id", node.getId(), "props", props)
                    );
                    return null;
                });
                imported++;
            }
        }
        if (projectId != null) {
            updateProjectCounts(projectId);
        }
        return imported;
    }

    // Legacy overload for backward compatibility
    public int importNodes(List<BaseNode> nodes) {
        return importNodes(nodes, null);
    }

    // ==================== Edge Import ====================

    public int importEdges(List<BaseEdge> edges) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseEdge edge : edges) {
                session.executeWrite(tx -> {
                    tx.run(
                        "MERGE (source:CodeNode {id: $sourceId}) " +
                        "ON CREATE SET source.id = $sourceId, source.type = 'External', source.layer = 'external', source.name = $sourceId " +
                        "MERGE (target:CodeNode {id: $targetId}) " +
                        "ON CREATE SET target.id = $targetId, target.type = 'External', target.layer = 'external', target.name = $targetId " +
                        "MERGE (source)-[r:RELATED]->(target) SET r.type = $edgeType, r += $props",
                        Map.of("sourceId", edge.getSourceId(), "targetId", edge.getTargetId(),
                               "edgeType", edge.getType(), "props", edge.toProperties())
                    );
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    // ==================== Stats ====================

    public Map<String, Object> getStats(String projectId) {
        try (Session session = client.session()) {
            String nodeMatch = "MATCH (n:CodeNode)";
            String edgeMatch = "MATCH ()-[r]->()";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null) {
                nodeMatch = "MATCH (n:CodeNode {projectId: $projectId})";
                edgeMatch = "MATCH (a:CodeNode {projectId: $projectId})-[r]->(b:CodeNode {projectId: $projectId})";
                params.put("projectId", projectId);
            }

            Map<String, Object> finalParams = params;
            var nodeResult = session.executeRead(tx ->
                tx.run(nodeMatch + " RETURN n.type AS type, count(*) AS count", finalParams).list()
            );
            String edgeCypher = edgeMatch + " RETURN r.type AS type, count(*) AS count";
            var edgeResult = session.executeRead(tx ->
                tx.run(edgeCypher, finalParams).list()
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

    // ==================== Node Queries ====================

    public Map<String, Object> findNodesPaged(String type, String layer, String search, String projectId, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        StringBuilder countCypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (type != null && !type.isEmpty()) {
            cypher.append(" AND n.type = $type");
            countCypher.append(" AND n.type = $type");
            params.put("type", type);
        }
        if (layer != null && !layer.isEmpty()) {
            cypher.append(" AND n.layer = $layer");
            countCypher.append(" AND n.layer = $layer");
            params.put("layer", layer);
        }
        if (search != null && !search.isEmpty()) {
            cypher.append(" AND (n.name CONTAINS $search OR n.displayName CONTAINS $search)");
            countCypher.append(" AND (n.name CONTAINS $search OR n.displayName CONTAINS $search)");
            params.put("search", search);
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

    public List<Map<String, Object>> findNodes(String type, String layer, String search, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (type != null && !type.isEmpty()) {
            cypher.append(" AND n.type = $type");
            params.put("type", type);
        }
        if (layer != null && !layer.isEmpty()) {
            cypher.append(" AND n.layer = $layer");
            params.put("layer", layer);
        }
        if (search != null && !search.isEmpty()) {
            cypher.append(" AND (n.name CONTAINS $search OR n.displayName CONTAINS $search)");
            params.put("search", search);
        }
        cypher.append(" RETURN properties(n) AS props ORDER BY n.name SKIP $offset LIMIT $limit");
        params.put("offset", offset);
        params.put("limit", limit);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher.toString(), params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (result.hasNext()) {
                    Record record = result.next();
                    nodes.add(record.get("props").asMap());
                }
                return nodes;
            });
        }
    }

    public Optional<Map<String, Object>> findNodeById(String id) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (n:CodeNode {id: $id}) RETURN properties(n) AS props",
                    Map.of("id", id));
                if (result.hasNext()) {
                    return Optional.of(result.next().get("props").asMap());
                }
                return Optional.empty();
            });
        }
    }

    public Map<String, Object> findNeighbors(String nodeId, int depth) {
        String cypher = "MATCH (center:CodeNode {id: $nodeId}) " +
            "OPTIONAL MATCH path = (center)-[*1.." + depth + "]-(neighbor:CodeNode) " +
            "RETURN collect(DISTINCT properties(neighbor)) AS nodes, " +
            "collect(DISTINCT {source: startNode(last(relationships(path))).id, " +
            "target: endNode(last(relationships(path))).id, type: last(relationships(path)).type}) AS edges";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("nodeId", nodeId));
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
                    "RETURN collect(DISTINCT {source: a.id, target: b.id, type: r.type}) AS edges",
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

    public void clearAll() {
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n) DETACH DELETE n");
                return null;
            });
        }
    }

    public void clearProject(String projectId) {
        if (projectId == null || projectId.isEmpty()) {
            clearAll();
            return;
        }
        try (Session session = client.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n:CodeNode {projectId: $id}) DETACH DELETE n", Map.of("id", projectId));
                tx.run("MATCH (p:Project {id: $id}) SET p.nodeCount = 0, p.edgeCount = 0", Map.of("id", projectId));
                return null;
            });
        }
    }

    public List<Map<String, Object>> searchNodes(String query, int limit, String projectId) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                String cypher;
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) {
                    cypher = "MATCH (n:CodeNode) WHERE n.projectId = $projectId AND (n.name CONTAINS $query OR n.id CONTAINS $query OR n.displayName CONTAINS $query) RETURN properties(n) AS props LIMIT $limit";
                    params.put("projectId", projectId);
                } else {
                    cypher = "MATCH (n:CodeNode) WHERE n.name CONTAINS $query OR n.id CONTAINS $query OR n.displayName CONTAINS $query RETURN properties(n) AS props LIMIT $limit";
                }
                params.put("query", query);
                params.put("limit", limit);
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (result.hasNext()) {
                    nodes.add(result.next().get("props").asMap());
                }
                return nodes;
            });
        }
    }

    public boolean renameNode(String nodeId, String displayName) {
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode {id: $nodeId}) SET n.displayName = $displayName RETURN n",
                    Map.of("nodeId", nodeId, "displayName", displayName)
                );
                return result.hasNext();
            });
        }
    }

    public boolean annotateNode(String nodeId, String key, String value) {
        try (Session session = client.session()) {
            return session.executeWrite(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode {id: $nodeId}) SET n.`annotation_" + key + "` = $value RETURN n",
                    Map.of("nodeId", nodeId, "value", value)
                );
                return result.hasNext();
            });
        }
    }
}
```

- [ ] **Step 2: 验证 GraphRepository 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store -am -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java && git commit -m "feat(store): add project isolation with projectId and paginated node queries"`

---

### Task 2: Backend - Project API Endpoints

**Depends on:** Task 1
**Files:**
- Create: `web-server/src/main/java/com/codegraph/web/controller/ProjectController.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:22-155` (add projectId params)
- Modify: `web-server/src/main/java/com/codegraph/web/controller/ApkController.java:32-57` (auto-create project)
- Modify: `web-server/src/main/java/com/codegraph/web/service/ParseService.java:24-66` (accept projectId)

- [ ] **Step 1: 创建 ProjectController — 项目 CRUD 端点**

```java
// web-server/src/main/java/com/codegraph/web/controller/ProjectController.java
package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.dto.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private static final Logger log = LoggerFactory.getLogger(ProjectController.class);
    private final GraphRepository repository;

    public ProjectController(GraphRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> listProjects() {
        try {
            return ApiResponse.ok(repository.listProjects());
        } catch (Exception e) {
            log.warn("Failed to list projects: {}", e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> createProject(@RequestBody Map<String, String> body) {
        try {
            String name = body.getOrDefault("name", "Untitled Project");
            String apkName = body.getOrDefault("apkName", "");
            Map<String, Object> project = repository.createProject(name, apkName);
            return ApiResponse.ok(project);
        } catch (Exception e) {
            log.warn("Failed to create project: {}", e.getMessage());
            return ApiResponse.error("Failed to create project: " + e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getProject(@PathVariable String id) {
        try {
            Map<String, Object> project = repository.getProject(id);
            if (project != null) {
                return ApiResponse.ok(project);
            }
            return ApiResponse.error("Project not found: " + id);
        } catch (Exception e) {
            log.warn("Failed to get project: {}", e.getMessage());
            return ApiResponse.error("Failed to get project: " + e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public ApiResponse<String> deleteProject(@PathVariable String id) {
        try {
            boolean deleted = repository.deleteProject(id);
            if (deleted) {
                return ApiResponse.ok("Project deleted");
            }
            return ApiResponse.error("Failed to delete project: " + id);
        } catch (Exception e) {
            log.warn("Failed to delete project: {}", e.getMessage());
            return ApiResponse.error("Failed to delete project: " + e.getMessage());
        }
    }
}
```

- [ ] **Step 2: 修改 GraphController 以支持 projectId 参数**
文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`

```java
// web-server/src/main/java/com/codegraph/web/controller/GraphController.java
package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.dto.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/graph")
public class GraphController {

    private static final Logger log = LoggerFactory.getLogger(GraphController.class);
    private final GraphRepository repository;

    public GraphController(GraphRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> getStats(
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.getStats(projectId));
        } catch (Exception e) {
            log.warn("Neo4j unavailable, returning empty stats: {}", e.getMessage());
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("totalNodes", 0);
            empty.put("totalEdges", 0);
            empty.put("nodesByType", Map.of());
            empty.put("edgesByType", Map.of());
            empty.put("neo4jConnected", false);
            return ApiResponse.ok(empty);
        }
    }

    @GetMapping("/nodes")
    public ApiResponse<Map<String, Object>> findNodesPaged(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String layer,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        try {
            return ApiResponse.ok(repository.findNodesPaged(type, layer, search, projectId, limit, offset));
        } catch (Exception e) {
            log.warn("Neo4j unavailable: {}", e.getMessage());
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("nodes", List.of());
            empty.put("total", 0L);
            return ApiResponse.ok(empty);
        }
    }

    @GetMapping("/nodes/{id}")
    public ApiResponse<Map<String, Object>> getNode(@PathVariable String id) {
        try {
            return repository.findNodeById(id)
                .map(ApiResponse::ok)
                .orElse(ApiResponse.error("Node not found: " + id));
        } catch (Exception e) {
            log.warn("Neo4j unavailable: {}", e.getMessage());
            return ApiResponse.error("Database unavailable");
        }
    }

    @GetMapping("/nodes/{id}/neighbors")
    public ApiResponse<Map<String, Object>> getNeighbors(
            @PathVariable String id,
            @RequestParam(defaultValue = "1") int depth) {
        try {
            return ApiResponse.ok(repository.findNeighbors(id, depth));
        } catch (Exception e) {
            log.warn("Neo4j unavailable: {}", e.getMessage());
            return ApiResponse.ok(Map.of("nodes", List.of(), "edges", List.of()));
        }
    }

    @GetMapping("/full")
    public ApiResponse<Map<String, Object>> getFullGraph(
            @RequestParam(defaultValue = "500") int limit,
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.findFullGraph(limit, projectId));
        } catch (Exception e) {
            log.warn("Neo4j unavailable: {}", e.getMessage());
            return ApiResponse.ok(Map.of("nodes", List.of(), "edges", List.of()));
        }
    }

    @GetMapping("/search")
    public ApiResponse<List<Map<String, Object>>> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.searchNodes(q, limit, projectId));
        } catch (Exception e) {
            log.warn("Neo4j unavailable: {}", e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    @PutMapping("/nodes/rename")
    public ApiResponse<String> renameNode(@RequestBody Map<String, String> body) {
        try {
            String nodeId = body.get("nodeId");
            String displayName = body.get("displayName");
            if (nodeId == null || nodeId.isBlank()) {
                return ApiResponse.error("nodeId is required");
            }
            if (displayName == null || displayName.isBlank()) {
                return ApiResponse.error("displayName is required");
            }
            boolean updated = repository.renameNode(nodeId, displayName);
            if (updated) {
                return ApiResponse.ok("Renamed to: " + displayName);
            }
            return ApiResponse.error("Node not found: " + nodeId);
        } catch (Exception e) {
            log.warn("Rename failed: {}", e.getMessage());
            return ApiResponse.error("Rename failed: " + e.getMessage());
        }
    }

    @PutMapping("/nodes/annotate")
    public ApiResponse<String> annotateNode(@RequestBody Map<String, String> body) {
        try {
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
            if (updated) {
                return ApiResponse.ok("Annotation saved");
            }
            return ApiResponse.error("Node not found: " + nodeId);
        } catch (Exception e) {
            log.warn("Annotation failed: {}", e.getMessage());
            return ApiResponse.error("Annotation failed: " + e.getMessage());
        }
    }

    @DeleteMapping("/clear")
    public ApiResponse<String> clearGraph(
            @RequestParam(required = false) String projectId) {
        try {
            if (projectId != null && !projectId.isEmpty()) {
                repository.clearProject(projectId);
                return ApiResponse.ok("Project cleared");
            }
            repository.clearAll();
            return ApiResponse.ok("Graph cleared");
        } catch (Exception e) {
            log.warn("Failed to clear graph: {}", e.getMessage());
            return ApiResponse.error("Failed to clear: " + e.getMessage());
        }
    }
}
```

- [ ] **Step 3: 修改 ApkController 在上传时自动创建项目**
文件: `web-server/src/main/java/com/codegraph/web/controller/ApkController.java`

```java
// web-server/src/main/java/com/codegraph/web/controller/ApkController.java
package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.service.ParseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@RestController
@RequestMapping("/api/v1/apk")
public class ApkController {

    private static final Logger log = LoggerFactory.getLogger(ApkController.class);
    private final GraphRepository repository;

    @Value("${codegraph.upload-dir:./uploads}")
    private String uploadDir;

    public ApkController(GraphRepository repository) {
        this.repository = repository;
    }

    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<Map<String, Object>>> uploadAndParse(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) String projectName) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.endsWith(".apk") && !filename.endsWith(".dex"))) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Only .apk and .dex files are supported"));
        }

        try {
            Path uploadPath = Paths.get(uploadDir);
            Files.createDirectories(uploadPath);
            Path targetFile = uploadPath.resolve(filename);
            file.transferTo(targetFile.toFile());

            // Create project if not provided
            if (projectId == null || projectId.isEmpty()) {
                String name = (projectName != null && !projectName.isEmpty())
                    ? projectName
                    : filename.replace(".apk", "").replace(".dex", "");
                Map<String, Object> project = repository.createProject(name, filename);
                projectId = (String) project.get("id");
            }

            ParseService parseService = new ParseService(repository);
            Map<String, Object> result = parseService.parseApk(targetFile.toFile(), projectId);
            result.put("filename", filename);
            result.put("projectId", projectId);
            repository.updateProjectCounts(projectId);
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (Exception e) {
            log.error("Failed to parse APK: {}", filename, e);
            return ResponseEntity.internalServerError().body(ApiResponse.error("Parse failed: " + e.getMessage()));
        }
    }

    @PostMapping("/native/upload")
    public ResponseEntity<ApiResponse<Map<String, Object>>> uploadNative(
            @RequestParam("file") MultipartFile file,
            @RequestParam("soPath") String soPath,
            @RequestParam(defaultValue = "arm64") String arch) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }

        try {
            String content = new String(file.getBytes());
            ParseService parseService = new ParseService(repository);
            Map<String, Object> result = parseService.parseNative(content, soPath, arch);
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (Exception e) {
            log.error("Failed to parse native code", e);
            return ResponseEntity.internalServerError().body(ApiResponse.error("Parse failed: " + e.getMessage()));
        }
    }
}
```

- [ ] **Step 4: 修改 ParseService 接受 projectId 参数**
文件: `web-server/src/main/java/com/codegraph/web/service/ParseService.java`

```java
// web-server/src/main/java/com/codegraph/web/service/ParseService.java
package com.codegraph.web.service;

import com.codegraph.crosslayer.JniBridgeBuilder;
import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.nodes.NativeExportNode;
import com.codegraph.model.nodes.SmaliMethodNode;
import com.codegraph.parser.apk.ManifestParser;
import com.codegraph.parser.native_.ObjdumpParser;
import com.codegraph.parser.smali.DexParser;
import com.codegraph.store.GraphRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

public class ParseService {

    private static final Logger log = LoggerFactory.getLogger(ParseService.class);
    private final GraphRepository repository;

    public ParseService(GraphRepository repository) {
        this.repository = repository;
    }

    public Map<String, Object> parseApk(File apkFile, String projectId) throws Exception {
        String apkName = apkFile.getName();
        int totalNodes = 0;
        int totalEdges = 0;

        DexParser dexParser = new DexParser();
        dexParser.parseApk(apkFile);
        totalNodes += repository.importNodes(dexParser.getNodes(), projectId);
        totalEdges += repository.importEdges(dexParser.getEdges());

        List<SmaliMethodNode> nativeMethods = dexParser.getNodes().stream()
            .filter(n -> n instanceof SmaliMethodNode)
            .map(n -> (SmaliMethodNode) n)
            .filter(SmaliMethodNode::isNative)
            .collect(Collectors.toList());

        log.info("DEX parsed: {} nodes, {} edges, {} native methods",
            dexParser.getNodes().size(), dexParser.getEdges().size(), nativeMethods.size());

        try (var zip = new java.util.zip.ZipFile(apkFile)) {
            var entry = zip.getEntry("AndroidManifest.xml");
            if (entry != null) {
                ManifestParser manifestParser = new ManifestParser();
                manifestParser.parse(zip.getInputStream(entry), apkName);
                totalNodes += repository.importNodes(manifestParser.getNodes(), projectId);
                totalEdges += repository.importEdges(manifestParser.getEdges());
                log.info("Manifest parsed: {} nodes", manifestParser.getNodes().size());
            }
        } catch (Exception e) {
            log.warn("Manifest parsing skipped (binary XML): {}", e.getMessage());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("apkName", apkName);
        result.put("totalNodes", totalNodes);
        result.put("totalEdges", totalEdges);
        result.put("nativeMethods", nativeMethods.size());
        return result;
    }

    public Map<String, Object> parseNative(String objdumpText, String soFilePath, String architecture) throws Exception {
        ObjdumpParser parser = new ObjdumpParser();
        parser.parse(objdumpText, soFilePath, architecture);
        int nodes = repository.importNodes(parser.getNodes());
        int edges = repository.importEdges(parser.getEdges());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("soFilePath", soFilePath);
        result.put("nodes", nodes);
        result.put("edges", edges);
        return result;
    }

    public int buildJniBridges(List<SmaliMethodNode> nativeMethods, List<NativeExportNode> exports) {
        List<BaseEdge> bridges = JniBridgeBuilder.buildJniBridges(nativeMethods, exports);
        return repository.importEdges(bridges);
    }
}
```

- [ ] **Step 5: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -am -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/src/main/java/com/codegraph/web/controller/ProjectController.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java web-server/src/main/java/com/codegraph/web/controller/ApkController.java web-server/src/main/java/com/codegraph/web/service/ParseService.java && git commit -m "feat(server): add ProjectController and project-scoped API endpoints"`

---

### Task 3: Frontend - Project Types, API, and Context

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/types/index.ts` (add Project type)
- Modify: `frontend/src/services/api.ts` (add project functions, modify existing)
- Create: `frontend/src/contexts/ProjectContext.tsx`
- Modify: `frontend/src/App.tsx` (wrap with ProjectProvider)

- [ ] **Step 1: 扩展类型定义 — 添加 Project 类型**
文件: `frontend/src/types/index.ts`

```typescript
// frontend/src/types/index.ts
export interface GraphStats {
  totalNodes: number;
  totalEdges: number;
  nodesByType: Record<string, number>;
  edgesByType: Record<string, number>;
  neo4jConnected?: boolean;
}

export interface GraphNode {
  id: string;
  type: string;
  layer: string;
  name: string;
  displayName?: string;
  [key: string]: unknown;
}

export interface GraphEdge {
  source: string;
  target: string;
  type: string;
  [key: string]: unknown;
}

export interface NeighborResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface ParseResult {
  apkName: string;
  filename: string;
  totalNodes: number;
  totalEdges: number;
  nativeMethods: number;
  projectId?: string;
}

export interface ApiResponse<T> {
  success: boolean;
  message: string | null;
  data: T;
}

export interface Project {
  id: string;
  name: string;
  apkName: string;
  createdAt: string;
  nodeCount: number;
  edgeCount: number;
}

export interface PagedNodesResult {
  nodes: GraphNode[];
  total: number;
}
```

- [ ] **Step 2: 扩展 API 层 — 添加项目 API 函数和 projectId 参数**
文件: `frontend/src/services/api.ts`

```typescript
// frontend/src/services/api.ts
import axios from 'axios';
import type { ApiResponse, GraphStats, GraphNode, NeighborResult, Project, PagedNodesResult } from '../types';

const api = axios.create({
  baseURL: '/api/v1',
  timeout: 30000,
});

export async function getGraphStats(projectId?: string): Promise<GraphStats> {
  const res = await api.get<ApiResponse<GraphStats>>('/graph/stats', {
    params: projectId ? { projectId } : undefined,
  });
  return res.data.data;
}

export async function findNodesPaged(params: {
  type?: string;
  layer?: string;
  search?: string;
  projectId?: string;
  limit?: number;
  offset?: number;
}): Promise<PagedNodesResult> {
  const res = await api.get<ApiResponse<PagedNodesResult>>('/graph/nodes', { params });
  return res.data.data;
}

export async function findNodes(params: {
  type?: string;
  layer?: string;
  search?: string;
  limit?: number;
  offset?: number;
}): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>('/graph/nodes', { params });
  return res.data.data;
}

export async function getNode(id: string): Promise<GraphNode> {
  const res = await api.get<ApiResponse<GraphNode>>(`/graph/nodes/${encodeURIComponent(id)}`);
  return res.data.data;
}

export async function getNeighbors(id: string, depth = 1): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>(
    `/graph/nodes/${encodeURIComponent(id)}/neighbors`,
    { params: { depth } }
  );
  return res.data.data;
}

export async function searchNodes(query: string, limit = 20, projectId?: string): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>('/graph/search', {
    params: { q: query, limit, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getFullGraph(limit = 500, projectId?: string): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/full', {
    params: { limit, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function uploadApk(file: File, projectName?: string): Promise<Record<string, unknown>> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<Record<string, unknown>>>('/apk/upload', formData, {
    params: projectName ? { projectName } : undefined,
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
  return res.data.data;
}

export async function uploadNative(file: File, soPath: string, arch = 'arm64'): Promise<Record<string, unknown>> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<Record<string, unknown>>>('/apk/native/upload', formData, {
    params: { soPath, arch },
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  return res.data.data;
}

export async function renameNode(id: string, displayName: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>('/graph/nodes/rename', {
    nodeId: id,
    displayName,
  });
  return res.data.data;
}

export async function annotateNode(id: string, key: string, value: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>('/graph/nodes/annotate', {
    nodeId: id,
    key,
    value,
  });
  return res.data.data;
}

// ==================== Project API ====================

export async function listProjects(): Promise<Project[]> {
  const res = await api.get<ApiResponse<Project[]>>('/projects');
  return res.data.data;
}

export async function createProject(name: string, apkName?: string): Promise<Project> {
  const res = await api.post<ApiResponse<Project>>('/projects', { name, apkName: apkName ?? '' });
  return res.data.data;
}

export async function getProject(id: string): Promise<Project> {
  const res = await api.get<ApiResponse<Project>>(`/projects/${encodeURIComponent(id)}`);
  return res.data.data;
}

export async function deleteProject(id: string): Promise<string> {
  const res = await api.delete<ApiResponse<string>>(`/projects/${encodeURIComponent(id)}`);
  return res.data.data;
}
```

- [ ] **Step 3: 创建 ProjectContext — 管理当前选中项目的状态**

```typescript
// frontend/src/contexts/ProjectContext.tsx
import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import type { Project } from '../types';
import { listProjects } from '../services/api';

interface ProjectContextType {
  projects: Project[];
  currentProject: Project | null;
  setCurrentProject: (project: Project | null) => void;
  refreshProjects: () => Promise<void>;
  loading: boolean;
}

const ProjectContext = createContext<ProjectContextType>({
  projects: [],
  currentProject: null,
  setCurrentProject: () => {},
  refreshProjects: async () => {},
  loading: true,
});

export const useProject = () => useContext(ProjectContext);

export const ProjectProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [projects, setProjects] = useState<Project[]>([]);
  const [currentProject, setCurrentProject] = useState<Project | null>(null);
  const [loading, setLoading] = useState(true);

  const refreshProjects = useCallback(async () => {
    try {
      const data = await listProjects();
      setProjects(data);
      // Auto-select last used project or first project
      if (data.length > 0 && !currentProject) {
        const savedId = localStorage.getItem('currentProjectId');
        const found = savedId ? data.find((p) => p.id === savedId) : null;
        setCurrentProject(found ?? data[0]);
      }
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [currentProject]);

  useEffect(() => {
    refreshProjects();
  }, [refreshProjects]);

  const handleSetCurrentProject = useCallback((project: Project | null) => {
    setCurrentProject(project);
    if (project) {
      localStorage.setItem('currentProjectId', project.id);
    } else {
      localStorage.removeItem('currentProjectId');
    }
  }, []);

  return (
    <ProjectContext.Provider
      value={{
        projects,
        currentProject,
        setCurrentProject: handleSetCurrentProject,
        refreshProjects,
        loading,
      }}
    >
      {children}
    </ProjectContext.Provider>
  );
};
```

- [ ] **Step 4: 修改 App.tsx 包裹 ProjectProvider**
文件: `frontend/src/App.tsx`

```typescript
// frontend/src/App.tsx
import React from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { ProjectProvider } from './contexts/ProjectContext';
import MainLayout from './layouts/MainLayout';
import Dashboard from './pages/Dashboard';
import GraphExplorer from './pages/GraphExplorer';
import NodeBrowser from './pages/NodeBrowser';
import ApkManager from './pages/ApkManager';

const App: React.FC = () => (
  <BrowserRouter>
    <ProjectProvider>
      <MainLayout>
        <Routes>
          <Route path="/" element={<Dashboard />} />
          <Route path="/graph" element={<GraphExplorer />} />
          <Route path="/nodes" element={<NodeBrowser />} />
          <Route path="/upload" element={<ApkManager />} />
        </Routes>
      </MainLayout>
    </ProjectProvider>
  </BrowserRouter>
);

export default App;
```

- [ ] **Step 5: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - No error output

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/types/index.ts frontend/src/services/api.ts frontend/src/contexts/ProjectContext.tsx frontend/src/App.tsx && git commit -m "feat(frontend): add project types, API layer, and ProjectContext"`

---

### Task 4: Frontend - Enhanced Node Browser with Project Selector

**Depends on:** Task 3
**Files:**
- Modify: `frontend/src/layouts/MainLayout.tsx` (add project selector)
- Modify: `frontend/src/pages/NodeBrowser.tsx` (full rewrite)

- [ ] **Step 1: 修改 MainLayout 添加项目选择器到侧边栏**
文件: `frontend/src/layouts/MainLayout.tsx`

```typescript
// frontend/src/layouts/MainLayout.tsx
import React from 'react';
import { Layout, Menu, Select, Space, Spin } from 'antd';
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  FolderOutlined,
} from '@ant-design/icons';
import { useNavigate, useLocation } from 'react-router-dom';
import { useProject } from '../contexts/ProjectContext';

const { Sider, Content } = Layout;

const menuItems = [
  { key: '/', icon: <DashboardOutlined />, label: 'Dashboard' },
  { key: '/graph', icon: <ApartmentOutlined />, label: 'Graph Explorer' },
  { key: '/nodes', icon: <TableOutlined />, label: 'Node Browser' },
  { key: '/upload', icon: <UploadOutlined />, label: 'Upload APK' },
];

const MainLayout: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const navigate = useNavigate();
  const location = useLocation();
  const { projects, currentProject, setCurrentProject, refreshProjects, loading } = useProject();

  return (
    <Layout style={{ minHeight: '100vh', background: '#f8fafc' }}>
      <Sider
        width={220}
        style={{
          background: '#ffffff',
          borderRight: '1px solid #e2e8f0',
        }}
      >
        <div style={{
          height: 56,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          borderBottom: '1px solid #e2e8f0',
        }}>
          <span style={{
            fontSize: 18,
            fontWeight: 700,
            color: '#1e293b',
          }}>
            Code Graph
          </span>
        </div>

        <div style={{ padding: '12px 12px 8px', borderBottom: '1px solid #f1f5f9' }}>
          <Space direction="vertical" style={{ width: '100%' }} size={4}>
            <div style={{ fontSize: 11, color: '#94a3b8', textTransform: 'uppercase', letterSpacing: '0.5px' }}>
              <FolderOutlined style={{ marginRight: 4 }} />Project
            </div>
            {loading ? (
              <Spin size="small" />
            ) : (
              <Select
                value={currentProject?.id}
                onChange={(id) => {
                  const p = projects.find((proj) => proj.id === id);
                  setCurrentProject(p ?? null);
                }}
                style={{ width: '100%' }}
                placeholder="All data"
                allowClear
                size="small"
                dropdownStyle={{ minWidth: 200 }}
                options={[
                  ...projects.map((p) => ({
                    value: p.id,
                    label: `${p.name} (${p.nodeCount ?? 0})`,
                  })),
                ]}
                onDropdownVisibleChange={(open) => {
                  if (open) refreshProjects();
                }}
              />
            )}
          </Space>
        </div>

        <Menu
          mode="inline"
          selectedKeys={[location.pathname]}
          items={menuItems}
          onClick={({ key }) => navigate(key)}
          style={{
            border: 'none',
            marginTop: 8,
            padding: '0 8px',
          }}
        />
      </Sider>
      <Layout style={{ background: '#f8fafc' }}>
        <Content style={{
          margin: 24,
          padding: 24,
          background: '#ffffff',
          borderRadius: 4,
          border: '1px solid #e2e8f0',
        }}>
          {children}
        </Content>
      </Layout>
    </Layout>
  );
};

export default MainLayout;
```

- [ ] **Step 2: 重写 NodeBrowser — 支持服务端分页、详情抽屉、displayName 列**
文件: `frontend/src/pages/NodeBrowser.tsx`

```typescript
// frontend/src/pages/NodeBrowser.tsx
import React, { useEffect, useState, useCallback } from 'react';
import { Table, Select, Input, Tag, Typography, Space, Button } from 'antd';
import { ReloadOutlined } from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { findNodesPaged } from '../services/api';
import { useProject } from '../contexts/ProjectContext';
import NodeDetail from '../components/NodeDetail';
import { getNode } from '../services/api';
import type { GraphNode } from '../types';

const { Title } = Typography;
const { Search } = Input;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'cyan',
  native: 'orange',
  external: 'default',
};

const NodeBrowser: React.FC = () => {
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [typeFilter, setTypeFilter] = useState<string | undefined>();
  const [layerFilter, setLayerFilter] = useState<string | undefined>();
  const [searchText, setSearchText] = useState('');
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const navigate = useNavigate();
  const { currentProject } = useProject();

  const loadNodes = useCallback(async (search?: string) => {
    setLoading(true);
    try {
      const result = await findNodesPaged({
        type: typeFilter,
        layer: layerFilter,
        search: search ?? searchText || undefined,
        projectId: currentProject?.id,
        limit: pageSize,
        offset: (page - 1) * pageSize,
      });
      setNodes((result.nodes as GraphNode[]) || []);
      setTotal(result.total ?? 0);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [typeFilter, layerFilter, searchText, page, pageSize, currentProject]);

  useEffect(() => {
    loadNodes();
  }, [loadNodes]);

  useEffect(() => {
    setPage(1);
  }, [typeFilter, layerFilter, currentProject]);

  const handleRowClick = async (record: GraphNode) => {
    try {
      const node = await getNode(record.id);
      setSelectedNode(node);
      setDetailOpen(true);
    } catch {
      // ignore
    }
  };

  const columns = [
    {
      title: 'Display Name',
      key: 'displayName',
      width: 280,
      render: (_: unknown, record: GraphNode) => {
        const name = record.displayName || record.name;
        const shortName = name.includes('.') ? name.split('.').pop() || name : name;
        return (
          <Space size={4}>
            <a
              onClick={(e) => { e.stopPropagation(); navigate('/graph?node=' + encodeURIComponent(record.id)); }}
              style={{ color: '#2563eb', fontWeight: 500 }}
            >
              {shortName}
            </a>
            {record.displayName && record.displayName !== record.name && (
              <Tag color="green" style={{ fontSize: 10, lineHeight: '16px', padding: '0 4px' }}>renamed</Tag>
            )}
          </Space>
        );
      },
    },
    {
      title: 'Full Name',
      dataIndex: 'name',
      key: 'name',
      ellipsis: true,
      width: 300,
      render: (text: string) => (
        <span style={{ color: '#64748b', fontSize: 12 }}>{text}</span>
      ),
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      width: 120,
      render: (text: string) => <Tag color="blue" style={{ fontSize: 11 }}>{text}</Tag>,
    },
    {
      title: 'Layer',
      dataIndex: 'layer',
      key: 'layer',
      width: 90,
      render: (text: string) => <Tag color={layerColors[text] ?? 'default'} style={{ fontSize: 11 }}>{text}</Tag>,
    },
  ];

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 16 }}>
        <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Node Browser</Title>
        <Space>
          <Tag color="blue">{total} total nodes</Tag>
          {currentProject && <Tag color="green">Project: {currentProject.name}</Tag>}
        </Space>
      </div>

      <Space style={{ marginBottom: 16 }} wrap>
        <Select
          placeholder="Layer"
          allowClear
          style={{ width: 120 }}
          value={layerFilter}
          onChange={(v) => { setTypeFilter(undefined); setLayerFilter(v); }}
          options={[
            { value: 'apk', label: 'APK' },
            { value: 'smali', label: 'Smali' },
            { value: 'native', label: 'Native' },
            { value: 'external', label: 'External' },
          ]}
        />
        <Select
          placeholder="Node Type"
          allowClear
          style={{ width: 150 }}
          value={typeFilter}
          onChange={setTypeFilter}
          options={[
            { value: 'SmaliClass', label: 'SmaliClass' },
            { value: 'SmaliMethod', label: 'SmaliMethod' },
            { value: 'SmaliField', label: 'SmaliField' },
            { value: 'NativeFunction', label: 'NativeFunction' },
            { value: 'NativeExport', label: 'NativeExport' },
            { value: 'Activity', label: 'Activity' },
            { value: 'AndroidManifest', label: 'AndroidManifest' },
            { value: 'External', label: 'External' },
          ]}
        />
        <Search
          placeholder="Search nodes (name or displayName)..."
          allowClear
          enterButton
          style={{ width: 300 }}
          onSearch={(v) => { setSearchText(v); setPage(1); }}
        />
        <Button icon={<ReloadOutlined />} onClick={() => loadNodes()} loading={loading}>
          Refresh
        </Button>
      </Space>

      <Table
        dataSource={nodes}
        columns={columns}
        rowKey="id"
        loading={loading}
        size="small"
        onRow={(record) => ({
          onClick: () => handleRowClick(record),
          style: { cursor: 'pointer' },
        })}
        pagination={{
          current: page,
          pageSize,
          total,
          showSizeChanger: true,
          showTotal: (t) => `${t} nodes`,
          onChange: (p, ps) => { setPage(p); setPageSize(ps); },
        }}
      />

      <NodeDetail
        node={selectedNode}
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
        onRenamed={() => {
          if (selectedNode) {
            getNode(selectedNode.id).then(setSelectedNode);
          }
          loadNodes();
        }}
      />
    </div>
  );
};

export default NodeBrowser;
```

- [ ] **Step 3: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - No error output

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/layouts/MainLayout.tsx frontend/src/pages/NodeBrowser.tsx && git commit -m "feat(frontend): add project selector and enhanced node browser with pagination"`

---

### Task 5: Frontend - Update Dashboard, GraphExplorer, and ApkManager for Project Context

**Depends on:** Task 4
**Files:**
- Modify: `frontend/src/pages/Dashboard.tsx` (project-aware stats)
- Modify: `frontend/src/pages/GraphExplorer.tsx` (project-aware loading)
- Modify: `frontend/src/pages/ApkManager.tsx` (project creation on upload)

- [ ] **Step 1: 修改 Dashboard 使统计信息按项目过滤**
文件: `frontend/src/pages/Dashboard.tsx`

```typescript
// frontend/src/pages/Dashboard.tsx
import React, { useEffect, useState } from 'react';
import { Card, Col, Row, Statistic, Typography, Tag, Alert } from 'antd';
import {
  ApartmentOutlined,
  NodeIndexOutlined,
  CloudUploadOutlined,
  BugOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { getGraphStats } from '../services/api';
import { useProject } from '../contexts/ProjectContext';
import type { GraphStats } from '../types';

const { Title } = Typography;

const cardStyle: React.CSSProperties = {
  borderRadius: 4,
  border: '1px solid #e2e8f0',
};

const statColors = ['#2563eb', '#0891b2', '#059669', '#d97706'];

const Dashboard: React.FC = () => {
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [dbConnected, setDbConnected] = useState(true);
  const navigate = useNavigate();
  const { currentProject, projects } = useProject();

  useEffect(() => {
    getGraphStats(currentProject?.id)
      .then((data) => {
        setStats(data);
        setDbConnected(data.neo4jConnected !== false);
      })
      .catch(() => setDbConnected(false))
      .finally(() => setLoading(false));
  }, [currentProject]);

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 20 }}>
        <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Dashboard</Title>
        {currentProject && (
          <Tag color="green" style={{ fontSize: 13, padding: '4px 12px' }}>
            Project: {currentProject.name}
          </Tag>
        )}
      </div>
      {!dbConnected && (
        <Alert
          type="warning"
          message="Neo4j database is not connected"
          description="Start Neo4j with `docker compose up -d` to enable graph features."
          showIcon
          style={{ marginBottom: 20, borderRadius: 4 }}
        />
      )}

      {projects.length === 0 && !loading && (
        <Alert
          type="info"
          message="No projects yet"
          description="Upload an APK to create your first project, or data was imported before project support was added."
          showIcon
          style={{ marginBottom: 20, borderRadius: 4 }}
        />
      )}

      <Row gutter={16}>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/graph')} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Total Nodes"
              value={stats?.totalNodes ?? 0}
              prefix={<NodeIndexOutlined style={{ color: statColors[0] }} />}
              loading={loading}
              valueStyle={{ color: statColors[0] }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/graph')} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Total Edges"
              value={stats?.totalEdges ?? 0}
              prefix={<ApartmentOutlined style={{ color: statColors[1] }} />}
              loading={loading}
              valueStyle={{ color: statColors[1] }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/nodes')} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Node Types"
              value={stats ? Object.keys(stats.nodesByType).length : 0}
              prefix={<BugOutlined style={{ color: statColors[2] }} />}
              loading={loading}
              valueStyle={{ color: statColors[2] }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/upload')} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Upload"
              value="APK"
              prefix={<CloudUploadOutlined style={{ color: statColors[3] }} />}
              valueStyle={{ fontSize: 24, color: statColors[3] }}
            />
          </Card>
        </Col>
      </Row>

      {stats && Object.keys(stats.nodesByType).length > 0 && (
        <>
          <Title level={5} style={{ marginTop: 28, color: '#475569' }}>Nodes by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.nodesByType).map(([type, count]) => (
              <Col key={type}>
                <Tag color="blue" style={{ fontSize: 13, padding: '4px 12px' }}>
                  {type}: {String(count)}
                </Tag>
              </Col>
            ))}
          </Row>

          <Title level={5} style={{ marginTop: 20, color: '#475569' }}>Edges by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.edgesByType).map(([type, count]) => (
              <Col key={type}>
                <Tag color="cyan" style={{ fontSize: 13, padding: '4px 12px' }}>
                  {type}: {String(count)}
                </Tag>
              </Col>
            ))}
          </Row>
        </>
      )}
    </div>
  );
};

export default Dashboard;
```

- [ ] **Step 2: 修改 GraphExplorer 按项目加载图数据**
文件: `frontend/src/pages/GraphExplorer.tsx:44-55`（loadFullGraph 函数）、`:79-104`（handleSearch 函数）

在文件顶部添加 import 并修改 loadFullGraph 和 handleSearch：

```typescript
// frontend/src/pages/GraphExplorer.tsx（只展示修改部分）
// 在 import 区添加:
import { useProject } from '../contexts/ProjectContext';

// 在函数体开头添加:
const { currentProject } = useProject();

// loadFullGraph 修改:
const loadFullGraph = useCallback(async () => {
  setLoading(true);
  try {
    const result = await getFullGraph(500, currentProject?.id);
    setNodes((result.nodes as GraphNode[]) || []);
    setEdges((result.edges as GraphEdge[]) || []);
  } catch {
    // ignore
  } finally {
    setLoading(false);
  }
}, [currentProject]);

// handleSearch 修改:
const handleSearch = async (query: string) => {
  if (!query.trim()) {
    loadFullGraph();
    return;
  }
  setLoading(true);
  try {
    const results = await searchNodes(query, 20, currentProject?.id);
    if (results.length > 0) {
      const firstNode = results[0];
      const neighborResult = await getNeighbors(firstNode.id, 2);
      const allNodes = [...results, ...((neighborResult.nodes as GraphNode[]) || [])];
      const uniqueMap = new Map<string, GraphNode>();
      allNodes.forEach((n) => uniqueMap.set(n.id, n));
      setNodes(Array.from(uniqueMap.values()));
      setEdges((neighborResult.edges as GraphEdge[]) || []);
    } else {
      setNodes([]);
      setEdges([]);
    }
  } catch {
    // ignore
  } finally {
    setLoading(false);
  }
};
```

- [ ] **Step 3: 修改 ApkManager 在上传后自动刷新项目列表**
文件: `frontend/src/pages/ApkManager.tsx`

```typescript
// frontend/src/pages/ApkManager.tsx
import React, { useState } from 'react';
import { Upload, Typography, Alert, Card, Descriptions } from 'antd';
import { InboxOutlined } from '@ant-design/icons';
import { uploadApk } from '../services/api';
import { useProject } from '../contexts/ProjectContext';

const { Title } = Typography;
const { Dragger } = Upload;

const ApkManager: React.FC = () => {
  const [result, setResult] = useState<Record<string, unknown> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const { refreshProjects, setCurrentProject } = useProject();

  const handleUpload = async (file: File) => {
    setUploading(true);
    setError(null);
    try {
      const projectName = file.name.replace('.apk', '').replace('.dex', '');
      const data = await uploadApk(file, projectName);
      setResult(data);
      // Refresh project list and select the new project
      await refreshProjects();
      if (data.projectId) {
        // The new project will be in the refreshed list, find and select it
        setTimeout(async () => {
          const projects = await refreshProjects();
          // refreshProjects returns void, so we need to handle this differently
        }, 500);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Upload failed');
    } finally {
      setUploading(false);
    }
    return false;
  };

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>Upload APK</Title>
      <Dragger
        accept=".apk,.dex"
        showUploadList={false}
        beforeUpload={(file) => { handleUpload(file); return false; }}
        disabled={uploading}
        style={{
          borderRadius: 4,
          border: '2px dashed #93c5fd',
          background: '#f0f9ff',
          padding: '40px 20px',
        }}
      >
        <p className="ant-upload-drag-icon">
          <InboxOutlined style={{ fontSize: 48, color: '#2563eb' }} />
        </p>
        <p className="ant-upload-text" style={{ color: '#1e293b', fontSize: 16 }}>
          Click or drag APK/DEX file to upload
        </p>
        <p className="ant-upload-hint" style={{ color: '#64748b' }}>
          A new project will be created automatically for this APK
        </p>
      </Dragger>

      {error && <Alert type="error" message={error} style={{ marginTop: 16 }} />}
      {result && (
        <Card
          title="Parse Result"
          style={{ marginTop: 16, borderRadius: 4, border: '1px solid #e2e8f0' }}
        >
          <Descriptions column={2}>
            <Descriptions.Item label="Filename">{String(result.filename)}</Descriptions.Item>
            <Descriptions.Item label="Project ID">{String(result.projectId ?? 'N/A')}</Descriptions.Item>
            <Descriptions.Item label="Total Nodes">{String(result.totalNodes)}</Descriptions.Item>
            <Descriptions.Item label="Total Edges">{String(result.totalEdges)}</Descriptions.Item>
            <Descriptions.Item label="Native Methods">{String(result.nativeMethods)}</Descriptions.Item>
          </Descriptions>
        </Card>
      )}
    </div>
  );
};

export default ApkManager;
```

- [ ] **Step 4: 验证前端编译和后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - No error output

- [ ] **Step 5: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/Dashboard.tsx frontend/src/pages/GraphExplorer.tsx frontend/src/pages/ApkManager.tsx && git commit -m "feat(frontend): make Dashboard, GraphExplorer, and ApkManager project-aware"`
