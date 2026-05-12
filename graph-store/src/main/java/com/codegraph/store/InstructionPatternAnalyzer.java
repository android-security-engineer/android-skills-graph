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
