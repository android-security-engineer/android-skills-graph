package com.codegraph.store;

import java.util.*;

public class CodeSimilarityAnalyzer {

    public record MethodSignature(String methodId, String methodName, Set<String> callTargets) {}

    public static List<Map<String, Object>> findSimilarPairs(
            List<MethodSignature> signatures, double threshold) {
        List<Map<String, Object>> pairs = new ArrayList<>();

        for (int i = 0; i < signatures.size(); i++) {
            for (int j = i + 1; j < signatures.size(); j++) {
                MethodSignature a = signatures.get(i);
                MethodSignature b = signatures.get(j);

                String shortA = a.methodName.contains("(") ? a.methodName.split("\\(")[0] : a.methodName;
                String shortB = b.methodName.contains("(") ? b.methodName.split("\\(")[0] : b.methodName;
                if (shortA.equals(shortB)) continue;

                double similarity = jaccardSimilarity(a.callTargets, b.callTargets);
                if (similarity >= threshold) {
                    Set<String> common = new LinkedHashSet<>(a.callTargets);
                    common.retainAll(b.callTargets);

                    Map<String, Object> pair = new LinkedHashMap<>();
                    pair.put("methodA", a.methodName);
                    pair.put("methodAId", a.methodId);
                    pair.put("methodB", b.methodName);
                    pair.put("methodBId", b.methodId);
                    pair.put("similarity", String.format("%.2f", similarity));
                    pair.put("commonTargetCount", common.size());
                    pair.put("commonTargets", new ArrayList<>(common).subList(0, Math.min(common.size(), 10)));
                    pairs.add(pair);
                }
            }
        }

        pairs.sort((a, b) -> Double.compare(
            Double.parseDouble(String.valueOf(b.get("similarity"))),
            Double.parseDouble(String.valueOf(a.get("similarity")))));
        return pairs.subList(0, Math.min(pairs.size(), 200));
    }

    private static double jaccardSimilarity(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 0.0;
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        return (double) intersection.size() / union.size();
    }

    public static Map<String, Object> buildSimilaritySummary(List<Map<String, Object>> pairs) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalPairs", pairs.size());
        long highSim = pairs.stream()
            .filter(p -> Double.parseDouble(String.valueOf(p.get("similarity"))) >= 0.8)
            .count();
        summary.put("highSimilarityPairs", highSim);
        summary.put("summary", "Code similarity: " + pairs.size() +
            " similar pair(s), " + highSim + " high similarity (>= 80%)");
        return summary;
    }
}
