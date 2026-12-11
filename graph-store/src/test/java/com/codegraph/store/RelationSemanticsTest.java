package com.codegraph.store;

import com.codegraph.model.edges.RelationSemantics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit test (no Neo4j) for the central relation-direction semantics. Pins down which skill
 * relations are symmetric so the query layer can match them undirected consistently.
 */
class RelationSemanticsTest {

    @Test
    void conflictsAndComplementsAreSymmetric() {
        assertTrue(RelationSemantics.isSymmetric("CONFLICTS_WITH"));
        assertTrue(RelationSemantics.isSymmetric("COMPLEMENTS"));
    }

    @Test
    void directedRelationsAreNotSymmetric() {
        assertFalse(RelationSemantics.isSymmetric("DEPENDS_ON"));
        assertFalse(RelationSemantics.isSymmetric("EXTENDS"));
        assertFalse(RelationSemantics.isSymmetric("USES_TOOL"));
        assertFalse(RelationSemantics.isSymmetric("BELONGS_TO"));
        assertFalse(RelationSemantics.isSymmetric("IMPLEMENTS"));
        assertFalse(RelationSemantics.isSymmetric("REQUIRES_PARAM"));
    }

    @Test
    void isCaseInsensitiveAndWhitespaceTolerant() {
        assertTrue(RelationSemantics.isSymmetric("conflicts_with"));
        assertTrue(RelationSemantics.isSymmetric("  Complements  "));
    }

    @Test
    void nullOrUnknownIsTreatedAsDirected() {
        assertFalse(RelationSemantics.isSymmetric(null));
        assertFalse(RelationSemantics.isSymmetric(""));
        assertFalse(RelationSemantics.isSymmetric("SOME_FUTURE_TYPE"));
    }

    @Test
    void symmetricTypesSetIsTheAuthoritativeSource() {
        assertEquals(2, RelationSemantics.symmetricTypes().size());
        assertTrue(RelationSemantics.symmetricTypes().contains("CONFLICTS_WITH"));
        assertTrue(RelationSemantics.symmetricTypes().contains("COMPLEMENTS"));
    }
}
