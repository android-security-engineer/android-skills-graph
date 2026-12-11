package com.codegraph.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit tests (no Neo4j) for two package-private query-building helpers on
 * {@link GraphRepository}:
 *
 * <ul>
 *   <li>{@link GraphRepository#relPattern(String)} / {@link GraphRepository#relPattern(String, String)}
 *       — emit the direction-aware Cypher relationship fragment. Symmetric types
 *       ({@code CONFLICTS_WITH}/{@code COMPLEMENTS}) are undirected ({@code -[:`T`]-}); every other
 *       type keeps its stored direction ({@code -[:`T`]->}). The variable-binding overload injects a
 *       relationship variable so callers can project per-edge properties.</li>
 *   <li>{@link GraphRepository#round4(double)} — 4-decimal rounding that keeps summed
 *       floating-point noise out of API responses.</li>
 * </ul>
 *
 * These back real query semantics (undirected matching of symmetric relations, weight aggregation),
 * so pinning them down guards against a regression that would silently mis-match or mis-count edges.
 */
class RelPatternAndRoundTest {

    // ---- relPattern: anonymous (single-arg) form ----

    @Test
    void symmetricTypesAreUndirectedAnonymous() {
        assertEquals("-[:`CONFLICTS_WITH`]-", GraphRepository.relPattern("CONFLICTS_WITH"));
        assertEquals("-[:`COMPLEMENTS`]-", GraphRepository.relPattern("COMPLEMENTS"));
    }

    @Test
    void directedTypesKeepDirectionAnonymous() {
        assertEquals("-[:`DEPENDS_ON`]->", GraphRepository.relPattern("DEPENDS_ON"));
        assertEquals("-[:`USES_TOOL`]->", GraphRepository.relPattern("USES_TOOL"));
        assertEquals("-[:`EXTENDS`]->", GraphRepository.relPattern("EXTENDS"));
    }

    @Test
    void unknownTypeDefaultsToDirected() {
        // Conservative default: an unknown relation type is treated as directed.
        assertEquals("-[:`SOME_FUTURE_TYPE`]->", GraphRepository.relPattern("SOME_FUTURE_TYPE"));
    }

    // ---- relPattern: variable-binding (two-arg) form ----

    @Test
    void variableBindingFormBindsTheRelationship() {
        assertEquals("-[r:`COMPLEMENTS`]-", GraphRepository.relPattern("COMPLEMENTS", "r"));
        assertEquals("-[r:`DEPENDS_ON`]->", GraphRepository.relPattern("DEPENDS_ON", "r"));
        // A custom variable name is honoured verbatim.
        assertEquals("-[rel:`DEPENDS_ON`]->", GraphRepository.relPattern("DEPENDS_ON", "rel"));
    }

    @Test
    void blankOrNullVariableDegradesToAnonymous() {
        assertEquals(GraphRepository.relPattern("DEPENDS_ON"),
            GraphRepository.relPattern("DEPENDS_ON", ""));
        assertEquals(GraphRepository.relPattern("COMPLEMENTS"),
            GraphRepository.relPattern("COMPLEMENTS", null));
        assertEquals(GraphRepository.relPattern("DEPENDS_ON"),
            GraphRepository.relPattern("DEPENDS_ON", "   "));
    }

    @Test
    void typeIsAlwaysBackQuoted() {
        // The type is inlined (not parameterizable), so it must stay back-quoted to be injection-safe
        // once callers pass a sanitizeRelType'd value.
        assertTrue(GraphRepository.relPattern("DEPENDS_ON").contains("`DEPENDS_ON`"));
        assertTrue(GraphRepository.relPattern("COMPLEMENTS", "r").contains("`COMPLEMENTS`"));
    }

    // ---- round4 ----

    @Test
    void round4RoundsToFourDecimals() {
        assertEquals(0.3333, GraphRepository.round4(1.0 / 3.0));
        assertEquals(0.6667, GraphRepository.round4(2.0 / 3.0));
        assertEquals(1.5, GraphRepository.round4(1.5));
    }

    @Test
    void round4IsStableForAlreadyShortValues() {
        assertEquals(0.0, GraphRepository.round4(0.0));
        assertEquals(1.0, GraphRepository.round4(1.0));
        assertEquals(0.5, GraphRepository.round4(0.5));
    }

    @Test
    void round4TamesFloatingPointSummationNoise() {
        // 0.1 + 0.2 == 0.30000000000000004 in IEEE-754; round4 collapses the tail.
        assertEquals(0.3, GraphRepository.round4(0.1 + 0.2));
    }
}
