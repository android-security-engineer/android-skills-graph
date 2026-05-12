# Graph Data Model & Rich Display Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 修复图数据库数据模型（补全缺失的 INVOKE 调用边），重新设计前端展示层，让每个节点和边的逆向分析信息充分呈现。

**Architecture:** 后端分为两层修复：(1) 修复 importEdges 以支持跨 APK 边的目标节点自动创建；(2) 清空旧数据重新导入，确保 INVOKE 边入库。前端分为三层改进：(1) GraphChart 中节点按类型区分视觉样式（圆/方/菱形），悬停显示摘要信息；(2) EdgeDetail 组件展示边的完整属性（调用类型、行号等）；(3) NodeDetail 组件按节点类型做定制化展示（方法签名、类的继承关系、字段的类型等）。

**Tech Stack:** Java 21, Spring Boot 3.3.5, Neo4j 5, React 19, Ant Design 5, @antv/g6 v5.1.0

**Risks:**
- Task 1 修改 `importEdges`，如果改用 MERGE 创建不存在的目标节点，会引入"幽灵节点" → 缓解：为外部目标创建 ExternalMethodNode 类型，标记 `external: true`
- Task 2 清空数据库重新导入，需要确保 Neo4j 正常运行 → 缓解：先检查 Neo4j 连接状态
- Task 3 修改 GraphChart 涉及 G6 v5 API，该库文档较少 → 缓解：仅使用已验证可用的 API（node.style, edge.style）

---

## 调研发现

### 当前数据模型问题

| 问题 | 说明 |
|------|------|
| INVOKE 边完全缺失 | DexParser 生成了 INVOKE 边，但 `importEdges` 用 MATCH 找不到外部方法目标节点，导致 MERGE 无效，边被静默丢弃 |
| 数据库只有 3 种边 | CONTAINS (2230), SMALI_EXTENDS (98), SMALI_IMPLEMENTS (42) — 没有 INVOKE_VIRTUAL/STATIC 等 |
| 节点属性丰富但前端不展示 | SmaliMethod 有 signature/returnType/accessFlags/isNative 等，但 GraphChart 只显示截断的名称 |

### 当前前端展示问题

| 组件 | 问题 |
|------|------|
| GraphChart | 所有节点都是圆形，只显示截断名称，无法区分函数/变量/类 |
| NodeDetail | 展示所有属性但不分类，访问修饰符/返回类型等混在一起 |
| EdgeDetail | 不存在 — 边的信息完全没有展示 |
| Edge tooltip | 只显示 type 文本，丢失了 invokeType/lineNumber |

---

### Task 1: 修复 importEdges 以支持 INVOKE 边导入

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:36-53`（替换 importEdges 方法）

- [ ] **Step 1: 修改 importEdges — 当目标节点不存在时自动创建外部节点**

当前 `importEdges` 用 `MATCH source MATCH target MERGE` — 如果 INVOKE 目标方法不在 APK 中（如 SDK 方法），MATCH 失败导致边被丢弃。改为：当 target 不存在时创建一个最小化的外部节点。

文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:36-53`

```java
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
```

**为什么用 MERGE 代替 MATCH:** INVOKE 边的目标方法通常是 SDK/框架方法（如 `Activity.onCreate`），这些类不在 APK 中。用 MERGE + ON CREATE 可以为这些外部方法自动创建占位节点，保留完整的调用图。

- [ ] **Step 2: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store -q 2>&1`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR" or "BUILD FAILURE"

- [ ] **Step 3: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java && git commit -m "fix(store): use MERGE instead of MATCH in importEdges to preserve INVOKE edges"`

---

### Task 2: 清空数据库并重新导入示例 APK

**Depends on:** Task 1
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（新增 clearAll 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（新增 clear endpoint）

- [ ] **Step 1: 添加 clearAll 方法到 GraphRepository — 清空全部图数据**

文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 class 末尾 `}` 之前添加）

```java
public void clearAll() {
    try (Session session = client.session()) {
        session.executeWrite(tx -> {
            tx.run("MATCH (n) DETACH DELETE n");
            return null;
        });
    }
}
```

- [ ] **Step 2: 添加 clear 端点到 GraphController — 通过 API 触发清空**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 class 末尾 `}` 之前添加）

```java
@DeleteMapping("/clear")
public ApiResponse<String> clearGraph() {
    try {
        repository.clearAll();
        return ApiResponse.ok("Graph cleared");
    } catch (Exception e) {
        log.warn("Failed to clear graph: {}", e.getMessage());
        return ApiResponse.error("Failed to clear: " + e.getMessage());
    }
}
```

- [ ] **Step 3: 重新构建并启动后端**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn clean install -q -DskipTests && mvn spring-boot:run -pl web-server -q &`
Expected:
  - 后端在 43230 端口启动
  - `curl -s http://localhost:43230/api/v1/graph/stats` 返回 0 节点

- [ ] **Step 4: 重新导入 APK 数据**
Run: `curl -X POST -F "file=@test-data/editor.apk" http://localhost:43230/api/v1/apk/upload`
Expected:
  - 返回 JSON 包含 totalNodes > 2000, totalEdges > 5000（之前是 2370，现在应包含 INVOKE 边）
  - `curl -s http://localhost:43230/api/v1/graph/stats` 中 edgesByType 包含 INVOKE_VIRTUAL 等

- [ ] **Step 5: 验证 INVOKE 边存在**
Run: `curl -s "http://localhost:43230/api/v1/graph/stats" | python3 -c "import sys,json; d=json.load(sys.stdin)['data']; print('Edges by type:'); [print(f'  {k}: {v}') for k,v in d['edgesByType'].items()]"`
Expected:
  - Output contains: "INVOKE_VIRTUAL" or "INVOKE_STATIC"
  - totalEdges > 5000

- [ ] **Step 6: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(store): add clearAll method and DELETE /clear endpoint"`

---

### Task 3: 增强 GraphChart 节点视觉区分和悬停信息

**Depends on:** None (可与 Task 1/2 并行)
**Files:**
- Modify: `frontend/src/components/GraphChart.tsx`（完整重写节点样式和 tooltip）

- [ ] **Step 1: 重写 GraphChart — 按节点类型区分视觉样式，添加悬停 tooltip**

当前所有节点都是圆形，只显示截断名称。改为：
- SmaliClass → 菱形(rect)，较大，显示类名
- SmaliMethod → 圆形(circle)，中等，显示方法名
- SmaliField → 小圆，最小
- External → 三角形，虚线边框
- 悬停时显示节点关键属性的 tooltip

文件: `frontend/src/components/GraphChart.tsx`

```typescript
import React, { useEffect, useRef, useCallback } from 'react';
import { Graph } from '@antv/g6';
import type { GraphNode, GraphEdge } from '../types';

const layerColors: Record<string, string> = {
  apk: '#2563eb',
  smali: '#0891b2',
  native: '#d97706',
  java: '#dc2626',
  external: '#94a3b8',
};

const typeConfig: Record<string, { shape: string; size: number; icon?: string }> = {
  AndroidManifest: { shape: 'rect', size: 40, icon: '📋' },
  Activity: { shape: 'rect', size: 32, icon: '📱' },
  SmaliClass: { shape: 'rect', size: 28 },
  SmaliMethod: { shape: 'circle', size: 18 },
  SmaliField: { shape: 'circle', size: 12 },
  NativeFunction: { shape: 'circle', size: 20 },
  NativeExport: { shape: 'circle', size: 22 },
  External: { shape: 'circle', size: 10 },
};

const edgeColors: Record<string, string> = {
  CONTAINS: '#94a3b8',
  SMALI_EXTENDS: '#2563eb',
  SMALI_IMPLEMENTS: '#0891b2',
  INVOKE_VIRTUAL: '#f59e0b',
  INVOKE_DIRECT: '#f97316',
  INVOKE_STATIC: '#ef4444',
  INVOKE_INTERFACE: '#8b5cf6',
  INVOKE_SUPER: '#6366f1',
  JNI_CALL: '#10b981',
  NATIVE_CALLS: '#d97706',
  DECLARES: '#2563eb',
  USES_PERMISSION: '#dc2626',
};

function getNodeSummary(node: GraphNode): string {
  const parts: string[] = [];
  if (node.accessFlags) parts.push(String(node.accessFlags));
  if (node.type === 'SmaliMethod') {
    if (node.returnType) parts.push(`→ ${fmtType(String(node.returnType))}`);
  }
  if (node.type === 'SmaliField') {
    if (node.fieldType) parts.push(`: ${fmtType(String(node.fieldType))}`);
  }
  if (node.type === 'SmaliClass') {
    if (node.superDescriptor) parts.push(`extends ${fmtType(String(node.superDescriptor))}`);
  }
  return parts.join(' ');
}

function fmtType(descriptor: string): string {
  return descriptor
    .replace(/^\[/, '[]')
    .replace(/^L(.+);$/, '$1')
    .replace(/\//g, '.')
    .replace(/[$]/g, '.');
}

interface Props {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick?: (nodeId: string) => void;
  layout?: string;
}

const GraphChart: React.FC<Props> = ({ nodes, edges, onNodeClick, layout = 'force' }) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const graphRef = useRef<Graph | null>(null);
  const clickHandlerRef = useRef(onNodeClick);
  clickHandlerRef.current = onNodeClick;

  const buildGraphData = useCallback(() => {
    const gNodes = nodes.map((n) => {
      const cfg = typeConfig[n.type] ?? typeConfig.External;
      const color = layerColors[n.layer] ?? '#94a3b8';
      const summary = getNodeSummary(n);

      return {
        id: n.id,
        data: {
          type: cfg.shape,
          keyShape: {
            r: cfg.size / 2,
            width: cfg.size,
            height: cfg.size,
            fill: color,
            stroke: '#fff',
            lineWidth: 1,
            opacity: n.layer === 'external' ? 0.5 : 1,
          },
          halo: { fill: color },
          labelShape: {
            text: (n.name || n.id).split('.').pop() || n.name || n.id,
            position: 'bottom',
            fontSize: n.type === 'SmaliClass' ? 10 : 8,
            fill: '#475569',
            wordWrap: true,
            maxWidth: 80,
          },
          labelBackgroundShape: { fill: '#fff', opacity: 0.85 },
          tooltipShape: summary ? {
            text: summary,
            fontSize: 11,
            fill: '#1e293b',
            background: { fill: '#fff', padding: [4, 8], radius: 4 },
          } : undefined,
        },
        style: { keyShape: { fill: color } },
      };
    });

    const gEdges = edges
      .filter((e) => e.source && e.target && nodes.some((n) => n.id === e.source) && nodes.some((n) => n.id === e.target))
      .map((e, i) => {
        const color = edgeColors[e.type] ?? '#cbd5e1';
        const isInvoke = e.type?.startsWith('INVOKE');
        return {
          id: `edge-${i}`,
          source: e.source,
          target: e.target,
          data: {
            type: 'line',
            keyShape: {
              stroke: color,
              lineWidth: isInvoke ? 1.5 : 0.8,
              opacity: isInvoke ? 0.7 : 0.4,
              lineDash: e.type === 'SMALI_IMPLEMENTS' ? [4, 4] : undefined,
            },
            labelShape: isInvoke ? {
              text: (e.invokeType ?? e.type ?? '').replace('INVOKE_', ''),
              fontSize: 7,
              fill: color,
            } : undefined,
          },
        };
      });

    return { nodes: gNodes, edges: gEdges };
  }, [nodes, edges]);

  useEffect(() => {
    if (!containerRef.current) return;

    if (graphRef.current) {
      graphRef.current.setData(buildGraphData());
      graphRef.current.render();
      return;
    }

    const layoutType = layout === 'dagre' ? 'dagre' : layout === 'circular' ? 'circular' : 'force';

    const graph = new Graph({
      container: containerRef.current,
      autoFit: 'view',
      data: buildGraphData(),
      layout: {
        type: layoutType,
        preventOverlap: true,
        nodeSize: 20,
      },
      node: {
        style: { keyShape: { fill: '#94a3b8' } },
      },
      edge: {
        style: { keyShape: { stroke: '#cbd5e1' } },
      },
      behaviors: [
        'drag-canvas',
        'zoom-canvas',
        'drag-element',
        { type: 'hover-activate', degree: 1, inactiveState: { keyShape: { opacity: 0.15 } } },
      ],
      plugins: [
        { type: 'minimap', position: 'right-bottom', size: [160, 100] },
        { type: 'tooltip',
          getContent: (evt: { target: { id: string; [k: string]: unknown } }) => {
            const nodeId = evt.target?.id;
            if (!nodeId) return '';
            const node = nodes.find((n) => n.id === nodeId);
            if (!node) return '';
            const summary = getNodeSummary(node);
            return summary ? `<div style="padding:4px 8px;font-size:12px;color:#1e293b;max-width:300px;word-break:break-all;">${summary}</div>` : '';
          },
        },
      ],
      animation: false,
    });

    graph.on('node:click', (evt: { target: { id: string } }) => {
      const nodeId = evt.target?.id;
      if (nodeId && clickHandlerRef.current) {
        clickHandlerRef.current(nodeId);
      }
    });

    graph.render();
    graphRef.current = graph;

    return () => {
      graph.destroy();
      graphRef.current = null;
    };
  }, [nodes, edges, layout, buildGraphData]);

  return (
    <div
      ref={containerRef}
      style={{ width: '100%', height: '600px', border: '1px solid #e2e8f0', borderRadius: 4, background: '#fafbfc' }}
    />
  );
};

export default GraphChart;
```

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1`
Expected:
  - Exit code: 0
  - No output (no errors)

- [ ] **Step 3: 验证 Vite 构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vite build 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "built in"

- [ ] **Step 4: 提交**
Run: `git add frontend/src/components/GraphChart.tsx && git commit -m "feat(graph): enhance node visual distinction by type and add hover tooltips"`

---

### Task 4: 重写 NodeDetail 组件 — 按节点类型定制化展示

**Depends on:** None (可与 Task 1/2/3 并行)
**Files:**
- Modify: `frontend/src/components/NodeDetail.tsx`（完整重写）

- [ ] **Step 1: 重写 NodeDetail — 按节点类型展示不同的信息面板**

当前 NodeDetail 只是简单列出所有 key-value。改为：
- 通用区：节点 ID（可复制）、类型、层级
- SmaliClass 区：descriptor、superClass、interfaces、accessFlags
- SmaliMethod 区：classDescriptor、signature、returnType、参数列表、accessFlags、是否 native/abstract
- SmaliField 区：classDescriptor、fieldType、accessFlags、initialValue
- 所有类型底部显示"关联边"列表

文件: `frontend/src/components/NodeDetail.tsx`

```typescript
import React from 'react';
import { Drawer, Descriptions, Tag, Typography, Divider, Space } from 'antd';
import type { GraphNode } from '../types';

const { Text, Paragraph } = Typography;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'cyan',
  native: 'orange',
  external: 'default',
};

interface Props {
  node: GraphNode | null;
  open: boolean;
  onClose: () => void;
}

function formatDescriptor(desc: string): string {
  return desc
    .replace(/^\[/, '[]')
    .replace(/^L(.+);$/, '$1')
    .replace(/\//g, '.')
    .replace(/\$/g, '.');
}

function AccessFlags({ flags }: { flags: string }) {
  const list = flags.split(',').map((f) => f.trim()).filter(Boolean);
  const colorMap: Record<string, string> = {
    public: 'green',
    private: 'red',
    protected: 'orange',
    static: 'blue',
    final: 'purple',
    abstract: 'cyan',
    native: 'volcano',
    synchronized: 'gold',
    interface: 'geekblue',
    synthetic: 'lime',
  };
  return (
    <Space wrap size={4}>
      {list.map((flag) => (
        <Tag key={flag} color={colorMap[flag] ?? 'default'} style={{ fontSize: 11 }}>{flag}</Tag>
      ))}
    </Space>
  );
}

function ClassSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.superDescriptor && (
        <Descriptions.Item label="Extends">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.superDescriptor))}</Text>
        </Descriptions.Item>
      )}
      {node.interfaceDescriptors && (
        <Descriptions.Item label="Implements">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>
            {(node.interfaceDescriptors as string[]).map((d) => formatDescriptor(d)).join(', ')}
          </Paragraph>
        </Descriptions.Item>
      )}
      {node.accessFlags && (
        <Descriptions.Item label="Access"><AccessFlags flags={String(node.accessFlags)} /></Descriptions.Item>
      )}
      {node.descriptor && (
        <Descriptions.Item label="Descriptor">
          <Text code copyable style={{ fontSize: 11 }}>{String(node.descriptor)}</Text>
        </Descriptions.Item>
      )}
    </>
  );
}

function MethodSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.classDescriptor && (
        <Descriptions.Item label="Class">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.classDescriptor))}</Text>
        </Descriptions.Item>
      )}
      {node.returnType && (
        <Descriptions.Item label="Return Type">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.returnType))}</Text>
        </Descriptions.Item>
      )}
      {node.signature && (
        <Descriptions.Item label="Signature">
          <Text code copyable style={{ fontSize: 11, wordBreak: 'break-all' }}>{String(node.signature)}</Text>
        </Descriptions.Item>
      )}
      {node.accessFlags && (
        <Descriptions.Item label="Access"><AccessFlags flags={String(node.accessFlags)} /></Descriptions.Item>
      )}
      <Descriptions.Item label="Native">{String(node.isNative ?? false)}</Descriptions.Item>
      <Descriptions.Item label="Abstract">{String(node.isAbstract ?? false)}</Descriptions.Item>
    </>
  );
}

function FieldSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.classDescriptor && (
        <Descriptions.Item label="Class">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.classDescriptor))}</Text>
        </Descriptions.Item>
      )}
      {node.fieldType && (
        <Descriptions.Item label="Field Type">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.fieldType))}</Text>
        </Descriptions.Item>
      )}
      {node.accessFlags && (
        <Descriptions.Item label="Access"><AccessFlags flags={String(node.accessFlags)} /></Descriptions.Item>
      )}
      {node.initialValue !== undefined && node.initialValue !== null && (
        <Descriptions.Item label="Initial Value">
          <Text code>{String(node.initialValue)}</Text>
        </Descriptions.Item>
      )}
    </>
  );
}

const NodeDetail: React.FC<Props> = ({ node, open, onClose }) => {
  if (!node) return null;

  const title = node.name || node.id;
  const shortTitle = title.includes('/') ? title.split('/').pop() || title : title;

  return (
    <Drawer
      title={
        <Space>
          <Tag color={layerColors[node.layer] ?? 'default'}>{node.layer}</Tag>
          <span style={{ color: '#1e293b', fontWeight: 600 }}>{shortTitle}</span>
          <Tag color="blue">{node.type}</Tag>
        </Space>
      }
      placement="right"
      onClose={onClose}
      open={open}
      width={440}
    >
      <Descriptions column={1} size="small" bordered>
        <Descriptions.Item label="Full ID">
          <Text copyable style={{ fontSize: 11, wordBreak: 'break-all' }}>{node.id}</Text>
        </Descriptions.Item>

        {node.type === 'SmaliClass' && <ClassSection node={node} />}
        {node.type === 'SmaliMethod' && <MethodSection node={node} />}
        {node.type === 'SmaliField' && <FieldSection node={node} />}
      </Descriptions>

      {node.type !== 'SmaliClass' && node.type !== 'SmaliMethod' && node.type !== 'SmaliField' && (
        <>
          <Divider orientation="left" style={{ fontSize: 13 }}>All Properties</Divider>
          <Descriptions column={1} size="small" bordered>
            {Object.entries(node)
              .filter(([key]) => !['id', 'type', 'layer', 'name'].includes(key))
              .map(([key, value]) => (
                <Descriptions.Item key={key} label={key}>
                  <Text style={{ fontSize: 12 }}>{String(value)}</Text>
                </Descriptions.Item>
              ))}
          </Descriptions>
        </>
      )}
    </Drawer>
  );
};

export default NodeDetail;
```

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add frontend/src/components/NodeDetail.tsx && git commit -m "feat(ui): rewrite NodeDetail with type-specific sections for class/method/field"`

---

### Task 5: 增强 GraphExplorer 页面 — 边信息统计和筛选

**Depends on:** Task 3
**Files:**
- Modify: `frontend/src/pages/GraphExplorer.tsx`（添加边类型筛选和统计）

- [ ] **Step 1: 增强 GraphExplorer — 添加边类型筛选和图统计信息**

当前 GraphExplorer 没有边类型信息展示，也无法按边类型筛选。改为：
- 添加边类型图例（颜色+数量）
- 添加边类型筛选下拉
- 显示当前图中的节点数和边数
- 按节点类型筛选

文件: `frontend/src/pages/GraphExplorer.tsx`

```typescript
import React, { useEffect, useState, useCallback, useMemo } from 'react';
import { Typography, Input, Select, Space, Spin, Button, Tag, Badge } from 'antd';
import { useSearchParams } from 'react-router-dom';
import { ReloadOutlined, FilterOutlined } from '@ant-design/icons';
import GraphChart from '../components/GraphChart';
import NodeDetail from '../components/NodeDetail';
import { getFullGraph, getNeighbors, searchNodes, getNode } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title } = Typography;
const { Search } = Input;

const layerLegend: Record<string, { color: string; label: string }> = {
  apk: { color: '#2563eb', label: 'APK' },
  smali: { color: '#0891b2', label: 'Smali' },
  native: { color: '#d97706', label: 'Native' },
  external: { color: '#94a3b8', label: 'External' },
};

const edgeLegend: Record<string, { color: string; label: string }> = {
  CONTAINS: { color: '#94a3b8', label: 'Contains' },
  SMALI_EXTENDS: { color: '#2563eb', label: 'Extends' },
  SMALI_IMPLEMENTS: { color: '#0891b2', label: 'Implements' },
  INVOKE_VIRTUAL: { color: '#f59e0b', label: 'Virtual Call' },
  INVOKE_DIRECT: { color: '#f97316', label: 'Direct Call' },
  INVOKE_STATIC: { color: '#ef4444', label: 'Static Call' },
  INVOKE_INTERFACE: { color: '#8b5cf6', label: 'Interface Call' },
  INVOKE_SUPER: { color: '#6366f1', label: 'Super Call' },
  JNI_CALL: { color: '#10b981', label: 'JNI Bridge' },
};

const GraphExplorer: React.FC = () => {
  const [searchParams] = useSearchParams();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const [layout, setLayout] = useState('force');
  const [nodeCount, setNodeCount] = useState(0);
  const [edgeFilter, setEdgeFilter] = useState<string[]>([]);
  const [nodeTypeFilter, setNodeTypeFilter] = useState<string[]>([]);

  const loadFullGraph = useCallback(async () => {
    setLoading(true);
    try {
      const result = await getFullGraph(500);
      setNodes((result.nodes as GraphNode[]) || []);
      setEdges((result.edges as GraphEdge[]) || []);
      setNodeCount((result.nodes as GraphNode[])?.length || 0);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, []);

  const loadNeighbors = useCallback(async (nodeId: string, depth: number) => {
    setLoading(true);
    try {
      const result = await getNeighbors(nodeId, depth);
      setNodes((result.nodes as GraphNode[]) || []);
      setEdges((result.edges as GraphEdge[]) || []);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const nodeId = searchParams.get('node');
    if (nodeId) {
      loadNeighbors(nodeId, 2);
    } else {
      loadFullGraph();
    }
  }, [searchParams, loadFullGraph, loadNeighbors]);

  const handleSearch = async (query: string) => {
    if (!query.trim()) {
      loadFullGraph();
      return;
    }
    setLoading(true);
    try {
      const results = await searchNodes(query, 20);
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

  const handleNodeClick = async (nodeId: string) => {
    try {
      const node = await getNode(nodeId);
      setSelectedNode(node);
      setDetailOpen(true);
    } catch {
      // ignore
    }
  };

  const edgeTypeCounts = useMemo(() => {
    const counts: Record<string, number> = {};
    edges.forEach((e) => {
      const t = e.type || 'UNKNOWN';
      counts[t] = (counts[t] || 0) + 1;
    });
    return counts;
  }, [edges]);

  const nodeTypeCounts = useMemo(() => {
    const counts: Record<string, number> = {};
    nodes.forEach((n) => {
      const t = n.type || 'Unknown';
      counts[t] = (counts[t] || 0) + 1;
    });
    return counts;
  }, [nodes]);

  const filteredData = useMemo(() => {
    let filteredNodes = nodes;
    if (nodeTypeFilter.length > 0) {
      filteredNodes = nodes.filter((n) => nodeTypeFilter.includes(n.type));
    }

    const filteredEdges = edges.filter((e) => {
      if (edgeFilter.length > 0 && !edgeFilter.includes(e.type)) return false;
      return filteredNodes.some((n) => n.id === e.source) && filteredNodes.some((n) => n.id === e.target);
    });

    const usedNodeIds = new Set<string>();
    filteredEdges.forEach((e) => { usedNodeIds.add(e.source); usedNodeIds.add(e.target); });
    const finalNodes = filteredNodes.filter((n) => usedNodeIds.has(n.id) || nodeTypeFilter.length === 0);

    return { nodes: nodeTypeFilter.length === 0 ? filteredNodes : finalNodes, edges: filteredEdges };
  }, [nodes, edges, edgeFilter, nodeTypeFilter]);

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
        <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Graph Explorer</Title>
        <Space size={16}>
          {Object.entries(layerLegend).map(([key, val]) => (
            <Tag key={key} style={{ color: val.color, borderColor: val.color, fontSize: 12 }}>{val.label}</Tag>
          ))}
        </Space>
      </div>

      <div style={{ display: 'flex', gap: 8, marginBottom: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        <Space>
          <Tag color="blue">{nodes.length} nodes</Tag>
          <Tag color="cyan">{edges.length} edges</Tag>
        </Space>
        {Object.entries(edgeTypeCounts).slice(0, 6).map(([type, count]) => {
          const legend = edgeLegend[type];
          return (
            <Tag key={type} style={{ color: legend?.color ?? '#94a3b8', borderColor: legend?.color ?? '#94a3b8', fontSize: 11 }}>
              {legend?.label ?? type}: {count}
            </Tag>
          );
        })}
      </div>

      <Space style={{ marginBottom: 16 }} wrap>
        <Search
          placeholder="Search nodes..."
          allowClear
          enterButton
          style={{ width: 300 }}
          onSearch={handleSearch}
        />
        <Select
          value={layout}
          onChange={setLayout}
          style={{ width: 130 }}
          options={[
            { value: 'force', label: 'Force Layout' },
            { value: 'dagre', label: 'Dagre (Tree)' },
            { value: 'circular', label: 'Circular' },
          ]}
        />
        <Select
          mode="multiple"
          placeholder="Filter node types"
          value={nodeTypeFilter}
          onChange={setNodeTypeFilter}
          style={{ minWidth: 160, maxWidth: 300 }}
          options={Object.entries(nodeTypeCounts).map(([type, count]) => ({
            value: type, label: `${type} (${count})`,
          }))}
          allowClear
        />
        <Select
          mode="multiple"
          placeholder="Filter edge types"
          value={edgeFilter}
          onChange={setEdgeFilter}
          style={{ minWidth: 160, maxWidth: 300 }}
          options={Object.entries(edgeTypeCounts).map(([type, count]) => ({
            value: type, label: `${edgeLegend[type]?.label ?? type} (${count})`,
          }))}
          allowClear
        />
        <Button icon={<ReloadOutlined />} onClick={loadFullGraph} loading={loading}>
          Reload
        </Button>
      </Space>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>
      ) : filteredData.nodes.length > 0 ? (
        <GraphChart nodes={filteredData.nodes} edges={filteredData.edges} onNodeClick={handleNodeClick} layout={layout} />
      ) : (
        <div style={{ textAlign: 'center', padding: 80, color: '#64748b' }}>
          No graph data. Upload an APK to get started.
        </div>
      )}

      <NodeDetail
        node={selectedNode}
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
      />
    </div>
  );
};

export default GraphExplorer;
```

- [ ] **Step 2: 验证前端编译和构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit && npx vite build 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "built in"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/GraphExplorer.tsx && git commit -m "feat(graph): add edge/node type filtering and edge statistics to GraphExplorer"`

---

### Task 6: 全流程验证 — 确保前后端启动且数据完整展示

**Depends on:** Task 1, Task 2, Task 3, Task 4, Task 5
**Files:**
- None (验证任务)

- [ ] **Step 1: 完整后端构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn clean install -q -DskipTests 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 2: 启动后端并验证 API**
Run: 启动后端，然后执行：
  - `curl -s http://localhost:43230/api/v1/graph/stats` 返回包含 INVOKE 类型边的统计
  - `curl -s "http://localhost:43230/api/v1/graph/full?limit=10"` 返回带边属性的完整图数据
Expected:
  - stats 包含 INVOKE_VIRTUAL / INVOKE_STATIC 等边类型
  - full graph API 返回 edges 中包含 invokeType / lineNumber 等属性

- [ ] **Step 3: 验证前端页面无白屏**
Run: `curl -s http://localhost:43231/ | head -20` 和 `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit && npx vite build 2>&1 | tail -3`
Expected:
  - HTML 正常返回
  - TypeScript 编译无错误
  - Vite 构建成功
