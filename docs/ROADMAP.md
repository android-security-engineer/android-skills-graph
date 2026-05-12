# Code Graph 产品路线图

> 定位：为 Android 逆向分析 Agent 提供代码知识图谱查询服务

---

## 产品愿景

Code Graph 是一个 **Agent-facing 的代码链路查询引擎**。它的消费者不是人类，而是 AI Agent。Agent 通过结构化 API 查询 APK 内部的代码关系图谱，获取调用链路、作用域分析、安全边界等信息，从而辅助自动化逆向分析。

核心价值链：

```
APK 导入 → 多层解析 → 图数据库存储 → Agent 通过 API 查询代码链路
```

---

## 当前能力盘点 (Round 0)

| 能力 | 状态 | API |
|------|------|-----|
| APK 上传与 DEX 解析 | ✅ 已完成 | `POST /api/v1/apk/upload` |
| 多 DEX 支持 | ✅ 已完成 | 自动处理 classes.dex, classes2.dex... |
| 节点/边导入到 Neo4j | ✅ 已完成 | 内部流程 |
| 正向调用链追踪 | ✅ 已完成 | `GET /nodes/callchain?id=X&depth=5` |
| 两点间最短路径 | ✅ 已完成 | `GET /nodes/path?sourceId=A&targetId=B` |
| 节点邻居查询 | ✅ 已完成 | `GET /nodes/neighbors?id=X&depth=1` |
| 模式检测 (crypto/network/file_io/reflection) | ✅ 已完成 | `GET /patterns/{pattern}` |
| 字符串常量搜索 | ✅ 已完成 | `GET /strings?query=X` |
| 节点分页浏览 | ✅ 已完成 | `GET /nodes?type=X&layer=Y&search=Z` |
| 项目隔离 | ✅ 已完成 | 所有查询支持 projectId |

---

## Round 1: Agent-Ready API

**目标：** 让 Agent 能用自然的方式完成"溯源"和"画像"两类核心查询

**交付时间：** 1-2 周

### R1.1 反向调用链 (Who calls X?)

Agent 需要回答："谁调用了 `LoginActivity.login`？"——溯源场景。

```
GET /api/v1/graph/nodes/callers?id={nodeId}&depth={depth}
```

返回所有调用该节点的上游链路，支持深度控制。

**依赖：** 新增 Cypher 反向遍历查询（现有 `findCallChain` 只做正向）

### R1.2 节点 Scope 聚合 (Class Profile)

Agent 需要一次请求拿到一个类的完整画像："`CryptoHelper` 这个类包含哪些方法、调用了哪些外部 API、引用了哪些字符串？"

```
GET /api/v1/graph/nodes/scope?id={nodeId}
```

返回结构化 Scope 对象：

```json
{
  "node": { "id": "...", "type": "SmaliClass", "name": "Lcom/example/CryptoHelper;" },
  "methods": [...],
  "fields": [...],
  "outgoingCalls": [...],
  "incomingCalls": [...],
  "stringReferences": [...],
  "supertypes": [...],
  "summary": "类 CryptoHelper 包含 8 个方法，调用了 Cipher/SecretKeySpec 等 12 个外部方法"
}
```

**关键设计：** `summary` 字段提供人类/Agent 可读的一句话摘要。

### R1.3 字符串反向引用 (Where is string X used?)

Agent 需要回答："URL `https://api.example.com/login` 在哪些方法中被引用？"

```
GET /api/v1/graph/strings/backref?value={stringValue}
```

返回引用该字符串的所有方法节点。

### R1.4 Agent-Friendly 响应格式

现有 API 返回原始 Neo4j 属性 Map，对 Agent 不友好。需要：

- 统一响应结构：`{ success, data, summary }`
- `summary` 字段：每次查询附带一句自然语言描述
- 节点对象增加 `displayName`（人类可读名称）和 `layerLabel`（层级标签）

---

## Round 2: 深度代码智能

**目标：** 让 Agent 能做安全审计级别的分析

**交付时间：** 2-3 周

### R2.1 敏感 API 可达性分析

Agent 问："从 `MainActivity` 出发，能否到达 `Cipher.doFinal`？经过哪些路径？"

```
GET /api/v1/graph/reachability?source={nodeId}&target={nodeId}&maxDepth=10
```

返回所有可达路径（不仅是最短路径），附带路径语义标签。

### R2.2 权限边界分析

Agent 问："这个调用链经过了哪些需要 Android 权限的操作？"

```
GET /api/v1/graph/chain/permissions?path={nodeId1,nodeId2,...}
```

分析一条链路上涉及的系统权限（网络、文件、相机等）。

### R2.3 调用链语义标注

为调用链的每一步添加语义标签：

```json
{
  "chain": [
    { "node": "MainActivity.onCreate", "role": "entry_point" },
    { "node": "LoginActivity.login", "role": "user_action" },
    { "node": "ApiClient.sendRequest", "role": "network_io" },
    { "node": "Cipher.doFinal", "role": "crypto_operation" }
  ],
  "tags": ["authentication", "network", "encryption"],
  "risk": "high"
}
```

### R2.4 数据流线索

追踪特定类型的值如何在方法间传递。例如："从 `SharedPref.getString("token")` 出发，token 值被传递到哪些方法？"

```
GET /api/v1/graph/dataflow?source={nodeId}&field={fieldName}
```

### R2.5 批量查询接口

Agent 一次请求中提交多个查询，减少网络往返：

```
POST /api/v1/graph/batch
{
  "queries": [
    { "type": "callchain", "params": { "id": "X", "depth": 3 } },
    { "type": "callers", "params": { "id": "Y", "depth": 2 } },
    { "type": "scope", "params": { "id": "Z" } }
  ]
}
```

---

## Round 3: Agent 原生集成

**目标：** 让 Agent 框架（LangChain、AutoGPT、Claude 等）能即插即用

**交付时间：** 2-3 周

### R3.1 MCP Server

实现 Model Context Protocol 服务端，Agent 通过 MCP 协议直接调用 Code Graph 的查询能力：

- `code-graph.search_nodes` — 搜索节点
- `code-graph.trace_callchain` — 追踪调用链
- `code-graph.find_callers` — 反向溯源
- `code-graph.get_scope` — 获取节点画像
- `code-graph.find_path` — 两点路径
- `code-graph.search_strings` — 搜索字符串
- `code-graph.detect_patterns` — 模式检测
- `code-graph.analyze_reachability` — 可达性分析

### R3.2 OpenAPI Schema / Function Calling

为每个 API 生成 OpenAPI 3.0 规范和 function calling schema，Agent 框架可自动发现和调用。

### R3.3 查询结果摘要增强

每个 API 响应包含结构化摘要，Agent 可直接作为推理上下文：

```json
{
  "summary": "从 MainActivity.onCreate 到 Cipher.doFinal 存在 2 条路径，最短路径经过 4 个方法调用，涉及网络 I/O 和加密操作",
  "pathCount": 2,
  "shortestPathLength": 4,
  "tags": ["network", "crypto", "authentication"]
}
```

### R3.4 上下文窗口优化

Agent 的上下文窗口有限。提供结果裁剪策略：

- `summarize=true` — 只返回摘要，不返回完整节点列表
- `maxTokens=2000` — 限制响应 token 数
- `focus=chain` — 只返回链路，省略节点属性

---

## Round 4: 高级分析能力

**目标：** 提供人类专家级别的逆向分析洞察

**交付时间：** 4-6 周

### R4.1 组件入口点分析

自动识别 APK 的四大组件入口点（Activity、Service、Receiver、Provider），为每个入口点生成调用链概览。

```
GET /api/v1/graph/entrypoints?projectId={id}
```

### R4.2 安全风险评估

基于调用链分析自动评估安全风险：

- 硬编码密钥检测
- 不安全网络通信（HTTP 明文）
- 敏感数据泄露路径
- WebView 潜在漏洞
- 动态代码加载（DexClassLoader）

```
GET /api/v1/graph/security/assessment?projectId={id}
```

### R4.3 跨 APK 对比分析

对比两个版本的 APK，识别代码变更和新增的调用链路。

```
GET /api/v1/graph/diff?projectA={id1}&projectB={id2}
```

### R4.4 代码模式知识库

预置 Android 逆向领域知识图谱：

- 常见加固/混淆模式识别
- 常见网络框架调用模式（OkHttp、Retrofit、Volley）
- 常见加密库使用模式
- 常见反调试/反Hook 技术识别

---

## Round 5: Frontend Analysis Pages ✅ COMPLETED

**目标：** 为 Round 1-4 的 10+ 个后端分析 API 构建完整的前端 UI 页面

**交付内容：**
- Security Assessment 页面 — 安全漏洞检测 + 风险等级仪表盘
- Entry Points 页面 — Activity/Service/Receiver/Provider 入口分析
- Framework Detection 页面 — 框架识别 + 反分析技术检测
- Analysis Dashboard 页面 — 综合分析面板（可达性/权限/语义/调用者）
- 路由和导航集成 — 4 个新页面加入侧边栏导航

## Round 6: MCP Completion + Dashboard Enhancement ✅ COMPLETED

**目标：** 补全 MCP Server 的 R4 工具，升级 Dashboard 为智能分析概览

**交付内容：**
- MCP Server 新增 4 个工具：analyze_entrypoints, assess_security, detect_frameworks, compare_projects
- Dashboard 增强：安全风险指示器、入口点摘要、框架检测摘要、Security Alert 横幅

## Round 7: Quality Hardening ✅ COMPLETED

**目标：** 补齐项目最大质量短板 — 零测试覆盖、catch-all 错误处理、API 文档缺失

**交付内容：**
- 自定义异常体系（GraphException + NodeNotFoundException + DatabaseUnavailableException）
- @ControllerAdvice 全局异常处理器（404/503/400/500 分级响应）
- GraphController 重构：移除 20+ catch-all 块，异常统一传播
- GraphStore interface 提取（支持 Mockito mock 具体类）
- 16 个 MockMvc 单元测试覆盖全部核心端点
- 24 个 @Operation OpenAPI 注解（Swagger UI 完整文档）
- 前端 Vitest 测试基础设施（13 个测试：Dashboard + API service）

## Round 8: CI/CD + Docker Containerization ✅ COMPLETED

**目标：** 建立自动化流水线和容器化部署，让项目具备生产级交付能力

**交付内容：**
- GitHub Actions CI 流水线（后端测试 + 前端构建/测试，push/PR 自动触发）
- 后端 Dockerfile（多阶段构建：Maven 编译 + JRE 运行时）
- 前端 Dockerfile（多阶段构建：Vite 编译 + Nginx 运行 + API 代理 + SPA 路由）
- docker-compose.yml 全栈编排（Neo4j + Backend + Frontend，健康检查，数据卷）
- .dockerignore 优化构建上下文
- Makefile 统一开发/测试/部署命令

## Round 9: UX Enhancement ✅ COMPLETED

**目标：** 补齐 UX 缺口，提升项目可用性和开发者体验

**交付内容：**
- Cross-Project Diff 页面 — 双项目选择器 + added/removed/common 统计卡片 + 对比列表
- Security Assessment ECharts 饼图 — severity 分布可视化（donut chart）
- CLAUDE.md 项目引导 — 架构概览、开发命令、关键约定
- CORS 生产配置 — 从 CORS_ORIGINS 环境变量读取 allowed origins

## Round 10: Feature Completion ✅ COMPLETED

**目标：** 兑现 ROADMAP 所有承诺，实现 R2.4 Data Flow API，补齐项目文档

**交付内容：**
- R2.4 Data Flow API — Cypher 查询追踪字段/变量通过方法调用的数据流动路径（`GET /dataflow`）
- MCP trace_dataflow 工具 — Agent 可通过 MCP 协议调用数据流分析（第 16 个工具）
- Analysis Dashboard Data Flow 面板 — 三列布局集成语义标注 + 数据流追踪 + 调用者分析
- README.md — 完整项目文档（架构、快速开始、API 参考、功能总览、配置说明）

**里程碑：** ROADMAP R1-R10 全部完成，所有承诺功能已兑现。

## Round 11: Production Readiness ✅ COMPLETED

**目标：** 提升项目生产可靠性 — 健康检查、测试覆盖、错误处理、图谱交互增强

**交付内容：**
- Health Check 端点 — 探测 Neo4j 连接状态（`GET /health`）
- 后端测试覆盖扩展 — 从 16 个测试扩展到 28 个 MockMvc 测试（覆盖全部端点 + health）
- 前端 API 错误拦截器 — axios response interceptor 统一错误日志
- React ErrorBoundary — 防止页面级崩溃，提供重载按钮
- Graph Explorer 节点详情面板 — 点击节点弹出属性详情浮层

## Round 12: Frontend Test Coverage Expansion ✅ COMPLETED

**目标：** 扩展前端测试覆盖，从 2 个测试文件提升到 8 个，覆盖核心分析页面

**交付内容：**
- SecurityAssessment 测试 — 9 个测试（渲染、加载、统计数据、findings 表格、severity 图表、category 标签）
- EntryPointAnalysis 测试 — 7 个测试（渲染、加载、类型统计、入口表格、Launcher 标签）
- ProjectList 测试 — 4 个测试（标题、按钮、项目卡片、元素计数）
- NodeBrowser 测试 — 6 个测试（标题、总数标签、刷新按钮、表格列、节点数据）
- AnalysisDashboard 测试 — 4 个测试（标题、搜索输入、按钮、空状态）
- StringSearch 测试 — 3 个测试（标题、搜索输入、空状态）
- api.test.ts 修复 — 补齐 axios interceptors mock，修复测试文件级失败
- 前端测试总数从 13 个提升到 46 个（8 个测试文件全部通过）

## Round 13: MCP Server Tests + Backend Test Gap Fill ✅ COMPLETED

**目标：** 填补 MCP Server 零测试覆盖和后端 7 个端点测试缺失，增强 CI 流水线

**交付内容：**
- MCP Server Vitest 测试基础设施 — vitest.config.ts + npm test script
- MCP Server 23 个测试 — 覆盖全部 16 个工具的 API 调用参数映射、响应格式化、错误处理
- 后端 8 个新测试 — 补齐 nodes、callers、annotate、patterns、export、diff、detect 端点
- 后端测试总数从 28 提升到 36 个（27 个端点全覆盖）
- CI 增强 — GitHub Actions 新增 MCP Server 构建测试 job

## Round 14: Complete Frontend Test Coverage ✅ COMPLETED

**目标：** 补齐最后 7 个前端页面的测试覆盖，实现 100% 页面级测试

**交付内容：**
- About 测试 — 7 个测试（标题、描述、Tech Stack、模块列表、标签）
- PatternSearch 测试 — 5 个测试（标题、5 个模式分类卡片、空状态提示）
- ApkManager 测试 — 3 个测试（标题、拖拽区域、初始状态）
- ProjectDiff 测试 — 3 个测试（标题、项目选择器标签、初始状态）
- FrameworkDetection 测试 — 4 个测试（加载状态、标题、统计卡片、框架表格）
- ChainExplorer 测试 — 6 个测试（标题、模式选择、搜索框、按钮、空状态）
- 前端测试总数从 46 提升到 74 个（14 个测试文件全部通过）
- README.md 更新 — 同步最新测试计数

## Round 15: Final Frontend Test + Docker Hardening ✅ COMPLETED

**目标：** 补齐最后 1 个前端页面测试，强化 Docker Compose 生产配置

**交付内容：**
- GraphExplorer 测试 — 7 个测试（标题、搜索框、Reload 按钮、布局选择、图层例标签、空状态、GraphChart 渲染）
- 前端测试达到 100% 页面覆盖 — 15 个页面全部测试，81 个测试通过
- Docker restart: unless-stopped — 所有 3 个服务自动重启
- Docker 资源限制 — Neo4j 2G、Backend 1G、Frontend 256M
- Docker backend health check — curl /health 端点探测

## Round 16: API Validation + Component Tests + Makefile Polish ✅ COMPLETED

**目标：** 补齐 API 输入校验缺口，添加前端组件测试，完善 Makefile 全量测试命令

**交付内容：**
- @Validated 输入校验 — depth (1-20), limit (1-500), offset (min 0) 参数边界检查
- ConstraintViolationException 处理器 — 返回 HTTP 400 而非 500
- 4 个后端校验测试 — depth/limit/offset 越界均返回 400
- NodeDetail 组件测试 — 7 个测试（null 节点、显示名、类型标签、关闭回调）
- ProjectCard 组件测试 — 7 个测试（项目名、APK 名、统计、点击回调）
- GraphChart 组件测试 — 3 个测试（渲染、容器高度、G6 构造）
- Makefile 新增 test-mcp 和 test-all 目标
- 后端测试 36→41，前端测试 81→98（18 个测试文件）
- 项目总测试数：162（41+98+23）

## Round 17: Backend Logging + Config Externalization + Docker Polish ✅ COMPLETED

**目标：** 为后端核心操作添加 SLF4J 日志，外部化配置，优化 Docker 构建

**交付内容：**
- GraphRepository SLF4J 日志 — 7 个关键方法添加 info/debug/error 级别日志
- graph-store slf4j-api 依赖 — 补齐日志编译依赖
- application.yml 环境变量化 — SERVER_PORT/NEO4J_URI/NEO4J_USER/NEO4J_PASSWORD/MAX_FILE_SIZE/LOG_LEVEL 全部支持 ${ENV:default}
- .dockerignore 优化 — 根目录新增 build/*.log/dependency-reduced-pom.xml，前端新增 .env/coverage

---

## Round 18: Advanced RE Chain Analysis ✅ COMPLETED

**目标：** 为 Android 逆向分析添加 9 项高级链路分析能力（污点分析、类继承、虚方法分派、ICC、特征链、混淆检测、目的推断、死代码检测）

**交付内容：**
- 6 个新分析引擎：TaintAnalyzer、HierarchyAnalyzer、IccAnalyzer、FeatureChainAnalyzer、ObfuscationAnalyzer、DeadCodeAnalyzer
- 9 个新 API 端点：/taint、/hierarchy、/overrides、/dispatch、/icc、/chains/{template}、/deobfuscation、/deobfuscation/infer、/deadcode
- 6 个新 MCP 工具
- 9 个前端 API 函数

---

## Round 19: Deep Chain Analysis + R18 Visualization ✅ COMPLETED

**目标：** 补齐链路分析最后三块拼图——加密操作链路、网络请求重构、版本语义变更——同时为 R18 的 6 项新能力创建前端可视化页面

**交付内容：**
- 3 个新分析引擎：CryptoChainAnalyzer、NetworkChainAnalyzer、SemanticDiffAnalyzer
- 4 个新 API 端点：/crypto/chain、/network/endpoints、/semantic-diff、/report（一键综合报告）
- 4 个新 MCP 工具：analyze_crypto_chains、analyze_network_endpoints、analyze_semantic_diff、generate_analysis_report
- 6 个前端可视化页面：Crypto Chains、Network Endpoints、Taint Analysis、Hierarchy、Obfuscation、Dead Code
- 6 个前端测试文件（18 个新测试）
- 项目侧边栏新增 6 个导航项（Analysis 组 + Tools 组）

**API 端点：** 33 → 37 | **MCP 工具：** 22 → 26 | **前端页面：** 15 → 21 | **测试：** 188 (41+124+23)

---

## Round 20: RE 深度防御分析与攻击面评估 ✅ COMPLETED

**目标：** 补齐逆向工程三个关键视角——反逆向防御检测、导出组件攻击面、字符串智能分析

**交付内容：**
- AntiREAnalyzer：6 类反逆向技术检测（anti-debug/anti-hook/root/emulator/cert-pinning/integrity）+ 绕过建议 + RE 难度评级
- ComponentExportAnalyzer：导出组件攻击面分析（Activity/Service/Provider/Receiver 风险评估 + 攻击向量识别）
- StringIntelligenceAnalyzer：字符串自动分类（URL/IP/credential/Base64/path/config 等 12 类）+ 风险评分
- 3 个前端页面：Anti-RE Analysis、Attack Surface、String Intelligence
- 3 个新 MCP 工具：analyze_anti_re、analyze_attack_surface、analyze_string_intelligence
- 项目侧边栏新增 Anti-RE、Attack Surface（Analysis 组）+ String Intel（Explorer 组）

**API 端点：** 37 → 40 | **MCP 工具：** 26 → 29 | **前端页面：** 21 → 24 | **测试：** 197 (41+133+23)

---

## Round 优先级排序

| Round | 价值 | 工作量 | 优先级 |
|-------|------|--------|--------|
| R1: Agent-Ready API | Agent 基本可用 | 1-2 周 | **P0 — 立即开始** |
| R2: 深度代码智能 | 安全审计能力 | 2-3 周 | P1 — R1 完成后 |
| R3: Agent 原生集成 | 即插即用 | 2-3 周 | P1 — 可与 R2 并行 |
| R4: 高级分析 | 专家级洞察 | 4-6 周 | P2 — 基础稳固后 |

---

## 成功指标

- **R1 完成：** Agent 能通过 API 完成溯源查询和节点画像，5 次 API 调用内完成典型逆向分析任务
- **R2 完成：** Agent 能自动检测 80% 以上的常见安全模式（crypto/network/reflection）
- **R3 完成：** 主流 Agent 框架（Claude、LangChain）可通过 MCP 直接接入
- **R4 完成：** 对一个未知 APK，Agent 能在 10 次查询内生成完整的安全评估报告
