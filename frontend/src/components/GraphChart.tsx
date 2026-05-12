import React, { useEffect, useRef, useCallback } from 'react';
import { Graph } from '@antv/g6';
import type { GraphNode, GraphEdge } from '../types';

const layerColors: Record<string, string> = {
  apk: '#2563eb',
  smali: '#0891b2',
  native: '#d97706',
  java: '#dc2626',
  external: '#94a3b8',
};

const typeConfig: Record<string, { size: number }> = {
  AndroidManifest: { size: 40 },
  Activity: { size: 32 },
  SmaliClass: { size: 28 },
  SmaliMethod: { size: 18 },
  SmaliField: { size: 12 },
  NativeFunction: { size: 20 },
  NativeExport: { size: 22 },
  External: { size: 10 },
};

const edgeColors: Record<string, string> = {
  CONTAINS: '#94a3b8',
  SMALI_EXTENDS: '#2563eb',
  SMALI_IMPLEMENTS: '#0891b2',
  INVOKE_VIRTUAL: '#f59e0b',
  INVOKE_DIRECT: '#f97316',
  INVOKE_STATIC: '#ef4444',
  INVOKE_INTERFACE: '#8b5cf6',
  INVOKE_SUPER: '#6366f1',
  INVOKE_UNKNOWN: '#a3a3a3',
  JNI_CALL: '#10b981',
  NATIVE_CALLS: '#d97706',
  DECLARES: '#2563eb',
  USES_PERMISSION: '#dc2626',
};

function fmtType(descriptor: string): string {
  return descriptor
    .replace(/^\[/, '[]')
    .replace(/^L(.+);$/, '$1')
    .replace(/\//g, '.')
    .replace(/[$]/g, '.');
}

function getNodeSummary(node: GraphNode): string {
  const parts: string[] = [];
  if (node.displayName && node.displayName !== node.name) {
    parts.push(`aka: ${node.displayName}`);
  }
  if (node.accessFlags) parts.push(String(node.accessFlags));
  if (node.type === 'SmaliMethod' && node.returnType) {
    parts.push(`→ ${fmtType(String(node.returnType))}`);
  }
  if (node.type === 'SmaliField' && node.fieldType) {
    parts.push(`: ${fmtType(String(node.fieldType))}`);
  }
  if (node.type === 'SmaliClass' && node.superDescriptor) {
    parts.push(`extends ${fmtType(String(node.superDescriptor))}`);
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
      const color = layerColors[n.layer] ?? '#94a3b8';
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
            fontSize: (isHighlighted && hasHighlight) ? 12 : (n.type === 'SmaliClass' ? 10 : 8),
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
        const isInvoke = e.type?.startsWith('INVOKE');
        const edgeKey = `${e.source}-${e.target}`;
        const isHighlighted = hasHighlight ? highlightPath!.edgeKeys.has(edgeKey) : true;

        return {
          id: `edge-${i}`,
          source: e.source,
          target: e.target,
          data: {
            type: 'quadratic',
            keyShape: {
              stroke: isHighlighted ? color : '#e2e8f0',
              lineWidth: (isHighlighted && hasHighlight) ? 3 : (isInvoke ? 1.5 : 0.8),
              opacity: isHighlighted ? 1 : 0.15,
              lineDash: e.type === 'SMALI_IMPLEMENTS' ? [4, 4] : undefined,
              endArrow: (isHighlighted && hasHighlight) ? { fill: color, size: 8 } : (isInvoke ? { fill: color, size: 4 } : undefined),
            },
            labelShape: (isInvoke && isHighlighted) ? {
              text: String(e.invokeType ?? e.type ?? '').replace('INVOKE_', ''),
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
