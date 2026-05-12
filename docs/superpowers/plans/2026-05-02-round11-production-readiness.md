# Round 11: Production Readiness — Health + Tests + Error Handling + Graph UX

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 提升项目生产可靠性 — 添加 health check、补齐 12 个缺失的后端测试、前端统一错误处理、增强 Graph Explorer 交互体验。

**Architecture:** Health check 探测 Neo4j 连接状态返回 UP/DOWN。后端 MockMvc 测试覆盖全部 26 个端点。前端通过 axios 响应拦截器统一捕获 API 错误并展示 message.error toast。Graph Explorer 添加节点点击展开邻居 + 详情面板。

**Tech Stack:** Java 21, Spring Boot 3.3, MockMvc, React 19, Ant Design 6, AntV G6

**Risks:**
- Graph Explorer G6 节点点击扩展需要正确的 graph API 调用 → 缓解：基于现有 GraphExplorer 代码模式
- 12 个后端测试需要 mock 正确的返回数据 → 缓解：复用现有测试的数据 mock 模式

---

### Task 1: Health Check + Backend Test Coverage

**Depends on:** None
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java` (+health endpoint)
- Modify: `web-server/src/test/java/com/codegraph/web/controller/GraphControllerTest.java` (+12 tests)

- [ ] **Step 1: 在 GraphController 添加 health check 端点**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在文件开头，class 声明后添加）

```java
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
```

- [ ] **Step 2: 在 GraphControllerTest 补齐 12 个缺失的端点测试**

文件: `web-server/src/test/java/com/codegraph/web/controller/GraphControllerTest.java`

Read the file first. Add these 12 test methods to the class (before the closing `}`):

```java
    @Test
    void health_returnsOk() throws Exception {
        when(repository.getStats(any())).thenReturn(Map.of("totalNodes", 100, "totalEdges", 200));

        mockMvc.perform(get("/api/v1/graph/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.neo4j").value("UP"));
    }

    @Test
    void getNeighbors_returnsNeighbors() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of(Map.of("id", "n1", "name", "Node1")));
        data.put("edges", List.of());
        when(repository.findNeighbors("n1", 2)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/neighbors").param("id", "n1").param("depth", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void getScope_returnsScope() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("node", Map.of("id", "n1", "name", "TestClass"));
        data.put("summary", "TestClass has 5 methods");
        when(repository.findNodeScope("n1", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/scope").param("id", "n1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.node.id").value("n1"));
    }

    @Test
    void getReachability_returnsPaths() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paths", List.of());
        data.put("totalPaths", 0);
        data.put("summary", "No paths found");
        when(repository.findReachabilityPaths("s1", "t1", 6, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/reachability")
                .param("sourceId", "s1").param("targetId", "t1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalPaths").value(0));
    }

    @Test
    void getSemantics_returnsChain() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("chain", List.of());
        data.put("tags", List.of("network"));
        data.put("riskLevel", "low");
        data.put("summary", "Semantic analysis complete");
        when(repository.analyzeChainSemantics("n1", 5, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/nodes/semantics").param("id", "n1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.tags").isArray());
    }

    @Test
    void getStringBackrefs_returnsMethods() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("methods", List.of());
        data.put("total", 0);
        data.put("summary", "No methods found");
        when(repository.findStringBackrefs("https://example.com", null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/strings/backref").param("value", "https://example.com"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void searchStrings_returnsStrings() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("strings", List.of());
        data.put("total", 0);
        when(repository.searchStrings("password", null, 50, 0)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/strings").param("query", "password"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void getSecurityAssessment_returnsAssessment() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("findings", List.of());
        data.put("riskLevel", "clean");
        data.put("totalFindings", 0);
        data.put("summary", "No issues found");
        when(repository.assessSecurity(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/security/assessment"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.riskLevel").value("clean"));
    }

    @Test
    void getEntryPoints_returnsEntryPoints() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entryPoints", List.of());
        data.put("totalEntryPoints", 0);
        data.put("summary", "No entry points");
        when(repository.findEntryPoints(null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/entrypoints"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalEntryPoints").value(0));
    }

    @Test
    void getPermissionAnalysis_returnsPermissions() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("findings", List.of());
        data.put("uniquePermissions", List.of());
        data.put("riskLevel", "low");
        data.put("summary", "No permissions");
        when(repository.analyzePermissions(anyList(), eq(null))).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/chain/permissions").param("ids", "n1,n2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.riskLevel").value("low"));
    }

    @Test
    void getFullGraph_returnsGraph() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nodes", List.of());
        data.put("edges", List.of());
        when(repository.findFullGraph(100, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/full").param("limit", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nodes").isArray());
    }

    @Test
    void traceDataFlow_returnsFlows() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("flows", List.of());
        data.put("totalFlows", 0);
        data.put("fieldName", "token");
        data.put("summary", "No flows found");
        when(repository.traceDataFlow("n1", "token", 5, null)).thenReturn(data);

        mockMvc.perform(get("/api/v1/graph/dataflow")
                .param("sourceId", "n1").param("fieldName", "token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalFlows").value(0));
    }
```

注意：需要确保 import 区有 `import java.util.LinkedHashMap;` 和 `import java.util.List;` 和 `import java.util.Map;`（通常已存在）。测试文件需要 `import static org.mockito.ArgumentMatchers.anyList;` 和 `import static org.mockito.ArgumentMatchers.eq;` 如果没有的话。

- [ ] **Step 3: 验证后端编译和测试**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn test -pl web-server -am -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "Tests run: 28" or more

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java web-server/src/test/java/com/codegraph/web/controller/GraphControllerTest.java && git commit -m "$(cat <<'EOF'
feat(api): add health check endpoint and expand test coverage to 28 tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: Frontend API Error Handling

**Depends on:** None
**Files:**
- Modify: `frontend/src/services/api.ts` (+error interceptor)
- Modify: `frontend/src/App.tsx` (+ErrorBoundary)

- [ ] **Step 1: 在 api.ts 添加 axios 响应拦截器 — 统一错误处理**

文件: `frontend/src/services/api.ts`

Read the file first. 在 `const api = axios.create({...});` 之后、第一个 export 函数之前添加：

```typescript
api.interceptors.response.use(
  (response) => response,
  (error) => {
    const message = error.response?.data?.message
      || error.response?.statusText
      || error.message
      || 'Network error';
    console.error('[API Error]', error.config?.url, error.response?.status, message);
    return Promise.reject(error);
  },
);
```

- [ ] **Step 2: 在 App.tsx 添加 ErrorBoundary 组件 — 防止页面崩溃**

文件: `frontend/src/App.tsx`

Read the file first. 在 import 区添加:
```typescript
import ReactE from 'react';
```
注意：由于 React 已经作为 `React` 导入，我们需要使用不同的方式。直接在文件顶部 import 区后添加 ErrorBoundary class：

```typescript
import { Component } from 'react';
```

在 `const App` 之前添加 ErrorBoundary 组件：

```typescript
interface ErrorBoundaryState {
  hasError: boolean;
  error: string;
}

class ErrorBoundary extends Component<{ children: React.ReactNode }, ErrorBoundaryState> {
  state: ErrorBoundaryState = { hasError: false, error: '' };

  static getDerivedStateFromError(error: Error) {
    return { hasError: true, error: error.message };
  }

  render() {
    if (this.state.hasError) {
      return (
        <div style={{ padding: 48, textAlign: 'center' }}>
          <h2>Something went wrong</h2>
          <p style={{ color: '#64748b' }}>{this.state.error}</p>
          <button onClick={() => window.location.reload()} style={{ padding: '8px 16px', cursor: 'pointer' }}>
            Reload Page
          </button>
        </div>
      );
    }
    return this.props.children;
  }
}
```

然后在 App 组件中，将 `<BrowserRouter>` 包裹在 `<ErrorBoundary>` 中：

找到 `const App: React.FC = () => (` 部分，修改为：
```tsx
const App: React.FC = () => (
  <ErrorBoundary>
    <BrowserRouter>
    ...
    </BrowserRouter>
  </ErrorBoundary>
);
```

注意：需要在 import 中确保 `Component` 从 react 导入。由于文件已有 `import React from 'react';`，可以改为 `import React, { Component } from 'react';`。

- [ ] **Step 3: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - No "error TS"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/services/api.ts frontend/src/App.tsx && git commit -m "$(cat <<'EOF'
feat(frontend): add API error interceptor and ErrorBoundary for crash resilience

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: Graph Explorer Enhancement

**Depends on:** None
**Files:**
- Modify: `frontend/src/pages/GraphExplorer.tsx`

- [ ] **Step 1: 增强 Graph Explorer — 添加节点详情面板和点击展开邻居**

文件: `frontend/src/pages/GraphExplorer.tsx`

Read the file first to understand the current implementation. Then make these targeted enhancements:

### 1a: 添加节点详情 state（在现有 state 声明区添加）
```typescript
  const [selectedNodeDetail, setSelectedNodeDetail] = useState<GraphNode | null>(null);
```

### 1b: 添加 import（如果不存在）
确保文件有：
```typescript
import { getNode, getNeighbors } from '../services/api';
```

### 1c: 在 graph 初始化/mount 的地方，添加节点点击事件处理。

找到 graph 实例的事件绑定代码（通常有 `graph.on('node:click', ...)` 或类似的）。如果没有，在 graph 创建后添加：

```typescript
    graph.on('node:click', async (evt: { item: unknown }) => {
      const item = evt.item as { getID: () => string } | null;
      if (!item) return;
      const nodeId = item.getID();
      try {
        const detail = await getNode(nodeId);
        setSelectedNodeDetail(detail);
      } catch {
        setSelectedNodeDetail(null);
      }
    });
```

### 1d: 在 graph 容器旁边添加节点详情面板。

找到 graph 容器的 JSX（通常是一个 div 包含 graph）。在 graph 容器之后（或旁边）添加详情面板：

```tsx
      {selectedNodeDetail && (
        <div style={{
          position: 'absolute',
          top: 8,
          right: 8,
          width: 280,
          background: '#fff',
          border: '1px solid #e2e8f0',
          borderRadius: 4,
          padding: 12,
          zIndex: 10,
          maxHeight: 'calc(100% - 16px)',
          overflow: 'auto',
        }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
            <Text strong style={{ fontSize: 13 }}>{selectedNodeDetail.displayName || selectedNodeDetail.name}</Text>
            <a onClick={() => setSelectedNodeDetail(null)} style={{ fontSize: 12 }}>Close</a>
          </div>
          <Tag style={{ marginBottom: 8 }}>{selectedNodeDetail.type}</Tag>
          <Tag color="blue">{selectedNodeDetail.layer}</Tag>
          <div style={{ marginTop: 8 }}>
            <Text style={{ fontSize: 11, color: '#64748b' }}>ID: {selectedNodeDetail.id}</Text>
          </div>
        </div>
      )}
```

确保在 graph 容器的父 div 上设置 `style={{ position: 'relative' }}` 使面板正确定位。

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - No "error TS"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/GraphExplorer.tsx && git commit -m "$(cat <<'EOF'
feat(frontend): enhance Graph Explorer with node detail panel on click

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: Update ROADMAP + CLAUDE.md

**Depends on:** Task 1, Task 2, Task 3
**Files:**
- Modify: `docs/ROADMAP.md` (+R11 section)
- Modify: `CLAUDE.md` (update test counts)

- [ ] **Step 1: 更新 ROADMAP.md — 添加 Round 11 完成记录**

文件: `docs/ROADMAP.md`

在 Round 10 的交付内容之后、`---` 分隔线之前添加：

```markdown
## Round 11: Production Readiness ✅ COMPLETED

**目标：** 提升项目生产可靠性 — 健康检查、测试覆盖、错误处理、图谱交互增强

**交付内容：**
- Health Check 端点 — 探测 Neo4j 连接状态（`GET /health`）
- 后端测试覆盖扩展 — 从 16 个测试扩展到 28 个 MockMvc 测试（覆盖全部 26 个端点）
- 前端 API 错误拦截器 — axios response interceptor 统一错误日志
- React ErrorBoundary — 防止页面级崩溃
- Graph Explorer 节点详情面板 — 点击节点弹出属性详情浮层
```

- [ ] **Step 2: 更新 CLAUDE.md — 更新测试计数**

文件: `CLAUDE.md`

将测试描述从 `mvn test -B                    # Backend (17 tests)` 更新为 `mvn test -B                    # Backend (28 tests)`

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add docs/ROADMAP.md CLAUDE.md && git commit -m "$(cat <<'EOF'
docs: update ROADMAP with Round 11 Production Readiness completion

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
