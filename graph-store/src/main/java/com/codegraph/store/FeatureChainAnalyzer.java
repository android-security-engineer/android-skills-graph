package com.codegraph.store;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Defines feature chain templates for common Android reverse engineering workflows.
 * Analysis-only class with static methods -- no Neo4j queries.
 */
public class FeatureChainAnalyzer {

    public static record FeatureTemplate(
            String name,
            String description,
            List<String> entryPatterns,
            List<String> middlePatterns,
            List<String> exitPatterns,
            String riskCategory
    ) {}

    private static final List<FeatureTemplate> TEMPLATES = new ArrayList<>();

    static {
        TEMPLATES.add(new FeatureTemplate(
                "authentication",
                "Credential handling chain: from credential collection to validation and session establishment",
                List.of("login", "authenticate", "signIn", "checkPassword", "verifyCredential",
                        "onLoginClick", "submitCredentials", "handleAuth"),
                List.of("getPassword", "getUsername", "encrypt", "hash", "validateToken",
                        "checkCredential", "verifySignature", "decodeToken"),
                List.of("startSession", "setAuthToken", "saveToken", "onAuthSuccess",
                        "redirectHome", "SessionManager", "TokenManager"),
                "high"
        ));

        TEMPLATES.add(new FeatureTemplate(
                "network_request",
                "Network communication chain: from URL construction to response parsing",
                List.of("buildRequest", "createUrl", "HttpURLConnection", "OkHttpClient",
                        "Retrofit", "openConnection", "newCall", "enqueue"),
                List.of("setRequestMethod", "setRequestProperty", "addHeader", "setRequestBody",
                        "getOutputStream", "write", "setConnectTimeout"),
                List.of("getInputStream", "getResponseCode", "parseResponse", "onResponse",
                        "onFailure", "readResponseBody", "fromJson", "parseJson"),
                "medium"
        ));

        TEMPLATES.add(new FeatureTemplate(
                "crypto",
                "Cryptographic operation chain: from key loading to encrypt/decrypt output",
                List.of("initCipher", "loadKey", "KeyGenerator", "SecretKeySpec",
                        "getKey", "generateKey", "readKeyFile", "deriveKey"),
                List.of("Cipher.getInstance", "init", "doFinal", "update", "transform",
                        "AES", "RSA", "DES", "getIV", "setKey"),
                List.of("encrypt", "decrypt", "getEncryptedData", "getDecryptedData",
                        "writeEncrypted", "encodeToString", "Base64.encode", "toByteArray"),
                "high"
        ));

        TEMPLATES.add(new FeatureTemplate(
                "data_persistence",
                "Data collection and local storage chain",
                List.of("collectData", "gatherInfo", "readSensor", "getLocation",
                        "getDeviceInfo", "getUserData", "queryDatabase", "fetchRecords"),
                List.of("putString", "putInt", "edit", "insert", "bulkInsert",
                        "contentValues", "toContentValues", "serialize", "toJson"),
                List.of("commit", "apply", "execute", "writeFile", "saveToDatabase",
                        "SharedPreferences", "SQLiteDatabase", "write", "store"),
                "low"
        ));

        TEMPLATES.add(new FeatureTemplate(
                "dynamic_loading",
                "Dynamic code loading chain: from classloader creation to code execution",
                List.of("DexClassLoader", "PathClassLoader", "InMemoryDexClassLoader",
                        "loadDex", "createDexClassLoader", "openDexFile", "dalvik.system"),
                List.of("loadClass", "findClass", "defineClass", "getDeclaredMethod",
                        "getDeclaredConstructor", "setAccessible", "newInstance"),
                List.of("invoke", "call", "execute", "run", "start",
                        "newInstance", "Method.invoke", "onReceive", "handleMessage"),
                "critical"
        ));
    }

    public static List<FeatureTemplate> getTemplates() {
        return Collections.unmodifiableList(TEMPLATES);
    }

    public static Optional<FeatureTemplate> findTemplate(String name) {
        return TEMPLATES.stream()
                .filter(t -> t.name().equalsIgnoreCase(name))
                .findFirst();
    }

    public static boolean matchesPatterns(String nodeName, List<String> patterns) {
        if (nodeName == null || patterns == null) {
            return false;
        }
        String lower = nodeName.toLowerCase();
        for (String pattern : patterns) {
            if (lower.contains(pattern.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    public static String buildEntryRegex(FeatureTemplate template) {
        if (template == null || template.entryPatterns() == null || template.entryPatterns().isEmpty()) {
            return "";
        }
        return template.entryPatterns().stream()
                .map(Pattern::quote)
                .collect(Collectors.joining("|"));
    }

    public static String buildExitRegex(FeatureTemplate template) {
        if (template == null || template.exitPatterns() == null || template.exitPatterns().isEmpty()) {
            return "";
        }
        return template.exitPatterns().stream()
                .map(Pattern::quote)
                .collect(Collectors.joining("|"));
    }
}
