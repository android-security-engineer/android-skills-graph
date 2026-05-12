# Node Rename & Annotation System Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为图数据库节点添加重命名（displayName）和标注（annotations）能力，支持 AI 逐步将混淆代码重命名为可读名称。

**Architecture:** 用户/AI 在前端触发重命名 → PUT /api/v1/graph/nodes/{id}/rename → GraphRepository 更新 Neo4j 节点的 displayName 属性 → 前端刷新显示新名称。节点 ID 永不变，只有 displayName 变更，因此所有边关系自动保持。annotations 用 JSON 字符串存储在节点属性中。

**Tech Stack:** Java 21, Spring Boot 3.3.5, Neo4j 5, React 19, Ant Design 5, @antv/g6 v5.1.0

**Risks:**
- Task 2 修改 GraphRepository 需要确保 Cypher 正确更新属性 → 缓解：用 SET n += 显式更新
- Task 5 修改 NodeDetail 涉及状态管理 → 缓解：使用 Ant Design Typography 的 editable 特性

---

### Task 1: 后端 — 添加 renameNode 和 annotateNode 到 GraphRepository

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 clearAll 方法前添加两个新方法）

- [ ] **Step 1: 添加 renameNode 方法 — 更新节点 displayName 属性**

文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 `clearAll()` 方法之前添加）

```java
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
```

- [ ] **Step 2: 修改 findNodeById 以返回 displayName — 确保查询结果包含新属性**

当前的 `findNodeById` 返回 `properties(n)`，这已经包含所有属性（包括新加的 displayName），无需修改。

验证编译:
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -q 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java && git commit -m "feat(store): add renameNode and annotateNode methods"`

---

### Task 2: 后端 — 添加 Rename/Annotate API 端点

**Depends on:** Task 1
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 clearGraph 方法前添加）

- [ ] **Step 1: 添加 PUT rename 和 PUT annotate 端点**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 `@DeleteMapping("/clear")` 之前添加）

```java
@PutMapping("/nodes/{id}/rename")
public ApiResponse<String> renameNode(
        @PathVariable String id,
        @RequestBody Map<String, String> body) {
    try {
        String displayName = body.get("displayName");
        if (displayName == null || displayName.isBlank()) {
            return ApiResponse.error("displayName is required");
        }
        boolean updated = repository.renameNode(id, displayName);
        if (updated) {
            return ApiResponse.ok("Renamed to: " + displayName);
        }
        return ApiResponse.error("Node not found: " + id);
    } catch (Exception e) {
        log.warn("Rename failed: {}", e.getMessage());
        return ApiResponse.error("Rename failed: " + e.getMessage());
    }
}

@PutMapping("/nodes/{id}/annotate")
public ApiResponse<String> annotateNode(
        @PathVariable String id,
        @RequestBody Map<String, String> body) {
    try {
        String key = body.get("key");
        String value = body.get("value");
        if (key == null || key.isBlank()) {
            return ApiResponse.error("key is required");
        }
        boolean updated = repository.annotateNode(id, key, value);
        if (updated) {
            return ApiResponse.ok("Annotation saved");
        }
        return ApiResponse.error("Node not found: " + id);
    } catch (Exception e) {
        log.warn("Annotation failed: {}", e.getMessage());
        return ApiResponse.error("Annotation failed: " + e.getMessage());
    }
}
```

- [ ] **Step 2: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -q 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add PUT rename and PUT annotate endpoints for graph nodes"`

---

### Task 3: 前端 — 添加 API 函数和类型更新

**Depends on:** None (可与 Task 1/2 并行)
**Files:**
- Modify: `frontend/src/types/index.ts`（添加 displayName 和 annotations 字段）
- Modify: `frontend/src/services/api.ts`（添加 renameNode 和 annotateNode 函数）

- [ ] **Step 1: 更新 GraphNode 类型 — 添加 displayName 和 annotations**

文件: `frontend/src/types/index.ts`（替换 GraphNode 接口）

```typescript
export interface GraphNode {
  id: string;
  type: string;
  layer: string;
  name: string;
  displayName?: string;
  annotations?: Record<string, string>;
  [key: string]: unknown;
}
```

- [ ] **Step 2: 添加 renameNode 和 annotateNode API 函数**

文件: `frontend/src/services/api.ts`（在文件末尾添加）

```typescript
export async function renameNode(id: string, displayName: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>(
    `/graph/nodes/${encodeURIComponent(id)}/rename`,
    { displayName }
  );
  return res.data.data;
}

export async function annotateNode(id: string, key: string, value: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>(
    `/graph/nodes/${encodeURIComponent(id)}/annotate`,
    { key, value }
  );
  return res.data.data;
}
```

- [ ] **Step 3: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add frontend/src/types/index.ts frontend/src/services/api.ts && git commit -m "feat(frontend): add displayName field and rename/annotate API functions"`

---

### Task 4: 前端 — NodeDetail 添加重命名和标注 UI

**Depends on:** Task 3
**Files:**
- Modify: `frontend/src/components/NodeDetail.tsx`（添加可编辑名称和标注区域）

- [ ] **Step 1: 重写 NodeDetail — 添加可编辑 displayName 和标注功能**

文件: `frontend/src/components/NodeDetail.tsx`

```typescript
import React, { useState, useEffect } from 'react';
import { Drawer, Descriptions, Tag, Typography, Divider, Space, Input, Button, message } from 'antd';
import { EditOutlined, SaveOutlined, PlusOutlined } from '@ant-design/icons';
import type { GraphNode } from '../types';
import { renameNode, annotateNode } from '../services/api';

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
  onRenamed?: () => void;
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
    public: 'green', private: 'red', protected: 'orange',
    static: 'blue', final: 'purple', abstract: 'cyan',
    native: 'volcano', synchronized: 'gold',
    interface: 'geekblue', synthetic: 'lime',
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
      {node.descriptor && (
        <Descriptions.Item label="Descriptor">
          <Text code copyable style={{ fontSize: 11 }}>{String(node.descriptor)}</Text>
        </Descriptions.Item>
      )}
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
      {node.signature && (
        <Descriptions.Item label="Signature">
          <Text code copyable style={{ fontSize: 11, wordBreak: 'break-all' }}>{String(node.signature)}</Text>
        </Descriptions.Item>
      )}
      {node.returnType && (
        <Descriptions.Item label="Return Type">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.returnType))}</Text>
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
    </>
  );
}

const NodeDetail: React.FC<Props> = ({ node, open, onClose, onRenamed }) => {
  const [editingName, setEditingName] = useState(false);
  const [displayNameValue, setDisplayNameValue] = useState('');
  const [saving, setSaving] = useState(false);
  const [annotationKey, setAnnotationKey] = useState('');
  const [annotationValue, setAnnotationValue] = useState('');

  useEffect(() => {
    if (node) {
      setEditingName(false);
      setDisplayNameValue(node.displayName ?? node.name ?? '');
    }
  }, [node]);

  if (!node) return null;

  const effectiveName = node.displayName || node.name || node.id;
  const shortTitle = effectiveName.includes('/') ? effectiveName.split('/').pop() || effectiveName : effectiveName;
  const hasCustomName = node.displayName && node.displayName !== node.name;

  const handleSaveName = async () => {
    if (!displayNameValue.trim()) return;
    setSaving(true);
    try {
      await renameNode(node.id, displayNameValue.trim());
      message.success('Renamed successfully');
      setEditingName(false);
      onRenamed?.();
    } catch {
      message.error('Rename failed');
    } finally {
      setSaving(false);
    }
  };

  const handleAddAnnotation = async () => {
    if (!annotationKey.trim() || !annotationValue.trim()) return;
    setSaving(true);
    try {
      await annotateNode(node.id, annotationKey.trim(), annotationValue.trim());
      message.success('Annotation added');
      setAnnotationKey('');
      setAnnotationValue('');
      onRenamed?.();
    } catch {
      message.error('Annotation failed');
    } finally {
      setSaving(false);
    }
  };

  const annotations = Object.entries(node)
    .filter(([key]) => key.startsWith('annotation_'))
    .map(([key, value]) => [key.replace('annotation_', ''), String(value)] as [string, string]);

  return (
    <Drawer
      title={
        <Space>
          <Tag color={layerColors[node.layer] ?? 'default'}>{node.layer}</Tag>
          <span style={{ color: '#1e293b', fontWeight: 600 }}>{shortTitle}</span>
          <Tag color="blue">{node.type}</Tag>
          {hasCustomName && <Tag color="green">renamed</Tag>}
        </Space>
      }
      placement="right"
      onClose={onClose}
      open={open}
      width={440}
    >
      <div style={{ marginBottom: 16 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 4 }}>
          <Text type="secondary" style={{ fontSize: 12, minWidth: 80 }}>Display Name:</Text>
          {editingName ? (
            <Space.Compact style={{ flex: 1 }}>
              <Input
                value={displayNameValue}
                onChange={(e) => setDisplayNameValue(e.target.value)}
                onPressEnter={handleSaveName}
                style={{ fontSize: 13 }}
                autoFocus
              />
              <Button type="primary" icon={<SaveOutlined />} onClick={handleSaveName} loading={saving} />
            </Space.Compact>
          ) : (
            <Space>
              <Text strong style={{ fontSize: 13 }}>{effectiveName}</Text>
              <Button type="text" size="small" icon={<EditOutlined />} onClick={() => setEditingName(true)} />
            </Space>
          )}
        </div>
        {hasCustomName && (
          <Text type="secondary" style={{ fontSize: 11 }}>Original: {node.name}</Text>
        )}
      </div>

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
              .filter(([key]) => !['id', 'type', 'layer', 'name', 'displayName'].includes(key) && !key.startsWith('annotation_'))
              .map(([key, value]) => (
                <Descriptions.Item key={key} label={key}>
                  <Text style={{ fontSize: 12 }}>{String(value)}</Text>
                </Descriptions.Item>
              ))}
          </Descriptions>
        </>
      )}

      <Divider orientation="left" style={{ fontSize: 13 }}>Annotations</Divider>

      {annotations.length > 0 && (
        <Descriptions column={1} size="small" bordered style={{ marginBottom: 12 }}>
          {annotations.map(([key, value]) => (
            <Descriptions.Item key={key} label={key}>
              <Text style={{ fontSize: 12 }}>{value}</Text>
            </Descriptions.Item>
          ))}
        </Descriptions>
      )}

      <Space.Compact style={{ width: '100%' }}>
        <Input
          placeholder="Key"
          value={annotationKey}
          onChange={(e) => setAnnotationKey(e.target.value)}
          style={{ width: '30%' }}
        />
        <Input
          placeholder="Value"
          value={annotationValue}
          onChange={(e) => setAnnotationValue(e.target.value)}
          style={{ flex: 1 }}
        />
        <Button
          type="primary"
          icon={<PlusOutlined />}
          onClick={handleAddAnnotation}
          loading={saving}
          disabled={!annotationKey.trim() || !annotationValue.trim()}
        >
          Add
        </Button>
      </Space.Compact>
    </Drawer>
  );
};

export default NodeDetail;
```

- [ ] **Step 2: 验证编译和构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add frontend/src/components/NodeDetail.tsx && git commit -m "feat(ui): add inline rename and annotation UI to NodeDetail"`

---

### Task 5: 全流程验证 — 重启后端，测试 rename API，确保前端无白屏

**Depends on:** Task 1, Task 2, Task 3, Task 4
**Files:** None

- [ ] **Step 1: 完整重建并启动后端**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn clean install -q -DskipTests && kill $(lsof -ti :43230) 2>/dev/null; nohup mvn spring-boot:run -pl web-server -q > /tmp/codegraph-backend.log 2>&1 &`
Expected:
  - 后端在 43230 启动成功

- [ ] **Step 2: 测试 rename API**
Run: `curl -s -X PUT http://localhost:43230/api/v1/graph/nodes/SmaliMethod:smali:Lorg/commonmark/renderer/html/HtmlRenderer;->-%%Nest%%\$fgetattributeProviderFactories-%%Nest%%\$fgetattributeProviderFactories(Lorg/commonmark/renderer/html/HtmlRenderer;)Ljava/util/List;/rename -H "Content-Type: application/json" -d '{"displayName":"getAttributeProviderFactories"}'`
Expected:
  - Output contains: "Renamed to"

- [ ] **Step 3: 验证 displayName 已存储**
Run: `curl -s "http://localhost:43230/api/v1/graph/nodes/SmaliMethod:smali:Lorg/commonmark/renderer/html/HtmlRenderer;->-%%Nest%%\$fgetattributeProviderFactories-%%Nest%%\$fgetattributeProviderFactories(Lorg/commonmark/renderer/html/HtmlRenderer;)Ljava/util/List;" | python3 -c "import sys,json; d=json.load(sys.stdin)['data']; print('displayName:', d.get('displayName')); print('name:', d.get('name'))"`
Expected:
  - displayName shows the new name
  - name still shows the original

- [ ] **Step 4: 验证前端无白屏**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit && npx vite build 2>&1 | tail -3`
Expected:
  - Exit code: 0
  - Output contains: "built in"
