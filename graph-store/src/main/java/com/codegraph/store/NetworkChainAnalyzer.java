package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class NetworkChainAnalyzer {

    private static final Pattern URL_PATTERN = Pattern.compile(
        "https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+"
    );

    private static final Map<String, String> NETWORK_FRAMEWORKS = Map.ofEntries(
        Map.entry("OkHttpClient", "OkHttp"),
        Map.entry("Retrofit", "Retrofit"),
        Map.entry("HttpURLConnection", "HttpURLConnection"),
        Map.entry("Volley", "Volley"),
        Map.entry("AsyncHttpClient", "AsyncHttp"),
        Map.entry("FetchRequest", "Ktor")
    );

    private static final Set<String> SENSITIVE_PATTERNS = Set.of(
        "login", "auth", "token", "password", "credential",
        "api_key", "secret", "register", "signup", "payment",
        "checkout", "sms", "verify", "otp"
    );

    public static List<String> extractUrls(String text) {
        List<String> urls = new ArrayList<>();
        if (text == null) return urls;
        Matcher m = URL_PATTERN.matcher(text);
        while (m.find()) urls.add(m.group());
        return urls;
    }

    public static String detectFramework(String name) {
        for (var entry : NETWORK_FRAMEWORKS.entrySet()) {
            if (name.contains(entry.getKey())) return entry.getValue();
        }
        return "unknown";
    }

    public static boolean isSecure(String url) {
        return url != null && url.startsWith("https://");
    }

    public static boolean isSensitiveEndpoint(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return SENSITIVE_PATTERNS.stream().anyMatch(lower::contains);
    }

    public static String assessRisk(String url, boolean isSecure, boolean isSensitive) {
        if (!isSecure && isSensitive) return "critical";
        if (!isSecure) return "high";
        if (isSensitive) return "medium";
        return "low";
    }

    public static Map<String, Object> buildNetworkSummary(List<Map<String, Object>> endpoints) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalEndpoints", endpoints.size());
        long httpCount = endpoints.stream()
            .filter(e -> "http".equals(e.get("protocol"))).count();
        long sensitiveCount = endpoints.stream()
            .filter(e -> Boolean.TRUE.equals(e.get("isSensitive"))).count();
        summary.put("httpCount", httpCount);
        summary.put("httpsCount", endpoints.size() - httpCount);
        summary.put("sensitiveCount", sensitiveCount);
        summary.put("summary", "Network endpoints: " + endpoints.size() +
            " total, " + httpCount + " insecure HTTP, " + sensitiveCount + " sensitive");
        return summary;
    }
}
