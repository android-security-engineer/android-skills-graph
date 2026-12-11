package com.codegraph.model.edges;

import java.util.Map;

/**
 * Central normalization of a skill relation's <em>strength</em> into a first-class numeric
 * <b>weight</b> in {@code [0,1]}.
 *
 * <p>The import format historically lets {@code strength} be a free-form string, and the two
 * bundled datasets disagree: {@code sample-skills.json} uses numeric strings ({@code "0.8"}),
 * while {@code android-knowledge-graph.json} uses ordinal labels ({@code "strong"}/{@code "medium"}/
 * {@code "weak"}). That opaque string was stored on the edge but never modelled. This type unifies
 * both encodings into a comparable numeric weight so traversals and rankings can actually use it.
 *
 * <p>Rules: a numeric string is parsed and clamped to {@code [0,1]}; an ordinal label is
 * {@linkplain #canonicalLabel canonicalized} (lower-cased, {@code -}/{@code _}/whitespace collapsed
 * to a single space, trimmed) and mapped via {@link #LABELS}; anything {@code null}/blank/unrecognised
 * yields {@code null} — callers then simply omit the {@code weight} property rather than inventing a
 * default. The original {@code strength} string is always kept alongside for display/back-compat.
 *
 * <p>The ordinal vocabulary folds a spread of real-world synonyms onto four fixed anchors
 * ({@code 0.0 / 0.33 / 0.66 / 1.0}) so that datasets authored with different wording still compare.
 * Crucially the three historical anchors ({@code weak}/{@code medium}/{@code strong}) keep their
 * exact prior values — the extension only <em>recognises more words</em>, it never re-scales.
 */
public final class RelationStrength {

    /**
     * Ordinal strength labels → canonical numeric weight. Keys are already in
     * {@linkplain #canonicalLabel canonical form} (lower-case, single-space separated). Synonyms
     * fold onto the four anchors — no new intermediate values are introduced, keeping the scale
     * stable and monotonic (none &lt; weak &lt; medium &lt; strong).
     */
    public static final Map<String, Double> LABELS = Map.ofEntries(
        // 0.0 — explicitly no strength (distinct from "unknown", which is null)
        Map.entry("none", 0.0),
        Map.entry("nil", 0.0),
        Map.entry("no", 0.0),
        Map.entry("na", 0.0),
        Map.entry("zero", 0.0),
        // 0.33 — weak tier
        Map.entry("weak", 0.33),
        Map.entry("low", 0.33),
        Map.entry("minor", 0.33),
        Map.entry("slight", 0.33),
        // 0.66 — medium tier
        Map.entry("medium", 0.66),
        Map.entry("moderate", 0.66),
        Map.entry("mid", 0.66),
        Map.entry("normal", 0.66),
        Map.entry("average", 0.66),
        // 1.0 — strong tier
        Map.entry("strong", 1.0),
        Map.entry("high", 1.0),
        Map.entry("major", 1.0),
        Map.entry("critical", 1.0),
        Map.entry("essential", 1.0),
        Map.entry("vital", 1.0),
        Map.entry("very strong", 1.0)
    );

    private RelationStrength() {}

    /**
     * Normalizes a raw {@code strength} string to a weight in {@code [0,1]}, or {@code null} when the
     * input is absent or cannot be interpreted (numeric out of range is clamped, not rejected). An
     * ordinal label is matched after {@linkplain #canonicalLabel canonicalization}, so
     * {@code "very-strong"}, {@code "very_strong"} and {@code "VERY STRONG"} all resolve alike.
     */
    public static Double normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        Double label = LABELS.get(canonicalLabel(s));
        if (label != null) {
            return label;
        }
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v)) {
                return null;
            }
            return Math.max(0.0, Math.min(1.0, v));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Canonical form of an ordinal label: lower-cased with any run of {@code -}, {@code _} or
     * whitespace collapsed to a single space and the ends trimmed. Keeps the {@link #LABELS} keys
     * separator-agnostic so hyphenated/underscored/spaced spellings of the same word all match.
     */
    static String canonicalLabel(String s) {
        return s.trim()
            .toLowerCase(java.util.Locale.ROOT)
            .replaceAll("[\\s_-]+", " ")
            .trim();
    }
}
