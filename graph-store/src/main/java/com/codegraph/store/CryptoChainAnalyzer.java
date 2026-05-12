package com.codegraph.store;

import java.util.*;

public class CryptoChainAnalyzer {

    private static final Map<String, String> KEY_SOURCES = Map.ofEntries(
        Map.entry("SecretKeySpec", "hardcoded_key"),
        Map.entry("KeyGenerator", "generated_key"),
        Map.entry("KeyStore", "keystore_key"),
        Map.entry("KeyPairGenerator", "asymmetric_key"),
        Map.entry("PBKDF2", "derived_key"),
        Map.entry("PasswordBasedEncryption", "password_derived"),
        Map.entry("SharedPreferences.getString", "stored_key"),
        Map.entry("getEncoded", "encoded_key")
    );

    private static final Map<String, String> ALGORITHMS = Map.ofEntries(
        Map.entry("AES", "symmetric"),
        Map.entry("DES", "symmetric_weak"),
        Map.entry("DESede", "symmetric_3des"),
        Map.entry("RSA", "asymmetric"),
        Map.entry("ECDSA", "asymmetric"),
        Map.entry("MD5", "hash_weak"),
        Map.entry("SHA-1", "hash_weak"),
        Map.entry("SHA-256", "hash"),
        Map.entry("SHA-512", "hash"),
        Map.entry("HmacSHA256", "hmac"),
        Map.entry("HmacMD5", "hmac_weak")
    );

    private static final Set<String> WEAK_ALGORITHMS = Set.of("DES", "MD5", "SHA-1", "HmacMD5");
    private static final Set<String> WEAK_MODES = Set.of("ECB");

    public static String detectAlgorithm(String name) {
        for (var entry : ALGORITHMS.entrySet()) {
            if (name.contains(entry.getKey())) return entry.getKey();
        }
        return "unknown";
    }

    public static String detectKeySource(String name) {
        for (var entry : KEY_SOURCES.entrySet()) {
            if (name.contains(entry.getKey())) return entry.getKey();
        }
        return "unknown";
    }

    public static boolean isWeakAlgorithm(String algorithm) {
        return WEAK_ALGORITHMS.contains(algorithm);
    }

    public static boolean isWeakMode(String name) {
        return WEAK_MODES.stream().anyMatch(name::contains);
    }

    public static List<String> detectWeaknesses(String algorithm, String context) {
        List<String> weaknesses = new ArrayList<>();
        if (isWeakAlgorithm(algorithm)) {
            weaknesses.add(algorithm + " is a weak/broken algorithm");
        }
        if (isWeakMode(context)) {
            weaknesses.add("ECB mode detected — no IV, identical plaintext produces identical ciphertext");
        }
        if (context.contains("getInstance(\"" + algorithm + "/ECB")) {
            weaknesses.add("Explicit ECB mode — use CBC or GCM instead");
        }
        if (context.contains("hardcoded") || context.contains("static final")) {
            weaknesses.add("Potential hardcoded cryptographic key");
        }
        return weaknesses;
    }

    public static String assessSeverity(List<String> weaknesses) {
        if (weaknesses.stream().anyMatch(w -> w.contains("hardcoded") || w.contains("ECB"))) {
            return "high";
        }
        if (!weaknesses.isEmpty()) return "medium";
        return "low";
    }

    public static Map<String, Object> buildCryptoSummary(List<Map<String, Object>> chains) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalChains", chains.size());
        long weakCount = chains.stream()
            .filter(c -> !"low".equals(c.get("severity")))
            .count();
        summary.put("weakChains", weakCount);
        summary.put("strongChains", chains.size() - weakCount);
        summary.put("summary", "Crypto chain analysis: " + chains.size() +
            " chain(s) found, " + weakCount + " with weaknesses");
        return summary;
    }
}
