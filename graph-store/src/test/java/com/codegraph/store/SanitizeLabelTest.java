package com.codegraph.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link GraphRepository#sanitizeLabel(String)} — the helper that turns a node
 * {@code type} into a safe Neo4j secondary-label token (no DB required). Unlike
 * {@code sanitizeRelType}, label case is preserved (labels are conventionally PascalCase) and a
 * null/blank/unusable input yields {@code null} so the caller adds no second label.
 */
class SanitizeLabelTest {

    @Test
    void keepsValidNodeTypesVerbatim() {
        assertEquals("Skill", GraphRepository.sanitizeLabel("Skill"));
        assertEquals("Category", GraphRepository.sanitizeLabel("Category"));
        assertEquals("Tool", GraphRepository.sanitizeLabel("Tool"));
        assertEquals("Concept", GraphRepository.sanitizeLabel("Concept"));
        assertEquals("Parameter", GraphRepository.sanitizeLabel("Parameter"));
        assertEquals("External", GraphRepository.sanitizeLabel("External"));
    }

    @Test
    void preservesCaseAndNormalizesSeparators() {
        assertEquals("Foo_Bar", GraphRepository.sanitizeLabel("Foo-Bar"));
        assertEquals("a_b_c", GraphRepository.sanitizeLabel("a b c"));   // case preserved, unlike sanitizeRelType
        assertEquals("a_b", GraphRepository.sanitizeLabel("a--b"));
        assertEquals("Skill", GraphRepository.sanitizeLabel("  Skill  "));
    }

    @Test
    void returnsNullForEmptyOrNull() {
        assertNull(GraphRepository.sanitizeLabel(null));
        assertNull(GraphRepository.sanitizeLabel(""));
        assertNull(GraphRepository.sanitizeLabel("   "));
        assertNull(GraphRepository.sanitizeLabel("---"));
    }

    @Test
    void stripsCypherInjectionAttempts() {
        String malicious = "Skill` REMOVE n:CodeNode //";
        String safe = GraphRepository.sanitizeLabel(malicious);
        // Only [A-Za-z0-9_] characters may survive — no Cypher metacharacters.
        assertTrue(safe.matches("[A-Za-z0-9_]+"), "sanitized label must be a safe identifier, was: " + safe);
        assertFalse(safe.contains("`"));
        assertFalse(safe.contains(":"));
        assertFalse(safe.contains(" "));
    }
}
