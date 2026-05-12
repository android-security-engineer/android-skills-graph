package com.codegraph.store;

import java.util.*;

public class ManifestDeepAnalyzer {

    private static final Set<String> DANGEROUS_PERMISSIONS = Set.of(
        "READ_CONTACTS", "WRITE_CONTACTS", "READ_CALL_LOG", "WRITE_CALL_LOG",
        "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "READ_PHONE_STATE",
        "CALL_PHONE", "PROCESS_OUTGOING_CALLS", "CAMERA", "RECORD_AUDIO",
        "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION",
        "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
        "BODY_SENSORS", "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN",
        "READ_CALENDAR", "WRITE_CALENDAR"
    );

    public static List<Map<String, Object>> analyzeComponents(Set<String> nodeNames) {
        List<Map<String, Object>> components = new ArrayList<>();
        for (String name : nodeNames) {
            String compType = identifyComponentType(name);
            if (compType != null) {
                Map<String, Object> comp = new LinkedHashMap<>();
                comp.put("nodeName", name);
                comp.put("componentType", compType);
                comp.put("isExported", name.contains("exported") || name.contains("Exported"));
                comp.put("hasIntentFilter", name.contains("intent-filter") || name.contains("IntentFilter"));
                comp.put("risk", assessComponentRisk(compType, name));
                components.add(comp);
            }
        }
        return components;
    }

    public static List<Map<String, Object>> findPermissionGaps(Set<String> nodeNames) {
        List<Map<String, Object>> gaps = new ArrayList<>();
        Set<String> declared = new HashSet<>();
        Set<String> used = new HashSet<>();

        for (String name : nodeNames) {
            if (name.contains("uses-permission") || name.contains("USES_PERMISSION")) {
                for (String perm : DANGEROUS_PERMISSIONS) {
                    if (name.contains(perm)) declared.add(perm);
                }
            }
            if (name.contains("requestPermission") || name.contains("checkPermission")
                || name.contains("requirePermission") || name.contains("requiresPermission")) {
                for (String perm : DANGEROUS_PERMISSIONS) {
                    if (name.contains(perm)) used.add(perm);
                }
            }
        }

        Set<String> overDeclared = new LinkedHashSet<>(declared);
        overDeclared.removeAll(used);
        Set<String> underDeclared = new LinkedHashSet<>(used);
        underDeclared.removeAll(declared);

        if (!overDeclared.isEmpty()) {
            Map<String, Object> gap = new LinkedHashMap<>();
            gap.put("type", "over_declared");
            gap.put("permissions", new ArrayList<>(overDeclared));
            gap.put("description", "Permissions declared but not found in code checks: " + overDeclared);
            gap.put("risk", "low");
            gaps.add(gap);
        }
        if (!underDeclared.isEmpty()) {
            Map<String, Object> gap = new LinkedHashMap<>();
            gap.put("type", "under_declared");
            gap.put("permissions", new ArrayList<>(underDeclared));
            gap.put("description", "Permissions used in code but not declared in manifest: " + underDeclared);
            gap.put("risk", "high");
            gaps.add(gap);
        }
        return gaps;
    }

    public static List<Map<String, Object>> findTaskAffinityIssues(Set<String> nodeNames) {
        List<Map<String, Object>> issues = new ArrayList<>();
        for (String name : nodeNames) {
            if (name.contains("taskAffinity") || name.contains("task_affinity")) {
                Map<String, Object> issue = new LinkedHashMap<>();
                issue.put("nodeName", name);
                issue.put("type", "task_affinity");
                issue.put("risk", name.contains("singleTask") || name.contains("singleInstance")
                    ? "medium" : "low");
                issue.put("description", "Custom task affinity detected — may allow task hijacking");
                issues.add(issue);
            }
        }
        return issues;
    }

    private static String identifyComponentType(String name) {
        if (name.contains("Activity") && !name.contains("FragmentActivity")) return "Activity";
        if (name.contains("Service")) return "Service";
        if (name.contains("Receiver") || name.contains("BroadcastReceiver")) return "Receiver";
        if (name.contains("ContentProvider") || name.contains("Provider")) return "Provider";
        return null;
    }

    private static String assessComponentRisk(String type, String name) {
        if (name.contains("exported") && name.contains("true")) return "high";
        if (type.equals("Receiver") && name.contains("BOOT_COMPLETED")) return "medium";
        if (type.equals("Provider") && name.contains("grantUriPermissions")) return "high";
        return "low";
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> components,
            List<Map<String, Object>> gaps, List<Map<String, Object>> affinityIssues) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("componentCount", components.size());
        long highRisk = components.stream()
            .filter(c -> "high".equals(c.get("risk"))).count();
        summary.put("highRiskComponents", highRisk);
        summary.put("permissionGaps", gaps.size());
        summary.put("taskAffinityIssues", affinityIssues.size());
        summary.put("summary", "Manifest analysis: " + components.size() +
            " component(s), " + highRisk + " high-risk, " +
            gaps.size() + " permission gap(s), " +
            affinityIssues.size() + " task affinity issue(s)");
        return summary;
    }
}
