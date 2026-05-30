# Research: Skills Knowledge Graph 项目现状评估与能力缺口分析

**Question:** 当前项目实现完成度如何？哪些能力不足或存在缺陷？
**Context:** 项目从 APK 分析系统 fork 而来，已完成技能图谱核心建模，需评估遗留问题和缺失能力
**Deliverable:** 结构化评估报告 + 按优先级排序的行动建议
**Time Box:** 建议在下一个开发迭代中逐步修复
**Scope:** Medium

---

## 一、项目总体完成度

| 子系统 | 完成度 | 说明 |
|--------|--------|------|
| 后端数据模型 (graph-model) | 85% | 核心节点/边类型完整，但 BaseNode 的 originalName/filePath 字段从未被使用 |
| 技能导入器 (skill-importer) | 90% | JSON/YAML 解析、校验、去重均实现，缺少 YAML 测试 |
| 图存储层 (graph-store) | 70% | 25 个接口方法全部实现，但存在关键数据不一致问题 |
| Web API (web-server) | 75% | 35 个端点，异步导入+项目管理完整，但存在遗留端点和运行时异常风险 |
| 前端 UI (frontend) | 55% | 15 个页面，但 20 个侧边栏链接无路由，10 个 API 函数未定义将导致运行时崩溃 |
| MCP Server (mcp-server) | 80% | 13 个工具全部实现，但测试只覆盖 URL 构造，未验证 MCP 集成 |
| Docker 部署 | 90% | Neo4j+MySQL+Redis+Backend+Frontend 完整编排 |

**综合完成度：约 72%**

---

## 二、严重问题（P0 — 导致功能不可用）

### 2.1 前端 10 个 API 函数缺失 → 页面运行时崩溃

**现象：** Dashboard.tsx、HierarchyView.tsx、StringIntelligence.tsx 导入了以下函数，但 api.ts 中未定义：
- `getSecurityAssessment`, `getEntryPoints`, `detectFrameworkPatterns`
- `scanMalware`, `extractSecrets`, `analyzeAntiRE`
- `analyzeBackgroundTasks`, `analyzeJniInteraction`
- `getClassHierarchy`, `analyzeStringIntelligence`

**根因：** 这些是 APK 分析系统的遗留页面，fork 后页面未清理干净，但后端已无对应端点。

**影响：** 点击 Dashboard 页面将直接报 `X is not a function` 错误。

**3 个类型定义也缺失：** `SecurityAssessmentResult`, `EntryPointResult`, `PatternDetectionResult`

### 2.2 Neo4j 边类型存储与查询不一致 → 技能关系分析全部失效

**现象：** `GraphRepository.importEdges()` 将所有边存储为 `:RELATED` 关系（带 `type` 属性区分），但技能分析查询使用 Neo4j 原生关系类型：
- `findSkillDependencies` → 查 `[:DEPENDS_ON*1..3]`
- `findSkillConflicts` → 查 `[:CONFLICTS_WITH]`
- `findSkillComplements` → 查 `[:COMPLEMENTS]`
- `findSkillSubstitutes` → 查 `[:EXTENDS]`

**根因：** 导入路径和查询路径使用了不同的关系类型约定。`SkillImporter` 产生的 `SkillRelationEdge` 带 `type="DEPENDS_ON"`，但 `GraphRepository.importEdges()` 将其存为 `:RELATED` 而非 `:DEPENDS_ON`。

**影响：** 通过正常导入流程导入的技能数据，所有依赖/冲突/互补/替代分析将返回空结果。这是最关键的功能性缺陷。

### 2.3 SkillImporter 未注册为 Spring Bean → 运行时 NoSuchBeanDefinitionException

**现象：** `SkillController` 和 `ImportTaskService` 通过构造器注入 `SkillImporter`，但 `SkillImporter` 类没有 `@Component`/`@Service` 注解，也未在 `WebServerApplication` 中声明 `@Bean`。

**影响：** Spring 启动时将抛出 `NoSuchBeanDefinitionException`，整个后端无法启动。

---

## 三、重要问题（P1 — 影响功能完整性或数据一致性）

### 3.1 前端 20 个侧边栏链接无对应路由

**现象：** ProjectLayout 侧边栏定义了 28 个菜单项，但只有 12 个有对应 React Router 路由。以下 20 个链接点击后显示空白页：
- `/security`, `/entrypoints`, `/frameworks`, `/crypto`, `/network`, `/taint`
- `/anti-re`, `/attack-surface`, `/malware`, `/config-security`, `/secrets`
- `/similarity`, `/background`, `/permissions-flow`, `/resource-refs`
- `/jni-interaction`, `/upload`, `/chain`, `/obfuscation`, `/deadcode`

**根因：** 旧 APK 分析页面的菜单项未清理。

### 3.2 后端遗留端点 — 与技能图谱领域无关

以下端点是 APK 分析系统遗留，对技能图谱无意义：
- `GET /strings` — 搜索 `StringConst` 类型节点，技能图谱中不存在
- `GET /patterns/{pattern}` — 检测 `SmaliMethod` 节点和 Android 特定方法名
- `findMethodPatterns()` 和 `searchStrings()` 在 `GraphRepository` 中的实现完全是 APK 分析逻辑

**影响：** 这些端点在技能图谱场景下永远返回空结果，误导用户。

### 3.3 Project 双存储不一致

**现象：** `ProjectController` 使用 JPA/MySQL 的 `ProjectRepository`，`GraphRepository` 使用 Neo4j 创建项目节点。两者无同步机制。

**影响：** 通过 API 创建的项目只存在于 MySQL，Neo4j 中没有对应节点。依赖 Neo4j 项目数据的查询可能出错。

### 3.4 projectId 过滤不完整

以下方法不接受或不使用 `projectId` 参数：
- `findNodeById()` — 返回任何匹配 ID 的节点，无视项目范围
- `findNeighbors()` — 无 projectId 过滤
- `renameNode()` 和 `annotateNode()` — 无 projectId 过滤
- `GraphController.getCallChain()` — 传递 `null` 作为 projectId

**影响：** 多项目场景下，节点查询可能返回其他项目的数据。

### 3.5 Cypher 注入风险

`GraphRepository.annotateNode()` 第 711 行：
```java
"SET n.`annotation_" + key + "` = $value"
```
`key` 参数直接拼接到 Cypher 字符串中。如果 `key` 包含反引号，可能导致查询注入。

---

## 四、能力缺失（P2 — 功能未实现但有价值）

### 4.1 测试覆盖率严重不足

| 模块 | 测试数 | 关键缺失 |
|------|--------|---------|
| graph-model | 0 | 无任何测试 |
| graph-store | 2 | GraphRepository（1100+ 行 Cypher）零测试 |
| skill-importer | 5 | 无 YAML 导入测试 |
| web-server | 28 | SkillController(9端点)、ProjectController(4端点)、ImportTaskService 均无测试 |
| mcp-server | 19 | 仅 URL 构造测试，无 MCP 集成/Zod 验证/错误路径测试 |
| frontend | 70 | 4 个页面无测试，所有测试为渲染冒烟测试 |

**GraphRepository 是风险最高的模块**（核心业务逻辑，零测试），任何修改都无法验证正确性。

### 4.2 无集成测试 / 端到端测试

- 无 Testcontainers 配置
- 无嵌入 Neo4j 测试
- 无 Spring 上下文集成测试
- 前后端无联调测试

### 4.3 导入文件无清理机制

`SkillController.importSkills()` 将上传文件保存到 `/tmp/skills-uploads/` 但从不清理。长期运行将占用磁盘空间。

### 4.4 findSkillImpact 中存在死代码

第 989-992 行定义了 `cypher` 变量但从未使用，且引用了未定义的 `path` 变量。

### 4.5 缺少技能图谱特有的前端能力

| 能力 | 现状 | 期望 |
|------|------|------|
| 技能搜索推荐 | 仅有基础搜索 | 基于依赖关系的智能推荐 |
| 技能对比 | 无 | 选择两个技能，对比依赖、冲突、互补 |
| 技能组合规划 | 无 | 给定目标能力，推荐技能组合路径 |
| 图谱差异对比 | ProjectDiff 页面存在但后端无 diff 端点 | 项目间图谱差异对比 |
| 导入进度可视化 | 后端有异步导入，前端无进度展示 | WebSocket/SSE 实时进度 |

---

## 五、架构层面的改进建议

### 5.1 边类型存储统一方案

**方案 A（推荐）：** 修改 `importEdges()` 按 `type` 属性创建对应的 Neo4j 关系类型
- 优点：查询性能更好，语义清晰
- 缺点：需要修改导入逻辑

**方案 B：** 修改技能分析查询，使用 `:RELATED` + `type` 属性过滤
- 优点：改动小
- 缺点：查询性能差，无法利用 Neo4j 关系类型索引

### 5.2 清理 APK 遗留代码

需要清理的模块/文件：
- 前端：Dashboard 中的安全评估/入口点/框架检测逻辑
- 前端：StringSearch, PatternSearch, StringIntelligence, HierarchyView 页面
- 后端：`searchStrings()`, `findMethodPatterns()` 方法
- 后端：`StringSearchResult`, `PatternDetectionResult` 类型
- 前端：20 个无路由的侧边栏菜单项

### 5.3 Project 存储统一

**方案：** 废弃 Neo4j 中的项目节点，统一使用 MySQL/JPA 的 ProjectRepository。GraphRepository 中的 `projectId` 参数改为直接使用 MySQL 中的 project ID 过滤节点。

---

## 六、优先级行动建议

### 立即修复（阻塞可用性）

| # | 问题 | 工作量 | 风险 |
|---|------|--------|------|
| 1 | SkillImporter 注册为 Spring Bean | Tiny | Low |
| 2 | 修复边类型存储不一致（方案 A） | Small | Medium |
| 3 | 前端移除 10 个未定义 API 的调用 + 3 个缺失类型 | Small | Low |

### 近期完善（提升质量）

| # | 问题 | 工作量 | 风险 |
|---|------|--------|------|
| 4 | 清理 20 个无路由的侧边栏菜单项 | Tiny | Low |
| 5 | 移除 APK 遗留端点（strings, patterns） | Small | Low |
| 6 | 补 GraphRepository 单元测试 | Medium | Low |
| 7 | 修复 projectId 过滤不完整 | Small | Medium |
| 8 | 修复 Cypher 注入风险 | Tiny | Low |
| 9 | 清理 findSkillImpact 死代码 | Tiny | Low |

### 中期增强（扩展能力）

| # | 问题 | 工作量 | 风险 |
|---|------|--------|------|
| 10 | 统一 Project 存储到 MySQL | Medium | Medium |
| 11 | 补集成测试（Testcontainers） | Medium | Low |
| 12 | 导入文件清理机制 | Tiny | Low |
| 13 | 技能对比页面 | Medium | Low |
| 14 | 导入进度可视化 | Small | Low |

### 长期规划（差异化能力）

| # | 问题 | 工作量 | 风险 |
|---|------|--------|------|
| 15 | 技能智能推荐 | Large | Medium |
| 16 | 技能组合规划 | Large | Medium |
| 17 | 图谱差异对比（后端） | Medium | Medium |
