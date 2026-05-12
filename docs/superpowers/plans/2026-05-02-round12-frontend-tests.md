# Round 12: Frontend Test Coverage Expansion

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 将前端测试从 2 个测试文件扩展到 6 个，覆盖 SecurityAssessment、EntryPointAnalysis、ProjectList、NodeBrowser、AnalysisDashboard、StringSearch 六个关键页面，提升前端测试覆盖率。

**Architecture:** 复用 Dashboard.test.tsx 的测试模式：vi.mock API 模块 + vi.mock @ant-design/icons + vi.mock react-router-dom + React Testing Library render/waitFor 断言。每个测试文件测试组件渲染、数据加载、关键 UI 元素存在性。

**Tech Stack:** Vitest, @testing-library/react, jsdom, TypeScript

**Risks:**
- 部分 ECharts 组件可能在 jsdom 中渲染失败 → 缓解：mock echarts-for-react
- AnalysisDashboard 有复杂交互 → 缓解：只测试渲染和基本交互，不测试完整流程

---

### Task 1: SecurityAssessment + EntryPointAnalysis Tests

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/SecurityAssessment.test.tsx`
- Create: `frontend/src/pages/__tests__/EntryPointAnalysis.test.tsx`

- [ ] **Step 1: 创建 SecurityAssessment.test.tsx**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import SecurityAssessment from '../SecurityAssessment';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ShieldOutlined: createIcon('ShieldOutlined'),
    WarningOutlined: createIcon('WarningOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
    ExclamationCircleOutlined: createIcon('ExclamationCircleOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  getSecurityAssessment: vi.fn(() => Promise.resolve({
    findings: [
      { nodeId: 'n1', nodeName: 'testMethod', nodeType: 'SmaliMethod', patternId: 'hardcoded_key', description: 'Hardcoded key found', severity: 'high', confidence: 'high', matchedKeywords: ['key'] },
    ],
    riskLevel: 'high',
    highSeverityCount: 1,
    mediumSeverityCount: 0,
    totalFindings: 1,
    categories: ['crypto'],
    totalScanned: 100,
    summary: '1 high severity finding',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

vi.mock('echarts-for-react', () => ({
  default: () => null,
}));

function renderComponent() {
  return render(
    <BrowserRouter>
      <SecurityAssessment />
    </BrowserRouter>,
  );
}

describe('SecurityAssessment', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Security Assessment title', async () => {
    renderComponent();
    expect(screen.getByText('Security Assessment')).toBeInTheDocument();
  });

  test('renders loading spinner initially', () => {
    renderComponent();
    expect(document.querySelector('.ant-spin')).toBeInTheDocument();
  });

  test('renders Risk Level statistic after loading', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Risk Level')).toBeInTheDocument();
    });
  });

  test('renders Total Findings statistic', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Total Findings')).toBeInTheDocument();
    });
  });

  test('renders High Severity statistic', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('High Severity')).toBeInTheDocument();
    });
  });

  test('renders findings table with data', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('hardcoded_key')).toBeInTheDocument();
    });
  });

  test('renders Severity Distribution chart', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Severity Distribution')).toBeInTheDocument();
    });
  });
});
```

- [ ] **Step 2: 创建 EntryPointAnalysis.test.tsx**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import EntryPointAnalysis from '../EntryPointAnalysis';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    RocketOutlined: createIcon('RocketOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  getEntryPoints: vi.fn(() => Promise.resolve({
    entryPoints: [
      { id: 'ep1', name: 'MainActivity', type: 'Activity', displayName: 'Main Activity', isLauncher: true, actions: ['android.intent.action.MAIN'], reachableCount: 15, reachable: [{ id: 'r1', name: 'onCreate', type: 'SmaliMethod' }] },
    ],
    totalEntryPoints: 4,
    launcherCount: 1,
    countByType: { Activity: 2, Service: 1, Receiver: 1 },
    summary: '4 entry points found',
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
      <EntryPointAnalysis />
    </BrowserRouter>,
  );
}

describe('EntryPointAnalysis', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Entry Points title', async () => {
    renderComponent();
    expect(screen.getByText('Entry Points')).toBeInTheDocument();
  });

  test('renders Total Entry Points statistic after loading', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Total Entry Points')).toBeInTheDocument();
    });
  });

  test('renders Launcher Count statistic', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Launcher')).toBeInTheDocument();
    });
  });

  test('renders entry points table with data', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('MainActivity')).toBeInTheDocument();
    });
  });

  test('renders type distribution tags', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Activity')).toBeInTheDocument();
    });
  });
});
```

- [ ] **Step 3: 验证新测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run src/pages/__tests__/SecurityAssessment.test.tsx src/pages/__tests__/EntryPointAnalysis.test.tsx 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "Tests" and "passed"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/SecurityAssessment.test.tsx frontend/src/pages/__tests__/EntryPointAnalysis.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add SecurityAssessment and EntryPointAnalysis component tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: ProjectList + NodeBrowser Tests

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/ProjectList.test.tsx`
- Create: `frontend/src/pages/__tests__/NodeBrowser.test.tsx`

- [ ] **Step 1: 创建 ProjectList.test.tsx**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ProjectList from '../ProjectList';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    PlusOutlined: createIcon('PlusOutlined'),
    AppstoreOutlined: createIcon('AppstoreOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  listProjects: vi.fn(() => Promise.resolve([
    { id: 'p1', name: 'TestApp', apkName: 'test.apk', createdAt: '2026-01-01T00:00:00', nodeCount: 150, edgeCount: 300, nodesByType: [{ type: 'Method', count: 100 }, { type: 'Class', count: 50 }], layers: ['DEX'] },
  ])),
  createProject: vi.fn(() => Promise.resolve({ id: 'p2', name: 'NewProject', apkName: '', createdAt: '2026-05-01T00:00:00', nodeCount: 0, edgeCount: 0 })),
  deleteProject: vi.fn(() => Promise.resolve('Deleted')),
}));

function renderComponent() {
  return render(
    <BrowserRouter>
      <ProjectList />
    </BrowserRouter>,
  );
}

describe('ProjectList', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders page title', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('Projects')).toBeInTheDocument();
    });
  });

  test('renders New Project button', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('New Project')).toBeInTheDocument();
    });
  });

  test('renders project list after loading', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('TestApp')).toBeInTheDocument();
    });
  });

  test('renders project node count', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('150')).toBeInTheDocument();
    });
  });

  test('renders loading state initially', () => {
    renderComponent();
    expect(document.querySelector('.ant-spin')).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 创建 NodeBrowser.test.tsx**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import NodeBrowser from '../NodeBrowser';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    TableOutlined: createIcon('TableOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  findNodesPaged: vi.fn(() => Promise.resolve({
    nodes: [
      { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'Lcom/example/MainActivity;->onCreate(Landroid/os/Bundle;)V', displayName: 'MainActivity.onCreate' },
      { id: 'n2', type: 'SmaliClass', layer: 'DEX', name: 'Lcom/example/MainActivity;', displayName: 'MainActivity' },
    ],
    total: 2,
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
      <NodeBrowser />
    </BrowserRouter>,
  );
}

describe('NodeBrowser', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Node Browser title', async () => {
    renderComponent();
    expect(screen.getByText('Node Browser')).toBeInTheDocument();
  });

  test('renders search input', async () => {
    renderComponent();
    expect(screen.getByPlaceholderText('Search nodes...')).toBeInTheDocument();
  });

  test('renders nodes table after loading', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('MainActivity.onCreate')).toBeInTheDocument();
    });
  });

  test('renders total count', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('2')).toBeInTheDocument();
    });
  });

  test('renders node type tags', async () => {
    renderComponent();
    await waitFor(() => {
      expect(screen.getByText('SmaliMethod')).toBeInTheDocument();
    });
  });
});
```

- [ ] **Step 3: 验证新测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run src/pages/__tests__/ProjectList.test.tsx src/pages/__tests__/NodeBrowser.test.tsx 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "passed"

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/ProjectList.test.tsx frontend/src/pages/__tests__/NodeBrowser.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add ProjectList and NodeBrowser component tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: AnalysisDashboard + StringSearch Tests

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/__tests__/AnalysisDashboard.test.tsx`
- Create: `frontend/src/pages/__tests__/StringSearch.test.tsx`

- [ ] **Step 1: 创建 AnalysisDashboard.test.tsx**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import AnalysisDashboard from '../AnalysisDashboard';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SearchOutlined: createIcon('SearchOutlined'),
    AimOutlined: createIcon('AimOutlined'),
    KeyOutlined: createIcon('KeyOutlined'),
    TagOutlined: createIcon('TagOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
    BranchesOutlined: createIcon('BranchesOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  searchNodes: vi.fn(() => Promise.resolve([
    { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'Lcom/example/Crypto;->encrypt([B)[B', displayName: 'Crypto.encrypt' },
  ])),
  getReachability: vi.fn(() => Promise.resolve({
    paths: [],
    totalPaths: 0,
    summary: 'No paths found',
  })),
  analyzePermissions: vi.fn(() => Promise.resolve({
    findings: [],
    uniquePermissions: [],
    totalPermissions: 0,
    riskLevel: 'low',
    summary: 'No permissions found',
  })),
  analyzeChainSemantics: vi.fn(() => Promise.resolve({
    chain: [{ nodeId: 'n1', nodeName: 'Crypto.encrypt', nodeType: 'SmaliMethod', role: 'crypto_operation' }],
    tags: ['crypto'],
    riskLevel: 'medium',
    totalNodes: 1,
    summary: 'Crypto operation detected',
  })),
  getCallers: vi.fn(() => Promise.resolve({
    nodes: [{ id: 'c1', type: 'SmaliMethod', layer: 'DEX', name: 'caller' }],
    edges: [],
    summary: '1 caller found',
  })),
  traceDataFlow: vi.fn(() => Promise.resolve({
    flows: [],
    totalFlows: 0,
    fieldName: '',
    maxDepth: 5,
    uniqueTargets: 0,
    summary: 'No data flows',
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
      <AnalysisDashboard />
    </BrowserRouter>,
  );
}

describe('AnalysisDashboard', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders Analysis Dashboard title', () => {
    renderComponent();
    expect(screen.getByText('Analysis Dashboard')).toBeInTheDocument();
  });

  test('renders search input', () => {
    renderComponent();
    expect(screen.getByPlaceholderText('Search for a node by name...')).toBeInTheDocument();
  });

  test('renders Search button', () => {
    renderComponent();
    expect(screen.getByRole('button', { name: 'Search' })).toBeInTheDocument();
  });

  test('renders empty state before search', () => {
    renderComponent();
    expect(screen.getByText('Search for a node to begin analysis')).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 创建 StringSearch.test.tsx**

```typescript
import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import StringSearch from '../StringSearch';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SearchOutlined: createIcon('SearchOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  searchStrings: vi.fn(() => Promise.resolve({
    strings: [
      { id: 's1', type: 'StringNode', layer: 'DEX', name: 'https://api.example.com/login' },
      { id: 's2', type: 'StringNode', layer: 'DEX', name: 'password123' },
    ],
    total: 2,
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
      <StringSearch />
    </BrowserRouter>,
  );
}

describe('StringSearch', () => {
  beforeEach(() => vi.clearAllMocks());

  test('renders String Search title', () => {
    renderComponent();
    expect(screen.getByText('String Search')).toBeInTheDocument();
  });

  test('renders search input', () => {
    renderComponent();
    expect(screen.getByPlaceholderText('Search string constants...')).toBeInTheDocument();
  });

  test('renders Search button', () => {
    renderComponent();
    expect(screen.getByRole('button', { name: 'Search' })).toBeInTheDocument();
  });

  test('renders empty state before search', () => {
    renderComponent();
    expect(screen.getByText('Enter a query to search string constants')).toBeInTheDocument();
  });
});
```

- [ ] **Step 3: 验证全部前端测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run 2>&1 | tail -15`
Expected:
  - Exit code: 0
  - Output contains: "Tests" and total 38+ tests passed (13 existing + ~25 new)

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/pages/__tests__/AnalysisDashboard.test.tsx frontend/src/pages/__tests__/StringSearch.test.tsx && git commit -m "$(cat <<'EOF'
test(frontend): add AnalysisDashboard and StringSearch component tests

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: Update Documentation

**Depends on:** Task 1, Task 2, Task 3
**Files:**
- Modify: `CLAUDE.md`
- Modify: `docs/ROADMAP.md`

- [ ] **Step 1: 更新 CLAUDE.md — 前端测试计数**

文件: `CLAUDE.md`

将 `cd frontend && npm test         # Frontend (13 tests)` 更新为 `cd frontend && npm test         # Frontend (38+ tests)`

- [ ] **Step 2: 更新 ROADMAP.md — 添加 Round 12 完成记录**

文件: `docs/ROADMAP.md`

在 Round 11 交付内容之后、`---` 分隔线之前添加：

```markdown
## Round 12: Frontend Test Coverage Expansion ✅ COMPLETED

**目标：** 扩展前端测试覆盖，从 2 个测试文件提升到 6 个，覆盖核心分析页面

**交付内容：**
- SecurityAssessment 测试 — 7 个测试（渲染、加载、统计数据、findings 表格、severity 图表）
- EntryPointAnalysis 测试 — 5 个测试（渲染、加载、统计、入口表格、类型分布）
- ProjectList 测试 — 5 个测试（标题、按钮、项目列表、节点数、加载状态）
- NodeBrowser 测试 — 5 个测试（标题、搜索框、节点表格、总数、类型标签）
- AnalysisDashboard 测试 — 4 个测试（标题、搜索输入、按钮、空状态）
- StringSearch 测试 — 4 个测试（标题、搜索输入、按钮、空状态）
```

- [ ] **Step 3: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add CLAUDE.md docs/ROADMAP.md docs/superpowers/plans/2026-05-02-round12-frontend-tests.md && git commit -m "$(cat <<'EOF'
docs: update ROADMAP with Round 12 Frontend Test Coverage Expansion

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
