import React, { useState, useCallback, useEffect } from 'react';
import { Typography, Space, Button, Select, Spin, Card, Steps, Tag, Empty, InputNumber } from 'antd';
import { SwapRightOutlined, NodeIndexOutlined } from '@ant-design/icons';
import { useParams, useSearchParams } from 'react-router-dom';
import GraphChart from '../components/GraphChart';
import { findPath, getCallChain, searchNodes } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title, Text } = Typography;

const chainEdgeTypeOptions = [
  { value: 'INVOKE_VIRTUAL', label: 'Invoke Virtual' },
  { value: 'INVOKE_DIRECT', label: 'Invoke Direct' },
  { value: 'INVOKE_STATIC', label: 'Invoke Static' },
  { value: 'INVOKE_INTERFACE', label: 'Invoke Interface' },
  { value: 'INVOKE_SUPER', label: 'Invoke Super' },
  { value: 'JNI_CALL', label: 'JNI Call' },
  { value: 'CONTAINS', label: 'Contains' },
];

const defaultEdgeTypes = ['INVOKE_VIRTUAL', 'INVOKE_DIRECT', 'INVOKE_STATIC', 'INVOKE_INTERFACE', 'JNI_CALL'];

const ChainExplorer: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [searchParams] = useSearchParams();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [mode, setMode] = useState<'path' | 'chain'>('path');

  const [sourceId, setSourceId] = useState<string>('');
  const [targetId, setTargetId] = useState<string>('');
  const [chainDepth, setChainDepth] = useState(5);
  const [chainEdgeTypes, setChainEdgeTypes] = useState<string[]>(defaultEdgeTypes);

  const [highlightNodeIds, setHighlightNodeIds] = useState<Set<string>>(new Set());
  const [highlightEdgeKeys, setHighlightEdgeKeys] = useState<Set<string>>(new Set());

  const [sourceOptions, setSourceOptions] = useState<{ value: string; label: string }[]>([]);
  const [targetOptions, setTargetOptions] = useState<{ value: string; label: string }[]>([]);

  useEffect(() => {
    const source = searchParams.get('source');
    const target = searchParams.get('target');
    if (source) setSourceId(source);
    if (target) setTargetId(target);
  }, []);

  const handleSearch = useCallback(async (query: string, setter: (v: string) => void, setOpts: (v: { value: string; label: string }[]) => void) => {
    if (!query.trim() || query.length < 2) return;
    try {
      const results = await searchNodes(query, 20, projectId);
      const opts = results.map((n) => ({
        value: n.id,
        label: n.displayName || n.name || n.id,
      }));
      setOpts(opts);
    } catch {
      // ignore
    }
  }, [projectId]);

  const handleFindPath = useCallback(async () => {
    if (!sourceId || !targetId) return;
    setLoading(true);
    try {
      const result = await findPath(sourceId, targetId, projectId);
      const pathNodes = (result.nodes as GraphNode[]) || [];
      const pathEdges = (result.edges as GraphEdge[]) || [];
      setNodes(pathNodes);
      setEdges(pathEdges);
      setHighlightNodeIds(new Set(pathNodes.map((n) => String(n.id))));
      setHighlightEdgeKeys(new Set(pathEdges.map((e) => `${e.source}-${e.target}`)));
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [sourceId, targetId, projectId]);

  const handleFindCallChain = useCallback(async () => {
    if (!sourceId) return;
    setLoading(true);
    try {
      const result = await getCallChain(sourceId, chainDepth, chainEdgeTypes);
      const chainNodes = (result.nodes as GraphNode[]) || [];
      const chainEdges = (result.edges as GraphEdge[]) || [];
      setNodes(chainNodes);
      setEdges(chainEdges);
      setHighlightNodeIds(new Set());
      setHighlightEdgeKeys(new Set());
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [sourceId, chainDepth, chainEdgeTypes]);

  const handleNodeClick = useCallback((nodeId: string) => {
    if (mode === 'path') {
      if (!sourceId) setSourceId(nodeId);
      else if (!targetId) setTargetId(nodeId);
    } else {
      setSourceId(nodeId);
    }
  }, [mode, sourceId, targetId]);

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>Chain Explorer</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Trace method call chains and find shortest paths between code nodes
      </Text>

      <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
        <Space direction="vertical" style={{ width: '100%' }} size={12}>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <Select
              value={mode}
              onChange={setMode}
              style={{ width: 160 }}
              options={[
                { value: 'path', label: 'Shortest Path' },
                { value: 'chain', label: 'Call Chain' },
              ]}
            />
          </div>

          {mode === 'path' ? (
            <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
              <Select
                showSearch
                placeholder="Source node (type to search)"
                value={sourceId || undefined}
                onSearch={(v) => handleSearch(v, setSourceId, setSourceOptions)}
                onChange={setSourceId}
                style={{ minWidth: 280 }}
                filterOption={false}
                options={sourceOptions}
              />
              <SwapRightOutlined style={{ color: '#94a3b8' }} />
              <Select
                showSearch
                placeholder="Target node (type to search)"
                value={targetId || undefined}
                onSearch={(v) => handleSearch(v, setTargetId, setTargetOptions)}
                onChange={setTargetId}
                style={{ minWidth: 280 }}
                filterOption={false}
                options={targetOptions}
              />
              <Button type="primary" onClick={handleFindPath} loading={loading} disabled={!sourceId || !targetId}>
                Find Path
              </Button>
            </div>
          ) : (
            <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
              <Select
                showSearch
                placeholder="Start method (type to search)"
                value={sourceId || undefined}
                onSearch={(v) => handleSearch(v, setSourceId, setSourceOptions)}
                onChange={setSourceId}
                style={{ minWidth: 300 }}
                filterOption={false}
                options={sourceOptions}
              />
              <InputNumber
                value={chainDepth}
                onChange={(v) => setChainDepth(v ?? 5)}
                min={1} max={10}
                style={{ width: 100 }}
                addonBefore="Depth"
              />
              <Select
                mode="multiple"
                placeholder="Edge types"
                value={chainEdgeTypes}
                onChange={setChainEdgeTypes}
                style={{ minWidth: 200, maxWidth: 400 }}
                options={chainEdgeTypeOptions}
                allowClear
              />
              <Button type="primary" onClick={handleFindCallChain} loading={loading} disabled={!sourceId}>
                Trace Chain
              </Button>
            </div>
          )}

          {(sourceId || targetId) && (
            <Space size={4} wrap>
              {sourceId && <Tag color="blue" closable onClose={() => setSourceId('')}>From: {sourceId.split(':').pop()?.substring(0, 40)}</Tag>}
              {targetId && mode === 'path' && <Tag color="green" closable onClose={() => setTargetId('')}>To: {targetId.split(':').pop()?.substring(0, 40)}</Tag>}
            </Space>
          )}
        </Space>
      </Card>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>
      ) : nodes.length > 0 ? (
        <>
          <div style={{ marginBottom: 12, display: 'flex', gap: 8, alignItems: 'center' }}>
            <Tag color="blue"><NodeIndexOutlined /> {nodes.length} nodes</Tag>
            <Tag color="cyan">{edges.length} edges</Tag>
            {mode === 'path' && highlightNodeIds.size > 0 && (
              <Tag color="orange">Path length: {highlightNodeIds.size} steps</Tag>
            )}
          </div>

          {mode === 'path' && edges.length > 0 && (
            <Card size="small" title="Path Steps" style={{ marginBottom: 12, borderRadius: 4, border: '1px solid #e2e8f0' }}>
              <Steps
                size="small"
                current={-1}
                items={nodes.map((n, i) => ({
                  title: <Text style={{ fontSize: 12 }}>{(n.displayName || n.name || String(n.id)).split('.').pop()}</Text>,
                  description: (
                    <div>
                      <Tag style={{ fontSize: 10 }}>{n.type}</Tag>
                      <Tag style={{ fontSize: 10 }}>{n.layer}</Tag>
                      {i < edges.length && edges[i] && (
                        <Tag color="orange" style={{ fontSize: 10 }}>{edges[i].type}</Tag>
                      )}
                    </div>
                  ),
                }))}
              />
            </Card>
          )}

          <GraphChart
            nodes={nodes}
            edges={edges}
            onNodeClick={handleNodeClick}
            layout="dagre"
            highlightPath={highlightNodeIds.size > 0 ? { nodeIds: highlightNodeIds, edgeKeys: highlightEdgeKeys } : undefined}
          />
        </>
      ) : (
        <Empty description={sourceId || targetId ? 'No chain data found' : 'Select nodes and query a code chain'} />
      )}
    </div>
  );
};

export default ChainExplorer;
