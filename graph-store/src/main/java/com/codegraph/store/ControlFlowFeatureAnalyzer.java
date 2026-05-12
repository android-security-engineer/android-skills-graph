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
