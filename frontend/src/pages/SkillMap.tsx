import React, { useEffect, useState, useCallback, useMemo } from 'react';
import {
  Typography,
  Input,
  Select,
  Space,
  Spin,
  Button,
  Tag,
  Empty,
  Card,
  Row,
  Col,
  Statistic,
} from 'antd';
import { ApartmentOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import GraphChart from '../components/GraphChart';
import NodeDetail from '../components/NodeDetail';
import { getFullGraph, searchNodes, getNode } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title, Text, Link } = Typography;

const SKILL_EDGE_TYPES = ['DEPENDS_ON', 'CONFLICTS_WITH', 'COMPLEMENTS', 'EXTENDS'] as const;

const edgeLegend: Record<string, { color: string; label: string }> = {
  DEPENDS_ON: { color: '#2196F3', label: 'Depends On' },
  CONFLICTS_WITH: { color: '#ef4444', label: 'Conflicts With' },
  COMPLEMENTS: { color: '#4CAF50', label: 'Complements' },
  EXTENDS: { color: '#9C27B0', label: 'Extends' },
};

const difficultyColors: Record<string, string> = {
  beginner: 'green',
  intermediate: 'blue',
  advanced: 'orange',
  expert: 'red',
};

function shortName(n: GraphNode): string {
  return String(n.displayName || n.name || n.id).split('/').pop() || n.id;
}

const SkillMap: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [layout, setLayout] = useState('circular');
  const [edgeFilter, setEdgeFilter] = useState<string[]>([]);
  const [difficultyFilter, setDifficultyFilter] = useState<string | undefined>();
  const [categoryFilter, setCategoryFilter] = useState<string | undefined>();
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [searching, setSearching] = useState(false);
  const [focusedId, setFocusedId] = useState<string | null>(null);
  const [detailNode, setDetailNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);

  const loadSkillMap = useCallback(async () => {
    setLoading(true);
    try {
      const result = await getFullGraph(500, projectId);
      const skillNodes = ((result.nodes as GraphNode[]) || []).filter((n) => n.type === 'Skill');
      const skillIds = new Set(skillNodes.map((n) => n.id));
      const skillEdges = ((result.edges as GraphEdge[]) || []).filter(
        (e) =>
          (SKILL_EDGE_TYPES as readonly string[]).includes(e.type) &&
          skillIds.has(e.source) &&
          skillIds.has(e.target),
      );
      setNodes(skillNodes);
      setEdges(skillEdges);
    } catch {
      setNodes([]);
      setEdges([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadSkillMap();
  }, [loadSkillMap]);

  const handleSearch = useCallback(async () => {
    if (!searchQuery.trim()) {
      setSearchResults([]);
      return;
    }
    setSearching(true);
    try {
      const results = await searchNodes(searchQuery, 20, projectId);
      setSearchResults(results.filter((n) => n.type === 'Skill'));
    } catch {
      setSearchResults([]);
    } finally {
      setSearching(false);
    }
  }, [searchQuery, projectId]);

  const openNodeDetail = useCallback(async (nodeId: string) => {
    try {
      const node = await getNode(nodeId, projectId);
      setDetailNode(node);
      setDetailOpen(true);
    } catch {
      // ignore — graph stays interactive
    }
  }, [projectId]);

  const filteredData = useMemo(() => {
    let filteredNodes = nodes;
    if (difficultyFilter) {
      filteredNodes = filteredNodes.filter((n) => String(n.difficulty) === difficultyFilter);
    }
    if (categoryFilter) {
      filteredNodes = filteredNodes.filter((n) => String(n.category) === categoryFilter);
    }
    const nodeIds = new Set(filteredNodes.map((n) => n.id));
    const filteredEdges = edges.filter((e) => {
      if (edgeFilter.length > 0 && !edgeFilter.includes(e.type)) return false;
      return nodeIds.has(e.source) && nodeIds.has(e.target);
    });
    return { nodes: filteredNodes, edges: filteredEdges };
  }, [nodes, edges, edgeFilter, difficultyFilter, categoryFilter]);

  const highlightPath = useMemo(() => {
    if (!focusedId) return undefined;
    const neighborIds = new Set<string>([focusedId]);
    const edgeKeys = new Set<string>();
    filteredData.edges.forEach((e) => {
      if (e.source === focusedId || e.target === focusedId) {
        neighborIds.add(e.source);
        neighborIds.add(e.target);
        edgeKeys.add(`${e.source}-${e.target}`);
      }
    });
    return { nodeIds: neighborIds, edgeKeys };
  }, [focusedId, filteredData]);

  const focusedNode = useMemo(
    () => nodes.find((n) => n.id === focusedId) ?? null,
    [nodes, focusedId],
  );

  const focusedNeighbors = useMemo(() => {
    if (!focusedId) return [];
    const ids = new Set<string>();
    filteredData.edges.forEach((e) => {
      if (e.source === focusedId) ids.add(e.target);
      if (e.target === focusedId) ids.add(e.source);
    });
    return nodes.filter((n) => ids.has(n.id));
  }, [focusedId, filteredData, nodes]);

  const edgeTypeCounts = useMemo(() => {
    const counts: Record<string, number> = {};
    edges.forEach((e) => {
      counts[e.type] = (counts[e.type] || 0) + 1;
    });
    return counts;
  }, [edges]);

  const categoryOptions = useMemo(() => {
    const counts: Record<string, number> = {};
    nodes.forEach((n) => {
      if (n.category) counts[String(n.category)] = (counts[String(n.category)] || 0) + 1;
    });
    return Object.entries(counts)
      .sort((a, b) => b[1] - a[1])
      .map(([c, n]) => ({ value: c, label: `${c} (${n})` }));
  }, [nodes]);

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <ApartmentOutlined /> Skill Map
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Directed skill dependency map — every node is a skill, every arrow is a skill relation. Click any node for details.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Skills" value={nodes.length} prefix={<ApartmentOutlined />} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Skill Relations" value={edges.length} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Depends On" value={edgeTypeCounts.DEPENDS_ON ?? 0} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Conflicts / Complements" value={(edgeTypeCounts.CONFLICTS_WITH ?? 0) + (edgeTypeCounts.COMPLEMENTS ?? 0)} />
          </Card>
        </Col>
      </Row>

      <Space style={{ marginBottom: 12 }} wrap>
        {Object.entries(edgeLegend).map(([type, legend]) => (
          <Tag key={type} style={{ color: legend.color, borderColor: legend.color, fontSize: 12 }}>
            {legend.label}{edgeTypeCounts[type] != null ? `: ${edgeTypeCounts[type]}` : ''}
          </Tag>
        ))}
        {Object.entries(difficultyColors).map(([level, color]) => (
          <Tag key={level} color={color} style={{ fontSize: 11 }}>{level}</Tag>
        ))}
      </Space>

      <Space style={{ marginBottom: 16 }} wrap>
        <Input
          placeholder="Search skills to focus..."
          allowClear
          prefix={<SearchOutlined />}
          style={{ width: 260 }}
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          onPressEnter={handleSearch}
        />
        <Button type="primary" onClick={handleSearch} loading={searching}>
          Search
        </Button>
        {searchResults.length > 0 && (
          <Select
            showSearch
            style={{ width: 280 }}
            placeholder="Select a skill to focus"
            optionFilterProp="label"
            value={focusedId ?? undefined}
            onChange={(v) => setFocusedId(v)}
            allowClear
            onClear={() => setFocusedId(null)}
            options={searchResults.map((n) => ({
              value: n.id,
              label: shortName(n),
            }))}
          />
        )}
        <Select
          value={layout}
          onChange={setLayout}
          style={{ width: 150 }}
          options={[
            { value: 'circular', label: 'Circular' },
            { value: 'dagre', label: 'Dagre (Tree)' },
            { value: 'force', label: 'Force Layout' },
          ]}
        />
        <Select
          mode="multiple"
          placeholder="Filter edge types"
          value={edgeFilter}
          onChange={setEdgeFilter}
          style={{ minWidth: 180, maxWidth: 320 }}
          options={SKILL_EDGE_TYPES.map((t) => ({
            value: t, label: `${edgeLegend[t].label} (${edgeTypeCounts[t] ?? 0})`,
          }))}
          allowClear
        />
        <Select
          placeholder="Filter difficulty"
          value={difficultyFilter}
          onChange={setDifficultyFilter}
          style={{ width: 160 }}
          options={Object.keys(difficultyColors).map((d) => ({ value: d, label: d }))}
          allowClear
        />
        <Select
          placeholder="Filter category"
          value={categoryFilter}
          onChange={setCategoryFilter}
          style={{ minWidth: 180, maxWidth: 280 }}
          options={categoryOptions}
          allowClear
          showSearch
          optionFilterProp="label"
        />
        <Button icon={<ReloadOutlined />} onClick={loadSkillMap} loading={loading}>
          Reload
        </Button>
        {focusedId && (
          <Button type="link" onClick={() => setFocusedId(null)}>
            Clear focus
          </Button>
        )}
      </Space>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>
      ) : filteredData.nodes.length > 0 ? (
        <Row gutter={16}>
          <Col span={focusedNode ? 17 : 24}>
            <GraphChart
              nodes={filteredData.nodes}
              edges={filteredData.edges}
              onNodeClick={openNodeDetail}
              layout={layout}
              highlightPath={highlightPath}
            />
            <Text type="secondary" style={{ fontSize: 11 }}>
              Circular directed map — arrows show dependency direction, edge thickness shows relation weight.
              Click any node for details. Double-click canvas to reset view.
            </Text>
          </Col>
          {focusedNode && (
            <Col span={7}>
              <Card
                size="small"
                title={<Space><Tag color="green">Skill</Tag><span>{shortName(focusedNode)}</span></Space>}
                extra={<Link onClick={() => openNodeDetail(focusedNode.id)}>Details</Link>}
              >
                {Boolean(focusedNode.description) && (
                  <Text type="secondary" style={{ display: 'block', marginBottom: 8, fontSize: 12 }}>
                    {String(focusedNode.description).slice(0, 200)}
                  </Text>
                )}
                <Space style={{ marginBottom: 8 }} wrap>
                  {Boolean(focusedNode.difficulty) && (
                    <Tag color={difficultyColors[String(focusedNode.difficulty)] ?? 'default'}>
                      {String(focusedNode.difficulty)}
                    </Tag>
                  )}
                  {Boolean(focusedNode.category) && <Tag color="blue">{String(focusedNode.category)}</Tag>}
                  <Tag color="cyan">{focusedNeighbors.length} related</Tag>
                </Space>
                <div style={{ maxHeight: 320, overflow: 'auto' }}>
                  {focusedNeighbors.map((n) => (
                    <div key={n.id} style={{ marginBottom: 4 }}>
                      <Link onClick={() => openNodeDetail(n.id)} style={{ fontSize: 12 }}>
                        {shortName(n)}
                      </Link>
                      {Boolean(n.difficulty) && (
                        <Tag color={difficultyColors[String(n.difficulty)] ?? 'default'} style={{ fontSize: 10, marginLeft: 4 }}>
                          {String(n.difficulty)}
                        </Tag>
                      )}
                    </div>
                  ))}
                </div>
              </Card>
            </Col>
          )}
        </Row>
      ) : (
        <Empty description="No skill relations yet. Import a skill definition file to build the map." />
      )}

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

export default SkillMap;
