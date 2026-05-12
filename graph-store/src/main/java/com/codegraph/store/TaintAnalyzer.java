package com.codegraph.store;

import java.util.*;

/**
 * Taint analysis engine for Android APK reverse engineering.
 * Classifies methods as Sources (untrusted data inputs) or Sinks (dangerous operations),
 * and assesses flow severity when data travels from source to sink.
 * Operates on CodeNode data maps — no Neo4j queries.
 */
public class TaintAnalyzer {

    private static final Map<String, String> TAINT_SOURCES = Map.ofEntries(
            Map.entry("getIntent", "intent_input"),
            Map.entry("getStringExtra", "intent_input"),
            Map.entry("getIntExtra", "intent_input"),
            Map.entry("getBooleanExtra", "intent_input"),
            Map.entry("getBundleExtra", "intent_input"),
            Map.entry("getParcelableExtra", "intent_input"),
            Map.entry("getSerializableExtra", "intent_input"),
            Map.entry("getText", "user_input"),
            Map.entry("getString", "shared_prefs"),
            Map.entry("getInt", "shared_prefs"),
            Map.entry("getFloat", "shared_prefs"),
            Map.entry("getLong", "shared_prefs"),
            Map.entry("query", "database"),
            Map.entry("rawQuery", "database"),
            Map.entry("getInputStream", "network_response"),
            Map.entry("body", "network_response"),
            Map.entry("readLine", "file_input"),
            Map.entry("read", "file_input")
    );

    private static final Map<String, String> TAINT_SINKS = Map.ofEntries(
            Map.entry("exec", "command_exec"),
            Map.entry("write", "file_write"),
            Map.entry("createNewFile", "file_write"),
            Map.entry("setRequestProperty", "network_send"),
            Map.entry("openConnection", "network_send"),
            Map.entry("enqueue", "network_send"),
            Map.entry("doFinal", "crypto"),
            Map.entry("insert", "database_write"),
            Map.entry("execSQL", "database_write"),
            Map.entry("delete", "database_write"),
            Map.entry("update", "database_write"),
            Map.entry("Log.d", "log_leak"),
            Map.entry("Log.i", "log_leak"),
            Map.entry("Log.e", "log_leak"),
            Map.entry("Log.w", "log_leak"),
            Map.entry("Log.v", "log_leak")
    );

    private static final Map<String, String> SINK_SEVERITY = Map.of(
            "command_exec", "critical",
            "file_write", "high",
            "network_send", "high",
            "crypto", "high",
            "database_write", "medium",
            "log_leak", "low"
    );

    /**
     * Identifies source methods from a list of CodeNode maps.
     * Filters nodes whose name matches a known taint source pattern.
     *
     * @param nodes list of CodeNode maps, each expected to have "name" and "id" keys
     * @return list of identified sources with category information
     */
    public static List<Map<String, Object>> identifySources(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> sources = new ArrayList<>();
        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String category = matchSource(name, String.valueOf(node.getOrDefault("type", "")));
            if (category != null) {
                Map<String, Object> source = new LinkedHashMap<>();
                source.put("nodeId", node.getOrDefault("id", ""));
                source.put("nodeName", name);
                source.put("nodeType", node.getOrDefault("type", ""));
                source.put("sourceCategory", category);
                sources.add(source);
            }
        }
        return sources;
    }

    /**
     * Identifies sink methods from a list of CodeNode maps.
     * Filters nodes whose name matches a known taint sink pattern
     * and assigns severity level based on sink category.
     *
     * @param nodes list of CodeNode maps, each expected to have "name" and "id" keys
     * @return list of identified sinks with category and severity information
     */
    public static List<Map<String, Object>> identifySinks(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> sinks = new ArrayList<>();
        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String category = matchSink(name);
            if (category != null) {
                Map<String, Object> sink = new LinkedHashMap<>();
                sink.put("nodeId", node.getOrDefault("id", ""));
                sink.put("nodeName", name);
                sink.put("nodeType", node.getOrDefault("type", ""));
                sink.put("sinkCategory", category);
                sink.put("severity", SINK_SEVERITY.getOrDefault(category, "low"));
                sinks.add(sink);
            }
        }
        return sinks;
    }

    /**
     * Assesses the severity of a taint flow from source to sink.
     * Uses the combination of source and sink categories to determine overall risk.
     *
     * @param sourceCategory the category of the taint source
     * @param sinkCategory   the category of the taint sink
     * @return severity level: critical, high, medium, or low
     */
    public static String assessFlowSeverity(String sourceCategory, String sinkCategory) {
        // Command execution sinks are always critical regardless of source
        if ("command_exec".equals(sinkCategory)) {
            return "critical";
        }
        // Intent data flowing to file/network/crypto is high risk
        if ("intent_input".equals(sourceCategory)) {
            if ("file_write".equals(sinkCategory) || "network_send".equals(sinkCategory)
                    || "crypto".equals(sinkCategory)) {
                return "high";
            }
            if ("database_write".equals(sinkCategory)) {
                return "medium";
            }
            return "low";
        }
        // User input to sensitive sinks is high risk
        if ("user_input".equals(sourceCategory)) {
            if ("file_write".equals(sinkCategory) || "network_send".equals(sinkCategory)
                    || "crypto".equals(sinkCategory) || "command_exec".equals(sinkCategory)) {
                return "high";
            }
            return "medium";
        }
        // Network/file data to command execution is critical (already handled above)
        // Network response to other sensitive sinks
        if ("network_response".equals(sourceCategory) || "file_input".equals(sourceCategory)) {
            if ("command_exec".equals(sinkCategory)) {
                return "critical";
            }
            if ("file_write".equals(sinkCategory) || "network_send".equals(sinkCategory)
                    || "crypto".equals(sinkCategory)) {
                return "high";
            }
            return "medium";
        }
        // Database or shared_prefs sources
        if ("database".equals(sourceCategory) || "shared_prefs".equals(sourceCategory)) {
            if ("log_leak".equals(sinkCategory)) {
                return "low";
            }
            return "medium";
        }
        // Default: use sink severity as baseline
        return SINK_SEVERITY.getOrDefault(sinkCategory, "low");
    }

    /**
     * Generates a summary of taint analysis results.
     *
     * @param sources identified source nodes
     * @param sinks   identified sink nodes
     * @return summary map with counts, categories, and worst-case severity
     */
    public static Map<String, Object> generateSummary(List<Map<String, Object>> sources, List<Map<String, Object>> sinks) {
        // Collect unique source categories
        Set<String> sourceCategories = new LinkedHashSet<>();
        for (Map<String, Object> source : sources) {
            sourceCategories.add(String.valueOf(source.get("sourceCategory")));
        }

        // Collect unique sink categories with severity tracking
        Set<String> sinkCategories = new LinkedHashSet<>();
        String worstSeverity = "low";
        for (Map<String, Object> sink : sinks) {
            String category = String.valueOf(sink.get("sinkCategory"));
            sinkCategories.add(category);
            String severity = String.valueOf(sink.getOrDefault("severity", "low"));
            worstSeverity = worseSeverity(worstSeverity, severity);
        }

        // Calculate worst flow severity across all source-sink combos
        String worstFlowSeverity = "low";
        for (Map<String, Object> source : sources) {
            String srcCat = String.valueOf(source.get("sourceCategory"));
            for (Map<String, Object> sink : sinks) {
                String snkCat = String.valueOf(sink.get("sinkCategory"));
                String flowSeverity = assessFlowSeverity(srcCat, snkCat);
                worstFlowSeverity = worseSeverity(worstFlowSeverity, flowSeverity);
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("sourceCount", sources.size());
        summary.put("sinkCount", sinks.size());
        summary.put("sourceCategories", new ArrayList<>(sourceCategories));
        summary.put("sinkCategories", new ArrayList<>(sinkCategories));
        summary.put("worstSinkSeverity", worstSeverity);
        summary.put("worstFlowSeverity", worstFlowSeverity);
        summary.put("hasCriticalFlow", "critical".equals(worstFlowSeverity));
        summary.put("hasHighFlow", "critical".equals(worstFlowSeverity) || "high".equals(worstFlowSeverity));
        return summary;
    }

    /**
     * Matches a node name against known source patterns.
     * Handles substring matching (e.g., "getIntent()" matches "getIntent").
     * Special case: "toString" only matches when node type is SmaliMethod.
     */
    private static String matchSource(String name, String nodeType) {
        // Extract method name before parenthesis if present
        String methodName = extractMethodName(name);

        // Direct match
        String category = TAINT_SOURCES.get(methodName);
        if (category != null) {
            return category;
        }

        // Substring match for compound method names (e.g., "Intent.getStringExtra")
        for (var entry : TAINT_SOURCES.entrySet()) {
            if (methodName.endsWith(entry.getKey()) || name.contains(entry.getKey())) {
                return entry.getValue();
            }
        }

        // Special case: toString is too generic, only match for SmaliMethod nodes
        if ("SmaliMethod".equals(nodeType) && "toString".equals(methodName)) {
            return "user_input";
        }

        return null;
    }

    /**
     * Matches a node name against known sink patterns.
     */
    private static String matchSink(String name) {
        String methodName = extractMethodName(name);

        // Direct match
        String category = TAINT_SINKS.get(methodName);
        if (category != null) {
            return category;
        }

        // Substring match for compound method names
        for (var entry : TAINT_SINKS.entrySet()) {
            if (methodName.endsWith(entry.getKey()) || name.contains(entry.getKey())) {
                return entry.getValue();
            }
        }

        return null;
    }

    /**
     * Extracts the method name from a full method reference.
     * Strips class prefix and parameter signature.
     * Example: "Lcom/example/MyClass;->getStringExtra(Ljava/lang/String;)Ljava/lang/String;"
     * returns "getStringExtra"
     */
    private static String extractMethodName(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        // Handle Smali-style references: Class;->method(
        int arrow = name.indexOf("->");
        if (arrow >= 0) {
            String afterArrow = name.substring(arrow + 2);
            int paren = afterArrow.indexOf('(');
            if (paren >= 0) {
                return afterArrow.substring(0, paren);
            }
            return afterArrow;
        }
        // Handle regular method signatures: methodName(params)
        int paren = name.indexOf('(');
        if (paren >= 0) {
            return name.substring(0, paren);
        }
        return name;
    }

    /**
     * Returns the worse of two severity levels.
     * Order: critical > high > medium > low
     */
    private static String worseSeverity(String current, String candidate) {
        return severityRank(candidate) > severityRank(current) ? candidate : current;
    }

    private static int severityRank(String severity) {
        return switch (severity) {
            case "critical" -> 4;
            case "high" -> 3;
            case "medium" -> 2;
            case "low" -> 1;
            default -> 0;
        };
    }
}
