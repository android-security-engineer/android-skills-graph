# Round 18: Android 逆向链路分析能力增强

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 Android 逆向工程师增加 6 项核心链路分析能力——污点分析、类继承分析、组件间通信分析、端到端功能链路、混淆智能、死代码检测——使 Code Graph 从"调用链查询工具"升级为"逆向分析知识引擎"。

**Architecture:** 每项能力三层架构：Backend Analyzer（Cypher 查询 + Java 分析引擎）→ REST API Endpoint → MCP Tool（Agent 集成）。新增 6 个分析引擎类，复用现有 GraphRepository 的 Neo4j 连接和 SemanticAnalyzer 的语义标签。前端新增综合分析页面整合所有能力。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher), React 19, Ant Design 6, TypeScript, MCP SDK

**Risks:**
- 污点分析传播路径可能爆炸 → 缓解：限制最大传播深度（默认 10）和结果数量（默认 100）
- 类继承分析依赖 SMALI_EXTENDS/IMPLEMENTS 边的完整性 → 缓解：这些边已由 parser-smali 正确生成
- ICC 分析需要解析 Intent 构造参数 → 缓解：先做字符串级 Intent target 解析，不尝试完整数据流

---

## 现有能力盘点与缺口分析

### 已有（R1-R17）

| 能力 | 状态 | 分析深度 |
|------|------|---------|
| 正向/反向调用链追踪 | ✅ | INVOKE_* 边遍历，深度 1-20 |
| 最短路径 + 全路径可达性 | ✅ | Neo4j shortestPath + allShortestPaths |
| 安全漏洞检测 | ✅ | 15 个关键字模式，关键字级 |
| 语义角色标注 | ✅ | 12 个角色标签，方法名级 |
| 框架/SDK 识别 | ✅ | 16 个框架签名，包名级 |
| 权限映射 | ✅ | 20+ 方法→权限映射 |
| 反分析检测 | ✅ | 4 类反分析技术 |
| 数据流追踪 | ✅ | 字段级，INVOKE 边跟随 |
| 入口点分析 | ✅ | 4 大组件入口 + 可达链路 |
| 跨版本对比 | ✅ | 节点增/删/共统计 |
| MCP 16 工具 | ✅ | 覆盖上述所有能力 |

### 关键缺口（逆向工程师视角）

```
┌─────────────────────────────────────────────────────────────┐
│ 逆向工程师的工作流程                                        │
│                                                             │
│  1. "这个用户输入最终去了哪里？" ──── ❌ 缺少污点分析        │
│  2. "哪些子类实现了这个接口？" ──── ❌ 缺少继承分析          │
│  3. "Activity A 怎么启动 Activity B？" ── ❌ 缺少 ICC 分析   │
│  4. "从登录到发请求的完整链路？" ──── ❌ 缺少功能链路模板    │
│  5. "这个 a.b.c 到底是干什么的？" ─── ❌ 缺少混淆智能        │
│  6. "有没有隐藏的后门代码？" ────────── ❌ 缺少死代码检测    │
└─────────────────────────────────────────────────────────────┘
```

---

### Task 1: 污点分析引擎（Taint Analysis）

**Depends on:** None
**Priority:** P0 — 逆向分析最核心的缺失能力
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/TaintAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（新增 taint 查询方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（新增 API 端点）
- Create: `mcp-server/src/tools/analyze_taint.ts`（MCP 工具）
- Create: `frontend/src/pages/TaintAnalysis.tsx`（前端页面）
- Create: `frontend/src/pages/__tests__/TaintAnalysis.test.tsx`（测试）

**设计思路：**

污点分析追踪不受信数据从 Source（用户输入、网络响应、Intent extras）到 Sink（命令执行、文件写入、网络发送、SQL）的传播路径。基于现有 SemanticAnalyzer 的角色标签和 GraphRepository 的调用链查询，构建 Source→Propagation→Sink 三层分析模型。

**Source 分类（数据来源）：**

```java
// 用户输入源
"getIntent", "getStringExtra", "getIntExtra", "getBooleanExtra"  // Intent extras
"getText", "getText.toString"                                      // EditText
"getStringExtra", "getBundleExtra"                                 // Bundle

// 持久化源
"getString", "getInt", "getFloat"                                  // SharedPreferences
"query", "rawQuery"                                                // SQLiteDatabase

// 网络源
"getInputStream", "getResponse", "body"                            // 网络响应
"string", "bytes"                                                  // Response body

// 文件源
"readLine", "read", "buffer"                                       // 文件读取
```

**Sink 分类（危险操作）：**

```java
// 命令执行
"exec", "start", "command"                                         // Runtime.exec / ProcessBuilder

// 文件写入
"write", "createNewFile", "mkdirs"                                 // 文件操作

// 网络发送
"setRequestProperty", "openConnection", "enqueue"                  // 网络请求

// 加密
"doFinal", "update", "init"                                        // Cipher 操作

// 数据库
"insert", "update", "delete", "execSQL"                            // SQLiteDatabase

// 日志泄露
"Log.d", "Log.i", "Log.w", "Log.e", "Log.v"                       // Android Log
```

**传播规则：**
1. 沿 INVOKE_VIRTUAL/STATIC/DIRECT/INTERFACE 边传播
2. 跟踪方法返回值到调用者的传播
3. 跟踪方法参数到被调用方法的传播
4. 最大深度限制（默认 10）+ 结果数量限制（默认 100）

**API 设计：**

```
GET /api/v1/graph/taint?sourceId={nodeId}&sinkTypes={exec,file,network,crypto,sql,log}&maxDepth=10&projectId={id}
```

**响应格式：**

```json
{
  "success": true,
  "data": {
    "source": { "id": "...", "name": "getIntent", "role": "input_source" },
    "taintFlows": [
      {
        "sink": { "id": "...", "name": "Runtime.exec", "role": "command_exec" },
        "path": [
          { "id": "n1", "name": "getIntent", "role": "input_source" },
          { "id": "n2", "name": "getStringExtra", "role": "data_extraction" },
          { "id": "n3", "name": "processCommand", "role": "data_processing" },
          { "id": "n4", "name": "Runtime.exec", "role": "command_exec" }
        ],
        "pathLength": 4,
        "severity": "critical",
        "description": "用户输入通过 Intent 传递到命令执行，可能存在命令注入"
      }
    ],
    "totalFlows": 1,
    "summary": "发现 1 条从 getIntent 到 Runtime.exec 的污点传播路径，存在命令注入风险"
  }
}
```

- [ ] **Step 1: 创建 TaintAnalyzer — 定义 Source/Sink/Propagation 规则**

```java
// graph-store/src/main/java/com/codegraph/store/TaintAnalyzer.java
package com.codegraph.store;

import java.util.*;
import java.util.stream.Collectors;

public class TaintAnalyzer {

    // Source 分类：不受信数据来源
    private static final Map<String, String> TAINT_SOURCES = Map.ofEntries(
        // Intent extras
        Map.entry("getIntent", "intent_input"),
        Map.entry("getStringExtra", "intent_input"),
        Map.entry("getIntExtra", "intent_input"),
        Map.entry("getBooleanExtra", "intent_input"),
        Map.entry("getBundleExtra", "intent_input"),
        Map.entry("getParcelableExtra", "intent_input"),
        Map.entry("getSerializableExtra", "intent_input"),
        // User input
        Map.entry("getText", "user_input"),
        Map.entry("toString", "user_input"),
        // SharedPreferences
        Map.entry("getString", "shared_prefs"),
        Map.entry("getInt", "shared_prefs"),
        Map.entry("getFloat", "shared_prefs"),
        Map.entry("getLong", "shared_prefs"),
        // Database
        Map.entry("query", "database"),
        Map.entry("rawQuery", "database"),
        // Network
        Map.entry("getInputStream", "network_response"),
        Map.entry("string", "network_response"),
        Map.entry("body", "network_response"),
        // File
        Map.entry("readLine", "file_input"),
        Map.entry("read", "file_input")
    );

    // Sink 分类：危险操作
    private static final Map<String, String> TAINT_SINKS = Map.ofEntries(
        // Command execution
        Map.entry("exec", "command_exec"),
        // File write
        Map.entry("write", "file_write"),
        Map.entry("createNewFile", "file_write"),
        // Network send
        Map.entry("setRequestProperty", "network_send"),
        Map.entry("openConnection", "network_send"),
        Map.entry("enqueue", "network_send"),
        Map.entry("execute", "network_send"),
        // Crypto
        Map.entry("doFinal", "crypto"),
        Map.entry("init", "crypto"),
        // Database
        Map.entry("insert", "database_write"),
        Map.entry("execSQL", "database_write"),
        Map.entry("delete", "database_write"),
        Map.entry("update", "database_write"),
        // Logging
        Map.entry("Log.d", "log_leak"),
        Map.entry("Log.i", "log_leak"),
        Map.entry("Log.e", "log_leak"),
        Map.entry("Log.w", "log_leak")
    );

    public record TaintSource(String methodName, String category) {}
    public record TaintSink(String methodName, String category, String severity) {}
    public record TaintFlow(
        TaintSource source,
        TaintSink sink,
        List<Map<String, Object>> path,
        int pathLength,
        String severity,
        String description
    ) {}

    public List<TaintSource> identifySources(List<Map<String, Object>> nodes) {
        return nodes.stream()
            .filter(n -> TAINT_SOURCES.containsKey(String.valueOf(n.get("name"))))
            .map(n -> new TaintSource(
                String.valueOf(n.get("name")),
                TAINT_SOURCES.get(String.valueOf(n.get("name")))
            ))
            .collect(Collectors.toList());
    }

    public List<TaintSink> identifySinks(List<Map<String, Object>> nodes) {
        return nodes.stream()
            .filter(n -> {
                String name = String.valueOf(n.get("name"));
                return TAINT_SINKS.containsKey(name);
            })
            .map(n -> {
                String name = String.valueOf(n.get("name"));
                String cat = TAINT_SINKS.get(name);
                String severity = switch (cat) {
                    case "command_exec" -> "critical";
                    case "file_write", "network_send", "crypto" -> "high";
                    case "database_write" -> "medium";
                    case "log_leak" -> "low";
                    default -> "info";
                };
                return new TaintSink(name, cat, severity);
            })
            .collect(Collectors.toList());
    }

    public String assessFlowSeverity(String sourceCat, String sinkCat) {
        if (sinkCat.equals("command_exec") &&
            (sourceCat.equals("intent_input") || sourceCat.equals("user_input"))) {
            return "critical";
        }
        if (sinkCat.equals("crypto") && sourceCat.equals("network_response")) {
            return "high";
        }
        if (sinkCat.equals("network_send") && sourceCat.equals("shared_prefs")) {
            return "high";
        }
        return "medium";
    }
}
```

- [ ] **Step 2: 在 GraphRepository 新增 taintFlow 方法 — 执行污点传播查询**

```java
// 在 GraphRepository.java 新增方法（在 traceDataFlow 方法之后）

public Map<String, Object> traceTaintFlow(String sourceId, List<String> sinkTypes,
                                            int maxDepth, String projectId) {
    String projectFilter = projectId != null && !projectId.isEmpty()
        ? "AND n.projectId = $projectId" : "";

    // 1. 找到从 source 出发的所有可达节点
    String sourceQuery = """
        MATCH path = (source:BaseNode {id: $sourceId})-[*..%d]-(target:BaseNode)
        WHERE ALL (r IN relationships(path) WHERE type(r) IN [
            'INVOKE_VIRTUAL', 'INVOKE_STATIC', 'INVOKE_DIRECT', 'INVOKE_INTERFACE', 'INVOKE_SUPER'
        ])
        %s
        WITH DISTINCT target, path
        RETURN target.id AS id, target.name AS name, target.type AS type,
               target.layer AS layer
        """.formatted(maxDepth, projectFilter);

    // 2. 从可达节点中筛选 Sink
    String sinkFilter = sinkTypes != null && !sinkTypes.isEmpty()
        ? sinkTypes.stream().map(this::mapSinkTypeToPattern).collect(Collectors.joining("|"))
        : "exec|write|openConnection|enqueue|doFinal|insert|execSQL|Log.";

    // 3. 返回 source → sink 的完整传播路径
    String pathQuery = """
        MATCH path = (source:BaseNode {id: $sourceId})-[*..%d]-(sink:BaseNode)
        WHERE sink.name =~ $sinkPattern
        AND ALL (r IN relationships(path) WHERE type(r) IN [
            'INVOKE_VIRTUAL', 'INVOKE_STATIC', 'INVOKE_DIRECT', 'INVOKE_INTERFACE'
        ])
        %s
        RETURN path, sink.id AS sinkId, sink.name AS sinkName
        ORDER BY length(path) ASC
        LIMIT 100
        """.formatted(maxDepth, projectFilter);

    Map<String, Object> params = new HashMap<>();
    params.put("sourceId", sourceId);
    params.put("sinkPattern", ".*(" + sinkFilter + ").*");
    if (projectId != null) params.put("projectId", projectId);

    return executeQuery(pathQuery, params);
}
```

- [ ] **Step 3: 在 GraphController 新增 taint API 端点**

```java
// 在 GraphController.java 新增端点

@Operation(summary = "Taint analysis - trace data flow from source to sink")
@GetMapping("/taint")
public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeTaint(
    @RequestParam String sourceId,
    @RequestParam(required = false) List<String> sinkTypes,
    @RequestParam(defaultValue = "10") @Min(1) @Max(20) int maxDepth,
    @RequestParam(required = false) String projectId
) {
    Map<String, Object> result = graphRepository.traceTaintFlow(
        sourceId, sinkTypes, maxDepth, projectId
    );
    return ResponseEntity.ok(ApiResponse.success("Taint analysis completed", result));
}
```

- [ ] **Step 4: 在 MCP Server 注册 analyze_taint 工具**

```typescript
// mcp-server/src/tools/analyze_taint.ts 或在 index.ts 中新增

{
  name: "analyze_taint",
  description: "Trace taint flow from source (user input, Intent, network) to sink (exec, file, network, crypto, SQL). Identifies security vulnerabilities.",
  inputSchema: {
    type: "object",
    properties: {
      sourceId: { type: "string", description: "Source node ID" },
      sinkTypes: {
        type: "array",
        items: { type: "string", enum: ["exec", "file", "network", "crypto", "sql", "log"] },
        description: "Types of sinks to trace to"
      },
      maxDepth: { type: "number", default: 10, minimum: 1, maximum: 20 },
      projectId: { type: "string" }
    },
    required: ["sourceId"]
  }
}
```

- [ ] **Step 5: 创建 TaintAnalysis 前端页面**

```tsx
// frontend/src/pages/TaintAnalysis.tsx
// 三栏布局：左-Source 选择器 | 中-传播路径可视化 | 右-风险详情
// 功能：
// 1. 搜索/选择 Source 节点
// 2. 勾选 Sink 类型过滤（exec/file/network/crypto/sql/log）
// 3. 可视化传播路径（树形 + 高亮）
// 4. 风险等级标签 + 描述
// 5. 路径节点可点击跳转到 Graph Explorer
```

- [ ] **Step 6: 验证污点分析**
Run: `mvn test -pl web-server -B`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 7: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/TaintAnalyzer.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java mcp-server/src/ frontend/src/pages/TaintAnalysis.tsx frontend/src/pages/__tests__/TaintAnalysis.test.tsx && git commit -m "feat(analysis): add taint analysis engine for source-to-sink data flow tracking"`

---

### Task 2: 类继承与多态分派分析

**Depends on:** None
**Priority:** P0 — Android 大量使用继承体系，理解多态分派是逆向基础
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/HierarchyAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（新增 hierarchy 查询）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（新增 3 个端点）
- Modify: `mcp-server/src/index.ts`（新增 analyze_hierarchy 工具）
- Modify: `frontend/src/services/api.ts`（新增 hierarchy API 调用）

**设计思路：**

已有 SMALI_EXTENDS 和 SMALI_IMPLEMENTS 边，但未提供分析 API。需要：
1. **继承树遍历** — 给定类，获取完整继承链到 Object
2. **方法覆盖链** — 给定方法，找到所有覆盖版本
3. **虚分派解析** — 给定接口/虚方法调用，解析到所有可能的具体实现

**API 设计：**

```
# 完整继承树
GET /api/v1/graph/hierarchy?id={classNodeId}&projectId={id}
# → { node, supertypes, subtypes, interfaces, implementors }

# 方法覆盖链
GET /api/v1/graph/overrides?methodId={methodNodeId}&projectId={id}
# → { method, overrides: [...], overriddenBy: [...] }

# 虚分派解析
GET /api/v1/graph/dispatch?methodId={interfaceMethodNodeId}&projectId={id}
# → { interfaceMethod, implementations: [...] }
```

- [ ] **Step 1: 创建 HierarchyAnalyzer — 继承树和方法覆盖分析**

```java
// graph-store/src/main/java/com/codegraph/store/HierarchyAnalyzer.java
package com.codegraph.store;

import java.util.*;
import java.util.stream.Collectors;

public class HierarchyAnalyzer {

    public record ClassHierarchy(
        Map<String, Object> node,
        List<Map<String, Object>> supertypes,
        List<Map<String, Object>> subtypes,
        List<Map<String, Object>> interfaces,
        List<Map<String, Object>> implementors,
        int depth
    ) {}

    public record OverrideChain(
        Map<String, Object> method,
        List<Map<String, Object>> overrides,     // 此方法覆盖的父类方法
        List<Map<String, Object>> overriddenBy,  // 覆盖此方法的子类方法
        String polymorphicDispatch
    ) {}

    public record VirtualDispatch(
        Map<String, Object> interfaceMethod,
        List<Map<String, Object>> implementations,
        int implementationCount
    ) {}

    /**
     * 从方法名推断可能的覆盖关系
     * Android 中同名方法 + 不同类 = 可能的覆盖关系
     */
    public boolean isPotentialOverride(String methodName1, String methodName2) {
        if (methodName1 == null || methodName2 == null) return false;
        // 去掉括号后的签名部分，只比较方法名
        String name1 = methodName1.split("\\(")[0];
        String name2 = methodName2.split("\\(")[0];
        return name1.equals(name2);
    }

    /**
     * 评估继承链的逆向分析价值
     * Android 关键类（Activity, Service, View 等）的子类覆盖通常更有分析价值
     */
    public String assessAnalysisValue(String className) {
        if (className == null) return "low";
        if (className.contains("Activity") || className.contains("Fragment")) return "high";
        if (className.contains("Service") || className.contains("Receiver")) return "high";
        if (className.contains("View") || className.contains("Adapter")) return "medium";
        if (className.contains("Listener") || className.contains("Callback")) return "medium";
        return "low";
    }
}
```

- [ ] **Step 2: 在 GraphRepository 新增继承查询 Cypher**

```java
// GraphRepository.java 新增方法

// 继承树查询
public Map<String, Object> findClassHierarchy(String classId, String projectId) {
    String projectFilter = projectId != null ? "AND n.projectId = $projectId" : "";

    // 向上查继承链（supertypes）
    String superQuery = """
        MATCH (c:BaseNode {id: $classId})-[:SMALI_EXTENDS*1..10]->(super:BaseNode)
        WHERE super.type = 'SmaliClass' %s
        RETURN DISTINCT super.id AS id, super.name AS name, super.type AS type
        """.formatted(projectFilter);

    // 向下查子类链（subtypes）
    String subQuery = """
        MATCH (sub:BaseNode)-[:SMALI_EXTENDS*1..10]->(c:BaseNode {id: $classId})
        WHERE sub.type = 'SmaliClass' %s
        RETURN DISTINCT sub.id AS id, sub.name AS name, sub.type AS type
        """.formatted(projectFilter);

    // 接口实现
    String ifaceQuery = """
        MATCH (c:BaseNode {id: $classId})-[:SMALI_IMPLEMENTS]->(iface:BaseNode)
        WHERE iface.type = 'SmaliClass' %s
        RETURN DISTINCT iface.id AS id, iface.name AS name
        """.formatted(projectFilter);

    // 接口的实现类
    String implQuery = """
        MATCH (impl:BaseNode)-[:SMALI_IMPLEMENTS]->(iface:BaseNode {id: $classId})
        WHERE impl.type = 'SmaliClass' %s
        RETURN DISTINCT impl.id AS id, impl.name AS name
        """.formatted(projectFilter);

    // 执行并合并结果
    Map<String, Object> result = new HashMap<>();
    result.put("supertypes", executeQuery(superQuery, Map.of("classId", classId, "projectId", projectId)));
    result.put("subtypes", executeQuery(subQuery, Map.of("classId", classId, "projectId", projectId)));
    result.put("interfaces", executeQuery(ifaceQuery, Map.of("classId", classId, "projectId", projectId)));
    result.put("implementors", executeQuery(implQuery, Map.of("classId", classId, "projectId", projectId)));
    return result;
}

// 虚分派解析
public Map<String, Object> resolveVirtualDispatch(String methodId, String projectId) {
    String projectFilter = projectId != null ? "AND n.projectId = $projectId" : "";

    // 找到接口/虚方法的所有具体实现
    String dispatchQuery = """
        MATCH (ifaceMethod:BaseNode {id: $methodId})<-[:CONTAINS]-(iface:BaseNode)
        MATCH (impl:BaseNode)-[:SMALI_IMPLEMENTS]->(iface)
        MATCH (impl)-[:CONTAINS]->(implMethod:BaseNode)
        WHERE implMethod.name CONTAINS split(ifaceMethod.name, '(')[0]
        AND implMethod.type = 'SmaliMethod' %s
        RETURN DISTINCT implMethod.id AS id, implMethod.name AS name,
               impl.name AS className, impl.id AS classId
        """.formatted(projectFilter);

    return executeQuery(dispatchQuery, Map.of("methodId", methodId, "projectId", projectId));
}
```

- [ ] **Step 3: 在 GraphController 新增 3 个端点**

```java
// GraphController.java 新增

@Operation(summary = "Get class inheritance hierarchy")
@GetMapping("/hierarchy")
public ResponseEntity<ApiResponse<Map<String, Object>>> getHierarchy(
    @RequestParam String id,
    @RequestParam(required = false) String projectId
) {
    Map<String, Object> result = graphRepository.findClassHierarchy(id, projectId);
    return ResponseEntity.ok(ApiResponse.success("Class hierarchy retrieved", result));
}

@Operation(summary = "Get method override chain")
@GetMapping("/overrides")
public ResponseEntity<ApiResponse<Map<String, Object>>> getOverrides(
    @RequestParam String methodId,
    @RequestParam(required = false) String projectId
) {
    Map<String, Object> result = graphRepository.findOverrideChain(methodId, projectId);
    return ResponseEntity.ok(ApiResponse.success("Override chain retrieved", result));
}

@Operation(summary = "Resolve virtual dispatch targets")
@GetMapping("/dispatch")
public ResponseEntity<ApiResponse<Map<String, Object>>> resolveDispatch(
    @RequestParam String methodId,
    @RequestParam(required = false) String projectId
) {
    Map<String, Object> result = graphRepository.resolveVirtualDispatch(methodId, projectId);
    return ResponseEntity.ok(ApiResponse.success("Virtual dispatch resolved", result));
}
```

- [ ] **Step 4: 在 MCP Server 注册 analyze_hierarchy 工具**

```typescript
{
  name: "analyze_hierarchy",
  description: "Analyze class inheritance, method override chains, and resolve virtual dispatch targets for Android reverse engineering",
  inputSchema: {
    type: "object",
    properties: {
      classId: { type: "string", description: "Class node ID for hierarchy analysis" },
      methodId: { type: "string", description: "Method node ID for override/dispatch analysis" },
      analysisType: {
        type: "string",
        enum: ["hierarchy", "overrides", "dispatch"],
        description: "Type of hierarchy analysis"
      },
      projectId: { type: "string" }
    },
    required: []
  }
}
```

- [ ] **Step 5: 验证类继承分析**
Run: `mvn test -pl web-server -B`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/HierarchyAnalyzer.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java mcp-server/src/ frontend/src/services/api.ts && git commit -m "feat(analysis): add class hierarchy, override chain, and virtual dispatch analysis"`

---

### Task 3: 组件间通信（ICC）分析

**Depends on:** None（但 Task 2 的继承分析可增强 Activity 解析精度）
**Priority:** P1 — Android 组件间通信是最大的分析缺口
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/IccAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`
- Modify: `frontend/src/services/api.ts`
- Create: `frontend/src/pages/ICCAnalysis.tsx`

**设计思路：**

Android 应用由 Activity、Service、BroadcastReceiver、ContentProvider 四大组件构成，组件间通过 Intent 通信。分析 ICC 需：
1. **Intent 发送点检测** — startActivity/startService/sendBroadcast/setResult 调用
2. **Intent 目标解析** — 从字符串常量提取目标组件名
3. **组件可达性映射** — 从 AndroidManifest 中的 intent-filter 匹配
4. **数据流追踪** — extras 数据从发送方到接收方的传递

**ICC 调用模式识别：**

```java
// 显式 Intent（直接指定目标）
startActivity(new Intent(this, TargetActivity.class))
→ 检测 StringConst 中包含 Activity 类名的节点

// 隐式 Intent（通过 action 匹配）
startActivity(new Intent("com.example.ACTION_VIEW"))
→ 检测 StringConst 中包含 action 字符串
→ 匹配 AndroidManifest 中的 <intent-filter><action>

// Service 绑定
bindService(new Intent(this, MyService.class))
→ 同显式 Intent 检测逻辑

// Broadcast
sendBroadcast(new Intent("com.example.EVENT"))
→ 同隐式 Intent 检测逻辑
```

**API 设计：**

```
# 全局 ICC 映射
GET /api/v1/graph/icc?projectId={id}
# → { components, intentFlows, exportedComponents, implicitIntents }

# 组件数据流
GET /api/v1/graph/icc/flow?componentId={nodeId}&projectId={id}
# → { component, incomingIntents, outgoingIntents, dataFlow }
```

- [ ] **Step 1: 创建 IccAnalyzer — Intent 发送点检测和目标解析**

```java
// graph-store/src/main/java/com/codegraph/store/IccAnalyzer.java
package com.codegraph.store;

import java.util.*;
import java.util.regex.*;
import java.util.stream.Collectors;

public class IccAnalyzer {

    // ICC 方法 → 组件类型映射
    private static final Map<String, String> ICC_METHODS = Map.of(
        "startActivity", "Activity",
        "startActivityForResult", "Activity",
        "startActivityFromFragment", "Activity",
        "setResult", "Activity",
        "startService", "Service",
        "startForegroundService", "Service",
        "bindService", "Service",
        "stopService", "Service",
        "sendBroadcast", "BroadcastReceiver",
        "sendOrderedBroadcast", "BroadcastReceiver",
        "sendStickyBroadcast", "BroadcastReceiver",
        "LocalBroadcastManager.getInstance.sendBroadcast", "BroadcastReceiver",
        "getContentResolver.query", "ContentProvider",
        "getContentResolver.insert", "ContentProvider",
        "getContentResolver.update", "ContentProvider",
        "getContentResolver.delete", "ContentProvider"
    );

    // 常见隐式 Intent action
    private static final Set<String> KNOWN_ACTIONS = Set.of(
        "android.intent.action.VIEW",
        "android.intent.action.SEND",
        "android.intent.action.MAIN",
        "android.intent.action.PICK",
        "android.intent.action.DIAL",
        "android.intent.action.CALL",
        "android.net.conn.CONNECTIVITY_CHANGE",
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.SCREEN_ON",
        "android.intent.action.BATTERY_CHANGED"
    );

    public record IntentFlow(
        String iccMethod,
        String sourceComponent,
        String targetComponent,
        String intentType,     // explicit / implicit
        String componentType,  // Activity / Service / BroadcastReceiver / ContentProvider
        Map<String, Object> callerNode,
        List<String> extras    // putExtra key names
    ) {}

    public record IccMap(
        List<IntentFlow> flows,
        List<Map<String, Object>> exportedComponents,
        int explicitIntentCount,
        int implicitIntentCount
    ) {}

    /**
     * 从字符串常量推断 Intent 目标
     */
    public String classifyIntentTarget(String value) {
        if (value == null) return "unknown";
        // 类名模式（Lcom/example/Activity; 或 com.example.Activity）
        if (value.matches("L[\\w/$]+;") || value.matches("[\\w.]+\\.[A-Z]\\w+")) {
            return "explicit";
        }
        // Action 模式（包含点分隔的全小写或 android.intent 前缀）
        if (value.matches("[\\w.]+\\.[A-Z_]+") || value.startsWith("android.intent.")) {
            return "implicit";
        }
        return "unknown";
    }

    /**
     * 从 putExtra 调用提取 extra key 名称
     */
    public List<String> extractExtraKeys(List<Map<String, Object>> stringRefs) {
        Pattern keyPattern = Pattern.compile("\"([^\"]+)\"");
        return stringRefs.stream()
            .map(ref -> {
                String name = String.valueOf(ref.get("name"));
                // putExtra 的第一个参数通常是 key
                if (name.startsWith("\"")) {
                    Matcher m = keyPattern.matcher(name);
                    if (m.find()) return m.group(1);
                }
                return null;
            })
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
    }
}
```

- [ ] **Step 2: 在 GraphRepository 新增 ICC 查询**

```java
// GraphRepository.java 新增

public Map<String, Object> analyzeIcc(String projectId) {
    // 1. 查找所有 ICC 方法调用
    String iccQuery = """
        MATCH (caller:BaseNode)-[r:INVOKE_VIRTUAL|INVOKE_STATIC]->(iccMethod:BaseNode)
        WHERE iccMethod.name IN [
            'startActivity', 'startActivityForResult', 'startService',
            'startForegroundService', 'bindService', 'sendBroadcast',
            'sendOrderedBroadcast', 'getContentResolver'
        ]
        AND caller.projectId = $projectId
        RETURN caller.id AS callerId, caller.name AS callerName,
               iccMethod.id AS methodId, iccMethod.name AS methodName,
               type(r) AS edgeType
        """;

    // 2. 查找导出组件（exported=true 或有 intent-filter）
    String exportedQuery = """
        MATCH (manifest:BaseNode {type: 'AndroidManifestNode'})-[:CONTAINS]->(component:BaseNode)
        WHERE component.projectId = $projectId
        AND component.type IN ['Activity', 'Service', 'Receiver', 'Provider']
        AND (component.exported = true OR component.hasIntentFilter = true)
        RETURN component.id AS id, component.name AS name, component.type AS type
        """;

    Map<String, Object> params = Map.of("projectId", projectId);
    Map<String, Object> result = new HashMap<>();
    result.put("intentFlows", executeQuery(iccQuery, params));
    result.put("exportedComponents", executeQuery(exportedQuery, params));
    return result;
}
```

- [ ] **Step 3: 新增 ICC API 端点和 MCP 工具**

```java
// GraphController.java
@Operation(summary = "Analyze inter-component communication")
@GetMapping("/icc")
public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeIcc(
    @RequestParam String projectId
) {
    Map<String, Object> result = graphRepository.analyzeIcc(projectId);
    return ResponseEntity.ok(ApiResponse.success("ICC analysis completed", result));
}
```

```typescript
// MCP tool
{
  name: "analyze_icc",
  description: "Analyze Android inter-component communication: Intent flows, exported components, data flow between Activities/Services/Receivers",
  inputSchema: {
    type: "object",
    properties: {
      projectId: { type: "string", description: "Project ID" },
      componentId: { type: "string", description: "Optional specific component to analyze" }
    },
    required: ["projectId"]
  }
}
```

- [ ] **Step 4: 验证 ICC 分析**
Run: `mvn test -pl web-server -B`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 5: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/IccAnalyzer.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java mcp-server/src/ frontend/src/ && git commit -m "feat(analysis): add inter-component communication (ICC) analysis for Android"`

---

### Task 4: 端到端功能链路模板

**Depends on:** Task 1（污点分析可增强链路完整性）
**Priority:** P1 — 逆向工程师最常使用的分析模式
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/FeatureChainAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`
- Modify: `frontend/src/services/api.ts`

**设计思路：**

逆向工程师通常关注几类特定的功能链路：
1. **认证链路** — LoginActivity → credential validation → token storage → token usage
2. **网络请求链路** — URL 构建 → HTTP client → request → response → parsing
3. **加密链路** — key derivation/loading → algorithm setup → encrypt/decrypt → output
4. **数据持久化链路** — data collection → transformation → storage (SharedPrefs/DB/File)

每个模板定义：入口模式 + 中间节点模式 + 出口模式，使用 SemanticAnalyzer 的角色标签匹配。

**链路模板定义：**

```java
record FeatureTemplate(
    String name,         // "authentication", "network", "crypto", "persistence"
    String description,  // 人类可读描述
    List<String> entryPatterns,    // 入口匹配模式
    List<String> middlePatterns,   // 中间节点匹配模式
    List<String> exitPatterns,     // 出口匹配模式
    List<String> requiredRoles     // 必须包含的语义角色
) {}
```

**API 设计：**

```
# 列出所有可用模板
GET /api/v1/graph/chains/templates

# 执行特定模板的链路分析
GET /api/v1/graph/chains/{template}?projectId={id}&maxDepth=15

# 自定义链路搜索（起点模式 + 终点模式）
GET /api/v1/graph/chains/custom?entryPattern={regex}&exitPattern={regex}&projectId={id}
```

- [ ] **Step 1: 创建 FeatureChainAnalyzer — 定义和匹配功能链路模板**

```java
// graph-store/src/main/java/com/codegraph/store/FeatureChainAnalyzer.java
package com.codegraph.store;

import java.util.*;
import java.util.regex.Pattern;

public class FeatureChainAnalyzer {

    public record FeatureTemplate(
        String name,
        String description,
        List<String> entryPatterns,
        List<String> middlePatterns,
        List<String> exitPatterns,
        List<String> requiredRoles,
        String riskCategory
    ) {}

    public record FeatureChain(
        String templateName,
        Map<String, Object> entry,
        List<Map<String, Object>> path,
        Map<String, Object> exit,
        int length,
        List<String> semanticRoles,
        String riskLevel
    ) {}

    private static final List<FeatureTemplate> TEMPLATES = List.of(
        new FeatureTemplate(
            "authentication",
            "认证链路：从用户凭证输入到 Token 存储和使用",
            List.of("login", "authenticate", "signIn", "onLoginClick", "submitCredentials"),
            List.of("encrypt", "hash", "validate", "verify", "getToken", "generateToken"),
            List.of("SharedPreferences", "putString", "setData", "insert", "saveToken",
                    "addCookie", "setHeader", "putExtra"),
            List.of("user_action", "data_storage", "network_io"),
            "credential_handling"
        ),
        new FeatureTemplate(
            "network_request",
            "网络请求链路：从 URL 构建到响应解析",
            List.of("HttpURLConnection", "OkHttpClient", "Retrofit", "Request.Builder",
                    "URL", "setUrl", "newCall"),
            List.of("setRequestMethod", "setRequestProperty", "addHeader", "setBody",
                    "enqueue", "execute", "openConnection"),
            List.of("getInputStream", "string", "body", "getJSONArray", "getJSONObject",
                    "fromJson", "parseResponse", "onResponse"),
            List.of("network_io"),
            "data_exfiltration"
        ),
        new FeatureTemplate(
            "crypto",
            "加密链路：从密钥加载到加密输出",
            List.of("SecretKeySpec", "KeyGenerator", "getKey", "generateKey",
                    "PasswordBasedEncryption", "PBKDF2", "KeyStore"),
            List.of("Cipher.getInstance", "init", "IvParameterSpec", "update"),
            List.of("doFinal", "Base64.encode", "encrypt", "write"),
            List.of("crypto_operation"),
            "crypto_usage"
        ),
        new FeatureTemplate(
            "data_persistence",
            "数据持久化链路：从数据收集到本地存储",
            List.of("getText", "getString", "getStringExtra", "getIntent",
                    "readLine", "read", "body"),
            List.of("toString", "toJSON", "serialize", "format", "convert"),
            List.of("SharedPreferences.edit", "putString", "SQLiteDatabase.insert",
                    "FileOutputStream.write", "Room.insert", "Realm.commitTransaction"),
            List.of("data_storage"),
            "data_leakage"
        ),
        new FeatureTemplate(
            "dynamic_loading",
            "动态加载链路：从 DexClassLoader 到代码执行",
            List.of("DexClassLoader", "PathClassLoader", "loadClass", "loadLibrary",
                    "System.load", "Runtime.load"),
            List.of("forName", "newInstance", "getDeclaredMethod", "setAccessible",
                    "invoke", "getMethod"),
            List.of("invoke", "run", "execute", "start", "dispatch"),
            List.of("dynamic_loading", "reflection"),
            "code_injection"
        )
    );

    public List<FeatureTemplate> getTemplates() {
        return TEMPLATES;
    }

    public Optional<FeatureTemplate> findTemplate(String name) {
        return TEMPLATES.stream()
            .filter(t -> t.name().equals(name))
            .findFirst();
    }

    /**
     * 检查节点是否匹配模式列表
     */
    public boolean matchesPatterns(String nodeName, List<String> patterns) {
        if (nodeName == null) return false;
        return patterns.stream().anyMatch(p ->
            Pattern.compile(Pattern.quote(p), Pattern.CASE_INSENSITIVE)
                .matcher(nodeName).find()
        );
    }
}
```

- [ ] **Step 2: 在 GraphRepository 新增功能链路查询**

```java
// GraphRepository.java

public Map<String, Object> findFeatureChain(String templateName, String projectId, int maxDepth) {
    // 使用 FeatureChainAnalyzer 的模板匹配入口/出口节点
    // 然后查找入口→出口的可达路径
    // 结合 SemanticAnalyzer 的角色标签验证路径语义

    String entryMatch = getEntryPatterns(templateName);  // regex from template
    String exitMatch = getExitPatterns(templateName);     // regex from template

    String chainQuery = """
        MATCH (entry:BaseNode)-[r*..%d]->(exit:BaseNode)
        WHERE entry.name =~ $entryPattern
        AND exit.name =~ $exitPattern
        AND ALL (rel IN r WHERE type(rel) IN [
            'INVOKE_VIRTUAL', 'INVOKE_STATIC', 'INVOKE_DIRECT', 'INVOKE_INTERFACE'
        ])
        AND entry.projectId = $projectId
        WITH entry, exit, r
        ORDER BY length(r) ASC
        LIMIT 50
        RETURN entry, exit, r AS path, length(r) AS pathLength
        """.formatted(maxDepth);

    return executeQuery(chainQuery, Map.of(
        "entryPattern", entryMatch,
        "exitPattern", exitMatch,
        "projectId", projectId
    ));
}
```

- [ ] **Step 3: 新增 API 端点和 MCP 工具**

```java
// GraphController.java
@Operation(summary = "Analyze feature chain using template")
@GetMapping("/chains/{template}")
public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeFeatureChain(
    @PathVariable String template,
    @RequestParam String projectId,
    @RequestParam(defaultValue = "15") @Min(1) @Max(20) int maxDepth
) {
    Map<String, Object> result = graphRepository.findFeatureChain(template, projectId, maxDepth);
    return ResponseEntity.ok(ApiResponse.success("Feature chain analysis completed", result));
}
```

```typescript
// MCP tool
{
  name: "analyze_feature_chain",
  description: "Analyze end-to-end feature chains: authentication, network requests, crypto operations, data persistence, dynamic loading",
  inputSchema: {
    type: "object",
    properties: {
      template: {
        type: "string",
        enum: ["authentication", "network_request", "crypto", "data_persistence", "dynamic_loading"],
        description: "Feature chain template to analyze"
      },
      projectId: { type: "string" },
      maxDepth: { type: "number", default: 15 }
    },
    required: ["template", "projectId"]
  }
}
```

- [ ] **Step 4: 验证功能链路分析**
Run: `mvn test -pl web-server -B`
Expected:
  - Exit code: 0

- [ ] **Step 5: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/FeatureChainAnalyzer.java web-server/ mcp-server/ frontend/src/ && git commit -m "feat(analysis): add end-to-end feature chain templates for reverse engineering workflows"`

---

### Task 5: 混淆智能与反混淆辅助

**Depends on:** Task 2（继承分析可增强上下文推断）
**Priority:** P2 — 实际 APK 大部分经过混淆，此能力可显著提升分析效率
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/ObfuscationAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**设计思路：**

ProGuard/DexGuard 混淆将方法名/类名替换为短标识符（a, b, c 等）。通过分析这些标识符的使用上下文，可以推断其原始用途：
1. **上下文推断** — 方法调用 Cipher.getInstance() → 推断为加密相关方法
2. **行为聚类** — 相同行为模式的方法归为一类
3. **重命名建议** — 基于推断结果生成可读名称
4. **混淆技术分类** — ProGuard / DexGuard / Allatori / 字符串加密

**推断规则：**

```java
// 规则 1: 调用目标推断
// 方法 X 调用了 Cipher.doFinal() → X 可能是 encrypt/decrypt
// 方法 X 调用了 SharedPreferences.edit() → X 可能是 savePreferences

// 规则 2: 被调用者推断
// 方法 X 被 onClick() 调用 → X 是用户操作处理
// 方法 X 被 onCreate() 调用 → X 是初始化方法

// 规则 3: 字段访问推断
// 方法 X 读取 StringConst "password" → X 可能是认证相关
// 方法 X 读取 StringConst "https://api." → X 可能是网络请求
```

**API 设计：**

```
# 混淆分析报告
GET /api/v1/graph/deobfuscation?projectId={id}
# → { obfuscationType, obfuscatedClasses, obfuscatedMethods, inferredNames, suggestions }

# 单节点推断
GET /api/v1/graph/deobfuscation/infer?id={nodeId}&projectId={id}
# → { node, inferredName, confidence, reasoning, similarNodes }
```

- [ ] **Step 1: 创建 ObfuscationAnalyzer — 混淆检测和上下文推断**

```java
// graph-store/src/main/java/com/codegraph/store/ObfuscationAnalyzer.java
package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class ObfuscationAnalyzer {

    // ProGuard 混淆名称模式（单字母或短标识符）
    private static final Pattern PROGUARD_PATTERN = Pattern.compile("^[a-z]$|^[a-z][a-z0-9]$");
    // DexGuard 混淆名称模式（更长但无意义）
    private static final Pattern DEXGUARD_PATTERN = Pattern.compile("^[a-z]{3,5}\\.[a-z]{2,4}\\.[a-z]$");

    // 语义推断规则：调用目标 → 推断名称
    private static final Map<String, String> CALL_TARGET_INFERENCE = Map.ofEntries(
        Map.entry("Cipher", "crypto"),
        Map.entry("doFinal", "encryptOrDecrypt"),
        Map.entry("SecretKeySpec", "keyInit"),
        Map.entry("MessageDigest", "hash"),
        Map.entry("SharedPreferences", "prefs"),
        Map.entry("SQLiteDatabase", "database"),
        Map.entry("HttpURLConnection", "network"),
        Map.entry("OkHttpClient", "network"),
        Map.entry("openConnection", "connect"),
        Map.entry("getInputStream", "fetchData"),
        Map.entry("FileOutputStream", "writeFile"),
        Map.entry("FileInputStream", "readFile"),
        Map.entry("Runtime.exec", "execCommand"),
        Map.entry("ProcessBuilder", "execCommand"),
        Map.entry("startActivity", "navigateTo"),
        Map.entry("Toast.show", "showMessage"),
        Map.entry("Log.d", "logDebug"),
        Map.entry("Log.e", "logError"),
        Map.entry("Intent.putExtras", "passData"),
        Map.entry("setText", "updateUI"),
        Map.entry("findViewById", "findView")
    );

    public record DeobfuscationResult(
        String obfuscationType,
        int obfuscatedClassCount,
        int obfuscatedMethodCount,
        List<InferredName> inferredNames,
        double confidence
    ) {}

    public record InferredName(
        String nodeId,
        String originalName,
        String inferredName,
        double confidence,
        String reasoning
    ) {}

    /**
     * 检测节点名称是否被混淆
     */
    public boolean isObfuscated(String name) {
        if (name == null) return false;
        // 提取类名/方法名部分
        String simpleName = name.contains("/")
            ? name.substring(name.lastIndexOf("/") + 1).replace(";", "")
            : name;
        return PROGUARD_PATTERN.matcher(simpleName).matches()
            || DEXGUARD_PATTERN.matcher(simpleName).matches();
    }

    /**
     * 检测混淆类型
     */
    public String detectObfuscationType(List<String> nodeNames) {
        long proguardCount = nodeNames.stream()
            .filter(n -> PROGUARD_PATTERN.matcher(extractSimpleName(n)).matches())
            .count();
        long dexguardCount = nodeNames.stream()
            .filter(n -> DEXGUARD_PATTERN.matcher(extractSimpleName(n)).matches())
            .count();

        double ratio = (double) (proguardCount + dexguardCount) / nodeNames.size();
        if (ratio < 0.05) return "none";
        if (dexguardCount > proguardCount) return "dexguard";
        return "proguard";
    }

    /**
     * 基于调用目标推断方法用途
     */
    public InferredName inferFromCallTargets(String nodeId, String nodeName,
                                              List<String> callTargets) {
        for (String target : callTargets) {
            for (Map.Entry<String, String> rule : CALL_TARGET_INFERENCE.entrySet()) {
                if (target.contains(rule.getKey())) {
                    String inferred = rule.getValue() + capitalize(extractSimpleName(nodeName));
                    return new InferredName(nodeId, nodeName, inferred, 0.8,
                        "calls " + rule.getKey() + " → likely " + rule.getValue());
                }
            }
        }
        return new InferredName(nodeId, nodeName, "unknown_" + extractSimpleName(nodeName), 0.1,
            "no matching inference rules");
    }

    private String extractSimpleName(String name) {
        if (name == null) return "";
        String simple = name.contains("/") ? name.substring(name.lastIndexOf("/") + 1) : name;
        return simple.replace(";", "").replace("(", "").replace(")", "");
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
```

- [ ] **Step 2: 新增 API 端点和 MCP 工具**

```java
// GraphController.java
@Operation(summary = "Analyze obfuscation and suggest deobfuscation")
@GetMapping("/deobfuscation")
public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeObfuscation(
    @RequestParam String projectId
) {
    Map<String, Object> result = graphRepository.analyzeObfuscation(projectId);
    return ResponseEntity.ok(ApiResponse.success("Deobfuscation analysis completed", result));
}

@Operation(summary = "Infer purpose of a single obfuscated node")
@GetMapping("/deobfuscation/infer")
public ResponseEntity<ApiResponse<Map<String, Object>>> inferNodePurpose(
    @RequestParam String id,
    @RequestParam(required = false) String projectId
) {
    Map<String, Object> result = graphRepository.inferNodePurpose(id, projectId);
    return ResponseEntity.ok(ApiResponse.success("Node purpose inferred", result));
}
```

```typescript
// MCP tool
{
  name: "analyze_obfuscation",
  description: "Detect obfuscation techniques (ProGuard/DexGuard), infer purpose of obfuscated code, suggest human-readable names based on usage context",
  inputSchema: {
    type: "object",
    properties: {
      projectId: { type: "string" },
      nodeId: { type: "string", description: "Optional specific node to analyze" }
    },
    required: ["projectId"]
  }
}
```

- [ ] **Step 3: 验证混淆分析**
Run: `mvn test -pl web-server -B`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/ObfuscationAnalyzer.java web-server/ mcp-server/ && git commit -m "feat(analysis): add obfuscation intelligence and deobfuscation assistance"`

---

### Task 6: 死代码与隐藏入口点检测

**Depends on:** None
**Priority:** P2 — 帮助发现隐藏功能、后门、动态加载的代码
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/DeadCodeAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**设计思路：**

从所有已知入口点（Activity/Service/Receiver/Provider 的生命周期方法）出发做反向 BFS，标记所有可达节点。未被标记的即为"死代码"。重点关注：
1. **不可达方法** — 没有任何调用路径从入口点到达
2. **反射目标** — 通过 Class.forName() 动态加载的类（看似死代码但运行时会被激活）
3. **动态加载目标** — DexClassLoader 加载的 DEX 文件中的方法
4. **JNI 注册方法** — 通过 RegisterNatives 注册的 native 方法

**API 设计：**

```
# 死代码检测报告
GET /api/v1/graph/deadcode?projectId={id}
# → { totalMethods, reachableMethods, deadMethods, reflectionTargets, dynamicLoadTargets, hiddenEntryPoints }

# 隐藏入口点检测
GET /api/v1/graph/deadcode/hidden?projectId={id}
# → { reflectionLoadedClasses, dynamicallyLoadedDex, jniRegisteredMethods, suspiciousDeadCode }
```

- [ ] **Step 1: 创建 DeadCodeAnalyzer — 可达性分析和隐藏入口检测**

```java
// graph-store/src/main/java/com/codegraph/store/DeadCodeAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class DeadCodeAnalyzer {

    public record DeadCodeReport(
        int totalMethodCount,
        int reachableMethodCount,
        int deadMethodCount,
        List<Map<String, Object>> deadMethods,
        List<Map<String, Object>> reflectionTargets,
        List<Map<String, Object>> dynamicLoadTargets,
        List<Map<String, Object>> suspiciousDeadCode,
        double deadCodeRatio
    ) {}

    // 反射调用模式 — 可能动态加载"死代码"
    private static final List<String> REFLECTION_PATTERNS = List.of(
        "forName", "getDeclaredMethod", "getDeclaredField",
        "getDeclaredConstructor", "newInstance", "setAccessible",
        "invoke", "getMethod", "getConstructor"
    );

    // 动态加载模式 — 运行时加载额外代码
    private static final List<String> DYNAMIC_LOAD_PATTERNS = List.of(
        "DexClassLoader", "PathClassLoader", "InMemoryDexClassLoader",
        "loadClass", "loadLibrary", "System.load", "Runtime.loadLibrary"
    );

    // 可疑死代码模式 — 可能是后门或调试功能
    private static final List<String> SUSPICIOUS_PATTERNS = List.of(
        "exec", "Runtime", "ProcessBuilder", "su",
        "root", "backdoor", "debug", "hidden",
        "secret", "admin", "superuser"
    );

    /**
     * 评估死代码的可疑程度
     */
    public String assessSuspicion(Map<String, Object> deadMethod) {
        String name = String.valueOf(deadMethod.get("name"));
        long suspiciousHitCount = SUSPICIOUS_PATTERNS.stream()
            .filter(name::contains)
            .count();

        if (suspiciousHitCount >= 2) return "high";
        if (suspiciousHitCount == 1) return "medium";
        return "low";
    }
}
```

- [ ] **Step 2: 在 GraphRepository 新增死代码查询**

```java
// GraphRepository.java

public Map<String, Object> detectDeadCode(String projectId) {
    // 1. 获取所有入口点可达的方法集
    String reachableQuery = """
        MATCH (entry:BaseNode)-[r*1..20]->(method:BaseNode {type: 'SmaliMethod'})
        WHERE entry.type IN ['AndroidManifestNode']
        AND type(r) IN ['INVOKE_VIRTUAL', 'INVOKE_STATIC', 'INVOKE_DIRECT',
                         'INVOKE_INTERFACE', 'CONTAINS']
        AND method.projectId = $projectId
        RETURN DISTINCT method.id AS id, method.name AS name
        """;

    // 2. 获取全部方法
    String allMethodsQuery = """
        MATCH (m:BaseNode {type: 'SmaliMethod'})
        WHERE m.projectId = $projectId
        RETURN m.id AS id, m.name AS name, m.filePath AS filePath
        """;

    // 3. 反射目标检测
    String reflectionQuery = """
        MATCH (caller:BaseNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC]->(reflect:BaseNode)
        WHERE reflect.name IN ['forName', 'loadClass', 'getDeclaredMethod']
        AND caller.projectId = $projectId
        OPTIONAL MATCH (caller)-[:REFERENCE]->(target:BaseNode {type: 'StringConst'})
        RETURN caller.id AS callerId, caller.name AS callerName,
               target.id AS targetId, target.name AS targetClass
        """;

    Map<String, Object> params = Map.of("projectId", projectId);
    Map<String, Object> result = new HashMap<>();
    result.put("reachableMethods", executeQuery(reachableQuery, params));
    result.put("allMethods", executeQuery(allMethodsQuery, params));
    result.put("reflectionTargets", executeQuery(reflectionQuery, params));
    return result;
}
```

- [ ] **Step 3: 新增 API 端点和 MCP 工具**

```java
// GraphController.java
@Operation(summary = "Detect dead code and hidden entry points")
@GetMapping("/deadcode")
public ResponseEntity<ApiResponse<Map<String, Object>>> detectDeadCode(
    @RequestParam String projectId
) {
    Map<String, Object> result = graphRepository.detectDeadCode(projectId);
    return ResponseEntity.ok(ApiResponse.success("Dead code analysis completed", result));
}
```

```typescript
// MCP tool
{
  name: "analyze_dead_code",
  description: "Detect unreachable code, reflection targets, dynamically loaded classes, and suspicious hidden functionality in Android apps",
  inputSchema: {
    type: "object",
    properties: {
      projectId: { type: "string" }
    },
    required: ["projectId"]
  }
}
```

- [ ] **Step 4: 验证死代码分析**
Run: `mvn test -pl web-server -B`
Expected:
  - Exit code: 0

- [ ] **Step 5: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/DeadCodeAnalyzer.java web-server/ mcp-server/ && git commit -m "feat(analysis): add dead code and hidden entry point detection"`

---

## 执行策略

### 并行分组

```
Phase 1（基础能力）: Task 1 + Task 2 并行
├── Task 1: 污点分析引擎     [P0]
└── Task 2: 类继承分析       [P0]

Phase 2（进阶能力）: Task 3 + Task 4 并行（Task 1 完成后）
├── Task 3: ICC 组件间通信   [P1]
└── Task 4: 功能链路模板     [P1]

Phase 3（辅助能力）: Task 5 + Task 6 并行（Task 2 完成后）
├── Task 5: 混淆智能         [P2]
└── Task 6: 死代码检测       [P2]
```

### 新增能力总览

| 能力 | API 端点 | MCP 工具 | 分析引擎 |
|------|---------|---------|---------|
| 污点分析 | `GET /taint` | analyze_taint | TaintAnalyzer |
| 类继承分析 | `GET /hierarchy`, `/overrides`, `/dispatch` | analyze_hierarchy | HierarchyAnalyzer |
| ICC 分析 | `GET /icc` | analyze_icc | IccAnalyzer |
| 功能链路 | `GET /chains/{template}` | analyze_feature_chain | FeatureChainAnalyzer |
| 混淆智能 | `GET /deobfuscation` | analyze_obfuscation | ObfuscationAnalyzer |
| 死代码检测 | `GET /deadcode` | analyze_dead_code | DeadCodeAnalyzer |

### API 端点从 24 → 30

### MCP 工具从 16 → 22

### 对逆向工程师的价值

```
之前：需要手动追踪调用链 + 人工判断安全风险
之后：
  - "哪些用户输入最终执行了系统命令？" → analyze_taint 自动追踪
  - "这个接口有哪些具体实现？" → analyze_hierarchy 自动解析
  - "Activity 之间怎么跳转的？" → analyze_icc 自动映射
  - "从登录到发请求的完整链路？" → analyze_feature_chain 模板匹配
  - "这个 a.b.c 是干什么的？" → analyze_obfuscation 上下文推断
  - "有没有隐藏的后门？" → analyze_dead_code 自动检测
```
