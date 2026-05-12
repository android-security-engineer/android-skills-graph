package com.codegraph.store;

import java.util.*;

public class SemanticDiffAnalyzer {

    public record SemanticChange(
        String category,
        String changeType,
        String itemName,
        String oldValue,
        String newValue,
        String impact
    ) {}

    public static List<SemanticChange> analyzePermissionChanges(
            Set<String> permsA, Set<String> permsB) {
        List<SemanticChange> changes = new ArrayList<>();
        Set<String> added = new LinkedHashSet<>(permsB);
        added.removeAll(permsA);
        Set<String> removed = new LinkedHashSet<>(permsA);
        removed.removeAll(permsB);

        for (String p : added) {
            changes.add(new SemanticChange("permission", "added", p, null, null, assessPermissionImpact(p)));
        }
        for (String p : removed) {
            changes.add(new SemanticChange("permission", "removed", p, null, null, "low"));
        }
        return changes;
    }

    public static List<SemanticChange> analyzeNetworkChanges(
            Set<String> urlsA, Set<String> urlsB) {
        List<SemanticChange> changes = new ArrayList<>();
        Set<String> added = new LinkedHashSet<>(urlsB);
        added.removeAll(urlsA);
        Set<String> removed = new LinkedHashSet<>(urlsA);
        removed.removeAll(urlsB);

        for (String url : added) {
            String impact = url.startsWith("http://") ? "high" : "medium";
            changes.add(new SemanticChange("network", "added", url, null, null, impact));
        }
        for (String url : removed) {
            changes.add(new SemanticChange("network", "removed", url, null, null, "low"));
        }
        return changes;
    }

    private static String assessPermissionImpact(String permission) {
        if (permission.contains("SMS") || permission.contains("CALL") ||
            permission.contains("CAMERA") || permission.contains("RECORD_AUDIO") ||
            permission.contains("LOCATION") || permission.contains("CONTACTS")) {
            return "high";
        }
        if (permission.contains("INTERNET") || permission.contains("NETWORK") ||
            permission.contains("WIFI") || permission.contains("BLUETOOTH")) {
            return "medium";
        }
        return "low";
    }

    public static Map<String, Object> buildDiffSummary(List<SemanticChange> changes) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalChanges", changes.size());
        long highImpact = changes.stream().filter(c -> "high".equals(c.impact())).count();
        long addedCount = changes.stream().filter(c -> "added".equals(c.changeType())).count();
        long removedCount = changes.stream().filter(c -> "removed".equals(c.changeType())).count();
        summary.put("highImpactChanges", highImpact);
        summary.put("addedCount", addedCount);
        summary.put("removedCount", removedCount);
        summary.put("summary", "Semantic diff: " + changes.size() + " change(s), " +
            highImpact + " high impact, " + addedCount + " added, " + removedCount + " removed");
        return summary;
    }
}
