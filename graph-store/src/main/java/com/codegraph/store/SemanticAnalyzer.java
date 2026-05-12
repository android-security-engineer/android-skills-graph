package com.codegraph.store;

import java.util.*;

public class SemanticAnalyzer {

    private static final Map<String, String> NAME_RULES = new LinkedHashMap<>();
    private static final Set<String> HIGH_RISK_ROLES = Set.of("crypto_operation", "dynamic_loading", "command_execution");
    private static final Set<String> MEDIUM_RISK_ROLES = Set.of("network_io", "reflection", "file_io");

    static {
        put("onCreate", "lifecycle");
        put("onStart", "lifecycle");
        put("onResume", "lifecycle");
        put("onPause", "lifecycle");
        put("onStop", "lifecycle");
        put("onDestroy", "lifecycle");

        put("onClick", "user_action");
        put("onItemClick", "user_action");
        put("onLongClick", "user_action");
        put("onTouch", "user_action");

        put("Cipher", "crypto_operation");
        put("doFinal", "crypto_operation");
        put("SecretKey", "crypto_operation");
        put("MessageDigest", "crypto_operation");
        put("SecretKeySpec", "crypto_operation");
        put("IvParameterSpec", "crypto_operation");
        put("KeyGenerator", "crypto_operation");
        put("encrypt", "crypto_operation");
        put("decrypt", "crypto_operation");

        put("HttpURLConnection", "network_io");
        put("openConnection", "network_io");
        put("OkHttpClient", "network_io");
        put("Request.Builder", "network_io");

        put("FileInputStream", "file_io");
        put("FileOutputStream", "file_io");
        put("BufferedReader", "file_io");
        put("BufferedWriter", "file_io");
        put("readFile", "file_io");
        put("writeFile", "file_io");

        put("SharedPreferences", "data_storage");
        put("SQLiteDatabase", "data_storage");
        put("openOrCreateDatabase", "data_storage");

        put("forName", "reflection");
        put("getDeclaredMethod", "reflection");
        put("getDeclaredField", "reflection");
        put("setAccessible", "reflection");

        put("DexClassLoader", "dynamic_loading");
        put("PathClassLoader", "dynamic_loading");
        put("loadClass", "dynamic_loading");
        put("loadLibrary", "dynamic_loading");
        put("System.load", "dynamic_loading");

        put("Runtime.exec", "command_execution");
        put("ProcessBuilder", "command_execution");
        put("getRuntime", "command_execution");

        put("String.format", "string_operation");
        put("StringBuilder", "string_operation");
        put("split", "string_operation");

        put("instanceof", "type_check");
        put("getClass", "type_check");
        put("getSimpleName", "type_check");
    }

    private static void put(String pattern, String role) {
        NAME_RULES.put(pattern, role);
    }

    public static List<Map<String, Object>> labelNodes(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> labeled = new ArrayList<>();
        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String type = String.valueOf(node.getOrDefault("type", ""));
            String role = determineRole(name, type);
            Map<String, Object> labeledNode = new LinkedHashMap<>();
            labeledNode.put("nodeId", node.getOrDefault("id", ""));
            labeledNode.put("nodeName", name);
            labeledNode.put("nodeType", type);
            labeledNode.put("role", role);
            labeled.add(labeledNode);
        }
        return labeled;
    }

    private static String determineRole(String name, String type) {
        for (var entry : NAME_RULES.entrySet()) {
            if (name.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        if ("SmaliClass".equals(type)) return "class_definition";
        if ("SmaliField".equals(type)) return "field_access";
        if ("StringConst".equals(type)) return "string_constant";
        return "method_call";
    }

    public static Set<String> collectTags(List<Map<String, Object>> labeledNodes) {
        Set<String> tags = new LinkedHashSet<>();
        for (Map<String, Object> node : labeledNodes) {
            tags.add(String.valueOf(node.get("role")));
        }
        tags.remove("method_call");
        tags.remove("class_definition");
        tags.remove("field_access");
        tags.remove("string_constant");
        return tags;
    }

    public static String assessRisk(List<Map<String, Object>> labeledNodes) {
        Set<String> roles = new HashSet<>();
        for (Map<String, Object> node : labeledNodes) {
            roles.add(String.valueOf(node.get("role")));
        }
        for (String high : HIGH_RISK_ROLES) {
            if (roles.contains(high)) return "high";
        }
        for (String medium : MEDIUM_RISK_ROLES) {
            if (roles.contains(medium)) return "medium";
        }
        return "low";
    }
}
