import React, { useState, useCallback, useMemo } from 'react';
import {
  Typography,
  Card,
  Input,
  Button,
  Tag,
  Spin,
  Empty,
  Descriptions,
  Space,
  Select,
  Tabs,
  Statistic,
  Row,
  Col,
  Alert,
} from 'antd';
import {
  SearchOutlined,
  ApartmentOutlined,
  WarningOutlined,
  LinkOutlined,
  SwapOutlined,
  ThunderboltOutlined,
  ForkOutlined,
} from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import {
  searchNodes,
  findSkillDependencies,
  findSkillConflicts,
  findSkillComplements,
  findSkillImpact,
  findSkillSubstitutes,
  getNode,
} from '../services/api';
import type {
  GraphNode,
  GraphEdge,
  SkillDependenciesResult,
  SkillConflictsResult,
  SkillComplementsResult,
  SkillImpactResult,
  SkillSubstitutesResult,
} from '../types';
import { strengthLabel, strengthTier } from '../utils/strength';
import GraphChart from '../components/GraphChart';
import NodeDetail from '../components/NodeDetail';

const { Title, Text, Link } = Typography;

// Tag colors for a relation's strength tier, per context. Conflicts read "hotter" as they intensify
// (a strong conflict is worse); complements read "cooler/greener" as synergy strengthens.
const conflictStrengthColor: Record<string, string> = { weak: 'default', medium: 'orange', strong: 'volcano' };
const complementStrengthColor: Record<string, string> = { weak: 'default', medium: 'cyan', strong: 'green' };

const relationColors: Record<string, string> = {
  DEPENDS_ON: 'blue',
  CONFLICTS_WITH: 'red',
  COMPLEMENTS: 'green',
  EXTENDS: 'purple',
  USES_TOOL: 'orange',
  BELONGS_TO: 'cyan',
  IMPLEMENTS: 'geekblue',
  REQUIRES_PARAM: 'default',
};

const riskColors: Record<string, string> = { high: 'red', medium: 'orange', low: 'green' };

function shortName(n: GraphNode): string {
  return String(n.displayName || n.name || n.id).split('/').pop() || n.id;
}

/** Build a one-hop ego graph: center node + related nodes, typed directed edges. */
function egoGraph(
  center: GraphNode,
  related: GraphNode[],
  edgeType: string,
  centerFirst: boolean,
): { nodes: GraphNode[]; edges: GraphEdge[] } {
  const nodes = [center, ...related.filter((r) => r.id !== center.id)];
  const edges: GraphEdge[] = related
    .filter((r) => r.id !== center.id)
    .map((r) => centerFirst
      ? { source: center.id, target: r.id, type: edgeType }
      : { source: r.id, target: center.id, type: edgeType });
  return { nodes, edges };
}

const SkillExplorer: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();

  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [selectedSkill, setSelectedSkill] = useState<GraphNode | null>(null);
  const [loading, setLoading] = useState(false);

  const [dependencies, setDependencies] = useState<SkillDependenciesResult | null>(null);
  const [conflicts, setConflicts] = useState<SkillConflictsResult | null>(null);
  const [complements, setComplements] = useState<SkillComplementsResult | null>(null);
  const [impact, setImpact] = useState<SkillImpactResult | null>(null);
  const [substitutes, setSubstitutes] = useState<SkillSubstitutesResult | null>(null);
  const [analysisLoading, setAnalysisLoading] = useState(false);

  const [detailNode, setDetailNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);

  const goToGraph = useCallback(
    (nodeId: string) => {
      navigate(`/projects/${projectId}/graph?node=${nodeId}`);
    },
    [navigate, projectId],
  );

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
    if (!searchQuery.trim()) return;
    setLoading(true);
    try {
      const results = await searchNodes(searchQuery, 20, projectId);
      setSearchResults(results.filter((n) => n.type === 'Skill'));
    } catch {
      setSearchResults([]);
    } finally {
      setLoading(false);
    }
  }, [searchQuery, projectId]);

  const handleSelectSkill = useCallback(
    async (skillId: string) => {
      const skill = searchResults.find((n) => n.id === skillId);
      if (!skill) return;
      setSelectedSkill(skill);
      setAnalysisLoading(true);
      try {
        const [depResult, conflictResult, complementResult, impactResult, subResult] = await Promise.allSettled([
          findSkillDependencies(skill.id, 3, projectId),
          findSkillConflicts(skill.id, projectId),
          findSkillComplements(skill.id, projectId),
          findSkillImpact(skill.id, projectId, 3),
          findSkillSubstitutes(skill.id, projectId),
        ]);
        setDependencies(depResult.status === 'fulfilled' ? depResult.value : null);
        setConflicts(conflictResult.status === 'fulfilled' ? conflictResult.value : null);
        setComplements(complementResult.status === 'fulfilled' ? complementResult.value : null);
        setImpact(impactResult.status === 'fulfilled' ? impactResult.value : null);
        setSubstitutes(subResult.status === 'fulfilled' ? subResult.value : null);
      } catch {
        // all results remain null
      } finally {
        setAnalysisLoading(false);
      }
    },
    [searchResults, projectId],
  );

  // Per-tab ego graphs, memoized on their query results.
  const depGraph = useMemo(() => {
    if (!selectedSkill || !dependencies) return null;
    return { nodes: dependencies.nodes, edges: dependencies.edges };
  }, [selectedSkill, dependencies]);
  const conflictGraph = useMemo(() => {
    if (!selectedSkill || !conflicts) return null;
    return egoGraph(selectedSkill, conflicts.conflicts, 'CONFLICTS_WITH', false);
  }, [selectedSkill, conflicts]);
  const complementGraph = useMemo(() => {
    if (!selectedSkill || !complements) return null;
    return egoGraph(selectedSkill, complements.complements, 'COMPLEMENTS', false);
  }, [selectedSkill, complements]);
  const substituteGraph = useMemo(() => {
    if (!selectedSkill || !substitutes) return null;
    return egoGraph(selectedSkill, substitutes.substitutes, 'EXTENDS', false);
  }, [selectedSkill, substitutes]);

  const severityColors: Record<string, string> = {
    low: 'green', medium: 'orange', high: 'red',
  };

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <ApartmentOutlined /> Skill Explorer
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Explore skill relationships: dependencies, conflicts, complements, and impact analysis
      </Text>

      <Card style={{ marginBottom: 16 }}>
        <Space.Compact style={{ width: '100%' }}>
          <Input
            size="large"
            placeholder="Search for a skill..."
            prefix={<SearchOutlined />}
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onPressEnter={handleSearch}
          />
          <Button size="large" type="primary" onClick={handleSearch} loading={loading}>
            Search
          </Button>
        </Space.Compact>

        {searchResults.length > 0 && (
          <div style={{ marginTop: 12 }}>
            <Select
              showSearch
              style={{ width: '100%' }}
              placeholder="Select a skill to explore"
              optionFilterProp="label"
              onChange={handleSelectSkill}
              options={searchResults.map((n) => ({
                value: n.id,
                label: (
                  <Space>
                    <Tag color="green">Skill</Tag>
                    <span>{shortName(n)}</span>
                  </Space>
                ),
              }))}
            />
          </div>
        )}
      </Card>

      {selectedSkill && (
        <Card
          title={
            <Space>
              <ApartmentOutlined />
              <span>{shortName(selectedSkill)}</span>
              <Tag color="green">Skill</Tag>
              <Link onClick={() => goToGraph(selectedSkill.id)}>View in Graph</Link>
            </Space>
          }
        >
          {analysisLoading ? (
            <div style={{ textAlign: 'center', padding: 24 }}>
              <Spin tip="Analyzing skill relationships..." />
            </div>
          ) : (
            <Tabs
              items={[
                {
                  key: 'dependencies',
                  label: <Space><LinkOutlined />Dependencies{dependencies ? ` (${dependencies.totalDependencies})` : ''}</Space>,
                  children: dependencies ? (
                    <div>
                      <Descriptions column={3} size="small" style={{ marginBottom: 12 }}>
                        <Descriptions.Item label="Total Dependencies">{dependencies.totalDependencies}</Descriptions.Item>
                        <Descriptions.Item label="Nodes in Chain">{dependencies.nodes.length}</Descriptions.Item>
                        <Descriptions.Item label="Edges in Chain">{dependencies.edges.length}</Descriptions.Item>
                      </Descriptions>
                      {depGraph && depGraph.nodes.length > 1 && (
                        <div style={{ marginBottom: 12 }}>
                          <GraphChart
                            nodes={depGraph.nodes}
                            edges={depGraph.edges}
                            onNodeClick={openNodeDetail}
                            layout="dagre"
                          />
                          <Text type="secondary" style={{ fontSize: 11 }}>
                            Dependency chain graph — click any node for details. Double-click canvas to reset view.
                          </Text>
                        </div>
                      )}
                      <Text type="secondary" style={{ display: 'block', marginBottom: 8, fontSize: 12 }}>
                        {dependencies.summary}
                      </Text>
                      {dependencies.nodes.length > 1 ? (
                        dependencies.nodes
                          .filter((n) => n.id !== selectedSkill.id)
                          .map((dep) => (
                            <Card key={dep.id} size="small" style={{ marginBottom: 4 }}>
                              <Space>
                                <Link onClick={() => openNodeDetail(dep.id)}>{shortName(dep)}</Link>
                                <Tag color="blue">DEPENDS_ON</Tag>
                                {typeof dep.pathStrength === 'number' && (
                                  <Tag color="cyan">path strength: {dep.pathStrength.toFixed(2)}</Tag>
                                )}
                              </Space>
                            </Card>
                          ))
                      ) : (
                        <Empty description="No dependencies found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No dependency data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'conflicts',
                  label: <Space><WarningOutlined />Conflicts{conflicts ? ` (${conflicts.total})` : ''}</Space>,
                  children: conflicts ? (
                    <div>
                      {conflicts.total > 0 && (
                        <Alert
                          type="warning"
                          message={`${conflicts.total} conflicting skill(s) found`}
                          showIcon
                          style={{ marginBottom: 12 }}
                        />
                      )}
                      {conflictGraph && conflictGraph.nodes.length > 1 && (
                        <div style={{ marginBottom: 12 }}>
                          <GraphChart
                            nodes={conflictGraph.nodes}
                            edges={conflictGraph.edges}
                            onNodeClick={openNodeDetail}
                            layout="force"
                          />
                          <Text type="secondary" style={{ fontSize: 11 }}>
                            Conflict graph — red dashed edges, strongest conflicts first. Click any node for details.
                          </Text>
                        </div>
                      )}
                      {conflicts.conflicts.length > 0 ? (
                        conflicts.conflicts.map((c) => (
                          <Card key={c.id} size="small" style={{ marginBottom: 4 }}>
                            <Space direction="vertical" size={4}>
                              <Space>
                                <Tag color={severityColors.low}>conflict</Tag>
                                {strengthLabel(c.weight, c.strength) && (
                                  <Tag color={conflictStrengthColor[strengthTier(c.weight) ?? 'weak']}>
                                    strength: {strengthLabel(c.weight, c.strength)}
                                  </Tag>
                                )}
                                <Link onClick={() => openNodeDetail(c.id)}>{shortName(c)}</Link>
                              </Space>
                              {c.description && (
                                <Text type="secondary" style={{ fontSize: 12 }}>{String(c.description)}</Text>
                              )}
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No conflicts detected" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No conflict data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'complements',
                  label: <Space><SwapOutlined />Complements{complements ? ` (${complements.total})` : ''}</Space>,
                  children: complements ? (
                    <div>
                      <Descriptions column={1} size="small" style={{ marginBottom: 12 }}>
                        <Descriptions.Item label="Total Complements">{complements.total}</Descriptions.Item>
                      </Descriptions>
                      {complementGraph && complementGraph.nodes.length > 1 && (
                        <div style={{ marginBottom: 12 }}>
                          <GraphChart
                            nodes={complementGraph.nodes}
                            edges={complementGraph.edges}
                            onNodeClick={openNodeDetail}
                            layout="force"
                          />
                          <Text type="secondary" style={{ fontSize: 11 }}>
                            Synergy graph — green edges, strongest synergy first. Click any node for details.
                          </Text>
                        </div>
                      )}
                      {complements.complements.length > 0 ? (
                        complements.complements.map((c) => (
                          <Card key={c.id} size="small" style={{ marginBottom: 4 }}>
                            <Space direction="vertical" size={4}>
                              <Space>
                                <Link onClick={() => openNodeDetail(c.id)}>{shortName(c)}</Link>
                                {typeof c.weight === 'number' && (
                                  <Tag color="green">synergy: {(c.weight * 100).toFixed(0)}%</Tag>
                                )}
                                {strengthLabel(c.weight, c.strength) && (
                                  <Tag color={complementStrengthColor[strengthTier(c.weight) ?? 'weak']}>
                                    strength: {strengthLabel(c.weight, c.strength)}
                                  </Tag>
                                )}
                              </Space>
                              {c.description && (
                                <Text type="secondary" style={{ fontSize: 12 }}>{String(c.description)}</Text>
                              )}
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No complements found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No complement data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'impact',
                  label: <Space><ThunderboltOutlined />Impact</Space>,
                  children: impact ? (
                    <div>
                      <Row gutter={16} style={{ marginBottom: 12 }}>
                        <Col span={8}>
                          <Card size="small" style={{ textAlign: 'center' }}>
                            <Statistic title="Affected Nodes" value={impact.totalAffectedNodes} />
                          </Card>
                        </Col>
                        <Col span={8}>
                          <Card size="small" style={{ textAlign: 'center' }}>
                            <Statistic
                              title="Risk Level"
                              value={impact.riskLevel}
                              valueStyle={{ color: riskColors[impact.riskLevel] ?? '#1e293b', textTransform: 'capitalize' }}
                            />
                          </Card>
                        </Col>
                        <Col span={8}>
                          <Card size="small" style={{ textAlign: 'center' }}>
                            <Statistic
                              title="Weighted Blast Mass"
                              value={impact.totalEdgeWeight}
                              precision={2}
                              suffix={`/ ${impact.weightedEdgeCount} edges`}
                            />
                          </Card>
                        </Col>
                      </Row>
                      <Text type="secondary" style={{ display: 'block', marginBottom: 8, fontSize: 12 }}>
                        {impact.summary}
                      </Text>
                      {impact.affectedByType.length > 0 ? (
                        impact.affectedByType.map((t) => (
                          <Card key={t.nodeType} size="small" style={{ marginBottom: 4 }}>
                            <Space>
                              <Tag color={relationColors.COMPLEMENTS}>{t.nodeType}</Tag>
                              <Text>{t.count} node(s)</Text>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No affected skills" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                      {impact.edgeBreakdown.length > 0 && (
                        <>
                          <Text strong style={{ display: 'block', margin: '12px 0 8px', fontSize: 13 }}>
                            Edge Breakdown
                          </Text>
                          {impact.edgeBreakdown.map((e) => (
                            <Card key={e.edgeType} size="small" style={{ marginBottom: 4 }}>
                              <Space wrap>
                                <Tag color={relationColors[e.edgeType] ?? 'default'}>{e.edgeType}</Tag>
                                <Text style={{ fontSize: 12 }}>{e.usageCount} edge(s)</Text>
                                {typeof e.avgWeight === 'number' && (
                                  <Tag color="cyan">avg weight: {e.avgWeight.toFixed(2)}</Tag>
                                )}
                              </Space>
                            </Card>
                          ))}
                        </>
                      )}
                    </div>
                  ) : <Empty description="No impact data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'substitutes',
                  label: <Space><ForkOutlined />Substitutes{substitutes ? ` (${substitutes.total})` : ''}</Space>,
                  children: substitutes ? (
                    <div>
                      {substituteGraph && substituteGraph.nodes.length > 1 && (
                        <div style={{ marginBottom: 12 }}>
                          <GraphChart
                            nodes={substituteGraph.nodes}
                            edges={substituteGraph.edges}
                            onNodeClick={openNodeDetail}
                            layout="force"
                          />
                          <Text type="secondary" style={{ fontSize: 11 }}>
                            Substitute graph — EXTENDS-siblings sharing parents. Click any node for details.
                          </Text>
                        </div>
                      )}
                      {substitutes.sharedParents.length > 0 && (
                        <Alert
                          type="info"
                          message={
                            <span>
                              Sharing {substitutes.sharedParents.length} parent(s):{' '}
                              {substitutes.sharedParents.map((p) => String(p.name || p.id)).join(', ')}
                            </span>
                          }
                          showIcon
                          style={{ marginBottom: 12 }}
                        />
                      )}
                      {substitutes.substitutes.length > 0 ? (
                        substitutes.substitutes.map((s) => (
                          <Card key={s.id} size="small" style={{ marginBottom: 4 }}>
                            <Space direction="vertical" size={4}>
                              <Space>
                                <Link onClick={() => openNodeDetail(s.id)}>{shortName(s)}</Link>
                                <Tag color="blue">EXTENDS-sibling</Tag>
                                {s.category && <Tag>{String(s.category)}</Tag>}
                              </Space>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No substitutes found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No substitute data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
              ]}
            />
          )}
        </Card>
      )}

      {!selectedSkill && !loading && searchResults.length === 0 && (
        <Card>
          <Empty description="Search for a skill to explore its relationships" image={Empty.PRESENTED_IMAGE_SIMPLE} />
        </Card>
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

export default SkillExplorer;
