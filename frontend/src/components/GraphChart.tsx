import React, { useEffect, useRef, useCallback } from 'react';
import { Graph } from '@antv/g6';
import type { GraphNode, GraphEdge } from '../types';

const layerColors: Record<string, string> = {
  skill: '#4CAF50',
  category: '#2196F3',
  tool: '#FF9800',
  concept: '#9C27B0',
  parameter: '#607D8B',
  default: '#94a3b8',
};

const typeConfig: Record<string, { size: number }> = {
  Skill: { size: 32 },
  Category: { size: 28 },
  Tool: { size: 24 },
  Concept: { size: 20 },
  Parameter: { size: 14 },
  External: { size: 10 },
};

const edgeColors: Record<string, string> = {
  DEPENDS_ON: '#2196F3',
  CONFLICTS_WITH: '#ef4444',
  COMPLEMENTS: '#4CAF50',
  EXTENDS: '#9C27B0',
  USES_TOOL: '#FF9800',
  BELONGS_TO: '#00BCD4',
  IMPLEMENTS: '#3F51B5',
  REQUIRES_PARAM: '#607D8B',
  CONTAINS: '#94a3b8',
};

/**
 * Maps a relation edge's canonical `weight` (0..1) to a stroke width so the graph *shows* relation
 * strength — thicker = stronger. Backward-compatible: a non-relation (structural) edge keeps 0.8 and
 * a relation edge with no/invalid weight keeps the historical 1.5, so unweighted graphs look
 * unchanged. Weighted edges spread across [1.2, 4.5] (weak→thin, strong→thick).
 */
export function edgeLineWidth(weight: number | undefined, isRelationEdge: boolean): number {
  if (!isRelationEdge) return 0.8;
  if (typeof weight === 'number' && !Number.isNaN(weight) && weight >= 0 && weight <= 1) {
    return Math.round((1.2 + weight * 3.3) * 100) / 100;
  }
  return 1.5;
}

/**
 * Edge label text: the relation type (underscores → spaces), with the numeric `weight` appended when
 * known, else the raw `strength` label when present. Lets a highlighted edge surface how strong the
 * relation is, not just its type.
 */
export function edgeLabelText(type?: string, weight?: number, strength?: string): string {
  const base = String(type ?? '').replace(/_/g, ' ');
  if (typeof weight === 'number' && !Number.isNaN(weight)) return `${base} · ${weight}`;
  if (strength) return `${base} · ${strength}`;
  return base;
}

function getNodeSummary(node: GraphNode): string {
  const parts: string[] = [];
  if (node.displayName && node.displayName !== node.name) {
    parts.push(`aka: ${node.displayName}`);
  }
  if (node.type === 'Skill') {
    if (node.category) parts.push(`category: ${String(node.category)}`);
    if (node.difficulty) parts.push(String(node.difficulty));
  }
  if (node.type === 'Tool') {
    if (node.version) parts.push(`v${String(node.version)}`);
  }
  if (node.type === 'Category') {
    if (node.skillCount) parts.push(`${String(node.skillCount)} skills`);
  }
  return parts.join(' ');
}

interface HighlightPath {
  nodeIds: Set<string>;
  edgeKeys: Set<string>;
}

interface Props {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick?: (nodeId: string) => void;
  layout?: string;
  highlightPath?: HighlightPath;
}

const GraphChart: React.FC<Props> = ({ nodes, edges, onNodeClick, layout = 'force', highlightPath }) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const graphRef = useRef<Graph | null>(null);
  const clickHandlerRef = useRef(onNodeClick);
  clickHandlerRef.current = onNodeClick;

  const buildGraphData = useCallback(() => {
    const hasHighlight = highlightPath && highlightPath.nodeIds.size > 0;

    const gNodes = nodes.map((n) => {
      const cfg = typeConfig[n.type] ?? typeConfig.External;
      const color = layerColors[n.layer] ?? layerColors.default;
      const isHighlighted = hasHighlight ? highlightPath!.nodeIds.has(n.id) : true;

      return {
        id: n.id,
        data: {
          type: 'circle',
          keyShape: {
            r: (isHighlighted && hasHighlight) ? cfg.size / 2 + 3 : cfg.size / 2,
            fill: isHighlighted ? color : '#d1d5db',
            stroke: (isHighlighted && hasHighlight) ? '#f59e0b' : '#fff',
            lineWidth: (isHighlighted && hasHighlight) ? 3 : 1,
            opacity: isHighlighted ? 1 : 0.25,
          },
          halo: { fill: color, opacity: (isHighlighted && hasHighlight) ? 0.3 : 0 },
          labelShape: {
            text: (n.displayName || n.name || n.id).split('.').pop() || n.displayName || n.name || n.id,
            position: 'bottom',
            fontSize: (isHighlighted && hasHighlight) ? 12 : (n.type === 'Skill' || n.type === 'Category' ? 10 : 8),
            fill: isHighlighted ? '#1e293b' : '#94a3b8',
            wordWrap: true,
            maxWidth: 100,
          },
          labelBackgroundShape: { fill: '#fff', opacity: isHighlighted ? 0.95 : 0.6 },
        },
        style: { keyShape: { fill: isHighlighted ? color : '#d1d5db' } },
      };
    });

    const gEdges = edges
      .filter((e) => e.source && e.target && nodes.some((n) => n.id === e.source) && nodes.some((n) => n.id === e.target))
      .map((e, i) => {
        const color = edgeColors[e.type] ?? '#cbd5e1';
        const edgeKey = `${e.source}-${e.target}`;
        const isHighlighted = hasHighlight ? highlightPath!.edgeKeys.has(edgeKey) : true;
        const isRelationEdge = e.type && !e.type.startsWith('CONTAINS');

        return {
          id: `edge-${i}`,
          source: e.source,
          target: e.target,
          data: {
            type: 'quadratic',
            keyShape: {
              stroke: isHighlighted ? color : '#e2e8f0',
              lineWidth: (isHighlighted && hasHighlight) ? 3 : edgeLineWidth(e.weight, !!isRelationEdge),
              opacity: isHighlighted ? 1 : 0.15,
              lineDash: e.type === 'CONFLICTS_WITH' ? [4, 4] : (e.type === 'IMPLEMENTS' ? [6, 3] : undefined),
              endArrow: (isHighlighted && hasHighlight) ? { fill: color, size: 8 } : (isRelationEdge ? { fill: color, size: 4 } : undefined),
            },
            labelShape: (isRelationEdge && isHighlighted) ? {
              text: edgeLabelText(e.type, e.weight, e.strength),
              fontSize: 8,
              fill: color,
              background: { fill: '#fff', opacity: 0.9, padding: [2, 4] },
            } : undefined,
          },
        };
      });

    return { nodes: gNodes, edges: gEdges };
  }, [nodes, edges, highlightPath]);

  useEffect(() => {
    if (!containerRef.current) return;

    if (graphRef.current) {
      graphRef.current.setData(buildGraphData());
      graphRef.current.render();
      return;
    }

    const layoutType = layout === 'dagre' ? 'dagre' : layout === 'circular' ? 'circular' : 'force';

    const graph = new Graph({
      container: containerRef.current,
      autoFit: 'view',
      data: buildGraphData(),
      layout: {
        type: layoutType,
        preventOverlap: true,
        nodeSize: 20,
      },
      node: {
        style: { keyShape: { fill: '#94a3b8' } },
      },
      edge: {
        style: { keyShape: { stroke: '#cbd5e1' } },
      },
      behaviors: [
        'drag-canvas',
        'zoom-canvas',
        'drag-element',
        { type: 'hover-activate', degree: 1, inactiveState: { keyShape: { opacity: 0.15 } } },
      ],
      plugins: [
        { type: 'minimap', position: 'right-bottom', size: [160, 100] },
        {
          type: 'tooltip',
          getContent: (evt: { target: { id: string } }) => {
            const nodeId = evt.target?.id;
            if (!nodeId) return '';
            const node = nodes.find((n) => n.id === nodeId);
            if (!node) return '';
            const summary = getNodeSummary(node);
            return summary
              ? `<div style="padding:4px 8px;font-size:12px;color:#1e293b;max-width:300px;word-break:break-all;background:#fff;border:1px solid #e2e8f0;border-radius:4px;">${summary}</div>`
              : '';
          },
        },
      ],
      animation: false,
    });

    graph.on('node:click', (evt: any) => {
      const nodeId = evt?.target?.id;
      if (nodeId && clickHandlerRef.current) {
        clickHandlerRef.current(nodeId);
      }
    });

    graph.render();
    graphRef.current = graph;

    return () => {
      graph.destroy();
      graphRef.current = null;
    };
  }, [nodes, edges, layout, buildGraphData, highlightPath]);

  return (
    <div
      ref={containerRef}
      style={{ width: '100%', height: '600px', border: '1px solid #e2e8f0', borderRadius: 4, background: '#fafbfc' }}
    />
  );
};

export default GraphChart;
