package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class StringIntelligenceAnalyzer {

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+");
    private static final Pattern IP_PATTERN = Pattern.compile("\\b(\\d{1,3}\\.){3}\\d{1,3}\\b");
    private static final Pattern PATH_PATTERN = Pattern.compile("(/+[\\w\\-.]+)+");
    private static final Pattern BASE64_PATTERN = Pattern.compile("^[A-Za-z0-9+/]{20,}={0,2}$");
    private static final Pattern CLASS_NAME_PATTERN = Pattern.compile("[A-Z][a-zA-Z0-9]*(\\.[A-Z][a-zA-Z0-9]*)+");
    private static final Pattern HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{16,}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}");

    private static final Set<String> CREDENTIAL_KEYWORDS = Set.of(
        "password", "passwd", "pwd", "secret", "token", "api_key", "apikey",
        "private_key", "access_key", "auth", "credential", "bearer"
    );

    private static final Set<String> CONFIG_KEYWORDS = Set.of(
        "host", "port", "timeout", "retry", "max", "min", "debug", "log_level",
        "base_url", "endpoint", "server", "database", "cache"
    );

    public static String classifyString(String value) {
        if (value == null || value.trim().isEmpty()) return "empty";
        String trimmed = value.trim();

        if (URL_PATTERN.matcher(trimmed).find()) return "url";
        if (IP_PATTERN.matcher(trimmed).find() && !trimmed.contains(" ")) return "ip_address";
        if (EMAIL_PATTERN.matcher(trimmed).find()) return "email";
        if (HEX_PATTERN.matcher(trimmed).matches()) return "hex_encoded";
        if (BASE64_PATTERN.matcher(trimmed).matches()) return "base64";
        if (CLASS_NAME_PATTERN.matcher(trimmed).find()) return "class_name";
        if (trimmed.startsWith("/") && PATH_PATTERN.matcher(trimmed).find()) return "file_path";
        if (trimmed.endsWith(".xml") || trimmed.endsWith(".json") || trimmed.endsWith(".properties")) return "config_file";

        String lower = trimmed.toLowerCase();
        for (String kw : CREDENTIAL_KEYWORDS) {
            if (lower.contains(kw)) return "credential";
        }
        for (String kw : CONFIG_KEYWORDS) {
            if (lower.startsWith(kw + "=") || lower.startsWith(kw + ":") || lower.startsWith(kw + " ")) return "config_key";
        }
        if (trimmed.length() > 50) return "long_text";
        return "general";
    }

    public static String assessRisk(String category, String value) {
        return switch (category) {
            case "credential" -> "critical";
            case "url" -> value.startsWith("https://") ? "low" : "high";
            case "ip_address" -> "medium";
            case "base64", "hex_encoded" -> "medium";
            case "email" -> "low";
            default -> "info";
        };
    }

    public static Map<String, Object> buildStringSummary(List<Map<String, Object>> classifiedStrings) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalClassified", classifiedStrings.size());
        Map<String, Long> byCategory = new LinkedHashMap<>();
        long criticalCount = 0;
        for (Map<String, Object> s : classifiedStrings) {
            byCategory.merge(String.valueOf(s.get("category")), 1L, Long::sum);
            if ("critical".equals(s.get("risk"))) criticalCount++;
        }
        summary.put("categoryCounts", byCategory);
        summary.put("criticalStrings", criticalCount);
        summary.put("summary", "String intelligence: " + classifiedStrings.size() +
            " strings classified into " + byCategory.size() + " categories, " +
            criticalCount + " critical");
        return summary;
    }
}
