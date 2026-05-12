# Round 4: Advanced Analysis Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 code-graph 添加高级分析能力：组件入口点分析、安全风险评估、代码模式知识库，使 Agent 能在 10 次查询内生成完整安全评估报告。

**Architecture:** 前端调用 REST API → GraphController 路由到 GraphRepository → Repository 查询 Neo4j 获取数据 → SecurityAnalyzer/PatternKnowledgeBase 执行静态规则分析 → 返回结构化结果含 summary。复用现有 SemanticAnalyzer 和 AndroidPermissionMapping，扩展模式覆盖面。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5.x, React 19, TypeScript 5, Ant Design 6

**Risks:**
- Task 1 依赖 ManifestParser 入库的 ActivityNode 数据，若 APK 未解析 manifest 则无数据返回 → 缓解：返回空结果含提示信息
- Task 2 安全模式检测基于字符串匹配，可能产生 false positive → 缓解：每个 finding 附带 confidence 级别
- Task 3 扩展 SemanticAnalyzer 的 NAME_RULES，新增规则可能与现有规则冲突 → 缓解：新规则使用更具体的 pattern

---

### Task 1: Component Entry Point Analysis

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:875`（在 annotateNode 方法之后、类结尾大括号之前插入新方法）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:421`（在 `/export` 端点之后、`/clear` 端点之前插入新端点）

- [ ] **Step 1: 在 GraphRepository 添加 findEntryPoints 方法 — 查询所有组件入口点及其调用链概览**
文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java:875`（在 `annotateNode` 方法结束后、类结尾 `}` 之前插入）

```java
    public Map<String, Object> findEntryPoints(String projectId) {
        String cypher =
            "MATCH (manifest:CodeNode) WHERE manifest.type = 'AndroidManifestNode' " +
            (projectId != null ? "AND manifest.projectId = $projectId " : "") +
            "MATCH (manifest)-[:DECLARES]->(component:CodeNode) " +
            "OPTIONAL MATCH (component)-[*1..3]->(callee:CodeNode) " +
            "WITH component, collect(DISTINCT {id: callee.id, name: callee.name, type: callee.type}) AS reachable " +
            "RETURN component.id AS id, component.name AS name, component.type AS type, " +
            "component.displayName AS displayName, component.isLauncher AS isLauncher, " +
            "component.actions AS actions, size(reachable) AS reachableCount, reachable " +
            "ORDER BY component.type, component.name";

        Map<String, Object> params = new LinkedHashMap<>();
        if (projectId != null) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> entryPoints = new ArrayList<>();
                Map<String, Integer> countByType = new LinkedHashMap<>();
                Set<String> launcherIds = new HashSet<>();

                while (result.hasNext()) {
                    var record = result.next();
                    Map<String, Object> ep = new LinkedHashMap<>();
                    ep.put("id", record.get("id").asString(""));
                    ep.put("name", record.get("name").asString(""));
                    ep.put("type", record.get("type").asString(""));
                    ep.put("displayName", record.get("displayName").isNull() ? null : record.get("displayName").asString(""));
                    boolean isLauncher = !record.get("isLauncher").isNull() && record.get("isLauncher").asBoolean();
                    ep.put("isLauncher", isLauncher);
                    if (isLauncher) launcherIds.add(record.get("id").asString(""));

                    List<Object> actions = record.get("actions").isNull()
                        ? List.of()
                        : record.get("actions").asList(v -> v.asString());
                    ep.put("actions", actions);

                    int reachableCount = record.get("reachableCount").asInt(0);
                    ep.put("reachableCount", reachableCount);

                    List<Map<String, Object>> reachable = record.get("reachable").isNull()
                        ? List.of()
                        : record.get("reachable").asList(v -> {
                            Map<String, Object> m = new LinkedHashMap<>();
                            org.neo4j.driver.Value vv = (org.neo4j.driver.Value) v;
                            m.put("id", vv.get("id").asString(""));
                            m.put("name", vv.get("name").asString(""));
                            m.put("type", vv.get("type").asString(""));
                            return m;
                        });
                    ep.put("reachable", reachable);

                    entryPoints.add(ep);
                    String t = record.get("type").asString("unknown");
                    countByType.merge(t, 1, Integer::sum);
                }

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("entryPoints", entryPoints);
                response.put("totalEntryPoints", entryPoints.size());
                response.put("launcherCount", launcherIds.size());
                response.put("countByType", countByType);
                response.put("summary", "Found " + entryPoints.size() + " entry point(s): " +
                    countByType.entrySet().stream().map(e -> e.getValue() + " " + e.getKey()).reduce((a, b) -> a + ", " + b).orElse("none") +
                    ", " + launcherIds.size() + " launcher activity(s)");
                return response;
            });
        }
    }

    public Map<String, Object> findCrossProjectDiff(String projectA, String projectB) {
        String cypherA = "MATCH (n:CodeNode) WHERE n.projectId = $projectId " +
            "RETURN collect(DISTINCT n.name) AS names, count(n) AS nodeCount, " +
            "count(DISTINCT n.type) AS typeCount";
        String cypherB = cypherA;
        String edgeCypherA = "MATCH ()-[r]->() WHERE startNode(r).projectId = $projectId OR endNode(r).projectId = $projectId " +
            "RETURN count(r) AS edgeCount";

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var rA = tx.run(cypherA, Map.of("projectId", projectA));
                var rB = tx.run(cypherB, Map.of("projectId", projectB));
                var eA = tx.run(edgeCypherA, Map.of("projectId", projectA));
                var eB = tx.run(edgeCypherA, Map.of("projectId", projectB));

                Set<String> namesA = rA.hasNext() ? new HashSet<>(rA.next().get("names").asList(v -> v.asString())) : Set.of();
                Set<String> namesB = rB.hasNext() ? new HashSet<>(rB.next().get("names").asList(v -> v.asString())) : Set.of();
                long edgesA = eA.hasNext() ? eA.next().get("edgeCount").asLong() : 0;
                long edgesB = eB.hasNext() ? eB.next().get("edgeCount").asLong() : 0;

                Set<String> added = new LinkedHashSet<>(namesB);
                added.removeAll(namesA);
                Set<String> removed = new LinkedHashSet<>(namesA);
                removed.removeAll(namesB);
                Set<String> common = new LinkedHashSet<>(namesA);
                common.retainAll(namesB);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("projectA", projectA);
                response.put("projectB", projectB);
                response.put("statsA", Map.of("nodes", namesA.size(), "edges", edgesA));
                response.put("statsB", Map.of("nodes", namesB.size(), "edges", edgesB));
                response.put("added", new ArrayList<>(added));
                response.put("removed", new ArrayList<>(removed));
                response.put("common", common.size());
                response.put("totalAdded", added.size());
                response.put("totalRemoved", removed.size());
                response.put("summary", "Diff: " + added.size() + " added, " + removed.size() + " removed, " +
                    common.size() + " common nodes between projects");
                return response;
            });
        }
    }
```

- [ ] **Step 2: 在 GraphController 添加入口点和 diff 端点 — 暴露 REST API**
文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java:421`（在 `/export` 端点之后、`/clear` 端点之前插入）

```java
    @GetMapping("/entrypoints")
    public ApiResponse<Map<String, Object>> getEntryPoints(
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.findEntryPoints(projectId));
        } catch (Exception e) {
            log.warn("Entry point analysis failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("entryPoints", List.of(), "totalEntryPoints", 0,
                "launcherCount", 0, "countByType", Map.of(),
                "summary", "Entry point analysis failed: " + e.getMessage()));
        }
    }

    @GetMapping("/diff")
    public ApiResponse<Map<String, Object>> getCrossProjectDiff(
            @RequestParam String projectA,
            @RequestParam String projectB) {
        try {
            return ApiResponse.ok(repository.findCrossProjectDiff(projectA, projectB));
        } catch (Exception e) {
            log.warn("Diff analysis failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("error", e.getMessage(),
                "summary", "Diff analysis failed"));
        }
    }
```

- [ ] **Step 3: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store -q && mvn compile -pl web-server -q`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR" or "BUILD FAILURE"

- [ ] **Step 4: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add entry point analysis and cross-project diff endpoints"`

---

### Task 2: Security Risk Assessment

**Depends on:** Task 1
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/SecurityAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 Task 1 新增的方法之后追加）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 Task 1 新增端点之后追加）

- [ ] **Step 1: 创建 SecurityAnalyzer — 安全风险评估引擎，检测硬编码密钥、不安全网络、WebView 漏洞等**

```java
package com.codegraph.store;

import java.util.*;

public class SecurityAnalyzer {

    private static final List<SecurityPattern> PATTERNS = new ArrayList<>();

    static {
        // Hardcoded keys / secrets
        addPattern("hardcoded_api_key", "Potential hardcoded API key", "high",
            "api_key", "apikey", "api_secret", "secret_key", "access_token", "auth_token", "bearer");
        addPattern("hardcoded_password", "Potential hardcoded password", "high",
            "password", "passwd", "pwd", "pass_word");
        addPattern("hardcoded_private_key", "Potential hardcoded private key", "high",
            "-----BEGIN", "PRIVATE KEY", "MIIBIjANBgkq", "MIGfMA0GCSqGSIb3");

        // Insecure network
        addPattern("insecure_http", "Insecure HTTP connection detected", "high",
            "http://", "HttpURLConnection", "httpGet", "httpPost");
        addPattern("ssl_bypass", "SSL certificate verification bypass", "high",
            "TrustAllCerts", "X509TrustManager", "checkServerTrusted", "setHostnameVerifier",
            "ALLOW_ALL_HOSTNAME_VERIFIER", "SSLContext");

        // WebView vulnerabilities
        addPattern("webview_js_enabled", "JavaScript enabled in WebView", "medium",
            "setJavaScriptEnabled", "addJavascriptInterface");
        addPattern("webview_file_access", "WebView file access enabled", "medium",
            "setAllowFileAccess", "setAllowContentAccess", "setAllowFileAccessFromFileURLs");

        // Dynamic code loading
        addPattern("dynamic_dex_loading", "Dynamic DEX loading detected", "high",
            "DexClassLoader", "PathClassLoader", "InMemoryDexClassLoader", "loadDex",
            "openDexFile", "dalvik.system");
        addPattern("native_library_loading", "Native library loading", "medium",
            "System.loadLibrary", "System.load", "Runtime.loadLibrary");

        // Reflection abuse
        addPattern("reflection_access", "Suspicious reflection usage", "medium",
            "getDeclaredMethod", "getDeclaredField", "setAccessible(true)",
            "Method.invoke", "Field.set", "Field.get");

        // Anti-debugging
        addPattern("anti_debug", "Anti-debugging technique detected", "medium",
            "isDebuggerConnected", "android.os.Debug", "TracerPid",
            "android.os.Debug.isDebuggerConnected", "Debug.waitForDebugger");

        // Root detection evasion
        addPattern("root_detection", "Root detection capability", "low",
            "Superuser.apk", "/system/app/Superuser", "su binary", "/sbin/su",
            "com.noshufou.android.su", "RootChecker", "isRooted");

        // Data leakage
        addPattern("log_sensitive_data", "Potential sensitive data logging", "medium",
            "Log.d(\"password\"", "Log.i(\"token\"", "Log.e(\"key\"",
            "System.out.println(\"password", "Log.w(\"secret\"");
        addPattern("clipboard_access", "Clipboard access detected", "low",
            "ClipboardManager", "setPrimaryClip", "getPrimaryClip");

        // SQL injection risk
        addPattern("raw_sql_query", "Raw SQL query construction", "medium",
            "rawQuery", "execSQL", "compileStatement");
        addPattern("sql_concatenation", "SQL string concatenation risk", "high",
            "SELECT * FROM", "INSERT INTO", "DELETE FROM", "UPDATE ", "WHERE 1=1");

        // Obfuscation indicators
        addPattern("obfuscation_indicator", "Code obfuscation detected", "info",
            "a.b.c", "x.y.z", "com.a.a", "deobfuscate");
    }

    private static void addPattern(String id, String description, String severity, String... keywords) {
        PATTERNS.add(new SecurityPattern(id, description, severity, List.of(keywords)));
    }

    public static List<Map<String, Object>> analyze(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> findings = new ArrayList<>();

        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String nodeId = String.valueOf(node.getOrDefault("id", ""));
            String nodeType = String.valueOf(node.getOrDefault("type", ""));

            for (SecurityPattern pattern : PATTERNS) {
                List<String> matchedKeywords = new ArrayList<>();
                for (String keyword : pattern.keywords) {
                    if (name.contains(keyword)) {
                        matchedKeywords.add(keyword);
                    }
                }
                if (!matchedKeywords.isEmpty()) {
                    Map<String, Object> finding = new LinkedHashMap<>();
                    finding.put("nodeId", nodeId);
                    finding.put("nodeName", name);
                    finding.put("nodeType", nodeType);
                    finding.put("patternId", pattern.id);
                    finding.put("description", pattern.description);
                    finding.put("severity", pattern.severity);
                    finding.put("confidence", matchedKeywords.size() >= 2 ? "high" : "medium");
                    finding.put("matchedKeywords", matchedKeywords);
                    findings.add(finding);
                }
            }
        }
        return findings;
    }

    public static Map<String, Object> assessRisk(List<Map<String, Object>> findings) {
        long highCount = findings.stream().filter(f -> "high".equals(f.get("severity"))).count();
        long mediumCount = findings.stream().filter(f -> "medium".equals(f.get("severity"))).count();

        String overallRisk;
        if (highCount >= 3) overallRisk = "critical";
        else if (highCount >= 1) overallRisk = "high";
        else if (mediumCount >= 3) overallRisk = "medium";
        else if (mediumCount >= 1) overallRisk = "low";
        else overallRisk = "clean";

        Map<String, Object> assessment = new LinkedHashMap<>();
        assessment.put("riskLevel", overallRisk);
        assessment.put("highSeverityCount", highCount);
        assessment.put("mediumSeverityCount", mediumCount);
        assessment.put("totalFindings", findings.size());
        return assessment;
    }

    public static Set<String> collectCategories(List<Map<String, Object>> findings) {
        Set<String> categories = new LinkedHashSet<>();
        for (Map<String, Object> finding : findings) {
            categories.add(String.valueOf(finding.get("patternId")));
        }
        return categories;
    }

    private static class SecurityPattern {
        final String id;
        final String description;
        final String severity;
        final List<String> keywords;

        SecurityPattern(String id, String description, String severity, List<String> keywords) {
            this.id = id;
            this.description = description;
            this.severity = severity;
            this.keywords = keywords;
        }
    }
}
```

- [ ] **Step 2: 在 GraphRepository 添加 assessSecurity 方法 — 扫描项目全部节点的安全风险**
文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 Task 1 新增的 `findCrossProjectDiff` 方法之后追加）

```java
    public Map<String, Object> assessSecurity(String projectId) {
        String cypher = "MATCH (n:CodeNode) WHERE n.type IN ['SmaliMethod', 'SmaliClass', 'StringConst'] " +
            (projectId != null ? "AND n.projectId = $projectId " : "") +
            "RETURN collect(DISTINCT properties(n)) AS nodes";
        Map<String, Object> params = new LinkedHashMap<>();
        if (projectId != null) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                if (result.hasNext()) {
                    nodes = result.next().get("nodes").asList(v -> v.asMap());
                }
                List<Map<String, Object>> findings = SecurityAnalyzer.analyze(nodes);
                Map<String, Object> riskAssessment = SecurityAnalyzer.assessRisk(findings);
                Set<String> categories = SecurityAnalyzer.collectCategories(findings);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("findings", findings);
                response.put("riskLevel", riskAssessment.get("riskLevel"));
                response.put("highSeverityCount", riskAssessment.get("highSeverityCount"));
                response.put("mediumSeverityCount", riskAssessment.get("mediumSeverityCount"));
                response.put("totalFindings", findings.size());
                response.put("categories", new ArrayList<>(categories));
                response.put("totalScanned", nodes.size());
                response.put("summary", "Security assessment: " + riskAssessment.get("riskLevel") +
                    " risk, " + findings.size() + " finding(s) across " + categories.size() +
                    " categories from " + nodes.size() + " scanned nodes");
                return response;
            });
        }
    }
```

- [ ] **Step 3: 在 GraphController 添加安全评估端点**
文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 Task 1 新增的 `/diff` 端点之后追加）

```java
    @GetMapping("/security/assessment")
    public ApiResponse<Map<String, Object>> getSecurityAssessment(
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.assessSecurity(projectId));
        } catch (Exception e) {
            log.warn("Security assessment failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("findings", List.of(), "riskLevel", "unknown",
                "totalFindings", 0, "categories", List.of(),
                "summary", "Security assessment failed: " + e.getMessage()));
        }
    }
```

- [ ] **Step 4: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store -q && mvn compile -pl web-server -q`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR" or "BUILD FAILURE"

- [ ] **Step 5: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/SecurityAnalyzer.java graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add security risk assessment with pattern-based vulnerability detection"`

---

### Task 3: Code Pattern Knowledge Base

**Depends on:** Task 2
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/PatternKnowledgeBase.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 Task 2 新增方法之后追加）
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 Task 2 新增端点之后追加）

- [ ] **Step 1: 创建 PatternKnowledgeBase — 预置 Android 逆向领域知识图谱，识别框架使用模式和反调试技术**

```java
package com.codegraph.store;

import java.util.*;

public class PatternKnowledgeBase {

    private static final Map<String, FrameworkPattern> FRAMEWORKS = new LinkedHashMap<>();

    static {
        // Network frameworks
        addFramework("okhttp", "OkHttp", "network",
            "okhttp3", "OkHttpClient", "Request.Builder", "Response", "Interceptor",
            "Call", "MediaType", "RequestBody", "ResponseBody", "CookieJar");
        addFramework("retrofit", "Retrofit", "network",
            "retrofit2", "Retrofit.Builder", "Call", "ConverterFactory",
            "@GET", "@POST", "@PUT", "@DELETE", "retrofit2.http");
        addFramework("volley", "Volley", "network",
            "com.android.volley", "RequestQueue", "StringRequest", "JsonObjectRequest",
            "Volley.newRequestQueue", "ImageLoader");
        addFramework("urlconnection", "HttpURLConnection", "network",
            "HttpURLConnection", "openConnection", "getInputStream", "getOutputStream");

        // Crypto frameworks
        addFramework("javax_crypto", "Javax Crypto", "crypto",
            "javax.crypto", "Cipher", "SecretKey", "KeyGenerator", "Mac",
            "KeyStore", "SecretKeySpec", "IvParameterSpec");
        addFramework("bouncycastle", "Bouncy Castle", "crypto",
            "org.bouncycastle", "BouncyCastleProvider", "org.spongycastle");

        // Serialization
        addFramework("gson", "Gson", "serialization",
            "com.google.gson", "Gson", "fromJson", "toJson", "JsonElement");
        addFramework("jackson", "Jackson", "serialization",
            "com.fasterxml.jackson", "ObjectMapper", "JsonNode", "readValue");
        addFramework("protobuf", "Protocol Buffers", "serialization",
            "com.google.protobuf", "parseFrom", "toByteArray", "GeneratedMessageLite");

        // DI frameworks
        addFramework("dagger", "Dagger", "di",
            "dagger", "Component", "Module", "Inject", "Provides", "dagger.hilt");

        // Database
        addFramework("room", "Room", "database",
            "androidx.room", "RoomDatabase", "Dao", "Entity", "Query");
        addFramework("realm", "Realm", "database",
            "io.realm", "Realm", "RealmObject", "RealmConfiguration");

        // Anti-analysis techniques
        addFramework("anti_debug", "Anti-Debugging", "anti_analysis",
            "isDebuggerConnected", "TracerPid", "Debug.isDebuggerConnected",
            "android.os.Debug", "waitForDebugger", "debugger");
        addFramework("anti_hook", "Anti-Hooking", "anti_analysis",
            "XposedHelpers", "frida", "substrate", "cydia", "ART hook",
            "plthook", "inline hook");
        addFramework("obfuscation_proguard", "ProGuard Obfuscation", "anti_analysis",
            "a.a", "a.b", "a.c", "b.a.a", "c.a.b");
        addFramework("obfuscation_dexguard", "DexGuard Obfuscation", "anti_analysis",
            "string encryption", "class encryption", "reflection overhead");

        // WebView frameworks
        addFramework("webview_chrome", "Chrome WebView", "ui",
            "WebView", "WebChromeClient", "WebViewClient", "setWebViewClient");
    }

    private static void addFramework(String id, String name, String category, String... signatures) {
        FRAMEWORKS.put(id, new FrameworkPattern(id, name, category, List.of(signatures)));
    }

    public static List<Map<String, Object>> detectFrameworks(List<Map<String, Object>> nodes) {
        Map<String, Map<String, Object>> detected = new LinkedHashMap<>();
        Map<String, Integer> matchCounts = new LinkedHashMap<>();

        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            for (var entry : FRAMEWORKS.entrySet()) {
                FrameworkPattern fp = entry.getValue();
                for (String sig : fp.signatures) {
                    if (name.contains(sig)) {
                        if (!detected.containsKey(fp.id)) {
                            Map<String, Object> det = new LinkedHashMap<>();
                            det.put("frameworkId", fp.id);
                            det.put("frameworkName", fp.name);
                            det.put("category", fp.category);
                            det.put("matchedNodes", new ArrayList<Map<String, Object>>());
                            det.put("matchCount", 0);
                            detected.put(fp.id, det);
                            matchCounts.put(fp.id, 0);
                        }
                        int count = matchCounts.get(fp.id) + 1;
                        matchCounts.put(fp.id, count);
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> matched = (List<Map<String, Object>>) detected.get(fp.id).get("matchedNodes");
                        if (matched.size() < 5) {
                            Map<String, Object> matchInfo = new LinkedHashMap<>();
                            matchInfo.put("nodeId", node.getOrDefault("id", ""));
                            matchInfo.put("nodeName", name);
                            matchInfo.put("matchedSignature", sig);
                            matched.add(matchInfo);
                        }
                        detected.get(fp.id).put("matchCount", count);
                        break;
                    }
                }
            }
        }

        List<Map<String, Object>> results = new ArrayList<>(detected.values());
        results.sort((a, b) -> ((int) b.get("matchCount")) - ((int) a.get("matchCount")));
        return results;
    }

    public static Map<String, Object> getAntiAnalysisTechniques(List<Map<String, Object>> detectedFrameworks) {
        List<Map<String, Object>> antiAnalysis = new ArrayList<>();
        for (Map<String, Object> fw : detectedFrameworks) {
            String category = String.valueOf(fw.get("category"));
            if ("anti_analysis".equals(category)) {
                antiAnalysis.add(fw);
            }
        }
        boolean hasAntiDebug = antiAnalysis.stream().anyMatch(f -> "anti_debug".equals(f.get("frameworkId")));
        boolean hasAntiHook = antiAnalysis.stream().anyMatch(f -> "anti_hook".equals(f.get("frameworkId")));
        boolean hasObfuscation = antiAnalysis.stream().anyMatch(f ->
            "obfuscation_proguard".equals(f.get("frameworkId")) || "obfuscation_dexguard".equals(f.get("frameworkId")));

        String protectionLevel;
        int techniques = 0;
        if (hasAntiDebug) techniques++;
        if (hasAntiHook) techniques++;
        if (hasObfuscation) techniques++;
        if (techniques >= 3) protectionLevel = "heavy";
        else if (techniques >= 2) protectionLevel = "moderate";
        else if (techniques >= 1) protectionLevel = "light";
        else protectionLevel = "none";

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("techniques", antiAnalysis);
        result.put("totalTechniques", antiAnalysis.size());
        result.put("hasAntiDebug", hasAntiDebug);
        result.put("hasAntiHook", hasAntiHook);
        result.put("hasObfuscation", hasObfuscation);
        result.put("protectionLevel", protectionLevel);
        return result;
    }

    public static Set<String> collectCategories(List<Map<String, Object>> detectedFrameworks) {
        Set<String> categories = new LinkedHashSet<>();
        for (Map<String, Object> fw : detectedFrameworks) {
            categories.add(String.valueOf(fw.get("category")));
        }
        return categories;
    }

    private static class FrameworkPattern {
        final String id;
        final String name;
        final String category;
        final List<String> signatures;

        FrameworkPattern(String id, String name, String category, List<String> signatures) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.signatures = signatures;
        }
    }
}
```

- [ ] **Step 2: 在 GraphRepository 添加 detectPatterns 方法 — 扫描项目使用的框架和反分析技术**
文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`（在 Task 2 新增的 `assessSecurity` 方法之后追加）

```java
    public Map<String, Object> detectFrameworkPatterns(String projectId) {
        String cypher = "MATCH (n:CodeNode) WHERE n.type IN ['SmaliMethod', 'SmaliClass'] " +
            (projectId != null ? "AND n.projectId = $projectId " : "") +
            "RETURN collect(DISTINCT properties(n)) AS nodes";
        Map<String, Object> params = new LinkedHashMap<>();
        if (projectId != null) params.put("projectId", projectId);
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                if (result.hasNext()) {
                    nodes = result.next().get("nodes").asList(v -> v.asMap());
                }
                List<Map<String, Object>> frameworks = PatternKnowledgeBase.detectFrameworks(nodes);
                Map<String, Object> antiAnalysis = PatternKnowledgeBase.getAntiAnalysisTechniques(frameworks);
                Set<String> categories = PatternKnowledgeBase.collectCategories(frameworks);

                Map<String, Object> response = new LinkedHashMap<>();
                response.put("frameworks", frameworks);
                response.put("totalFrameworks", frameworks.size());
                response.put("categories", new ArrayList<>(categories));
                response.put("antiAnalysis", antiAnalysis);
                response.put("summary", "Detected " + frameworks.size() + " framework(s) in " +
                    categories.size() + " categories, anti-analysis protection: " +
                    antiAnalysis.get("protectionLevel"));
                return response;
            });
        }
    }
```

- [ ] **Step 3: 在 GraphController 添加模式检测端点**
文件: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`（在 Task 2 新增的 `/security/assessment` 端点之后追加）

```java
    @GetMapping("/patterns/detect")
    public ApiResponse<Map<String, Object>> detectFrameworkPatterns(
            @RequestParam(required = false) String projectId) {
        try {
            return ApiResponse.ok(repository.detectFrameworkPatterns(projectId));
        } catch (Exception e) {
            log.warn("Framework pattern detection failed: {}", e.getMessage());
            return ApiResponse.ok(Map.of("frameworks", List.of(), "totalFrameworks", 0,
                "categories", List.of(), "summary", "Pattern detection failed: " + e.getMessage()));
        }
    }
```

- [ ] **Step 4: 验证编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl graph-store -q && mvn compile -pl web-server -q`
Expected:
  - Exit code: 0
  - Output does NOT contain: "ERROR" or "BUILD FAILURE"

- [ ] **Step 5: 提交**
Run: `git add graph-store/src/main/java/com/codegraph/store/PatternKnowledgeBase.java graph-store/src/main/java/com/codegraph/store/GraphRepository.java web-server/src/main/java/com/codegraph/web/controller/GraphController.java && git commit -m "feat(api): add framework pattern knowledge base with anti-analysis detection"`

---

### Task 4: Frontend Integration

**Depends on:** Task 1, Task 2, Task 3
**Files:**
- Modify: `frontend/src/types/index.ts:152`（追加新类型定义）
- Modify: `frontend/src/services/api.ts:195`（追加新 API 函数）

- [ ] **Step 1: 扩展 TypeScript 类型定义 — 为 Round 4 新增的类型接口**
文件: `frontend/src/types/index.ts:152`（在文件末尾 `User` 接口之后追加）

```typescript
export interface EntryPoint {
  id: string;
  name: string;
  type: string;
  displayName?: string;
  isLauncher?: boolean;
  actions?: string[];
  reachableCount: number;
  reachable: { id: string; name: string; type: string }[];
}

export interface EntryPointResult {
  entryPoints: EntryPoint[];
  totalEntryPoints: number;
  launcherCount: number;
  countByType: Record<string, number>;
  summary: string;
}

export interface ProjectDiffResult {
  projectA: string;
  projectB: string;
  statsA: { nodes: number; edges: number };
  statsB: { nodes: number; edges: number };
  added: string[];
  removed: string[];
  common: number;
  totalAdded: number;
  totalRemoved: number;
  summary: string;
}

export interface SecurityFinding {
  nodeId: string;
  nodeName: string;
  nodeType: string;
  patternId: string;
  description: string;
  severity: string;
  confidence: string;
  matchedKeywords: string[];
}

export interface SecurityAssessmentResult {
  findings: SecurityFinding[];
  riskLevel: string;
  highSeverityCount: number;
  mediumSeverityCount: number;
  totalFindings: number;
  categories: string[];
  totalScanned: number;
  summary: string;
}

export interface FrameworkDetection {
  frameworkId: string;
  frameworkName: string;
  category: string;
  matchCount: number;
  matchedNodes: { nodeId: string; nodeName: string; matchedSignature: string }[];
}

export interface PatternDetectionResult {
  frameworks: FrameworkDetection[];
  totalFrameworks: number;
  categories: string[];
  antiAnalysis: {
    techniques: FrameworkDetection[];
    totalTechniques: number;
    hasAntiDebug: boolean;
    hasAntiHook: boolean;
    hasObfuscation: boolean;
    protectionLevel: string;
  };
  summary: string;
}
```

- [ ] **Step 2: 添加前端 API 函数 — 封装 Round 4 的 3 个新端点**
文件: `frontend/src/services/api.ts`（在文件末尾 `deleteProject` 函数之后追加）

```typescript
export async function getEntryPoints(projectId?: string): Promise<EntryPointResult> {
  const res = await api.get<ApiResponse<EntryPointResult>>('/graph/entrypoints', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getCrossProjectDiff(projectA: string, projectB: string): Promise<ProjectDiffResult> {
  const res = await api.get<ApiResponse<ProjectDiffResult>>('/graph/diff', {
    params: { projectA, projectB },
  });
  return res.data.data;
}

export async function getSecurityAssessment(projectId?: string): Promise<SecurityAssessmentResult> {
  const res = await api.get<ApiResponse<SecurityAssessmentResult>>('/graph/security/assessment', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectFrameworkPatterns(projectId?: string): Promise<PatternDetectionResult> {
  const res = await api.get<ApiResponse<PatternDetectionResult>>('/graph/patterns/detect', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
```

- [ ] **Step 3: 更新 api.ts import 以包含新类型**
文件: `frontend/src/services/api.ts:2`（更新 import 语句以包含新类型）

```typescript
import type { ApiResponse, GraphStats, GraphNode, NeighborResult, Project, PagedNodesResult, StringSearchResult, ExportResult, CallersResult, StringBackrefResult, ScopeResult, ReachabilityResult, PermissionAnalysisResult, SemanticAnalysisResult, BatchQueryItem, BatchResult, EntryPointResult, ProjectDiffResult, SecurityAssessmentResult, PatternDetectionResult } from '../types';
```

- [ ] **Step 4: 验证前端构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -20`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 5: 提交**
Run: `git add frontend/src/types/index.ts frontend/src/services/api.ts && git commit -m "feat(frontend): add TypeScript types and API functions for Round 4 advanced analysis"`
