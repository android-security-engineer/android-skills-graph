# Product Landing Page Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 Code Graph 产品创建独立首页，展示产品定位、核心能力、快速操作入口，替代当前 `/` 路由直接显示项目列表的简陋体验。

**Architecture:** 首页为纯前端展示页，数据流：用户访问 `/` → Home 组件渲染 Hero 区 + 功能特性卡片 + 系统状态检查 + 快速入口 → 用户点击 "Upload APK" 或 "View Projects" 进入业务流程。首页通过 API `/api/v1/projects` 获取项目数量用于状态展示，失败时静默降级。

**Tech Stack:** React 19, Ant Design 6, TypeScript, React Router 7 (useNavigate)

**Risks:**
- 首页引入 API 调用（listProjects），若后端未启动需优雅降级 → 缓解：API 失败时不显示项目统计，用静默 fallback
- 修改 `/` 路由可能影响用户书签 → 缓解：`/projects` 路径保持不变，用户仍可直接访问项目列表

---

### Task 1: 创建 Home 首页组件

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/Home.tsx`

- [ ] **Step 1: 创建 Home.tsx — 产品首页，包含 Hero、特性卡片、系统状态、快速入口**

```typescript
// frontend/src/pages/Home.tsx
import React, { useEffect, useState } from 'react';
import { Typography, Button, Row, Col, Card, Space, Tag, Divider } from 'antd';
import {
  RocketOutlined,
  SafetyCertificateOutlined,
  ApartmentOutlined,
  SearchOutlined,
  CloudUploadOutlined,
  BugOutlined,
  SwapRightOutlined,
  ApiOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  RightOutlined,
  CodeOutlined,
  DatabaseOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { listProjects } from '../services/api';

const { Title, Text, Paragraph } = Typography;

interface SystemStatus {
  loaded: boolean;
  backendOk: boolean;
  projectCount: number;
}

const Home: React.FC = () => {
  const navigate = useNavigate();
  const [status, setStatus] = useState<SystemStatus>({
    loaded: false,
    backendOk: false,
    projectCount: 0,
  });

  useEffect(() => {
    listProjects()
      .then((projects) => {
        setStatus({ loaded: true, backendOk: true, projectCount: projects.length });
      })
      .catch(() => {
        setStatus((s) => ({ ...s, loaded: true, backendOk: false }));
      });
  }, []);

  const features = [
    {
      icon: <ApartmentOutlined style={{ fontSize: 28, color: '#2563eb' }} />,
      title: 'Call Graph',
      desc: 'Interactive code relationship visualization with call chains and dependency mapping',
      tag: 'Explorer',
    },
    {
      icon: <SafetyCertificateOutlined style={{ fontSize: 28, color: '#ef4444' }} />,
      title: 'Security Analysis',
      desc: 'Detect crypto weaknesses, data leaks, and permission risks in bytecode',
      tag: 'Analysis',
    },
    {
      icon: <RocketOutlined style={{ fontSize: 28, color: '#3b82f6' }} />,
      title: 'Entry Points',
      desc: 'Identify app components, intent filters, and exposed interfaces',
      tag: 'Analysis',
    },
    {
      icon: <SearchOutlined style={{ fontSize: 28, color: '#10b981' }} />,
      title: 'String & Pattern Search',
      desc: 'Search strings, URLs, and detect known vulnerability patterns across the codebase',
      tag: 'Explorer',
    },
    {
      icon: <SwapRightOutlined style={{ fontSize: 28, color: '#8b5cf6' }} />,
      title: 'Chain Tracing',
      desc: 'Trace execution paths, data flows, and cross-layer JNI bridges',
      tag: 'Analysis',
    },
    {
      icon: <BugOutlined style={{ fontSize: 28, color: '#f59e0b' }} />,
      title: 'Framework Detection',
      desc: 'Identify third-party SDKs, libraries, and anti-analysis protections',
      tag: 'Analysis',
    },
  ];

  return (
    <div style={{ maxWidth: 1100, margin: '0 auto' }}>
      {/* Hero */}
      <div style={{ textAlign: 'center', padding: '60px 20px 40px' }}>
        <div style={{ marginBottom: 16 }}>
          <CodeOutlined style={{ fontSize: 48, color: '#2563eb' }} />
        </div>
        <Title level={1} style={{ margin: 0, marginBottom: 12, color: '#0f172a', fontSize: 42, fontWeight: 800, lineHeight: 1.2 }}>
          Code Graph
        </Title>
        <Paragraph style={{ fontSize: 18, color: '#64748b', maxWidth: 560, margin: '0 auto 32px', lineHeight: 1.6 }}>
          APK reverse engineering knowledge graph.
          Parse, analyze, and explore code relationships at scale.
        </Paragraph>
        <Space size={16}>
          <Button
            type="primary"
            size="large"
            icon={<CloudUploadOutlined />}
            onClick={() => navigate('/projects/new/upload')}
            style={{ height: 48, paddingInline: 32, borderRadius: 6, fontSize: 15, fontWeight: 600 }}
          >
            Upload APK
          </Button>
          <Button
            size="large"
            icon={<ApartmentOutlined />}
            onClick={() => navigate('/projects')}
            style={{ height: 48, paddingInline: 32, borderRadius: 6, fontSize: 15 }}
          >
            View Projects
          </Button>
        </Space>
      </div>

      {/* System Status */}
      <Card
        size="small"
        style={{ maxWidth: 480, margin: '0 auto 48px', borderRadius: 6, border: '1px solid #e2e8f0' }}
      >
        <Space size={24} style={{ width: '100%', justifyContent: 'center' }}>
          <Space size={6}>
            <ApiOutlined style={{ color: '#64748b' }} />
            <Text type="secondary" style={{ fontSize: 13 }}>API</Text>
            {status.loaded ? (
              status.backendOk ? (
                <Tag color="success" style={{ margin: 0, fontSize: 11 }}>Online</Tag>
              ) : (
                <Tag color="error" style={{ margin: 0, fontSize: 11 }}>Offline</Tag>
              )
            ) : (
              <Tag style={{ margin: 0, fontSize: 11 }}>...</Tag>
            )}
          </Space>
          <Space size={6}>
            <DatabaseOutlined style={{ color: '#64748b' }} />
            <Text type="secondary" style={{ fontSize: 13 }}>Projects</Text>
            <Text strong style={{ fontSize: 13 }}>{status.loaded && status.backendOk ? status.projectCount : '-'}</Text>
          </Space>
          <Space size={6}>
            <ThunderboltOutlined style={{ color: '#64748b' }} />
            <Text type="secondary" style={{ fontSize: 13 }}>Engine</Text>
            <Tag color="processing" style={{ margin: 0, fontSize: 11 }}>Neo4j</Tag>
          </Space>
        </Space>
      </Card>

      {/* Features Grid */}
      <Title level={4} style={{ textAlign: 'center', marginBottom: 24, color: '#334155' }}>
        What You Can Do
      </Title>
      <Row gutter={[16, 16]} style={{ marginBottom: 48 }}>
        {features.map((f) => (
          <Col key={f.title} xs={24} sm={12} md={8}>
            <Card
              hoverable
              style={{ height: '100%', borderRadius: 8, border: '1px solid #e2e8f0' }}
              styles={{ body: { padding: 20 } }}
            >
              <Space direction="vertical" size={8} style={{ width: '100%' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  {f.icon}
                  <Tag style={{ fontSize: 10, margin: 0 }}>{f.tag}</Tag>
                </div>
                <Text strong style={{ fontSize: 15, color: '#1e293b' }}>{f.title}</Text>
                <Text type="secondary" style={{ fontSize: 13, lineHeight: 1.5 }}>{f.desc}</Text>
              </Space>
            </Card>
          </Col>
        ))}
      </Row>

      {/* Workflow */}
      <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 48 }}>
        <Title level={5} style={{ textAlign: 'center', marginBottom: 24, color: '#334155' }}>
          How It Works
        </Title>
        <Row gutter={16} align="middle">
          <Col span={7} style={{ textAlign: 'center' }}>
            <CloudUploadOutlined style={{ fontSize: 32, color: '#2563eb', marginBottom: 8 }} />
            <div><Text strong style={{ color: '#1e293b' }}>1. Upload APK</Text></div>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Drop APK or DEX file</Text></div>
          </Col>
          <Col span={1} style={{ textAlign: 'center' }}>
            <RightOutlined style={{ color: '#cbd5e1' }} />
          </Col>
          <Col span={7} style={{ textAlign: 'center' }}>
            <DatabaseOutlined style={{ fontSize: 32, color: '#8b5cf6', marginBottom: 8 }} />
            <div><Text strong style={{ color: '#1e293b' }}>2. Auto Parse</Text></div>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Build code knowledge graph</Text></div>
          </Col>
          <Col span={1} style={{ textAlign: 'center' }}>
            <RightOutlined style={{ color: '#cbd5e1' }} />
          </Col>
          <Col span={7} style={{ textAlign: 'center' }}>
            <SearchOutlined style={{ fontSize: 32, color: '#10b981', marginBottom: 8 }} />
            <div><Text strong style={{ color: '#1e293b' }}>3. Explore & Analyze</Text></div>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Query, trace, visualize</Text></div>
          </Col>
        </Row>
      </Card>

      {/* Quick Start */}
      {status.loaded && status.backendOk && status.projectCount === 0 && (
        <div style={{ textAlign: 'center', padding: '20px 0 40px' }}>
          <Divider />
          <Title level={5} style={{ color: '#64748b', fontWeight: 400 }}>
            No projects yet — upload an APK to get started
          </Title>
          <Button
            type="primary"
            size="large"
            icon={<CloudUploadOutlined />}
            onClick={() => navigate('/projects/new/upload')}
            style={{ marginTop: 12, height: 44, paddingInline: 28, borderRadius: 6 }}
          >
            Upload Your First APK
          </Button>
        </div>
      )}

      {status.loaded && status.backendOk && status.projectCount > 0 && (
        <div style={{ textAlign: 'center', padding: '20px 0 40px' }}>
          <Divider />
          <Space size={24}>
            <Button size="large" onClick={() => navigate('/projects')}>
              View {status.projectCount} Project{status.projectCount > 1 ? 's' : ''}
            </Button>
            <Button size="large" type="primary" icon={<CloudUploadOutlined />} onClick={() => navigate('/projects/new/upload')}>
              Upload New APK
            </Button>
          </Space>
        </div>
      )}

      {/* Footer */}
      <div style={{ textAlign: 'center', padding: '24px 0', borderTop: '1px solid #f1f5f9' }}>
        <Text type="secondary" style={{ fontSize: 12 }}>
          Code Graph — Powered by Neo4j, Spring Boot, React
        </Text>
      </div>
    </div>
  );
};

export default Home;
```

- [ ] **Step 2: 验证 Home 组件编译通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit --pretty 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

---

### Task 2: 修改路由 — 将 `/` 指向 Home 首页

**Depends on:** Task 1
**Files:**
- Modify: `frontend/src/App.tsx:16-58`

- [ ] **Step 1: 添加 Home lazy import 到 App.tsx**
文件: `frontend/src/App.tsx:16`（在 About import 之后添加）

```typescript
const Home = lazy(() => import('./pages/Home'));
```

- [ ] **Step 2: 修改路由配置，将 `/` 指向 Home 而非 ProjectList**
文件: `frontend/src/App.tsx:57-59`（替换 RootLayout 下的路由）

将：
```typescript
<Route path="/" element={<ProjectList />} />
```

替换为：
```typescript
<Route path="/" element={<Home />} />
```

完整替换区域为 RootLayout children（约第 57-60 行）：
```typescript
<Route element={<RootLayout />}>
  <Route path="/" element={<Home />} />
  <Route path="/projects" element={<ProjectList />} />
  <Route path="/about" element={<About />} />
</Route>
```

- [ ] **Step 3: 验证路由编译通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit --pretty 2>&1 | tail -5`
Expected:
  - Exit code: 0

---

### Task 3: 首页测试 + 全量测试验证

**Depends on:** Task 2
**Files:**
- Create: `frontend/src/pages/__tests__/Home.test.tsx`

- [ ] **Step 1: 创建 Home 首页测试文件**

```typescript
// frontend/src/pages/__tests__/Home.test.tsx
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import Home from '../Home';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    RocketOutlined: createIcon('RocketOutlined'),
    SafetyCertificateOutlined: createIcon('SafetyCertificateOutlined'),
    ApartmentOutlined: createIcon('ApartmentOutlined'),
    SearchOutlined: createIcon('SearchOutlined'),
    CloudUploadOutlined: createIcon('CloudUploadOutlined'),
    BugOutlined: createIcon('BugOutlined'),
    SwapRightOutlined: createIcon('SwapRightOutlined'),
    ApiOutlined: createIcon('ApiOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
    CloseCircleOutlined: createIcon('CloseCircleOutlined'),
    RightOutlined: createIcon('RightOutlined'),
    CodeOutlined: createIcon('CodeOutlined'),
    DatabaseOutlined: createIcon('DatabaseOutlined'),
    ThunderboltOutlined: createIcon('ThunderboltOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  listProjects: vi.fn(() => Promise.resolve([
    { id: 'p1', name: 'test-project', createdAt: new Date().toISOString() },
  ])),
}));

function renderHome() {
  return render(
    <BrowserRouter>
      <Home />
    </BrowserRouter>,
  );
}

describe('Home', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Code Graph title', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('Code Graph')).toBeInTheDocument();
    });
  });

  test('renders Upload APK button', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('Upload APK')).toBeInTheDocument();
    });
  });

  test('renders View Projects button', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('View Projects')).toBeInTheDocument();
    });
  });

  test('renders feature cards', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('Call Graph')).toBeInTheDocument();
      expect(screen.getByText('Security Analysis')).toBeInTheDocument();
      expect(screen.getByText('Entry Points')).toBeInTheDocument();
    });
  });

  test('renders How It Works section', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('How It Works')).toBeInTheDocument();
      expect(screen.getByText('1. Upload APK')).toBeInTheDocument();
      expect(screen.getByText('3. Explore & Analyze')).toBeInTheDocument();
    });
  });

  test('renders API status indicator', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('API')).toBeInTheDocument();
    });
  });

  test('shows project count when backend is online', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('1')).toBeInTheDocument();
    });
  });
});
```

- [ ] **Step 2: 运行全量前端测试**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run --reporter=verbose 2>&1 | tail -30`
Expected:
  - Exit code: 0
  - Output contains: "Tests" and passed count

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/Home.tsx frontend/src/pages/__tests__/Home.test.tsx frontend/src/App.tsx && git commit -m "$(cat <<'EOF'
feat(frontend): add product landing page with hero, features, and system status

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
