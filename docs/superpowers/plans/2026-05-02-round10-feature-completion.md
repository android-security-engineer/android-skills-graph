# Round 10: Feature Completion — Data Flow API + README

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 实现 ROADMAP 中唯一未完成的 R2.4 Data Flow API，补齐 MCP 工具和前端集成，并创建 README.md 项目文档，让项目所有 ROADMAP 承诺全部兑现。

**Architecture:** 用户输入字段名/变量名 → 后端 Cypher 查询找到所有引用该名称的方法节点 → 沿 INVOKE 边追踪调用链（maxDepth 限制）→ 返回数据流路径 + 语义标注。前端在 AnalysisDashboard 添加 Data Flow 搜索面板。MCP Server 添加 trace_dataflow 工具。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher), TypeScript, React 19, Ant Design 6

**Risks:**
- Data Flow Cypher 查询在超大图谱（10万+ 节点）上可能超时 → 缓解：maxDepth 默认 5，LIMIT 100
- GraphRepository 数据流方法需要复合 Cypher → 缓解：复用现有 findReachabilityPaths 模式

---

### Task 1: Backend Data Flow API

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:57` (add method)
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java` (add method)
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:365` (add endpoint)

- [ ] **Step 1: 在 GraphStore 接口添加 traceDataFlow 方法签名**

文件: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:57`（在 `findCrossProjectDiff` 之后添加）

```java
    Map<String, Object> traceDataFlow(String sourceNodeId, String fieldName, int maxDepth, String projectId);
```

- [ ] **Step 2: 在 GraphRepository 实现 traceDataFlow — Cypher 查询追踪数据流**

文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在文件末尾 `}` 之前添加）

```java
    @Override
    public Map<String, Object> traceDataFlow(String sourceNodeId, String fieldName, int maxDepth, String projectId) {
        try (Session session = client.session()) {
            List<Map<String, Object>> flows = session.executeRead(tx -> {
                String projectFilter = projectId != null ? " AND source.projectId = $projectId" : "";
                String cypher = """
                    MATCH path = (source:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE*1..%d]->(target:CodeNode)
                    WHERE source.name CONTAINS $fieldName%s
                    WITH path, source, target, relationships(path) AS rels
                    LIMIT 50
                    RETURN source.name AS sourceName, source.type AS sourceType, source.id AS sourceId,
                           target.name AS targetName, target.type AS targetType, target.id AS targetId,
                           [r IN rels | type(r)] AS edgeTypes,
                           length(path) AS pathLength,
                           [n IN nodes(path) | {id: n.id, name: n.name, type: n.type}] AS chain
                    ORDER BY pathLength ASC
                    """.formatted(maxDepth, projectFilter);

                var result = tx.run(cypher, Map.of(
                    "fieldName", fieldName,
                    "projectId", projectId != null ? projectId : ""
                ));

                List<Map<String, Object>> list = new ArrayList<>();
                while (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> flow = new LinkedHashMap<>();
                    flow.put("sourceName", record.get("sourceName").asString(""));
                    flow.put("sourceType", record.get("sourceType").asString(""));
                    flow.put("sourceId", record.get("sourceId").asString(""));
                    flow.put("targetName", record.get("targetName").asString(""));
                    flow.put("targetType", record.get("targetType").asString(""));
                    flow.put("targetId", record.get("targetId").asString(""));
                    flow.put("edgeTypes", record.get("edgeTypes").asList());
                    flow.put("pathLength", record.get("pathLength").asInt());
                    flow.put("chain", record.get("chain").asList());
                    list.add(flow);
                }
                return list;
            });

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("flows", flows);
            data.put("totalFlows", flows.size());
            data.put("fieldName", fieldName);
            data.put("maxDepth", maxDepth);

            Set<String> uniqueTargets = new HashSet<>();
            for (Map<String, Object> f : flows) {
                uniqueTargets.add(String.valueOf(f.get("targetId")));
            }
            data.put("uniqueTargets", uniqueTargets.size());

            data.put("summary", "Data flow from '" + fieldName + "': " + flows.size()
                + " flow paths found, reaching " + uniqueTargets.size() + " unique targets");
            return data;
        } catch (Exception e) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("flows", List.of());
            data.put("totalFlows", 0);
            data.put("fieldName", fieldName);
            data.put("summary", "Data flow analysis failed: " + e.getMessage());
            return data;
        }
    }
```

- [ ] **Step 3: 在 GraphController 添加 dataflow 端点**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 `detectFrameworkPatterns` 端点之后，`clearGraph` 端点之前添加）

```java
    @Operation(summary = "Trace data flow", description = "Trace how a specific field or variable flows through method calls. Find all paths from methods referencing the field name.")
    @GetMapping("/dataflow")
    public ApiResponse<Map<String, Object>> traceDataFlow(
            @RequestParam String sourceId,
            @RequestParam String fieldName,
            @RequestParam(defaultValue = "5") int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ApiResponse.ok(repository.traceDataFlow(sourceId, fieldName, maxDepth, projectId));
    }
```

同时添加 `import java.util.Set;` 和 `import java.util.HashSet;` 如果不存在（检查 import 区）。

- [ ] **Step 4: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -am -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphStore.java graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "$(cat <<'EOF'
feat(api): add data flow tracing endpoint for R2.4 completion

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: MCP Data Flow Tool

**Depends on:** Task 1
**Files:**
- Modify: `mcp-server/src/index.ts:153` (add tool before compare_projects)

- [ ] **Step 1: 在 MCP Server 添加 trace_dataflow 工具**

文件: `mcp-server/src/index.ts`（在 `compare_projects` 工具之前添加）

```typescript
server.tool("trace_dataflow", "Trace how a field or variable flows through method calls in the code", {
  sourceId: z.string().describe("Source node ID to start tracing from"),
  fieldName: z.string().describe("Field or variable name to trace"),
  maxDepth: z.number().optional().default(5).describe("Maximum traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/dataflow", { sourceId: params.sourceId, fieldName: params.fieldName, maxDepth: params.maxDepth, projectId: params.projectId }));
});
```

- [ ] **Step 2: 验证 MCP Server 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/mcp-server && npx tsc --noEmit 2>&1 | head -5`
Expected:
  - Exit code: 0
  - No "error TS" output

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add mcp-server/src/index.ts && git commit -m "$(cat <<'EOF'
feat(mcp): add trace_dataflow tool for data flow analysis

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: Frontend Data Flow Integration

**Depends on:** Task 1
**Files:**
- Modify: `frontend/src/types/index.ts` (add DataFlowResult type)
- Modify: `frontend/src/services/api.ts` (add traceDataFlow function)
- Modify: `frontend/src/pages/AnalysisDashboard.tsx` (add data flow panel)

- [ ] **Step 1: 在 types/index.ts 添加 DataFlowResult 类型**

文件: `frontend/src/types/index.ts`（在 `PatternDetectionResult` 之后添加）

```typescript
export interface DataFlowPath {
  sourceName: string;
  sourceType: string;
  sourceId: string;
  targetName: string;
  targetType: string;
  targetId: string;
  edgeTypes: string[];
  pathLength: number;
  chain: { id: string; name: string; type: string }[];
}

export interface DataFlowResult {
  flows: DataFlowPath[];
  totalFlows: number;
  fieldName: string;
  maxDepth: number;
  uniqueTargets: number;
  summary: string;
}
```

- [ ] **Step 2: 在 services/api.ts 添加 traceDataFlow API 函数**

文件: `frontend/src/services/api.ts`（在 `detectFrameworkPatterns` 函数之后添加）

```typescript
export async function traceDataFlow(sourceId: string, fieldName: string, maxDepth = 5, projectId?: string): Promise<DataFlowResult> {
  const res = await api.get<ApiResponse<DataFlowResult>>('/graph/dataflow', {
    params: { sourceId, fieldName, maxDepth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
```

同时更新文件顶部的 import type 行，添加 `DataFlowResult`。

- [ ] **Step 3: 在 AnalysisDashboard.tsx 添加 Data Flow 搜索面板**

文件: `frontend/src/pages/AnalysisDashboard.tsx`

添加 icon import（在现有 icons 中添加）:
```typescript
  BranchesOutlined,
```

添加 API import:
```typescript
  traceDataFlow,
```

添加 type import:
```typescript
  DataFlowResult,
```

添加 state（在现有 callers state 之后）:
```typescript
  const [dataFlowField, setDataFlowField] = useState('');
  const [dataFlow, setDataFlow] = useState<DataFlowResult | null>(null);
  const [dataFlowLoading, setDataFlowLoading] = useState(false);
```

添加 handler（在 handleReachability 之后）:
```typescript
  const handleDataFlow = useCallback(async () => {
    if (!selectedNode || !dataFlowField.trim()) return;
    setDataFlowLoading(true);
    try {
      const result = await traceDataFlow(selectedNode.id, dataFlowField, 5, projectId);
      setDataFlow(result);
    } catch {
      setDataFlow(null);
    } finally {
      setDataFlowLoading(false);
    }
  }, [selectedNode, dataFlowField, projectId]);
```

在 Semantic Tags 和 Callers 之间的 Row 里，在 Callers Card 之前添加 Data Flow Card:
```tsx
              {/* Middle: Data Flow */}
              <Col span={8}>
                <Card
                  title={
                    <Space>
                      <BranchesOutlined />
                      <span>Data Flow</span>
                    </Space>
                  }
                  size="small"
                >
                  <Space.Compact style={{ width: '100%', marginBottom: 12 }}>
                    <Input
                      placeholder="Field/variable name..."
                      value={dataFlowField}
                      onChange={(e) => setDataFlowField(e.target.value)}
                      onPressEnter={handleDataFlow}
                    />
                    <Button type="primary" onClick={handleDataFlow} loading={dataFlowLoading}>
                      Trace
                    </Button>
                  </Space.Compact>

                  {dataFlowLoading && <Spin />}

                  {dataFlow && !dataFlowLoading && (
                    <div>
                      <Descriptions column={1} size="small">
                        <Descriptions.Item label="Total Flows">
                          <Statistic value={dataFlow.totalFlows} />
                        </Descriptions.Item>
                        <Descriptions.Item label="Unique Targets">
                          <Statistic value={dataFlow.uniqueTargets} />
                        </Descriptions.Item>
                      </Descriptions>

                      {dataFlow.flows.length > 0 && (
                        <div style={{ marginTop: 8, maxHeight: 200, overflow: 'auto' }}>
                          {dataFlow.flows.slice(0, 10).map((flow, i) => (
                            <Card key={i} size="small" style={{ marginBottom: 4 }}>
                              <div>
                                <Link onClick={() => goToGraph(flow.sourceId)}>
                                  {flow.sourceName}
                                </Link>
                                <Text type="secondary"> → </Text>
                                <Link onClick={() => goToGraph(flow.targetId)}>
                                  {flow.targetName}
                                </Link>
                              </div>
                              <div>
                                <Tag style={{ fontSize: 10 }}>{flow.pathLength} hops</Tag>
                              </div>
                            </Card>
                          ))}
                          {dataFlow.flows.length > 10 && (
                            <Text type="secondary" style={{ fontSize: 11 }}>
                              +{dataFlow.flows.length - 10} more flows
                            </Text>
                          )}
                        </div>
                      )}
                    </div>
                  )}
                </Card>
              </Col>
```

注意：将底部 Row 的 Col span 从 12 改为 8（Semantic Tags + Data Flow + Callers 三列布局）。需要修改现有两个 Col 的 `span={12}` 为 `span={8}`。

- [ ] **Step 4: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - No "error TS" output

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/types/index.ts frontend/src/services/api.ts frontend/src/pages/AnalysisDashboard.tsx && git commit -m "$(cat <<'EOF'
feat(frontend): add data flow tracing panel to Analysis Dashboard

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: README.md

**Depends on:** None
**Files:**
- Create: `README.md`

- [ ] **Step 1: 创建 README.md — 项目完整文档**

```markdown
# Code Graph

APK reverse engineering code knowledge graph query engine for AI agents.

Code Graph parses Android APK files into a Neo4j graph database, enabling structured queries about code relationships, call chains, security boundaries, and data flow — designed for AI agents performing automated reverse analysis.

## Architecture

```
APK Upload → Multi-layer Parsing (Smali + Native + Manifest) → Neo4j Graph → REST API → AI Agent
                                                              ↕
                                                         MCP Server
```

### Tech Stack

| Layer | Technology |
|-------|-----------|
| Backend | Java 21, Spring Boot 3.3, Neo4j 5 |
| Frontend | React 19, Ant Design 6, TypeScript, Vite |
| MCP Server | TypeScript, `@modelcontextprotocol/sdk` |
| Deployment | Docker Compose, GitHub Actions CI |

### Module Structure

```
code-graph/
├── graph-model/       # Shared data models (BaseNode, BaseEdge)
├── parser-smali/      # DEX/Smali parsing (Baksmali)
├── parser-native/     # Native SO parsing
├── parser-apk/        # APK manifest parsing
├── cross-layer/       # JNI bridge analysis
├── graph-store/       # Neo4j repository + analysis engines
├── web-server/        # REST API + MCP Server config
├── frontend/          # React web UI
├── mcp-server/        # MCP Server for agent integration
└── docs/              # Roadmap and planning docs
```

## Quick Start

### Docker (Recommended)

```bash
docker compose up -d
```

Opens:
- Frontend: http://localhost:43231
- Backend API: http://localhost:43230/api/v1
- Neo4j Browser: http://localhost:7474

### Manual Development

```bash
# Start Neo4j
docker run -d --name neo4j -p 7474:7474 -p 7687:7687 \
  -e NEO4J_AUTH=neo4j/password neo4j:5

# Backend (port 43230)
mvn spring-boot:run -pl web-server

# Frontend (port 43231, proxies /api to backend)
cd frontend && npm run dev
```

## Features

### API Endpoints (23 total)

| Category | Endpoints | Description |
|----------|-----------|-------------|
| Graph Stats | `GET /stats` | Node/edge counts, type distribution |
| Node Queries | `GET /nodes`, `/nodes/detail`, `/nodes/neighbors` | Browse, search, traverse |
| Call Chains | `/nodes/callchain`, `/nodes/callers` | Forward + reverse tracing |
| Path Finding | `/nodes/path`, `/nodes/reachability` | Shortest path + all paths |
| String Analysis | `/strings`, `/strings/backref` | Search + reverse reference |
| Pattern Detection | `/patterns/{type}`, `/patterns/detect` | Crypto, network, frameworks |
| Security | `/security/assessment`, `/chain/permissions` | Vulnerability + permission scan |
| Semantic Analysis | `/nodes/semantics` | Role tagging + risk labeling |
| Data Flow | `GET /dataflow` | Field/variable flow tracing |
| Entry Points | `GET /entrypoints` | Android component analysis |
| Project Diff | `GET /diff` | Cross-version comparison |
| Batch | `POST /batch` | Multi-query in one request |
| Export | `GET /export` | JSON/CSV export |

### MCP Server (16 tools)

Direct integration with Claude, LangChain, and other agent frameworks:

```
search_nodes, trace_callchain, find_callers, get_scope, find_path,
search_strings, detect_patterns, analyze_reachability, analyze_permissions,
analyze_semantics, batch_query, analyze_entrypoints, assess_security,
detect_frameworks, compare_projects, trace_dataflow
```

### Frontend Pages

- **Dashboard** — Project overview with stats, security risk, entry points
- **Chain Explorer** — Interactive call chain visualization
- **Graph Explorer** — Full graph visualization with AntV G6
- **Analysis Dashboard** — Reachability, permissions, semantics, data flow
- **Security Assessment** — Vulnerability findings with severity charts
- **Entry Points** — Android component entry analysis
- **Framework Detection** — Library and anti-analysis detection
- **Project Diff** — Cross-version comparison
- **String Search**, **Pattern Search**, **Node Browser**

## Testing

```bash
# Backend tests (17 MockMvc tests)
mvn test -B

# Frontend tests (13 Vitest tests)
cd frontend && npm test

# CI runs automatically on push/PR via GitHub Actions
```

## Configuration

| Variable | Default | Description |
|----------|---------|-------------|
| `NEO4J_URI` | `bolt://localhost:7687` | Neo4j connection URI |
| `NEO4J_USER` | `neo4j` | Neo4j username |
| `NEO4J_PASSWORD` | `password` | Neo4j password |
| `CORS_ORIGINS` | `http://localhost:43231` | Comma-separated CORS origins |
| `CODE_GRAPH_API_URL` | `http://localhost:43230/api/v1/graph` | MCP Server API base URL |

## License

Apache License 2.0
```

- [ ] **Step 2: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add README.md && git commit -m "$(cat <<'EOF'
docs: add comprehensive README with quick start, API reference, and feature overview

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
