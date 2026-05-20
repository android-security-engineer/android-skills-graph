# Research: 项目进展调研报告

**Question:** 项目目前各模块的开发进展如何？哪些已完成、哪些有缺陷、下一步应做什么？
**Context:** 用户需要了解 Skills Knowledge Graph 项目的整体状态以决定后续工作方向
**Deliverable:** 结构化进展报告，含各模块完成度评估和优先行动建议
**Time Box:** 调研已完成
**Scope:** Medium

---

## Step 1: 项目背景

项目从 `code-graph`（APK 逆向分析代码图谱）fork 而来，转型为 **AI 技能知识图谱查询引擎**。核心变化：

- 数据模型从 APK 分析节点 → Skill/Category/Tool/Concept/Parameter 知识图谱节点
- 存储层从纯 Neo4j → **MySQL（项目元数据）+ Redis（异步导入队列）+ Neo4j（图谱数据）**
- 前端从 APK 上传/分析 → 技能知识图谱的导入、浏览、分析、覆盖率评估
- MCP Server 从代码图谱工具 → 技能知识图谱工具（15 个工具）

---

## Step 2: 后端进展（Java / Spring Boot）

### 2.1 graph-model — 完成度：95%

| 状态 | 说明 |
|------|------|
| ✅ 完成 | BaseNode/BaseEdge 抽象基类，SkillNode/CategoryNode/ParameterNode/SkillRelationEdge 完整定义 |
| ⚠️ 不足 | ConceptNode 和 ToolNode 已定义但在 importer/store 中未实例化（预留模型） |
| ❌ 缺失 | 无单元测试（POJO/record 类通常不需要，但建议补边界测试） |

### 2.2 skill-importer — 完成度：90%

| 状态 | 说明 |
|------|------|
| ✅ 完成 | JSON/YAML 解析、SkillSchemaValidator 校验、SkillGraph 构建流程完整 |
| ✅ 测试 | SkillImporterTest 5 个测试用例覆盖核心流程 |
| ⚠️ 不足 | 不支持 ConceptNode/ToolNode 的导入（字段存在但 importer 只处理 Skill/Category/Parameter） |

### 2.3 graph-store — 完成度：85%（功能完整，测试缺口大）

| 状态 | 说明 |
|------|------|
| ✅ 完成 | GraphStore 接口 27 个操作全部定义，GraphRepository 1100+ 行 Cypher 实现 |
| ✅ 完成 | Neo4jClient 连接管理 |
| ❌ 缺失 | **GraphRepository 零单元测试** — 这是最大的测试缺口 |
| ❌ 缺失 | Neo4jClient 仅 2 个基础测试（构造函数 + 无效连接），无正常连接测试 |

### 2.4 web-server — 完成度：75%

| 状态 | 说明 |
|------|------|
| ✅ 完成 | GraphController 22 端点 + SkillController 导入/分析 + ProjectController CRUD |
| ✅ 完成 | MySQL JPA（Project + ImportJob）+ Redis 异步导入队列 |
| ✅ 完成 | 全局异常处理（GraphExceptionHandler 覆盖 8 种异常类型） |
| ✅ 测试 | GraphControllerTest 23 个 MockMvc 测试覆盖所有端点 |
| ❌ 缺失 | **ProjectController 无测试** |
| ❌ 缺失 | **SkillController 无测试** |
| ❌ 缺失 | **ImportTaskService 无测试**（异步导入是核心流程，零测试覆盖） |
| ❌ 缺失 | WebServerApplicationTest 是空壳占位符 |

---

## Step 3: 前端进展（React / TypeScript）

### 完成度：60%

| 类别 | 状态 | 详情 |
|------|------|------|
| 路由框架 | ✅ 完成 | 12 条路由，懒加载，ErrorBoundary |
| 类型系统 | ✅ 完成 | types/index.ts 覆盖图谱/项目/技能全部类型 |
| API 客户端 | ⚠️ 部分完成 | 31 个函数已定义，但 Dashboard/HierarchyView/StringIntelligence 引用了 8 个**未定义**的函数 |
| 图谱可视化 | ✅ 完成 | GraphChart 支持 force/dagre/circular 布局 + minimap + 路径高亮 |
| 技能功能页面 | ✅ 完成 | SkillManager/SkillExplorer/SkillCoverage/SkillAnalysis 4 个页面 |
| 项目功能页面 | ✅ 完成 | ProjectList/Dashboard/ProjectDiff/HierarchyView |
| 分析页面 | ⚠️ 部分完成 | StringSearch/PatternSearch/StringIntelligence 存在但可能运行时崩溃 |

### 关键缺陷

| # | 问题 | 严重性 | 影响 |
|---|------|--------|------|
| 1 | Dashboard 引用 8 个未定义 API 函数（getSecurityAssessment 等） | 🔴 高 | Dashboard 运行时崩溃 |
| 2 | HierarchyView 引用未定义 getClassHierarchy | 🔴 高 | 页面崩溃 |
| 3 | StringIntelligence 引用未定义 analyzeStringIntelligence | 🔴 高 | 页面崩溃 |
| 4 | 20 个侧边栏导航项无对应页面组件 | 🟡 中 | 点击后显示空白页 |
| 5 | 4 个技能页面无测试（SkillManager/SkillExplorer/SkillCoverage/SkillAnalysis） | 🟡 中 | 功能回归无法检测 |
| 6 | ECharts 已声明依赖但未使用 | 🟢 低 | 增大 bundle 但不影响功能 |
| 7 | SkillManager/SkillExplorer/SkillCoverage/SkillAnalysis 未在路由中注册 | 🔴 高 | 页面不可访问 |

---

## Step 4: MCP Server 进展（TypeScript）

### 完成度：80%

| 状态 | 说明 |
|------|------|
| ✅ 完成 | 15 个 MCP 工具（7 图谱 + 8 技能），一对一映射 REST API |
| ✅ 完成 | Zod schema 验证、stdio transport |
| ✅ 测试 | 22 个测试覆盖 URL 构建 + 参数映射 + 响应格式化 |
| ⚠️ 不足 | 测试只验证 URL 构造，不验证实际 MCP 工具调用流程 |
| ⚠️ 不足 | 无集成测试、无 README、无部署配置 |

---

## Step 5: 基础设施进展

| 类别 | 状态 | 详情 |
|------|------|------|
| Docker Compose | ✅ 完成 | Neo4j + MySQL + Redis + Backend + Frontend 全栈编排 |
| Dockerfile | ✅ 完成 | 后端多阶段构建 |
| 健康检查 | ✅ 完成 | 所有 5 个服务都有 healthcheck |
| 环境配置 | ✅ 完成 | application.yml + .env.example + 环境变量覆盖 |
| Makefile | ✅ 完成 | dev/build/test/up/down 命令 |

---

## Step 6: 综合评估与优先行动建议

### 总体完成度

| 模块 | 完成度 | 关键缺口 |
|------|--------|---------|
| graph-model | 95% | ConceptNode/ToolNode 未实例化 |
| skill-importer | 90% | 不导入 Concept/Tool |
| graph-store | 85% | GraphRepository 零测试 |
| web-server | 75% | 3 个 Controller/Service 无测试 |
| frontend | 60% | 8 个 API 函数未定义 + 4 个页面无路由 + 20 个页面缺组件 |
| MCP Server | 80% | 无集成测试 |
| Infrastructure | 90% | 完整但未实际部署验证 |

### 优先行动建议（按紧急度排序）

**P0 — 立即修复（运行时崩溃）：**
1. 补齐 frontend `api.ts` 中缺失的 8 个 API 函数（或在后端实现对应端点）
2. 将 SkillManager/SkillExplorer/SkillCoverage/SkillAnalysis 注册到路由
3. 修复 Dashboard/HierarchyView/StringIntelligence 的 import 错误

**P1 — 质量保障（1 周内）：**
4. 为 GraphRepository 补单元/集成测试（最大测试缺口）
5. 为 ImportTaskService 补测试（异步核心流程零覆盖）
6. 为 ProjectController/SkillController 补 MockMvc 测试
7. 为 4 个技能前端页面补测试

**P2 — 功能完善（2 周内）：**
8. 实现 ConceptNode/ToolNode 的导入支持
9. 清理侧边栏中 20 个无效导航项（移除或标记为"即将推出"）
10. 移除未使用的 ECharts 依赖或开始使用它

**P3 — 长期演进：**
11. MCP Server 补集成测试
12. 全栈 Docker 部署验证
13. 补 README/使用文档