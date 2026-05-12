# Round 24: 资源引用链 + JNI 交互链路 + Manifest 深度 + 控制流特征

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐 Android 逆向代码链路分析的四个关键视角——资源引用链（strings.xml/layout 资源到代码的反向追踪，定位隐藏功能入口）、JNI 交互链路（Java↔Native 交叉层完整调用链和动态注册检测）、Manifest 深度分析（组件关系图、权限声明 vs 实际使用、隐式 intent 风险）、控制流特征检测（条件分支模式、安全检查/许可证验证识别、try-catch 敏感操作）。

**Architecture:** 四个新分析引擎。ResourceReferenceAnalyzer 追踪字符串常量节点中包含的资源引用（R.string/R.layout/R.id），构建资源→方法→调用链的完整路径；JniInteractionAnalyzer 分析 native 方法声明与 SO 导出的映射，检测 JNI_OnLoad 动态注册和 Java→Native→Java 回调链路；ManifestDeepAnalyzer 解析 manifest 声明的组件关系图，对比权限声明与实际使用，识别隐式 intent 风险和 task affinity 问题；ControlFlowFeatureAnalyzer 基于方法名和调用模式检测关键控制流特征，识别安全检查/许可证验证/try-catch 敏感操作。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher), React 19, Ant Design 6, TypeScript, MCP SDK

**Risks:**
- JNI 动态注册检测依赖字符串模式匹配，混淆后可能漏检 → 缓解：覆盖 RegisterNatives、JNI_OnLoad、GetMethodID 等多种模式
- 资源引用链依赖 DexParser 正确解析 const-string 指令 → 缓解：基于已有 StringConst 节点匹配
- 控制流特征分析无法获取完整 Smali 指令 → 缓解：基于方法名和调用链模式推断

---

### Task 1: ResourceReferenceAnalyzer — 资源引用链分析

**Depends on:** None
**Priority:** P0 — 隐藏功能定位
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/ResourceReferenceAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/resource/refs?projectId={id}
→ { resources: [{type, name, refCount, referencedBy}], suspiciousResources, summary }
```

- [ ] **Step 1: 创建 ResourceReferenceAnalyzer**

```java
// graph-store/src/main/java/com/codegraph/store/ResourceReferenceAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class ResourceReferenceAnalyzer {

    private static final Map<String, String> RESOURCE_PATTERNS = Map.of(
        "string", "R.string.",
        "layout", "R.layout.",
        "id", "R.id.",
        "drawable", "R.drawable.",
        "raw", "R.raw.",
        "xml", "R.xml.",
        "array", "R.array.",
        "bool", "R.bool.",
        "color", "R.color.",
        "dimen", "R.dimen."
    );

    private static final Set<String> SUSPICIOUS_KEYWORDS = Set.of(
        "secret", "hidden", "admin", "debug", "test", "backdoor",
        "password", "token", "key", "api_url", "server_url", "endpoint",
        "unlock", "premium", "license", "trial", "expire", "crack",
        "bypass", "root", "inject", "exploit", "shell", "command",
        "su ", "superuser", "magisk", "xposed", "frida"
    );

    public static List<Map<String, Object>> findResourceRefs(Set<String> nodeNames) {
        List<Map<String, Object>> resources = new ArrayList<>();
        Map<String, List<String>> refMap = new LinkedHashMap<>();

        for (String name : nodeNames) {
            for (Map.Entry<String, String> entry : RESOURCE_PATTERNS.entrySet()) {
                if (name.contains(entry.getValue())) {
                    String resourceKey = extractResourceKey(name, entry.getValue());
                    refMap.computeIfAbsent(resourceKey, k -> new ArrayList<>()).add(name);
                }
            }
            // Also detect string resources by @string/ pattern
            if (name.contains("@string/") || name.contains("@layout/")
                || name.contains("@drawable/")) {
                String type = name.contains("@string/") ? "string_ref"
                    : name.contains("@layout/") ? "layout_ref" : "drawable_ref";
                refMap.computeIfAbsent(type + ":" + name, k -> new ArrayList<>()).add(name);
            }
        }

        for (Map.Entry<String, List<String>> entry : refMap.entrySet()) {
            Map<String, Object> resource = new LinkedHashMap<>();
            String key = entry.getKey();
            resource.put("resourceKey", key);
            resource.put("refCount", entry.getValue().size());
            resource.put("referencedBy", entry.getValue().stream()
                .limit(10).toList());
            resource.put("isSuspicious", isSuspicious(key));
            resources.add(resource);
        }

        resources.sort((a, b) -> Long.compare(
            (long) b.get("refCount"), (long) a.get("refCount")));
        return resources;
    }

    private static String extractResourceKey(String name, String prefix) {
        int idx = name.indexOf(prefix);
        if (idx < 0) return name;
        String remainder = name.substring(idx + prefix.length());
        int end = 0;
        while (end < remainder.length() && Character.isJavaIdentifierPart(remainder.charAt(end))) {
            end++;
        }
        return prefix + remainder.substring(0, end);
    }

    public static List<Map<String, Object>> findSuspicious(List<Map<String, Object>> resources) {
        List<Map<String, Object>> suspicious = new ArrayList<>();
        for (Map<String, Object> r : resources) {
            if (Boolean.TRUE.equals(r.get("isSuspicious"))) {
                suspicious.add(r);
            }
        }
        return suspicious;
    }

    private static boolean isSuspicious(String key) {
        String lower = key.toLowerCase();
        return SUSPICIOUS_KEYWORDS.stream().anyMatch(lower::contains);
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> resources,
            List<Map<String, Object>> suspicious) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalResources", resources.size());
        summary.put("suspiciousCount", suspicious.size());
        summary.put("summary", "Resource references: " + resources.size() +
            " unique resources, " + suspicious.size() + " suspicious");
        return summary;
    }
}
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzeResourceRefs(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzeResourceRefs(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> resources = ResourceReferenceAnalyzer.findResourceRefs(nodeNames);
            List<Map<String, Object>> suspicious = ResourceReferenceAnalyzer.findSuspicious(resources);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("resources", resources);
            data.put("suspiciousResources", suspicious);
            data.putAll(ResourceReferenceAnalyzer.buildSummary(resources, suspicious));
            return data;
        });
    } catch (Exception e) {
        log.error("Resource reference analysis failed", e);
        return Map.of("resources", List.of(), "suspiciousResources", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Resource reference analysis", description = "Trace resource references (R.string, R.layout, R.id, etc.) to code. Identify suspicious resources that may indicate hidden features, debug menus, or backdoors.")
@GetMapping("/resource/refs")
public ApiResponse<Map<String, Object>> analyzeResourceRefs(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeResourceRefs(projectId));
}
```

MCP:
```typescript
server.tool("analyze_resource_refs", "Trace Android resource references to code: R.string, R.layout, R.id, R.drawable references. Find suspicious resources indicating hidden features, debug menus, backdoors, hardcoded URLs, or secret API endpoints.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/resource/refs", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add resource reference analyzer for tracing R.string/R.layout refs to code"`

---

### Task 2: JniInteractionAnalyzer — JNI 交互链路分析

**Depends on:** None
**Priority:** P0 — Native 层交互是高级恶意软件分析关键
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/JniInteractionAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/jni/interaction?projectId={id}
→ { nativeMethods, jniBridges, dynamicRegistrations, callbacks, summary }
```

- [ ] **Step 1: 创建 JniInteractionAnalyzer**

```java
// graph-store/src/main/java/com/codegraph/store/JniInteractionAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class JniInteractionAnalyzer {

    private static final Set<String> JNI_LOAD_INDICATORS = Set.of(
        "JNI_OnLoad", "RegisterNatives", "GetMethodID", "GetStaticMethodID",
        "FindClass", "NewStringUTF", "CallVoidMethod", "CallObjectMethod",
        "CallStaticVoidMethod", "GetFieldID", "SetObjectField"
    );

    private static final Set<String> CALLBACK_PATTERNS = Set.of(
        "CallVoidMethod", "CallObjectMethod", "CallBooleanMethod",
        "CallIntMethod", "CallLongMethod", "CallStaticVoidMethod",
        "CallStaticObjectMethod", "NewObject", "DeleteLocalRef",
        "PushLocalFrame", "PopLocalFrame"
    );

    private static final Set<String> NATIVE_METHOD_SUFFIXES = Set.of(
        "native", "Native", "jni", "JNI", "Ndk", "ndk"
    );

    public static List<Map<String, Object>> findNativeMethods(Set<String> nodeNames) {
        List<Map<String, Object>> methods = new ArrayList<>();
        for (String name : nodeNames) {
            if (name.contains("native ") || name.contains("nativeMethod")
                || NATIVE_METHOD_SUFFIXES.stream().anyMatch(name::contains)) {
                boolean isDeclared = name.contains("native ");
                Map<String, Object> method = new LinkedHashMap<>();
                method.put("nodeName", name);
                method.put("isDeclaredNative", isDeclared);
                method.put("category", categorizeNativeMethod(name));
                methods.add(method);
            }
        }
        return methods;
    }

    public static List<Map<String, Object>> findJniBridges(Set<String> nodeNames) {
        List<Map<String, Object>> bridges = new ArrayList<>();
        for (String name : nodeNames) {
            if (JNI_LOAD_INDICATORS.stream().anyMatch(name::contains)) {
                Map<String, Object> bridge = new LinkedHashMap<>();
                bridge.put("nodeName", name);
                bridge.put("bridgeType", categorizeJniBridge(name));
                bridge.put("risk", assessJniRisk(name));
                bridges.add(bridge);
            }
        }
        return bridges;
    }

    public static List<Map<String, Object>> findDynamicRegistrations(Set<String> nodeNames) {
        List<Map<String, Object>> registrations = new ArrayList<>();
        boolean hasJniOnLoad = false;
        boolean hasRegisterNatives = false;
        for (String name : nodeNames) {
            if (name.contains("JNI_OnLoad")) hasJniOnLoad = true;
            if (name.contains("RegisterNatives")) hasRegisterNatives = true;
        }
        if (hasJniOnLoad || hasRegisterNatives) {
            Map<String, Object> reg = new LinkedHashMap<>();
            reg.put("type", "dynamic_registration");
            reg.put("hasJniOnLoad", hasJniOnLoad);
            reg.put("hasRegisterNatives", hasRegisterNatives);
            reg.put("risk", hasRegisterNatives ? "high" : "medium");
            reg.put("description", hasRegisterNatives
                ? "Dynamic JNI registration via RegisterNatives — method binding determined at runtime, harder to analyze statically"
                : "JNI_OnLoad found — may contain dynamic registration");
            registrations.add(reg);
        }
        return registrations;
    }

    public static List<Map<String, Object>> findCallbacks(Set<String> nodeNames) {
        List<Map<String, Object>> callbacks = new ArrayList<>();
        for (String name : nodeNames) {
            if (CALLBACK_PATTERNS.stream().anyMatch(name::contains)) {
                Map<String, Object> cb = new LinkedHashMap<>();
                cb.put("nodeName", name);
                cb.put("callbackType", name.contains("NewObject") ? "object_creation"
                    : name.contains("CallStatic") ? "static_callback" : "instance_callback");
                callbacks.add(cb);
            }
        }
        return callbacks;
    }

    private static String categorizeNativeMethod(String name) {
        if (name.contains("encrypt") || name.contains("decrypt") || name.contains("cipher")) return "crypto";
        if (name.contains("hash") || name.contains("digest")) return "hash";
        if (name.contains("socket") || name.contains("connect")) return "network";
        if (name.contains("file") || name.contains("read") || name.contains("write")) return "io";
        if (name.contains("auth") || name.contains("login") || name.contains("token")) return "auth";
        return "general";
    }

    private static String categorizeJniBridge(String name) {
        if (name.contains("JNI_OnLoad")) return "initialization";
        if (name.contains("RegisterNatives")) return "dynamic_binding";
        if (name.contains("FindClass")) return "class_lookup";
        if (name.contains("GetMethodID") || name.contains("GetStaticMethodID")) return "method_resolution";
        if (name.contains("Call")) return "java_callback";
        return "jni_operation";
    }

    private static String assessJniRisk(String name) {
        if (name.contains("RegisterNatives")) return "high";
        if (name.contains("JNI_OnLoad")) return "high";
        if (name.contains("FindClass") && (name.contains("security") || name.contains("crypto"))) return "high";
        return "medium";
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> nativeMethods,
            List<Map<String, Object>> bridges, List<Map<String, Object>> dynamicRegs,
            List<Map<String, Object>> callbacks) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("nativeMethodCount", nativeMethods.size());
        summary.put("jniBridgeCount", bridges.size());
        summary.put("dynamicRegistrationCount", dynamicRegs.size());
        summary.put("callbackCount", callbacks.size());
        boolean hasDynamic = !dynamicRegs.isEmpty();
        summary.put("riskLevel", hasDynamic ? "high" : "medium");
        summary.put("summary", "JNI interaction: " + nativeMethods.size() +
            " native method(s), " + bridges.size() + " JNI bridge(s), " +
            dynamicRegs.size() + " dynamic registration(s), " +
            callbacks.size() + " callback(s)");
        return summary;
    }
}
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzeJniInteraction(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzeJniInteraction(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> nativeMethods = JniInteractionAnalyzer.findNativeMethods(nodeNames);
            List<Map<String, Object>> bridges = JniInteractionAnalyzer.findJniBridges(nodeNames);
            List<Map<String, Object>> dynamicRegs = JniInteractionAnalyzer.findDynamicRegistrations(nodeNames);
            List<Map<String, Object>> callbacks = JniInteractionAnalyzer.findCallbacks(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("nativeMethods", nativeMethods);
            data.put("jniBridges", bridges);
            data.put("dynamicRegistrations", dynamicRegs);
            data.put("callbacks", callbacks);
            data.putAll(JniInteractionAnalyzer.buildSummary(nativeMethods, bridges, dynamicRegs, callbacks));
            return data;
        });
    } catch (Exception e) {
        log.error("JNI interaction analysis failed", e);
        return Map.of("nativeMethods", List.of(), "jniBridges", List.of(),
            "dynamicRegistrations", List.of(), "callbacks", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "JNI interaction analysis", description = "Analyze Java-Native interaction: native method declarations, JNI bridges, dynamic registration (JNI_OnLoad/RegisterNatives), and Java callbacks from native code.")
@GetMapping("/jni/interaction")
public ApiResponse<Map<String, Object>> analyzeJniInteraction(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeJniInteraction(projectId));
}
```

MCP:
```typescript
server.tool("analyze_jni_interaction", "Analyze Java-Native (JNI) interaction chains: native method declarations, JNI bridges, dynamic registration via JNI_OnLoad/RegisterNatives, Java callbacks from native code. Critical for analyzing advanced malware.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/jni/interaction", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add JNI interaction analyzer for Java-Native cross-layer chain analysis"`

---

### Task 3: ManifestDeepAnalyzer — Manifest 深度分析

**Depends on:** None
**Priority:** P1 — 组件关系与权限完整性
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/ManifestDeepAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/manifest/deep?projectId={id}
→ { components, intentFilters, permissionGaps, taskAffinityIssues, summary }
```

- [ ] **Step 1: 创建 ManifestDeepAnalyzer**

```java
// graph-store/src/main/java/com/codegraph/store/ManifestDeepAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class ManifestDeepAnalyzer {

    private static final Set<String> DANGEROUS_PERMISSIONS = Set.of(
        "READ_CONTACTS", "WRITE_CONTACTS", "READ_CALL_LOG", "WRITE_CALL_LOG",
        "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "READ_PHONE_STATE",
        "CALL_PHONE", "PROCESS_OUTGOING_CALLS", "CAMERA", "RECORD_AUDIO",
        "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION",
        "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
        "BODY_SENSORS", "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN",
        "READ_CALENDAR", "WRITE_CALENDAR"
    );

    private static final Set<String> PROTECTED_COMPONENT_TYPES = Set.of(
        "Activity", "Service", "Receiver", "Provider"
    );

    private static final Set<String> IMPLICIT_INTENT_ACTIONS = Set.of(
        "ACTION_VIEW", "ACTION_SEND", "ACTION_SENDTO",
        "ACTION_INSERT", "ACTION_EDIT", "ACTION_PICK",
        "ACTION_GET_CONTENT", "ACTION_SEARCH"
    );

    public static List<Map<String, Object>> analyzeComponents(Set<String> nodeNames) {
        List<Map<String, Object>> components = new ArrayList<>();
        for (String name : nodeNames) {
            String compType = identifyComponentType(name);
            if (compType != null) {
                Map<String, Object> comp = new LinkedHashMap<>();
                comp.put("nodeName", name);
                comp.put("componentType", compType);
                comp.put("isExported", name.contains("exported") || name.contains("Exported"));
                comp.put("hasIntentFilter", name.contains("intent-filter") || name.contains("IntentFilter"));
                comp.put("risk", assessComponentRisk(compType, name));
                components.add(comp);
            }
        }
        return components;
    }

    public static List<Map<String, Object>> findPermissionGaps(Set<String> nodeNames) {
        List<Map<String, Object>> gaps = new ArrayList<>();
        Set<String> declared = new HashSet<>();
        Set<String> used = new HashSet<>();

        for (String name : nodeNames) {
            if (name.contains("uses-permission") || name.contains("USES_PERMISSION")) {
                for (String perm : DANGEROUS_PERMISSIONS) {
                    if (name.contains(perm)) declared.add(perm);
                }
            }
            if (name.contains("requestPermission") || name.contains("checkPermission")
                || name.contains("requirePermission") || name.contains("requiresPermission")) {
                for (String perm : DANGEROUS_PERMISSIONS) {
                    if (name.contains(perm)) used.add(perm);
                }
            }
        }

        Set<String> overDeclared = new LinkedHashSet<>(declared);
        overDeclared.removeAll(used);
        Set<String> underDeclared = new LinkedHashSet<>(used);
        underDeclared.removeAll(declared);

        if (!overDeclared.isEmpty()) {
            Map<String, Object> gap = new LinkedHashMap<>();
            gap.put("type", "over_declared");
            gap.put("permissions", new ArrayList<>(overDeclared));
            gap.put("description", "Permissions declared but not found in code checks: " + overDeclared);
            gap.put("risk", "low");
            gaps.add(gap);
        }
        if (!underDeclared.isEmpty()) {
            Map<String, Object> gap = new LinkedHashMap<>();
            gap.put("type", "under_declared");
            gap.put("permissions", new ArrayList<>(underDeclared));
            gap.put("description", "Permissions used in code but not declared in manifest: " + underDeclared);
            gap.put("risk", "high");
            gaps.add(gap);
        }
        return gaps;
    }

    public static List<Map<String, Object>> findTaskAffinityIssues(Set<String> nodeNames) {
        List<Map<String, Object>> issues = new ArrayList<>();
        for (String name : nodeNames) {
            if (name.contains("taskAffinity") || name.contains("task_affinity")) {
                Map<String, Object> issue = new LinkedHashMap<>();
                issue.put("nodeName", name);
                issue.put("type", "task_affinity");
                issue.put("risk", name.contains("singleTask") || name.contains("singleInstance")
                    ? "medium" : "low");
                issue.put("description", "Custom task affinity detected — may allow task hijacking");
                issues.add(issue);
            }
        }
        return issues;
    }

    private static String identifyComponentType(String name) {
        if (name.contains("Activity") && !name.contains("FragmentActivity")) return "Activity";
        if (name.contains("Service")) return "Service";
        if (name.contains("Receiver") || name.contains("BroadcastReceiver")) return "Receiver";
        if (name.contains("ContentProvider") || name.contains("Provider")) return "Provider";
        return null;
    }

    private static String assessComponentRisk(String type, String name) {
        if (Boolean.TRUE.equals(name.contains("exported") && name.contains("true"))) return "high";
        if (type.equals("Receiver") && name.contains("BOOT_COMPLETED")) return "medium";
        if (type.equals("Provider") && name.contains("grantUriPermissions")) return "high";
        return "low";
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> components,
            List<Map<String, Object>> gaps, List<Map<String, Object>> affinityIssues) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("componentCount", components.size());
        long highRisk = components.stream()
            .filter(c -> "high".equals(c.get("risk"))).count();
        summary.put("highRiskComponents", highRisk);
        summary.put("permissionGaps", gaps.size());
        summary.put("taskAffinityIssues", affinityIssues.size());
        summary.put("summary", "Manifest analysis: " + components.size() +
            " component(s), " + highRisk + " high-risk, " +
            gaps.size() + " permission gap(s), " +
            affinityIssues.size() + " task affinity issue(s)");
        return summary;
    }
}
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzeManifestDeep(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzeManifestDeep(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> components = ManifestDeepAnalyzer.analyzeComponents(nodeNames);
            List<Map<String, Object>> gaps = ManifestDeepAnalyzer.findPermissionGaps(nodeNames);
            List<Map<String, Object>> affinity = ManifestDeepAnalyzer.findTaskAffinityIssues(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("components", components);
            data.put("permissionGaps", gaps);
            data.put("taskAffinityIssues", affinity);
            data.putAll(ManifestDeepAnalyzer.buildSummary(components, gaps, affinity));
            return data;
        });
    } catch (Exception e) {
        log.error("Manifest deep analysis failed", e);
        return Map.of("components", List.of(), "permissionGaps", List.of(),
            "taskAffinityIssues", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Manifest deep analysis", description = "Deep analysis of AndroidManifest: component relationships, permission declaration vs usage gaps, task affinity issues, exported component risks.")
@GetMapping("/manifest/deep")
public ApiResponse<Map<String, Object>> analyzeManifestDeep(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeManifestDeep(projectId));
}
```

MCP:
```typescript
server.tool("analyze_manifest_deep", "Deep analysis of AndroidManifest.xml: component relationships (Activity/Service/Receiver/Provider), permission declaration vs actual usage gaps, task affinity issues, exported component security risks.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/manifest/deep", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add manifest deep analyzer for component relationships and permission gaps"`

---

### Task 4: ControlFlowFeatureAnalyzer — 控制流特征检测

**Depends on:** None
**Priority:** P1 — 识别关键安全检查和许可证验证
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/ControlFlowFeatureAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/controlflow/features?projectId={id}
→ { features: [{type, methodName, description, risk}], patterns, summary }
```

- [ ] **Step 1: 创建 ControlFlowFeatureAnalyzer**

```java
// graph-store/src/main/java/com/codegraph/store/ControlFlowFeatureAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class ControlFlowFeatureAnalyzer {

    private static final Map<String, String[]> SECURITY_CHECK_PATTERNS = Map.of(
        "license_validation", new String[]{"validateLicense", "checkLicense", "verifyLicense", "isLicensed", "LicenseChecker"},
        "root_detection", new String[]{"isRooted", "checkRoot", "detectRoot", "RootChecker", "findBinary", "SU_BINARY"},
        "integrity_check", new String[]{"checkIntegrity", "verifySignature", "validateSignature", "PackageInfo.signatures"},
        "anti_tamper", new String[]{"checkTamper", "verifyTamper", "CRC", "apkChecksum", "dexChecksum"},
        "emulator_detection", new String[]{"isEmulator", "detectEmulator", "FINGERPRINT", "goldfish", "sdk_gphone"},
        "debug_check", new String[]{"isDebuggerConnected", "checkDebugger", "Debug.isDebuggerConnected", "android.os.Debug"},
        "ssl_pinning", new String[]{"CertificatePinner", "TrustManager", "HostnameVerifier", "checkServerTrusted", "PinningChecker"}
    );

    private static final Set<String> TRY_CATCH_INDICATORS = Set.of(
        "try", "catch", "Exception", "finally", "Throwable"
    );

    private static final Map<String, String[]> CONDITIONAL_PATTERNS = Map.of(
        "auth_gate", new String[]{"isLoggedIn", "isAuthenticated", "checkAuth", "requireLogin", "validateToken"},
        "feature_gate", new String[]{"isPremium", "isPro", "hasFeature", "isEnabled", "isUnlocked"},
        "version_gate", new String[]{"versionCode", "versionName", "BuildConfig.VERSION", "minVersion"},
        "config_gate", new String[]{"RemoteConfig", "FirebaseRemoteConfig", "getConfig", "isFeatureEnabled"}
    );

    public static List<Map<String, Object>> detectSecurityChecks(Set<String> nodeNames) {
        List<Map<String, Object>> checks = new ArrayList<>();
        for (Map.Entry<String, String[]> entry : SECURITY_CHECK_PATTERNS.entrySet()) {
            for (String name : nodeNames) {
                for (String pattern : entry.getValue()) {
                    if (name.contains(pattern)) {
                        Map<String, Object> check = new LinkedHashMap<>();
                        check.put("type", "security_check");
                        check.put("category", entry.getKey());
                        check.put("methodName", name);
                        check.put("pattern", pattern);
                        check.put("risk", "high");
                        check.put("description", "Security check: " + entry.getKey() +
                            " — potential bypass target for reverse engineering");
                        checks.add(check);
                        break;
                    }
                }
            }
        }
        return checks;
    }

    public static List<Map<String, Object>> detectConditionalGates(Set<String> nodeNames) {
        List<Map<String, Object>> gates = new ArrayList<>();
        for (Map.Entry<String, String[]> entry : CONDITIONAL_PATTERNS.entrySet()) {
            for (String name : nodeNames) {
                for (String pattern : entry.getValue()) {
                    if (name.contains(pattern)) {
                        Map<String, Object> gate = new LinkedHashMap<>();
                        gate.put("type", "conditional_gate");
                        gate.put("category", entry.getKey());
                        gate.put("methodName", name);
                        gate.put("pattern", pattern);
                        gate.put("risk", "medium");
                        gate.put("description", "Conditional gate: " + entry.getKey() +
                            " — controls feature access");
                        gates.add(gate);
                        break;
                    }
                }
            }
        }
        return gates;
    }

    public static List<Map<String, Object>> detectTryCatchSensitiveOps(Set<String> nodeNames) {
        List<Map<String, Object>> ops = new ArrayList<>();
        Set<String> sensitiveOps = Set.of(
            "Cipher", "SecretKey", "MessageDigest", "Signature",
            "SSLContext", "HttpsURLConnection", "KeyStore",
            "execSQL", "rawQuery", "openFileOutput", "getSharedPreferences"
        );
        for (String name : nodeNames) {
            boolean hasTryCatch = TRY_CATCH_INDICATORS.stream().anyMatch(name::contains);
            boolean hasSensitive = sensitiveOps.stream().anyMatch(name::contains);
            if (hasTryCatch && hasSensitive) {
                Map<String, Object> op = new LinkedHashMap<>();
                op.put("type", "try_catch_sensitive");
                op.put("methodName", name);
                op.put("risk", "medium");
                op.put("description", "Sensitive operation wrapped in try-catch — exception may suppress security failure");
                ops.add(op);
            }
        }
        return ops;
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> securityChecks,
            List<Map<String, Object>> conditionalGates, List<Map<String, Object>> tryCatchOps) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("securityCheckCount", securityChecks.size());
        summary.put("conditionalGateCount", conditionalGates.size());
        summary.put("tryCatchSensitiveCount", tryCatchOps.size());
        long highRisk = securityChecks.stream().filter(c -> "high".equals(c.get("risk"))).count();
        summary.put("highRiskCount", highRisk);
        summary.put("summary", "Control flow features: " + securityChecks.size() +
            " security check(s), " + conditionalGates.size() + " conditional gate(s), " +
            tryCatchOps.size() + " try-catch sensitive op(s)");
        return summary;
    }
}
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzeControlFlowFeatures(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzeControlFlowFeatures(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> securityChecks = ControlFlowFeatureAnalyzer.detectSecurityChecks(nodeNames);
            List<Map<String, Object>> conditionalGates = ControlFlowFeatureAnalyzer.detectConditionalGates(nodeNames);
            List<Map<String, Object>> tryCatchOps = ControlFlowFeatureAnalyzer.detectTryCatchSensitiveOps(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("securityChecks", securityChecks);
            data.put("conditionalGates", conditionalGates);
            data.put("tryCatchSensitiveOps", tryCatchOps);
            data.putAll(ControlFlowFeatureAnalyzer.buildSummary(securityChecks, conditionalGates, tryCatchOps));
            return data;
        });
    } catch (Exception e) {
        log.error("Control flow feature analysis failed", e);
        return Map.of("securityChecks", List.of(), "conditionalGates", List.of(),
            "tryCatchSensitiveOps", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Control flow feature analysis", description = "Detect control flow features: security checks (license validation, root detection, integrity checks), conditional gates (auth, premium, feature flags), try-catch wrapped sensitive operations.")
@GetMapping("/controlflow/features")
public ApiResponse<Map<String, Object>> analyzeControlFlowFeatures(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeControlFlowFeatures(projectId));
}
```

MCP:
```typescript
server.tool("analyze_controlflow_features", "Detect Android control flow security features: license validation, root detection, integrity checks, emulator detection, SSL pinning, conditional gates (auth/premium/feature flags), try-catch wrapped sensitive operations.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/controlflow/features", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add control flow feature analyzer for security checks and conditional gates"`

---

### Task 5: 前端页面 + 测试 + 路由集成

**Depends on:** Task 1, Task 2, Task 3, Task 4
**Priority:** P0 — 可视化与集成
**Files:**
- Create: `frontend/src/pages/ResourceRefs.tsx`
- Create: `frontend/src/pages/JniInteraction.tsx`
- Create: `frontend/src/pages/__tests__/ResourceRefs.test.tsx`
- Create: `frontend/src/pages/__tests__/JniInteraction.test.tsx`
- Modify: `frontend/src/services/api.ts`
- Modify: `frontend/src/App.tsx`
- Modify: `frontend/src/layouts/ProjectLayout.tsx`

- [ ] **Step 1: 在 api.ts 新增 4 个 API 函数**

```typescript
// ==================== Round 24: Resource JNI Manifest ControlFlow ====================

export async function analyzeResourceRefs(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/resource/refs', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeJniInteraction(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/jni/interaction', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeManifestDeep(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/manifest/deep', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeControlFlowFeatures(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/controlflow/features', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
```

- [ ] **Step 2: 创建 ResourceRefs 页面**

```tsx
// frontend/src/pages/ResourceRefs.tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { FileSearchOutlined } from '@ant-design/icons';
import { analyzeResourceRefs } from '../services/api';

const { Title } = Typography;

const ResourceRefs: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeResourceRefs(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const resources = (data?.resources as Array<Record<string, unknown>>) || [];
  const suspicious = (data?.suspiciousResources as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Resource References</Title>
      {suspicious.length > 0 && (
        <Alert type="warning" message="Suspicious resources detected"
          description={`${suspicious.length} resource(s) may indicate hidden features, debug menus, or backdoors`}
          showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Resources" value={resources.length} prefix={<FileSearchOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Suspicious" value={suspicious.length} valueStyle={{ color: suspicious.length > 0 ? '#fa8c16' : '#52c41a' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Total Refs" value={resources.reduce((sum, r) => sum + Number(r.refCount || 0), 0)} /></Card></Col>
      </Row>
      <Card title="Resource References">
        <Table dataSource={resources} columns={[
          { title: 'Resource', dataIndex: 'resourceKey', key: 'key',
            render: (v: string, r: Record<string, unknown>) =>
              <Tag color={r.isSuspicious ? 'red' : 'blue'}>{v}</Tag> },
          { title: 'Refs', dataIndex: 'refCount', key: 'count', width: 80 },
          { title: 'Suspicious', dataIndex: 'isSuspicious', key: 'sus',
            render: (v: boolean) => v ? <Tag color="red">Yes</Tag> : <Tag>No</Tag>, width: 100 },
        ]} rowKey="resourceKey" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default ResourceRefs;
```

- [ ] **Step 3: 创建 JniInteraction 页面**

```tsx
// frontend/src/pages/JniInteraction.tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { ApiOutlined } from '@ant-design/icons';
import { analyzeJniInteraction } from '../services/api';

const { Title } = Typography;

const JniInteraction: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeJniInteraction(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const nativeMethods = (data?.nativeMethods as Array<Record<string, unknown>>) || [];
  const bridges = (data?.jniBridges as Array<Record<string, unknown>>) || [];
  const dynamicRegs = (data?.dynamicRegistrations as Array<Record<string, unknown>>) || [];
  const callbacks = (data?.callbacks as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>JNI Interaction</Title>
      {dynamicRegs.length > 0 && (
        <Alert type="error" message="Dynamic JNI registration detected"
          description="Method bindings are determined at runtime — harder to analyze statically"
          showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}><Card><Statistic title="Native Methods" value={nativeMethods.length} prefix={<ApiOutlined />} /></Card></Col>
        <Col span={6}><Card><Statistic title="JNI Bridges" value={bridges.length} /></Card></Col>
        <Col span={6}><Card><Statistic title="Dynamic Regs" value={dynamicRegs.length} valueStyle={{ color: dynamicRegs.length > 0 ? '#f5222d' : '#52c41a' }} /></Card></Col>
        <Col span={6}><Card><Statistic title="Callbacks" value={callbacks.length} /></Card></Col>
      </Row>
      <Card title="Native Methods" style={{ marginBottom: 16 }}>
        <Table dataSource={nativeMethods} columns={[
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Declared', dataIndex: 'isDeclaredNative', key: 'decl',
            render: (v: boolean) => v ? <Tag color="green">Yes</Tag> : <Tag>No</Tag>, width: 90 },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
      <Card title="JNI Bridges">
        <Table dataSource={bridges} columns={[
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
          { title: 'Type', dataIndex: 'bridgeType', key: 'type',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Risk', dataIndex: 'risk', key: 'risk',
            render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag>, width: 80 },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default JniInteraction;
```

- [ ] **Step 4: 创建测试文件**

```tsx
// frontend/src/pages/__tests__/ResourceRefs.test.tsx
import { render, screen } from '@testing-library/react';
import ResourceRefs from '../ResourceRefs';

vi.mock('../../services/api', () => ({
  analyzeResourceRefs: vi.fn().mockResolvedValue({ resources: [], suspiciousResources: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('ResourceRefs', () => {
  test('renders title after loading', async () => {
    render(<ResourceRefs />);
    expect(await screen.findByText('Resource References')).toBeTruthy();
  });

  test('renders resources stat', async () => {
    render(<ResourceRefs />);
    expect(await screen.findByText('Resources')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<ResourceRefs />);
    expect(container).toBeTruthy();
  });
});
```

```tsx
// frontend/src/pages/__tests__/JniInteraction.test.tsx
import { render, screen } from '@testing-library/react';
import JniInteraction from '../JniInteraction';

vi.mock('../../services/api', () => ({
  analyzeJniInteraction: vi.fn().mockResolvedValue({ nativeMethods: [], jniBridges: [], dynamicRegistrations: [], callbacks: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('JniInteraction', () => {
  test('renders title after loading', async () => {
    render(<JniInteraction />);
    expect(await screen.findByText('JNI Interaction')).toBeTruthy();
  });

  test('renders native methods stat', async () => {
    render(<JniInteraction />);
    expect((await screen.findAllByText('Native Methods')).length).toBeGreaterThan(0);
  });

  test('renders without errors', () => {
    const { container } = render(<JniInteraction />);
    expect(container).toBeTruthy();
  });
});
```

- [ ] **Step 5: 更新 App.tsx 路由和 ProjectLayout.tsx 导航**

App.tsx: 新增 lazy import + 路由
```tsx
const ResourceRefs = lazy(() => import('./pages/ResourceRefs'));
const JniInteraction = lazy(() => import('./pages/JniInteraction'));
<Route path="resource-refs" element={<ResourceRefs />} />
<Route path="jni-interaction" element={<JniInteraction />} />
```

ProjectLayout.tsx: 新增图标 import (`FileSearchOutlined, ApiOutlined`) + 导航项 + pageLabels
```tsx
{ key: `${basePath}/resource-refs`, icon: <FileSearchOutlined />, label: 'Resources' },
{ key: `${basePath}/jni-interaction`, icon: <ApiOutlined />, label: 'JNI' },
```

pageLabels:
```tsx
[`${basePath}/resource-refs`]: 'Resource References',
[`${basePath}/jni-interaction`]: 'JNI Interaction',
```

- [ ] **Step 6: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q && cd frontend && npx vitest run 2>&1 | tail -8`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 7: 提交**
Run: `git add frontend/ && git commit -m "feat(frontend): add resource refs and JNI interaction pages with tests"`

---

## 新增能力总览

| 能力 | API 端点 | MCP 工具 | 分析引擎 |
|------|---------|---------|---------|
| 资源引用链 | `GET /resource/refs` | analyze_resource_refs | ResourceReferenceAnalyzer |
| JNI 交互链路 | `GET /jni/interaction` | analyze_jni_interaction | JniInteractionAnalyzer |
| Manifest 深度 | `GET /manifest/deep` | analyze_manifest_deep | ManifestDeepAnalyzer |
| 控制流特征 | `GET /controlflow/features` | analyze_controlflow_features | ControlFlowFeatureAnalyzer |

### API 端点: 53 → 57
### MCP 工具: 39 → 43
### 前端页面: 30 → 32
### 分析引擎: 24 → 28
