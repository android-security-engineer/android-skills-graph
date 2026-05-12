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
