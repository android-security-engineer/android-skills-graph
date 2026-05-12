package com.codegraph.store;

import java.util.*;

public class ResourceReferenceAnalyzer {

    private static final Map<String, String> RESOURCE_PATTERNS = Map.of(
        "string", "R.string.",
        "layout", "R.layout.",
        "id", "R.id.",
        "drawable", "R.drawable.",
        "raw", "R.raw.",
        "xml", "R.xml.",
        "array", "R.array.",
        "bool", "R.bool.",
        "color", "R.color.",
        "dimen", "R.dimen."
    );

    private static final Set<String> SUSPICIOUS_KEYWORDS = Set.of(
        "secret", "hidden", "admin", "debug", "test", "backdoor",
        "password", "token", "key", "api_url", "server_url", "endpoint",
        "unlock", "premium", "license", "trial", "expire", "crack",
        "bypass", "root", "inject", "exploit", "shell", "command",
        "su ", "superuser", "magisk", "xposed", "frida"
    );

    public static List<Map<String, Object>> findResourceRefs(Set<String> nodeNames) {
        List<Map<String, Object>> resources = new ArrayList<>();
        Map<String, List<String>> refMap = new LinkedHashMap<>();

        for (String name : nodeNames) {
            for (Map.Entry<String, String> entry : RESOURCE_PATTERNS.entrySet()) {
                if (name.contains(entry.getValue())) {
                    String resourceKey = extractResourceKey(name, entry.getValue());
                    refMap.computeIfAbsent(resourceKey, k -> new ArrayList<>()).add(name);
                }
            }
            if (name.contains("@string/") || name.contains("@layout/")
                || name.contains("@drawable/")) {
                String type = name.contains("@string/") ? "string_ref"
                    : name.contains("@layout/") ? "layout_ref" : "drawable_ref";
                refMap.computeIfAbsent(type + ":" + name, k -> new ArrayList<>()).add(name);
            }
        }

        for (Map.Entry<String, List<String>> entry : refMap.entrySet()) {
            Map<String, Object> resource = new LinkedHashMap<>();
            String key = entry.getKey();
            resource.put("resourceKey", key);
            resource.put("refCount", entry.getValue().size());
            resource.put("referencedBy", entry.getValue().stream().limit(10).toList());
            resource.put("isSuspicious", isSuspicious(key));
            resources.add(resource);
        }

        resources.sort((a, b) -> Long.compare(
            (long) b.get("refCount"), (long) a.get("refCount")));
        return resources;
    }

    private static String extractResourceKey(String name, String prefix) {
        int idx = name.indexOf(prefix);
        if (idx < 0) return name;
        String remainder = name.substring(idx + prefix.length());
        int end = 0;
        while (end < remainder.length() && Character.isJavaIdentifierPart(remainder.charAt(end))) {
            end++;
        }
        return prefix + remainder.substring(0, end);
    }

    public static List<Map<String, Object>> findSuspicious(List<Map<String, Object>> resources) {
        List<Map<String, Object>> suspicious = new ArrayList<>();
        for (Map<String, Object> r : resources) {
            if (Boolean.TRUE.equals(r.get("isSuspicious"))) {
                suspicious.add(r);
            }
        }
        return suspicious;
    }

    private static boolean isSuspicious(String key) {
        String lower = key.toLowerCase();
        return SUSPICIOUS_KEYWORDS.stream().anyMatch(lower::contains);
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> resources,
            List<Map<String, Object>> suspicious) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalResources", resources.size());
        summary.put("suspiciousCount", suspicious.size());
        summary.put("summary", "Resource references: " + resources.size() +
            " unique resources, " + suspicious.size() + " suspicious");
        return summary;
    }
}
