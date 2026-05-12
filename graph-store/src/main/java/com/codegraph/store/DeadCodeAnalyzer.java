package com.codegraph.store;

import java.util.*;

/**
 * Detects dead code and hidden entry points in Android apps.
 * Analysis-only class with static methods -- no Neo4j queries.
 */
public class DeadCodeAnalyzer {

    public static final List<String> REFLECTION_PATTERNS = List.of(
            "forName",
            "getDeclaredMethod",
            "getDeclaredField",
            "newInstance",
            "setAccessible",
            "invoke",
            "getMethod"
    );

    public static final List<String> DYNAMIC_LOAD_PATTERNS = List.of(
            "DexClassLoader",
            "PathClassLoader",
            "InMemoryDexClassLoader",
            "loadClass",
            "loadLibrary",
            "System.load"
    );

    public static final List<String> SUSPICIOUS_PATTERNS = List.of(
            "exec",
            "Runtime",
            "ProcessBuilder",
            "su",
            "root",
            "backdoor",
            "debug",
            "hidden",
            "secret",
            "admin"
    );

    public static String assessSuspicion(String methodName) {
        if (methodName == null || methodName.isEmpty()) {
            return "low";
        }

        String lower = methodName.toLowerCase();
        int matchCount = 0;
        for (String pattern : SUSPICIOUS_PATTERNS) {
            if (lower.contains(pattern.toLowerCase())) {
                matchCount++;
            }
        }

        if (matchCount >= 3) {
            return "high";
        } else if (matchCount >= 2) {
            return "medium";
        }
        return "low";
    }

    public static Map<String, Object> buildDeadCodeReport(
            int totalMethods,
            int reachableMethods,
            List<Map<String, Object>> deadMethods,
            List<Map<String, Object>> reflectionTargets) {

        int deadCount = totalMethods - reachableMethods;
        double deadCodeRatio = totalMethods > 0
                ? ((double) deadCount / totalMethods) * 100.0
                : 0.0;

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("totalMethodCount", totalMethods);
        report.put("reachableMethodCount", reachableMethods);
        report.put("deadMethodCount", deadCount);
        report.put("deadCodeRatio", deadCodeRatio);
        report.put("deadMethods", deadMethods != null ? deadMethods : new ArrayList<>());
        report.put("reflectionTargets", reflectionTargets != null ? reflectionTargets : new ArrayList<>());

        String summary = String.format(
                "Total %d methods, %d reachable, %d dead (%.1f%%). %d reflection targets identified.",
                totalMethods, reachableMethods, deadCount, deadCodeRatio,
                reflectionTargets != null ? reflectionTargets.size() : 0
        );
        report.put("summary", summary);

        return report;
    }

    public static boolean isReflectionMethod(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        for (String pattern : REFLECTION_PATTERNS) {
            if (name.contains(pattern)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isDynamicLoadMethod(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        for (String pattern : DYNAMIC_LOAD_PATTERNS) {
            if (name.contains(pattern)) {
                return true;
            }
        }
        return false;
    }
}
