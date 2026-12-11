import { describe, test, expect } from 'vitest';
import { strengthLabel, strengthTier } from '../strength';

describe('strengthLabel', () => {
  test('numeric weight wins and trailing zeros are trimmed', () => {
    expect(strengthLabel(0.8)).toBe('0.8');
    expect(strengthLabel(0.66)).toBe('0.66');
    expect(strengthLabel(1)).toBe('1');
    expect(strengthLabel(0)).toBe('0');
  });

  test('falls back to the raw strength string when weight is absent', () => {
    expect(strengthLabel(undefined, 'strong')).toBe('strong');
    expect(strengthLabel(undefined, '  weak ')).toBe('weak');
  });

  test('weight takes precedence over a raw strength string', () => {
    expect(strengthLabel(0.5, 'strong')).toBe('0.5');
  });

  test('null when nothing usable is present', () => {
    expect(strengthLabel()).toBeNull();
    expect(strengthLabel(NaN)).toBeNull();
    expect(strengthLabel(undefined, '')).toBeNull();
    expect(strengthLabel(undefined, '   ')).toBeNull();
  });
});

describe('strengthTier', () => {
  test('buckets weight into weak / medium / strong at the anchor midpoints', () => {
    expect(strengthTier(0.1)).toBe('weak');
    expect(strengthTier(0.33)).toBe('weak');
    expect(strengthTier(0.34)).toBe('medium');
    expect(strengthTier(0.66)).toBe('medium');
    expect(strengthTier(0.67)).toBe('strong');
    expect(strengthTier(1)).toBe('strong');
  });

  test('null when the weight is unknown or invalid', () => {
    expect(strengthTier()).toBeNull();
    expect(strengthTier(NaN)).toBeNull();
  });
});
