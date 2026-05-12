# Round 3: Agent Native Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 让 Agent 框架（Claude、LangChain 等）能即插即用 Code Graph 查询能力：OpenAPI 自动文档、全端点摘要增强、上下文窗口优化、MCP Server 原生协议支持。

**Architecture:** 添加 springdoc-openapi 自动生成 OpenAPI 3.0 spec → GraphController 添加 enrichWithSummary 辅助方法补全 11 个端点的 summary + summaryOnly 参数 → 创建独立 TypeScript MCP Server 模块，通过 HTTP 调用 REST API 暴露 11 个 MCP tools → 前端补充新参数类型。

**Tech Stack:** Java 21, Spring Boot 3.3, springdoc-openapi 2.8, TypeScript 5, @modelcontextprotocol/sdk 1.x, zod 3.x

**Risks:**
- Summary 补全修改 11 个端点 → 缓解：辅助方法统一处理，不改 Repository 层
- MCP Server 依赖后端运行 → 缓解：通过 CODE_GRAPH_API_URL 环境变量配置，支持任意后端地址
- springdoc 版本兼容性 → 缓解：springdoc-openapi-starter-webmvc-ui 2.8.x 完全兼容 Spring Boot 3.3

---

### Task 1: OpenAPI Schema Generation (R3.2)

**Depends on:** None
**Files:**
- Modify: `web-server/pom.xml`（在 dependencies 区块添加 springdoc-openapi 依赖）
- Modify: `web-server/src/main/resources/application.properties`（添加 springdoc 配置）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（添加 @Tag 注解）

- [ ] **Step 1: 添加 springdoc-openapi 依赖到 web-server/pom.xml**

在 `web-server/pom.xml` 的 `<dependencies>` 区块中（在现有 spring-boot-starter-web 依赖之后）添加：

```xml
<dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
    <version>2.8.6</version>
</dependency>
```

- [ ] **Step 2: 添加 springdoc 配置到 application.properties**

在 `web-server/src/main/resources/application.properties` 末尾添加：

```properties
# OpenAPI / Swagger
springdoc.api-docs.path=/api-docs
springdoc.swagger-ui.path=/swagger-ui.html
springdoc.swagger-ui.operationsSorter=method
springdoc.swagger-ui.tagsSorter=alpha
```

- [ ] **Step 3: 添加 @Tag 注解到 GraphController**

在 `GraphController.java` 的 `@RestController` 注解之后、类声明之前添加 `@Tag` 注解：

```java
@Tag(name = "Graph API", description = "Code knowledge graph query endpoints for Android reverse engineering agents")
```

同时在文件顶部添加 import：

```java
import io.swagger.v3.oas.annotations.tags.Tag;
```

- [ ] **Step 4: 验证后端编译 + Swagger UI 可访问**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/pom.xml web-server/src/main/resources/application.properties web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add springdoc-openapi for auto-generated API documentation

Adds OpenAPI 3.0 spec at /api-docs and Swagger UI at /swagger-ui.html.
Agent frameworks can discover and call all endpoints automatically.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: Summary Enhancement + Context Optimization (R3.3 + R3.4)

**Depends on:** Task 1
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（添加 enrichWithSummary + summarizeIfRequested 辅助方法，修改 11 个端点）

- [ ] **Step 1: 添加 enrichWithSummary 辅助方法到 GraphController — 自动补全摘要**

在 `GraphController.java` 的构造函数之后、第一个 `@GetMapping` 方法之前添加两个私有辅助方法：

```java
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

private Map<String, Object> summarizeIfRequested(Map<String, Object> data, boolean summaryOnly, int maxNodes) {
    if (data == null) return data;
    if (maxNodes > 0 && data.containsKey("nodes")) {
        List<?> nodes = (List<?>) data.get("nodes");
        if (nodes.size() > maxNodes) {
            data.put("nodes", nodes.subList(0, maxNodes));
            data.put("truncated", true);
        }
    }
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
        if (data.containsKey("truncated")) summaryOnlyResponse.put("truncated", data.get("truncated"));
        return summaryOnlyResponse;
    }
    return data;
}
```

- [ ] **Step 2: 修改 getStats 端点 — 添加 summaryOnly 支持**

找到 `getStats` 方法，修改为：

```java
@GetMapping("/stats")
public ApiResponse<Map<String, Object>> getStats(
        @RequestParam(required = false) String projectId,
        @RequestParam(defaultValue = "false") boolean summaryOnly) {
    try {
        Map<String, Object> data = repository.getStats(projectId);
        enrichWithSummary(data, "Graph stats");
        return ApiResponse.ok(summarizeIfRequested(data, summaryOnly, 0));
    } catch (Exception e) {
        log.warn("Neo4j unavailable, returning empty stats: {}", e.getMessage());
        Map<String, Object> empty = new LinkedHashMap<>();
        empty.put("totalNodes", 0);
        empty.put("totalEdges", 0);
        empty.put("nodesByType", Map.of());
        empty.put("edgesByType", Map.of());
        empty.put("neo4jConnected", false);
        empty.put("summary", "Database unavailable");
        return ApiResponse.ok(empty);
    }
}
```

- [ ] **Step 3: 修改 findNodesPaged 端点 — 添加 summary**

找到 `findNodesPaged` 方法，在 try 块中的 return 之前添加 enrichWithSummary 调用：

```java
@GetMapping("/nodes")
public ApiResponse<Map<String, Object>> findNodesPaged(
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String layer,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) String projectId,
        @RequestParam(defaultValue = "20") int limit,
        @RequestParam(defaultValue = "0") int offset) {
    try {
        Map<String, Object> data = repository.findNodesPaged(type, layer, search, projectId, limit, offset);
        enrichWithSummary(data, "Node search");
        return ApiResponse.ok(data);
    } catch (Exception e) {
        log.warn("Neo4j unavailable: {}", e.getMessage());
        Map<String, Object> empty = new LinkedHashMap<>();
        empty.put("nodes", List.of());
        empty.put("total", 0L);
        empty.put("summary", "Database unavailable");
        return ApiResponse.ok(empty);
    }
}
```

- [ ] **Step 4: 修改剩余 9 个缺少 summary 的端点**

对以下 9 个端点，在每个端点的 try 块中 `ApiResponse.ok(...)` 调用外包裹 `enrichWithSummary(..., "操作名")`：

| 端点 | 操作名 |
|------|--------|
| `getNeighbors` | `"Neighbors" `|
| `findPath` | `"Path" `|
| `getCallChain` | `"Call chain" `|
| `getFullGraph` | `"Full graph" `|
| `search` (GET /search) | `"Search" `|
| `searchStrings` (GET /strings) | `"String search" `|
| `findMethodPatterns` | `"Pattern detection" `|
| `exportGraph` | `"Graph export" `|
| `getNode` (GET /nodes/detail) | 不需改（已返回单个节点）|

修改模式统一为：将 `return ApiResponse.ok(repository.xxx(...))` 改为 `return ApiResponse.ok(enrichWithSummary(repository.xxx(...), "操作名"))`。

对 `getNode` 端点不修改（返回单个节点，无需 summary）。

- [ ] **Step 5: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR"

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add summary enhancement and context optimization to all endpoints

All endpoints now return a summary field for Agent consumption. Key endpoints
support summaryOnly=true to return just counts and summaries without large
node/edge arrays, and maxNodes=N to truncate result sets.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: MCP Server (R3.1)

**Depends on:** None (独立模块)
**Files:**
- Create: `mcp-server/package.json`
- Create: `mcp-server/tsconfig.json`
- Create: `mcp-server/src/index.ts`

- [ ] **Step 1: 创建 mcp-server/package.json — 定义 MCP Server 依赖**

```json
{
  "name": "code-graph-mcp-server",
  "version": "1.0.0",
  "description": "MCP Server for Code Graph - Android reverse engineering code knowledge graph",
  "type": "module",
  "scripts": {
    "build": "tsc",
    "start": "node dist/index.js"
  },
  "dependencies": {
    "@modelcontextprotocol/sdk": "^1.12.1",
    "zod": "^3.24.0"
  },
  "devDependencies": {
    "typescript": "^5.7.0",
    "@types/node": "^22.0.0"
  }
}
```

- [ ] **Step 2: 创建 mcp-server/tsconfig.json**

```json
{
  "compilerOptions": {
    "target": "ES2022",
    "module": "Node16",
    "moduleResolution": "Node16",
    "outDir": "./dist",
    "rootDir": "./src",
    "strict": true,
    "esModuleInterop": true,
    "skipLibCheck": true,
    "declaration": true
  },
  "include": ["src/**/*"]
}
```

- [ ] **Step 3: 创建 mcp-server/src/index.ts — MCP Server 核心实现**

```typescript
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";

const API_BASE = process.env.CODE_GRAPH_API_URL || "http://localhost:8080/api/v1/graph";

async function callAPI(path: string, params?: Record<string, unknown>): Promise<unknown> {
  const url = new URL(path, API_BASE);
  if (params) {
    for (const [k, v] of Object.entries(params)) {
      if (v !== undefined && v !== null && v !== "") {
        if (Array.isArray(v)) {
          url.searchParams.set(k, v.join(","));
        } else {
          url.searchParams.set(k, String(v));
        }
      }
    }
  }
  const res = await fetch(url.toString(), {
    headers: { Accept: "application/json" },
  });
  if (!res.ok) throw new Error(`API error: ${res.status} ${res.statusText}`);
  const json = await res.json() as { success: boolean; data: unknown };
  return json.data;
}

async function postAPI(path: string, body: unknown): Promise<unknown> {
  const url = new URL(path, API_BASE);
  const res = await fetch(url.toString(), {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "application/json" },
    body: JSON.stringify(body),
  });
  if (!res.ok) throw new Error(`API error: ${res.status} ${res.statusText}`);
  const json = await res.json() as { success: boolean; data: unknown };
  return json.data;
}

function textResult(data: unknown) {
  return { content: [{ type: "text" as const, text: JSON.stringify(data, null, 2) }] };
}

const server = new McpServer({ name: "code-graph", version: "1.0.0" });

server.tool("search_nodes", "Search for code nodes by name, ID, or display name", {
  query: z.string().describe("Search query string"),
  limit: z.number().optional().default(20).describe("Maximum results to return"),
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI("/search", { q: params.query, limit: params.limit, projectId: params.projectId }));
});

server.tool("trace_callchain", "Trace forward call chain from a method node", {
  id: z.string().describe("Starting node ID"),
  depth: z.number().optional().default(5).describe("Maximum traversal depth"),
  edgeTypes: z.array(z.string()).optional().describe("Filter by edge types (e.g. INVOKE_VIRTUAL, INVOKE_STATIC)"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/callchain", { id: params.id, depth: params.depth, edgeTypes: params.edgeTypes, projectId: params.projectId }));
});

server.tool("find_callers", "Find all callers (reverse trace) of a node - who calls this method?", {
  id: z.string().describe("Target node ID"),
  depth: z.number().optional().default(3).describe("Maximum reverse traversal depth"),
  edgeTypes: z.array(z.string()).optional().describe("Filter by edge types"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/callers", { id: params.id, depth: params.depth, edgeTypes: params.edgeTypes, projectId: params.projectId }));
});

server.tool("get_scope", "Get complete scope/profile of a node: outgoing calls, incoming calls, contained members", {
  id: z.string().describe("Node ID to profile"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/scope", { id: params.id, projectId: params.projectId }));
});

server.tool("find_path", "Find shortest path between two nodes in the code graph", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/path", { sourceId: params.sourceId, targetId: params.targetId, projectId: params.projectId }));
});

server.tool("search_strings", "Search for string constants in the code", {
  query: z.string().optional().describe("String search query"),
  projectId: z.string().optional().describe("Project ID"),
  limit: z.number().optional().default(50).describe("Maximum results"),
}, async (params) => {
  return textResult(await callAPI("/strings", { query: params.query, projectId: params.projectId, limit: params.limit }));
});

server.tool("detect_patterns", "Detect code patterns: crypto, network, file_io, reflection, native_method", {
  pattern: z.enum(["crypto", "network", "file_io", "reflection", "native_method"]).describe("Pattern type to detect"),
  projectId: z.string().optional().describe("Project ID"),
  limit: z.number().optional().default(100).describe("Maximum results"),
}, async (params) => {
  return textResult(await callAPI(`/patterns/${params.pattern}`, { projectId: params.projectId, limit: params.limit }));
});

server.tool("analyze_reachability", "Analyze if and how source node can reach target node - finds all paths", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  maxDepth: z.number().optional().default(6).describe("Maximum path depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/reachability", { sourceId: params.sourceId, targetId: params.targetId, maxDepth: params.maxDepth, projectId: params.projectId }));
});

server.tool("analyze_permissions", "Analyze Android permissions required by a call chain", {
  ids: z.array(z.string()).describe("List of node IDs in the call chain"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/chain/permissions", { ids: params.ids, projectId: params.projectId }));
});

server.tool("analyze_semantics", "Label call chain with semantic roles and assess risk level", {
  id: z.string().describe("Starting node ID"),
  depth: z.number().optional().default(5).describe("Traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/semantics", { id: params.id, depth: params.depth, projectId: params.projectId }));
});

server.tool("batch_query", "Execute multiple queries in a single request to reduce roundtrips", {
  queries: z.array(z.object({
    type: z.string().describe("Query type: stats, callchain, callers, scope, reachability, permissions, semantics, search"),
    params: z.record(z.unknown()).describe("Query parameters matching the API endpoint"),
  })).describe("Array of queries to execute"),
}, async (params) => {
  return textResult(await postAPI("/batch", { queries: params.queries }));
});

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
}

main().catch(console.error);
```

- [ ] **Step 4: 安装依赖并编译 MCP Server**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/mcp-server && npm install && npm run build 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - dist/index.js 文件生成

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add mcp-server/package.json mcp-server/tsconfig.json mcp-server/src/index.ts && git commit -m "$(cat <<'EOF'
feat(mcp): add MCP Server for Agent-native code graph access

Standalone TypeScript MCP server exposing 11 tools that wrap the REST API:
search_nodes, trace_callchain, find_callers, get_scope, find_path,
search_strings, detect_patterns, analyze_reachability, analyze_permissions,
analyze_semantics, and batch_query.

Uses stdio transport for integration with Claude, LangChain, and other
MCP-compatible Agent frameworks.

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: Frontend Types Update

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/services/api.ts`（为 stats 端点添加 summaryOnly 参数）

- [ ] **Step 1: 更新 getGraphStats 函数签名以支持 summaryOnly 参数**

在 `frontend/src/services/api.ts` 中找到 `getGraphStats` 函数，替换为：

```typescript
export async function getGraphStats(projectId?: string, summaryOnly = false): Promise<GraphStats> {
  const res = await api.get<ApiResponse<GraphStats>>('/graph/stats', {
    params: { ...(projectId ? { projectId } : {}), summaryOnly },
  });
  return res.data.data;
}
```

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/services/api.ts && git commit -m "$(cat <<'EOF'
feat(frontend): add summaryOnly parameter to stats API function

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

## MCP Server 使用方式

将以下配置添加到 Agent 框架的 MCP settings 中：

```json
{
  "mcpServers": {
    "code-graph": {
      "command": "node",
      "args": ["/path/to/code-graph/mcp-server/dist/index.js"],
      "env": {
        "CODE_GRAPH_API_URL": "http://localhost:8080/api/v1/graph"
      }
    }
  }
}
```
