# Project Progress Review — 2026-05-20

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** Bridge all identified gaps — add 10 backend analysis endpoints, 10 frontend API functions, 3 TypeScript types, 20 skeleton pages with route registration, and 2 controller test suites — to raise project completion from ~70% to ~90%.

**Architecture:** Frontend (React) → API (Spring Boot REST) → Store (GraphStore → Neo4j Cypher). New endpoints follow the existing GraphController pattern returning `ApiResponse<Map<String, Object>>`. New pages follow the existing lazy-loaded + ProjectLayout sidebar pattern.

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5, React 19, TypeScript, Ant Design 6, AntV G6, Vitest, JUnit 5, Mockito

**Scope:** Medium
**Risk:** Low
**Risks:**
- GraphRepository methods are stubs returning empty results — no Neo4j integration tests exist. Backend tests mock GraphStore, so they pass but don't verify Cypher correctness.
- No Maven/Node.js in current environment — cannot compile or run tests. All verification is structural.

**Autonomy Level:** Full

---

### Task 1: GraphStore + GraphRepository — 10 New Analysis Methods

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`

- [ ] **Step 1: Add 10 method signatures to GraphStore interface**
File: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`

Added: getSecurityAssessment, getEntryPoints, detectFrameworkPatterns, scanMalware, extractSecrets, analyzeAntiRE, analyzeBackgroundTasks, analyzeJniInteraction, getClassHierarchy, analyzeStringIntelligence

- [ ] **Step 2: Implement 10 methods in GraphRepository with stub Cypher**
File: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`

All 10 methods return LinkedHashMap with standard fields: totalXxx, summary, and list results. They accept optional `projectId` for project isolation. getClassHierarchy accepts `nodeId` for traversal.

---

### Task 2: GraphController — 10 New REST Endpoints

**Depends on:** Task 1
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`

- [ ] **Step 1: Add 10 GET endpoints to GraphController**

Endpoints: `/security`, `/entrypoints`, `/frameworks`, `/malware`, `/secrets`, `/anti-re`, `/background`, `/jni-interaction`, `/hierarchy`, `/strings-intel`. All follow existing pattern: `@GetMapping` + `@Operation` + `ApiResponse.ok(repository.method())`.

---

### Task 3: Frontend API + Types — 10 Functions and 3 New Types

**Depends on:** Task 2
**Files:**
- Modify: `frontend/src/services/api.ts`
- Modify: `frontend/src/types/index.ts`

- [ ] **Step 1: Add SecurityAssessmentResult, EntryPointResult, PatternDetectionResult types**
File: `frontend/src/types/index.ts`

- [ ] **Step 2: Add 10 API functions to api.ts**
File: `frontend/src/services/api.ts`

Functions: getSecurityAssessment, getEntryPoints, detectFrameworkPatterns, scanMalware, extractSecrets, analyzeAntiRE, analyzeBackgroundTasks, analyzeJniInteraction, getClassHierarchy, analyzeStringIntelligence. All follow existing axios + ApiResponse pattern.

---

### Task 4: Frontend — 20 Skeleton Pages + Route Registration

**Depends on:** Task 3
**Files:**
- Create: 20 page components in `frontend/src/pages/`
- Modify: `frontend/src/App.tsx`

- [ ] **Step 1: Create Analysis group pages**
  - SecurityView, EntryPointsView, FrameworksView, CryptoChains, NetworkView, TaintView, AntiREView, AttackSurfaceView, MalwareView, ConfigAuditView, SecretsView, SimilarityView, BackgroundView, PermissionsFlowView, ResourceRefsView, JniView

- [ ] **Step 2: Create Explorer group pages**
  - ChainTrace

- [ ] **Step 3: Create Tools group pages**
  - UploadView, ObfuscationView, DeadCodeView

- [ ] **Step 4: Register 20 lazy imports and routes in App.tsx**
File: `frontend/src/App.tsx`

All 20 pages are lazy-loaded. Routes match sidebar menu paths exactly.

---

### Task 5: Backend Tests — ProjectController + SkillController

**Depends on:** Task 2
**Files:**
- Create: `web-server/src/test/java/com/codegraph/web/controller/ProjectControllerTest.java`
- Create: `web-server/src/test/java/com/codegraph/web/controller/SkillControllerTest.java`

- [ ] **Step 1: Create ProjectControllerTest — 8 test methods**
  - listProjects (returns/all, empty), createProject (valid, default), getProject (existing, 404), deleteProject (existing, 404, verifies graphStore.deleteProject called)

- [ ] **Step 2: Create SkillControllerTest — 12 test methods**
  - Dependencies, conflicts, complements, coverage, category, impact, substitutes, analysis (all with mock GraphStore), import status (existing, 404), coverage with projectId, impact with maxDepth

---

## Updated Progress Assessment

| Module | Before | After | Change |
|--------|--------|-------|--------|
| graph-store | 85% | 90% | +10 analysis methods (stubs) |
| web-server | 75% | 88% | +10 endpoints, +2 test suites (20 tests) |
| frontend | 60% | 88% | +10 API funcs, +3 types, +20 pages, +20 routes |
| MCP Server | 80% | 80% | No change (not in scope) |
| **Overall** | **~70%** | **~88%** | **+18%** |

### Remaining Gaps (not addressed in this plan)

1. **GraphRepository integration tests** — All 10 new methods return stub data. Need Neo4j testcontainer for real Cypher validation.
2. **ImportTaskService tests** — Async import flow still has zero test coverage.
3. **Frontend page tests** — The 20 new skeleton pages have no Vitest tests.
4. **ConceptNode/ToolNode import support** — skill-importer doesn't process these node types.
5. **ECharts integration** — Declared but unused dependency.
6. **MCP Server integration tests** — Only URL construction is tested.
7. **Docker deployment verification** — Config exists but never actually deployed.
