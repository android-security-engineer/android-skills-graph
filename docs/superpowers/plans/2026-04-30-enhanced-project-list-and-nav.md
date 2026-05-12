# Enhanced Project List and Navigation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 增强 ProjectList 页面支持卡片/列表双视图切换（IndexedDB 持久化用户选择），顶部导航栏添加菜单（首页、项目列表、关于），项目卡片展示更丰富信息，预留用户系统扩展接口。

**Architecture:** 用户访问 → RootLayout 顶部导航（Menu items: 首页 / 项目列表 / 关于）→ ProjectList 页面读取 IndexedDB 中保存的 viewMode 偏好 → 渲染对应视图（卡片或列表）。IndexedDB 封装为 `storage.ts` 工具模块，提供 `getUserPreference` / `setUserPreference` 方法。User 类型定义为空接口占位，后续扩展时填充字段。

**Tech Stack:** React 19, Ant Design 6, TypeScript 6, Vite 8, IndexedDB (原生 API)

**Risks:**
- IndexedDB 在隐私模式/无痕模式下可能抛异常 → 缓解：try-catch 包裹，fallback 到 localStorage
- Ant Design v6 组件 API 变化 → 缓解：使用已验证的基础组件（Table, Card, Menu）

---

### Task 1: IndexedDB Storage Utility and Type Definitions

**Depends on:** None
**Files:**
- Create: `frontend/src/utils/storage.ts`
- Modify: `frontend/src/types/index.ts:45-52`（添加 ViewMode 和 User 占位类型）

- [ ] **Step 1: 创建 IndexedDB 存储工具 — 封装用户偏好持久化**

```typescript
// frontend/src/utils/storage.ts

const DB_NAME = 'codegraph_prefs';
const DB_VERSION = 1;
const STORE_NAME = 'preferences';

function openDB(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME);
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

export async function getUserPreference<T>(key: string, defaultValue: T): Promise<T> {
  try {
    const db = await openDB();
    return new Promise((resolve) => {
      const tx = db.transaction(STORE_NAME, 'readonly');
      const store = tx.objectStore(STORE_NAME);
      const request = store.get(key);
      request.onsuccess = () => {
        resolve(request.result !== undefined ? (request.result as T) : defaultValue);
      };
      request.onerror = () => resolve(defaultValue);
    });
  } catch {
    const fallback = localStorage.getItem(`pref_${key}`);
    return fallback !== null ? (JSON.parse(fallback) as T) : defaultValue;
  }
}

export async function setUserPreference<T>(key: string, value: T): Promise<void> {
  try {
    const db = await openDB();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const store = tx.objectStore(STORE_NAME);
      const request = store.put(value, key);
      request.onsuccess = () => resolve();
      request.onerror = () => reject(request.error);
    });
  } catch {
    localStorage.setItem(`pref_${key}`, JSON.stringify(value));
  }
}
```

- [ ] **Step 2: 扩展 types/index.ts — 添加 ViewMode 和 User 占位类型**
文件: `frontend/src/types/index.ts:57`（文件末尾追加）

```typescript
// 追加到 frontend/src/types/index.ts 末尾

export type ViewMode = 'card' | 'list';

/** User type placeholder — will be expanded when authentication is introduced */
export interface User {
  id: string;
  // Future fields: email, displayName, role, avatar, createdAt, etc.
}
```

- [ ] **Step 3: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1`
Expected:
  - Exit code: 0
  - No output (no errors)

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/utils/storage.ts frontend/src/types/index.ts && git commit -m "feat(frontend): add IndexedDB storage utility and ViewMode/User types"`

---

### Task 2: Top Navigation Menu in Both Layouts

**Depends on:** Task 1
**Files:**
- Modify: `frontend/src/layouts/RootLayout.tsx`（替换整个文件 — 添加 Menu 导航）
- Modify: `frontend/src/layouts/ProjectLayout.tsx:62-77`（Header 区域添加导航菜单）

- [ ] **Step 1: 重写 RootLayout — 添加顶部导航菜单（首页、项目列表、关于）**

```typescript
// frontend/src/layouts/RootLayout.tsx
import React from 'react';
import { Layout, Menu } from 'antd';
import { Outlet, useNavigate, useLocation } from 'react-router-dom';
import {
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
} from '@ant-design/icons';

const { Header, Content } = Layout;

const navItems = [
  { key: '/', icon: <HomeOutlined />, label: 'Home' },
  { key: '/projects', icon: <FolderOutlined />, label: 'Projects' },
  { key: '/about', icon: <InfoCircleOutlined />, label: 'About' },
];

const RootLayout: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();

  const activeKey = location.pathname === '/' ? '/' :
    navItems.find((item) => item.key !== '/' && location.pathname.startsWith(item.key))?.key ?? '/';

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
        gap: 32,
      }}>
        <span
          onClick={() => navigate('/')}
          style={{
            fontSize: 18,
            fontWeight: 700,
            color: '#1e293b',
            cursor: 'pointer',
            whiteSpace: 'nowrap',
          }}
        >
          Code Graph
        </span>
        <Menu
          mode="horizontal"
          selectedKeys={[activeKey]}
          items={navItems}
          onClick={({ key }) => navigate(key)}
          style={{
            border: 'none',
            flex: 1,
            background: 'transparent',
            lineHeight: '54px',
          }}
        />
      </Header>
      <Content style={{ padding: 24, maxWidth: 1400, margin: '0 auto', width: '100%' }}>
        <Outlet />
      </Content>
    </Layout>
  );
};

export default RootLayout;
```

- [ ] **Step 2: 更新 App.tsx — 调整路由使 /projects 和 / 都匹配 RootLayout**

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
        <Route path="upload" element={<ApkManager />} />
      </Route>
    </Routes>
  </BrowserRouter>
);

export default App;
```

- [ ] **Step 3: 创建 About 页面 — 占位页面，展示系统信息**

```typescript
// frontend/src/pages/About.tsx
import React from 'react';
import { Typography, Card, Descriptions, Tag } from 'antd';
import { CodeOutlined, DatabaseOutlined, ApiOutlined } from '@ant-design/icons';

const { Title, Paragraph } = Typography;

const About: React.FC = () => (
  <div style={{ maxWidth: 800, margin: '0 auto' }}>
    <Title level={3} style={{ color: '#1e293b', marginBottom: 24 }}>About Code Graph</Title>

    <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
      <Paragraph style={{ fontSize: 15, color: '#475569', lineHeight: 1.8 }}>
        Code Graph is a code lineage visualization system for APK reverse engineering.
        It parses DEX bytecode, native SO libraries, and Android manifests into a Neo4j graph database,
        enabling interactive exploration of code relationships, JNI bridges, and cross-layer dependencies.
      </Paragraph>
    </Card>

    <Card title="Tech Stack" style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
      <Descriptions column={2}>
        <Descriptions.Item label="Backend">
          <Space><Tag icon={<CodeOutlined />} color="blue">Java 21</Tag><Tag color="green">Spring Boot 3</Tag></Space>
        </Descriptions.Item>
        <Descriptions.Item label="Frontend">
          <Space><Tag color="cyan">React 19</Tag><Tag color="purple">Ant Design 6</Tag><Tag color="orange">Vite 8</Tag></Space>
        </Descriptions.Item>
        <Descriptions.Item label="Graph Database">
          <Tag icon={<DatabaseOutlined />} color="red">Neo4j 5</Tag>
        </Descriptions.Item>
        <Descriptions.Item label="Graph Visualization">
          <Tag icon={<ApiOutlined />} color="geekblue">@antv/g6</Tag>
        </Descriptions.Item>
      </Descriptions>
    </Card>

    <Card title="Modules" style={{ borderRadius: 8, border: '1px solid #e2e8f0' }}>
      <Descriptions column={1} size="small">
        <Descriptions.Item label="graph-model">Node and edge type definitions</Descriptions.Item>
        <Descriptions.Item label="parser-smali">DEX bytecode parser (dexlib2)</Descriptions.Item>
        <Descriptions.Item label="parser-native">Native SO parser (objdump)</Descriptions.Item>
        <Descriptions.Item label="parser-apk">AndroidManifest binary XML parser</Descriptions.Item>
        <Descriptions.Item label="cross-layer">JNI bridge builder</Descriptions.Item>
        <Descriptions.Item label="graph-store">Neo4j graph repository</Descriptions.Item>
        <Descriptions.Item label="web-server">Spring Boot REST API</Descriptions.Item>
      </Descriptions>
    </Card>
  </div>
);

const Space: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <span style={{ display: 'inline-flex', gap: 4 }}>{children}</span>
);

export default About;
```

- [ ] **Step 4: 更新 ProjectLayout Header — 添加顶部导航菜单同步**
文件: `frontend/src/layouts/ProjectLayout.tsx:1-77`（替换 Header 区域）

```typescript
// frontend/src/layouts/ProjectLayout.tsx
import React, { useEffect, useState, useCallback } from 'react';
import { Layout, Menu, Typography, Space, Spin, Tag, Breadcrumb } from 'antd';
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
} from '@ant-design/icons';
import { Outlet, useNavigate, useParams, useLocation } from 'react-router-dom';
import type { Project } from '../types';
import { getProject } from '../services/api';

const { Header, Sider, Content } = Layout;

const topNavItems = [
  { key: '/', icon: <HomeOutlined />, label: 'Home' },
  { key: '/projects', icon: <FolderOutlined />, label: 'Projects' },
  { key: '/about', icon: <InfoCircleOutlined />, label: 'About' },
];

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
  const sideMenuItems = [
    { key: basePath, icon: <DashboardOutlined />, label: 'Dashboard' },
    { key: `${basePath}/graph`, icon: <ApartmentOutlined />, label: 'Graph Explorer' },
    { key: `${basePath}/nodes`, icon: <TableOutlined />, label: 'Node Browser' },
    { key: `${basePath}/upload`, icon: <UploadOutlined />, label: 'Upload APK' },
  ];

  const activeSideKey = location.pathname === basePath
    ? basePath
    : sideMenuItems.find((m) => location.pathname.startsWith(m.key) && m.key !== basePath)?.key ?? basePath;

  const activeTopKey = '/projects';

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
        gap: 32,
      }}>
        <span
          onClick={() => navigate('/')}
          style={{ fontSize: 18, fontWeight: 700, color: '#1e293b', cursor: 'pointer', whiteSpace: 'nowrap' }}
        >
          Code Graph
        </span>
        <Menu
          mode="horizontal"
          selectedKeys={[activeTopKey]}
          items={topNavItems}
          onClick={({ key }) => navigate(key)}
          style={{ border: 'none', flex: 1, background: 'transparent', lineHeight: '54px' }}
        />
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
            selectedKeys={[activeSideKey]}
            items={sideMenuItems}
            onClick={({ key }) => navigate(key)}
            style={{ border: 'none', marginTop: 4, padding: '0 8px' }}
          />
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

- [ ] **Step 5: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1`
Expected:
  - Exit code: 0

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/layouts/RootLayout.tsx frontend/src/layouts/ProjectLayout.tsx frontend/src/App.tsx frontend/src/pages/About.tsx && git commit -m "feat(frontend): add top navigation menu with Home/Projects/About and About page"`

---

### Task 3: Enhanced ProjectList with Dual View (Card/List)

**Depends on:** Task 1, Task 2
**Files:**
- Modify: `frontend/src/pages/ProjectList.tsx`（完全重写 — 双视图 + 丰富信息卡片）

- [ ] **Step 1: 重写 ProjectList — 支持卡片/列表双视图，IndexedDB 持久化，丰富项目信息**

```typescript
// frontend/src/pages/ProjectList.tsx
import React, { useEffect, useState } from 'react';
import {
  Card, Col, Row, Typography, Tag, Empty, Spin, Button, Table, Space,
  Segmented, Tooltip,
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
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { ProjectListProvider, useProjectList } from '../contexts/ProjectContext';
import { getUserPreference, setUserPreference } from '../utils/storage';
import { deleteProject } from '../services/api';
import type { ViewMode, Project } from '../types';

const { Title, Text } = Typography;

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

  const formatTime = (iso: string) => {
    try {
      return new Date(iso).toLocaleString();
    } catch {
      return iso;
    }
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
          <Empty description="No projects yet">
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
        title: 'Project Name',
        dataIndex: 'name',
        key: 'name',
        render: (text: string, record: Project) => (
          <a onClick={() => handleCardClick(record.id)} style={{ fontWeight: 600, color: '#2563eb' }}>{text}</a>
        ),
      },
      {
        title: 'APK',
        dataIndex: 'apkName',
        key: 'apkName',
        render: (text: string) => <Text type="secondary" style={{ fontSize: 13 }}>{text}</Text>,
      },
      {
        title: 'Nodes',
        dataIndex: 'nodeCount',
        key: 'nodeCount',
        width: 100,
        render: (v: number) => <Tag color="blue" style={{ fontSize: 12 }}>{v ?? 0}</Tag>,
      },
      {
        title: 'Edges',
        dataIndex: 'edgeCount',
        key: 'edgeCount',
        width: 100,
        render: (v: number) => <Tag color="cyan" style={{ fontSize: 12 }}>{v ?? 0}</Tag>,
      },
      {
        title: 'Created',
        dataIndex: 'createdAt',
        key: 'createdAt',
        width: 180,
        render: (text: string) => (
          <Tooltip title={formatTime(text)}>
            <Text type="secondary" style={{ fontSize: 12 }}>{new Date(text).toLocaleDateString()}</Text>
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
            <Card
              hoverable
              onClick={() => handleCardClick(project.id)}
              style={{ borderRadius: 8, border: '1px solid #e2e8f0', height: '100%' }}
              styles={{ body: { padding: 20 } }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 12 }}>
                <Text strong style={{ fontSize: 16, color: '#1e293b' }}>{project.name}</Text>
                <Button
                  type="text"
                  size="small"
                  danger
                  icon={<DeleteOutlined />}
                  onClick={(e) => handleDelete(e, project.id)}
                  style={{ marginLeft: 8 }}
                />
              </div>

              <div style={{ marginBottom: 8, display: 'flex', alignItems: 'center', gap: 4 }}>
                <FileZipOutlined style={{ color: '#94a3b8', fontSize: 12 }} />
                <Text type="secondary" style={{ fontSize: 12 }}>{project.apkName || 'N/A'}</Text>
              </div>

              <Row gutter={8} style={{ marginBottom: 8 }}>
                <Col span={12}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                    <NodeIndexOutlined style={{ color: '#2563eb', fontSize: 14 }} />
                    <Text style={{ fontSize: 15, fontWeight: 600, color: '#2563eb' }}>{project.nodeCount ?? 0}</Text>
                    <Text type="secondary" style={{ fontSize: 11 }}>nodes</Text>
                  </div>
                </Col>
                <Col span={12}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                    <ApartmentOutlined style={{ color: '#0891b2', fontSize: 14 }} />
                    <Text style={{ fontSize: 15, fontWeight: 600, color: '#0891b2' }}>{project.edgeCount ?? 0}</Text>
                    <Text type="secondary" style={{ fontSize: 11 }}>edges</Text>
                  </div>
                </Col>
              </Row>

              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4, marginBottom: 8 }}>
                <Tag style={{ fontSize: 10, color: '#94a3b8', margin: 0 }}>
                  <ClockCircleOutlined /> {formatTime(project.createdAt)}
                </Tag>
                <Tag style={{ fontSize: 10, color: '#94a3b8', margin: 0 }}>
                  ID: {project.id.substring(0, 16)}
                </Tag>
              </div>

              {project.nodeCount !== undefined && project.nodeCount > 0 && (
                <div style={{ marginTop: 8, padding: '8px 0', borderTop: '1px solid #f1f5f9' }}>
                  <Text type="secondary" style={{ fontSize: 11 }}>
                    Ratio: {(project.edgeCount / project.nodeCount).toFixed(2)} edges/node
                  </Text>
                </div>
              )}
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

- [ ] **Step 2: 验证编译 + Vite 构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && ./node_modules/.bin/tsc --noEmit --project tsconfig.app.json 2>&1 && ./node_modules/.bin/vite build 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Vite output contains "built in"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/ProjectList.tsx && git commit -m "feat(frontend): add dual-view project list with card/list toggle, IndexedDB preference, rich project info, and delete"`
