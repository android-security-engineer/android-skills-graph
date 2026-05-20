# Remaining Gaps Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** Bridge the 5 remaining gaps identified in the 2026-05-20 progress review: MCP analysis tools, ImportTaskService tests, SkillImporter Concept/Tool support, ECharts cleanup, Neo4jClient test improvement.

**Architecture:** Each task is independent — no cross-dependencies. MCP tools proxy REST endpoints. ImportTaskService test mocks Redis+JPA+GraphStore. SkillImporter extends existing buildGraph loop. ECharts removal is a package.json edit. Neo4jClient test adds proper mocking.

**Tech Stack:** TypeScript (MCP SDK 1.12, Zod 3.24, Vitest 4.1), Java 21 (JUnit 5, Mockito, Spring Boot 3.3), React 19

**Scope:** Medium
**Risk:** Low
**Risks:**
- Task 3 modifies core import flow — mitigated by adding (not changing) logic inside existing loop
- No Maven/Node.js in environment — verification is structural only

**Autonomy Level:** Full

---

### Task 1: Add 10 MCP Analysis Tools + Tests

**Depends on:** None
**Files:**
- Modify: `mcp-server/src/index.ts:165` (insert before main())
- Modify: `mcp-server/src/__tests__/index.test.ts` (append new describe block)

- [ ] **Step 1: Add 10 analysis tools to mcp-server/src/index.ts**
Insert after line 165 (after `analyze_skill_graph` tool, before `main()`):

Tools: `security_assessment`, `entry_points`, `framework_detection`, `malware_scan`, `secrets_extraction`, `anti_re_analysis`, `background_tasks`, `jni_interaction`, `class_hierarchy`, `string_intelligence`

Each tool follows existing pattern: `server.tool(name, {params}, async ({params}) => textResult(await callAPI(...)))`.

- [ ] **Step 2: Add 10 analysis tool tests to index.test.ts**
New `describe('MCP Server tool parameter mapping - Analysis tools')` block with 10 tests.

- [ ] **Step 3: Commit**
Run: `git add mcp-server/src/index.ts mcp-server/src/__tests__/index.test.ts && git commit -m "feat(mcp): add 10 advanced analysis tools"`

---

### Task 2: Add ImportTaskService Unit Tests

**Depends on:** None
**Files:**
- Create: `web-server/src/test/java/com/codegraph/web/service/ImportTaskServiceTest.java`

- [ ] **Step 1: Create ImportTaskServiceTest with mocked dependencies**
Test methods: submitImport_createsJobAndPushesToRedis, getJobStatus_existingJob_returnsJob, getJobStatus_missingJob_returnsNull, processImport_success_setsCompleted, processImport_failure_setsFailed, destroy_shutsDownExecutor.

- [ ] **Step 2: Commit**
Run: `git add web-server/src/test/java/com/codegraph/web/service/ImportTaskServiceTest.java && git commit -m "test(web-server): add ImportTaskService unit tests"`

---

### Task 3: Add ConceptNode/ToolNode Support to SkillImporter

**Depends on:** None
**Files:**
- Modify: `skill-importer/src/main/java/com/skillsgraph/importer/SkillImporter.java:39-117`

- [ ] **Step 1: Add ConceptNode and ToolNode creation in buildGraph**
Add imports for ConceptNode, ToolNode. Inside the existing loop, after relation processing (line 112), add logic to create ConceptNode for each concept in def.concepts() and ToolNode for each tool in def.tools(), with USES_TOOL and IMPLEMENTS edges.

- [ ] **Step 2: Commit**
Run: `git add skill-importer/src/main/java/com/skillsgraph/importer/SkillImporter.java && git commit -m "feat(importer): add ConceptNode and ToolNode import support"`

---

### Task 4: Remove Unused ECharts Dependencies

**Depends on:** None
**Files:**
- Modify: `frontend/package.json`

- [ ] **Step 1: Remove echarts and echarts-for-react from package.json**
ECharts is declared as a dependency but never imported anywhere in the frontend codebase.

- [ ] **Step 2: Commit**
Run: `git add frontend/package.json && git commit -m "chore(frontend): remove unused echarts dependencies"`

---

### Task 5: Improve Neo4jClient Tests

**Depends on:** None
**Files:**
- Modify: `graph-store/src/test/java/com/codegraph/store/Neo4jClientTest.java`

- [ ] **Step 1: Rewrite Neo4jClientTest with better coverage**
Replace existing 2 tests with: constructor_withDefaultDb_createsClient, constructor_withCustomDb_createsClient, verifyConnectivity_invalidHost_returnsFalse, session_returnsNonNullSession, close_doesNotThrow.

- [ ] **Step 2: Commit**
Run: `git add graph-store/src/test/java/com/codegraph/store/Neo4jClientTest.java && git commit -m "test(graph-store): improve Neo4jClient test coverage"`
