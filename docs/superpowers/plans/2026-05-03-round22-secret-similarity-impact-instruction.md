# Round 22: 密钥深度提取 + 代码相似度 + 影响分析 + 指令模式分析

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐逆向工程代码链路分析的四个关键视角——密钥/凭证深度提取（识别编码/混淆/拼接的敏感数据）、代码相似度检测（发现重复代码和恶意套件共享）、变更影响分析（"hook/修改这个方法会影响什么？"）、Smali 指令级模式分析（检测 JNI 注册、动态加载、加密常量等指令级行为）。

**Architecture:** 四个新分析引擎遵循现有三层架构。SecretExtractor 通过正则+启发式识别 Base64 编码密钥、XOR 密钥、分段拼接密钥、硬编码凭证，输出置信度评分；CodeSimilarityAnalyzer 基于方法签名和调用目标向量化比较，检测代码克隆和恶意套件共享；ImpactAnalyzer 从指定节点反向遍历所有依赖路径，构建完整的"影响半径"图；InstructionPatternAnalyzer 在 Smali 方法节点中检测指令级模式（JNI_OnLoad、DexClassLoader 调用序列、加密常量加载）。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher), React 19, Ant Design 6, TypeScript, MCP SDK

**Risks:**
- 密钥提取可能产生误报 → 缓解：使用多指标置信度评分（名称+值模式+上下文）
- 代码相似度基于方法签名匹配，混淆后效果下降 → 缓解：额外比较调用目标集合
- 指令模式分析依赖节点名称中包含的信息 → 缓解：使用 CONTAINS 匹配而非精确匹配

---

### Task 1: SecretExtractor — 密钥深度提取

**Depends on:** None
**Priority:** P0 — RE 分析最常见需求
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/SecretExtractor.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:86-87`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**设计思路：**

当前 StringIntelligence 只做字符串分类（URL/IP/Base64），不深入分析是否为真正的密钥/凭证。SecretExtractor 引入多维度检测：

1. **密钥类型检测** — AWS Key、Firebase URL、Google API Key、JWT Secret、SSH Key 等格式匹配
2. **编码模式** — Base64 编码的密钥、Hex 编码的密钥
3. **混淆模式** — 分段拼接（`"sk_" + "live_" + key`）、char 数组转换、XOR 解码
4. **上下文评分** — 变量名含 password/key/secret + 值符合格式 → 高置信度

**API:**
```
GET /api/v1/graph/secrets/extract?projectId={id}
→ { secrets: [{type, value, nodeName, confidence, category}], summary }
```

- [ ] **Step 1: 创建 SecretExtractor — 多维度密钥提取引擎**

```java
// graph-store/src/main/java/com/codegraph/store/SecretExtractor.java
package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class SecretExtractor {

    private static final List<SecretPattern> PATTERNS = List.of(
        new SecretPattern("aws_access_key", "AWS Access Key", "critical",
            Pattern.compile("AKIA[0-9A-Z]{16}"), "aws"),
        new SecretPattern("aws_secret_key", "AWS Secret Key", "critical",
            Pattern.compile("[A-Za-z0-9/+=]{40}"), "aws"),
        new SecretPattern("firebase_url", "Firebase URL", "high",
            Pattern.compile("https://[a-z0-9-]+\\.firebaseio\\.com"), "firebase"),
        new SecretPattern("google_api_key", "Google API Key", "high",
            Pattern.compile("AIza[0-9A-Za-z_-]{35}"), "google"),
        new SecretPattern("google_oauth", "Google OAuth Token", "high",
            Pattern.compile("[0-9]+-[a-z0-9_]{32}\\.apps\\.googleusercontent\\.com"), "google"),
        new SecretPattern("jwt_secret", "JWT/HS256 Secret", "critical",
            Pattern.compile("[A-Za-z0-9_-]{32,256}"), "jwt"),
        new SecretPattern("ssh_rsa", "SSH RSA Private Key", "critical",
            Pattern.compile("-----BEGIN RSA PRIVATE KEY-----"), "ssh"),
        new SecretPattern("ssh_dsa", "SSH DSA Private Key", "critical",
            Pattern.compile("-----BEGIN DSA PRIVATE KEY-----"), "ssh"),
        new SecretPattern("github_token", "GitHub Token", "critical",
            Pattern.compile("gh[ps]_[A-Za-z0-9_]{36,}"), "github"),
        new SecretPattern("slack_token", "Slack Token", "high",
            Pattern.compile("xox[baprs]-[0-9a-zA-Z-]{10,}"), "slack"),
        new SecretPattern("stripe_key", "Stripe Key", "critical",
            Pattern.compile("[sr]k_(test|live)_[A-Za-z0-9]{24,}"), "stripe"),
        new SecretPattern("private_key_hex", "Hex-encoded Private Key", "high",
            Pattern.compile("[0-9a-fA-F]{64,}"), "crypto"),
        new SecretPattern("base64_secret", "Base64-encoded Secret", "medium",
            Pattern.compile("[A-Za-z0-9+/]{40,}={0,2}"), "encoding")
    );

    private static final Set<String> SECRET_CONTEXT_KEYWORDS = Set.of(
        "password", "passwd", "pwd", "secret", "token", "api_key", "apikey",
        "private_key", "access_key", "auth", "credential", "bearer", "key",
        "encrypt", "decrypt", "sign", "certificate", "firebase", "aws"
    );

    private static final Pattern CHAR_ARRAY_PATTERN = Pattern.compile(
        "new (?:char|byte)\\[\\d+\\].*?['\"]([\\w/+=]{8,})['\"]");

    public record SecretPattern(String id, String name, String severity,
            Pattern pattern, String category) {}

    public static List<Map<String, Object>> extractSecrets(String nodeName, String nodeValue) {
        List<Map<String, Object>> findings = new ArrayList<>();
        String combined = (nodeName != null ? nodeName : "") + " " + (nodeValue != null ? nodeValue : "");

        for (SecretPattern sp : PATTERNS) {
            Matcher matcher = sp.pattern.matcher(combined);
            while (matcher.find()) {
                String matched = matcher.group();
                double confidence = calculateConfidence(nodeName, matched, sp);
                if (confidence >= 0.4) {
                    Map<String, Object> secret = new LinkedHashMap<>();
                    secret.put("type", sp.id);
                    secret.put("category", sp.category);
                    secret.put("severity", sp.severity);
                    secret.put("confidence", String.format("%.0f%%", confidence * 100));
                    secret.put("matchedValue", maskSecret(matched));
                    secret.put("nodeName", nodeName != null ? nodeName : "");
                    findings.add(secret);
                }
            }
        }

        // Check for char array / concatenation patterns
        Matcher charMatcher = CHAR_ARRAY_PATTERN.matcher(combined);
        while (charMatcher.find()) {
            Map<String, Object> secret = new LinkedHashMap<>();
            secret.put("type", "char_array_secret");
            secret.put("category", "obfuscation");
            secret.put("severity", "high");
            secret.put("confidence", "60%");
            secret.put("matchedValue", maskSecret(charMatcher.group(1)));
            secret.put("nodeName", nodeName != null ? nodeName : "");
            findings.add(secret);
        }

        return findings;
    }

    private static double calculateConfidence(String nodeName, String matchedValue, SecretPattern sp) {
        double score = 0.3;
        if (nodeName != null) {
            String lower = nodeName.toLowerCase();
            for (String kw : SECRET_CONTEXT_KEYWORDS) {
                if (lower.contains(kw)) { score += 0.3; break; }
            }
        }
        if (matchedValue.length() > 32) score += 0.1;
        if (sp.severity.equals("critical")) score += 0.1;
        return Math.min(score, 1.0);
    }

    private static String maskSecret(String value) {
        if (value.length() <= 8) return "****";
        return value.substring(0, 4) + "****" + value.substring(value.length() - 4);
    }

    public static Map<String, Object> buildSecretSummary(List<Map<String, Object>> secrets) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalSecrets", secrets.size());
        long critical = secrets.stream().filter(s -> "critical".equals(s.get("severity"))).count();
        long high = secrets.stream().filter(s -> "high".equals(s.get("severity"))).count();
        summary.put("criticalCount", critical);
        summary.put("highCount", high);
        Set<String> categories = new LinkedHashSet<>();
        secrets.forEach(s -> categories.add(String.valueOf(s.get("category"))));
        summary.put("categories", new ArrayList<>(categories));
        String risk = critical > 0 ? "critical" : high > 0 ? "high" : !secrets.isEmpty() ? "medium" : "clean";
        summary.put("riskLevel", risk);
        summary.put("summary", "Secret extraction: " + secrets.size() +
            " secret(s) found, " + critical + " critical, " + high + " high, risk: " + risk);
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore/GraphRepository/GraphController/MCP 注册密钥提取**

GraphStore 新增:
```java
Map<String, Object> extractSecrets(String projectId);
```

GraphRepository 实现:
```java
@Override
public Map<String, Object> extractSecrets(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

            List<Map<String, Object>> allSecrets = new ArrayList<>();
            var result = tx.run("""
                MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s
                RETURN n.id AS id, n.name AS name
                """.formatted(projectFilter), params);
            while (result.hasNext()) {
                Record r = result.next();
                String nodeName = r.get("name").asString("");
                List<Map<String, Object>> found = SecretExtractor.extractSecrets(nodeName, nodeName);
                for (Map<String, Object> s : found) {
                    s.put("nodeId", r.get("id").asString(""));
                }
                allSecrets.addAll(found);
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("secrets", allSecrets);
            data.putAll(SecretExtractor.buildSecretSummary(allSecrets));
            return data;
        });
    } catch (Exception e) {
        log.error("Secret extraction failed", e);
        return Map.of("secrets", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Extract secrets and credentials", description = "Deep extraction of API keys, credentials, tokens (AWS, Firebase, Google, JWT, SSH, Stripe, GitHub, Slack). Detects Base64/Hex encoding, char array obfuscation.")
@GetMapping("/secrets/extract")
public ApiResponse<Map<String, Object>> extractSecrets(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.extractSecrets(projectId));
}
```

MCP Tool:
```typescript
server.tool("extract_secrets", "Deep extraction of hardcoded secrets and credentials: AWS keys, Firebase URLs, Google API keys, JWT secrets, SSH keys, GitHub/Slack/Stripe tokens. Detects Base64/Hex encoding and char array obfuscation patterns.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/secrets/extract", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证密钥提取**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add secret extraction engine with 13 pattern matchers and confidence scoring"`

---

### Task 2: CodeSimilarityAnalyzer — 代码相似度检测

**Depends on:** None
**Priority:** P0 — 恶意套件识别和代码复用检测
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/CodeSimilarityAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:86-88`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**设计思路：**

通过比较方法的调用目标集合（"调用签名"）来检测相似代码。两个方法如果调用了相同或高度重叠的目标方法，很可能是代码克隆或恶意套件共享代码。

1. **调用签名** — 每个方法的 outgoing invoke 目标集合
2. **Jaccard 相似度** — 两个调用签名的交集/并集比
3. **排除自比较** — 跳过同一类中方法名的比较
4. **阈值过滤** — 只返回相似度 >= 0.5 的结果

**API:**
```
GET /api/v1/graph/similarity/detect?projectId={id}&threshold=0.5
→ { pairs: [{methodA, methodB, similarity, commonTargets}], summary }
```

- [ ] **Step 1: 创建 CodeSimilarityAnalyzer — 基于调用签名的相似度检测**

```java
// graph-store/src/main/java/com/codegraph/store/CodeSimilarityAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class CodeSimilarityAnalyzer {

    public record MethodSignature(String methodId, String methodName, Set<String> callTargets) {}

    public static List<Map<String, Object>> findSimilarPairs(
            List<MethodSignature> signatures, double threshold) {
        List<Map<String, Object>> pairs = new ArrayList<>();

        for (int i = 0; i < signatures.size(); i++) {
            for (int j = i + 1; j < signatures.size(); j++) {
                MethodSignature a = signatures.get(i);
                MethodSignature b = signatures.get(j);

                // Skip same-name methods (overrides)
                String shortA = a.methodName.contains("(") ? a.methodName.split("\\(")[0] : a.methodName;
                String shortB = b.methodName.contains("(") ? b.methodName.split("\\(")[0] : b.methodName;
                if (shortA.equals(shortB)) continue;

                double similarity = jaccardSimilarity(a.callTargets, b.callTargets);
                if (similarity >= threshold) {
                    Set<String> common = new LinkedHashSet<>(a.callTargets);
                    common.retainAll(b.callTargets);

                    Map<String, Object> pair = new LinkedHashMap<>();
                    pair.put("methodA", a.methodName);
                    pair.put("methodAId", a.methodId);
                    pair.put("methodB", b.methodName);
                    pair.put("methodBId", b.methodId);
                    pair.put("similarity", String.format("%.2f", similarity));
                    pair.put("commonTargetCount", common.size());
                    pair.put("commonTargets", new ArrayList<>(common).subList(0, Math.min(common.size(), 10)));
                    pairs.add(pair);
                }
            }
        }

        pairs.sort((a, b) -> Double.compare(
            Double.parseDouble(String.valueOf(b.get("similarity"))),
            Double.parseDouble(String.valueOf(a.get("similarity")))));
        return pairs.subList(0, Math.min(pairs.size(), 200));
    }

    private static double jaccardSimilarity(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 0.0;
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        return (double) intersection.size() / union.size();
    }

    public static Map<String, Object> buildSimilaritySummary(List<Map<String, Object>> pairs) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalPairs", pairs.size());
        long highSim = pairs.stream()
            .filter(p -> Double.parseDouble(String.valueOf(p.get("similarity"))) >= 0.8)
            .count();
        summary.put("highSimilarityPairs", highSim);
        summary.put("summary", "Code similarity: " + pairs.size() +
            " similar pair(s), " + highSim + " high similarity (>= 80%)");
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore/GraphRepository/GraphController/MCP 注册代码相似度**

GraphStore 新增:
```java
Map<String, Object> detectCodeSimilarity(String projectId, double threshold);
```

GraphRepository 实现:
```java
@Override
public Map<String, Object> detectCodeSimilarity(String projectId, double threshold) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND m.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);

            // Build method signatures with their call targets
            List<CodeSimilarityAnalyzer.MethodSignature> signatures = new ArrayList<>();
            var methodResult = tx.run("""
                MATCH (m:CodeNode {type: 'SmaliMethod'})%s
                RETURN m.id AS id, m.name AS name
                """.formatted(projectFilter), params);
            while (methodResult.hasNext()) {
                Record r = methodResult.next();
                String methodId = r.get("id").asString("");
                String methodName = r.get("name").asString("");

                Set<String> targets = new HashSet<>();
                var targetResult = tx.run(
                    "MATCH (m:CodeNode {id: $id})-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE]->(t:CodeNode) RETURN t.name AS name LIMIT 20",
                    Map.of("id", methodId));
                while (targetResult.hasNext()) {
                    targets.add(targetResult.next().get("name").asString(""));
                }

                if (!targets.isEmpty()) {
                    signatures.add(new CodeSimilarityAnalyzer.MethodSignature(methodId, methodName, targets));
                }
            }

            List<Map<String, Object>> pairs = CodeSimilarityAnalyzer.findSimilarPairs(signatures, threshold);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pairs", pairs);
            data.put("totalMethodsAnalyzed", signatures.size());
            data.putAll(CodeSimilarityAnalyzer.buildSimilaritySummary(pairs));
            return data;
        });
    } catch (Exception e) {
        log.error("Code similarity detection failed", e);
        return Map.of("pairs", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Code similarity detection", description = "Detect similar/duplicate code blocks via call target signature comparison. Find code clones, malware kit shared code, and library reuse.")
@GetMapping("/similarity/detect")
public ApiResponse<Map<String, Object>> detectCodeSimilarity(
        @RequestParam(required = false) String projectId,
        @RequestParam(defaultValue = "0.5") double threshold) {
    return ApiResponse.ok(repository.detectCodeSimilarity(projectId, threshold));
}
```

MCP Tool:
```typescript
server.tool("detect_code_similarity", "Detect similar/duplicate code blocks by comparing method call target signatures. Identifies code clones, malware kit shared code, library code reuse. Uses Jaccard similarity.", {
  projectId: z.string().optional().describe("Project ID"),
  threshold: z.number().optional().describe("Similarity threshold (0.0-1.0, default 0.5)"),
}, async (params) => {
  return textResult(await callAPI("/graph/similarity/detect", { projectId: params.projectId, threshold: params.threshold }));
});
```

- [ ] **Step 3: 验证代码相似度**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add code similarity detector with Jaccard-based call signature comparison"`

---

### Task 3: ImpactAnalyzer — 变更影响分析

**Depends on:** None
**Priority:** P1 — RE 中评估 hook/patch 影响范围
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/ImpactAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:86-89`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**设计思路：**

逆向工程师常需要评估："如果我 hook 这个方法，会影响哪些功能？" ImpactAnalyzer 从指定节点出发，反向遍历所有调用链和依赖，构建完整的影响半径图。

1. **反向调用图** — 谁直接/间接调用了这个方法（最多 N 层）
2. **类依赖** — 哪些类依赖这个方法所在的类
3. **功能影响** — 受影响的入口点（Activity/Service/Receiver）
4. **风险评估** — 修改是否影响核心功能（认证/加密/网络）

**API:**
```
GET /api/v1/graph/impact/{nodeId}?projectId={id}&maxDepth=5
→ { directCallers, transitiveCallers, affectedEntryPoints, riskAssessment, summary }
```

- [ ] **Step 1: 创建 ImpactAnalyzer — 变更影响分析引擎**

```java
// graph-store/src/main/java/com/codegraph/store/ImpactAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class ImpactAnalyzer {

    private static final Set<String> CRITICAL_PATTERNS = Set.of(
        "login", "auth", "encrypt", "decrypt", "sign", "verify",
        "payment", "transaction", "password", "token", "session",
        "network", "http", "request", "response", "ssl", "tls"
    );

    public static String assessImpactRisk(List<Map<String, Object>> directCallers,
            List<Map<String, Object>> affectedEntryPoints) {
        boolean hitsCritical = false;
        for (Map<String, Object> ep : affectedEntryPoints) {
            String name = String.valueOf(ep.getOrDefault("name", "")).toLowerCase();
            for (String pattern : CRITICAL_PATTERNS) {
                if (name.contains(pattern)) { hitsCritical = true; break; }
            }
        }
        if (!hitsCritical) {
            for (Map<String, Object> caller : directCallers) {
                String name = String.valueOf(caller.getOrDefault("name", "")).toLowerCase();
                for (String pattern : CRITICAL_PATTERNS) {
                    if (name.contains(pattern)) { hitsCritical = true; break; }
                }
            }
        }
        if (hitsCritical) return "high";
        if (!directCallers.isEmpty()) return "medium";
        return "low";
    }

    public static List<String> identifyAffectedCategories(List<Map<String, Object>> callers) {
        Set<String> categories = new LinkedHashSet<>();
        for (Map<String, Object> caller : callers) {
            String name = String.valueOf(caller.getOrDefault("name", "")).toLowerCase();
            if (name.contains("login") || name.contains("auth")) categories.add("authentication");
            if (name.contains("encrypt") || name.contains("decrypt") || name.contains("cipher")) categories.add("crypto");
            if (name.contains("http") || name.contains("network") || name.contains("request")) categories.add("network");
            if (name.contains("activity") || name.contains("fragment")) categories.add("ui");
            if (name.contains("service") || name.contains("intent")) categories.add("ipc");
            if (name.contains("database") || name.contains("shared") || name.contains("file")) categories.add("storage");
        }
        return new ArrayList<>(categories);
    }

    public static Map<String, Object> buildImpactSummary(String nodeId,
            List<Map<String, Object>> directCallers,
            List<Map<String, Object>> transitiveCallers,
            List<Map<String, Object>> affectedEntryPoints) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("nodeId", nodeId);
        summary.put("directCallerCount", directCallers.size());
        summary.put("transitiveCallerCount", transitiveCallers.size());
        summary.put("affectedEntryPointCount", affectedEntryPoints.size());
        summary.put("riskLevel", assessImpactRisk(directCallers, affectedEntryPoints));
        summary.put("affectedCategories", identifyAffectedCategories(transitiveCallers));
        summary.put("summary", "Impact analysis for " + nodeId + ": " +
            directCallers.size() + " direct caller(s), " +
            transitiveCallers.size() + " transitive, " +
            affectedEntryPoints.size() + " affected entry point(s)");
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore/GraphRepository/GraphController/MCP 注册影响分析**

GraphStore 新增:
```java
Map<String, Object> analyzeImpact(String nodeId, String projectId, int maxDepth);
```

GraphRepository 实现:
```java
@Override
public Map<String, Object> analyzeImpact(String nodeId, String projectId, int maxDepth) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND caller.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("nodeId", nodeId);
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            int safeDepth = Math.min(maxDepth, 10);

            // Direct callers (1 hop back)
            List<Map<String, Object>> directCallers = new ArrayList<>();
            var directResult = tx.run("""
                MATCH (caller:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE]->(target:CodeNode {id: $nodeId})%s
                RETURN caller.id AS id, caller.name AS name, caller.type AS type
                """.formatted(projectFilter), params);
            while (directResult.hasNext()) {
                Record r = directResult.next();
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("id", r.get("id").asString(""));
                c.put("name", r.get("name").asString(""));
                c.put("type", r.get("type").asString(""));
                directCallers.add(c);
            }

            // Transitive callers (multi-hop back)
            List<Map<String, Object>> transitiveCallers = new ArrayList<>(directCallers);
            Set<String> seenIds = new HashSet<>();
            directCallers.forEach(c -> seenIds.add(String.valueOf(c.get("id"))));
            seenIds.add(nodeId);

            var transResult = tx.run("""
                MATCH (caller:CodeNode)-[:INVOKE_VIRTUAL|INVOKE_STATIC|INVOKE_DIRECT|INVOKE_INTERFACE*1..%d]->(target:CodeNode {id: $nodeId})%s
                RETURN DISTINCT caller.id AS id, caller.name AS name, caller.type AS type
                """.formatted(safeDepth, projectFilter), params);
            while (transResult.hasNext()) {
                Record r = transResult.next();
                String id = r.get("id").asString("");
                if (seenIds.add(id)) {
                    Map<String, Object> c = new LinkedHashMap<>();
                    c.put("id", id);
                    c.put("name", r.get("name").asString(""));
                    c.put("type", r.get("type").asString(""));
                    transitiveCallers.add(c);
                }
            }

            // Affected entry points
            List<Map<String, Object>> affectedEntryPoints = new ArrayList<>();
            if (!seenIds.isEmpty()) {
                var epResult = tx.run("""
                    MATCH (manifest:CodeNode {type: 'AndroidManifestNode'})-[:DECLARES]->(component:CodeNode)
                    MATCH (component)-[*1..10]->(affected:CodeNode)
                    WHERE affected.id IN $ids
                    RETURN DISTINCT component.id AS id, component.name AS name, component.type AS type
                    """,
                    Map.of("ids", new ArrayList<>(seenIds)));
                while (epResult.hasNext()) {
                    Record r = epResult.next();
                    Map<String, Object> ep = new LinkedHashMap<>();
                    ep.put("id", r.get("id").asString(""));
                    ep.put("name", r.get("name").asString(""));
                    ep.put("type", r.get("type").asString(""));
                    affectedEntryPoints.add(ep);
                }
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("directCallers", directCallers);
            data.put("transitiveCallers", transitiveCallers);
            data.put("affectedEntryPoints", affectedEntryPoints);
            data.putAll(ImpactAnalyzer.buildImpactSummary(nodeId, directCallers, transitiveCallers, affectedEntryPoints));
            return data;
        });
    } catch (Exception e) {
        log.error("Impact analysis failed for {}", nodeId, e);
        return Map.of("nodeId", nodeId, "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Impact analysis", description = "Analyze the blast radius of modifying or hooking a specific node: direct callers, transitive callers, affected entry points, risk assessment.")
@GetMapping("/impact/{nodeId}")
public ApiResponse<Map<String, Object>> analyzeImpact(
        @PathVariable String nodeId,
        @RequestParam(required = false) String projectId,
        @RequestParam(defaultValue = "5") @Min(1) @Max(15) int maxDepth) {
    return ApiResponse.ok(repository.analyzeImpact(nodeId, projectId, maxDepth));
}
```

MCP Tool:
```typescript
server.tool("analyze_impact", "Analyze the blast radius of modifying or hooking a specific code node. Shows direct callers, transitive callers, affected Android entry points, and risk assessment. Critical for evaluating hook/patch safety.", {
  nodeId: z.string().describe("Node ID to analyze"),
  projectId: z.string().optional().describe("Project ID"),
  maxDepth: z.number().optional().default(5).describe("Maximum traversal depth (1-15)"),
}, async (params) => {
  return textResult(await callAPI("/graph/impact/" + params.nodeId, { projectId: params.projectId, maxDepth: params.maxDepth }));
});
```

- [ ] **Step 3: 验证影响分析**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add impact analyzer for hook/patch blast radius assessment"`

---

### Task 4: InstructionPatternAnalyzer — Smali 指令级模式分析

**Depends on:** None
**Priority:** P1 — 精细化逆向分析
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/InstructionPatternAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java:86-91`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**设计思路：**

当前分析器基于节点名称匹配，但 Smali 指令级别有更丰富的模式。InstructionPatternAnalyzer 检测代码节点中嵌入的指令级行为特征：

1. **JNI 注册模式** — RegisterNatives、JNI_OnLoad、native 方法绑定
2. **动态加载模式** — DexClassLoader、PathClassLoader、URLClassLoader + 反射调用
3. **加密常量模式** — AES S-Box 常量、MD5/SHA 初始化向量、硬编码 IV
4. **反调试指令** — ptrace 调用序列、/proc/self/status 读取、Debug.isDebuggerConnected
5. **网络操作序列** — URL.openConnection → getInputStream → read → 写入

**API:**
```
GET /api/v1/graph/instructions/patterns?projectId={id}
→ { patterns: [{category, description, nodes, severity}], summary }
```

- [ ] **Step 1: 创建 InstructionPatternAnalyzer — 指令级模式检测**

```java
// graph-store/src/main/java/com/codegraph/store/InstructionPatternAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class InstructionPatternAnalyzer {

    private static final List<InstructionPattern> PATTERNS = List.of(
        new InstructionPattern("jni_registration", "JNI native method registration",
            "Dynamic registration of native methods via RegisterNatives/JNI_OnLoad", "high",
            List.of("RegisterNatives", "JNI_OnLoad", "GetMethodID", "GetStaticMethodID")),
        new InstructionPattern("dynamic_dex_loading", "Dynamic DEX code loading",
            "Loading and executing code from external DEX/APK files at runtime", "critical",
            List.of("DexClassLoader", "PathClassLoader", "loadClass", "newInstance", "openDexFile")),
        new InstructionPattern("reflection_invocation", "Reflection-based method invocation",
            "Using Java reflection to dynamically invoke methods, potential polymorphic behavior", "medium",
            List.of("forName", "getDeclaredMethod", "getMethod", "invoke", "setAccessible")),
        new InstructionPattern("crypto_constants", "Hardcoded crypto constants",
            "AES/DES S-Box constants or crypto IVs hardcoded in methods", "high",
            List.of("0x637c777b", "0x01234567", "0x89abcdef", "AES/CBC", "AES/ECB", "DES/ECB")),
        new InstructionPattern("anti_debug_proc", "Anti-debugging via /proc",
            "Reading /proc/self/status or debugging-related files to detect debuggers", "high",
            List.of("/proc/self/status", "TracerPid", "Debug.isDebuggerConnected", "android.os.Debug")),
        new InstructionPattern("file_io_sensitive", "Sensitive file I/O operations",
            "Reading/writing sensitive files: shared_prefs, databases, external storage", "medium",
            List.of("getSharedPreferences", "openFileOutput", "getExternalStorageDirectory",
                    "openOrCreateDatabase", "SQLiteDatabase")),
        new InstructionPattern("exec_command", "System command execution",
            "Executing system commands via Runtime.exec or ProcessBuilder", "critical",
            List.of("Runtime.exec", "ProcessBuilder", "Runtime.getRuntime")),
        new InstructionPattern("webview_js_interface", "WebView JavaScript interface injection",
            "Adding JavaScript interfaces to WebView, potential XSS/remote code execution", "high",
            List.of("addJavascriptInterface", "setJavaScriptEnabled", "evaluateJavascript", "loadUrl")),
        new InstructionPattern("sms_operations", "SMS send/receive operations",
            "Sending or intercepting SMS messages", "critical",
            List.of("sendTextMessage", "SmsManager", "onReceive", "SMS_RECEIVED")),
        new InstructionPattern("clipboard_access", "Clipboard data access",
            "Reading from or writing to system clipboard", "medium",
            List.of("ClipboardManager", "getPrimaryClip", "setPrimaryClip", "ClipData"))
    );

    public record InstructionPattern(String id, String name, String description,
            String severity, List<String> indicators) {}

    public static List<Map<String, Object>> detectPatterns(Set<String> nodeNames) {
        List<Map<String, Object>> detected = new ArrayList<>();
        for (InstructionPattern pattern : PATTERNS) {
            List<String> matchedNodes = new ArrayList<>();
            for (String indicator : pattern.indicators) {
                for (String name : nodeNames) {
                    if (name.contains(indicator)) {
                        matchedNodes.add(name);
                        break;
                    }
                }
            }
            if (!matchedNodes.isEmpty()) {
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("patternId", pattern.id);
                p.put("name", pattern.name);
                p.put("description", pattern.description);
                p.put("severity", pattern.severity);
                p.put("matchedIndicatorCount", matchedNodes.size());
                p.put("totalIndicators", pattern.indicators.size());
                p.put("coverage", String.format("%.0f%%",
                    (double) matchedNodes.size() / pattern.indicators.size() * 100));
                detected.add(p);
            }
        }
        return detected;
    }

    public static Map<String, Object> buildInstructionSummary(List<Map<String, Object>> patterns) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalPatterns", patterns.size());
        long critical = patterns.stream().filter(p -> "critical".equals(p.get("severity"))).count();
        long high = patterns.stream().filter(p -> "high".equals(p.get("severity"))).count();
        summary.put("criticalCount", critical);
        summary.put("highCount", high);
        String risk = critical > 0 ? "critical" : high > 0 ? "high" : !patterns.isEmpty() ? "medium" : "clean";
        summary.put("riskLevel", risk);
        summary.put("summary", "Instruction patterns: " + patterns.size() +
            " pattern(s) detected, " + critical + " critical, " + high + " high, risk: " + risk);
        return summary;
    }
}
```

- [ ] **Step 2: 在 GraphStore/GraphRepository/GraphController/MCP 注册指令模式分析**

GraphStore 新增:
```java
Map<String, Object> analyzeInstructionPatterns(String projectId);
```

GraphRepository 实现:
```java
@Override
public Map<String, Object> analyzeInstructionPatterns(String projectId) {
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

            List<Map<String, Object>> patterns = InstructionPatternAnalyzer.detectPatterns(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("patterns", patterns);
            data.putAll(InstructionPatternAnalyzer.buildInstructionSummary(patterns));
            return data;
        });
    } catch (Exception e) {
        log.error("Instruction pattern analysis failed", e);
        return Map.of("patterns", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Instruction pattern analysis", description = "Detect Smali instruction-level patterns: JNI registration, dynamic DEX loading, reflection, crypto constants, anti-debugging, command execution, WebView JS injection, SMS operations.")
@GetMapping("/instructions/patterns")
public ApiResponse<Map<String, Object>> analyzeInstructionPatterns(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeInstructionPatterns(projectId));
}
```

MCP Tool:
```typescript
server.tool("analyze_instruction_patterns", "Detect Smali instruction-level behavioral patterns: JNI registration, dynamic DEX loading, reflection invocation, crypto constants, anti-debugging, command execution, WebView JS injection, SMS operations.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/instructions/patterns", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证指令模式分析**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add instruction pattern analyzer with 10 behavioral pattern detectors"`

---

### Task 5: 前端可视化页面（2 个新页面 + 路由 + 测试）

**Depends on:** Task 1, Task 2, Task 3, Task 4
**Priority:** P0 — 新能力需要可视化
**Files:**
- Create: `frontend/src/pages/SecretExtraction.tsx`
- Create: `frontend/src/pages/CodeSimilarity.tsx`
- Create: `frontend/src/pages/__tests__/SecretExtraction.test.tsx`
- Create: `frontend/src/pages/__tests__/CodeSimilarity.test.tsx`
- Modify: `frontend/src/services/api.ts`
- Modify: `frontend/src/App.tsx`
- Modify: `frontend/src/layouts/ProjectLayout.tsx`

- [ ] **Step 1: 在 api.ts 新增 4 个 API 函数**

```typescript
// ==================== Round 22: Secret Similarity Impact Instruction ====================

export async function extractSecrets(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/secrets/extract', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectCodeSimilarity(projectId?: string, threshold = 0.5): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/similarity/detect', {
    params: { ...(projectId ? { projectId } : {}), threshold },
  });
  return res.data.data;
}

export async function analyzeImpact(nodeId: string, projectId?: string, maxDepth = 5): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>(`/graph/impact/${encodeURIComponent(nodeId)}`, {
    params: { ...(projectId ? { projectId } : {}), maxDepth },
  });
  return res.data.data;
}

export async function analyzeInstructionPatterns(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/instructions/patterns', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
```

- [ ] **Step 2: 创建 SecretExtraction 页面**

```tsx
// frontend/src/pages/SecretExtraction.tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { KeyOutlined } from '@ant-design/icons';
import { extractSecrets } from '../services/api';

const { Title } = Typography;

const SecretExtraction: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    extractSecrets(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const secrets = (data?.secrets as Array<Record<string, unknown>>) || [];
  const riskLevel = String(data?.riskLevel || 'clean');

  return (
    <div>
      <Title level={3}>Secret Extraction</Title>
      {riskLevel !== 'clean' && (
        <Alert type={riskLevel === 'critical' ? 'error' : 'warning'}
          message={`Secret risk: ${riskLevel.toUpperCase()}`}
          description="Potential hardcoded secrets detected" showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Secrets Found" value={secrets.length} prefix={<KeyOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Critical" value={(data?.criticalCount as number) || 0} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="High" value={(data?.highCount as number) || 0} valueStyle={{ color: '#fa8c16' }} /></Card></Col>
      </Row>
      <Card title="Extracted Secrets">
        <Table dataSource={secrets} columns={[
          { title: 'Type', dataIndex: 'type', key: 'type',
            render: (v: string) => <Tag color="purple">{v}</Tag> },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Value', dataIndex: 'matchedValue', key: 'val', ellipsis: true },
          { title: 'Confidence', dataIndex: 'confidence', key: 'conf' },
          { title: 'Severity', dataIndex: 'severity', key: 'sev',
            render: (v: string) => <Tag color={v === 'critical' ? 'red' : v === 'high' ? 'orange' : 'gold'}>{v}</Tag> },
        ]} rowKey={(r) => String(r.type) + String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default SecretExtraction;
```

- [ ] **Step 3: 创建 CodeSimilarity 页面**

```tsx
// frontend/src/pages/CodeSimilarity.tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { CopyOutlined } from '@ant-design/icons';
import { detectCodeSimilarity } from '../services/api';

const { Title } = Typography;

const CodeSimilarity: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    detectCodeSimilarity(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const pairs = (data?.pairs as Array<Record<string, unknown>>) || [];
  const highSim = (data?.highSimilarityPairs as number) || 0;

  return (
    <div>
      <Title level={3}>Code Similarity</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Similar Pairs" value={pairs.length} prefix={<CopyOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="High Similarity" value={highSim} valueStyle={{ color: highSim > 0 ? '#fa8c16' : '#52c41a' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Methods Analyzed" value={(data?.totalMethodsAnalyzed as number) || 0} /></Card></Col>
      </Row>
      <Card title="Similar Code Pairs">
        <Table dataSource={pairs} columns={[
          { title: 'Method A', dataIndex: 'methodA', key: 'a', ellipsis: true },
          { title: 'Method B', dataIndex: 'methodB', key: 'b', ellipsis: true },
          { title: 'Similarity', dataIndex: 'similarity', key: 'sim',
            render: (v: string) => {
              const num = parseFloat(v);
              return <Tag color={num >= 0.8 ? 'red' : num >= 0.6 ? 'orange' : 'gold'}>{v}</Tag>;
            }},
          { title: 'Common Targets', dataIndex: 'commonTargetCount', key: 'ct' },
        ]} rowKey={(r) => String(r.methodAId) + String(r.methodBId)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default CodeSimilarity;
```

- [ ] **Step 4: 在 App.tsx 注册路由，在 ProjectLayout.tsx 添加导航项**

App.tsx 新增 lazy imports + 路由:
```tsx
const SecretExtraction = lazy(() => import('./pages/SecretExtraction'));
const CodeSimilarity = lazy(() => import('./pages/CodeSimilarity'));
// 路由:
<Route path="secrets" element={<SecretExtraction />} />
<Route path="similarity" element={<CodeSimilarity />} />
```

ProjectLayout.tsx 新增导航（Analysis 组，在 config-security 之后）:
```tsx
{ key: `${basePath}/secrets`, icon: <KeyOutlined />, label: 'Secrets' },
{ key: `${basePath}/similarity`, icon: <CopyOutlined />, label: 'Similarity' },
```

ProjectLayout.tsx 新增图标导入: `KeyOutlined, CopyOutlined`

ProjectLayout.tsx pageLabels 新增:
```tsx
[`${basePath}/secrets`]: 'Secrets',
[`${basePath}/similarity`]: 'Similarity',
```

- [ ] **Step 5: 创建 2 个测试文件**

```tsx
// frontend/src/pages/__tests__/SecretExtraction.test.tsx
import { render, screen } from '@testing-library/react';
import SecretExtraction from '../SecretExtraction';

vi.mock('../../services/api', () => ({
  extractSecrets: vi.fn().mockResolvedValue({ secrets: [], riskLevel: 'clean' }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('SecretExtraction', () => {
  test('renders title after loading', async () => {
    render(<SecretExtraction />);
    expect(await screen.findByText('Secret Extraction')).toBeTruthy();
  });

  test('renders secrets found stat', async () => {
    render(<SecretExtraction />);
    expect(await screen.findByText('Secrets Found')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<SecretExtraction />);
    expect(container).toBeTruthy();
  });
});
```

```tsx
// frontend/src/pages/__tests__/CodeSimilarity.test.tsx
import { render, screen } from '@testing-library/react';
import CodeSimilarity from '../CodeSimilarity';

vi.mock('../../services/api', () => ({
  detectCodeSimilarity: vi.fn().mockResolvedValue({ pairs: [], totalMethodsAnalyzed: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('CodeSimilarity', () => {
  test('renders title after loading', async () => {
    render(<CodeSimilarity />);
    expect(await screen.findByText('Code Similarity')).toBeTruthy();
  });

  test('renders similar pairs stat', async () => {
    render(<CodeSimilarity />);
    expect(await screen.findByText('Similar Pairs')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<CodeSimilarity />);
    expect(container).toBeTruthy();
  });
});
```

- [ ] **Step 6: 验证前端**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx vitest run 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "passed"

- [ ] **Step 7: 提交**
Run: `git add frontend/ && git commit -m "feat(frontend): add Secret Extraction and Code Similarity visualization pages"`

---

## 执行策略

### 依赖关系

```
Phase 1（后端）: Task 1 + Task 2 + Task 3 + Task 4 并行
├── Task 1: 密钥深度提取             [P0]
├── Task 2: 代码相似度检测           [P0]
├── Task 3: 变更影响分析             [P1]
└── Task 4: 指令模式分析             [P1]

Phase 2（前端）: Task 5（依赖 T1-T4）
└── Task 5: 2 个前端页面 + 测试     [P0]
```

### 新增能力总览

| 能力 | API 端点 | MCP 工具 | 分析引擎 |
|------|---------|---------|---------|
| 密钥深度提取 | `GET /secrets/extract` | extract_secrets | SecretExtractor |
| 代码相似度 | `GET /similarity/detect` | detect_code_similarity | CodeSimilarityAnalyzer |
| 变更影响分析 | `GET /impact/{nodeId}` | analyze_impact | ImpactAnalyzer |
| 指令模式分析 | `GET /instructions/patterns` | analyze_instruction_patterns | InstructionPatternAnalyzer |

### API 端点: 43 → 47
### MCP 工具: 32 → 36
### 前端页面: 26 → 28
### 分析引擎: 17 → 21
