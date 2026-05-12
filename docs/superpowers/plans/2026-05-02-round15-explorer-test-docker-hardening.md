# Round 15: GraphExplorer Test + Docker Production Hardening

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐最后一个前端页面测试（GraphExplorer），强化 Docker Compose 生产配置（restart policy、resource limits、health check）。

**Architecture:** GraphExplorer 测试 mock GraphChart 和 NodeDetail 子组件（避免 G6 canvas 渲染问题），测试搜索框、布局选择、过滤器、Reload 按钮、节点计数标签。Docker 添加 restart: unless-stopped、memory limits、backend health check。

**Tech Stack:** Vitest, @testing-library/react, Docker Compose v3

**Risks:**
- GraphExplorer 依赖 GraphChart（G6 canvas）→ 缓解：mock GraphChart 和 NodeDetail 组件
- Docker Compose 变更需要保持向后兼容 → 缓解：只添加增量配置，不改变现有结构

---

### Task 1: GraphExplorer Test

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/GraphExplorer.test.tsx`

- [ ] **Step 1: 创建 GraphExplorer.test.tsx — 测试图谱浏览器页面**

GraphExplorer 是最复杂的前端页面，使用 AntV G6 canvas 渲染。通过 mock GraphChart 和 NodeDetail 子组件来避免 canvas 问题。

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import GraphExplorer from '../GraphExplorer';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ReloadOutlined: createIcon('ReloadOutlined'),
  };
});

vi.mock('../../components/GraphChart', () => ({
  default: () => <div data-testid="graph-chart">Graph Chart Mock</div>,
}));

vi.mock('../../components/NodeDetail', () => ({
  default: ({ open }: { open: boolean }) => open ? <div data-testid="node-detail">Node Detail</div> : null,
}));

vi.mock('../../services/api', () => ({
  getFullGraph: vi.fn(() => Promise.resolve({
    nodes: [
      { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'MethodA' },
      { id: 'n2', type: 'SmaliClass', layer: 'DEX', name: 'ClassB' },
    ],
    edges: [
      { source: 'n1', target: 'n2', type: 'INVOKE_VIRTUAL' },
    ],
  })),
  getNeighbors: vi.fn(() => Promise.resolve({
    nodes: [{ id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'MethodA' }],
    edges: [],
  })),
  searchNodes: vi.fn(() => Promise.resolve([
    { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'MethodA', displayName: 'MethodA' },
  ])),
  getNode: vi.fn(() => Promise.resolve({
    id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'MethodA', displayName: 'MethodA',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
    useSearchParams: () => [new URLSearchParams()],
  };
});

function renderComponent() {
  return render(
    <BrowserRouter>
      <GraphExplorer />
    </BrowserRouter>,
  );
}

describe('GraphExplorer', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Graph Explorer title', () => {
    renderComponent();
    expect(screen.getByText('Graph Explorer')).toBeInTheDocument();
  });

  test('renders search input', () => {
    renderComponent();
    expect(screen.getByPlaceholderText('Search nodes...')).toBeInTheDocument();
  });

  test('renders Reload button', () => {
    renderComponent();
    expect(screen.getByText('Reload')).toBeInTheDocument();
  });

  test('renders node and edge count tags after loading', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('2 nodes')).toBeInTheDocument();
      expect(screen.getByText('1 edges')).toBeInTheDocument();
    });
  });

  test('renders layout select with Force Layout', () => {
    renderComponent();
    expect(screen.getByText('Force Layout')).toBeInTheDocument();
  });

  test('renders GraphChart after data loads', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByTestId('graph-chart')).toBeInTheDocument();
    });
  });

  test('renders layer legend tags', () => {
    renderComponent();
    expect(screen.getByText('APK')).toBeInTheDocument();
    expect(screen.getByText('Smali')).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 验证测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run src/pages/__tests__/GraphExplorer.test.tsx 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "passed"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/GraphExplorer.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add GraphExplorer component tests — 100% page coverage achieved

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: Docker Compose Production Hardening

**Depends on:** None
**Files:**
- Modify: `docker-compose.yml`

- [ ] **Step 1: 增强 docker-compose.yml — 添加 restart policy、resource limits、backend health check**

文件: `docker-compose.yml`（完整替换）

```yaml
services:
  neo4j:
    image: neo4j:5-community
    restart: unless-stopped
    ports:
      - '7474:7474'
      - '7687:7687'
    environment:
      NEO4J_AUTH: neo4j/codegraph123
      NEO4J_PLUGINS: '["apoc"]'
    volumes:
      - neo4j-data:/data
    healthcheck:
      test: ["CMD-SHELL", "cypher-shell -u neo4j -p codegraph123 'RETURN 1'"]
      interval: 10s
      timeout: 5s
      retries: 5
    deploy:
      resources:
        limits:
          memory: 2G

  backend:
    build: .
    restart: unless-stopped
    ports:
      - '43230:43230'
    environment:
      NEO4J_URI: bolt://neo4j:7687
      NEO4J_USER: neo4j
      NEO4J_PASSWORD: codegraph123
      CODEGRAPH_UPLOAD_DIR: /app/uploads
    volumes:
      - uploads:/app/uploads
    depends_on:
      neo4j:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -sf http://localhost:43230/api/v1/graph/health || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
      start_period: 30s
    deploy:
      resources:
        limits:
          memory: 1G

  frontend:
    build: ./frontend
    restart: unless-stopped
    ports:
      - '80:80'
    depends_on:
      - backend
    deploy:
      resources:
        limits:
          memory: 256M

volumes:
  neo4j-data:
  uploads:
```

- [ ] **Step 2: 验证 YAML 语法正确**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && python3 -c "import yaml; yaml.safe_load(open('docker-compose.yml')); print('YAML valid')"`
Expected:
  - Exit code: 0
  - Output: "YAML valid"

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add docker-compose.yml && git commit -m "$(cat <<'EOF'
fix(docker): add restart policies, resource limits, and backend health check

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: Update Documentation

**Depends on:** Task 1, Task 2
**Files:**
- Modify: `CLAUDE.md`
- Modify: `docs/ROADMAP.md`

- [ ] **Step 1: 更新 CLAUDE.md — 前端测试计数**

文件: `CLAUDE.md`

将 `cd frontend && npm test         # Frontend (74 tests)` 更新为 `cd frontend && npm test         # Frontend (81 tests)`

- [ ] **Step 2: 更新 ROADMAP.md — 添加 Round 15 完成记录**

文件: `docs/ROADMAP.md`

在 Round 14 交付内容之后、`---` 分隔线之前添加：

```markdown
## Round 15: Final Frontend Test + Docker Hardening ✅ COMPLETED

**目标：** 补齐最后 1 个前端页面测试，强化 Docker Compose 生产配置

**交付内容：**
- GraphExplorer 测试 — 7 个测试（标题、搜索框、Reload 按钮、节点/边计数、布局选择、GraphChart 渲染、图例标签）
- 前端测试达到 100% 页面覆盖 — 15 个页面全部测试，81 个测试通过
- Docker restart: unless-stopped — 所有 3 个服务自动重启
- Docker 资源限制 — Neo4j 2G、Backend 1G、Frontend 256M
- Docker backend health check — curl /health 端点探测
- 前端测试总数从 74 提升到 81 个
```

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add CLAUDE.md docs/ROADMAP.md docs/superpowers/plans/2026-05-02-round15-explorer-test-docker-hardening.md && git commit -m "$(cat <<'EOF'
docs: update ROADMAP with Round 15 Final Test + Docker Hardening

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
