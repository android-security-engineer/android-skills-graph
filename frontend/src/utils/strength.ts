// Presentation helpers for a skill relation's strength — shared by the graph viz and the relation
// list views so "how strong is this relation" is surfaced consistently. The backend models the
// canonical numeric `weight` in [0,1] (derived from the raw `strength` label); these turn it into a
// short display label and a coarse tier without inventing values when weight is unknown.

export type StrengthTier = 'weak' | 'medium' | 'strong';

/**
 * Short label for an edge's strength: the numeric `weight` (trimmed of trailing zeros) when known,
 * else the raw `strength` string, else `null` so callers can omit the badge entirely rather than
 * render an empty one.
 */
export function strengthLabel(weight?: number, strength?: string): string | null {
  if (typeof weight === 'number' && !Number.isNaN(weight)) {
    return weight.toFixed(2).replace(/\.?0+$/, '');
  }
  if (strength && strength.trim()) {
    return strength.trim();
  }
  return null;
}

/**
 * Buckets a numeric weight into a coarse tier. Thresholds mirror the backend ordinal anchors
 * (weak≈0.33 / medium≈0.66 / strong≈1.0): the midpoints 0.34 and 0.67 split the three bands.
 * Returns `null` when the weight is unknown/invalid so the caller uses a neutral color.
 */
export function strengthTier(weight?: number): StrengthTier | null {
  if (typeof weight !== 'number' || Number.isNaN(weight)) {
    return null;
  }
  if (weight >= 0.67) return 'strong';
  if (weight >= 0.34) return 'medium';
  return 'weak';
}
