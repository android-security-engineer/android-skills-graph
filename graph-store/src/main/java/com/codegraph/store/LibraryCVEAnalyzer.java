package com.codegraph.store;

import java.util.*;

public class LibraryCVEAnalyzer {

    private static final List<LibraryDef> LIBRARIES = List.of(
        new LibraryDef("OkHttp", List.of("okhttp3", "OkHttpClient", "RealCall"),
            List.of(new CVEDef("CVE-2021-0315", "Certificate pinning bypass", "high", "Upgrade to OkHttp 4.9.1+"))),
        new LibraryDef("Retrofit", List.of("retrofit2", "Retrofit", "CallAdapter"),
            List.of(new CVEDef("CVE-2023-46120", "Request smuggling via header injection", "medium", "Upgrade to Retrofit 2.9.0+"))),
        new LibraryDef("Gson", List.of("com.google.gson", "Gson", "JsonElement"),
            List.of(new CVEDef("CVE-2022-42003", "Denial of service via deeply nested JSON", "medium", "Upgrade to Gson 2.9.1+"))),
        new LibraryDef("Jackson", List.of("com.fasterxml.jackson", "ObjectMapper", "JsonParser"),
            List.of(
                new CVEDef("CVE-2020-36518", "Denial of service via deeply nested JSON", "high", "Upgrade to Jackson 2.13.2.1+"),
                new CVEDef("CVE-2022-42003", "Denial of service via large document", "medium", "Upgrade to Jackson 2.14.0+"))),
        new LibraryDef("Sqlite", List.of("android.database.sqlite", "SQLiteDatabase", "SQLiteOpenHelper"),
            List.of(new CVEDef("CVE-2022-46908", "Privilege escalation via symlinks", "high", "Use Room with WAL mode"))),
        new LibraryDef("WebView", List.of("android.webkit", "WebView", "WebSettings"),
            List.of(
                new CVEDef("ANDROID-170968180", "WebView remote code execution", "critical", "Disable JavaScript for untrusted content"),
                new CVEDef("ANDROID-253029847", "WebView file access bypass", "high", "Set setAllowFileAccess(false)"))),
        new LibraryDef("Apache HttpClient", List.of("org.apache.http", "HttpClient", "HttpGet"),
            List.of(new CVEDef("CVE-2020-13956", "URI reinterpretation attack", "high", "Migrate to OkHttp, Apache HttpClient is deprecated"))),
        new LibraryDef("Jsch", List.of("com.jcraft.jsch", "JSch", "Session"),
            List.of(new CVEDef("CVE-2023-48795", "SSH Terrapin prefix truncation attack", "high", "Upgrade to JSch 0.2.16+"))),
        new LibraryDef("BouncyCastle", List.of("org.bouncycastle", "BouncyCastleProvider", "PKIXCertPath"),
            List.of(new CVEDef("CVE-2023-33201", "Bypass of BCJSSE TLS hostname verification", "high", "Upgrade to BouncyCastle 1.74+"))),
        new LibraryDef("Conscrypt", List.of("org.conscrypt", "ConscryptEngine", "OpenSSLEngineImpl"),
            List.of(new CVEDef("CVE-2023-45229", "TLS handshake CPU denial of service", "medium", "Upgrade to Conscrypt 2.5.1+")))
    );

    public record LibraryDef(String name, List<String> identifiers, List<CVEDef> vulnerabilities) {}
    public record CVEDef(String id, String description, String severity, String fix) {}

    public static List<Map<String, Object>> identifyLibraries(Set<String> nodeNames) {
        List<Map<String, Object>> found = new ArrayList<>();
        for (LibraryDef lib : LIBRARIES) {
            boolean detected = false;
            List<String> detectedFrom = new ArrayList<>();
            for (String ident : lib.identifiers) {
                for (String name : nodeNames) {
                    if (name.contains(ident)) {
                        detected = true;
                        detectedFrom.add(ident);
                        break;
                    }
                }
            }
            if (detected) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("library", lib.name);
                entry.put("detectedFrom", detectedFrom);
                entry.put("vulnerabilities", lib.vulnerabilities.stream().map(cve -> {
                    Map<String, Object> v = new LinkedHashMap<>();
                    v.put("cve", cve.id);
                    v.put("description", cve.description);
                    v.put("severity", cve.severity);
                    v.put("fix", cve.fix);
                    return v;
                }).toList());
                entry.put("vulnerabilityCount", lib.vulnerabilities.size());
                entry.put("maxSeverity", lib.vulnerabilities.stream()
                    .map(c -> c.severity).max((a, b) -> sevRank(b) - sevRank(a)).orElse("info"));
                found.add(entry);
            }
        }
        return found;
    }

    private static int sevRank(String s) {
        return switch (s) { case "critical" -> 4; case "high" -> 3; case "medium" -> 2; default -> 1; };
    }

    public static Map<String, Object> buildLibSummary(List<Map<String, Object>> libraries) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("librariesDetected", libraries.size());
        long totalCVEs = libraries.stream()
            .mapToLong(l -> (long) ((List<?>) l.get("vulnerabilities")).size()).sum();
        long critical = libraries.stream()
            .filter(l -> "critical".equals(l.get("maxSeverity"))).count();
        summary.put("totalCVEs", totalCVEs);
        summary.put("criticalLibraries", critical);
        summary.put("summary", "Library scan: " + libraries.size() +
            " libraries detected, " + totalCVEs + " known vulnerabilities, " +
            critical + " critical");
        return summary;
    }
}
