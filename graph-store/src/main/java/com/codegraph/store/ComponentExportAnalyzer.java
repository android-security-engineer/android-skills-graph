package com.codegraph.store;

import java.util.*;

public class ComponentExportAnalyzer {

    private static final Map<String, String> COMPONENT_RISKS = Map.of(
        "Activity", "Unauthorized activity launch, UI spoofing, data exposure",
        "Service", "Unauthorized service binding, background execution abuse, data theft",
        "Provider", "SQL injection, path traversal, data leakage through content URIs",
        "Receiver", "Intent injection, data exfiltration, denial of service"
    );

    public static String detectComponentType(String name) {
        if (name.contains("Activity")) return "Activity";
        if (name.contains("Service")) return "Service";
        if (name.contains("Provider") || name.contains("ContentProvider")) return "Provider";
        if (name.contains("Receiver") || name.contains("BroadcastReceiver")) return "Receiver";
        return "Unknown";
    }

    public static String assessComponentRisk(String componentType, Map<String, Object> component) {
        boolean hasIntentFilter = Boolean.TRUE.equals(component.get("hasIntentFilter"));
        boolean hasPermission = component.get("permission") != null
            && !String.valueOf(component.get("permission")).isEmpty();

        if (!hasPermission && hasIntentFilter) return "high";
        if (!hasPermission) return "medium";
        if (hasPermission && hasIntentFilter) return "low";
        return "info";
    }

    public static List<String> identifyAttackVectors(String componentType, Map<String, Object> component) {
        List<String> vectors = new ArrayList<>();
        String risk = COMPONENT_RISKS.getOrDefault(componentType, "");
        if (!risk.isEmpty()) vectors.add(risk);

        String name = String.valueOf(component.getOrDefault("name", ""));
        if (name.contains("Login") || name.contains("Auth") || name.contains("Password")) {
            vectors.add("Authentication-related component — phishing or credential theft target");
        }
        if (name.contains("Web") || name.contains("Browser")) {
            vectors.add("Web-related component — XSS or URL manipulation risk");
        }
        if (name.contains("Payment") || name.contains("Checkout")) {
            vectors.add("Payment-related component — financial fraud target");
        }
        return vectors;
    }

    public static Map<String, Object> buildAttackSurfaceSummary(List<Map<String, Object>> components) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalExported", components.size());
        long highCount = components.stream()
            .filter(c -> "high".equals(c.get("riskLevel"))).count();
        long medCount = components.stream()
            .filter(c -> "medium".equals(c.get("riskLevel"))).count();
        Map<String, Long> byType = new LinkedHashMap<>();
        for (Map<String, Object> c : components) {
            byType.merge(String.valueOf(c.get("componentType")), 1L, Long::sum);
        }
        summary.put("highRiskCount", highCount);
        summary.put("mediumRiskCount", medCount);
        summary.put("componentTypeCounts", byType);
        summary.put("summary", "Attack surface: " + components.size() +
            " exported component(s), " + highCount + " high risk, " +
            byType.size() + " component types");
        return summary;
    }
}
