package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class SecretExtractor {

    private static final List<SecretPattern> PATTERNS = List.of(
        new SecretPattern("aws_access_key", "AWS Access Key", "critical",
            Pattern.compile("AKIA[0-9A-Z]{16}"), "aws"),
        new SecretPattern("aws_secret_key", "AWS Secret Key", "critical",
            Pattern.compile("[A-Za-z0-9/+=]{40}"), "aws"),
        new SecretPattern("firebase_url", "Firebase URL", "high",
            Pattern.compile("https://[a-z0-9-]+\\.firebaseio\\.com"), "firebase"),
        new SecretPattern("google_api_key", "Google API Key", "high",
            Pattern.compile("AIza[0-9A-Za-z_-]{35}"), "google"),
        new SecretPattern("google_oauth", "Google OAuth Token", "high",
            Pattern.compile("[0-9]+-[a-z0-9_]{32}\\.apps\\.googleusercontent\\.com"), "google"),
        new SecretPattern("jwt_secret", "JWT/HS256 Secret", "critical",
            Pattern.compile("[A-Za-z0-9_-]{32,256}"), "jwt"),
        new SecretPattern("ssh_rsa", "SSH RSA Private Key", "critical",
            Pattern.compile("-----BEGIN RSA PRIVATE KEY-----"), "ssh"),
        new SecretPattern("ssh_dsa", "SSH DSA Private Key", "critical",
            Pattern.compile("-----BEGIN DSA PRIVATE KEY-----"), "ssh"),
        new SecretPattern("github_token", "GitHub Token", "critical",
            Pattern.compile("gh[ps]_[A-Za-z0-9_]{36,}"), "github"),
        new SecretPattern("slack_token", "Slack Token", "high",
            Pattern.compile("xox[baprs]-[0-9a-zA-Z-]{10,}"), "slack"),
        new SecretPattern("stripe_key", "Stripe Key", "critical",
            Pattern.compile("[sr]k_(test|live)_[A-Za-z0-9]{24,}"), "stripe"),
        new SecretPattern("private_key_hex", "Hex-encoded Private Key", "high",
            Pattern.compile("[0-9a-fA-F]{64,}"), "crypto"),
        new SecretPattern("base64_secret", "Base64-encoded Secret", "medium",
            Pattern.compile("[A-Za-z0-9+/]{40,}={0,2}"), "encoding")
    );

    private static final Set<String> SECRET_CONTEXT_KEYWORDS = Set.of(
        "password", "passwd", "pwd", "secret", "token", "api_key", "apikey",
        "private_key", "access_key", "auth", "credential", "bearer", "key",
        "encrypt", "decrypt", "sign", "certificate", "firebase", "aws"
    );

    private static final Pattern CHAR_ARRAY_PATTERN = Pattern.compile(
        "new (?:char|byte)\\[\\d+\\].*?['\"]([\\w/+=]{8,})['\"]");

    public record SecretPattern(String id, String name, String severity,
            Pattern pattern, String category) {}

    public static List<Map<String, Object>> extractSecrets(String nodeName, String nodeValue) {
        List<Map<String, Object>> findings = new ArrayList<>();
        String combined = (nodeName != null ? nodeName : "") + " " + (nodeValue != null ? nodeValue : "");

        for (SecretPattern sp : PATTERNS) {
            Matcher matcher = sp.pattern.matcher(combined);
            while (matcher.find()) {
                String matched = matcher.group();
                double confidence = calculateConfidence(nodeName, matched, sp);
                if (confidence >= 0.4) {
                    Map<String, Object> secret = new LinkedHashMap<>();
                    secret.put("type", sp.id);
                    secret.put("category", sp.category);
                    secret.put("severity", sp.severity);
                    secret.put("confidence", String.format("%.0f%%", confidence * 100));
                    secret.put("matchedValue", maskSecret(matched));
                    secret.put("nodeName", nodeName != null ? nodeName : "");
                    findings.add(secret);
                }
            }
        }

        Matcher charMatcher = CHAR_ARRAY_PATTERN.matcher(combined);
        while (charMatcher.find()) {
            Map<String, Object> secret = new LinkedHashMap<>();
            secret.put("type", "char_array_secret");
            secret.put("category", "obfuscation");
            secret.put("severity", "high");
            secret.put("confidence", "60%");
            secret.put("matchedValue", maskSecret(charMatcher.group(1)));
            secret.put("nodeName", nodeName != null ? nodeName : "");
            findings.add(secret);
        }

        return findings;
    }

    private static double calculateConfidence(String nodeName, String matchedValue, SecretPattern sp) {
        double score = 0.3;
        if (nodeName != null) {
            String lower = nodeName.toLowerCase();
            for (String kw : SECRET_CONTEXT_KEYWORDS) {
                if (lower.contains(kw)) { score += 0.3; break; }
            }
        }
        if (matchedValue.length() > 32) score += 0.1;
        if (sp.severity.equals("critical")) score += 0.1;
        return Math.min(score, 1.0);
    }

    private static String maskSecret(String value) {
        if (value.length() <= 8) return "****";
        return value.substring(0, 4) + "****" + value.substring(value.length() - 4);
    }

    public static Map<String, Object> buildSecretSummary(List<Map<String, Object>> secrets) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalSecrets", secrets.size());
        long critical = secrets.stream().filter(s -> "critical".equals(s.get("severity"))).count();
        long high = secrets.stream().filter(s -> "high".equals(s.get("severity"))).count();
        summary.put("criticalCount", critical);
        summary.put("highCount", high);
        Set<String> categories = new LinkedHashSet<>();
        secrets.forEach(s -> categories.add(String.valueOf(s.get("category"))));
        summary.put("categories", new ArrayList<>(categories));
        String risk = critical > 0 ? "critical" : high > 0 ? "high" : !secrets.isEmpty() ? "medium" : "clean";
        summary.put("riskLevel", risk);
        summary.put("summary", "Secret extraction: " + secrets.size() +
            " secret(s) found, " + critical + " critical, " + high + " high, risk: " + risk);
        return summary;
    }
}
