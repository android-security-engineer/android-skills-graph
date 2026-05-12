package com.codegraph.store;

import java.util.*;

public class ConfigSecurityAnalyzer {

    private static final List<SecurityCheck> CHECKS = List.of(
        new SecurityCheck("debugging", "android:debuggable", "Debuggable app allows debugging on production devices",
            "Set android:debuggable to false in release builds", "critical",
            List.of("debuggable", "Debug", "isDebuggable")),
        new SecurityCheck("backup", "android:allowBackup", "Backup allows data extraction via adb backup",
            "Set android:allowBackup to false for sensitive apps", "high",
            List.of("allowBackup", "fullBackupContent")),
        new SecurityCheck("cleartext", "android:usesCleartextTraffic", "Cleartext HTTP traffic is allowed",
            "Set android:usesCleartextTraffic to false, use HTTPS only", "high",
            List.of("usesCleartextTraffic", "cleartext", "http://")),
        new SecurityCheck("network_config", "android:networkSecurityConfig", "Missing network security configuration",
            "Add network_security_config.xml with certificate pinning", "medium",
            List.of("networkSecurityConfig", "certificates", "pin-set")),
        new SecurityCheck("task_affinity", "android:taskAffinity", "Default task affinity allows activity hijacking",
            "Set custom taskAffinity for sensitive activities", "medium",
            List.of("taskAffinity", "launchMode")),
        new SecurityCheck("permissions_dangerous", "dangerous permissions", "App requests dangerous Android permissions",
            "Review if all dangerous permissions are necessary", "medium",
            List.of("READ_SMS", "SEND_SMS", "CAMERA", "RECORD_AUDIO", "READ_CONTACTS",
                    "ACCESS_FINE_LOCATION", "READ_CALL_LOG", "PROCESS_OUTGOING_CALLS")),
        new SecurityCheck("exported_components", "exported components", "Components exported without permission protection",
            "Add permission requirements to exported components", "high",
            List.of("exported", "intent-filter")),
        new SecurityCheck("logging", "logging enabled", "Sensitive data may be logged",
            "Disable verbose logging in release builds", "low",
            List.of("Log.d", "Log.v", "Log.i", "System.out.print")),
        new SecurityCheck("webview_safe", "WebView security", "WebView may allow unsafe operations",
            "Disable JavaScript and file access for untrusted content", "medium",
            List.of("setJavaScriptEnabled", "setAllowFileAccess", "addJavascriptInterface")),
        new SecurityCheck("storage", "storage access", "App writes to external storage readable by all apps",
            "Use internal storage or EncryptedFile", "medium",
            List.of("getExternalStorageDirectory", "getExternalFilesDir", "WRITE_EXTERNAL_STORAGE"))
    );

    public record SecurityCheck(String id, String setting, String description,
            String recommendation, String severity, List<String> indicators) {}

    public static List<Map<String, Object>> auditConfig(Set<String> nodeNames) {
        List<Map<String, Object>> findings = new ArrayList<>();
        for (SecurityCheck check : CHECKS) {
            List<String> matched = new ArrayList<>();
            for (String indicator : check.indicators) {
                for (String name : nodeNames) {
                    if (name.contains(indicator)) {
                        matched.add(indicator);
                        break;
                    }
                }
            }
            if (!matched.isEmpty()) {
                Map<String, Object> finding = new LinkedHashMap<>();
                finding.put("checkId", check.id);
                finding.put("setting", check.setting);
                finding.put("description", check.description);
                finding.put("recommendation", check.recommendation);
                finding.put("severity", check.severity);
                finding.put("matchedIndicators", matched);
                findings.add(finding);
            }
        }
        return findings;
    }

    public static Map<String, Object> buildConfigSummary(List<Map<String, Object>> findings) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalFindings", findings.size());
        long critical = findings.stream().filter(f -> "critical".equals(f.get("severity"))).count();
        long high = findings.stream().filter(f -> "high".equals(f.get("severity"))).count();
        summary.put("criticalCount", critical);
        summary.put("highCount", high);
        String overall = critical > 0 ? "critical" : high > 0 ? "high" :
            findings.isEmpty() ? "clean" : "medium";
        summary.put("overallRisk", overall);
        summary.put("summary", "Config audit: " + findings.size() +
            " finding(s), " + critical + " critical, " + high + " high, overall: " + overall);
        return summary;
    }
}
