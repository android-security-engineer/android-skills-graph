package com.codegraph.store;

import java.util.*;

/**
 * Class hierarchy analyzer for Android APK reverse engineering.
 * Assesses analysis value of classes, detects method overrides,
 * and builds structured hierarchy summaries.
 * Operates on CodeNode data maps — no Neo4j queries.
 */
public class HierarchyAnalyzer {

    private static final Set<String> HIGH_VALUE_COMPONENTS = Set.of(
            "Activity", "Fragment", "Service", "Receiver"
    );

    private static final Set<String> MEDIUM_VALUE_COMPONENTS = Set.of(
            "View", "Adapter", "Listener", "Callback", "Provider"
    );

    /**
     * Assesses the analysis value of a class based on Android component patterns.
     * Classes matching Activity, Fragment, Service, or Receiver patterns are high value.
     * Classes matching View, Adapter, Listener, Callback, or Provider patterns are medium value.
     * All other classes are considered low analysis value.
     *
     * @param className the fully qualified or simple class name to assess
     * @return "high", "medium", or "low"
     */
    public static String assessAnalysisValue(String className) {
        if (className == null || className.isEmpty()) {
            return "low";
        }
        for (String component : HIGH_VALUE_COMPONENTS) {
            if (className.contains(component)) {
                return "high";
            }
        }
        for (String component : MEDIUM_VALUE_COMPONENTS) {
            if (className.contains(component)) {
                return "medium";
            }
        }
        return "low";
    }

    /**
     * Determines whether two method signatures represent a potential override.
     * Compares method names by stripping parameter signatures (text before parenthesis).
     *
     * @param methodName1 first method signature (e.g., "onCreate(Bundle)")
     * @param methodName2 second method signature (e.g., "onCreate(Bundle)")
     * @return true if the base method names (before parenthesis) are equal
     */
    public static boolean isPotentialOverride(String methodName1, String methodName2) {
        if (methodName1 == null || methodName2 == null) {
            return false;
        }
        String base1 = extractBaseName(methodName1);
        String base2 = extractBaseName(methodName2);
        return base1.equals(base2);
    }

    /**
     * Builds a structured hierarchy summary from supertype, subtype, interface,
     * and implementor data.
     *
     * @param supertypes   list of superclass CodeNode maps
     * @param subtypes     list of subclass CodeNode maps
     * @param interfaces   list of interface CodeNode maps
     * @param implementors list of implementor CodeNode maps
     * @return structured summary map with counts and analysis value assessment
     */
    public static List<Map<String, Object>> buildHierarchySummary(
            List<Map<String, Object>> supertypes,
            List<Map<String, Object>> subtypes,
            List<Map<String, Object>> interfaces,
            List<Map<String, Object>> implementors) {

        List<Map<String, Object>> summary = new ArrayList<>();

        // Supertypes section
        Map<String, Object> supertypesEntry = new LinkedHashMap<>();
        supertypesEntry.put("relationship", "supertypes");
        supertypesEntry.put("count", supertypes.size());
        List<Map<String, Object>> supertypesAnalyzed = new ArrayList<>();
        for (Map<String, Object> supertype : supertypes) {
            Map<String, Object> entry = new LinkedHashMap<>();
            String name = String.valueOf(supertype.getOrDefault("name", ""));
            entry.put("name", name);
            entry.put("analysisValue", assessAnalysisValue(name));
            supertypesAnalyzed.add(entry);
        }
        supertypesEntry.put("entries", supertypesAnalyzed);
        summary.add(supertypesEntry);

        // Subtypes section
        Map<String, Object> subtypesEntry = new LinkedHashMap<>();
        subtypesEntry.put("relationship", "subtypes");
        subtypesEntry.put("count", subtypes.size());
        List<Map<String, Object>> subtypesAnalyzed = new ArrayList<>();
        for (Map<String, Object> subtype : subtypes) {
            Map<String, Object> entry = new LinkedHashMap<>();
            String name = String.valueOf(subtype.getOrDefault("name", ""));
            entry.put("name", name);
            entry.put("analysisValue", assessAnalysisValue(name));
            subtypesAnalyzed.add(entry);
        }
        subtypesEntry.put("entries", subtypesAnalyzed);
        summary.add(subtypesEntry);

        // Interfaces section
        Map<String, Object> interfacesEntry = new LinkedHashMap<>();
        interfacesEntry.put("relationship", "interfaces");
        interfacesEntry.put("count", interfaces.size());
        List<Map<String, Object>> interfacesAnalyzed = new ArrayList<>();
        for (Map<String, Object> iface : interfaces) {
            Map<String, Object> entry = new LinkedHashMap<>();
            String name = String.valueOf(iface.getOrDefault("name", ""));
            entry.put("name", name);
            entry.put("analysisValue", assessAnalysisValue(name));
            interfacesAnalyzed.add(entry);
        }
        interfacesEntry.put("entries", interfacesAnalyzed);
        summary.add(interfacesEntry);

        // Implementors section
        Map<String, Object> implementorsEntry = new LinkedHashMap<>();
        implementorsEntry.put("relationship", "implementors");
        implementorsEntry.put("count", implementors.size());
        List<Map<String, Object>> implementorsAnalyzed = new ArrayList<>();
        for (Map<String, Object> implementor : implementors) {
            Map<String, Object> entry = new LinkedHashMap<>();
            String name = String.valueOf(implementor.getOrDefault("name", ""));
            entry.put("name", name);
            entry.put("analysisValue", assessAnalysisValue(name));
            implementorsAnalyzed.add(entry);
        }
        implementorsEntry.put("entries", implementorsAnalyzed);
        summary.add(implementorsEntry);

        return summary;
    }

    /**
     * Extracts the base method name from a signature by stripping everything
     * at and after the first opening parenthesis.
     */
    private static String extractBaseName(String methodName) {
        int parenIndex = methodName.indexOf('(');
        if (parenIndex >= 0) {
            return methodName.substring(0, parenIndex);
        }
        // Handle Smali-style references: Class;->method(
        int arrow = methodName.indexOf("->");
        if (arrow >= 0) {
            String afterArrow = methodName.substring(arrow + 2);
            parenIndex = afterArrow.indexOf('(');
            if (parenIndex >= 0) {
                return afterArrow.substring(0, parenIndex);
            }
            return afterArrow;
        }
        return methodName;
    }
}
