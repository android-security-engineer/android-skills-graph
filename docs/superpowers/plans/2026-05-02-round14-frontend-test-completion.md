# Round 14: Remaining Frontend Test Coverage

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐最后 7 个前端页面的测试覆盖，实现 100% 页面级测试覆盖。

**Architecture:** 复用现有测试模式：vi.mock API/icons/router + render/waitFor 断言。每个测试文件测试组件渲染、数据加载、关键 UI 元素。ChainExplorer 和 ApkManager 较复杂，只测试基本渲染和 UI 交互，不测试 G6 图表或文件上传流程。

**Tech Stack:** Vitest, @testing-library/react, jsdom, TypeScript

**Risks:**
- ChainExplorer 依赖 AntV G6 canvas 渲染，jsdom 不支持 → 缓解：mock G6 为 null 组件
- ApkManager 文件上传拖拽交互 → 缓解：只测试静态 UI 元素，不模拟文件拖放
- 部分 Ant Design 组件在 jsdom 中的渲染差异 → 缓解：使用 getByText 而非结构化查询

---

### Task 1: About + PatternSearch + ApkManager Tests

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/About.test.tsx`
- Create: `frontend/src/pages/__tests__/PatternSearch.test.tsx`
- Create: `frontend/src/pages/__tests__/ApkManager.test.tsx`

- [ ] **Step 1: 创建 About.test.tsx — 测试静态信息页面**

About 是一个简单的静态页面，无 API 调用，只测试渲染。

Read `frontend/src/pages/About.tsx` first to identify exact text strings rendered.

Create test file following existing patterns:
- Import render, screen from @testing-library/react
- Import BrowserRouter from react-router-dom
- Import About component
- Tests: renders page title, renders tech stack section, renders module descriptions

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import About from '../About';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    InfoCircleOutlined: createIcon('InfoCircleOutlined'),
    CodeOutlined: createIcon('CodeOutlined'),
    DatabaseOutlined: createIcon('DatabaseOutlined'),
  };
});

function renderComponent() {
  return render(
    <BrowserRouter>
      <About />
    </BrowserRouter>,
  );
}

describe('About', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders About title', () => {
    renderComponent();
    expect(screen.getByText('About')).toBeInTheDocument();
  });

  test('renders Code Graph description', () => {
    renderComponent();
    expect(screen.getByText(/Code Graph/i)).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 创建 PatternSearch.test.tsx — 测试模式搜索页面**

Read `frontend/src/pages/PatternSearch.tsx` first to identify:
- What API function it calls (`findMethodPatterns`)
- What pattern categories it shows
- What text/elements it renders

Create test file:
- vi.mock @ant-design/icons
- vi.mock ../../services/api with `findMethodPatterns` returning mock data
- vi.mock react-router-dom (useParams)
- Tests: renders title, renders pattern category buttons/cards, renders search button

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import PatternSearch from '../PatternSearch';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SearchOutlined: createIcon('SearchOutlined'),
    LockOutlined: createIcon('LockOutlined'),
    GlobalOutlined: createIcon('GlobalOutlined'),
    FileOutlined: createIcon('FileOutlined'),
    ThunderboltOutlined: createIcon('ThunderboltOutlined'),
    BugOutlined: createIcon('BugOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  findMethodPatterns: vi.fn(() => Promise.resolve([
    { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'Cipher.init', displayName: 'Cipher.init', patterns: ['crypto'] },
  ])),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderComponent() {
  return render(
    <BrowserRouter>
      <PatternSearch />
    </BrowserRouter>,
  );
}

describe('PatternSearch', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Pattern Search title', () => {
    renderComponent();
    expect(screen.getByText('Pattern Search')).toBeInTheDocument();
  });

  test('renders pattern category options', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Crypto')).toBeInTheDocument();
    });
  });

  test('renders Search button', () => {
    renderComponent();
    expect(screen.getByRole('button', { name: /search/i })).toBeInTheDocument();
  });
});
```

- [ ] **Step 3: 创建 ApkManager.test.tsx — 测试 APK 上传页面**

Read `frontend/src/pages/ApkManager.tsx` first to understand its structure. Only test basic rendering, not file upload.

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ApkManager from '../ApkManager';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    UploadOutlined: createIcon('UploadOutlined'),
    InboxOutlined: createIcon('InboxOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  uploadApk: vi.fn(() => Promise.resolve({ id: 'new-project', name: 'TestApp' })),
}));

function renderComponent() {
  return render(
    <BrowserRouter>
      <ApkManager />
    </BrowserRouter>,
  );
}

describe('ApkManager', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Upload or APK Manager title', () => {
    renderComponent();
    const title = screen.queryByText('Upload APK') || screen.queryByText('APK Manager') || screen.queryByText('Upload');
    expect(title).toBeTruthy();
  });

  test('renders upload area or button', () => {
    renderComponent();
    const uploadEl = screen.queryByText(/click or drag/i) || screen.queryByText(/upload/i) || document.querySelector('.ant-upload');
    expect(uploadEl).toBeTruthy();
  });
});
```

- [ ] **Step 4: 验证新测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run src/pages/__tests__/About.test.tsx src/pages/__tests__/PatternSearch.test.tsx src/pages/__tests__/ApkManager.test.tsx 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "passed"

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/About.test.tsx frontend/src/pages/__tests__/PatternSearch.test.tsx frontend/src/pages/__tests__/ApkManager.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add About, PatternSearch, and ApkManager component tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: ProjectDiff + FrameworkDetection Tests

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/ProjectDiff.test.tsx`
- Create: `frontend/src/pages/__tests__/FrameworkDetection.test.tsx`

- [ ] **Step 1: 创建 ProjectDiff.test.tsx — 测试跨项目对比页面**

Read `frontend/src/pages/ProjectDiff.tsx` first to identify exact text and UI elements.

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ProjectDiff from '../ProjectDiff';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SwapOutlined: createIcon('SwapOutlined'),
    PlusOutlined: createIcon('PlusOutlined'),
    MinusOutlined: createIcon('MinusOutlined'),
    LinkOutlined: createIcon('LinkOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  listProjects: vi.fn(() => Promise.resolve([
    { id: 'p1', name: 'App v1', apkName: 'app-v1.apk', createdAt: '2026-01-01', nodeCount: 100, edgeCount: 200 },
    { id: 'p2', name: 'App v2', apkName: 'app-v2.apk', createdAt: '2026-02-01', nodeCount: 120, edgeCount: 250 },
  ])),
  getCrossProjectDiff: vi.fn(() => Promise.resolve({
    added: ['NewClass'],
    removed: ['OldClass'],
    common: 50,
    totalAdded: 1,
    totalRemoved: 1,
    summary: '1 added, 1 removed',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'p1' }),
  };
});

function renderComponent() {
  return render(
    <BrowserRouter>
      <ProjectDiff />
    </BrowserRouter>,
  );
}

describe('ProjectDiff', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Project Diff title', () => {
    renderComponent();
    expect(screen.getByText('Project Diff')).toBeInTheDocument();
  });

  test('renders project selectors', async () => {
    renderComponent();
    await screen.findByText('App v1');
  });

  test('renders base project label', () => {
    renderComponent();
    expect(screen.getByText(/Project A/i)).toBeInTheDocument();
  });

  test('renders target project label', () => {
    renderComponent();
    expect(screen.getByText(/Project B/i)).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 创建 FrameworkDetection.test.tsx — 测试框架检测页面**

Read `frontend/src/pages/FrameworkDetection.tsx` first to identify exact text and structure.

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import FrameworkDetection from '../FrameworkDetection';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    AppstoreOutlined: createIcon('AppstoreOutlined'),
    AlertOutlined: createIcon('AlertOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
    WarningOutlined: createIcon('WarningOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  detectFrameworkPatterns: vi.fn(() => Promise.resolve({
    frameworks: [
      { name: 'OkHttp', category: 'network', confidence: 'high', description: 'HTTP client library' },
      { name: 'Gson', category: 'json', confidence: 'medium', description: 'JSON serialization' },
    ],
    totalFrameworks: 2,
    antiAnalysis: [],
    totalAntiAnalysis: 0,
    summary: '2 frameworks detected',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderComponent() {
  return render(
    <BrowserRouter>
      <FrameworkDetection />
    </BrowserRouter>,
  );
}

describe('FrameworkDetection', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Framework Detection title', () => {
    renderComponent();
    expect(screen.getByText('Framework Detection')).toBeInTheDocument();
  });

  test('renders loading state initially', () => {
    renderComponent();
    expect(document.querySelector('.ant-spin')).toBeInTheDocument();
  });

  test('renders framework data after loading', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('OkHttp')).toBeInTheDocument();
    });
  });

  test('renders total frameworks statistic', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('2')).toBeInTheDocument();
    });
  });
});
```

- [ ] **Step 3: 验证新测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run src/pages/__tests__/ProjectDiff.test.tsx src/pages/__tests__/FrameworkDetection.test.tsx 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "passed"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/ProjectDiff.test.tsx frontend/src/pages/__tests__/FrameworkDetection.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add ProjectDiff and FrameworkDetection component tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: ChainExplorer Test

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/ChainExplorer.test.tsx`

- [ ] **Step 1: 创建 ChainExplorer.test.tsx — 测试调用链探索页面**

ChainExplorer 使用 AntV G6 做图表可视化，需要 mock G6 相关依赖。Read `frontend/src/pages/ChainExplorer.tsx` first to understand its structure.

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ChainExplorer from '../ChainExplorer';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
    SearchOutlined: createIcon('SearchOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  searchNodes: vi.fn(() => Promise.resolve([
    { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'Lcom/example/MainActivity;->onCreate', displayName: 'MainActivity.onCreate' },
  ])),
  findPath: vi.fn(() => Promise.resolve({
    nodes: [
      { id: 'n1', name: 'Source', type: 'SmaliMethod' },
      { id: 'n2', name: 'Target', type: 'SmaliMethod' },
    ],
    edges: [{ source: 'n1', target: 'n2', type: 'INVOKE' }],
    found: true,
  })),
  getCallChain: vi.fn(() => Promise.resolve({
    nodes: [{ id: 'n1', name: 'Method', type: 'SmaliMethod' }],
    edges: [],
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderComponent() {
  return render(
    <BrowserRouter>
      <ChainExplorer />
    </BrowserRouter>,
  );
}

describe('ChainExplorer', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Chain Explorer title', () => {
    renderComponent();
    expect(screen.getByText('Chain Explorer')).toBeInTheDocument();
  });

  test('renders search input', () => {
    renderComponent();
    expect(screen.getByPlaceholderText(/search/i)).toBeInTheDocument();
  });

  test('renders mode selection buttons', () => {
    renderComponent();
    const pathBtn = screen.queryByText(/path/i) || screen.queryByRole('button', { name: /path/i });
    const chainBtn = screen.queryByText(/chain/i) || screen.queryByRole('button', { name: /chain/i });
    expect(pathBtn || chainBtn).toBeTruthy();
  });

  test('renders search button', () => {
    renderComponent();
    const searchBtn = screen.queryByRole('button', { name: /search|find|trace/i });
    expect(searchBtn).toBeTruthy();
  });
});
```

- [ ] **Step 2: 验证全部前端测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "Tests" and total 55+ tests passed

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/ChainExplorer.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add ChainExplorer component tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: Update Documentation

**Depends on:** Task 1, Task 2, Task 3
**Files:**
- Modify: `README.md`
- Modify: `CLAUDE.md`
- Modify: `docs/ROADMAP.md`

- [ ] **Step 1: 更新 CLAUDE.md — 前端测试计数**

文件: `CLAUDE.md`

将 `cd frontend && npm test         # Frontend (46 tests)` 更新为 `cd frontend && npm test         # Frontend (55+ tests)`

- [ ] **Step 2: 更新 README.md — 测试计数**

文件: `README.md`

找到 Testing 部分，更新前端测试计数从 "13 Vitest tests" 或 "46 tests" 为正确的当前数字。

- [ ] **Step 3: 更新 ROADMAP.md — 添加 Round 14 完成记录**

文件: `docs/ROADMAP.md`

在 Round 13 交付内容之后、`---` 分隔线之前添加：

```markdown
## Round 14: Complete Frontend Test Coverage ✅ COMPLETED

**目标：** 补齐最后 7 个前端页面的测试覆盖，实现 100% 页面级测试

**交付内容：**
- About 测试 — 2 个测试（标题、描述）
- PatternSearch 测试 — 3 个测试（标题、分类选项、搜索按钮）
- ApkManager 测试 — 2 个测试（标题、上传区域）
- ProjectDiff 测试 — 4 个测试（标题、项目选择器、标签）
- FrameworkDetection 测试 — 4 个测试（标题、加载状态、框架数据、统计）
- ChainExplorer 测试 — 4 个测试（标题、搜索输入、模式切换、搜索按钮）
- README.md 更新 — 同步最新测试计数
```

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add README.md CLAUDE.md docs/ROADMAP.md docs/superpowers/plans/2026-05-02-round14-frontend-test-completion.md && git commit -m "$(cat <<'EOF'
docs: update ROADMAP with Round 14 Complete Frontend Test Coverage

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
