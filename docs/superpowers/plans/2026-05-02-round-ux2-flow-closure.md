# Frontend UX Round 2 — Flow Closure & Concept Clarity

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 闭环所有用户流程 — 从安全发现可以跳到调用链/图、上传后自动跳转、URL 参数预填充、面包屑导航、页面描述

**Architecture:** 在已有的分组导航和错误处理基础上，增加跨页面导航链接（Security→Chain→Graph）、URL 参数传递、自动跳转、面包屑、页面描述。所有改动遵循 PatternSearch 已有的 Chain/Graph 按钮模式。

**Tech Stack:** React 19, Ant Design 6, TypeScript 6, Vite 8, React Router 7

**Risks:**
- ChainExplorer URL 参数读取需要同步 state 和 URL — 缓解：只在 mount 时读取一次
- ApkManager 自动跳转需要 navigate — 缓解：已有 useNavigate

---

### Task 1: SecurityAssessment 添加 Chain/Graph 操作按钮

**Depends on:** None
**Files:**
- Modify: `frontend/src/pages/SecurityAssessment.tsx:112-119`
- Modify: `frontend/src/pages/__tests__/SecurityAssessment.test.tsx`

- [ ] **Step 1: 替换 View 操作列为 Chain/Graph 多操作**
文件: `frontend/src/pages/SecurityAssessment.tsx:112-119`

```typescript
    {
      title: '',
      key: 'actions',
      width: 140,
      render: (_: unknown, record: SecurityFinding) => (
        <Space size={4}>
          <a onClick={() => handleViewNode(record.nodeId)}>View</a>
          <a onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(record.nodeId)}`)}>Chain</a>
          <a onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(record.nodeId)}`)}>Graph</a>
        </Space>
      ),
    },
```

- [ ] **Step 2: 添加测试验证 Chain/Graph 按钮渲染**
文件: `frontend/src/pages/__tests__/SecurityAssessment.test.tsx`

```typescript
  test('renders action links for findings', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Chain')).toBeInTheDocument();
      expect(screen.getByText('Graph')).toBeInTheDocument();
    });
  });
```

- [ ] **Step 3: 验证**
Run: `cd frontend && npx vitest run src/pages/__tests__/SecurityAssessment.test.tsx --reporter=verbose`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 4: 提交**
Run: `git add frontend/src/pages/SecurityAssessment.tsx frontend/src/pages/__tests__/SecurityAssessment.test.tsx && git commit -m "feat(frontend): add Chain/Graph drill-down buttons to security findings"`

---

### Task 2: ChainExplorer 读取 URL 参数预填充 source/target

**Depends on:** None
**Files:**
- Modify: `frontend/src/pages/ChainExplorer.tsx:1,4,24`

- [ ] **Step 1: 添加 useSearchParams 和 useEffect 读取 URL 参数**
文件: `frontend/src/pages/ChainExplorer.tsx`

修改 import（第 1 行）：
```typescript
import React, { useState, useCallback, useEffect } from 'react';
```

修改 React Router import（第 4 行）：
```typescript
import { useParams, useSearchParams } from 'react-router-dom';
```

在 `useParams` 之后（第 24 行）添加：
```typescript
  const [searchParams] = useSearchParams();
```

在所有 state 声明之后添加 useEffect：
```typescript
  useEffect(() => {
    const source = searchParams.get('source');
    const target = searchParams.get('target');
    if (source) setSourceId(source);
    if (target) setTargetId(target);
  }, []);
```

- [ ] **Step 2: 验证**
Run: `cd frontend && npx vitest run src/pages/__tests__/ChainExplorer.test.tsx --reporter=verbose`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/ChainExplorer.tsx && git commit -m "feat(frontend): pre-fill ChainExplorer source/target from URL params"`

---

### Task 3: ApkManager 上传成功后自动跳转

**Depends on:** None
**Files:**
- Modify: `frontend/src/pages/ApkManager.tsx`

- [ ] **Step 1: 添加 useEffect 自动跳转和提示文本**
文件: `frontend/src/pages/ApkManager.tsx`

修改 import（第 1 行）：
```typescript
import React, { useState, useEffect } from 'react';
```

修改 Typography 解构（添加 Text）：
```typescript
const { Title, Text } = Typography;
```

在 handleUpload 函数之后添加 useEffect：
```typescript
  useEffect(() => {
    if (result && typeof result.projectId === 'string') {
      const timer = setTimeout(() => {
        navigate(`/projects/${result.projectId}`);
      }, 3000);
      return () => clearTimeout(timer);
    }
  }, [result, navigate]);
```

在成功卡片的 "Go to Project Dashboard" 按钮之后添加：
```tsx
<div style={{ marginTop: 8 }}>
  <Text type="secondary" style={{ fontSize: 12 }}>
    Redirecting to dashboard in 3 seconds...
  </Text>
</div>
```

- [ ] **Step 2: 验证**
Run: `cd frontend && npx vitest run src/pages/__tests__/ApkManager.test.tsx --reporter=verbose`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/ApkManager.tsx && git commit -m "feat(frontend): auto-redirect to dashboard after successful APK upload"`

---

### Task 4: ProjectLayout 添加面包屑导航

**Depends on:** None
**Files:**
- Modify: `frontend/src/layouts/ProjectLayout.tsx`

- [ ] **Step 1: 添加 Breadcrumb 组件**
文件: `frontend/src/layouts/ProjectLayout.tsx`

在 antd import 中添加 Breadcrumb：
```typescript
import { Layout, Menu, Typography, Space, Spin, Tag, Empty, Button, Breadcrumb } from 'antd';
```

在 `sideMenuItems` 定义之后添加页面标签映射和面包屑：
```typescript
  const pageLabels: Record<string, string> = {
    [basePath]: 'Dashboard',
    [`${basePath}/security`]: 'Security',
    [`${basePath}/entrypoints`]: 'Entry Points',
    [`${basePath}/frameworks`]: 'Frameworks',
    [`${basePath}/analysis`]: 'Deep Analysis',
    [`${basePath}/graph`]: 'Call Graph',
    [`${basePath}/chain`]: 'Chain Trace',
    [`${basePath}/strings`]: 'Strings',
    [`${basePath}/patterns`]: 'Patterns',
    [`${basePath}/nodes`]: 'Node List',
    [`${basePath}/upload`]: 'Upload APK',
    [`${basePath}/diff`]: 'Diff',
  };

  const breadcrumbItems = [
    { title: <a onClick={() => navigate('/projects')}>Projects</a> },
    { title: project ? project.name : projectId },
    { title: pageLabels[location.pathname] || 'Page' },
  ];
```

在 Content 区域（loading/error 判断之前）插入面包屑：
```tsx
{!loading && !loadError && project && (
  <Breadcrumb items={breadcrumbItems} style={{ marginBottom: 16 }} />
)}
```

- [ ] **Step 2: 验证**
Run: `cd frontend && npx vitest run --reporter=verbose 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - 98 tests passed

- [ ] **Step 3: 提交**
Run: `git add frontend/src/layouts/ProjectLayout.tsx && git commit -m "feat(frontend): add breadcrumb navigation to project layout"`

---

### Task 5: 所有页面添加描述副标题

**Depends on:** None
**Files:**
- Modify: 12 个页面文件（添加 Text import + 描述文本）

- [ ] **Step 1: 批量添加页面描述**

每个页面在 `<Title level={3}>` 之后添加描述：

```tsx
<Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13 }}>
  [描述文本]
</Text>
```

| 文件 | 描述 | 需要添加 Text import? |
|------|------|---------------------|
| Dashboard.tsx | Project overview with key metrics and quick access to analysis tools | No |
| SecurityAssessment.tsx | Automated vulnerability scan detecting crypto misuse, data leaks, and insecure patterns | No |
| ChainExplorer.tsx | Trace method call chains and find shortest paths between code nodes | No |
| GraphExplorer.tsx | Interactive visualization of the APK's call graph with filtering and search | Yes |
| NodeBrowser.tsx | Browse and search all code nodes (classes, methods, fields) in the project | Yes |
| PatternSearch.tsx | Search for code patterns including crypto, network, file I/O, reflection, and native methods | No |
| StringSearch.tsx | Search string constants across the APK to find URLs, keys, error messages, and more | No |
| EntryPointAnalysis.tsx | Identify Android components (Activities, Services, Receivers) and their reachability | No |
| FrameworkDetection.tsx | Detect third-party libraries, SDKs, and anti-analysis protections | No |
| AnalysisDashboard.tsx | Deep node analysis with reachability, permissions, data flow, and caller tracing | No |
| ApkManager.tsx | Upload an APK or DEX file to analyze its code structure | Yes |
| ProjectDiff.tsx | Compare two projects to identify added, removed, and common code nodes | No |

需要添加 Text import 的文件：
- `GraphExplorer.tsx`: `const { Title } = Typography;` → `const { Title, Text } = Typography;`
- `NodeBrowser.tsx`: `const { Title } = Typography;` → `const { Title, Text } = Typography;`
- `ApkManager.tsx`: `const { Title } = Typography;` → `const { Title, Text } = Typography;`（Task 3 已改）

- [ ] **Step 2: 验证**
Run: `cd frontend && npx vitest run --reporter=verbose 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - 98 tests passed

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/ && git commit -m "feat(frontend): add page description subtitles for conceptual clarity"`

---

## Verification

1. 全部测试通过：`cd frontend && npm test`
2. 启动前端：`cd frontend && npm run dev`
3. 验证面包屑：进入项目 → 侧边栏切换页面 → 面包屑显示正确路径
4. 验证 Chain 按钮：Security 页面 → 点击 finding 的 Chain → ChainExplorer 预填充 source
5. 验证 Graph 按钮：Security 页面 → 点击 finding 的 Graph → GraphExplorer 加载该节点
6. 验证上传跳转：上传 APK → 成功后 3s 自动跳转到 Dashboard
