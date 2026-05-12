# Round 16: API Validation + Component Tests + Makefile Polish

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐 API 输入校验缺口，添加前端组件测试，完善 Makefile 全量测试命令。

**Architecture:** 后端在 GraphController 添加 `@Validated` + `@Min/@Max` 参数校验，Spring 自动返回 400。前端为 NodeDetail、ProjectCard、GraphChart 添加 Vitest 组件测试。Makefile 添加 `test-mcp` 和 `test-all` 目标。

**Tech Stack:** Spring Boot 3.3 `@Validated`, Vitest, @testing-library/react, GNU Make

**Risks:**
- `@Validated` 需要确认 Spring Boot starter-validation 已在依赖中 → 缓解：先检查 pom.xml，缺失则添加
- GraphChart 使用 AntV G6 canvas → 缓解：mock G6 组件，测试 wrapper 逻辑

---

### Task 1: Backend API Input Validation

**Depends on:** None
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `web-server/pom.xml` (if validation dependency missing)

- [ ] **Step 1: 检查 validation 依赖**

Run: `grep -r 'validation' web-server/pom.xml`
Expected:
  - If found: skip dependency addition
  - If not found: add `spring-boot-starter-validation` dependency

- [ ] **Step 2: 添加 @Validated 和参数边界校验到 GraphController**

文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`

在类级别添加 `@Validated` 注解。为所有 `depth` 参数添加 `@Min(1) @Max(20)`，为 `limit` 参数添加 `@Min(1) @Max(500)`，为 `offset` 参数添加 `@Min(0)`。每个参数使用 `@RequestParam` 的 `defaultValue` 确保合理默认值。

具体修改点（先读取文件确认行号）：
- 类声明行添加 `@Validated`
- 所有含 `depth` 的 `@RequestParam` 添加 `@Min(1) @Max(20)`
- 所有含 `limit` 的 `@RequestParam` 添加 `@Min(1) @Max(500)`
- 所有含 `offset` 或 `page` 的参数添加 `@Min(0)`

- [ ] **Step 3: 添加 validation 测试到 GraphControllerTest**

文件: `web-server/src/test/java/com/codegraph/web/controller/GraphControllerTest.java`

添加 4 个测试验证参数校验生效：

```java
@Test
void findCallChain_depthExceedsMax_returns400() throws Exception {
    mockMvc.perform(get("/api/v1/graph/nodes/callchain")
            .param("id", "test-id")
            .param("depth", "100"))
        .andExpect(status().isBadRequest());
}

@Test
void findCallChain_negativeDepth_returns400() throws Exception {
    mockMvc.perform(get("/api/v1/graph/nodes/callchain")
            .param("id", "test-id")
            .param("depth", "-1"))
        .andExpect(status().isBadRequest());
}

@Test
void listNodes_exceedsMaxLimit_returns400() throws Exception {
    mockMvc.perform(get("/api/v1/graph/nodes")
            .param("limit", "9999"))
        .andExpect(status().isBadRequest());
}

@Test
void listNodes_negativeOffset_returns400() throws Exception {
    mockMvc.perform(get("/api/v1/graph/nodes")
            .param("offset", "-5"))
        .andExpect(status().isBadRequest());
}
```

- [ ] **Step 4: 验证后端测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn test -B 2>&1 | tail -15`
Expected:
  - Exit code: 0
  - All tests pass including new validation tests

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/ && git commit -m "$(cat <<'EOF'
feat(api): add @Validated input bounds checking for depth/limit/offset params

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: Frontend Component Tests

**Depends on:** None
**Files:**
- Create: `frontend/src/components/__tests__/NodeDetail.test.tsx`
- Create: `frontend/src/components/__tests__/ProjectCard.test.tsx`
- Create: `frontend/src/components/__tests__/GraphChart.test.tsx`

- [ ] **Step 1: 读取组件源码确认接口**

先读取以下文件了解组件 props 和渲染内容：
- `frontend/src/components/NodeDetail.tsx`
- `frontend/src/components/ProjectCard.tsx`
- `frontend/src/components/GraphChart.tsx`

- [ ] **Step 2: 创建 NodeDetail.test.tsx**

NodeDetail 是节点详情浮层组件，接收 node 数据和 open/onClose props。

```typescript
import { describe, test, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import NodeDetail from '../NodeDetail';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    CloseOutlined: createIcon('CloseOutlined'),
    CopyOutlined: createIcon('CopyOutlined'),
  };
});

const mockNode = {
  id: 'n1',
  type: 'SmaliMethod',
  layer: 'DEX',
  name: 'Lcom/example/MainActivity;->onCreate',
  displayName: 'MainActivity.onCreate',
};

describe('NodeDetail', () => {
  test('renders nothing when open is false', () => {
    const { container } = render(
      <NodeDetail node={mockNode} open={false} onClose={vi.fn()} />,
    );
    expect(container.innerHTML).toBe('');
  });

  test('renders node detail when open is true', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    expect(screen.getByText('MainActivity.onCreate')).toBeInTheDocument();
  });

  test('renders node type tag', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    expect(screen.getByText('SmaliMethod')).toBeInTheDocument();
  });
});
```

- [ ] **Step 3: 创建 ProjectCard.test.tsx**

ProjectCard 是项目列表中的卡片组件。

```typescript
import { describe, test, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ProjectCard from '../ProjectCard';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    DeleteOutlined: createIcon('DeleteOutlined'),
    FolderOutlined: createIcon('FolderOutlined'),
  };
});

const mockProject = {
  id: 'p1',
  name: 'TestApp',
  apkName: 'test.apk',
  createdAt: '2026-01-01T00:00:00Z',
  nodeCount: 100,
  edgeCount: 200,
};

function renderComponent() {
  return render(
    <BrowserRouter>
      <ProjectCard project={mockProject} onDelete={vi.fn()} />
    </BrowserRouter>,
  );
}

describe('ProjectCard', () => {
  test('renders project name', () => {
    renderComponent();
    expect(screen.getByText('TestApp')).toBeInTheDocument();
  });

  test('renders APK name', () => {
    renderComponent();
    expect(screen.getByText('test.apk')).toBeInTheDocument();
  });

  test('renders node and edge counts', () => {
    renderComponent();
    expect(screen.getByText('100')).toBeInTheDocument();
    expect(screen.getByText('200')).toBeInTheDocument();
  });
});
```

- [ ] **Step 4: 创建 GraphChart.test.tsx**

GraphChart 封装 AntV G6。mock G6 为空实现，测试组件 wrapper 逻辑。

```typescript
import { describe, test, expect, vi } from 'vitest';
import { render } from '@testing-library/react';
import GraphChart from '../GraphChart';

// Mock AntV G6 — canvas not available in jsdom
vi.mock('@antv/g6', () => ({
  Graph: vi.fn().mockImplementation(() => ({
    data: vi.fn().mockReturnThis(),
    render: vi.fn().mockReturnThis(),
    destroy: vi.fn(),
    on: vi.fn(),
    fitView: vi.fn(),
  })),
}));

const mockNodes = [
  { id: 'n1', type: 'SmaliMethod', layer: 'DEX', name: 'MethodA' },
];
const mockEdges = [
  { source: 'n1', target: 'n2', type: 'INVOKE' },
];

describe('GraphChart', () => {
  test('renders without crashing', () => {
    const { container } = render(
      <GraphChart nodes={mockNodes} edges={mockEdges} />,
    );
    expect(container).toBeTruthy();
  });

  test('renders container div', () => {
    const { container } = render(
      <GraphChart nodes={mockNodes} edges={mockEdges} />,
    );
    expect(container.querySelector('div')).toBeTruthy();
  });
});
```

- [ ] **Step 5: 验证组件测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run src/components/__tests__/ 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - All component tests pass

- [ ] **Step 6: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add frontend/src/components/__tests__/ && git commit -m "$(cat <<'EOF'
test(frontend): add component tests for NodeDetail, ProjectCard, GraphChart

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: Makefile + Documentation Update

**Depends on:** Task 1, Task 2
**Files:**
- Modify: `Makefile`
- Modify: `CLAUDE.md`
- Modify: `docs/ROADMAP.md`

- [ ] **Step 1: 更新 Makefile — 添加 test-mcp 和 test-all 目标**

文件: `Makefile`

在 `test-frontend` 目标之后添加：

```makefile
test-mcp:
	cd mcp-server && npm test

test-all: test-backend test-frontend test-mcp
```

同时更新 `test` 目标从 `test: test-backend test-frontend` 改为 `test: test-all`。

- [ ] **Step 2: 更新 CLAUDE.md — 测试计数和 Makefile 命令**

文件: `CLAUDE.md`

更新测试计数：
- 后端测试数（原 28 → 新数字，加上 validation 测试）
- 前端测试数（原 81 → 加上组件测试后的数字）
- Makefile `test` 命令描述

- [ ] **Step 3: 更新 README.md — 测试计数**

文件: `README.md`

同步最新的测试计数。

- [ ] **Step 4: 更新 ROADMAP.md — 添加 Round 16 完成记录**

文件: `docs/ROADMAP.md`

在 Round 15 交付内容之后、`---` 分隔线之前添加 Round 16 完成记录。

- [ ] **Step 5: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add Makefile CLAUDE.md README.md docs/ROADMAP.md docs/superpowers/plans/2026-05-02-round16-validation-testing-polish.md && git commit -m "$(cat <<'EOF'
docs: update ROADMAP with Round 16 Validation + Component Tests + Makefile

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
