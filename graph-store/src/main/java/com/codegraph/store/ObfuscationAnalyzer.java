package com.codegraph.store;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Detects obfuscation patterns and infers purpose of obfuscated code.
 * Analysis-only class with static methods -- no Neo4j queries.
 */
public class ObfuscationAnalyzer {

    public static final Pattern PROGUARD_PATTERN = Pattern.compile("^[a-z]$|^[a-z][a-z0-9]$");

    public static final Pattern DEXGUARD_PATTERN = Pattern.compile("^[a-z]{3,5}\\.[a-z]{2,4}\\.[a-z]$");

    public static final Map<String, String> CALL_TARGET_INFERENCE = Map.ofEntries(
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
            Map.entry("startActivity", "navigateTo"),
            Map.entry("setText", "updateUI"),
            Map.entry("findViewById", "findView"),
            Map.entry("Runtime.exec", "execCommand"),
            Map.entry("ProcessBuilder", "execCommand"),
            Map.entry("Toast.show", "showMessage")
    );

    public static boolean isObfuscated(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String simple = extractSimpleName(name);
        return PROGUARD_PATTERN.matcher(simple).matches()
                || DEXGUARD_PATTERN.matcher(simple).matches();
    }

    public static String detectObfuscationType(List<String> nodeNames) {
        if (nodeNames == null || nodeNames.isEmpty()) {
            return "none";
        }

        int proguardCount = 0;
        int dexguardCount = 0;

        for (String name : nodeNames) {
            if (name == null) continue;
            String simple = extractSimpleName(name);
            if (DEXGUARD_PATTERN.matcher(simple).matches()) {
                dexguardCount++;
            } else if (PROGUARD_PATTERN.matcher(simple).matches()) {
                proguardCount++;
            }
        }

        double total = nodeNames.size();
        double proguardRatio = proguardCount / total;
        double dexguardRatio = dexguardCount / total;

        if (dexguardRatio > 0.15) {
            return "dexguard";
        } else if (proguardRatio > 0.30) {
            return "proguard";
        }

        return "none";
    }

    public static Map<String, Object> inferFromCallTargets(String nodeId, String nodeName, List<String> callTargets) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodeId", nodeId);
        result.put("originalName", nodeName);

        if (callTargets == null || callTargets.isEmpty()) {
            result.put("inferredName", "unknown");
            result.put("confidence", "low");
            result.put("reasoning", "No call targets available for inference");
            return result;
        }

        List<String> inferredPurposes = new ArrayList<>();
        for (String target : callTargets) {
            String simpleTarget = extractSimpleName(target);
            for (var entry : CALL_TARGET_INFERENCE.entrySet()) {
                if (simpleTarget.equals(entry.getKey()) || target.contains(entry.getKey())) {
                    if (!inferredPurposes.contains(entry.getValue())) {
                        inferredPurposes.add(entry.getValue());
                    }
                }
            }
        }

        if (inferredPurposes.isEmpty()) {
            result.put("inferredName", "unknown");
            result.put("confidence", "low");
            result.put("reasoning", "No known call target patterns matched");
            return result;
        }

        String inferredName = String.join("_", inferredPurposes);
        String confidence = inferredPurposes.size() >= 3 ? "high" : inferredPurposes.size() >= 2 ? "medium" : "low";
        String reasoning = "Inferred from call targets: " + String.join(", ", inferredPurposes);

        result.put("inferredName", capitalize(inferredName));
        result.put("confidence", confidence);
        result.put("reasoning", reasoning);
        return result;
    }

    private static String extractSimpleName(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        // Handle Smali format: com/example/ClassName; -> ClassName
        if (name.contains("/")) {
            String trimmed = name.endsWith(";") ? name.substring(0, name.length() - 1) : name;
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash >= 0 && lastSlash < trimmed.length() - 1) {
                return trimmed.substring(lastSlash + 1);
            }
        }
        // Handle Java dot format: com.example.ClassName -> ClassName
        int lastDot = name.lastIndexOf('.');
        if (lastDot >= 0 && lastDot < name.length() - 1) {
            return name.substring(lastDot + 1);
        }
        return name;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
