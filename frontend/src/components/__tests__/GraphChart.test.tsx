import { describe, test, expect, vi } from 'vitest';
import { render } from '@testing-library/react';
import GraphChart, { edgeLineWidth, edgeLabelText } from '../GraphChart';
import { Graph } from '@antv/g6';

// Mock AntV G6 — canvas not available in jsdom
// Must use 'function' syntax so 'new Graph()' works (arrow functions cannot be constructors)
const mockDestroy = vi.fn();
const mockRender = vi.fn();
const mockOn = vi.fn();

vi.mock('@antv/g6', () => ({
  Graph: vi.fn().mockImplementation(function () {
    this.data = vi.fn().mockReturnThis();
    this.render = mockRender;
    this.destroy = mockDestroy;
    this.on = mockOn;
    this.setData = vi.fn().mockReturnThis();
    this.fitView = vi.fn();
    return this;
  }),
}));

const mockNodes = [
  { id: 'n1', type: 'Skill', layer: 'skill', name: 'Skill A' },
  { id: 'n2', type: 'Skill', layer: 'skill', name: 'Skill B' },
];
const mockEdges = [
  { source: 'n1', target: 'n2', type: 'DEPENDS_ON' },
];

describe('GraphChart', () => {
  test('renders without crashing', () => {
    const { container } = render(
      <GraphChart nodes={mockNodes} edges={mockEdges} />,
    );
    expect(container).toBeTruthy();
  });

  test('renders container div', () => {
    const { container } = render(
      <GraphChart nodes={mockNodes} edges={mockEdges} />,
    );
    const div = container.querySelector('div');
    expect(div).toBeTruthy();
    expect(div?.style.height).toBe('600px');
  });

  test('creates G6 Graph on mount', () => {
    render(
      <GraphChart nodes={mockNodes} edges={mockEdges} />,
    );
    expect(Graph).toHaveBeenCalled();
  });

  test('renders weighted relation edges without crashing', () => {
    const weightedEdges = [
      { source: 'n1', target: 'n2', type: 'DEPENDS_ON', weight: 0.8, strength: 'strong' },
    ];
    const { container } = render(
      <GraphChart nodes={mockNodes} edges={weightedEdges} />,
    );
    expect(container).toBeTruthy();
  });
});

describe('edgeLineWidth', () => {
  test('structural (non-relation) edges keep the thin 0.8 width', () => {
    expect(edgeLineWidth(0.9, false)).toBe(0.8);
    expect(edgeLineWidth(undefined, false)).toBe(0.8);
  });

  test('relation edge without a usable weight keeps the historical 1.5', () => {
    expect(edgeLineWidth(undefined, true)).toBe(1.5);
    expect(edgeLineWidth(NaN, true)).toBe(1.5);
    expect(edgeLineWidth(1.4, true)).toBe(1.5); // out of [0,1] → treated as unknown
    expect(edgeLineWidth(-0.2, true)).toBe(1.5);
  });

  test('weight maps monotonically across [1.2, 4.5]', () => {
    expect(edgeLineWidth(0, true)).toBe(1.2);
    expect(edgeLineWidth(1, true)).toBe(4.5);
    // stronger weight → strictly thicker stroke
    expect(edgeLineWidth(0.66, true)).toBeGreaterThan(edgeLineWidth(0.33, true));
    // rounded to 2 decimals
    expect(edgeLineWidth(0.5, true)).toBe(2.85);
  });
});

describe('edgeLabelText', () => {
  test('underscores in the type become spaces', () => {
    expect(edgeLabelText('DEPENDS_ON')).toBe('DEPENDS ON');
    expect(edgeLabelText('CONFLICTS_WITH')).toBe('CONFLICTS WITH');
  });

  test('numeric weight is appended when known', () => {
    expect(edgeLabelText('DEPENDS_ON', 0.8)).toBe('DEPENDS ON · 0.8');
    expect(edgeLabelText('DEPENDS_ON', 0)).toBe('DEPENDS ON · 0');
  });

  test('falls back to the raw strength label when weight is absent', () => {
    expect(edgeLabelText('COMPLEMENTS', undefined, 'strong')).toBe('COMPLEMENTS · strong');
  });

  test('bare type when neither weight nor strength is present', () => {
    expect(edgeLabelText('USES_TOOL')).toBe('USES TOOL');
    expect(edgeLabelText(undefined)).toBe('');
  });
});
