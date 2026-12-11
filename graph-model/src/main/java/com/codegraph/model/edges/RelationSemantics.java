package com.codegraph.model.edges;

import java.util.Set;

/**
 * Authoritative, central definition of the <em>directional semantics</em> of skill-relation edge
 * types. Some relations are domain-<b>symmetric</b> ("A {@code CONFLICTS_WITH} B" ⇔
 * "B {@code CONFLICTS_WITH} A", likewise {@code COMPLEMENTS}) — declaring one direction implies the
 * other. The rest are <b>directed</b> ({@code DEPENDS_ON}, {@code EXTENDS}, {@code USES_TOOL},
 * {@code BELONGS_TO}, {@code IMPLEMENTS}, {@code REQUIRES_PARAM}): direction carries meaning.
 *
 * <p>Edges are still <em>stored</em> as ordinary directed Neo4j relationships (the import format only
 * ever writes the declared direction). Symmetry is a <em>query-time</em> concept: a query about a
 * symmetric relation must match it regardless of which endpoint declared it, i.e. with an
 * undirected pattern {@code (a)-[:T]-(b)} rather than {@code (a)-[:T]->(b)}. Before this type that
 * decision was hard-coded inconsistently across queries (the single-skill conflict/complement
 * lookups matched undirected, but the coverage aggregation counted only out-edges, so a node's
 * conflict/complement counts were asymmetric). Centralising it here keeps every traversal honest.
 */
public final class RelationSemantics {

    /** Relation types whose meaning is symmetric (undirected) regardless of stored edge direction. */
    private static final Set<String> SYMMETRIC = Set.of("CONFLICTS_WITH", "COMPLEMENTS");

    private RelationSemantics() {}

    /**
     * Whether {@code type} is a symmetric relation. Case-insensitive; {@code null}/blank → {@code false}
     * (unknown types are treated as directed, the conservative default).
     */
    public static boolean isSymmetric(String type) {
        return type != null && SYMMETRIC.contains(type.trim().toUpperCase());
    }

    /** The set of symmetric relation types (upper-cased, immutable). */
    public static Set<String> symmetricTypes() {
        return SYMMETRIC;
    }
}
