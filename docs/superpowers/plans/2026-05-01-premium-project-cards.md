# Premium Project Cards Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 将项目列表页的卡片从基础布局升级为精美设计，增加节点类型分布、层级标签、相对时间等丰富信息展示。

**Architecture:** 后端在 `listProjects` API 中聚合每个项目的节点类型统计（nodesByType）和层级列表（layers），前端创建独立 `ProjectCard` 组件，使用渐变头部、微型分布条、层级标签等视觉元素呈现。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5, React 19, Ant Design 6, TypeScript 5

**Risks:**
- Neo4j 无项目数据时需优雅降级 → 缓解：空项目列表已在现有代码中处理
- 三个聚合查询在大数据量下可能较慢 → 缓解：项目数量通常 <100，查询效率可接受

---

### Task 1: Backend — Enrich listProjects API with type/layer stats

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:34-45`（替换 listProjects 方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/ProjectController.java:23-29`（调用新方法）

- [ ] **Step 1: 修改 GraphRepository.listProjects 以聚合节点类型和层级统计**

替换 `GraphRepository.java:34-45` 的 `listProjects` 方法：

```java
public List<Map<String, Object>> listProjects() {
    try (Session session = client.session()) {
        // 1. Fetch all projects
        List<Map<String, Object>> projects = session.executeRead(tx -> {
            var result = tx.run("MATCH (p:Project) RETURN properties(p) AS props ORDER BY p.createdAt DESC");
            List<Map<String, Object>> list = new ArrayList<>();
            while (result.hasNext()) {
                list.add(new LinkedHashMap<>(result.next().get("props").asMap()));
            }
            return list;
        });

        // 2. Get node type counts grouped by projectId
        Map<String, List<Map<String, Object>>> typeCounts = new LinkedHashMap<>();
        session.executeRead(tx -> {
            var result = tx.run(
                "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL " +
                "RETURN n.projectId AS pid, n.type AS type, count(*) AS cnt ORDER BY pid, cnt DESC"
            );
            while (result.hasNext()) {
                Record r = result.next();
                String pid = r.get("pid").asString();
                typeCounts.computeIfAbsent(pid, k -> new ArrayList<>()).add(
                    Map.of("type", (Object) r.get("type").asString(), "count", (Object) r.get("cnt").asLong())
                );
            }
            return null;
        });

        // 3. Get distinct layers grouped by projectId
        Map<String, List<String>> layerMap = new LinkedHashMap<>();
        session.executeRead(tx -> {
            var result = tx.run(
                "MATCH (n:CodeNode) WHERE n.projectId IS NOT NULL " +
                "RETURN n.projectId AS pid, collect(DISTINCT n.layer) AS layers"
            );
            while (result.hasNext()) {
                Record r = result.next();
                String pid = r.get("pid").asString();
                layerMap.put(pid, r.get("layers").asList(v -> v.asString()));
            }
            return null;
        });

        // 4. Merge stats into project maps
        for (Map<String, Object> project : projects) {
            String pid = String.valueOf(project.get("id"));
            project.put("nodesByType", typeCounts.getOrDefault(pid, List.of()));
            project.put("layers", layerMap.getOrDefault(pid, List.of()));
        }

        return projects;
    }
}
```

- [ ] **Step 2: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store,web-server -DskipTests -q 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR" or "COMPILATION ERROR"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java && git commit -m "feat(api): enrich listProjects with node type breakdown and layer stats"`

---

### Task 2: Frontend — Update types and create premium ProjectCard component

**Depends on:** Task 1
**Files:**
- Modify: `frontend/src/types/index.ts:45-52`（扩展 Project 类型）
- Create: `frontend/src/components/ProjectCard.tsx`

- [ ] **Step 1: 扩展 Project 类型 — 添加 nodesByType 和 layers 字段**

替换 `frontend/src/types/index.ts:45-52`：

```typescript
export interface NodeTypeStat {
  type: string;
  count: number;
}

export interface Project {
  id: string;
  name: string;
  apkName: string;
  createdAt: string;
  nodeCount: number;
  edgeCount: number;
  nodesByType?: NodeTypeStat[];
  layers?: string[];
}
```

- [ ] **Step 2: 创建 ProjectCard 组件 — 精美项目卡片**

```typescript
// frontend/src/components/ProjectCard.tsx
import React from 'react';
import { Card, Tag, Tooltip, Button, Progress } from 'antd';
import {
  DeleteOutlined,
  FileZipOutlined,
  NodeIndexOutlined,
  ApartmentOutlined,
  AppstoreOutlined,
  CodeOutlined,
  BugOutlined,
  ClockCircleOutlined,
} from '@ant-design/icons';
import type { Project } from '../types';

const GRADIENT_HEADER: React.CSSProperties = {
  height: 6,
  background: 'linear-gradient(135deg, #3b82f6 0%, #8b5cf6 50%, #06b6d4 100%)',
  borderRadius: '8px 8px 0 0',
};

const LAYER_COLORS: Record<string, string> = {
  dex: '#3b82f6',
  native: '#8b5cf6',
  manifest: '#10b981',
  smali: '#3b82f6',
  external: '#6b7280',
};

const TYPE_COLORS: Record<string, string> = {
  SmaliMethod: '#3b82f6',
  SmaliClass: '#6366f1',
  SmaliField: '#06b6d4',
  NativeExport: '#8b5cf6',
  NativeImport: '#a78bfa',
  ManifestEntry: '#10b981',
  StringConst: '#f59e0b',
  IntentFilter: '#ef4444',
};

function relativeTime(iso: string): string {
  try {
    const diff = Date.now() - new Date(iso).getTime();
    const mins = Math.floor(diff / 60000);
    if (mins < 1) return 'just now';
    if (mins < 60) return `${mins}m ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours}h ago`;
    const days = Math.floor(hours / 24);
    if (days < 30) return `${days}d ago`;
    const months = Math.floor(days / 30);
    return `${months}mo ago`;
  } catch {
    return iso;
  }
}

function formatNumber(n: number): string {
  if (n >= 1000000) return (n / 1000000).toFixed(1) + 'M';
  if (n >= 1000) return (n / 1000).toFixed(1) + 'K';
  return String(n);
}

interface ProjectCardProps {
  project: Project;
  onClick: () => void;
  onDelete: (e: React.MouseEvent) => void;
}

const ProjectCard: React.FC<ProjectCardProps> = ({ project, onClick, onDelete }) => {
  const topTypes = (project.nodesByType ?? [])
    .sort((a, b) => b.count - a.count)
    .slice(0, 4);

  const maxTypeCount = topTypes.length > 0 ? topTypes[0].count : 1;
  const totalTypedNodes = topTypes.reduce((s, t) => s + t.count, 0);
  const typeCount = (project.nodesByType ?? []).length;

  return (
    <Card
      hoverable
      onClick={onClick}
      style={{
        borderRadius: 8,
        border: '1px solid #e2e8f0',
        overflow: 'hidden',
        height: '100%',
        transition: 'box-shadow 0.2s, border-color 0.2s',
      }}
      styles={{ body: { padding: 0 } }}
      onMouseEnter={(e) => {
        e.currentTarget.style.boxShadow = '0 8px 24px rgba(0,0,0,0.08)';
        e.currentTarget.style.borderColor = '#3b82f6';
      }}
      onMouseLeave={(e) => {
        e.currentTarget.style.boxShadow = 'none';
        e.currentTarget.style.borderColor = '#e2e8f0';
      }}
    >
      {/* Gradient header strip */}
      <div style={GRADIENT_HEADER} />

      <div style={{ padding: '16px 20px 20px' }}>
        {/* Project name + delete */}
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 4 }}>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontSize: 16, fontWeight: 700, color: '#1e293b', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {project.name}
            </div>
          </div>
          <Button
            type="text"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={onDelete}
            style={{ marginLeft: 8, flexShrink: 0 }}
          />
        </div>

        {/* APK filename */}
        <div style={{ display: 'flex', alignItems: 'center', gap: 4, marginBottom: 14 }}>
          <FileZipOutlined style={{ color: '#94a3b8', fontSize: 12 }} />
          <span style={{ fontSize: 12, color: '#64748b', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {project.apkName || 'N/A'}
          </span>
        </div>

        {/* Stats row: Nodes / Edges / Types */}
        <div style={{ display: 'flex', gap: 16, marginBottom: 14 }}>
          <Tooltip title="Total Nodes">
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <NodeIndexOutlined style={{ color: '#3b82f6', fontSize: 14 }} />
              <span style={{ fontSize: 15, fontWeight: 700, color: '#3b82f6' }}>{formatNumber(project.nodeCount ?? 0)}</span>
              <span style={{ fontSize: 11, color: '#94a3b8' }}>nodes</span>
            </div>
          </Tooltip>
          <Tooltip title="Total Edges">
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <ApartmentOutlined style={{ color: '#06b6d4', fontSize: 14 }} />
              <span style={{ fontSize: 15, fontWeight: 700, color: '#06b6d4' }}>{formatNumber(project.edgeCount ?? 0)}</span>
              <span style={{ fontSize: 11, color: '#94a3b8' }}>edges</span>
            </div>
          </Tooltip>
          {typeCount > 0 && (
            <Tooltip title="Node Types">
              <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                <AppstoreOutlined style={{ color: '#8b5cf6', fontSize: 14 }} />
                <span style={{ fontSize: 15, fontWeight: 700, color: '#8b5cf6' }}>{typeCount}</span>
                <span style={{ fontSize: 11, color: '#94a3b8' }}>types</span>
              </div>
            </Tooltip>
          )}
        </div>

        {/* Node type distribution bars */}
        {topTypes.length > 0 && (
          <div style={{ marginBottom: 14 }}>
            {topTypes.map((t) => {
              const color = TYPE_COLORS[t.type] || '#64748b';
              const pct = Math.max(8, (t.count / maxTypeCount) * 100);
              return (
                <div key={t.type} style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 4 }}>
                  <span style={{ fontSize: 11, color: '#64748b', width: 80, flexShrink: 0, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }} title={t.type}>
                    {t.type}
                  </span>
                  <div style={{ flex: 1, height: 6, background: '#f1f5f9', borderRadius: 3, overflow: 'hidden' }}>
                    <div style={{ width: `${pct}%`, height: '100%', background: color, borderRadius: 3, transition: 'width 0.3s' }} />
                  </div>
                  <span style={{ fontSize: 11, color: '#94a3b8', width: 36, textAlign: 'right', flexShrink: 0 }}>{formatNumber(t.count)}</span>
                </div>
              );
            })}
          </div>
        )}

        {/* Layer badges */}
        {project.layers && project.layers.length > 0 && (
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4, marginBottom: 12 }}>
            {project.layers.map((layer) => (
              <Tag
                key={layer}
                color={LAYER_COLORS[layer] || '#64748b'}
                style={{ fontSize: 10, margin: 0, borderRadius: 4, padding: '1px 8px', textTransform: 'uppercase', letterSpacing: 0.5 }}
              >
                {layer}
              </Tag>
            ))}
          </div>
        )}

        {/* Footer: time + ratio */}
        <div style={{ borderTop: '1px solid #f1f5f9', paddingTop: 10, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <Tooltip title={new Date(project.createdAt).toLocaleString()}>
            <span style={{ fontSize: 11, color: '#94a3b8', display: 'flex', alignItems: 'center', gap: 4 }}>
              <ClockCircleOutlined style={{ fontSize: 11 }} />
              {relativeTime(project.createdAt)}
            </span>
          </Tooltip>
          {project.nodeCount > 0 && (
            <span style={{ fontSize: 11, color: '#94a3b8' }}>
              {(project.edgeCount / project.nodeCount).toFixed(2)} edges/node
            </span>
          )}
        </div>
      </div>
    </Card>
  );
};

export default ProjectCard;
```

- [ ] **Step 3: 验证 TypeScript 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit --pretty 2>&1 | tail -10`
Expected:
  - Output does NOT contain: "error TS"
  - Or exit code: 0

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/types/index.ts frontend/src/components/ProjectCard.tsx && git commit -m "feat(frontend): add ProjectCard component with type distribution and layer badges"`

---

### Task 3: Frontend — Integrate ProjectCard into ProjectList and enhance list view

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/pages/ProjectList.tsx:1-248`（重写整个文件）

- [ ] **Step 1: 重写 ProjectList.tsx — 集成新 ProjectCard 并增强列表视图**

```typescript
// frontend/src/pages/ProjectList.tsx
import React, { useEffect, useState } from 'react';
import {
  Card, Col, Row, Typography, Empty, Spin, Button, Table, Space,
  Segmented, Tooltip, Tag, Progress,
} from 'antd';
import {
  PlusOutlined,
  ApartmentOutlined,
  NodeIndexOutlined,
  ClockCircleOutlined,
  FileZipOutlined,
  AppstoreOutlined,
  UnorderedListOutlined,
  DeleteOutlined,
  AppstoreAddOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { ProjectListProvider, useProjectList } from '../contexts/ProjectContext';
import { getUserPreference, setUserPreference } from '../utils/storage';
import { deleteProject } from '../services/api';
import ProjectCard from '../components/ProjectCard';
import type { ViewMode, Project } from '../types';

const { Title, Text } = Typography;

const LAYER_COLORS: Record<string, string> = {
  dex: 'blue',
  native: 'purple',
  manifest: 'green',
  smali: 'blue',
  external: 'default',
};

function relativeTime(iso: string): string {
  try {
    const diff = Date.now() - new Date(iso).getTime();
    const mins = Math.floor(diff / 60000);
    if (mins < 1) return 'just now';
    if (mins < 60) return `${mins}m ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours}h ago`;
    const days = Math.floor(hours / 24);
    if (days < 30) return `${days}d ago`;
    const months = Math.floor(days / 30);
    return `${months}mo ago`;
  } catch {
    return iso;
  }
}

const ProjectGrid: React.FC = () => {
  const { projects, refreshProjects, loading } = useProjectList();
  const navigate = useNavigate();
  const [viewMode, setViewMode] = useState<ViewMode>('card');

  useEffect(() => {
    refreshProjects();
    getUserPreference<ViewMode>('projectListView', 'card').then(setViewMode);
  }, [refreshProjects]);

  const handleViewChange = async (mode: string) => {
    const m = mode as ViewMode;
    setViewMode(m);
    await setUserPreference('projectListView', m);
  };

  const handleDelete = async (e: React.MouseEvent, projectId: string) => {
    e.stopPropagation();
    await deleteProject(projectId);
    refreshProjects();
  };

  const handleCardClick = (projectId: string) => {
    navigate(`/projects/${projectId}`);
  };

  if (loading) {
    return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;
  }

  const toolbar = (
    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 24 }}>
      <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Projects</Title>
      <Space>
        <Segmented
          value={viewMode}
          onChange={handleViewChange}
          options={[
            { value: 'card', icon: <AppstoreOutlined /> },
            { value: 'list', icon: <UnorderedListOutlined /> },
          ]}
        />
        <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/projects/new/upload')}>
          New Project
        </Button>
      </Space>
    </div>
  );

  if (projects.length === 0) {
    return (
      <div>
        {toolbar}
        <div style={{ textAlign: 'center', padding: 80 }}>
          <Empty
            image={Empty.PRESENTED_IMAGE_SIMPLE}
            description={<span style={{ color: '#64748b' }}>No projects yet</span>}
          >
            <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/projects/new/upload')}>
              Upload APK to Create Project
            </Button>
          </Empty>
        </div>
      </div>
    );
  }

  if (viewMode === 'list') {
    const columns = [
      {
        title: 'Project',
        dataIndex: 'name',
        key: 'name',
        render: (text: string, record: Project) => (
          <a onClick={() => handleCardClick(record.id)} style={{ fontWeight: 600, color: '#2563eb', fontSize: 14 }}>{text}</a>
        ),
      },
      {
        title: 'APK',
        dataIndex: 'apkName',
        key: 'apkName',
        width: 200,
        render: (text: string) => (
          <span style={{ fontSize: 12, color: '#64748b', display: 'flex', alignItems: 'center', gap: 4 }}>
            <FileZipOutlined style={{ fontSize: 11 }} /> {text || 'N/A'}
          </span>
        ),
      },
      {
        title: 'Nodes',
        dataIndex: 'nodeCount',
        key: 'nodeCount',
        width: 90,
        sorter: (a: Project, b: Project) => (a.nodeCount ?? 0) - (b.nodeCount ?? 0),
        render: (v: number) => <Tag color="blue" style={{ fontSize: 12, borderRadius: 4 }}>{v ?? 0}</Tag>,
      },
      {
        title: 'Edges',
        dataIndex: 'edgeCount',
        key: 'edgeCount',
        width: 90,
        sorter: (a: Project, b: Project) => (a.edgeCount ?? 0) - (b.edgeCount ?? 0),
        render: (v: number) => <Tag color="cyan" style={{ fontSize: 12, borderRadius: 4 }}>{v ?? 0}</Tag>,
      },
      {
        title: 'Layers',
        key: 'layers',
        width: 180,
        render: (_: unknown, record: Project) => (
          <Space size={4}>
            {(record.layers ?? []).map((l) => (
              <Tag key={l} color={LAYER_COLORS[l] || 'default'} style={{ fontSize: 10, margin: 0, borderRadius: 4, textTransform: 'uppercase' }}>{l}</Tag>
            ))}
          </Space>
        ),
      },
      {
        title: 'Node Types',
        key: 'types',
        width: 120,
        render: (_: unknown, record: Project) => {
          const types = (record.nodesByType ?? []).slice(0, 3);
          const total = (record.nodesByType ?? []).reduce((s, t) => s + t.count, 0) || 1;
          return (
            <Tooltip title={types.map((t) => `${t.type}: ${t.count}`).join('\n')}>
              <Progress
                percent={100}
                success={{ percent: types.length > 0 ? Math.round((types[0].count / total) * 100) : 0 }}
                size="small"
                format={() => `${(record.nodesByType ?? []).length} types`}
                strokeColor="#8b5cf6"
              />
            </Tooltip>
          );
        },
      },
      {
        title: 'Created',
        dataIndex: 'createdAt',
        key: 'createdAt',
        width: 120,
        sorter: (a: Project, b: Project) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime(),
        render: (text: string) => (
          <Tooltip title={new Date(text).toLocaleString()}>
            <span style={{ fontSize: 12, color: '#64748b', display: 'flex', alignItems: 'center', gap: 4 }}>
              <ClockCircleOutlined style={{ fontSize: 11 }} />
              {relativeTime(text)}
            </span>
          </Tooltip>
        ),
      },
      {
        title: '',
        key: 'actions',
        width: 48,
        render: (_: unknown, record: Project) => (
          <Button
            type="text"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={(e) => handleDelete(e, record.id)}
          />
        ),
      },
    ];

    return (
      <div>
        {toolbar}
        <Table
          dataSource={projects}
          columns={columns}
          rowKey="id"
          size="middle"
          onRow={(record) => ({
            onClick: () => handleCardClick(record.id),
            style: { cursor: 'pointer' },
          })}
          pagination={false}
        />
      </div>
    );
  }

  return (
    <div>
      {toolbar}
      <Row gutter={[16, 16]}>
        {projects.map((project) => (
          <Col key={project.id} xs={24} sm={12} md={8} lg={6}>
            <ProjectCard
              project={project}
              onClick={() => handleCardClick(project.id)}
              onDelete={(e) => handleDelete(e, project.id)}
            />
          </Col>
        ))}
      </Row>
    </div>
  );
};

const ProjectList: React.FC = () => (
  <ProjectListProvider>
    <ProjectGrid />
  </ProjectListProvider>
);

export default ProjectList;
```

- [ ] **Step 2: 验证前端 Vite 构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vite build 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error" or "ERROR"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/ProjectList.tsx && git commit -m "feat(frontend): integrate premium ProjectCard with enhanced list view"`
