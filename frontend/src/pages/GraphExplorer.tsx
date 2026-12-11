import React, { useEffect, useState, useCallback, useMemo } from 'react';
import { Typography, Input, Select, Space, Spin, Button, Tag, Empty } from 'antd';
import { useSearchParams, useParams } from 'react-router-dom';
import { ReloadOutlined } from '@ant-design/icons';
import GraphChart from '../components/GraphChart';
import NodeDetail from '../components/NodeDetail';
import { getFullGraph, getNeighbors, searchNodes, getNode } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title, Text } = Typography;
const { Search } = Input;

const layerLegend: Record<string, { color: string; label: string }> = {
  skill: { color: '#4CAF50', label: 'Skill' },
  category: { color: '#2196F3', label: 'Category' },
  tool: { color: '#FF9800', label: 'Tool' },
  concept: { color: '#9C27B0', label: 'Concept' },
  parameter: { color: '#607D8B', label: 'Parameter' },
};

const edgeLegend: Record<string, { color: string; label: string }> = {
  DEPENDS_ON: { color: '#2196F3', label: 'Depends On' },
  CONFLICTS_WITH: { color: '#ef4444', label: 'Conflicts With' },
  COMPLEMENTS: { color: '#4CAF50', label: 'Complements' },
  EXTENDS: { color: '#9C27B0', label: 'Extends' },
  USES_TOOL: { color: '#FF9800', label: 'Uses Tool' },
  BELONGS_TO: { color: '#00BCD4', label: 'Belongs To' },
  IMPLEMENTS: { color: '#3F51B5', label: 'Implements' },
  REQUIRES_PARAM: { color: '#607D8B', label: 'Requires Param' },
  CONTAINS: { color: '#94a3b8', label: 'Contains' },
};

const GraphExplorer: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [searchParams] = useSearchParams();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const [selectedNodeDetail, setSelectedNodeDetail] = useState<GraphNode | null>(null);
  const [layout, setLayout] = useState('force');
  const [edgeFilter, setEdgeFilter] = useState<string[]>([]);
  const [nodeTypeFilter, setNodeTypeFilter] = useState<string[]>([]);

  const loadFullGraph = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const result = await getFullGraph(500, projectId);
      setNodes((result.nodes as GraphNode[]) || []);
      setEdges((result.edges as GraphEdge[]) || []);
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : 'Failed to load graph');
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  const loadNeighbors = useCallback(async (nodeId: string, depth: number) => {
    setLoading(true);
    try {
      const result = await getNeighbors(nodeId, depth, projectId);
      setNodes((result.nodes as GraphNode[]) || []);
      setEdges((result.edges as GraphEdge[]) || []);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    const nodeId = searchParams.get('node');
    if (nodeId) {
      loadNeighbors(nodeId, 2);
    } else {
      loadFullGraph();
    }
  }, [searchParams, loadFullGraph, loadNeighbors]);

  const handleSearch = async (query: string) => {
    if (!query.trim()) {
      loadFullGraph();
      return;
    }
    setLoading(true);
    try {
      const results = await searchNodes(query, 20, projectId);
      if (results.length > 0) {
        const firstNode = results[0];
        const neighborResult = await getNeighbors(firstNode.id, 2, projectId);
        const allNodes = [...results, ...((neighborResult.nodes as GraphNode[]) || [])];
        const uniqueMap = new Map<string, GraphNode>();
        allNodes.forEach((n) => uniqueMap.set(n.id, n));
        setNodes(Array.from(uniqueMap.values()));
        setEdges((neighborResult.edges as GraphEdge[]) || []);
      } else {
        setNodes([]);
        setEdges([]);
      }
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  };

  const handleNodeClick = async (nodeId: string) => {
    try {
      const node = await getNode(nodeId, projectId);
      setSelectedNode(node);
      setSelectedNodeDetail(node);
      setDetailOpen(true);
    } catch {
      setSelectedNodeDetail(null);
    }
  };

  const edgeTypeCounts = useMemo(() => {
    const counts: Record<string, number> = {};
    edges.forEach((e) => {
      const t = e.type || 'UNKNOWN';
      counts[t] = (counts[t] || 0) + 1;
    });
    return counts;
  }, [edges]);

  const nodeTypeCounts = useMemo(() => {
    const counts: Record<string, number> = {};
    nodes.forEach((n) => {
      const t = n.type || 'Unknown';
      counts[t] = (counts[t] || 0) + 1;
    });
    return counts;
  }, [nodes]);

  const filteredData = useMemo(() => {
    let filteredNodes = nodes;
    if (nodeTypeFilter.length > 0) {
      filteredNodes = nodes.filter((n) => nodeTypeFilter.includes(n.type));
    }

    const filteredEdges = edges.filter((e) => {
      if (edgeFilter.length > 0 && !edgeFilter.includes(e.type)) return false;
      return filteredNodes.some((n) => n.id === e.source) && filteredNodes.some((n) => n.id === e.target);
    });

    const usedNodeIds = new Set<string>();
    filteredEdges.forEach((e) => { usedNodeIds.add(e.source); usedNodeIds.add(e.target); });
    const finalNodes = nodeTypeFilter.length === 0
      ? filteredNodes
      : filteredNodes.filter((n) => usedNodeIds.has(n.id));

    return { nodes: finalNodes, edges: filteredEdges };
  }, [nodes, edges, edgeFilter, nodeTypeFilter]);

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
        <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Knowledge Graph</Title>
        <Text type="secondary" style={{ display: 'block', fontSize: 13, marginTop: 2 }}>
          Interactive visualization of the skill knowledge graph with filtering and search
        </Text>
        <Space size={16}>
          {Object.entries(layerLegend).map(([key, val]) => (
            <Tag key={key} style={{ color: val.color, borderColor: val.color, fontSize: 12 }}>{val.label}</Tag>
          ))}
        </Space>
      </div>

      <div style={{ display: 'flex', gap: 8, marginBottom: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        <Space>
          <Tag color="blue">{nodes.length} nodes</Tag>
          <Tag color="cyan">{edges.length} edges</Tag>
        </Space>
        {Object.entries(edgeTypeCounts).slice(0, 6).map(([type, count]) => {
          const legend = edgeLegend[type];
          return (
            <Tag key={type} style={{ color: legend?.color ?? '#94a3b8', borderColor: legend?.color ?? '#94a3b8', fontSize: 11 }}>
              {legend?.label ?? type}: {count}
            </Tag>
          );
        })}
      </div>

      <Space style={{ marginBottom: 16 }} wrap>
        <Search
          placeholder="Search nodes..."
          allowClear
          enterButton
          style={{ width: 300 }}
          onSearch={handleSearch}
        />
        <Select
          value={layout}
          onChange={setLayout}
          style={{ width: 130 }}
          options={[
            { value: 'force', label: 'Force Layout' },
            { value: 'dagre', label: 'Dagre (Tree)' },
            { value: 'circular', label: 'Circular' },
          ]}
        />
        <Select
          mode="multiple"
          placeholder="Filter node types"
          value={nodeTypeFilter}
          onChange={setNodeTypeFilter}
          style={{ minWidth: 160, maxWidth: 300 }}
          options={Object.entries(nodeTypeCounts).map(([type, count]) => ({
            value: type, label: `${type} (${count})`,
          }))}
          allowClear
        />
        <Select
          mode="multiple"
          placeholder="Filter edge types"
          value={edgeFilter}
          onChange={setEdgeFilter}
          style={{ minWidth: 160, maxWidth: 300 }}
          options={Object.entries(edgeTypeCounts).map(([type, count]) => ({
            value: type, label: `${edgeLegend[type]?.label ?? type} (${count})`,
          }))}
          allowClear
        />
        <Button icon={<ReloadOutlined />} onClick={loadFullGraph} loading={loading}>
          Reload
        </Button>
      </Space>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>
      ) : filteredData.nodes.length > 0 ? (
        <div style={{ position: 'relative' }}>
          <GraphChart nodes={filteredData.nodes} edges={filteredData.edges} onNodeClick={handleNodeClick} layout={layout} />
          {selectedNodeDetail && (
            <div style={{
              position: 'absolute',
              top: 8,
              right: 8,
              width: 280,
              background: '#fff',
              border: '1px solid #e2e8f0',
              borderRadius: 4,
              padding: 12,
              zIndex: 10,
              maxHeight: 'calc(100% - 16px)',
              overflow: 'auto',
            }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
                <Typography.Text strong style={{ fontSize: 13 }}>{selectedNodeDetail.displayName || selectedNodeDetail.name}</Typography.Text>
                <a onClick={() => setSelectedNodeDetail(null)} style={{ fontSize: 12 }}>Close</a>
              </div>
              <Tag style={{ marginBottom: 8 }}>{selectedNodeDetail.type}</Tag>
              <Tag color="blue">{selectedNodeDetail.layer}</Tag>
              <div style={{ marginTop: 8 }}>
                <Typography.Text style={{ fontSize: 11, color: '#64748b' }}>ID: {selectedNodeDetail.id}</Typography.Text>
              </div>
            </div>
          )}
        </div>
      ) : loadError ? (
        <Empty description={<span style={{ color: '#ef4444' }}>{loadError}</span>}>
          <Button type="primary" onClick={loadFullGraph}>Retry</Button>
        </Empty>
      ) : (
        <div style={{ textAlign: 'center', padding: 80, color: '#64748b' }}>
          No graph data. Import a skill definition file to get started.
        </div>
      )}

      <NodeDetail
        node={selectedNode}
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
        onRenamed={() => {
          if (selectedNode) handleNodeClick(selectedNode.id);
          loadFullGraph();
        }}
        projectId={projectId}
      />
    </div>
  );
};

export default GraphExplorer;
