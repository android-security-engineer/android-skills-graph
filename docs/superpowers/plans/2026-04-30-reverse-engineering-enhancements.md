# Reverse Engineering Enhancement Plan — String Tracking, Pattern Search, Data Export

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 增强安卓逆向分析核心能力：字符串常量追踪（通过字符串定位代码）、代码模式搜索（按 API 调用模式批量查找代码）、数据导出（JSON/CSV 导出查询结果供其他工具联动）。

**Architecture:** DexParser 新增字符串常量提取 pass → 创建 StringConstNode（value、使用方法、代码偏移）+ USES_STRING 边 → 后端新增字符串搜索 API（模糊匹配 + 分页）和模式搜索 API（按方法调用模式 Cypher 查询） → 前端 StringSearch 页面（搜索字符串 → 查看引用方法 → 跳转调用链）和 PatternSearch 页面（预置模式 + 自定义 Cypher） → GraphController 新增 export 端点。

**Tech Stack:** Java 21, dexlib2 2.5.2, Neo4j 5, Spring Boot 3, React 19, Ant Design 6

**Risks:**
- 字符串常量数量可能很大（一个 APK 数万条） → 缓解：分页查询 + 搜索过滤
- DexParser 修改需保持现有解析逻辑不变 → 缓解：新增独立方法 `extractStringReferences`，不修改现有方法
- 模式搜索执行用户自定义 Cypher 存在注入风险 → 缓解：只读事务 + 预置模式白名单 + 限制 RETURN 类型

---

### Task 1: Backend — String Constant Extraction in DexParser

**Depends on:** None
**Files:**
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/StringConstNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/edges/StringRefEdge.java`
- Modify: `parser-smali/src/main/java/com/codegraph/parser/smali/DexParser.java:87-109`（在 extractInvokeEdges 后新增字符串提取）

- [ ] **Step 1: 创建 StringConstNode — 表示一个字符串常量**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/StringConstNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class StringConstNode extends BaseNode {

    private final String value;
    private final String usedInMethod;

    public StringConstNode(String value, String usedInMethod) {
        super("StringConst:smali:" + value.hashCode() + ":" + usedInMethod,
              "StringConst", "smali", truncate(value, 80), null, null);
        this.value = value;
        this.usedInMethod = usedInMethod;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    public String getValue() { return value; }
    public String getUsedInMethod() { return usedInMethod; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("value", value);
        props.put("usedInMethod", usedInMethod);
        return props;
    }
}
```

- [ ] **Step 2: 创建 StringRefEdge — 方法引用字符串常量的边**

```java
// graph-model/src/main/java/com/codegraph/model/edges/StringRefEdge.java
package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class StringRefEdge extends BaseEdge {

    private final int codeOffset;

    public StringRefEdge(String sourceId, String targetId, int codeOffset) {
        super("USES_STRING", sourceId, targetId);
        this.codeOffset = codeOffset;
    }

    public int getCodeOffset() { return codeOffset; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = super.toProperties();
        props.put("codeOffset", codeOffset);
        return props;
    }
}
```

- [ ] **Step 3: 修改 DexParser — 在 extractInvokeEdges 后新增字符串提取方法**
文件: `parser-smali/src/main/java/com/codegraph/parser/smali/DexParser.java:2-4`（添加 import）、`DexParser.java:87-89`（在 parseMethod 中调用字符串提取）、`DexParser.java:109` 后新增方法

替换 import 区块，添加字符串相关 import：

```java
// 替换 DexParser.java:1-15 的 import 区块
package com.codegraph.parser.smali;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.edges.SmaliInvokeEdge;
import com.codegraph.model.edges.StringRefEdge;
import com.codegraph.model.nodes.SmaliClassNode;
import com.codegraph.model.nodes.SmaliFieldNode;
import com.codegraph.model.nodes.SmaliMethodNode;
import com.codegraph.model.nodes.StringConstNode;
import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.Instruction;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.iface.reference.StringReference;

import java.io.File;
import java.util.*;
```

修改 parseMethod 方法（在 extractInvokeEdges 调用后添加字符串提取调用）：

```java
// 替换 DexParser.java:70-90 的 parseMethod 方法
    private void parseMethod(ClassDef classDef, Method method) {
        String methodName = method.getName();
        String returnType = method.getReturnType();
        List<String> paramTypes = new ArrayList<>();
        for (MethodParameter param : method.getParameters()) {
            paramTypes.add(param.getType());
        }
        List<String> accessFlags = parseAccessFlags(method.getAccessFlags());
        String signature = buildSignature(methodName, paramTypes, returnType);

        SmaliMethodNode methodNode = new SmaliMethodNode(
            classDef.getType(), methodName, returnType, paramTypes, accessFlags, signature
        );
        nodes.add(methodNode);
        edges.add(new BaseEdge("CONTAINS", "SmaliClass:smali:" + classDef.getType(), methodNode.getId()));

        MethodImplementation impl = method.getImplementation();
        if (impl != null) {
            extractInvokeEdges(impl, methodNode.getId());
            extractStringReferences(impl, methodNode.getId());
        }
    }
```

在 extractInvokeEdges 方法后（第 109 行之后）新增 extractStringReferences 方法：

```java
// 在 DexParser.java extractInvokeEdges 方法之后追加

    private void extractStringReferences(MethodImplementation impl, String methodNodeId) {
        for (Instruction insn : impl.getInstructions()) {
            String opcodeName = insn.getOpcode().name;
            if (opcodeName.equals("const-string") || opcodeName.equals("const-string/jumbo")) {
                ReferenceInstruction refInsn = (ReferenceInstruction) insn;
                StringReference stringRef = (StringReference) refInsn.getReference();
                String stringValue = stringRef.getString();
                if (stringValue != null && !stringValue.isEmpty()) {
                    StringConstNode stringNode = new StringConstNode(stringValue, methodNodeId);
                    nodes.add(stringNode);
                    edges.add(new StringRefEdge(methodNodeId, stringNode.getId(), 0));
                }
            }
        }
    }
```

- [ ] **Step 4: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -q 2>&1`
Expected:
  - Exit code: 0
  - No ERROR in output

- [ ] **Step 5: 提交**
Run: `git add graph-model/src/main/java/com/codegraph/model/nodes/StringConstNode.java graph-model/src/main/java/com/codegraph/model/edges/StringRefEdge.java parser-smali/src/main/java/com/codegraph/parser/smali/DexParser.java && git commit -m "feat(parser): extract string constants from DEX bytecode with USES_STRING edges"`

---

### Task 2: Backend — String Search and Pattern Search APIs

**Depends on:** Task 1
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（新增 searchStrings + findMethodPatterns + exportGraph 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（新增 3 个端点）

- [ ] **Step 1: 添加 searchStrings、findMethodPatterns、exportGraph 方法到 GraphRepository**
文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 searchNodes 方法之后追加）

```java
// 追加到 GraphRepository.java searchNodes 方法之后

    public Map<String, Object> searchStrings(String query, String projectId, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode {type: 'StringConst'}) WHERE 1=1");
        StringBuilder countCypher = new StringBuilder("MATCH (n:CodeNode {type: 'StringConst'}) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (query != null && !query.isEmpty()) {
            cypher.append(" AND n.value CONTAINS $query");
            countCypher.append(" AND n.value CONTAINS $query");
            params.put("query", query);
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
                List<Map<String, Object>> strings = new ArrayList<>();
                while (dataResult.hasNext()) {
                    strings.add(dataResult.next().get("props").asMap());
                }
                var countResult = tx.run(countCypher.toString(), params);
                long total = countResult.hasNext() ? countResult.next().get("total").asLong() : 0;
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("strings", strings);
                response.put("total", total);
                return response;
            });
        }
    }

    public List<Map<String, Object>> findMethodPatterns(String methodPattern, String projectId, int limit) {
        String cypher;
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("limit", limit);

        switch (methodPattern) {
            case "crypto":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT]->(t:CodeNode) " +
                    "WHERE t.name IN ['encrypt','decrypt','cipher','getInstance','doFinal','update','init'] " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "network":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT]->(t:CodeNode) " +
                    "WHERE t.name IN ['openConnection','getInputStream','getOutputStream','execute','sendRequest','HttpClient'] " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "file_io":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT]->(t:CodeNode) " +
                    "WHERE t.name IN ['read','write','openFile','getOutputStream','getInputStream','delete','mkdir'] " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "reflection":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod'})-[:INVOKE_VIRTUAL|INVOKE_STATIC]->(t:CodeNode) " +
                    "WHERE t.name IN ['forName','getDeclaredMethod','invoke','setAccessible','getDeclaredField'] " +
                    "RETURN DISTINCT properties(m) AS props LIMIT $limit";
                break;
            case "native_method":
                cypher = "MATCH (m:CodeNode {type: 'SmaliMethod', isNative: true}) " +
                    "RETURN properties(m) AS props LIMIT $limit";
                break;
            default:
                return List.of();
        }

        if (projectId != null && !projectId.isEmpty()) {
            cypher = cypher.replace("RETURN", "AND m.projectId = $projectId RETURN");
            params.put("projectId", projectId);
        }

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> methods = new ArrayList<>();
                while (result.hasNext()) {
                    methods.add(result.next().get("props").asMap());
                }
                return methods;
            });
        }
    }

    public Map<String, Object> exportGraph(String format, String projectId, int limit) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                StringBuilder nodeCypher = new StringBuilder("MATCH (n:CodeNode)");
                Map<String, Object> params = new LinkedHashMap<>();
                if (projectId != null && !projectId.isEmpty()) {
                    nodeCypher.append(" WHERE n.projectId = $projectId");
                    params.put("projectId", projectId);
                }
                nodeCypher.append(" RETURN properties(n) AS props LIMIT $limit");
                params.put("limit", limit);

                var nodeResult = tx.run(nodeCypher.toString(), params);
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
                    "MATCH (a:CodeNode)-[r]->(b:CodeNode) WHERE a.id IN $ids AND b.id IN $ids " +
                    "RETURN collect(DISTINCT {source: a.id, target: b.id, type: r.type, properties: properties(r)}) AS edges",
                    Map.of("ids", new ArrayList<>(nodeIds))
                );
                List<Map<String, Object>> edges = new ArrayList<>();
                if (edgeResult.hasNext()) {
                    edges = edgeResult.next().get("edges").asList(v -> v.asMap());
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("nodes", nodes);
                response.put("edges", edges);
                response.put("format", format);
                response.put("totalNodes", nodes.size());
                response.put("totalEdges", edges.size());
                return response;
            });
        }
    }
```

- [ ] **Step 2: 添加 3 个 API 端点到 GraphController**
文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 clearGraph 方法之前追加）

```java
// 追加到 GraphController.java clearGraph 方法之前

    @GetMapping("/strings")
    public ApiResponse<Map<String, Object>> searchStrings(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        try {
            return ApiResponse.ok(repository.searchStrings(query, projectId, limit, offset));
        } catch (Exception e) {
            log.warn("String search failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("strings", List.of(), "total", 0L));
        }
    }

    @GetMapping("/patterns/{pattern}")
    public ApiResponse<List<Map<String, Object>>> findMethodPatterns(
            @PathVariable String pattern,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "100") int limit) {
        try {
            return ApiResponse.ok(repository.findMethodPatterns(pattern, projectId, limit));
        } catch (Exception e) {
            log.warn("Pattern search failed: {}", e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    @GetMapping("/export")
    public ApiResponse<Map<String, Object>> exportGraph(
            @RequestParam(defaultValue = "json") String format,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "5000") int limit) {
        try {
            return ApiResponse.ok(repository.exportGraph(format, projectId, limit));
        } catch (Exception e) {
            log.warn("Export failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("nodes", List.of(), "edges", List.of(), "error", e.getMessage()));
        }
    }
```

- [ ] **Step 3: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -q 2>&1`
Expected:
  - Exit code: 0
  - No ERROR in output

- [ ] **Step 4: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(backend): add string search, pattern search, and graph export APIs"`

---

### Task 3: Frontend — API Functions for New Capabilities

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/services/api.ts`（在 getCallChain 后追加 3 个函数）
- Modify: `frontend/src/types/index.ts`（新增 StringSearchResult 和 ExportResult 类型）

- [ ] **Step 1: 添加类型定义到 types/index.ts**
文件: `frontend/src/types/index.ts:57-65`（在 PagedNodesResult 之后、ViewMode 之前追加）

```typescript
// 追加到 frontend/src/types/index.ts PagedNodesResult 之后

export interface StringSearchResult {
  strings: GraphNode[];
  total: number;
}

export interface ExportResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
  format: string;
  totalNodes: number;
  totalEdges: number;
}
```

- [ ] **Step 2: 添加 searchStrings、findMethodPatterns、exportGraph 函数到 api.ts**
文件: `frontend/src/services/api.ts`（在 getCallChain 函数之后追加）

```typescript
// 追加到 api.ts getCallChain 函数之后

export async function searchStrings(query?: string, projectId?: string, limit = 50, offset = 0): Promise<StringSearchResult> {
  const res = await api.get<ApiResponse<StringSearchResult>>('/graph/strings', {
    params: { ...(query ? { query } : {}), ...(projectId ? { projectId } : {}), limit, offset },
  });
  return res.data.data;
}

export async function findMethodPatterns(pattern: string, projectId?: string, limit = 100): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>(`/graph/patterns/${pattern}`, {
    params: { ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}

export async function exportGraph(format = 'json', projectId?: string, limit = 5000): Promise<ExportResult> {
  const res = await api.get<ApiResponse<ExportResult>>('/graph/export', {
    params: { format, ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}
```

同时更新 api.ts 顶部的 import，添加新类型：

```typescript
// 替换 api.ts:2 的 import 行
import type { ApiResponse, GraphStats, GraphNode, NeighborResult, Project, PagedNodesResult, StringSearchResult, ExportResult } from '../types';
```

- [ ] **Step 3: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/services/api.ts frontend/src/types/index.ts && git commit -m "feat(frontend): add string search, pattern search, and export API functions"`

---

### Task 4: Frontend — String Search Page

**Depends on:** Task 3
**Files:**
- Create: `frontend/src/pages/StringSearch.tsx`
- Modify: `frontend/src/App.tsx`（添加 strings 路由）
- Modify: `frontend/src/layouts/ProjectLayout.tsx`（添加菜单项）

- [ ] **Step 1: 创建 StringSearch 页面 — 字符串常量搜索和追踪**

```typescript
// frontend/src/pages/StringSearch.tsx
import React, { useState, useCallback, useEffect } from 'react';
import { Typography, Input, Table, Tag, Space, Spin, Card, Empty, Button, Pagination } from 'antd';
import { SearchOutlined, NodeIndexOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { searchStrings, getNeighbors } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title, Text } = Typography;

const StringSearch: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [strings, setStrings] = useState<GraphNode[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [page, setPage] = useState(1);
  const pageSize = 50;

  const [chainNodes, setChainNodes] = useState<GraphNode[]>([]);
  const [chainEdges, setChainEdges] = useState<GraphEdge[]>([]);
  const [selectedString, setSelectedString] = useState<GraphNode | null>(null);
  const [chainLoading, setChainLoading] = useState(false);

  const doSearch = useCallback(async (q: string, p: number) => {
    if (!q.trim()) return;
    setLoading(true);
    try {
      const offset = (p - 1) * pageSize;
      const result = await searchStrings(q, projectId, pageSize, offset);
      setStrings(result.strings);
      setTotal(result.total);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    if (query) doSearch(query, page);
  }, [page]);

  const handleSearch = (value: string) => {
    setQuery(value);
    setPage(1);
    setSelectedString(null);
    setChainNodes([]);
    setChainEdges([]);
    if (value.trim()) doSearch(value, 1);
  };

  const handleStringClick = async (stringNode: GraphNode) => {
    setSelectedString(stringNode);
    setChainLoading(true);
    try {
      const methodId = stringNode.usedInMethod as string;
      if (methodId) {
        const result = await getNeighbors(methodId, 2);
        const allNodes = [stringNode, ...((result.nodes as GraphNode[]) || [])];
        const uniqueMap = new Map<string, GraphNode>();
        allNodes.forEach((n) => uniqueMap.set(n.id, n));
        setChainNodes(Array.from(uniqueMap.values()));
        setChainEdges((result.edges as GraphEdge[]) || []);
      }
    } catch {
      // ignore
    } finally {
      setChainLoading(false);
    }
  };

  const handleViewChain = (methodId: string) => {
    navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(methodId)}`);
  };

  const columns = [
    {
      title: 'String Value',
      dataIndex: 'value',
      key: 'value',
      ellipsis: true,
      width: '45%',
      render: (text: string, record: GraphNode) => (
        <a onClick={() => handleStringClick(record)} style={{ fontFamily: 'monospace', fontSize: 12, color: '#2563eb', wordBreak: 'break-all' }}>
          {text}
        </a>
      ),
    },
    {
      title: 'Used In Method',
      dataIndex: 'usedInMethod',
      key: 'usedInMethod',
      ellipsis: true,
      width: '40%',
      render: (text: string) => (
        <Text code style={{ fontSize: 11 }}>{text ? text.split('->')[0]?.split(':').pop()?.replace(/\//g, '.').replace(/^L|;$/g, '') + '->' + text.split('->').pop() : 'N/A'}</Text>
      ),
    },
    {
      title: '',
      key: 'actions',
      width: 80,
      render: (_: unknown, record: GraphNode) => {
        const methodId = record.usedInMethod as string;
        return methodId ? (
          <Button type="link" size="small" onClick={() => handleViewChain(methodId)}>
            Chain
          </Button>
        ) : null;
      },
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>String Search</Title>

      <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
        <Input.Search
          placeholder="Search string constants (URL, key, error message, class name...)"
          allowClear
          enterButton={<><SearchOutlined /> Search</>}
          size="large"
          onSearch={handleSearch}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          loading={loading}
        />
        {total > 0 && (
          <div style={{ marginTop: 8 }}>
            <Tag color="blue"><NodeIndexOutlined /> {total} string constants found</Tag>
          </div>
        )}
      </Card>

      {query.trim() ? (
        loading ? (
          <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
        ) : strings.length > 0 ? (
          <>
            <Table
              dataSource={strings}
              columns={columns}
              rowKey="id"
              size="small"
              pagination={false}
              style={{ marginBottom: 16 }}
            />
            {total > pageSize && (
              <div style={{ textAlign: 'center', marginBottom: 16 }}>
                <Pagination
                  current={page}
                  total={total}
                  pageSize={pageSize}
                  onChange={(p) => setPage(p)}
                  showSizeChanger={false}
                  showTotal={(t) => `${t} strings`}
                />
              </div>
            )}

            {selectedString && (
              <Card
                title={<Space><Tag color="orange">String Detail</Tag><Text code style={{ fontSize: 11, maxWidth: 400 }}>{String(selectedString.value)}</Text></Space>}
                size="small"
                style={{ borderRadius: 4, border: '1px solid #e2e8f0' }}
              >
                {chainLoading ? (
                  <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>
                ) : chainNodes.length > 0 ? (
                  <div>
                    <Space style={{ marginBottom: 8 }}>
                      <Tag color="blue">{chainNodes.length} related nodes</Tag>
                      <Tag color="cyan">{chainEdges.length} edges</Tag>
                    </Space>
                    <div style={{ maxHeight: 200, overflow: 'auto' }}>
                      {chainNodes.filter((n) => n.type === 'SmaliMethod').slice(0, 10).map((n) => (
                        <div key={n.id} style={{ marginBottom: 4 }}>
                          <Button type="link" size="small" onClick={() => handleViewChain(n.id)}>
                            <Text code style={{ fontSize: 11 }}>{n.name}</Text>
                          </Button>
                          <Tag style={{ fontSize: 10 }}>{n.type}</Tag>
                          {n.classDescriptor && (
                            <Text type="secondary" style={{ fontSize: 10 }}>
                              {String(n.classDescriptor).replace(/\//g, '.').replace(/^L|;$/g, '')}
                            </Text>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                ) : (
                  <Empty description="No related methods found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                )}
              </Card>
            )}
          </>
        ) : (
          <Empty description={`No strings matching "${query}"`} />
        )
      ) : (
        <Empty description="Enter a search term to find string constants in the APK" />
      )}
    </div>
  );
};

export default StringSearch;
```

- [ ] **Step 2: 注册路由和菜单项**
文件: `frontend/src/App.tsx`

替换整个 App.tsx：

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
import StringSearch from './pages/StringSearch';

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
        <Route path="chain" element={<ChainExplorer />} />
        <Route path="strings" element={<StringSearch />} />
        <Route path="graph" element={<GraphExplorer />} />
        <Route path="nodes" element={<NodeBrowser />} />
        <Route path="upload" element={<ApkManager />} />
      </Route>
    </Routes>
  </BrowserRouter>
);

export default App;
```

文件: `frontend/src/layouts/ProjectLayout.tsx` import 区块

替换 import 区块添加 SearchOutlined：

```typescript
// 替换 ProjectLayout.tsx import 区块
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
  SwapRightOutlined,
  SearchOutlined,
} from '@ant-design/icons';
```

替换 sideMenuItems 数组：

```typescript
// 替换 ProjectLayout.tsx sideMenuItems 数组
  const sideMenuItems = [
    { key: basePath, icon: <DashboardOutlined />, label: 'Dashboard' },
    { key: `${basePath}/chain`, icon: <SwapRightOutlined />, label: 'Chain Explorer' },
    { key: `${basePath}/strings`, icon: <SearchOutlined />, label: 'String Search' },
    { key: `${basePath}/graph`, icon: <ApartmentOutlined />, label: 'Graph Explorer' },
    { key: `${basePath}/nodes`, icon: <TableOutlined />, label: 'Node Browser' },
    { key: `${basePath}/upload`, icon: <UploadOutlined />, label: 'Upload APK' },
  ];
```

- [ ] **Step 3: 验证编译 — tsc + vite build**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1 && ./node_modules/.bin/vite build 2>&1 | tail -3`
Expected:
  - Exit code: 0
  - Vite output contains "built in"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/StringSearch.tsx frontend/src/App.tsx frontend/src/layouts/ProjectLayout.tsx && git commit -m "feat(frontend): add String Search page with string constant tracking"`

---

### Task 5: Frontend — Pattern Search Page

**Depends on:** Task 3
**Files:**
- Create: `frontend/src/pages/PatternSearch.tsx`
- Modify: `frontend/src/App.tsx`（添加 patterns 路由）
- Modify: `frontend/src/layouts/ProjectLayout.tsx`（添加菜单项）

- [ ] **Step 1: 创建 PatternSearch 页面 — 预置代码模式搜索**

```typescript
// frontend/src/pages/PatternSearch.tsx
import React, { useState, useCallback } from 'react';
import { Typography, Card, Row, Col, Tag, Space, Spin, Empty, Button, Table, Descriptions } from 'antd';
import { BugOutlined, LockOutlined, GlobalOutlined, FileOutlined, ThunderboltOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { findMethodPatterns } from '../services/api';
import type { GraphNode } from '../types';

const { Title, Text } = Typography;

const patternDefs = [
  { key: 'crypto', label: 'Crypto / Encryption', icon: <LockOutlined />, color: '#ef4444', desc: 'Cipher, encrypt, decrypt, key generation' },
  { key: 'network', label: 'Network / HTTP', icon: <GlobalOutlined />, color: '#2563eb', desc: 'HTTP connections, URL handling, network requests' },
  { key: 'file_io', label: 'File I/O', icon: <FileOutlined />, color: '#0891b2', desc: 'File read/write, stream operations' },
  { key: 'reflection', label: 'Reflection', icon: <ThunderboltOutlined />, color: '#8b5cf6', desc: 'Dynamic class loading, method invocation' },
  { key: 'native_method', label: 'Native Methods', icon: <BugOutlined />, color: '#d97706', desc: 'Methods declared as native (JNI bridge)' },
];

const PatternSearch: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [results, setResults] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(false);
  const [activePattern, setActivePattern] = useState<string>('');

  const handleSearch = useCallback(async (pattern: string) => {
    setActivePattern(pattern);
    setLoading(true);
    try {
      const data = await findMethodPatterns(pattern, projectId, 200);
      setResults(data);
    } catch {
      setResults([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  const handleViewChain = (methodId: string) => {
    navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(methodId)}`);
  };

  const handleViewInGraph = (methodId: string) => {
    navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(methodId)}`);
  };

  const columns = [
    {
      title: 'Method',
      dataIndex: 'name',
      key: 'name',
      ellipsis: true,
      render: (text: string, record: GraphNode) => (
        <div>
          <Text strong style={{ fontSize: 13 }}>{text}</Text>
          {record.accessFlags && (
            <div style={{ marginTop: 2 }}>
              {String(record.accessFlags).split(',').map((f) => (
                <Tag key={f} style={{ fontSize: 10, margin: 0, marginRight: 2 }}>{f}</Tag>
              ))}
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Class',
      dataIndex: 'classDescriptor',
      key: 'classDescriptor',
      ellipsis: true,
      width: '40%',
      render: (text: string) => (
        <Text code style={{ fontSize: 11 }}>{text ? String(text).replace(/\//g, '.').replace(/^L|;$/g, '') : 'N/A'}</Text>
      ),
    },
    {
      title: 'Signature',
      dataIndex: 'signature',
      key: 'signature',
      ellipsis: true,
      width: '25%',
      render: (text: string) => (
        <Text code style={{ fontSize: 10 }}>{text || 'N/A'}</Text>
      ),
    },
    {
      title: '',
      key: 'actions',
      width: 120,
      render: (_: unknown, record: GraphNode) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => handleViewChain(record.id)}>Chain</Button>
          <Button type="link" size="small" onClick={() => handleViewInGraph(record.id)}>Graph</Button>
        </Space>
      ),
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>Pattern Search</Title>

      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        {patternDefs.map((p) => (
          <Col key={p.key} xs={24} sm={12} md={8}>
            <Card
              hoverable
              onClick={() => handleSearch(p.key)}
              style={{
                borderRadius: 8,
                border: activePattern === p.key ? `2px solid ${p.color}` : '1px solid #e2e8f0',
                background: activePattern === p.key ? '#fafbfc' : '#fff',
              }}
              styles={{ body: { padding: 16 } }}
            >
              <Space>
                <span style={{ fontSize: 20, color: p.color }}>{p.icon}</span>
                <div>
                  <div style={{ fontWeight: 600, color: '#1e293b', fontSize: 14 }}>{p.label}</div>
                  <Text type="secondary" style={{ fontSize: 11 }}>{p.desc}</Text>
                </div>
              </Space>
            </Card>
          </Col>
        ))}
      </Row>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
      ) : activePattern ? (
        <>
          <div style={{ marginBottom: 12 }}>
            <Tag color="blue">{results.length} methods found</Tag>
            <Tag>{patternDefs.find((p) => p.key === activePattern)?.label}</Tag>
          </div>
          {results.length > 0 ? (
            <Table
              dataSource={results}
              columns={columns}
              rowKey="id"
              size="small"
              pagination={{ pageSize: 20, showSizeChanger: false }}
            />
          ) : (
            <Empty description="No methods matching this pattern" />
          )}
        </>
      ) : (
        <Empty description="Select a pattern category to search for suspicious code patterns" />
      )}
    </div>
  );
};

export default PatternSearch;
```

- [ ] **Step 2: 注册路由和菜单项**
文件: `frontend/src/App.tsx`（在 strings 路由后添加 patterns 路由）

在 `<Route path="strings" element={<StringSearch />} />` 之后添加：

```typescript
        <Route path="patterns" element={<PatternSearch />} />
```

同步在顶部添加 import：

```typescript
import PatternSearch from './pages/PatternSearch';
```

文件: `frontend/src/layouts/ProjectLayout.tsx`

在 sideMenuItems 数组的 String Search 项之后添加：

```typescript
    { key: `${basePath}/patterns`, icon: <BugOutlined />, label: 'Pattern Search' },
```

同步在 import 中确保 BugOutlined 已导入（已有的 Dashboard 和其他组件可能未用到，检查并补充）。

- [ ] **Step 3: 验证编译 — tsc + vite build**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1 && ./node_modules/.bin/vite build 2>&1 | tail -3`
Expected:
  - Exit code: 0
  - Vite output contains "built in"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/PatternSearch.tsx frontend/src/App.tsx frontend/src/layouts/ProjectLayout.tsx && git commit -m "feat(frontend): add Pattern Search page for crypto, network, file I/O, reflection detection"`

---

### Task 6: Frontend — Data Export Feature

**Depends on:** Task 3
**Files:**
- Modify: `frontend/src/pages/Dashboard.tsx`（添加导出按钮）
- Modify: `frontend/src/pages/GraphExplorer.tsx`（添加导出按钮）

- [ ] **Step 1: 添加导出功能到 Dashboard — 导出整个项目图数据**
文件: `frontend/src/pages/Dashboard.tsx`

在 Dashboard 组件中添加导出逻辑和按钮。在现有 import 后添加 exportGraph 导入：

```typescript
// 替换 Dashboard.tsx:10 的 import
import { useNavigate, useParams } from 'react-router-dom';
import { getGraphStats, exportGraph } from '../services/api';
```

在 Upload 统计卡片之后（第 98 行），添加导出按钮行：

```typescript
// 在 Dashboard.tsx 第 99 行 </Row> 之后、{stats && ...} 之前追加

      <Row gutter={16} style={{ marginTop: 16 }}>
        <Col>
          <Button
            type="default"
            icon={<DownloadOutlined />}
            onClick={async () => {
              try {
                const data = await exportGraph('json', projectId);
                const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
                const url = URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.href = url;
                a.download = `codegraph-export-${projectId || 'all'}.json`;
                a.click();
                URL.revokeObjectURL(url);
              } catch {
                // ignore
              }
            }}
          >
            Export JSON
          </Button>
        </Col>
        <Col>
          <Button
            type="default"
            onClick={async () => {
              try {
                const data = await exportGraph('csv', projectId);
                const nodes = data.nodes as Record<string, unknown>[];
                if (nodes.length === 0) return;
                const headers = Object.keys(nodes[0]);
                const csv = [
                  headers.join(','),
                  ...nodes.map((n) => headers.map((h) => JSON.stringify(n[h] ?? '')).join(',')),
                ].join('\n');
                const blob = new Blob([csv], { type: 'text/csv' });
                const url = URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.href = url;
                a.download = `codegraph-nodes-${projectId || 'all'}.csv`;
                a.click();
                URL.revokeObjectURL(url);
              } catch {
                // ignore
              }
            }}
          >
            Export CSV
          </Button>
        </Col>
      </Row>
```

添加 DownloadOutlined import：

```typescript
// 替换 Dashboard.tsx:3-8 的 icon import
import {
  ApartmentOutlined,
  NodeIndexOutlined,
  CloudUploadOutlined,
  BugOutlined,
  DownloadOutlined,
} from '@ant-design/icons';
```

添加 Button import：

```typescript
// 替换 Dashboard.tsx:2 的 antd import
import { Card, Col, Row, Statistic, Typography, Tag, Alert, Button } from 'antd';
```

- [ ] **Step 2: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/Dashboard.tsx && git commit -m "feat(frontend): add JSON and CSV export buttons to Dashboard"`
