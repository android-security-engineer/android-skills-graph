package com.codegraph.store;

import java.util.*;

public class PatternKnowledgeBase {

    private static final Map<String, FrameworkPattern> FRAMEWORKS = new LinkedHashMap<>();

    static {
        // Network frameworks
        addFramework("okhttp", "OkHttp", "network",
            "okhttp3", "OkHttpClient", "Request.Builder", "Response", "Interceptor",
            "Call", "MediaType", "RequestBody", "ResponseBody", "CookieJar");
        addFramework("retrofit", "Retrofit", "network",
            "retrofit2", "Retrofit.Builder", "Call", "ConverterFactory",
            "@GET", "@POST", "@PUT", "@DELETE", "retrofit2.http");
        addFramework("volley", "Volley", "network",
            "com.android.volley", "RequestQueue", "StringRequest", "JsonObjectRequest",
            "Volley.newRequestQueue", "ImageLoader");
        addFramework("urlconnection", "HttpURLConnection", "network",
            "HttpURLConnection", "openConnection", "getInputStream", "getOutputStream");

        // Crypto frameworks
        addFramework("javax_crypto", "Javax Crypto", "crypto",
            "javax.crypto", "Cipher", "SecretKey", "KeyGenerator", "Mac",
            "KeyStore", "SecretKeySpec", "IvParameterSpec");
        addFramework("bouncycastle", "Bouncy Castle", "crypto",
            "org.bouncycastle", "BouncyCastleProvider", "org.spongycastle");

        // Serialization
        addFramework("gson", "Gson", "serialization",
            "com.google.gson", "Gson", "fromJson", "toJson", "JsonElement");
        addFramework("jackson", "Jackson", "serialization",
            "com.fasterxml.jackson", "ObjectMapper", "JsonNode", "readValue");
        addFramework("protobuf", "Protocol Buffers", "serialization",
            "com.google.protobuf", "parseFrom", "toByteArray", "GeneratedMessageLite");

        // DI frameworks
        addFramework("dagger", "Dagger", "di",
            "dagger", "Component", "Module", "Inject", "Provides", "dagger.hilt");

        // Database
        addFramework("room", "Room", "database",
            "androidx.room", "RoomDatabase", "Dao", "Entity", "Query");
        addFramework("realm", "Realm", "database",
            "io.realm", "Realm", "RealmObject", "RealmConfiguration");

        // Anti-analysis techniques
        addFramework("anti_debug", "Anti-Debugging", "anti_analysis",
            "isDebuggerConnected", "TracerPid", "Debug.isDebuggerConnected",
            "android.os.Debug", "waitForDebugger", "debugger");
        addFramework("anti_hook", "Anti-Hooking", "anti_analysis",
            "XposedHelpers", "frida", "substrate", "cydia", "ART hook",
            "plthook", "inline hook");
        addFramework("obfuscation_proguard", "ProGuard Obfuscation", "anti_analysis",
            "a.a", "a.b", "a.c", "b.a.a", "c.a.b");
        addFramework("obfuscation_dexguard", "DexGuard Obfuscation", "anti_analysis",
            "string encryption", "class encryption", "reflection overhead");

        // WebView frameworks
        addFramework("webview_chrome", "Chrome WebView", "ui",
            "WebView", "WebChromeClient", "WebViewClient", "setWebViewClient");
    }

    private static void addFramework(String id, String name, String category, String... signatures) {
        FRAMEWORKS.put(id, new FrameworkPattern(id, name, category, List.of(signatures)));
    }

    public static List<Map<String, Object>> detectFrameworks(List<Map<String, Object>> nodes) {
        Map<String, Map<String, Object>> detected = new LinkedHashMap<>();
        Map<String, Integer> matchCounts = new LinkedHashMap<>();

        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            for (var entry : FRAMEWORKS.entrySet()) {
                FrameworkPattern fp = entry.getValue();
                for (String sig : fp.signatures) {
                    if (name.contains(sig)) {
                        if (!detected.containsKey(fp.id)) {
                            Map<String, Object> det = new LinkedHashMap<>();
                            det.put("frameworkId", fp.id);
                            det.put("frameworkName", fp.name);
                            det.put("category", fp.category);
                            det.put("matchedNodes", new ArrayList<Map<String, Object>>());
                            det.put("matchCount", 0);
                            detected.put(fp.id, det);
                            matchCounts.put(fp.id, 0);
                        }
                        int count = matchCounts.get(fp.id) + 1;
                        matchCounts.put(fp.id, count);
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> matched = (List<Map<String, Object>>) detected.get(fp.id).get("matchedNodes");
                        if (matched.size() < 5) {
                            Map<String, Object> matchInfo = new LinkedHashMap<>();
                            matchInfo.put("nodeId", node.getOrDefault("id", ""));
                            matchInfo.put("nodeName", name);
                            matchInfo.put("matchedSignature", sig);
                            matched.add(matchInfo);
                        }
                        detected.get(fp.id).put("matchCount", count);
                        break;
                    }
                }
            }
        }

        List<Map<String, Object>> results = new ArrayList<>(detected.values());
        results.sort((a, b) -> ((int) b.get("matchCount")) - ((int) a.get("matchCount")));
        return results;
    }

    public static Map<String, Object> getAntiAnalysisTechniques(List<Map<String, Object>> detectedFrameworks) {
        List<Map<String, Object>> antiAnalysis = new ArrayList<>();
        for (Map<String, Object> fw : detectedFrameworks) {
            String category = String.valueOf(fw.get("category"));
            if ("anti_analysis".equals(category)) {
                antiAnalysis.add(fw);
            }
        }
        boolean hasAntiDebug = antiAnalysis.stream().anyMatch(f -> "anti_debug".equals(f.get("frameworkId")));
        boolean hasAntiHook = antiAnalysis.stream().anyMatch(f -> "anti_hook".equals(f.get("frameworkId")));
        boolean hasObfuscation = antiAnalysis.stream().anyMatch(f ->
            "obfuscation_proguard".equals(f.get("frameworkId")) || "obfuscation_dexguard".equals(f.get("frameworkId")));

        String protectionLevel;
        int techniques = 0;
        if (hasAntiDebug) techniques++;
        if (hasAntiHook) techniques++;
        if (hasObfuscation) techniques++;
        if (techniques >= 3) protectionLevel = "heavy";
        else if (techniques >= 2) protectionLevel = "moderate";
        else if (techniques >= 1) protectionLevel = "light";
        else protectionLevel = "none";

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("techniques", antiAnalysis);
        result.put("totalTechniques", antiAnalysis.size());
        result.put("hasAntiDebug", hasAntiDebug);
        result.put("hasAntiHook", hasAntiHook);
        result.put("hasObfuscation", hasObfuscation);
        result.put("protectionLevel", protectionLevel);
        return result;
    }

    public static Set<String> collectCategories(List<Map<String, Object>> detectedFrameworks) {
        Set<String> categories = new LinkedHashSet<>();
        for (Map<String, Object> fw : detectedFrameworks) {
            categories.add(String.valueOf(fw.get("category")));
        }
        return categories;
    }

    private static class FrameworkPattern {
        final String id;
        final String name;
        final String category;
        final List<String> signatures;

        FrameworkPattern(String id, String name, String category, List<String> signatures) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.signatures = signatures;
        }
    }
}
