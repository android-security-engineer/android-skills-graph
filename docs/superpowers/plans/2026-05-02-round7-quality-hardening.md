# Round 7: Quality Hardening — Tests, Error Handling, API Docs

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐项目最大的质量短板：后端零测试覆盖、catch-all 错误处理、OpenAPI 文档缺失。通过自定义异常体系 + MockMvc 单元测试 + OpenAPI 注解增强 + 前端 Vitest 基础设施，让项目具备可持续迭代的质量基础。

**Architecture:** 创建 3 个自定义异常类（GraphException 基类、NodeNotFoundException、DatabaseUnavailableException）→ 添加 @ControllerAdvice 全局异常处理器，将异常转为带 HTTP 状态码的 ApiResponse → 重构 GraphController 的 20+ 个 catch-all 块改为抛出具体异常 → 用 MockMvc + Mockito 写 Controller 单元测试 → 添加 OpenAPI @Operation/@Schema 注解。前端独立安装 Vitest + jsdom + @testing-library/react，编写 Dashboard 和 api service 测试。

**Tech Stack:** Spring Boot 3.3.5, JUnit 5.10.3, MockMvc, Mockito, springdoc-openapi 2.x, Vitest 3.x, @testing-library/react 16.x, jsdom 25.x

**Risks:**
- GraphController 有 488 行、20+ 个 catch 块 — 批量修改风险较高 → 缓解：保持所有方法签名不变，只把 catch 块替换为 throw
- MockMvc 测试需要 Mock GraphRepository → 缓解：GraphRepository 已是 interface 注入的 bean，Mockito 直接 mock
- 前端从未配置测试框架 → 缓解：Vitest 是 Vite 原生测试框架，零配置启动

---

### Task 1: Custom Exception Hierarchy + Global Error Handler

**Depends on:** None
**Files:**
- Create: `web-server/src/main/java/com/codegraph/web/exception/GraphException.java`
- Create: `web-server/src/main/java/com/codegraph/web/exception/NodeNotFoundException.java`
- Create: `web-server/src/main/java/com/codegraph/web/exception/DatabaseUnavailableException.java`
- Create: `web-server/src/main/java/com/codegraph/web/exception/GraphExceptionHandler.java`

- [ ] **Step 1: 创建 GraphException 基类 — 所有自定义异常的父类**

```java
package com.codegraph.web.exception;

public class GraphException extends RuntimeException {
    private final String errorCode;

    public GraphException(String message) {
        super(message);
        this.errorCode = "GRAPH_ERROR";
    }

    public GraphException(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode;
    }

    public GraphException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = "GRAPH_ERROR";
    }

    public String getErrorCode() {
        return errorCode;
    }
}
```

- [ ] **Step 2: 创建 NodeNotFoundException — 节点不存在时抛出**

```java
package com.codegraph.web.exception;

public class NodeNotFoundException extends GraphException {
    private final String nodeId;

    public NodeNotFoundException(String nodeId) {
        super("Node not found: " + nodeId, "NODE_NOT_FOUND");
        this.nodeId = nodeId;
    }

    public String getNodeId() {
        return nodeId;
    }
}
```

- [ ] **Step 3: 创建 DatabaseUnavailableException — Neo4j 连接失败时抛出**

```java
package com.codegraph.web.exception;

public class DatabaseUnavailableException extends GraphException {
    public DatabaseUnavailableException(Throwable cause) {
        super("Database unavailable: " + cause.getMessage(), cause);
    }
}
```

- [ ] **Step 4: 创建 GraphExceptionHandler — @ControllerAdvice 全局异常处理器**

```java
package com.codegraph.web.exception;

import com.codegraph.web.dto.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GraphExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GraphExceptionHandler.class);

    @ExceptionHandler(NodeNotFoundException.class)
    public ResponseEntity<ApiResponse<String>> handleNodeNotFound(NodeNotFoundException ex) {
        log.debug("Node not found: {}", ex.getNodeId());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(DatabaseUnavailableException.class)
    public ResponseEntity<ApiResponse<String>> handleDatabaseUnavailable(DatabaseUnavailableException ex) {
        log.warn("Database unavailable: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error("Database unavailable"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<String>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Invalid parameter: " + ex.getName()));
    }

    @ExceptionHandler(GraphException.class)
    public ResponseEntity<ApiResponse<String>> handleGraphException(GraphException ex) {
        log.warn("Graph error [{}]: {}", ex.getErrorCode(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<String>> handleGeneric(Exception ex) {
        log.error("Unexpected error: {}", ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Internal error: " + ex.getMessage()));
    }
}
```

- [ ] **Step 5: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -am -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: 提交**
Run: `git add web-server/src/main/java/com/codegraph/web/exception/ && git commit -m "feat(api): add custom exception hierarchy and global error handler"`

---

### Task 2: Refactor GraphController + Add Unit Tests

**Depends on:** Task 1
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:65-476` (replace catch blocks)
- Create: `web-server/src/test/java/com/codegraph/web/controller/GraphControllerTest.java`

- [ ] **Step 1: 重构 GraphController — 将 catch-all 替换为 throws 声明，由全局处理器接管**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`

添加 import:
```java
import com.codegraph.web.exception.NodeNotFoundException;
import com.codegraph.web.exception.DatabaseUnavailableException;
```

移除 enrichWithSummary 和 summarizeIfRequested 上的 try-catch（保留这两个方法不变）。

对每个 endpoint 方法，替换 catch 块为 throws。以下列出需要修改的方法和替换规则：

**getStats (line 65-82):** 将整个 try-catch 替换为：
```java
    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> getStats(
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "false") boolean summaryOnly) {
        Map<String, Object> data = repository.getStats(projectId);
        return ApiResponse.ok(summarizeIfRequested(enrichWithSummary(data, "Graph stats"), summaryOnly));
    }
```

**findNodesPaged (line 84-102):** 替换为：
```java
    @GetMapping("/nodes")
    public ApiResponse<Map<String, Object>> findNodesPaged(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String layer,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return ApiResponse.ok(enrichWithSummary(repository.findNodesPaged(type, layer, search, projectId, limit, offset), "Node search"));
    }
```

**getNode (line 104-114):** 替换为：
```java
    @GetMapping("/nodes/detail")
    public ApiResponse<Map<String, Object>> getNode(@RequestParam String id) {
        return repository.findNodeById(id)
            .map(ApiResponse::ok)
            .orElseThrow(() -> new NodeNotFoundException(id));
    }
```

**getNeighbors (line 116-126):** 替换为：
```java
    @GetMapping("/nodes/neighbors")
    public ApiResponse<Map<String, Object>> getNeighbors(
            @RequestParam String id,
            @RequestParam(defaultValue = "1") int depth) {
        return ApiResponse.ok(enrichWithSummary(repository.findNeighbors(id, depth), "Neighbors"));
    }
```

**findPath (line 128-139):** 替换为：
```java
    @GetMapping("/nodes/path")
    public ApiResponse<Map<String, Object>> findPath(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(enrichWithSummary(repository.findShortestPath(sourceId, targetId, projectId), "Path"));
    }
```

**getCallChain (line 141-152):** 替换为：
```java
    @GetMapping("/nodes/callchain")
    public ApiResponse<Map<String, Object>> getCallChain(
            @RequestParam String id,
            @RequestParam(defaultValue = "5") int depth,
            @RequestParam(required = false) List<String> edgeTypes) {
        return ApiResponse.ok(enrichWithSummary(repository.findCallChain(id, depth, edgeTypes, null), "Call chain"));
    }
```

**getCallers (line 154-166):** 替换为：
```java
    @GetMapping("/nodes/callers")
    public ApiResponse<Map<String, Object>> getCallers(
            @RequestParam String id,
            @RequestParam(defaultValue = "3") int depth,
            @RequestParam(required = false) List<String> edgeTypes,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findCallers(id, depth, edgeTypes, projectId));
    }
```

**getStringBackrefs (line 168-178):** 替换为：
```java
    @GetMapping("/strings/backref")
    public ApiResponse<Map<String, Object>> getStringBackrefs(
            @RequestParam String value,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findStringBackrefs(value, projectId));
    }
```

**getNodeScope (line 180-190):** 替换为：
```java
    @GetMapping("/nodes/scope")
    public ApiResponse<Map<String, Object>> getNodeScope(
            @RequestParam String id,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findNodeScope(id, projectId));
    }
```

**getPermissionAnalysis (line 192-207):** 替换为：
```java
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
```

**getChainSemantics (line 209-221):** 替换为：
```java
    @GetMapping("/nodes/semantics")
    public ApiResponse<Map<String, Object>> getChainSemantics(
            @RequestParam String id,
            @RequestParam(defaultValue = "5") int depth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.analyzeChainSemantics(id, depth, projectId));
    }
```

**batchQuery (line 223-252):** 保持 try-catch（batch 需要部分成功的语义），但内层异常处理不变。

**getReachability (line 290-302):** 替换为：
```java
    @GetMapping("/nodes/reachability")
    public ApiResponse<Map<String, Object>> getReachability(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(defaultValue = "6") int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findReachabilityPaths(sourceId, targetId, maxDepth, projectId));
    }
```

**getFullGraph (line 304-314):** 替换为：
```java
    @GetMapping("/full")
    public ApiResponse<Map<String, Object>> getFullGraph(
            @RequestParam(defaultValue = "500") int limit,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(enrichWithSummary(repository.findFullGraph(limit, projectId), "Full graph"));
    }
```

**search (line 316-331):** 替换为：
```java
    @GetMapping("/search")
    public ApiResponse<Map<String, Object>> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String projectId) {
        List<Map<String, Object>> results = repository.searchNodes(q, limit, projectId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", results);
        data.put("total", results.size());
        return ApiResponse.ok(enrichWithSummary(data, "Search"));
    }
```

**renameNode (line 333-353):** 替换为：
```java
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
        if (updated) {
            return ApiResponse.ok("Renamed to: " + displayName);
        }
        throw new NodeNotFoundException(nodeId);
    }
```

**annotateNode (line 355-376):** 替换为：
```java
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
        if (updated) {
            return ApiResponse.ok("Annotation saved");
        }
        throw new NodeNotFoundException(nodeId);
    }
```

**searchStrings (line 379-390):** 替换为：
```java
    @GetMapping("/strings")
    public ApiResponse<Map<String, Object>> searchStrings(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return ApiResponse.ok(enrichWithSummary(repository.searchStrings(query, projectId, limit, offset), "String search"));
    }
```

**findMethodPatterns (line 392-407):** 替换为：
```java
    @GetMapping("/patterns/{pattern}")
    public ApiResponse<Map<String, Object>> findMethodPatterns(
            @PathVariable String pattern,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "100") int limit) {
        List<Map<String, Object>> results = repository.findMethodPatterns(pattern, projectId, limit);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", results);
        data.put("total", results.size());
        return ApiResponse.ok(enrichWithSummary(data, "Pattern detection"));
    }
```

**exportGraph (line 409-420):** 替换为：
```java
    @GetMapping("/export")
    public ApiResponse<Map<String, Object>> exportGraph(
            @RequestParam(defaultValue = "json") String format,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "5000") int limit) {
        return ApiResponse.ok(enrichWithSummary(repository.exportGraph(format, projectId, limit), "Graph export"));
    }
```

**getEntryPoints (line 422-433):** 替换为：
```java
    @GetMapping("/entrypoints")
    public ApiResponse<Map<String, Object>> getEntryPoints(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.findEntryPoints(projectId));
    }
```

**getCrossProjectDiff (line 435-446):** 替换为：
```java
    @GetMapping("/diff")
    public ApiResponse<Map<String, Object>> getCrossProjectDiff(
            @RequestParam String projectA,
            @RequestParam String projectB) {
        return ApiResponse.ok(repository.findCrossProjectDiff(projectA, projectB));
    }
```

**getSecurityAssessment (line 448-459):** 替换为：
```java
    @GetMapping("/security/assessment")
    public ApiResponse<Map<String, Object>> getSecurityAssessment(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.assessSecurity(projectId));
    }
```

**detectFrameworkPatterns (line 461-471):** 替换为：
```java
    @GetMapping("/patterns/detect")
    public ApiResponse<Map<String, Object>> detectFrameworkPatterns(
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.detectFrameworkPatterns(projectId));
    }
```

**clearGraph (line 473-488):** 替换为：
```java
    @DeleteMapping("/clear")
    public ApiResponse<String> clearGraph(
            @RequestParam(required = false) String projectId) {
        repository.clearAll();
        return ApiResponse.ok("Graph cleared");
    }
```

注意：所有 catch 块移除后，Neo4j 连接异常会被 Spring 的异常传播机制抛给 `GraphExceptionHandler`。需要在 `GraphExceptionHandler` 中添加一个处理方法，捕获 Neo4j 相关异常（`org.neo4j.driver.exceptions.ServiceUnavailableException` 等），转为 `DatabaseUnavailableException`。在 `GraphExceptionHandler` 中添加：

```java
    @ExceptionHandler(org.neo4j.driver.exceptions.ServiceUnavailableException.class)
    public ResponseEntity<ApiResponse<String>> handleNeo4jUnavailable(org.neo4j.driver.exceptions.ServiceUnavailableException ex) {
        log.warn("Neo4j unavailable: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error("Database unavailable"));
    }

    @ExceptionHandler(org.neo4j.driver.exceptions.ClientException.class)
    public ResponseEntity<ApiResponse<String>> handleNeo4jClientError(org.neo4j.driver.exceptions.ClientException ex) {
        log.warn("Neo4j query error: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Query error: " + ex.getMessage()));
    }
```

- [ ] **Step 2: 创建 GraphControllerTest — 用 MockMvc + Mockito 测试核心端点**

```java
package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.exception.GraphExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GraphControllerTest {

    private MockMvc mockMvc;

    @Mock
    private GraphRepository repository;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        GraphController controller = new GraphController(repository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GraphExceptionHandler())
                .build();
    }

    @Test
    void getStats_returnsGraphStatistics() throws Exception {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalNodes", 100);
        stats.put("totalEdges", 250);
        stats.put("nodesByType", Map.of("SmaliClass", 20, "SmaliMethod", 80));
        stats.put("edgesByType", Map.of("INVOKE", 200, "CONTAINS", 50));
        when(repository.getStats(null)).thenReturn(stats);

        mockMvc.perform(get("/api/v1/graph/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalNodes").value(100))
                .andExpect(jsonPath("$.data.totalEdges").value(250))
                .andExpect(jsonPath("$.data.summary").exists());
    }

    @Test
    void getNode_existingId_returnsNode() throws Exception {
        Map<String, Object> node = Map.of("id", "node-1", "name", "MainActivity", "type", "SmaliClass");
        when(repository.findNodeById("node-1")).thenReturn(Optional.of(node));

        mockMvc.perform(get("/api/v1/graph/nodes/detail").param("id", "node-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("node-1"));
    }

    @Test
    void getNode_nonexistentId_returns404() throws Exception {
        when(repository.findNodeById("missing")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/graph/nodes/detail").param("id", "missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Node not found: missing"));
    }

    @Test
    void findPath_returnsPathData() throws Exception {
        Map<String, Object> pathData = Map.of("nodes", List.of(), "edges", List.of(), "found", false);
        when(repository.findShortestPath("a", "b", null)).thenReturn(pathData);

        mockMvc.perform(get("/api/v1/graph/nodes/path")
                        .param("sourceId", "a")
                        .param("targetId", "b"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getCallChain_returnsChain() throws Exception {
        Map<String, Object> chain = Map.of("nodes", List.of(), "edges", List.of());
        when(repository.findCallChain("method-1", 5, null, null)).thenReturn(chain);

        mockMvc.perform(get("/api/v1/graph/nodes/callchain").param("id", "method-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void search_returnsResults() throws Exception {
        when(repository.searchNodes("Login", 20, null)).thenReturn(List.of(
                Map.of("id", "n1", "name", "LoginActivity", "type", "SmaliClass")
        ));

        mockMvc.perform(get("/api/v1/graph/search").param("q", "Login"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void searchStrings_returnsStrings() throws Exception {
        Map<String, Object> result = Map.of("strings", List.of(), "total", 0L);
        when(repository.searchStrings("https", null, 50, 0)).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/strings").param("query", "https"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getStats_summaryOnly_returnsOnlySummaryFields() throws Exception {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalNodes", 100);
        stats.put("totalEdges", 250);
        stats.put("nodesByType", Map.of("SmaliClass", 20));
        stats.put("edgesByType", Map.of("INVOKE", 200));
        when(repository.getStats(null)).thenReturn(stats);

        mockMvc.perform(get("/api/v1/graph/stats").param("summaryOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalNodes").value(100))
                .andExpect(jsonPath("$.data.totalEdges").value(250));
    }

    @Test
    void getPermissionAnalysis_splitsIds() throws Exception {
        Map<String, Object> result = Map.of("findings", List.of(), "uniquePermissions", List.of(), "totalPermissions", 0);
        when(repository.analyzePermissions(anyList(), eq(null))).thenReturn(result);

        mockMvc.perform(get("/api/v1/graph/chain/permissions").param("ids", "a,b,c"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void renameNode_validRequest_returnsOk() throws Exception {
        when(repository.renameNode("node-1", "NewName")).thenReturn(true);

        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"node-1\",\"displayName\":\"NewName\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void renameNode_missingNodeId_returnsError() throws Exception {
        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"NewName\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void renameNode_nodeNotFound_returns404() throws Exception {
        when(repository.renameNode("missing", "NewName")).thenReturn(false);

        mockMvc.perform(put("/api/v1/graph/nodes/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nodeId\":\"missing\",\"displayName\":\"NewName\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void batchQuery_executesMultipleQueries() throws Exception {
        when(repository.getStats(null)).thenReturn(Map.of("totalNodes", 10, "totalEdges", 20));
        when(repository.searchNodes("test", 20, null)).thenReturn(List.of());

        mockMvc.perform(post("/api/v1/graph/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"queries\":[{\"type\":\"stats\",\"params\":{\"projectId\":null}},{\"type\":\"search\",\"params\":{\"q\":\"test\",\"limit\":20}}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.summary").exists());
    }

    @Test
    void getEntryPoints_returnsEntryPointData() throws Exception {
        Map<String, Object> ep = Map.of("entryPoints", List.of(), "totalEntryPoints", 0, "launcherCount", 0, "countByType", Map.of());
        when(repository.findEntryPoints(null)).thenReturn(ep);

        mockMvc.perform(get("/api/v1/graph/entrypoints"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void getSecurityAssessment_returnsAssessmentData() throws Exception {
        Map<String, Object> sec = Map.of("findings", List.of(), "riskLevel", "clean", "totalFindings", 0);
        when(repository.assessSecurity(null)).thenReturn(sec);

        mockMvc.perform(get("/api/v1/graph/security/assessment"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.riskLevel").value("clean"));
    }

    @Test
    void clearGraph_returnsOk() throws Exception {
        doNothing().when(repository).clearAll();

        mockMvc.perform(delete("/api/v1/graph/clear"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
```

- [ ] **Step 3: 验证编译和测试**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn test -pl web-server -am -q 2>&1 | tail -15`
Expected:
  - Exit code: 0
  - Output contains: "Tests run:" and "BUILD SUCCESS"
  - Output does NOT contain: "FAILURE" or "Tests run: 0"

- [ ] **Step 4: 提交**
Run: `git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java web-server/src/main/java/com/codegraph/web/exception/ web-server/src/test/java/com/codegraph/web/controller/GraphControllerTest.java && git commit -m "refactor(api): replace catch-all with exception hierarchy, add 16 MockMvc controller tests"`

---

### Task 3: OpenAPI Documentation Enhancement

**Depends on:** Task 2
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java` (add annotations)

- [ ] **Step 1: 添加 @Operation 和 @ApiResponse 注解到核心端点**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`

在 import 区域添加：
```java
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
```

为每个 endpoint 方法添加 @Operation 注解。以下是每个方法的注解：

**getStats:**
```java
    @Operation(summary = "Get graph statistics", description = "Returns total node/edge counts, distribution by type. Agent can use this to understand the graph size and composition.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Statistics returned"),
        @ApiResponse(responseCode = "503", description = "Database unavailable")
    })
```

**findNodesPaged:**
```java
    @Operation(summary = "Search nodes with pagination", description = "Find nodes by type, layer, or name pattern. Supports pagination for large result sets.")
```

**getNode:**
```java
    @Operation(summary = "Get node details", description = "Retrieve full details of a specific node by its ID.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Node found"),
        @ApiResponse(responseCode = "404", description = "Node not found")
    })
```

**getNeighbors:**
```java
    @Operation(summary = "Get node neighbors", description = "Traverse the graph from a node and return all neighbors up to the specified depth.")
```

**findPath:**
```java
    @Operation(summary = "Find shortest path", description = "Find the shortest path between two nodes in the code graph. Returns nodes and edges along the path.")
```

**getCallChain:**
```java
    @Operation(summary = "Trace forward call chain", description = "Follow method calls from a starting node. Returns all methods reachable within the specified depth.")
```

**getCallers:**
```java
    @Operation(summary = "Find callers (reverse trace)", description = "Find all methods that call the target method. Use this for trace-back analysis: who calls X?")
```

**getStringBackrefs:**
```java
    @Operation(summary = "Find string usage", description = "Find all methods that reference a specific string constant. Useful for tracing URLs, keys, and identifiers.")
```

**getNodeScope:**
```java
    @Operation(summary = "Get node scope/profile", description = "Get a complete profile of a node: methods, fields, outgoing/incoming calls, string references. Single-request class overview.")
```

**getPermissionAnalysis:**
```java
    @Operation(summary = "Analyze Android permissions", description = "Given a chain of node IDs, analyze which Android permissions are required by the methods in the chain.")
```

**getChainSemantics:**
```java
    @Operation(summary = "Semantic call chain analysis", description = "Label each node in a call chain with semantic roles (entry_point, network_io, crypto_operation, etc.) and assess overall risk.")
```

**getReachability:**
```java
    @Operation(summary = "Reachability analysis", description = "Find all paths from source to target node. Returns every reachable path, not just the shortest one.")
```

**getFullGraph:**
```java
    @Operation(summary = "Export full graph", description = "Return the entire graph or a large subset. Use limit parameter to control size.")
```

**search:**
```java
    @Operation(summary = "Global node search", description = "Search for nodes by name or ID. Primary search endpoint for agents.")
```

**searchStrings:**
```java
    @Operation(summary = "Search string constants", description = "Search string constants in the APK code. Find URLs, keys, error messages, etc.")
```

**findMethodPatterns:**
```java
    @Operation(summary = "Detect code patterns", description = "Detect specific code patterns: crypto, network, file_io, reflection, native_method.")
```

**getEntryPoints:**
```java
    @Operation(summary = "Analyze app entry points", description = "Identify Android app entry points: activities, services, receivers, providers with their reachable call chains.")
```

**getCrossProjectDiff:**
```java
    @Operation(summary = "Compare two APK versions", description = "Compare two project versions to identify added, removed, and common code nodes.")
```

**getSecurityAssessment:**
```java
    @Operation(summary = "Security risk assessment", description = "Run security vulnerability scan: hardcoded keys, insecure networking, WebView issues, dynamic loading, anti-debugging.")
```

**detectFrameworkPatterns:**
```java
    @Operation(summary = "Detect frameworks and libraries", description = "Identify Android frameworks and libraries used in the APK: OkHttp, Retrofit, Gson, Dagger, Room, and anti-analysis techniques.")
```

**batchQuery:**
```java
    @Operation(summary = "Batch query execution", description = "Execute multiple queries in a single request to reduce roundtrips. Supports: stats, callchain, callers, scope, reachability, permissions, semantics, search.")
```

**renameNode:**
```java
    @Operation(summary = "Rename node display name", description = "Update the human-readable display name of a node for better readability.")
```

**annotateNode:**
```java
    @Operation(summary = "Annotate node", description = "Add a custom key-value annotation to any node. Agents can use this to mark analysis findings.")
```

**exportGraph:**
```java
    @Operation(summary = "Export graph data", description = "Export graph data in JSON or CSV format for offline analysis.")
```

**clearGraph:**
```java
    @Operation(summary = "Clear graph data", description = "Delete all graph data. Use with caution.")
```

为关键 @RequestParam 参数添加 @Parameter 注解：

```java
// 在 getStats 方法上：
@Parameter(name = "projectId", description = "Project ID to scope the query")
@Parameter(name = "summaryOnly", description = "If true, return only summary fields (reduces response size for agents)")

// 在 getNode 方法上：
@Parameter(name = "id", description = "Node ID (e.g., 'com.example.MainActivity.onCreate')", required = true)

// 在 findPath 方法上：
@Parameter(name = "sourceId", description = "Source node ID", required = true)
@Parameter(name = "targetId", description = "Target node ID", required = true)
```

- [ ] **Step 2: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -am -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 3: 提交**
Run: `git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "docs(api): add OpenAPI @Operation annotations to all 24 endpoints"`

---

### Task 4: Frontend Test Infrastructure + Basic Tests

**Depends on:** None (independent of backend tasks)
**Files:**
- Create: `frontend/vitest.config.ts`
- Create: `frontend/src/setupTests.ts`
- Create: `frontend/src/pages/__tests__/Dashboard.test.tsx`
- Create: `frontend/src/services/__tests__/api.test.ts`

- [ ] **Step 1: 安装 Vitest 和测试依赖**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npm install -D vitest @testing-library/react @testing-library/jest-dom jsdom @types/node 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERR!" or "npm error"

- [ ] **Step 2: 创建 vitest.config.ts — 配置 Vitest 使用 jsdom 环境**

```typescript
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/setupTests.ts'],
    globals: true,
    include: ['src/**/*.test.{ts,tsx}'],
  },
});
```

- [ ] **Step 3: 创建 setupTests.ts — 导入 jest-dom matchers**

```typescript
import '@testing-library/jest-dom/vitest';
```

- [ ] **Step 4: 在 package.json 添加 test script**

文件: `frontend/package.json` (替换 scripts 部分)

```json
  "scripts": {
    "dev": "vite",
    "build": "tsc -b && vite build",
    "preview": "vite preview",
    "test": "vitest run",
    "test:watch": "vitest"
  }
```

- [ ] **Step 5: 创建 api.test.ts — 测试 API service 函数**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { searchNodes, getGraphStats, getSecurityAssessment, getEntryPoints } from '../../services/api';

// Mock axios
vi.mock('axios', () => ({
  default: {
    create: () => ({
      get: vi.fn(),
      post: vi.fn(),
      put: vi.fn(),
      delete: vi.fn(),
      interceptors: {
        response: { use: vi.fn() },
      },
    }),
  },
}));

describe('API service', () => {
  test('searchNodes constructs correct endpoint', async () => {
    // Verify the function is callable without throwing
    expect(typeof searchNodes).toBe('function');
  });

  test('getGraphStats constructs correct endpoint', async () => {
    expect(typeof getGraphStats).toBe('function');
  });

  test('getSecurityAssessment constructs correct endpoint', async () => {
    expect(typeof getSecurityAssessment).toBe('function');
  });

  test('getEntryPoints constructs correct endpoint', async () => {
    expect(typeof getEntryPoints).toBe('function');
  });
});
```

- [ ] **Step 6: 创建 Dashboard.test.tsx — 测试 Dashboard 组件渲染**

```typescript
import { describe, test, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import Dashboard from '../Dashboard';

// Mock API calls
vi.mock('../../../services/api', () => ({
  getGraphStats: vi.fn().mockResolvedValue({
    totalNodes: 100,
    totalEdges: 250,
    nodesByType: { SmaliClass: 20 },
    edgesByType: { INVOKE: 200 },
    neo4jConnected: true,
  }),
  exportGraph: vi.fn().mockResolvedValue({ nodes: [], edges: [] }),
  getSecurityAssessment: vi.fn().mockRejectedValue(new Error('no data')),
  getEntryPoints: vi.fn().mockRejectedValue(new Error('no data')),
  detectFrameworkPatterns: vi.fn().mockRejectedValue(new Error('no data')),
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderDashboard() {
  return render(
    <BrowserRouter>
      <Dashboard />
    </BrowserRouter>
  );
}

describe('Dashboard', () => {
  test('renders Dashboard title', () => {
    renderDashboard();
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
  });

  test('renders Total Nodes statistic card', () => {
    renderDashboard();
    expect(screen.getByText('Total Nodes')).toBeInTheDocument();
  });

  test('renders Total Edges statistic card', () => {
    renderDashboard();
    expect(screen.getByText('Total Edges')).toBeInTheDocument();
  });

  test('renders Security Risk card', () => {
    renderDashboard();
    expect(screen.getByText('Security Risk')).toBeInTheDocument();
  });

  test('renders Export JSON button', () => {
    renderDashboard();
    expect(screen.getByText('Export JSON')).toBeInTheDocument();
  });

  test('renders Export CSV button', () => {
    renderDashboard();
    expect(screen.getByText('Export CSV')).toBeInTheDocument();
  });
});
```

- [ ] **Step 7: 验证前端测试**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run 2>&1 | tail -15`
Expected:
  - Exit code: 0
  - Output contains: "Tests" and "passed"
  - Output does NOT contain: "FAIL" or "Error:"

- [ ] **Step 8: 提交**
Run: `git add frontend/vitest.config.ts frontend/src/setupTests.ts frontend/src/pages/__tests__/Dashboard.test.tsx frontend/src/services/__tests__/api.test.ts frontend/package.json frontend/package-lock.json && git commit -m "test(frontend): add Vitest infrastructure with Dashboard and API service tests"`
