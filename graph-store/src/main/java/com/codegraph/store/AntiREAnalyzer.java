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
