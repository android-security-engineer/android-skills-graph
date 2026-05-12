# Code Chain Query and Visualization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 实现代码链路查询（shortest path + call chain tracing）和链路可视化（路径高亮 + 链路序列展示），使系统能够追踪和展示方法调用链、跨层 JNI 调用链等代码关系。

**Architecture:** 用户在 GraphExplorer 中选择起点/终点节点 → 前端调用 /nodes/path API → 后端使用 Neo4j shortestPath Cypher 查询路径 → 返回路径上的节点和边序列 → 前端 GraphChart 接收 highlightNodes/highlightEdges 高亮显示路径 → 链路列表面板按序展示每一步调用。Call chain 从指定方法出发，沿 INVOKE_* 和 JNI_CALL 边追踪调用链，支持深度和边类型过滤。

**Tech Stack:** Neo4j 5 (shortestPath Cypher 函数), Java 21, Spring Boot 3, React 19, @antv/g6 v5, Ant Design 6

**Risks:**
- Neo4j shortestPath 在节点间无连接时返回空 → 缓解：前端友好提示"No path found"
- 大深度 call chain 查询可能性能差 → 缓解：限制最大深度为 10，分页展示
- G6 v5 路径高亮 API — 缓解：使用 setData + 带 highlight 标记的数据重渲染

---

### Task 1: Backend Chain Query Methods

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:281`（在 findNeighbors 后追加两个方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:80`（在 getNeighbors 后追加两个端点）

- [ ] **Step 1: 添加 findShortestPath 和 findCallChain 到 GraphRepository**
文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:281`（在 findNeighbors 方法之后追加）

```java
// 追加到 GraphRepository.java findNeighbors 方法之后

    public Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId) {
        String cypher = "MATCH (source:CodeNode {id: $sourceId}), (target:CodeNode {id: $targetId}) " +
            "MATCH path = shortestPath((source)-[*]-(target)) " +
            "RETURN [node in nodes(path) | properties(node)] AS pathNodes, " +
            "[rel in relationships(path) | {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}] AS pathEdges";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("sourceId", sourceId, "targetId", targetId));
                if (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("nodes", record.get("pathNodes").asList(v -> v.asMap()));
                    response.put("edges", record.get("pathEdges").asList(v -> v.asMap()));
                    return response;
                }
                return Map.of("nodes", List.of(), "edges", List.of());
            });
        }
    }

    public Map<String, Object> findCallChain(String startNodeId, int maxDepth, List<String> edgeTypes, String projectId) {
        String typeFilter = (edgeTypes != null && !edgeTypes.isEmpty())
            ? "ALL(r IN relationships(path) WHERE r.type IN $edgeTypes)"
            : "true";
        String cypher = "MATCH (start:CodeNode {id: $startId}) " +
            "MATCH path = (start)-[*1.." + maxDepth + "]->(neighbor:CodeNode) " +
            "WHERE " + typeFilter + " " +
            "UNWIND range(0, size(nodes(path))-1) AS i " +
            "WITH path, i, nodes(path)[i] AS node " +
            "WITH path, collect(DISTINCT properties(node)) AS pathNodes " +
            "UNWIND range(0, size(relationships(path))-1) AS j " +
            "WITH path, pathNodes, j, relationships(path)[j] AS rel " +
            "WITH path, pathNodes, collect(DISTINCT {source: startNode(rel).id, target: endNode(rel).id, type: rel.type}) AS pathEdges " +
            "RETURN collect(DISTINCT {nodes: pathNodes, edges: pathEdges}) AS chains";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("startId", startNodeId);
        if (edgeTypes != null && !edgeTypes.isEmpty()) {
            params.put("edgeTypes", edgeTypes);
        }
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> allChains = new ArrayList<>();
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
                return response;
            });
        }
    }
```

- [ ] **Step 2: 添加 /nodes/path 和 /nodes/{id}/callchain API 端点到 GraphController**
文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:80`（在 getNeighbors 方法之后追加）

```java
// 追加到 GraphController.java getNeighbors 方法之后

    @GetMapping("/nodes/path")
    public ApiResponse<Map<String, Object>> findPath(
            @RequestParam String sourceId,
            @RequestParam String targetId,
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.findShortestPath(sourceId, targetId, projectId));
        } catch (Exception e) {
            log.warn("Path query failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("nodes", List.of(), "edges", List.of()));
        }
    }

    @GetMapping("/nodes/{id}/callchain")
    public ApiResponse<Map<String, Object>> getCallChain(
            @PathVariable String id,
            @RequestParam(defaultValue = "5") int depth,
            @RequestParam(required = false) List<String> edgeTypes) {
        try {
            return ApiResponse.ok(repository.findCallChain(id, depth, edgeTypes, null));
        } catch (Exception e) {
            log.warn("Call chain query failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("nodes", List.of(), "edges", List.of()));
        }
    }
```

- [ ] **Step 3: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -q 2>&1`
Expected:
  - Exit code: 0
  - No ERROR in output

- [ ] **Step 4: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(backend): add shortest path and call chain query APIs"`

---

### Task 2: Frontend API Functions for Chain Queries

**Depends on:** Task 1
**Files:**
- Modify: `frontend/src/services/api.ts:53`（在 getFullGraph 后追加两个函数）

- [ ] **Step 1: 添加 findPath 和 getCallChain API 函数**
文件: `frontend/src/services/api.ts:53`（在 getFullGraph 函数之后追加）

```typescript
// 追加到 api.ts getFullGraph 函数之后

export async function findPath(sourceId: string, targetId: string, projectId?: string): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/nodes/path', {
    params: { sourceId, targetId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getCallChain(startNodeId: string, depth = 5, edgeTypes?: string[]): Promise<NeighborResult> {
  const params: Record<string, unknown> = { depth };
  if (edgeTypes && edgeTypes.length > 0) {
    params.edgeTypes = edgeTypes.join(',');
  }
  const res = await api.get<ApiResponse<NeighborResult>>(`/graph/nodes/${encodeURIComponent(startNodeId)}/callchain`, { params });
  return res.data.data;
}
```

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/services/api.ts && git commit -m "feat(frontend): add findPath and getCallChain API functions"`

---

### Task 3: GraphChart Path Highlighting and Chain Visualization

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/components/GraphChart.tsx:66-71`（Props 接口添加 highlightPath，buildGraphData 应用高亮样式）
- Modify: `frontend/src/components/GraphChart.tsx:110-134`（edge 构建逻辑中添加高亮标记）

- [ ] **Step 1: 扩展 GraphChart Props 以支持路径高亮**

Replace the Props interface and add highlight logic in GraphChart.tsx. The key changes:
1. Add `highlightPath` prop (optional set of node/edge IDs to highlight)
2. Non-highlighted nodes become dimmed
3. Highlighted edges get thicker and brighter

文件: `frontend/src/components/GraphChart.tsx:66-71`（替换 Props 接口）

```typescript
// 替换 frontend/src/components/GraphChart.tsx:66-71 的 Props 接口

interface HighlightPath {
  nodeIds: Set<string>;
  edgeKeys: Set<string>;  // "source-target" format
}

interface Props {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick?: (nodeId: string) => void;
  layout?: string;
  highlightPath?: HighlightPath;
}
```

文件: `frontend/src/components/GraphChart.tsx:73`（更新组件签名）

```typescript
// 替换 frontend/src/components/GraphChart.tsx:73 的组件签名

const GraphChart: React.FC<Props> = ({ nodes, edges, onNodeClick, layout = 'force', highlightPath }) => {
```

文件: `frontend/src/components/GraphChart.tsx:80-108`（替换 buildGraphData 中 node 部分，添加高亮逻辑）

```typescript
// 替换 frontend/src/components/GraphChart.tsx:79-108 的 buildGraphData 回调中的 nodes 部分
  const buildGraphData = useCallback(() => {
    const hasHighlight = highlightPath && highlightPath.nodeIds.size > 0;

    const gNodes = nodes.map((n) => {
      const cfg = typeConfig[n.type] ?? typeConfig.External;
      const color = layerColors[n.layer] ?? '#94a3b8';
      const isHighlighted = hasHighlight ? highlightPath!.nodeIds.has(n.id) : true;

      return {
        id: n.id,
        data: {
          type: 'circle',
          keyShape: {
            r: (isHighlighted && hasHighlight) ? cfg.size / 2 + 3 : cfg.size / 2,
            fill: isHighlighted ? color : '#d1d5db',
            stroke: (isHighlighted && hasHighlight) ? '#f59e0b' : '#fff',
            lineWidth: (isHighlighted && hasHighlight) ? 3 : 1,
            opacity: isHighlighted ? 1 : 0.25,
          },
          halo: { fill: color, opacity: (isHighlighted && hasHighlight) ? 0.3 : 0 },
          labelShape: {
            text: (n.displayName || n.name || n.id).split('.').pop() || n.displayName || n.name || n.id,
            position: 'bottom',
            fontSize: (isHighlighted && hasHighlight) ? 12 : (n.type === 'SmaliClass' ? 10 : 8),
            fill: isHighlighted ? '#1e293b' : '#94a3b8',
            wordWrap: true,
            maxWidth: 100,
          },
          labelBackgroundShape: { fill: '#fff', opacity: isHighlighted ? 0.95 : 0.6 },
        },
        style: { keyShape: { fill: isHighlighted ? color : '#d1d5db' } },
      };
    });
```

文件: `frontend/src/components/GraphChart.tsx:110-134`（替换 edges 构建部分）

```typescript
// 替换 edges 构建部分 (GraphChart.tsx:110-134)

    const gEdges = edges
      .filter((e) => e.source && e.target && nodes.some((n) => n.id === e.source) && nodes.some((n) => n.id === e.target))
      .map((e, i) => {
        const color = edgeColors[e.type] ?? '#cbd5e1';
        const isInvoke = e.type?.startsWith('INVOKE');
        const edgeKey = `${e.source}-${e.target}`;
        const isHighlighted = hasHighlight ? highlightPath!.edgeKeys.has(edgeKey) : true;

        return {
          id: `edge-${i}`,
          source: e.source,
          target: e.target,
          data: {
            type: 'quadratic',
            keyShape: {
              stroke: isHighlighted ? color : '#e2e8f0',
              lineWidth: (isHighlighted && hasHighlight) ? 3 : (isInvoke ? 1.5 : 0.8),
              opacity: isHighlighted ? 1 : 0.15,
              lineDash: e.type === 'SMALI_IMPLEMENTS' ? [4, 4] : undefined,
              endArrow: (isHighlighted && hasHighlight) ? { fill: color, size: 8 } : (isInvoke ? { fill: color, size: 4 } : undefined),
            },
            labelShape: (isInvoke && isHighlighted) ? {
              text: String(e.invokeType ?? e.type ?? '').replace('INVOKE_', ''),
              fontSize: 8,
              fill: color,
              background: { fill: '#fff', opacity: 0.9, padding: [2, 4] },
            } : undefined,
          },
        };
      });
```

- [ ] **Step 2: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/components/GraphChart.tsx && git commit -m "feat(frontend): add path highlighting with dimming and arrows to GraphChart"`

---

### Task 4: Chain Explorer Page and GraphExplorer Integration

**Depends on:** Task 3
**Files:**
- Create: `frontend/src/pages/ChainExplorer.tsx` — 链路查询专用页面
- Modify: `frontend/src/pages/GraphExplorer.tsx:155-244`（添加链路查询面板）
- Modify: `frontend/src/App.tsx:21`（添加 chain 路由）
- Modify: `frontend/src/layouts/ProjectLayout.tsx:41-46`（添加菜单项）

- [ ] **Step 1: 创建 ChainExplorer 页面 — 独立的链路查询和可视化页面**

```typescript
// frontend/src/pages/ChainExplorer.tsx
import React, { useState, useCallback } from 'react';
import { Typography, Space, Button, Select, Spin, Card, Steps, Tag, Empty, InputNumber } from 'antd';
import { SwapRightOutlined, NodeIndexOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import GraphChart from '../components/GraphChart';
import { findPath, getCallChain, searchNodes } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title, Text } = Typography;

const chainEdgeTypes = [
  { value: 'INVOKE_VIRTUAL', label: 'Invoke Virtual' },
  { value: 'INVOKE_DIRECT', label: 'Invoke Direct' },
  { value: 'INVOKE_STATIC', label: 'Invoke Static' },
  { value: 'INVOKE_INTERFACE', label: 'Invoke Interface' },
  { value: 'INVOKE_SUPER', label: 'Invoke Super' },
  { value: 'JNI_CALL', label: 'JNI Call' },
  { value: 'CONTAINS', label: 'Contains' },
];

const ChainExplorer: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [mode, setMode] = useState<'path' | 'chain'>('path');

  const [sourceId, setSourceId] = useState<string>('');
  const [targetId, setTargetId] = useState<string>('');
  const [chainDepth, setChainDepth] = useState(5);
  const [chainEdgeTypes, setChainEdgeTypes] = useState<string[]>([
    'INVOKE_VIRTUAL', 'INVOKE_DIRECT', 'INVOKE_STATIC', 'INVOKE_INTERFACE', 'JNI_CALL',
  ]);

  const [highlightNodeIds, setHighlightNodeIds] = useState<Set<string>>(new Set());
  const [highlightEdgeKeys, setHighlightEdgeKeys] = useState<Set<string>>(new Set());

  const handleFindPath = useCallback(async () => {
    if (!sourceId || !targetId) return;
    setLoading(true);
    try {
      const result = await findPath(sourceId, targetId, projectId);
      const pathNodes = (result.nodes as GraphNode[]) || [];
      const pathEdges = (result.edges as GraphEdge[]) || [];
      setNodes(pathNodes);
      setEdges(pathEdges);
      setHighlightNodeIds(new Set(pathNodes.map((n) => n.id)));
      setHighlightEdgeKeys(new Set(pathEdges.map((e) => `${e.source}-${e.target}`)));
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [sourceId, targetId, projectId]);

  const handleFindCallChain = useCallback(async () => {
    if (!sourceId) return;
    setLoading(true);
    try {
      const result = await getCallChain(sourceId, chainDepth, chainEdgeTypes);
      const chainNodes = (result.nodes as GraphNode[]) || [];
      const chainEdges = (result.edges as GraphEdge[]) || [];
      setNodes(chainNodes);
      setEdges(chainEdges);
      setHighlightNodeIds(new Set());
      setHighlightEdgeKeys(new Set());
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [sourceId, chainDepth, chainEdgeTypes]);

  const handleSearch = async (query: string, setter: (v: string) => void) => {
    if (!query.trim()) return;
    const results = await searchNodes(query, 10, projectId);
    if (results.length > 0) setter(results[0].id);
  };

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>Chain Explorer</Title>

      <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
        <Space direction="vertical" style={{ width: '100%' }} size={12}>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <Select
              value={mode}
              onChange={setMode}
              style={{ width: 160 }}
              options={[
                { value: 'path', label: 'Shortest Path' },
                { value: 'chain', label: 'Call Chain' },
              ]}
            />
          </div>

          {mode === 'path' ? (
            <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
              <Select
                showSearch
                placeholder="Source node (type to search)"
                value={sourceId || undefined}
                onSearch={(v) => handleSearch(v, setSourceId)}
                onChange={setSourceId}
                style={{ minWidth: 280 }}
                filterOption={false}
                options={nodes.filter((n) => n.id === sourceId).map((n) => ({
                  value: n.id, label: n.displayName || n.name,
                }))}
              />
              <SwapRightOutlined style={{ color: '#94a3b8' }} />
              <Select
                showSearch
                placeholder="Target node (type to search)"
                value={targetId || undefined}
                onSearch={(v) => handleSearch(v, setTargetId)}
                onChange={setTargetId}
                style={{ minWidth: 280 }}
                filterOption={false}
                options={nodes.filter((n) => n.id === targetId).map((n) => ({
                  value: n.id, label: n.displayName || n.name,
                }))}
              />
              <Button type="primary" onClick={handleFindPath} loading={loading} disabled={!sourceId || !targetId}>
                Find Path
              </Button>
            </div>
          ) : (
            <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
              <Select
                showSearch
                placeholder="Start method (type to search)"
                value={sourceId || undefined}
                onSearch={(v) => handleSearch(v, setSourceId)}
                onChange={setSourceId}
                style={{ minWidth: 300 }}
                filterOption={false}
                options={nodes.filter((n) => n.id === sourceId).map((n) => ({
                  value: n.id, label: n.displayName || n.name,
                }))}
              />
              <InputNumber
                value={chainDepth}
                onChange={(v) => setChainDepth(v ?? 5)}
                min={1} max={10}
                style={{ width: 80 }}
                addonBefore="Depth"
              />
              <Select
                mode="multiple"
                placeholder="Edge types"
                value={chainEdgeTypes}
                onChange={setChainEdgeTypes}
                style={{ minWidth: 200, maxWidth: 400 }}
                options={chainEdgeTypes.map((t) => ({ value: t.value, label: t.label }))}
                allowClear
              />
              <Button type="primary" onClick={handleFindCallChain} loading={loading} disabled={!sourceId}>
                Trace Chain
              </Button>
            </div>
          )}

          {(sourceId || targetId) && (
            <Space size={4} wrap>
              {sourceId && <Tag color="blue" closable onClose={() => setSourceId('')}>From: {sourceId.split(':').pop()?.substring(0, 40)}</Tag>}
              {targetId && mode === 'path' && <Tag color="green" closable onClose={() => setTargetId('')}>To: {targetId.split(':').pop()?.substring(0, 40)}</Tag>}
            </Space>
          )}
        </Space>
      </Card>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>
      ) : nodes.length > 0 ? (
        <>
          <div style={{ marginBottom: 12, display: 'flex', gap: 8, alignItems: 'center' }}>
            <Tag color="blue"><NodeIndexOutlined /> {nodes.length} nodes</Tag>
            <Tag color="cyan">{edges.length} edges</Tag>
            {mode === 'path' && highlightNodeIds.size > 0 && (
              <Tag color="orange">Path length: {highlightNodeIds.size} steps</Tag>
            )}
          </div>

          {mode === 'path' && edges.length > 0 && (
            <Card size="small" title="Path Steps" style={{ marginBottom: 12, borderRadius: 4, border: '1px solid #e2e8f0' }}>
              <Steps
                size="small"
                current={-1}
                items={nodes.map((n, i) => ({
                  title: <Text style={{ fontSize: 12 }}>{(n.displayName || n.name || n.id).split('.').pop()}</Text>,
                  description: (
                    <div>
                      <Tag style={{ fontSize: 10 }}>{n.type}</Tag>
                      <Tag style={{ fontSize: 10 }}>{n.layer}</Tag>
                      {i < edges.length && edges[i] && (
                        <Tag color="orange" style={{ fontSize: 10 }}>{edges[i].type}</Tag>
                      )}
                    </div>
                  ),
                }))}
              />
            </Card>
          )}

          <GraphChart
            nodes={nodes}
            edges={edges}
            onNodeClick={(id) => {
              if (mode === 'path') {
                if (!sourceId) setSourceId(id);
                else if (!targetId) setTargetId(id);
              } else {
                setSourceId(id);
              }
            }}
            layout="dagre"
            highlightPath={highlightNodeIds.size > 0 ? { nodeIds: highlightNodeIds, edgeKeys: highlightEdgeKeys } : undefined}
          />
        </>
      ) : (
        <Empty description={sourceId || targetId ? 'No chain data found' : 'Select nodes and query a code chain'} />
      )}
    </div>
  );
};

export default ChainExplorer;
```

- [ ] **Step 2: 注册 ChainExplorer 路由和菜单项**
文件: `frontend/src/App.tsx`（替换整个文件）

```typescript
// frontend/src/App.tsx
import React from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import RootLayout from './layouts/RootLayout';
import ProjectLayout from './layouts/ProjectLayout';
import ProjectList from './pages/ProjectList';
import Dashboard from './pages/Dashboard';
import GraphExplorer from './pages/GraphExplorer';
import NodeBrowser from './pages/NodeBrowser';
import ApkManager from './pages/ApkManager';
import About from './pages/About';
import ChainExplorer from './pages/ChainExplorer';

const App: React.FC = () => (
  <BrowserRouter>
    <Routes>
      <Route element={<RootLayout />}>
        <Route path="/" element={<ProjectList />} />
        <Route path="/projects" element={<ProjectList />} />
        <Route path="/about" element={<About />} />
      </Route>
      <Route path="/projects/:projectId" element={<ProjectLayout />}>
        <Route index element={<Dashboard />} />
        <Route path="graph" element={<GraphExplorer />} />
        <Route path="nodes" element={<NodeBrowser />} />
        <Route path="chain" element={<ChainExplorer />} />
        <Route path="upload" element={<ApkManager />} />
      </Route>
    </Routes>
  </BrowserRouter>
);

export default App;
```

文件: `frontend/src/layouts/ProjectLayout.tsx:41-46`（在 sideMenuItems 数组中添加 chain 菜单项，在 UploadOutlined import 后添加 SwapRightOutlined）

替换 import 行（添加 SwapRightOutlined 和 NodeIndexOutlined）：

```typescript
// 替换 ProjectLayout.tsx 的 import 行
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
  SwapRightOutlined,
} from '@ant-design/icons';
```

替换 sideMenuItems 数组：

```typescript
// 替换 ProjectLayout.tsx 的 sideMenuItems 数组
  const sideMenuItems = [
    { key: basePath, icon: <DashboardOutlined />, label: 'Dashboard' },
    { key: `${basePath}/chain`, icon: <SwapRightOutlined />, label: 'Chain Explorer' },
    { key: `${basePath}/graph`, icon: <ApartmentOutlined />, label: 'Graph Explorer' },
    { key: `${basePath}/nodes`, icon: <TableOutlined />, label: 'Node Browser' },
    { key: `${basePath}/upload`, icon: <UploadOutlined />, label: 'Upload APK' },
  ];
```

- [ ] **Step 3: 完整验证 — tsc + vite build + 后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1 && ./node_modules/.bin/vite build 2>&1 | tail -3 && cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -q 2>&1`
Expected:
  - Exit code: 0
  - Vite output contains "built in"
  - Maven no errors

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/ChainExplorer.tsx frontend/src/App.tsx frontend/src/layouts/ProjectLayout.tsx && git commit -m "feat(frontend): add Chain Explorer page with shortest path and call chain tracing"`
