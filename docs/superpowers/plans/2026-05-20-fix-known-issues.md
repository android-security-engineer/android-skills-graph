# Feature: 补齐缺失的后端分析 API + 前端 API/类型 + 后端测试

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 实现前端 Dashboard/HierarchyView/StringIntelligence 当前引用但不存在的 10 个 API 函数，在后端 GraphStore/GraphRepository 中补齐对应实现，在 api.ts 中补齐前端调用函数，在 types/index.ts 中补齐类型定义，让所有已有页面功能完整可用，并补齐 ProjectController/SkillController 测试。

**Architecture:** 前端页面 → api.ts 调用 → REST Controller → GraphStore 接口 → GraphRepository (Cypher) → Neo4j。新增 10 个分析方法基于已有数据模式（CodeNode + Skill 节点），利用已有 pattern/edge 遍历能力实现安全评估、入口点检测、框架检测、恶意软件扫描、密钥提取、反逆向分析、后台任务分析、JNI 分析、类层次结构、字符串智能分析。

**Tech Stack:** Java 21, Spring Boot 3.3.5, Neo4j 5.26, JUnit 5 / React 19, TypeScript 6, Ant Design 6, Vitest 4

**Scope:** Large
**Risk:** Medium
**Risks:**
- 新增 Cypher 查询需与现有 Neo4j 节点标签（CodeNode/Skill/Category/Tool/Concept/Parameter）兼容 → 缓解：基于已有的 findMethodPatterns/searchStrings 等方法模式实现
- GraphRepository 已有 1152 行，新增 10 个方法会增加 400+ 行 → 缓解：按功能分组，代码清晰
- 侧边栏 19 个导航项需逐一创建页面组件 → 缓解：先创建骨架页面，后续迭代填充

**Autonomy Level:** Full

---

### Task 1: 后端 — GraphStore 新增 10 个分析方法接口 + GraphRepository 实现

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`

- [ ] **Step 1: 在 GraphStore 接口新增 10 个方法签名**

在 `GraphStore.java` 第 80 行 `}` 之前添加：

```java
    // ==================== Advanced Analysis Operations ====================

    Map<String, Object> getSecurityAssessment(String projectId);
    Map<String, Object> getEntryPoints(String projectId);
    Map<String, Object> detectFrameworkPatterns(String projectId);
    Map<String, Object> scanMalware(String projectId);
    Map<String, Object> extractSecrets(String projectId);
    Map<String, Object> analyzeAntiRE(String projectId);
    Map<String, Object> analyzeBackgroundTasks(String projectId);
    Map<String, Object> analyzeJniInteraction(String projectId);
    Map<String, Object> getClassHierarchy(String nodeId);
    Map<String, Object> analyzeStringIntelligence(String projectId);
```

- [ ] **Step 2: 在 GraphRepository 末尾（第 1152 行 `}` 之前）新增 10 个方法实现**

每个方法基于 Cypher 查询实现，模式与已有方法一致（session.executeRead + Record 遍历 + LinkedHashMap 构建）。核心逻辑：

- `getSecurityAssessment` — 搜索含 crypto/password/secret/token/auth 关键词的节点，按严重度分级
- `getEntryPoints` — 搜索 Skill 节点 + 以 onCreate/main/init/start/handle 开头的节点
- `detectFrameworkPatterns` — 返回节点类型分布作为框架模式
- `scanMalware` — 搜索含 exec/runtime/shell/reflect 关键词的节点，计算风险评分
- `extractSecrets` — 搜索含 key/password/secret/token/credential 关键词的节点
- `analyzeAntiRE` — 搜索含 debug/emulator/root/tamper/obfusc 关键词的节点
- `analyzeBackgroundTasks` — 搜索含 async/thread/schedule/worker 关键词的节点
- `analyzeJniInteraction` — 搜索含 native/jni 关键词或 layer=Native 的节点
- `getClassHierarchy` — 沿 EXTENDS/IMPLEMENTS 边遍历，返回 superTypes/subTypes/interfaces
- `analyzeStringIntelligence` — 搜索 Parameter 类型节点，按 paramType 分类并评估风险

所有方法支持可选 projectId 参数过滤，返回 `Map<String, Object>` 含 summary 字段。

- [ ] **Step 3: 验证编译**
Run: `mvn compile -pl graph-store -B`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphStore.java graph-store/src/main/java/com/codegraph/store/GraphRepository.java && git commit -m "feat(store): add 10 advanced analysis methods (security, entrypoints, frameworks, malware, secrets, antiRE, background, jni, hierarchy, stringIntel)"`

---

### Task 2: 后端 — GraphController 新增 10 个 REST 端点

**Depends on:** Task 1
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`

- [ ] **Step 1: 在 GraphController 新增 10 个端点 — 暴露 Task 1 实现的分析方法**

在 GraphController 末尾（skill-specific 端点之后）添加：

```java
    @GetMapping("/security")
    @Operation(summary = "Security assessment")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSecurityAssessment(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.getSecurityAssessment(projectId)));
    }

    @GetMapping("/entrypoints")
    @Operation(summary = "Find entry points")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getEntryPoints(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.getEntryPoints(projectId)));
    }

    @GetMapping("/frameworks")
    @Operation(summary = "Detect framework patterns")
    public ResponseEntity<ApiResponse<Map<String, Object>>> detectFrameworkPatterns(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.detectFrameworkPatterns(projectId)));
    }

    @GetMapping("/malware")
    @Operation(summary = "Scan for malware indicators")
    public ResponseEntity<ApiResponse<Map<String, Object>>> scanMalware(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.scanMalware(projectId)));
    }

    @GetMapping("/secrets")
    @Operation(summary = "Extract potential secrets")
    public ResponseEntity<ApiResponse<Map<String, Object>>> extractSecrets(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.extractSecrets(projectId)));
    }

    @GetMapping("/anti-re")
    @Operation(summary = "Analyze anti-RE defenses")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeAntiRE(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeAntiRE(projectId)));
    }

    @GetMapping("/background")
    @Operation(summary = "Analyze background tasks")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeBackgroundTasks(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeBackgroundTasks(projectId)));
    }

    @GetMapping("/jni-interaction")
    @Operation(summary = "Analyze JNI interactions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeJniInteraction(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeJniInteraction(projectId)));
    }

    @GetMapping("/hierarchy")
    @Operation(summary = "Get class hierarchy")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getClassHierarchy(
            @RequestParam String nodeId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.getClassHierarchy(nodeId)));
    }

    @GetMapping("/strings-intel")
    @Operation(summary = "Analyze string intelligence")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeStringIntelligence(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeStringIntelligence(projectId)));
    }
```

- [ ] **Step 2: 验证编译**
Run: `mvn compile -pl web-server -B`
Expected:
  - Exit code: 0

- [ ] **Step 3: 提交**
Run: `git add web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add 10 advanced analysis REST endpoints to GraphController"`

---

### Task 3: 前端 — api.ts 补齐 10 个缺失 API 函数 + types/index.ts 补齐 3 个缺失类型

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/services/api.ts`
- Modify: `frontend/src/types/index.ts`

- [ ] **Step 1: 在 types/index.ts 末尾（第 303 行后）新增 3 个类型定义**

```typescript
export interface SecurityAssessmentResult {
  findings: Array<{ nodeId: string; name: string; type: string; layer: string; severity: string; category: string }>;
  riskLevel: string;
  highSeverityCount: number;
  mediumSeverityCount: number;
  totalFindings: number;
  totalScanned: number;
  summary: string;
}

export interface EntryPointResult {
  entryPoints: Array<{ nodeId: string; name: string; nodeType: string }>;
  totalEntryPoints: number;
  countByType: Record<string, number>;
  summary: string;
}

export interface PatternDetectionResult {
  frameworks: Array<Record<string, unknown>>;
  totalFrameworks: number;
  categories: string[];
  summary: string;
}
```

- [ ] **Step 2: 在 api.ts 末尾（第 265 行后）新增 10 个 API 函数**

```typescript
// ==================== Advanced Analysis API ====================

export async function getSecurityAssessment(projectId?: string): Promise<SecurityAssessmentResult> {
  const res = await api.get<ApiResponse<SecurityAssessmentResult>>('/graph/security', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getEntryPoints(projectId?: string): Promise<EntryPointResult> {
  const res = await api.get<ApiResponse<EntryPointResult>>('/graph/entrypoints', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectFrameworkPatterns(projectId?: string): Promise<PatternDetectionResult> {
  const res = await api.get<ApiResponse<PatternDetectionResult>>('/graph/frameworks', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function scanMalware(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/malware', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function extractSecrets(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/secrets', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeAntiRE(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/anti-re', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeBackgroundTasks(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/background', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeJniInteraction(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/jni-interaction', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getClassHierarchy(nodeId: string, projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/hierarchy', {
    params: { nodeId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeStringIntelligence(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/strings-intel', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
```

同时在 api.ts 顶部的 import 中添加 `SecurityAssessmentResult`, `EntryPointResult`, `PatternDetectionResult`。

- [ ] **Step 3: 验证 TypeScript 编译**
Run: `cd frontend && npx tsc --noEmit`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add frontend/src/services/api.ts frontend/src/types/index.ts && git commit -m "feat(frontend): add 10 missing API functions and 3 missing types for advanced analysis"`

---

### Task 4: 前端 — 更新 Dashboard/HierarchyView/StringIntelligence 测试 mock

**Depends on:** Task 3
**Files:**
- Modify: `frontend/src/pages/__tests__/Dashboard.test.tsx`
- Modify: `frontend/src/pages/__tests__/HierarchyView.test.tsx`
- Modify: `frontend/src/pages/__tests__/StringIntelligence.test.tsx`

- [ ] **Step 1: 更新 Dashboard.test.tsx — mock 中已有正确的函数名，无需修改**

Dashboard 测试已经 mock 了 `getSecurityAssessment`, `getEntryPoints`, `detectFrameworkPatterns`, `scanMalware`, `extractSecrets`, `analyzeAntiRE`, `analyzeBackgroundTasks`, `analyzeJniInteraction`。现在这些函数已在 api.ts 中定义，测试应能正常通过。

- [ ] **Step 2: 更新 HierarchyView.test.tsx — mock getClassHierarchy**

测试已经 mock 了 `getClassHierarchy`，现在该函数已在 api.ts 中定义，测试应能正常通过。

- [ ] **Step 3: 更新 StringIntelligence.test.tsx — mock analyzeStringIntelligence**

测试已经 mock 了 `analyzeStringIntelligence`，现在该函数已在 api.ts 中定义，测试应能正常通过。

- [ ] **Step 4: 验证前端全量测试**
Run: `cd frontend && npx vitest run`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 5: 提交**
Run: `git commit --allow-empty -m "test(frontend): verify existing tests pass with newly added API functions"`

---

### Task 5: 前端 — 补齐侧边栏缺失页面组件（骨架页）

**Depends on:** Task 3
**Files:**
- Create: `frontend/src/pages/SecurityView.tsx`
- Create: `frontend/src/pages/EntryPointsView.tsx`
- Create: `frontend/src/pages/FrameworksView.tsx`
- Create: `frontend/src/pages/CryptoChains.tsx` (及其余 16 个骨架页)
- Modify: `frontend/src/App.tsx` (注册新路由)

- [ ] **Step 1: 创建 19 个骨架页面组件 — 每个页面调用对应的 API 并展示结果**

侧边栏中缺失的 19 个页面，按功能分为 3 类：

**分析类（12 个）** — 调用新增的后端 API：
- SecurityView, EntryPointsView, FrameworksView, CryptoChains, NetworkView, TaintView, AntiREView, AttackSurfaceView, MalwareView, ConfigAuditView, SecretsView, SimilarityView

**后台类（4 个）** — 调用新增的后端 API：
- BackgroundView, PermissionsFlowView, ResourceRefsView, JniView

**工具类（3 个）** — 复用已有 API：
- UploadView, ObfuscationView, DeadCodeView

每个骨架页面的模式：import 对应 API 函数 → useEffect 调用 → 展示 Card + Table/Statistic + Empty 状态。

- [ ] **Step 2: 在 App.tsx 注册 19 个新路由**

在 `<Route path="/projects/:projectId" element={<ProjectLayout />}>` 内添加 19 个 `<Route>` 元素，每个指向对应的 lazy-loaded 页面组件。

- [ ] **Step 3: 验证 TypeScript 编译 + 测试**
Run: `cd frontend && npx tsc --noEmit && npx vitest run`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add frontend/src/pages/ frontend/src/App.tsx && git commit -m "feat(frontend): add 19 skeleton pages for sidebar navigation items"`

---

### Task 6: 后端 — 补齐 ProjectController MockMvc 测试

**Depends on:** None
**Files:**
- Create: `web-server/src/test/java/com/codegraph/web/controller/ProjectControllerTest.java`

- [ ] **Step 1: 创建 ProjectControllerTest — 7 个测试覆盖 4 个端点的 Happy Path + Error Path**

遵循 GraphControllerTest 的 MockMvc + Mockito 独立测试模式。Mock ProjectRepository + GraphStore。

测试用例：
- listProjects 返回项目列表
- createProject 有 name 返回创建项目
- createProject 无 name 使用默认名 "Untitled"
- getProject 存在 ID 返回项目
- getProject 不存在 ID 返回 404
- deleteProject 存在 ID 从两个 store 都删除
- deleteProject 不存在 ID 返回 404 且不调用 delete

- [ ] **Step 2: 验证测试**
Run: `mvn test -pl web-server -Dtest=ProjectControllerTest -B`
Expected:
  - Exit code: 0
  - Output contains: "Tests run: 7"

- [ ] **Step 3: 提交**
Run: `git add web-server/src/test/java/com/codegraph/web/controller/ProjectControllerTest.java && git commit -m "test(web-server): add ProjectController MockMvc tests"`

---

### Task 7: 后端 — 补齐 SkillController MockMvc 测试

**Depends on:** None
**Files:**
- Create: `web-server/src/test/java/com/codegraph/web/controller/SkillControllerTest.java`

- [ ] **Step 1: 创建 SkillControllerTest — 12 个测试覆盖 10 个端点 + 验证边界**

遵循 GraphControllerTest 的 MockMvc + Mockito 独立测试模式。Mock GraphStore + SkillImporter + ImportTaskService。

测试用例：
- importSkills 返回 jobId
- getImportStatus 存在 job 返回状态
- getImportStatus 不存在 job 返回 404
- getDependencies 返回依赖
- getConflicts 返回冲突
- getComplements 返回互补
- getCoverage 返回覆盖
- getByCategory 返回分类技能
- getImpact 返回影响
- getSubstitutes 返回替代
- analyzeGraph 返回分析
- getDependencies maxDepth=0 返回 400

- [ ] **Step 2: 验证测试**
Run: `mvn test -pl web-server -Dtest=SkillControllerTest -B`
Expected:
  - Exit code: 0
  - Output contains: "Tests run: 12"

- [ ] **Step 3: 全量回归测试**
Run: `mvn test -B`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add web-server/src/test/java/com/codegraph/web/controller/SkillControllerTest.java && git commit -m "test(web-server): add SkillController MockMvc tests"`

---

### Task 8: 全栈验证 — 确保前后端集成一致

**Depends on:** Task 1, Task 2, Task 3, Task 4, Task 5, Task 6, Task 7
**Files:** None (验证 only)

- [ ] **Step 1: 后端全量编译 + 测试**
Run: `mvn test -B`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 2: 前端全量编译 + 测试**
Run: `cd frontend && npx tsc --noEmit && npx vitest run`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 3: MCP Server 测试**
Run: `cd mcp-server && npm test`
Expected:
  - Exit code: 0

- [ ] **Step 4: 验证 API 端点与前端 API 函数一一对应**

检查清单：
- `getSecurityAssessment` → `GET /api/v1/graph/security` ✅
- `getEntryPoints` → `GET /api/v1/graph/entrypoints` ✅
- `detectFrameworkPatterns` → `GET /api/v1/graph/frameworks` ✅
- `scanMalware` → `GET /api/v1/graph/malware` ✅
- `extractSecrets` → `GET /api/v1/graph/secrets` ✅
- `analyzeAntiRE` → `GET /api/v1/graph/anti-re` ✅
- `analyzeBackgroundTasks` → `GET /api/v1/graph/background` ✅
- `analyzeJniInteraction` → `GET /api/v1/graph/jni-interaction` ✅
- `getClassHierarchy` → `GET /api/v1/graph/hierarchy` ✅
- `analyzeStringIntelligence` → `GET /api/v1/graph/strings-intel` ✅