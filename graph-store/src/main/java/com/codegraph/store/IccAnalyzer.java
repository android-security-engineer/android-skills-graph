package com.codegraph.store;

import java.util.*;

/**
 * Inter-Component Communication (ICC) analyzer for Android APK reverse engineering.
 * Classifies ICC method calls, detects intent targets, extracts extra keys,
 * and builds structured ICC summaries.
 * Operates on CodeNode data maps — no Neo4j queries.
 */
public class IccAnalyzer {

    private static final Map<String, String> ICC_METHODS = Map.ofEntries(
            Map.entry("startActivity", "Activity"),
            Map.entry("startActivityForResult", "Activity"),
            Map.entry("setResult", "Activity"),
            Map.entry("startService", "Service"),
            Map.entry("startForegroundService", "Service"),
            Map.entry("bindService", "Service"),
            Map.entry("sendBroadcast", "BroadcastReceiver"),
            Map.entry("sendOrderedBroadcast", "BroadcastReceiver")
    );

    private static final Set<String> KNOWN_ACTIONS = Set.of(
            "android.intent.action.MAIN",
            "android.intent.action.VIEW",
            "android.intent.action.SEND",
            "android.intent.action.SENDTO",
            "android.intent.action.DIAL",
            "android.intent.action.CALL",
            "android.intent.action.EDIT",
            "android.intent.action.PICK",
            "android.intent.action.GET_CONTENT",
            "android.intent.action.INSTALL_PACKAGE",
            "android.intent.action.UNINSTALL_PACKAGE",
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.SCREEN_ON",
            "android.intent.action.SCREEN_OFF",
            "android.intent.action.BATTERY_CHANGED",
            "android.intent.action.ACTION_SHUTDOWN",
            "android.intent.action.WALLPAPER_CHANGED",
            "android.intent.action.PACKAGE_ADDED",
            "android.intent.action.PACKAGE_REMOVED",
            "android.intent.action.PACKAGE_REPLACED",
            "android.intent.action.NEW_OUTGOING_CALL",
            "android.intent.action.PHONE_STATE",
            "android.intent.action.SMS_RECEIVED",
            "android.intent.action.AIRPLANE_MODE",
            "android.intent.action.CONFIGURATION_CHANGED",
            "android.net.conn.CONNECTIVITY_CHANGE",
            "android.intent.action.MY_PACKAGE_REPLACED",
            "android.intent.action.QUICKBOOT_POWERON"
    );

    /**
     * Classifies an intent target based on its value.
     * Explicit intents contain a fully qualified class name (contains dots and no slashes,
     * or a package-like pattern). Implicit intents use action strings or URI schemes.
     *
     * @param value the intent target value (class name, action string, or URI)
     * @return "explicit", "implicit", or "unknown"
     */
    public static String classifyIntentTarget(String value) {
        if (value == null || value.isEmpty()) {
            return "unknown";
        }
        String trimmed = value.trim();

        // Explicit: fully qualified class name pattern (e.g., com.example.MyActivity)
        // Must contain at least one dot and a capital letter after a dot, no action prefix
        if (!trimmed.startsWith("android.intent.action.")
                && !trimmed.startsWith("android.net.conn.")
                && !trimmed.contains("://")
                && !trimmed.contains("/")
                && trimmed.contains(".")) {
            // Check for class-like pattern: at least one segment starts with uppercase
            String[] parts = trimmed.split("\\.");
            if (parts.length >= 2) {
                String lastPart = parts[parts.length - 1];
                if (!lastPart.isEmpty() && Character.isUpperCase(lastPart.charAt(0))) {
                    return "explicit";
                }
            }
        }

        // Implicit: known action strings
        if (KNOWN_ACTIONS.contains(trimmed)) {
            return "implicit";
        }
        // Implicit: custom action strings (contain "action" keyword)
        if (trimmed.toLowerCase().contains("action")) {
            return "implicit";
        }
        // Implicit: URI scheme patterns
        if (trimmed.contains("://") || trimmed.startsWith("content://")
                || trimmed.startsWith("file://") || trimmed.startsWith("tel:")
                || trimmed.startsWith("mailto:") || trimmed.startsWith("geo:")
                || trimmed.startsWith("sms:")) {
            return "implicit";
        }

        return "unknown";
    }

    /**
     * Extracts putExtra key names from string reference maps.
     * Looks for string values that appear as keys in putExtra() calls.
     * Typically these are short, descriptive strings used as bundle keys.
     *
     * @param stringRefs list of string reference CodeNode maps with "value" or "name" keys
     * @return list of potential extra key names
     */
    public static List<String> extractExtraKeys(List<Map<String, Object>> stringRefs) {
        List<String> extraKeys = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (Map<String, Object> ref : stringRefs) {
            String value = String.valueOf(ref.getOrDefault("value",
                    ref.getOrDefault("name", "")));
            if (value == null || value.isEmpty() || "null".equals(value)) {
                continue;
            }

            // putExtra keys typically follow patterns:
            // - Prefixed with package name (com.example.KEY)
            // - Prefixed with "extra_" or "key_"
            // - All uppercase with underscores (EXTRA_KEY_NAME)
            // - Lowercase with dots as separators
            if (isLikelyExtraKey(value) && !seen.contains(value)) {
                seen.add(value);
                extraKeys.add(value);
            }
        }
        return extraKeys;
    }

    /**
     * Builds a structured ICC summary from flow and exported component data.
     *
     * @param flows              list of ICC flow CodeNode maps (method calls)
     * @param exportedComponents list of exported component CodeNode maps
     * @return structured summary map with flow analysis and component exposure info
     */
    public static Map<String, Object> buildIccSummary(
            List<Map<String, Object>> flows,
            List<Map<String, Object>> exportedComponents) {

        // Classify flows by target component type
        Map<String, Integer> componentTypeCounts = new LinkedHashMap<>();
        List<Map<String, Object>> flowDetails = new ArrayList<>();
        int explicitCount = 0;
        int implicitCount = 0;

        for (Map<String, Object> flow : flows) {
            String name = String.valueOf(flow.getOrDefault("name", ""));
            String componentType = classifyIccMethod(name);

            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("nodeName", name);
            detail.put("nodeId", flow.getOrDefault("id", ""));
            detail.put("componentType", componentType);

            // Try to classify intent target from flow data
            String targetValue = String.valueOf(flow.getOrDefault("target", ""));
            String targetClassification = classifyIntentTarget(targetValue);
            detail.put("intentTarget", targetValue);
            detail.put("intentType", targetClassification);

            flowDetails.add(detail);

            // Track component type counts
            if (!"unknown".equals(componentType)) {
                componentTypeCounts.merge(componentType, 1, Integer::sum);
            }

            // Track explicit vs implicit counts
            if ("explicit".equals(targetClassification)) {
                explicitCount++;
            } else if ("implicit".equals(targetClassification)) {
                implicitCount++;
            }
        }

        // Classify exported components
        List<Map<String, Object>> exportedDetails = new ArrayList<>();
        Map<String, Integer> exportedTypeCounts = new LinkedHashMap<>();
        for (Map<String, Object> component : exportedComponents) {
            String name = String.valueOf(component.getOrDefault("name", ""));
            String analysisValue = HierarchyAnalyzer.assessAnalysisValue(name);

            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("nodeName", name);
            detail.put("nodeId", component.getOrDefault("id", ""));
            detail.put("analysisValue", analysisValue);
            exportedDetails.add(detail);

            // Count by component type
            for (String compType : Set.of("Activity", "Service", "Receiver", "Provider")) {
                if (name.contains(compType)) {
                    exportedTypeCounts.merge(compType, 1, Integer::sum);
                    break;
                }
            }
        }

        // Build summary
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalFlows", flows.size());
        summary.put("flowDetails", flowDetails);
        summary.put("componentTypeCounts", componentTypeCounts);
        summary.put("explicitIntentCount", explicitCount);
        summary.put("implicitIntentCount", implicitCount);
        summary.put("totalExportedComponents", exportedComponents.size());
        summary.put("exportedDetails", exportedDetails);
        summary.put("exportedTypeCounts", exportedTypeCounts);

        // Risk assessment: many implicit intents + many exported components = higher risk
        String iccRisk;
        if (implicitCount >= 3 && exportedComponents.size() >= 3) {
            iccRisk = "high";
        } else if (implicitCount >= 2 || exportedComponents.size() >= 2) {
            iccRisk = "medium";
        } else if (flows.isEmpty() && exportedComponents.isEmpty()) {
            iccRisk = "none";
        } else {
            iccRisk = "low";
        }
        summary.put("iccRisk", iccRisk);

        return summary;
    }

    /**
     * Public API for GraphRepository: returns the Android component type
     * targeted by the given ICC method name.
     *
     * @param methodName the method name (may include class prefix or parameter signature)
     * @return component type: "Activity", "Service", "BroadcastReceiver", or "unknown"
     */
    public static String getComponentType(String methodName) {
        return classifyIccMethod(methodName);
    }

    /**
     * Classifies an ICC method call by matching its name against known ICC methods.
     */
    private static String classifyIccMethod(String methodName) {
        String base = extractBaseName(methodName);
        for (var entry : ICC_METHODS.entrySet()) {
            if (base.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return "unknown";
    }

    /**
     * Checks whether a string value looks like a putExtra key.
     */
    private static boolean isLikelyExtraKey(String value) {
        // All uppercase with underscores (e.g., EXTRA_DEVICE_ADDRESS)
        if (value.toUpperCase().equals(value) && value.contains("_") && value.length() >= 3) {
            return true;
        }
        // Prefixed patterns
        if (value.startsWith("extra_") || value.startsWith("key_") || value.startsWith("EXTRA_")) {
            return true;
        }
        // Package-prefixed keys (e.g., com.example.extra.MY_KEY)
        if (value.contains(".") && value.length() > 5) {
            String[] parts = value.split("\\.");
            if (parts.length >= 3) {
                String lastPart = parts[parts.length - 1];
                if (!lastPart.isEmpty() && (lastPart.toUpperCase().equals(lastPart) || lastPart.startsWith("extra"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Extracts the base method name from a potentially full method reference.
     */
    private static String extractBaseName(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        // Handle Smali-style: Class;->method(
        int arrow = name.indexOf("->");
        if (arrow >= 0) {
            String afterArrow = name.substring(arrow + 2);
            int paren = afterArrow.indexOf('(');
            if (paren >= 0) {
                return afterArrow.substring(0, paren);
            }
            return afterArrow;
        }
        // Handle regular: method(params)
        int paren = name.indexOf('(');
        if (paren >= 0) {
            return name.substring(0, paren);
        }
        return name;
    }
}
