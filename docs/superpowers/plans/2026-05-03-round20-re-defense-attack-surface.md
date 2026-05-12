# Round 20: Android RE 深度防御分析与攻击面评估

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐逆向工程三个关键视角——反逆向防御检测、导出组件攻击面、字符串智能分析——使 Agent 能在分析 APK 时完整评估 RE 难度、暴露面和关键信息线索。

**Architecture:** 每项新分析遵循现有三层架构（Analyzer → GraphRepository → GraphController → MCP Tool）。AntiREAnalyzer 检测 6 类反逆向技术并提供绕过建议；ComponentExportAnalyzer 分析导出组件的攻击面风险；StringIntelligenceAnalyzer 自动分类字符串并关联代码上下文。前端新增 3 个项目级页面。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher), React 19, Ant Design 6, TypeScript, MCP SDK

**Risks:**
- AntiREAnalyzer 与 SecurityAnalyzer 的 anti_debug/root_detection 有重叠 → 缓解：AntiREAnalyzer 聚焦于 RE 策略评估（绕过建议）而非模式告警
- ComponentExportAnalyzer 需要查询 AndroidManifest 相关节点 → 缓解：使用现有 Manifest 节点类型
- StringIntelligenceAnalyzer 处理大量字符串可能性能差 → 缓解：使用 limit 参数控制返回量

---

### Task 1: AntiREAnalyzer — 反逆向防御检测与绕过策略

**Depends on:** None
**Priority:** P0 — RE 工程师最关心的第一步
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/AntiREAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:76-77`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:1932+`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:507+`
- Modify: `mcp-server/src/index.ts:255+`

**设计思路：**

SecurityAnalyzer 已有基础的反调试/Root 检测关键词匹配，但不提供 RE 策略指导。AntiREAnalyzer 聚焦于：

1. **Anti-Debug** — isDebuggerConnected, ptrace, Debug.waitForDebugger, 信号处理, 时间检测
2. **Anti-Hook** — Frida 检测 (frida-server, /proc/self/maps), Xposed 检测 (XC_MethodHook, handleHookedMethod), Substrate 检测
3. **Root Detection** — su binary 检查, Magisk 检测, Superuser.apk 检查, SafetyNet
4. **Emulator Detection** — Build.FINGERPRINT, 传感器检查, CPU 信息, 电话号码检查
5. **Certificate Pinning** — 自定义 TrustManager, OkHttp CertificatePinner, NetworkSecurityConfig
6. **Integrity Check** — PackageInfo.signatures 检查, CRC 校验, 文件哈希校验

对于每个检测到的技术，提供**绕过建议**（hook 点、方法替换策略）。

**API 设计：**
```
GET /api/v1/graph/anti-re?projectId={id}
# → { defenses: [{category, technique, node, bypassHint}], summary, reDifficulty }
```

- [ ] **Step 1: 创建 AntiREAnalyzer — 6 类反逆向技术检测与绕过建议**

```java
// graph-store/src/main/java/com/codegraph/store/AntiREAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class AntiREAnalyzer {

    private static final Map<String, List<TechniqueDef>> CATEGORIES = Map.ofEntries(
        Map.entry("anti_debug", List.of(
            new TechniqueDef("isDebuggerConnected", "android.os.Debug.isDebuggerConnected()", "Hook Debug.isDebuggerConnected() to return false"),
            new TechniqueDef("TracerPid", "Read /proc/self/status for TracerPid", "Hook open() to filter /proc/self/status reads"),
            new TechniqueDef("waitForDebugger", "Debug.waitForDebugger()", "Remove or skip the call"),
            new TechniqueDef("ptrace", "ptrace(PTRACE_TRACEME) anti-debug", "Hook ptrace() to return 0")
        )),
        Map.entry("anti_hook", List.of(
            new TechniqueDef("frida_detection", "Check /proc/self/maps for frida", "Rename frida-server, use frida-gadget stealth mode"),
            new TechniqueDef("xposed_detection", "Check for XC_MethodHook, handleHookedMethod", "Use LSPosed stealth mode, or patch the detection"),
            new TechniqueDef("substrate_detection", "Check for MSFindSymbol, MSHookFunction", "Use stealth hooking framework")
        )),
        Map.entry("root_detection", List.of(
            new TechniqueDef("su_binary", "Check for /sbin/su, /system/xbin/su", "Use Magisk Hide / DenyList"),
            new TechniqueDef("superuser_apk", "Check for Superuser.apk, SuperSU", "Hide Magisk Manager app"),
            new TechniqueDef("safetynet", "Google SafetyNet attestation check", "Use Magisk modules for SafetyNet bypass"),
            new TechniqueDef("magisk_detection", "Check for Magisk-specific files/properties", "Use Magisk Hide with random package name")
        )),
        Map.entry("emulator_detection", List.of(
            new TechniqueDef("build_fingerprint", "Check Build.FINGERPRINT for 'generic'", "Hook Build.FINGERPRINT to return real device value"),
            new TechniqueDef("sensor_check", "Check for missing hardware sensors", "Use custom emulator with sensor emulation"),
            new TechniqueDef("phone_number", "Check for emulator phone numbers", "Hook TelephonyManager to return real values")
        )),
        Map.entry("certificate_pinning", List.of(
            new TechniqueDef("custom_trustmanager", "Custom X509TrustManager implementation", "Hook TrustManager to accept all certs, or use Frida ssl-pinning-bypass"),
            new TechniqueDef("okhttp_pinner", "OkHttp CertificatePinner usage", "Hook CertificatePinner.check() to no-op"),
            new TechniqueDef("network_security_config", "Android NetworkSecurityConfig pin-set", "Modify the config XML or hook pin validation")
        )),
        Map.entry("integrity_check", List.of(
            new TechniqueDef("signature_check", "PackageManager.getPackageInfo signature verification", "Hook getPackageInfo() to return expected signature"),
            new TechniqueDef("crc_check", "CRC or hash verification of APK/classes.dex", "Hook CRC calculation to return expected value"),
            new TechniqueDef("file_hash", "File hash comparison for tamper detection", "Hook file read operations to return original content")
        ))
    );

    public record TechniqueDef(String id, String description, String bypassHint) {}

    public static String classifyTechnique(String name) {
        String lower = name.toLowerCase();
        if (lower.contains("debugger") || lower.contains("tracerpid") || lower.contains("ptrace")
                || lower.contains("waitfordebugger") || lower.contains("isdebugger"))
            return "anti_debug";
        if (lower.contains("frida") || lower.contains("xposed") || lower.contains("substrate")
                || lower.contains("hook") || lower.contains("proc/self/maps"))
            return "anti_hook";
        if (lower.contains("superuser") || lower.contains("/su") || lower.contains("magisk")
                || lower.contains("safetynet") || lower.contains("isroot") || lower.contains("rootchecker"))
            return "root_detection";
        if (lower.contains("emulator") || lower.contains("fingerprint") || lower.contains("generic")
                || lower.contains("goldfish") || lower.contains("sdk"))
            return "emulator_detection";
        if (lower.contains("trustmanager") || lower.contains("certificatepinner") || lower.contains("pinset")
                || lower.contains("ssl") || lower.contains("x509") || lower.contains("hostnameverifier"))
            return "certificate_pinning";
        if (lower.contains("signature") || lower.contains("crc") || lower.contains("hash")
                || lower.contains("tamper") || lower.contains("integrity"))
            return "integrity_check";
        return "unknown";
    }

    public static String findBypassHint(String category, String name) {
        List<TechniqueDef> techniques = CATEGORIES.get(category);
        if (techniques == null) return "Research specific bypass technique for: " + name;
        for (TechniqueDef t : techniques) {
            if (name.toLowerCase().contains(t.id.toLowerCase())) return t.bypassHint;
        }
        return techniques.get(0).bypassHint;
    }

    public static String assessREDifficulty(List<Map<String, Object>> defenses) {
        if (defenses.isEmpty()) return "easy";
        Set<String> categories = new HashSet<>();
        for (Map<String, Object> d : defenses) {
            categories.add(String.valueOf(d.get("category")));
        }
        if (categories.size() >= 4) return "very_hard";
        if (categories.size() >= 3) return "hard";
        if (categories.size() >= 2) return "moderate";
        if (categories.contains("certificate_pinning") || categories.contains("anti_hook")) return "moderate";
        return "easy";
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> defenses) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalDefenses", defenses.size());
        Map<String, Long> byCategory = new LinkedHashMap<>();
        for (Map<String, Object> d : defenses) {
            String cat = String.valueOf(d.get("category"));
            byCategory.merge(cat, 1L, Long::sum);
        }
        summary.put("categoryCounts", byCategory);
        summary.put("reDifficulty", assessREDifficulty(defenses));
        summary.put("summary", "Anti-RE analysis: " + defenses.size() +
            " defense(s) detected across " + byCategory.size() + " categories, difficulty: " +
            assessREDifficulty(defenses));
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore 新增接口方法，在 GraphRepository 实现 Cypher 查询，在 GraphController 新增端点，在 MCP Server 注册工具**

GraphStore 新增: `Map<String, Object> analyzeAntiRE(String projectId);`

GraphRepository 实现:
```java
@Override
public Map<String, Object> analyzeAntiRE(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

            List<Map<String, Object>> defenses = new ArrayList<>();
            var result = tx.run("""
                MATCH (n:CodeNode) WHERE n.type = 'SmaliMethod'
                AND (n.name CONTAINS 'Debugger' OR n.name CONTAINS 'ptrace'
                     OR n.name CONTAINS 'frida' OR n.name CONTAINS 'Xposed'
                     OR n.name CONTAINS 'substrate' OR n.name CONTAINS 'Superuser'
                     OR n.name CONTAINS '/su' OR n.name CONTAINS 'Magisk'
                     OR n.name CONTAINS 'SafetyNet' OR n.name CONTAINS 'isRoot'
                     OR n.name CONTAINS 'emulator' OR n.name CONTAINS 'FINGERPRINT'
                     OR n.name CONTAINS 'TrustManager' OR n.name CONTAINS 'CertificatePinner'
                     OR n.name CONTAINS 'HostnameVerifier' OR n.name CONTAINS 'getPackageInfo'
                     OR n.name CONTAINS 'CRC' OR n.name CONTAINS 'tamper'
                     OR n.name CONTAINS 'integrity')%s
                RETURN n.id AS id, n.name AS name
                """.formatted(projectFilter), params);
            while (result.hasNext()) {
                Record r = result.next();
                String name = r.get("name").asString("");
                String category = AntiREAnalyzer.classifyTechnique(name);
                String bypass = AntiREAnalyzer.findBypassHint(category, name);

                Map<String, Object> defense = new LinkedHashMap<>();
                defense.put("nodeId", r.get("id").asString(""));
                defense.put("nodeName", name);
                defense.put("category", category);
                defense.put("bypassHint", bypass);
                defenses.add(defense);
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("defenses", defenses);
            data.putAll(AntiREAnalyzer.buildSummary(defenses));
            return data;
        });
    } catch (Exception e) {
        log.error("Anti-RE analysis failed", e);
        return Map.of("defenses", List.of(), "error", e.getMessage());
    }
}
```

GraphController 新增:
```java
@Operation(summary = "Anti-RE defense analysis", description = "Detect anti-reverse engineering techniques: anti-debug, anti-hook (Frida/Xposed), root detection, emulator detection, certificate pinning, integrity checks. Provides bypass suggestions.")
@GetMapping("/anti-re")
public ApiResponse<Map<String, Object>> analyzeAntiRE(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeAntiRE(projectId));
}
```

MCP Tool:
```typescript
server.tool("analyze_anti_re", "Detect anti-reverse engineering techniques in Android APK: anti-debugging, anti-hooking (Frida/Xposed), root detection, emulator detection, certificate pinning, integrity checks. Provides bypass suggestions for each technique.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/anti-re", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证 Anti-RE 分析**
Run: `mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add anti-RE defense analysis with bypass suggestions"`

---

### Task 2: ComponentExportAnalyzer — 导出组件攻击面分析

**Depends on:** None
**Priority:** P0 — 安全审计核心视角
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/ComponentExportAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:76-77`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:1932+`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:507+`
- Modify: `mcp-server/src/index.ts:255+`

**设计思路：**

当前 ICC 分析追踪 Intent 流转，但不评估组件的**暴露面风险**。ComponentExportAnalyzer 专门分析：

1. **Exported Activities** — 外部可启动的 Activity，潜在的越权访问
2. **Exported Services** — 外部可绑定的 Service，潜在的数据泄露
3. **Exported Providers** — 外部可查询的 ContentProvider，SQL 注入/路径遍历风险
4. **Exported Receivers** — 外部可触发的 BroadcastReceiver，潜在的恶意 Intent 注入
5. **Deep Links** — 自定义 URL scheme 和 App Link，钓鱼/劫持风险

对每个导出组件评估风险等级和攻击向量。

**API 设计：**
```
GET /api/v1/graph/attack-surface?projectId={id}
# → { components: [{type, name, exported, intentFilters, riskLevel, attackVectors}], summary }
```

- [ ] **Step 1: 创建 ComponentExportAnalyzer — 导出组件攻击面评估**

```java
// graph-store/src/main/java/com/codegraph/store/ComponentExportAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class ComponentExportAnalyzer {

    private static final Map<String, String> COMPONENT_RISKS = Map.of(
        "Activity", "Unauthorized activity launch, UI spoofing, data exposure",
        "Service", "Unauthorized service binding, background execution abuse, data theft",
        "Provider", "SQL injection, path traversal, data leakage through content URIs",
        "Receiver", "Intent injection, data exfiltration, denial of service"
    );

    private static final Set<String> SENSITIVE_SCHEMES = Set.of(
        "http", "https", "javascript", "file", "content", "tel", "sms"
    );

    public static String detectComponentType(String name) {
        if (name.contains("Activity")) return "Activity";
        if (name.contains("Service")) return "Service";
        if (name.contains("Provider") || name.contains("ContentProvider")) return "Provider";
        if (name.contains("Receiver") || name.contains("BroadcastReceiver")) return "Receiver";
        return "Unknown";
    }

    public static String assessComponentRisk(String componentType, Map<String, Object> component) {
        boolean hasIntentFilter = Boolean.TRUE.equals(component.get("hasIntentFilter"));
        boolean hasPermission = component.get("permission") != null
            && !String.valueOf(component.get("permission")).isEmpty();

        if (!hasPermission && hasIntentFilter) return "high";
        if (!hasPermission) return "medium";
        if (hasPermission && hasIntentFilter) return "low";
        return "info";
    }

    public static List<String> identifyAttackVectors(String componentType, Map<String, Object> component) {
        List<String> vectors = new ArrayList<>();
        String risk = COMPONENT_RISKS.getOrDefault(componentType, "");
        if (!risk.isEmpty()) vectors.add(risk);

        String name = String.valueOf(component.getOrDefault("name", ""));
        if (name.contains("Login") || name.contains("Auth") || name.contains("Password")) {
            vectors.add("Authentication-related component — phishing or credential theft target");
        }
        if (name.contains("Web") || name.contains("Browser")) {
            vectors.add("Web-related component — XSS or URL manipulation risk");
        }
        if (name.contains("Payment") || name.contains("Checkout")) {
            vectors.add("Payment-related component — financial fraud target");
        }
        return vectors;
    }

    public static Map<String, Object> buildAttackSurfaceSummary(List<Map<String, Object>> components) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalExported", components.size());
        long highCount = components.stream()
            .filter(c -> "high".equals(c.get("riskLevel"))).count();
        long medCount = components.stream()
            .filter(c -> "medium".equals(c.get("riskLevel"))).count();
        Map<String, Long> byType = new LinkedHashMap<>();
        for (Map<String, Object> c : components) {
            byType.merge(String.valueOf(c.get("componentType")), 1L, Long::sum);
        }
        summary.put("highRiskCount", highCount);
        summary.put("mediumRiskCount", medCount);
        summary.put("componentTypeCounts", byType);
        summary.put("summary", "Attack surface: " + components.size() +
            " exported component(s), " + highCount + " high risk, " +
            byType.size() + " component types");
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore/GraphRepository/GraphController/MCP 新增攻击面分析**

GraphStore 新增: `Map<String, Object> analyzeAttackSurface(String projectId);`

GraphRepository 实现:
```java
@Override
public Map<String, Object> analyzeAttackSurface(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

            List<Map<String, Object>> components = new ArrayList<>();
            // Find Android component nodes (Activity, Service, Provider, Receiver)
            var result = tx.run("""
                MATCH (n:CodeNode) WHERE (n.type = 'ActivityNode'
                   OR n.name CONTAINS 'Activity' OR n.name CONTAINS 'Service'
                   OR n.name CONTAINS 'ContentProvider' OR n.name CONTAINS 'Receiver'
                   OR n.name CONTAINS 'BroadcastReceiver')%s
                RETURN n.id AS id, n.name AS name, n.type AS type,
                       n.isLauncher AS isLauncher, n.actions AS actions
                """.formatted(projectFilter), params);
            while (result.hasNext()) {
                Record r = result.next();
                String name = r.get("name").asString("");
                String type = r.get("type").asString("");
                String compType = ComponentExportAnalyzer.detectComponentType(name);

                Map<String, Object> comp = new LinkedHashMap<>();
                comp.put("nodeId", r.get("id").asString(""));
                comp.put("nodeName", name);
                comp.put("nodeType", type);
                comp.put("componentType", compType);
                comp.put("isLauncher", r.get("isLauncher").asBoolean(false));
                comp.put("hasIntentFilter", !r.get("actions").isNull());

                String risk = ComponentExportAnalyzer.assessComponentRisk(compType, comp);
                comp.put("riskLevel", risk);
                comp.put("attackVectors", ComponentExportAnalyzer.identifyAttackVectors(compType, comp));
                components.add(comp);
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("components", components);
            data.putAll(ComponentExportAnalyzer.buildAttackSurfaceSummary(components));
            return data;
        });
    } catch (Exception e) {
        log.error("Attack surface analysis failed", e);
        return Map.of("components", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Attack surface analysis", description = "Analyze exported Android components (Activities, Services, Providers, Receivers) for attack surface risks: unauthorized access, SQL injection, intent injection, data leakage.")
@GetMapping("/attack-surface")
public ApiResponse<Map<String, Object>> analyzeAttackSurface(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeAttackSurface(projectId));
}
```

MCP Tool:
```typescript
server.tool("analyze_attack_surface", "Analyze exported Android component attack surface: Activities, Services, ContentProviders, BroadcastReceivers. Identify unauthorized access risks, SQL injection, intent injection, data leakage vectors.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/attack-surface", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证攻击面分析**
Run: `mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add exported component attack surface analysis"`

---

### Task 3: StringIntelligenceAnalyzer — 字符串智能分类与关联

**Depends on:** None
**Priority:** P0 — RE 工程师最常翻的数据源
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/StringIntelligenceAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:76-77`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:1932+`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:507+`
- Modify: `mcp-server/src/index.ts:255+`

**设计思路：**

当前字符串搜索是纯文本搜索，RE 工程师需要手动翻大量字符串才能找到有价值的。StringIntelligenceAnalyzer 自动：

1. **字符串分类** — URL, IP, 文件路径, Base64, 类名, 配置键, 凭据, 加密常量
2. **风险评估** — 包含敏感信息的字符串标记为高优先级
3. **代码关联** — 找到引用每个字符串的方法
4. **编码检测** — 识别 Base64/Hex/URL 编码的字符串

**API 设计：**
```
GET /api/v1/graph/strings/intelligence?projectId={id}&limit=100
# → { strings: [{value, category, risk, referencedBy}], summary }
```

- [ ] **Step 1: 创建 StringIntelligenceAnalyzer — 字符串自动分类与风险标记**

```java
// graph-store/src/main/java/com/codegraph/store/StringIntelligenceAnalyzer.java
package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class StringIntelligenceAnalyzer {

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+");
    private static final Pattern IP_PATTERN = Pattern.compile("\\b(\\d{1,3}\\.){3}\\d{1,3}\\b");
    private static final Pattern PATH_PATTERN = Pattern.compile("(/+[\\w\\-.]+)+");
    private static final Pattern BASE64_PATTERN = Pattern.compile("^[A-Za-z0-9+/]{20,}={0,2}$");
    private static final Pattern CLASS_NAME_PATTERN = Pattern.compile("[A-Z][a-zA-Z0-9]*(\\.[A-Z][a-zA-Z0-9]*)+");
    private static final Pattern HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{16,}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}");

    private static final Set<String> CREDENTIAL_KEYWORDS = Set.of(
        "password", "passwd", "pwd", "secret", "token", "api_key", "apikey",
        "private_key", "access_key", "auth", "credential", "bearer"
    );

    private static final Set<String> CONFIG_KEYWORDS = Set.of(
        "host", "port", "timeout", "retry", "max", "min", "debug", "log_level",
        "base_url", "endpoint", "server", "database", "cache"
    );

    public static String classifyString(String value) {
        if (value == null || value.trim().isEmpty()) return "empty";
        String trimmed = value.trim();

        if (URL_PATTERN.matcher(trimmed).find()) return "url";
        if (IP_PATTERN.matcher(trimmed).find() && !trimmed.contains(" ")) return "ip_address";
        if (EMAIL_PATTERN.matcher(trimmed).find()) return "email";
        if (HEX_PATTERN.matcher(trimmed).matches()) return "hex_encoded";
        if (BASE64_PATTERN.matcher(trimmed).matches()) return "base64";
        if (CLASS_NAME_PATTERN.matcher(trimmed).find()) return "class_name";
        if (trimmed.startsWith("/") && PATH_PATTERN.matcher(trimmed).find()) return "file_path";
        if (trimmed.endsWith(".xml") || trimmed.endsWith(".json") || trimmed.endsWith(".properties")) return "config_file";

        String lower = trimmed.toLowerCase();
        for (String kw : CREDENTIAL_KEYWORDS) {
            if (lower.contains(kw)) return "credential";
        }
        for (String kw : CONFIG_KEYWORDS) {
            if (lower.startsWith(kw + "=") || lower.startsWith(kw + ":") || lower.startsWith(kw + " ")) return "config_key";
        }
        if (trimmed.length() > 50) return "long_text";
        return "general";
    }

    public static String assessRisk(String category, String value) {
        return switch (category) {
            case "credential" -> "critical";
            case "url" -> value.startsWith("https://") ? "low" : "high";
            case "ip_address" -> "medium";
            case "base64", "hex_encoded" -> "medium";
            case "email" -> "low";
            default -> "info";
        };
    }

    public static Map<String, Object> buildStringSummary(List<Map<String, Object>> classifiedStrings) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalClassified", classifiedStrings.size());
        Map<String, Long> byCategory = new LinkedHashMap<>();
        long criticalCount = 0;
        for (Map<String, Object> s : classifiedStrings) {
            byCategory.merge(String.valueOf(s.get("category")), 1L, Long::sum);
            if ("critical".equals(s.get("risk"))) criticalCount++;
        }
        summary.put("categoryCounts", byCategory);
        summary.put("criticalStrings", criticalCount);
        summary.put("summary", "String intelligence: " + classifiedStrings.size() +
            " strings classified into " + byCategory.size() + " categories, " +
            criticalCount + " critical");
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore/GraphRepository/GraphController/MCP 新增字符串智能分析**

GraphStore 新增: `Map<String, Object> analyzeStringIntelligence(String projectId, int limit);`

GraphRepository 实现:
```java
@Override
public Map<String, Object> analyzeStringIntelligence(String projectId, int limit) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

            List<Map<String, Object>> classified = new ArrayList<>();
            var result = tx.run("""
                MATCH (n:CodeNode) WHERE n.type = 'StringConstNode'%s
                RETURN n.id AS id, n.name AS name
                LIMIT %d
                """.formatted(projectFilter, Math.min(limit, 500)), params);
            while (result.hasNext()) {
                Record r = result.next();
                String value = r.get("name").asString("");
                String category = StringIntelligenceAnalyzer.classifyString(value);
                String risk = StringIntelligenceAnalyzer.assessRisk(category, value);

                Map<String, Object> str = new LinkedHashMap<>();
                str.put("nodeId", r.get("id").asString(""));
                str.put("value", value);
                str.put("category", category);
                str.put("risk", risk);
                classified.add(str);
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("strings", classified);
            data.putAll(StringIntelligenceAnalyzer.buildStringSummary(classified));
            return data;
        });
    } catch (Exception e) {
        log.error("String intelligence analysis failed", e);
        return Map.of("strings", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "String intelligence analysis", description = "Auto-classify APK string constants: URLs, IPs, file paths, Base64, credentials, config keys. Risk-score each string and correlate with code context.")
@GetMapping("/strings/intelligence")
public ApiResponse<Map<String, Object>> analyzeStringIntelligence(
        @RequestParam(required = false) String projectId,
        @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
    return ApiResponse.ok(repository.analyzeStringIntelligence(projectId, limit));
}
```

MCP Tool:
```typescript
server.tool("analyze_string_intelligence", "Auto-classify APK string constants by type: URLs, IPs, file paths, Base64 encoded data, credentials, config keys, class names. Risk-score each string for reverse engineering value.", {
  projectId: z.string().optional().describe("Project ID"),
  limit: z.number().optional().describe("Max strings to analyze (1-500, default 100)"),
}, async (params) => {
  return textResult(await callAPI("/graph/strings/intelligence", { projectId: params.projectId, limit: params.limit }));
});
```

- [ ] **Step 3: 验证字符串智能分析**
Run: `mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add string intelligence auto-classification with risk scoring"`

---

### Task 4: 前端可视化页面（3 个）

**Depends on:** Task 1, Task 2, Task 3
**Priority:** P0 — 没有前端页面，新能力对人类用户不可用
**Files:**
- Create: `frontend/src/pages/AntiREAnalysis.tsx`
- Create: `frontend/src/pages/ComponentExport.tsx`
- Create: `frontend/src/pages/StringIntelligence.tsx`
- Create: `frontend/src/pages/__tests__/AntiREAnalysis.test.tsx`
- Create: `frontend/src/pages/__tests__/ComponentExport.test.tsx`
- Create: `frontend/src/pages/__tests__/StringIntelligence.test.tsx`
- Modify: `frontend/src/services/api.ts`
- Modify: `frontend/src/App.tsx:22+`
- Modify: `frontend/src/layouts/ProjectLayout.tsx`

**页面设计：**

1. **AntiREAnalysis.tsx** — 反逆向防御分析
   - RE 难度指标（Easy → Very Hard）
   - 防御技术列表（Category + Technique + Bypass Hint）
   - 分类统计

2. **ComponentExport.tsx** — 攻击面分析
   - 组件列表（Type + Name + Risk Level + Attack Vectors）
   - 高/中/低风险统计卡片

3. **StringIntelligence.tsx** — 字符串智能分析
   - 分类字符串列表（Value + Category + Risk）
   - 分类统计（按类别分组）

- [ ] **Step 1: 在 api.ts 新增 3 个 API 函数**

```typescript
export async function analyzeAntiRE(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/anti-re', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeAttackSurface(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/attack-surface', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeStringIntelligence(projectId?: string, limit = 100): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/strings/intelligence', {
    params: { ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}
```

- [ ] **Step 2: 创建 3 个前端页面组件**

AntiREAnalysis.tsx:
```tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Progress } from 'antd';
import { ShieldOutlined } from '@ant-design/icons';
import { analyzeAntiRE } from '../services/api';

const { Title } = Typography;

const DIFFICULTY_COLORS: Record<string, string> = {
  easy: '#52c41a', moderate: '#faad14', hard: '#fa8c16', very_hard: '#f5222d',
};

const AntiREAnalysis: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeAntiRE(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const defenses = (data?.defenses as Array<Record<string, unknown>>) || [];
  const difficulty = String(data?.reDifficulty || 'easy');

  return (
    <div>
      <Title level={3}>Anti-RE Analysis</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card>
            <Statistic title="Defenses Detected" value={defenses.length} prefix={<ShieldOutlined />} />
          </Card>
        </Col>
        <Col span={16}>
          <Card>
            <div style={{ textAlign: 'center' }}>
              <div style={{ marginBottom: 8, fontWeight: 600 }}>RE Difficulty</div>
              <Progress type="circle" percent={difficulty === 'easy' ? 25 : difficulty === 'moderate' ? 50 : difficulty === 'hard' ? 75 : 100}
                size={80} strokeColor={DIFFICULTY_COLORS[difficulty] || '#52c41a'} />
              <div style={{ marginTop: 8, color: DIFFICULTY_COLORS[difficulty], fontWeight: 600 }}>{difficulty.toUpperCase()}</div>
            </div>
          </Card>
        </Col>
      </Row>
      <Card title="Detected Defenses">
        <Table dataSource={defenses} columns={[
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag color="purple">{v}</Tag> },
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
          { title: 'Bypass Hint', dataIndex: 'bypassHint', key: 'bypass', ellipsis: true, width: '40%' },
        ]} rowKey="nodeId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default AntiREAnalysis;
```

ComponentExport.tsx:
```tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { WarningOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import { analyzeAttackSurface } from '../services/api';

const { Title } = Typography;

const ComponentExport: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeAttackSurface(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const components = (data?.components as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Attack Surface</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Exported Components" value={components.length} /></Card></Col>
        <Col span={8}><Card><Statistic title="High Risk" value={(data?.highRiskCount as number) || 0} prefix={<WarningOutlined />} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Medium Risk" value={(data?.mediumRiskCount as number) || 0} prefix={<SafetyCertificateOutlined />} valueStyle={{ color: '#fa8c16' }} /></Card></Col>
      </Row>
      <Card title="Exported Components">
        <Table dataSource={components} columns={[
          { title: 'Type', dataIndex: 'componentType', key: 'type',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Name', dataIndex: 'nodeName', key: 'name', ellipsis: true },
          { title: 'Risk', dataIndex: 'riskLevel', key: 'risk',
            render: (v: string) => <Tag color={v === 'high' ? 'red' : v === 'medium' ? 'orange' : 'green'}>{v}</Tag> },
          { title: 'Attack Vectors', dataIndex: 'attackVectors', key: 'vectors',
            render: (v: string[]) => v?.map((av, i) => <Tag key={i} color="volcano">{av}</Tag>) || 'None' },
        ]} rowKey="nodeId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default ComponentExport;
```

StringIntelligence.tsx:
```tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Typography, Spin, Select } from 'antd';
import { SearchOutlined } from '@ant-design/icons';
import { analyzeStringIntelligence } from '../services/api';

const { Title } = Typography;

const CATEGORY_COLORS: Record<string, string> = {
  url: 'blue', ip_address: 'cyan', file_path: 'geekblue', base64: 'orange',
  hex_encoded: 'volcano', credential: 'red', config_key: 'purple', class_name: 'green',
  email: 'magenta', config_file: 'gold', long_text: 'default', general: 'default',
};

const StringIntelligence: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);
  const [filter, setFilter] = useState<string | undefined>(undefined);

  useEffect(() => {
    setLoading(true);
    analyzeStringIntelligence(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const strings = ((data?.strings as Array<Record<string, unknown>>) || [])
    .filter(s => !filter || s.category === filter);

  return (
    <div>
      <Title level={3}>String Intelligence</Title>
      <Card style={{ marginBottom: 16 }}>
        <Select
          placeholder="Filter by category"
          allowClear
          style={{ width: 200 }}
          value={filter}
          onChange={setFilter}
          options={[
            { value: 'url', label: 'URL' },
            { value: 'ip_address', label: 'IP Address' },
            { value: 'credential', label: 'Credential' },
            { value: 'base64', label: 'Base64' },
            { value: 'hex_encoded', label: 'Hex Encoded' },
            { value: 'file_path', label: 'File Path' },
            { value: 'config_key', label: 'Config Key' },
            { value: 'class_name', label: 'Class Name' },
          ]}
        />
      </Card>
      <Card title="Classified Strings">
        <Table dataSource={strings} columns={[
          { title: 'Value', dataIndex: 'value', key: 'val', ellipsis: true, width: '50%' },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag color={CATEGORY_COLORS[v] || 'default'}>{v}</Tag> },
          { title: 'Risk', dataIndex: 'risk', key: 'risk',
            render: (v: string) => <Tag color={v === 'critical' ? 'red' : v === 'high' ? 'orange' : v === 'medium' ? 'gold' : 'green'}>{v}</Tag> },
        ]} rowKey="nodeId" pagination={{ pageSize: 20 }} size="small" />
      </Card>
    </div>
  );
};

export default StringIntelligence;
```

- [ ] **Step 3: 在 App.tsx 注册 3 个新路由，在 ProjectLayout.tsx 添加导航项**

App.tsx 新增 lazy imports:
```tsx
const AntiREAnalysis = lazy(() => import('./pages/AntiREAnalysis'));
const ComponentExport = lazy(() => import('./pages/ComponentExport'));
const StringIntelligence = lazy(() => import('./pages/StringIntelligence'));
```

App.tsx 新增路由（在 ProjectLayout 内）:
```tsx
<Route path="anti-re" element={<AntiREAnalysis />} />
<Route path="attack-surface" element={<ComponentExport />} />
<Route path="strings-intel" element={<StringIntelligence />} />
```

ProjectLayout.tsx 新增导航项（在 Analysis 组和 Explorer 组）:
- Analysis 组新增: Anti-RE、Attack Surface
- Explorer 组新增: String Intel

- [ ] **Step 4: 创建 3 个测试文件**

```tsx
// frontend/src/pages/__tests__/AntiREAnalysis.test.tsx
import { render, screen } from '@testing-library/react';
import AntiREAnalysis from '../AntiREAnalysis';

vi.mock('../../services/api', () => ({
  analyzeAntiRE: vi.fn().mockResolvedValue({ defenses: [], totalDefenses: 0, reDifficulty: 'easy' }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('AntiREAnalysis', () => {
  test('renders title after loading', async () => {
    render(<AntiREAnalysis />);
    expect(await screen.findByText('Anti-RE Analysis')).toBeTruthy();
  });

  test('renders defense stat', async () => {
    render(<AntiREAnalysis />);
    expect(await screen.findByText('Defenses Detected')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<AntiREAnalysis />);
    expect(container).toBeTruthy();
  });
});
```

```tsx
// frontend/src/pages/__tests__/ComponentExport.test.tsx
import { render, screen } from '@testing-library/react';
import ComponentExport from '../ComponentExport';

vi.mock('../../services/api', () => ({
  analyzeAttackSurface: vi.fn().mockResolvedValue({ components: [], totalExported: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('ComponentExport', () => {
  test('renders title after loading', async () => {
    render(<ComponentExport />);
    expect(await screen.findByText('Attack Surface')).toBeTruthy();
  });

  test('renders stat cards', async () => {
    render(<ComponentExport />);
    expect(await screen.findByText('Exported Components')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<ComponentExport />);
    expect(container).toBeTruthy();
  });
});
```

```tsx
// frontend/src/pages/__tests__/StringIntelligence.test.tsx
import { render, screen } from '@testing-library/react';
import StringIntelligence from '../StringIntelligence';

vi.mock('../../services/api', () => ({
  analyzeStringIntelligence: vi.fn().mockResolvedValue({ strings: [], totalClassified: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('StringIntelligence', () => {
  test('renders title after loading', async () => {
    render(<StringIntelligence />);
    expect(await screen.findByText('String Intelligence')).toBeTruthy();
  });

  test('renders filter dropdown', async () => {
    render(<StringIntelligence />);
    expect(await screen.findByText('Classified Strings')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<StringIntelligence />);
    expect(container).toBeTruthy();
  });
});
```

- [ ] **Step 5: 验证前端**
Run: `cd frontend && npm test -- --run`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 6: 提交**
Run: `git add frontend/ && git commit -m "feat(frontend): add Anti-RE, Attack Surface, and String Intelligence visualization pages"`

---

## 执行策略

### 依赖关系

```
Phase 1（后端）: Task 1 + Task 2 + Task 3 并行
├── Task 1: Anti-RE 防御分析    [P0]
├── Task 2: 导出组件攻击面      [P0]
└── Task 3: 字符串智能分析      [P0]

Phase 2（前端）: Task 4（依赖 T1, T2, T3）
└── Task 4: 3 个前端可视化页面   [P0]
```

### 新增能力总览

| 能力 | API 端点 | MCP 工具 | 分析引擎 |
|------|---------|---------|---------|
| 反逆向防御分析 | `GET /anti-re` | analyze_anti_re | AntiREAnalyzer |
| 导出组件攻击面 | `GET /attack-surface` | analyze_attack_surface | ComponentExportAnalyzer |
| 字符串智能分类 | `GET /strings/intelligence` | analyze_string_intelligence | StringIntelligenceAnalyzer |

### API 端点: 37 → 40

### MCP 工具: 26 → 29

### 前端页面: 21 → 24
