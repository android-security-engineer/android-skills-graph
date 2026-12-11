package com.codegraph.store;

import com.codegraph.model.edges.RelationStrength;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit test (no Neo4j) for the central relation-strength normalization. Pins down how the two
 * heterogeneous encodings (numeric strings vs ordinal labels) both collapse to a numeric weight in
 * {@code [0,1]}, and that unusable input yields {@code null} (so callers omit the weight property).
 */
class RelationStrengthTest {

    @Test
    void numericStringsParseDirectly() {
        assertEquals(0.8, RelationStrength.normalize("0.8"));
        assertEquals(0.0, RelationStrength.normalize("0"));
        assertEquals(1.0, RelationStrength.normalize("1"));
        assertEquals(0.25, RelationStrength.normalize("  0.25 "));
    }

    @Test
    void numericOutOfRangeIsClampedNotRejected() {
        assertEquals(1.0, RelationStrength.normalize("1.5"));
        assertEquals(0.0, RelationStrength.normalize("-0.3"));
    }

    @Test
    void ordinalLabelsMapToCanonicalWeights() {
        assertEquals(0.33, RelationStrength.normalize("weak"));
        assertEquals(0.66, RelationStrength.normalize("medium"));
        assertEquals(1.0, RelationStrength.normalize("strong"));
    }

    @Test
    void ordinalLabelsAreCaseAndWhitespaceInsensitive() {
        assertEquals(1.0, RelationStrength.normalize("STRONG"));
        assertEquals(0.66, RelationStrength.normalize("  Medium "));
    }

    @Test
    void synonymsFoldOntoTheThreeHistoricalAnchors() {
        // weak tier
        assertEquals(0.33, RelationStrength.normalize("low"));
        assertEquals(0.33, RelationStrength.normalize("minor"));
        assertEquals(0.33, RelationStrength.normalize("slight"));
        // medium tier
        assertEquals(0.66, RelationStrength.normalize("moderate"));
        assertEquals(0.66, RelationStrength.normalize("normal"));
        assertEquals(0.66, RelationStrength.normalize("average"));
        // strong tier
        assertEquals(1.0, RelationStrength.normalize("high"));
        assertEquals(1.0, RelationStrength.normalize("critical"));
        assertEquals(1.0, RelationStrength.normalize("essential"));
    }

    @Test
    void explicitNoneMapsToZeroDistinctFromUnknownNull() {
        // "none" is an explicit zero-strength ordinal, whereas unknown/garbage stays null.
        assertEquals(0.0, RelationStrength.normalize("none"));
        assertEquals(0.0, RelationStrength.normalize("nil"));
        assertEquals(0.0, RelationStrength.normalize("N/A".replace("/", "")));
    }

    @Test
    void multiwordLabelsAreSeparatorAgnostic() {
        // hyphen / underscore / space / case all canonicalize to the same key.
        assertEquals(1.0, RelationStrength.normalize("very-strong"));
        assertEquals(1.0, RelationStrength.normalize("very_strong"));
        assertEquals(1.0, RelationStrength.normalize("VERY STRONG"));
        assertEquals(1.0, RelationStrength.normalize("  very   strong  "));
    }

    @Test
    void nullBlankOrGarbageYieldsNull() {
        assertNull(RelationStrength.normalize(null));
        assertNull(RelationStrength.normalize(""));
        assertNull(RelationStrength.normalize("   "));
        assertNull(RelationStrength.normalize("kinda-strong"));
        assertNull(RelationStrength.normalize("NaN"));
        assertNull(RelationStrength.normalize("abc"));
    }
}
