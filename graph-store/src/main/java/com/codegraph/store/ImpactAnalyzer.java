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
