package com.codegraph.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link GraphRepository#sanitizeRelType(String)} — the helper that turns an
 * edge type into a safe native Neo4j relationship-type token (no DB required).
 */
class SanitizeRelTypeTest {

    @Test
    void keepsValidSkillRelationTypes() {
        assertEquals("DEPENDS_ON", GraphRepository.sanitizeRelType("DEPENDS_ON"));
        assertEquals("CONFLICTS_WITH", GraphRepository.sanitizeRelType("CONFLICTS_WITH"));
        assertEquals("COMPLEMENTS", GraphRepository.sanitizeRelType("COMPLEMENTS"));
        assertEquals("EXTENDS", GraphRepository.sanitizeRelType("EXTENDS"));
        assertEquals("USES_TOOL", GraphRepository.sanitizeRelType("USES_TOOL"));
        assertEquals("BELONGS_TO", GraphRepository.sanitizeRelType("BELONGS_TO"));
    }

    @Test
    void upperCasesAndNormalizesSeparators() {
        assertEquals("DEPENDS_ON", GraphRepository.sanitizeRelType("depends_on"));
        assertEquals("A_B_C", GraphRepository.sanitizeRelType("a-b c"));
        assertEquals("A_B", GraphRepository.sanitizeRelType("a--b"));
        assertEquals("FOO", GraphRepository.sanitizeRelType("  foo  "));
    }

    @Test
    void fallsBackToRelatedForEmptyOrNull() {
        assertEquals("RELATED", GraphRepository.sanitizeRelType(null));
        assertEquals("RELATED", GraphRepository.sanitizeRelType(""));
        assertEquals("RELATED", GraphRepository.sanitizeRelType("   "));
        assertEquals("RELATED", GraphRepository.sanitizeRelType("---"));
    }

    @Test
    void stripsCypherInjectionAttempts() {
        String malicious = "X]->(n) DETACH DELETE n //";
        String safe = GraphRepository.sanitizeRelType(malicious);
        // Only [A-Z0-9_] characters may survive — no Cypher metacharacters.
        assertTrue(safe.matches("[A-Z0-9_]+"), "sanitized type must be a safe identifier, was: " + safe);
        assertFalse(safe.contains("]"));
        assertFalse(safe.contains("("));
        assertFalse(safe.contains(")"));
        assertFalse(safe.contains(" "));
    }
}
