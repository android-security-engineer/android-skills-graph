# Project-Centric UI Restructuring

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 重构前端路由结构，以 Project 为一级导航实体。项目列表作为首页，点击进入项目后展示当前的 Dashboard、Graph Explorer、Node Browser、Upload 页面。所有页面从 URL 获取 projectId，实现可分享的 URL。

**Architecture:** 用户访问 `/` → RootLayout 渲染项目列表卡片 → 用户点击项目卡片 → 路由到 `/projects/:projectId` → ProjectLayout 从 URL params 取 projectId → 获取项目数据 → 渲染侧边栏 + Outlet → 子页面用 `useParams('projectId')` 代替 ProjectContext。后端 API 无需修改（已支持 projectId 参数）。

**Tech Stack:** React 19, React Router 7, Ant Design 5, TypeScript 5, Vite 6

**Risks:**
- Task 1 大幅重构路由和布局，所有页面受影响 → 缓解：保持组件内部逻辑不变，只改路由和导航
- Task 3 批量修改 navigate 路径可能遗漏 → 缓解：TypeScript 编译会捕获未定义路由

---

### Task 1: Refactor Routing and Layouts

**Depends on:** None
**Files:**
- Modify: `frontend/src/App.tsx` (restructure routes)
- Modify: `frontend/src/contexts/ProjectContext.tsx` (simplify, make URL-driven)
- Create: `frontend/src/layouts/RootLayout.tsx` (header-only for project list)
- Create: `frontend/src/layouts/ProjectLayout.tsx` (header + sidebar for project pages)
- Delete: `frontend/src/layouts/MainLayout.tsx` (replaced by above two)

- [ ] **Step 1: 重写 App.tsx — 使用嵌套路由结构**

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

const App: React.FC = () => (
  <BrowserRouter>
    <Routes>
      <Route element={<RootLayout />}>
        <Route path="/" element={<ProjectList />} />
      </Route>
      <Route path="/projects/:projectId" element={<ProjectLayout />}>
        <Route index element={<Dashboard />} />
        <Route path="graph" element={<GraphExplorer />} />
        <Route path="nodes" element={<NodeBrowser />} />
        <Route path="upload" element={<ApkManager />} />
      </Route>
    </Routes>
  </BrowserRouter>
);

export default App;
```

- [ ] **Step 2: 创建 RootLayout — 项目列表页的顶部导航布局**

```typescript
// frontend/src/layouts/RootLayout.tsx
import React from 'react';
import { Layout, Typography } from 'antd';
import { Outlet, useNavigate } from 'react-router-dom';

const { Header, Content } = Layout;

const RootLayout: React.FC = () => {
  const navigate = useNavigate();

  return (
    <Layout style={{ minHeight: '100vh', background: '#f8fafc' }}>
      <Header style={{
        background: '#ffffff',
        borderBottom: '1px solid #e2e8f0',
        display: 'flex',
        alignItems: 'center',
        padding: '0 24px',
        height: 56,
        lineHeight: '56px',
      }}>
        <span
          onClick={() => navigate('/')}
          style={{
            fontSize: 18,
            fontWeight: 700,
            color: '#1e293b',
            cursor: 'pointer',
          }}
        >
          Code Graph
        </span>
      </Header>
      <Content style={{ padding: 24, maxWidth: 1200, margin: '0 auto', width: '100%' }}>
        <Outlet />
      </Content>
    </Layout>
  );
};

export default RootLayout;
```

- [ ] **Step 3: 创建 ProjectLayout — 项目内页面的侧边栏布局**

```typescript
// frontend/src/layouts/ProjectLayout.tsx
import React, { useEffect, useState, useCallback } from 'react';
import { Layout, Menu, Typography, Space, Spin, Tag, Breadcrumb } from 'antd';
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  ArrowLeftOutlined,
  HomeOutlined,
} from '@ant-design/icons';
import { Outlet, useNavigate, useParams, useLocation } from 'react-router-dom';
import type { Project } from '../types';
import { getProject } from '../services/api';

const { Header, Sider, Content } = Layout;

const ProjectLayout: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const [project, setProject] = useState<Project | null>(null);
  const [loading, setLoading] = useState(true);

  const loadProject = useCallback(async () => {
    if (!projectId) return;
    try {
      const data = await getProject(projectId);
      setProject(data);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadProject();
  }, [loadProject]);

  const basePath = `/projects/${projectId}`;
  const menuItems = [
    { key: basePath, icon: <DashboardOutlined />, label: 'Dashboard' },
    { key: `${basePath}/graph`, icon: <ApartmentOutlined />, label: 'Graph Explorer' },
    { key: `${basePath}/nodes`, icon: <TableOutlined />, label: 'Node Browser' },
    { key: `${basePath}/upload`, icon: <UploadOutlined />, label: 'Upload APK' },
  ];

  // Determine which menu key is active based on current path
  const activeKey = location.pathname === basePath
    ? basePath
    : menuItems.find((m) => location.pathname.startsWith(m.key) && m.key !== basePath)?.key ?? basePath;

  return (
    <Layout style={{ minHeight: '100vh', background: '#f8fafc' }}>
      <Header style={{
        background: '#ffffff',
        borderBottom: '1px solid #e2e8f0',
        display: 'flex',
        alignItems: 'center',
        padding: '0 24px',
        height: 56,
        lineHeight: '56px',
      }}>
        <Space size={12} align="center">
          <span
            onClick={() => navigate('/')}
            style={{ fontSize: 18, fontWeight: 700, color: '#1e293b', cursor: 'pointer' }}
          >
            Code Graph
          </span>
          <Breadcrumb
            items={[
              { title: <a onClick={() => navigate('/')}><HomeOutlined /></a> },
              ...(project ? [{ title: <span style={{ color: '#1e293b' }}>{project.name}</span> }] : []),
            ]}
          />
        </Space>
      </Header>
      <Layout style={{ background: '#f8fafc' }}>
        <Sider
          width={200}
          style={{ background: '#ffffff', borderRight: '1px solid #e2e8f0' }}
        >
          <div style={{ padding: '12px 16px', borderBottom: '1px solid #f1f5f9' }}>
            {loading ? (
              <Spin size="small" />
            ) : project ? (
              <div>
                <div style={{ fontSize: 14, fontWeight: 600, color: '#1e293b', marginBottom: 4 }}>{project.name}</div>
                <Space size={4}>
                  <Tag color="blue" style={{ fontSize: 10, padding: '0 4px' }}>{project.nodeCount ?? 0} nodes</Tag>
                  <Tag color="cyan" style={{ fontSize: 10, padding: '0 4px' }}>{project.edgeCount ?? 0} edges</Tag>
                </Space>
              </div>
            ) : (
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>Project not found</Typography.Text>
            )}
          </div>
          <Menu
            mode="inline"
            selectedKeys={[activeKey]}
            items={menuItems}
            onClick={({ key }) => navigate(key)}
            style={{ border: 'none', marginTop: 4, padding: '0 8px' }}
          />
          <div style={{ position: 'absolute', bottom: 16, padding: '0 16px', width: '100%' }}>
            <a onClick={() => navigate('/')} style={{ fontSize: 12, color: '#64748b' }}>
              <ArrowLeftOutlined style={{ marginRight: 4 }} />All Projects
            </a>
          </div>
        </Sider>
        <Content style={{
          margin: 24,
          padding: 24,
          background: '#ffffff',
          borderRadius: 4,
          border: '1px solid #e2e8f0',
          overflow: 'auto',
        }}>
          {loading ? <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div> : <Outlet />}
        </Content>
      </Layout>
    </Layout>
  );
};

export default ProjectLayout;
```

- [ ] **Step 4: 简化 ProjectContext — 保留仅为 ProjectList 提供项目列表刷新功能**

```typescript
// frontend/src/contexts/ProjectContext.tsx
import React, { createContext, useContext, useState, useCallback } from 'react';
import type { Project } from '../types';
import { listProjects } from '../services/api';

interface ProjectListContextType {
  projects: Project[];
  refreshProjects: () => Promise<void>;
  loading: boolean;
}

const ProjectListContext = createContext<ProjectListContextType>({
  projects: [],
  refreshProjects: async () => {},
  loading: true,
});

export const useProjectList = () => useContext(ProjectListContext);

export const ProjectListProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [projects, setProjects] = useState<Project[]>([]);
  const [loading, setLoading] = useState(true);

  const refreshProjects = useCallback(async () => {
    try {
      const data = await listProjects();
      setProjects(data);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, []);

  return (
    <ProjectListContext.Provider value={{ projects, refreshProjects, loading }}>
      {children}
    </ProjectListContext.Provider>
  );
};
```

- [ ] **Step 5: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -10`
Expected:
  - Exit code: 0 or errors only from pages that still import old MainLayout/useProject (will be fixed in Task 3)

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/App.tsx frontend/src/layouts/RootLayout.tsx frontend/src/layouts/ProjectLayout.tsx frontend/src/contexts/ProjectContext.tsx && git rm frontend/src/layouts/MainLayout.tsx && git commit -m "refactor(frontend): restructure routing with nested project routes and dual layouts"`

---

### Task 2: Create Project List Page

**Depends on:** Task 1
**Files:**
- Create: `frontend/src/pages/ProjectList.tsx`

- [ ] **Step 1: 创建 ProjectList — 项目列表首页，展示所有项目卡片**

```typescript
// frontend/src/pages/ProjectList.tsx
import React, { useEffect } from 'react';
import { Card, Col, Row, Typography, Tag, Empty, Spin, Button, Statistic } from 'antd';
import {
  PlusOutlined,
  ApartmentOutlined,
  NodeIndexOutlined,
  ClockCircleOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { ProjectListProvider, useProjectList } from '../contexts/ProjectContext';

const { Title, Text } = Typography;

const ProjectGrid: React.FC = () => {
  const { projects, refreshProjects, loading } = useProjectList();
  const navigate = useNavigate();

  useEffect(() => {
    refreshProjects();
  }, [refreshProjects]);

  if (loading) {
    return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;
  }

  if (projects.length === 0) {
    return (
      <div style={{ textAlign: 'center', padding: 80 }}>
        <Empty description="No projects yet">
          <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/projects/new/upload')}>
            Upload APK to Create Project
          </Button>
        </Empty>
      </div>
    );
  }

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 24 }}>
        <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Projects</Title>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => {
          // Find a temp project ID or navigate to a global upload
          // For now, we need to create a project first via upload
          // The upload page inside any project can accept new APKs
          // Or we can use a special "new" project ID
          navigate('/projects/new/upload');
        }}>
          New Project
        </Button>
      </div>

      <Row gutter={[16, 16]}>
        {projects.map((project) => (
          <Col key={project.id} xs={24} sm={12} md={8} lg={6}>
            <Card
              hoverable
              onClick={() => navigate(`/projects/${project.id}`)}
              style={{ borderRadius: 8, border: '1px solid #e2e8f0', height: '100%' }}
              styles={{ body: { padding: 20 } }}
            >
              <div style={{ marginBottom: 12 }}>
                <Text strong style={{ fontSize: 16, color: '#1e293b' }}>{project.name}</Text>
              </div>
              <div style={{ marginBottom: 8 }}>
                <Text type="secondary" style={{ fontSize: 12 }}>{project.apkName}</Text>
              </div>
              <Row gutter={8}>
                <Col span={12}>
                  <Statistic
                    title={<span style={{ fontSize: 11, color: '#94a3b8' }}>Nodes</span>}
                    value={project.nodeCount ?? 0}
                    prefix={<NodeIndexOutlined style={{ color: '#2563eb', fontSize: 12 }} />}
                    valueStyle={{ fontSize: 18, color: '#2563eb' }}
                  />
                </Col>
                <Col span={12}>
                  <Statistic
                    title={<span style={{ fontSize: 11, color: '#94a3b8' }}>Edges</span>}
                    value={project.edgeCount ?? 0}
                    prefix={<ApartmentOutlined style={{ color: '#0891b2', fontSize: 12 }} />}
                    valueStyle={{ fontSize: 18, color: '#0891b2' }}
                  />
                </Col>
              </Row>
              <div style={{ marginTop: 12 }}>
                <Tag style={{ fontSize: 10, color: '#94a3b8' }}>
                  <ClockCircleOutlined /> {new Date(project.createdAt).toLocaleDateString()}
                </Tag>
              </div>
            </Card>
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

- [ ] **Step 2: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | tail -10`
Expected:
  - Errors only from old pages importing removed useProject (Task 3 fixes this)

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/ProjectList.tsx && git commit -m "feat(frontend): add ProjectList landing page with project cards"`

---

### Task 3: Update All Pages for Nested Routing

**Depends on:** Task 1, Task 2
**Files:**
- Modify: `frontend/src/pages/Dashboard.tsx` (useParams, project-relative navigation)
- Modify: `frontend/src/pages/GraphExplorer.tsx` (useParams, project-relative navigation)
- Modify: `frontend/src/pages/NodeBrowser.tsx` (useParams, project-relative navigation)
- Modify: `frontend/src/pages/ApkManager.tsx` (useParams, redirect to new project)

- [ ] **Step 1: 重写 Dashboard — 从 URL 获取 projectId，导航路径改为项目相对路径**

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
import { useNavigate, useParams } from 'react-router-dom';
import { getGraphStats } from '../services/api';
import type { GraphStats } from '../types';

const { Title } = Typography;

const cardStyle: React.CSSProperties = {
  borderRadius: 4,
  border: '1px solid #e2e8f0',
};

const statColors = ['#2563eb', '#0891b2', '#059669', '#d97706'];

const Dashboard: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [dbConnected, setDbConnected] = useState(true);
  const navigate = useNavigate();

  const base = `/projects/${projectId}`;

  useEffect(() => {
    getGraphStats(projectId)
      .then((data) => {
        setStats(data);
        setDbConnected(data.neo4jConnected !== false);
      })
      .catch(() => setDbConnected(false))
      .finally(() => setLoading(false));
  }, [projectId]);

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>Dashboard</Title>

      {!dbConnected && (
        <Alert
          type="warning"
          message="Neo4j database is not connected"
          description="Start Neo4j with `docker compose up -d` to enable graph features."
          showIcon
          style={{ marginBottom: 20, borderRadius: 4 }}
        />
      )}

      <Row gutter={16}>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/graph`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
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
          <Card hoverable onClick={() => navigate(`${base}/graph`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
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
          <Card hoverable onClick={() => navigate(`${base}/nodes`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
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
          <Card hoverable onClick={() => navigate(`${base}/upload`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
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

- [ ] **Step 2: 重写 GraphExplorer — 移除 useProject，用 useParams 获取 projectId**
文件: `frontend/src/pages/GraphExplorer.tsx`

```typescript
// frontend/src/pages/GraphExplorer.tsx
import React, { useEffect, useState, useCallback, useMemo } from 'react';
import { Typography, Input, Select, Space, Spin, Button, Tag } from 'antd';
import { useSearchParams, useParams } from 'react-router-dom';
import { ReloadOutlined } from '@ant-design/icons';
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
  INVOKE_UNKNOWN: { color: '#a3a3a3', label: 'Unknown Call' },
  JNI_CALL: { color: '#10b981', label: 'JNI Bridge' },
};

const GraphExplorer: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [searchParams] = useSearchParams();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const [layout, setLayout] = useState('force');
  const [edgeFilter, setEdgeFilter] = useState<string[]>([]);
  const [nodeTypeFilter, setNodeTypeFilter] = useState<string[]>([]);

  const loadFullGraph = useCallback(async () => {
    setLoading(true);
    try {
      const result = await getFullGraph(500, projectId);
      setNodes((result.nodes as GraphNode[]) || []);
      setEdges((result.edges as GraphEdge[]) || []);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [projectId]);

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
      const results = await searchNodes(query, 20, projectId);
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
    const finalNodes = nodeTypeFilter.length === 0
      ? filteredNodes
      : filteredNodes.filter((n) => usedNodeIds.has(n.id));

    return { nodes: finalNodes, edges: filteredEdges };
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
        onRenamed={() => {
          if (selectedNode) handleNodeClick(selectedNode.id);
          loadFullGraph();
        }}
      />
    </div>
  );
};

export default GraphExplorer;
```

- [ ] **Step 3: 重写 NodeBrowser — 从 URL 获取 projectId**

```typescript
// frontend/src/pages/NodeBrowser.tsx
import React, { useEffect, useState, useCallback } from 'react';
import { Table, Select, Input, Tag, Typography, Space, Button } from 'antd';
import { ReloadOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { findNodesPaged, getNode } from '../services/api';
import NodeDetail from '../components/NodeDetail';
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
  const { projectId } = useParams<{ projectId: string }>();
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
  const base = `/projects/${projectId}`;

  const loadNodes = useCallback(async (search?: string) => {
    setLoading(true);
    try {
      const result = await findNodesPaged({
        type: typeFilter,
        layer: layerFilter,
        search: search ?? (searchText || undefined),
        projectId,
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
  }, [typeFilter, layerFilter, searchText, page, pageSize, projectId]);

  useEffect(() => {
    loadNodes();
  }, [loadNodes]);

  useEffect(() => {
    setPage(1);
  }, [typeFilter, layerFilter, projectId]);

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
        const shortName = name.includes('.') ? name.split('.').pop() ?? name : name;
        return (
          <Space size={4}>
            <a
              onClick={(e) => { e.stopPropagation(); navigate(`${base}/graph?node=${encodeURIComponent(record.id)}`); }}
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
        <Tag color="blue">{total} total nodes</Tag>
      </div>

      <Space style={{ marginBottom: 16 }} wrap>
        <Select
          placeholder="Layer"
          allowClear
          style={{ width: 120 }}
          value={layerFilter}
          onChange={(v) => { setLayerFilter(v); }}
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

- [ ] **Step 4: 重写 ApkManager — 上传后跳转到新项目页面**

```typescript
// frontend/src/pages/ApkManager.tsx
import React, { useState } from 'react';
import { Upload, Typography, Alert, Card, Descriptions, Button } from 'antd';
import { InboxOutlined, CheckCircleOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { uploadApk } from '../services/api';

const { Title } = Typography;
const { Dragger } = Upload;

const ApkManager: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [result, setResult] = useState<Record<string, unknown> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  // Determine if this is a "new project" upload (projectId === 'new')
  // or a re-upload into an existing project
  const isNewProject = projectId === 'new';
  const effectiveProjectId = isNewProject ? undefined : projectId;

  const handleUpload = async (file: File) => {
    setUploading(true);
    setError(null);
    try {
      const projectName = file.name.replace('.apk', '').replace('.dex', '');
      const data = await uploadApk(file, projectName);
      setResult(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Upload failed');
    } finally {
      setUploading(false);
    }
    return false;
  };

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        {isNewProject ? 'Create New Project' : 'Upload APK'}
      </Title>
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
          {isNewProject
            ? 'A new project will be created automatically for this APK'
            : 'File will be imported into the current project'}
        </p>
      </Dragger>

      {error && <Alert type="error" message={error} style={{ marginTop: 16 }} />}
      {result && (
        <Card
          title={<span><CheckCircleOutlined style={{ color: '#52c41a', marginRight: 8 }} />Upload Successful</span>}
          style={{ marginTop: 16, borderRadius: 4, border: '1px solid #e2e8f0' }}
        >
          <Descriptions column={2}>
            <Descriptions.Item label="Filename">{String(result.filename)}</Descriptions.Item>
            <Descriptions.Item label="Project ID">{String(result.projectId ?? 'N/A')}</Descriptions.Item>
            <Descriptions.Item label="Total Nodes">{String(result.totalNodes)}</Descriptions.Item>
            <Descriptions.Item label="Total Edges">{String(result.totalEdges)}</Descriptions.Item>
            <Descriptions.Item label="Native Methods">{String(result.nativeMethods)}</Descriptions.Item>
          </Descriptions>
          {result.projectId && (
            <Button
              type="primary"
              style={{ marginTop: 12 }}
              onClick={() => navigate(`/projects/${result.projectId}`)}
            >
              Go to Project Dashboard
            </Button>
          )}
        </Card>
      )}
    </div>
  );
};

export default ApkManager;
```

- [ ] **Step 5: 完整验证 — TypeScript 编译 + Vite 构建 + 服务运行**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 && npx vite build 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Vite output contains "built in"

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/Dashboard.tsx frontend/src/pages/GraphExplorer.tsx frontend/src/pages/NodeBrowser.tsx frontend/src/pages/ApkManager.tsx && git commit -m "refactor(frontend): update all pages to use URL-driven projectId with nested routing"`
