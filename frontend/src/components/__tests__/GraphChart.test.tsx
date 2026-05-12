import { describe, test, expect, vi } from 'vitest';
import { render } from '@testing-library/react';
import GraphChart from '../GraphChart';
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
  { id: 'n1', type: 'SmaliMethod', layer: 'smali', name: 'MethodA' },
  { id: 'n2', type: 'SmaliClass', layer: 'smali', name: 'ClassB' },
];
const mockEdges = [
  { source: 'n1', target: 'n2', type: 'INVOKE_VIRTUAL' },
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
});
