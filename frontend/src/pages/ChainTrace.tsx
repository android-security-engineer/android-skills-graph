import React, { useState, useCallback, useEffect } from 'react';
import {
  Typography,
  Card,
  Input,
  Button,
  Space,
  Spin,
  Empty,
  Tag,
  Row,
  Col,
  Statistic,
  Alert,
  Select,
  Divider,
} from 'antd';
import { SwapRightOutlined, SearchOutlined, AimOutlined, BranchesOutlined } from '@ant-design/icons';
import { useParams, useSearchParams, useNavigate } from 'react-router-dom';
import GraphChart from '../components/GraphChart';
import NodeDetail from '../components/NodeDetail';
import {
  searchNodes,
  getCallChain,
  getCallers,
  findPath,
  getReachability,
  getNode,
} from '../services/api';
import type { GraphNode, GraphEdge, CallersResult, ReachabilityResult } from '../types';

const { Title, Text, Link } = Typography;

interface ChainData {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

const ChainTrace: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();

  const [query, setQuery] = useState(searchParams.get('source') ?? '');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [searching, setSearching] = useState(false);
  const [selectedId, setSelectedId] = useState<string | null>(searchParams.get('source'));
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);

  const [direction, setDirection] = useState<'forward' | 'backward' | 'both'>('forward');
  const [depth, setDepth] = useState(5);
  const [edgeTypes, setEdgeTypes] = useState<string[]>([]);
  const [chain, setChain] = useState<ChainData | null>(null);
  const [callers, setCallers] = useState<CallersResult | null>(null);
  const [loading, setLoading] = useState(false);

  const [targetQuery, setTargetQuery] = useState('');
  const [targetResults, setTargetResults] = useState<GraphNode[]>([]);
  const [targetSearching, setTargetSearching] = useState(false);
  const [targetId, setTargetId] = useState<string | null>(null);
  const [path, setPath] = useState<ChainData | null>(null);
  const [reachability, setReachability] = useState<ReachabilityResult | null>(null);
  const [pathLoading, setPathLoading] = useState(false);

  const [detailNode, setDetailNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);

  const openNodeDetail = useCallback(async (nodeId: string) => {
    try {
      const node = await getNode(nodeId, projectId);
      setDetailNode(node);
      setDetailOpen(true);
    } catch {
      // ignore — graph stays interactive
    }
  }, [projectId]);

  const handleSearch = useCallback(async () => {
    if (!query.trim()) {
      setSearchResults([]);
      return;
    }
    setSearching(true);
    try {
      const results = await searchNodes(query, 20, projectId);
      setSearchResults(results);
      if (results.length === 1) setSelectedId(results[0].id);
    } catch {
      setSearchResults([]);
    } finally {
      setSearching(false);
    }
  }, [query, projectId]);

  const loadChain = useCallback(async () => {
    if (!selectedId) {
      setChain(null);
      setCallers(null);
      setSelectedNode(null);
      return;
    }
    setLoading(true);
    try {
      const node = await getNode(selectedId, projectId).catch(() => null);
      setSelectedNode(node);
      const types = edgeTypes.length > 0 ? edgeTypes : undefined;
      if (direction === 'forward') {
        const result = await getCallChain(selectedId, depth, types, projectId);
        setChain({ nodes: result.nodes ?? [], edges: result.edges ?? [] });
        setCallers(null);
      } else if (direction === 'backward') {
        const result = await getCallers(selectedId, depth, types, projectId);
        setChain({ nodes: result.nodes ?? [], edges: result.edges ?? [] });
        setCallers(result);
      } else {
        const [fwd, bwd] = await Promise.all([
          getCallChain(selectedId, depth, types, projectId),
          getCallers(selectedId, depth, types, projectId),
        ]);
        const nodeMap = new Map<string, GraphNode>();
        for (const n of [...(fwd.nodes ?? []), ...(bwd.nodes ?? [])]) nodeMap.set(n.id, n);
        const edgeMap = new Map<string, GraphEdge>();
        for (const e of [...(fwd.edges ?? []), ...(bwd.edges ?? [])]) {
          edgeMap.set(`${e.source}|${e.target}|${e.type}`, e);
        }
        setChain({ nodes: [...nodeMap.values()], edges: [...edgeMap.values()] });
        setCallers(bwd);
      }
    } catch {
      setChain(null);
      setCallers(null);
    } finally {
      setLoading(false);
    }
  }, [selectedId, direction, depth, edgeTypes, projectId]);

  useEffect(() => {
    loadChain();
  }, [loadChain]);

  const handleTargetSearch = useCallback(async () => {
    if (!targetQuery.trim()) {
      setTargetResults([]);
      return;
    }
    setTargetSearching(true);
    try {
      const results = await searchNodes(targetQuery, 10, projectId);
      setTargetResults(results);
    } catch {
      setTargetResults([]);
    } finally {
      setTargetSearching(false);
    }
  }, [targetQuery, projectId]);

  const handleFindPath = useCallback(async () => {
    if (!selectedId || !targetId) return;
    setPathLoading(true);
    try {
      const [shortest, reach] = await Promise.all([
        findPath(selectedId, targetId, projectId),
        getReachability(selectedId, targetId, 6, projectId),
      ]);
      setPath({ nodes: shortest.nodes ?? [], edges: shortest.edges ?? [] });
      setReachability(reach);
    } catch {
      setPath(null);
      setReachability(null);
    } finally {
      setPathLoading(false);
    }
  }, [selectedId, targetId, projectId]);

  const edgeTypeCounts = React.useMemo(() => {
    const counts: Record<string, number> = {};
    for (const e of chain?.edges ?? []) counts[e.type] = (counts[e.type] || 0) + 1;
    return counts;
  }, [chain]);

  const edgeTypeOptions = React.useMemo(
    () => Object.keys(edgeTypeCounts).sort().map((t) => ({ value: t, label: `${t} (${edgeTypeCounts[t]})` })),
    [edgeTypeCounts],
  );

  const pathHighlight = React.useMemo(() => {
    if (!path || path.nodes.length === 0) return undefined;
    return {
      nodeIds: new Set(path.nodes.map((n) => n.id)),
      edgeKeys: new Set(path.edges.map((e) => `${e.source}-${e.target}`)),
    };
  }, [path]);

  const goToGraph = useCallback(
    (nodeId: string) => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(nodeId)}`),
    [navigate, projectId],
  );

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <SwapRightOutlined style={{ marginRight: 8 }} />Chain Trace
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Forward call-chain tracing, reverse caller lookup, and point-to-point path analysis — all on real graph traversals.
      </Text>

      <Card style={{ marginBottom: 16 }} styles={{ body: { padding: 16 } }}>
        <Space wrap style={{ width: '100%' }}>
          <Input
            placeholder="Search start node..."
            allowClear
            prefix={<SearchOutlined />}
            style={{ width: 260 }}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onPressEnter={handleSearch}
          />
          <Button type="primary" onClick={handleSearch} loading={searching}>Search</Button>
          {searchResults.length > 0 && (
            <Select
              showSearch
              style={{ width: 320 }}
              placeholder="Select start node"
              optionFilterProp="label"
              value={selectedId ?? undefined}
              onChange={setSelectedId}
              options={searchResults.map((n) => ({
                value: n.id,
                label: `${String(n.displayName ?? n.name ?? n.id)} (${n.type})`,
              }))}
            />
          )}
          <Select
            value={direction}
            onChange={setDirection}
            style={{ width: 170 }}
            options={[
              { value: 'forward', label: 'Forward (callees)' },
              { value: 'backward', label: 'Backward (callers)' },
              { value: 'both', label: 'Both directions' },
            ]}
          />
          <Select
            value={depth}
            onChange={setDepth}
            style={{ width: 130 }}
            options={[1, 2, 3, 5, 8, 10, 15, 20].map((d) => ({ value: d, label: `Depth ${d}` }))}
          />
          <Select
            mode="multiple"
            placeholder="Edge types (all)"
            value={edgeTypes}
            onChange={setEdgeTypes}
            style={{ minWidth: 180, maxWidth: 300 }}
            options={edgeTypeOptions}
            allowClear
          />
          <Button icon={<BranchesOutlined />} onClick={loadChain} loading={loading}>Trace</Button>
        </Space>
        {selectedNode && (
          <div style={{ marginTop: 12 }}>
            <Space>
              <Tag color="blue">{selectedNode.type}</Tag>
              <Text strong style={{ fontSize: 13 }}>
                {String(selectedNode.displayName ?? selectedNode.name ?? selectedNode.id)}
              </Text>
              <Link onClick={() => goToGraph(selectedNode.id)}>View in Graph</Link>
              <Link onClick={() => openNodeDetail(selectedNode.id)}>Details</Link>
            </Space>
          </div>
        )}
      </Card>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 60 }}><Spin size="large" /></div>
      ) : chain ? (
        <>
          <Row gutter={16} style={{ marginBottom: 16 }}>
            <Col span={8}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic title="Nodes in Chain" value={chain.nodes.length} prefix={<BranchesOutlined />} />
              </Card>
            </Col>
            <Col span={8}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic title="Edges in Chain" value={chain.edges.length} />
              </Card>
            </Col>
            <Col span={8}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic
                  title="Reverse Callers"
                  value={callers ? callers.nodes.length : direction === 'forward' ? '—' : chain.nodes.length}
                />
              </Card>
            </Col>
          </Row>

          {Object.keys(edgeTypeCounts).length > 0 && (
            <Space wrap style={{ marginBottom: 12 }}>
              {Object.entries(edgeTypeCounts).map(([t, c]) => (
                <Tag key={t} color="geekblue">{t}: {c}</Tag>
              ))}
            </Space>
          )}

          <Row gutter={16}>
            <Col span={16}>
              <GraphChart
                nodes={chain.nodes}
                edges={chain.edges}
                onNodeClick={openNodeDetail}
                layout="dagre"
                highlightPath={pathHighlight}
              />
              <Text type="secondary" style={{ fontSize: 11 }}>
                DAG layout — arrows show call direction. Click any node for details. Double-click canvas to reset view.
              </Text>
            </Col>
            <Col span={8}>
              <Card
                size="small"
                title={<Space><AimOutlined />Point-to-Point Path</Space>}
                style={{ marginBottom: 16 }}
              >
                <Space.Compact style={{ width: '100%', marginBottom: 8 }}>
                  <Input
                    placeholder="Search target node..."
                    value={targetQuery}
                    onChange={(e) => setTargetQuery(e.target.value)}
                    onPressEnter={handleTargetSearch}
                  />
                  <Button onClick={handleTargetSearch} loading={targetSearching}>Find</Button>
                </Space.Compact>
                {targetResults.length > 0 && (
                  <Select
                    showSearch
                    style={{ width: '100%', marginBottom: 8 }}
                    placeholder="Select target"
                    optionFilterProp="label"
                    value={targetId ?? undefined}
                    onChange={setTargetId}
                    options={targetResults.map((n) => ({
                      value: n.id,
                      label: `${String(n.displayName ?? n.name ?? n.id)} (${n.type})`,
                    }))}
                  />
                )}
                <Button type="primary" block onClick={handleFindPath} loading={pathLoading} disabled={!targetId}>
                  Find Shortest Path
                </Button>
                {pathLoading && <div style={{ textAlign: 'center', padding: 16 }}><Spin /></div>}
                {!pathLoading && path && (
                  <div style={{ marginTop: 12 }}>
                    {path.nodes.length === 0 ? (
                      <Empty description="No path found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                    ) : (
                      <>
                        <Alert
                          message={`${path.nodes.length} nodes / ${path.edges.length} edges on shortest path`}
                          type="success"
                          showIcon
                          style={{ marginBottom: 8 }}
                        />
                        {reachability && (
                          <Text type="secondary" style={{ fontSize: 11, display: 'block', marginBottom: 8 }}>
                            Reachability: {reachability.totalPaths} path(s) within depth 6
                          </Text>
                        )}
                        <div style={{ maxHeight: 280, overflow: 'auto' }}>
                          {path.nodes.map((n, i) => (
                            <div key={n.id} style={{ marginBottom: 4, fontSize: 12 }}>
                              <Text type="secondary">{i + 1}. </Text>
                              <Link onClick={() => openNodeDetail(n.id)}>
                                {String(n.displayName ?? n.name ?? n.id)}
                              </Link>
                              <Tag style={{ marginLeft: 4, fontSize: 10 }}>{n.type}</Tag>
                            </div>
                          ))}
                        </div>
                      </>
                    )}
                  </div>
                )}
              </Card>

              <Card size="small" title="Chain Nodes">
                <div style={{ maxHeight: 320, overflow: 'auto' }}>
                  {chain.nodes.slice(0, 50).map((n) => (
                    <div key={n.id} style={{ marginBottom: 4, fontSize: 12 }}>
                      <Link onClick={() => openNodeDetail(n.id)}>
                        {String(n.displayName ?? n.name ?? n.id)}
                      </Link>
                      <Tag style={{ marginLeft: 4, fontSize: 10 }}>{n.type}</Tag>
                    </div>
                  ))}
                  {chain.nodes.length > 50 && (
                    <Text type="secondary" style={{ fontSize: 11 }}>
                      +{chain.nodes.length - 50} more
                    </Text>
                  )}
                </div>
              </Card>
            </Col>
          </Row>
        </>
      ) : (
        <Empty description="Search and select a start node, then Trace the chain" />
      )}

      <Divider />

      <NodeDetail
        node={detailNode}
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
        onRenamed={() => { if (detailNode) openNodeDetail(detailNode.id); }}
        projectId={projectId}
      />
    </div>
  );
};

export default ChainTrace;
