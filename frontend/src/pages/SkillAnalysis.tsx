import React, { useState, useCallback } from 'react';
import {
  Typography,
  Card,
  Row,
  Col,
  Input,
  Button,
  Tag,
  Spin,
  Empty,
  Descriptions,
  Space,
  Divider,
  Select,
  Statistic,
  Alert,
} from 'antd';
import {
  SearchOutlined,
  AimOutlined,
  TagOutlined,
  NodeIndexOutlined,
  BranchesOutlined,
} from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import {
  searchNodes,
  getReachability,
  getCallers,
  getNodeScope,
  findSkillDependencies,
  findSkillImpact,
} from '../services/api';
import type {
  GraphNode,
  ReachabilityResult,
  CallersResult,
  ScopeResult,
  SkillDependenciesResult,
  SkillImpactResult,
} from '../types';

const { Title, Text, Link } = Typography;

function riskTag(level: string): React.ReactNode {
  const lower = level.toLowerCase();
  let color = 'green';
  if (lower.includes('high') || lower.includes('critical')) color = 'red';
  else if (lower.includes('medium') || lower.includes('moderate')) color = 'orange';
  else if (lower.includes('low')) color = 'green';
  return <Tag color={color}>{level}</Tag>;
}

const SkillAnalysis: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();

  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [loading, setLoading] = useState(false);

  const [reachability, setReachability] = useState<ReachabilityResult | null>(null);
  const [scope, setScope] = useState<ScopeResult | null>(null);
  const [callers, setCallers] = useState<CallersResult | null>(null);
  const [skillDeps, setSkillDeps] = useState<SkillDependenciesResult | null>(null);
  const [skillImpact, setSkillImpact] = useState<SkillImpactResult | null>(null);

  const [targetQuery, setTargetQuery] = useState('');
  const [reachLoading, setReachLoading] = useState(false);
  const [analysisLoading, setAnalysisLoading] = useState(false);

  const goToGraph = useCallback(
    (nodeId: string) => {
      navigate(`/projects/${projectId}/graph?node=${nodeId}`);
    },
    [navigate, projectId],
  );

  const handleSearch = useCallback(async () => {
    if (!searchQuery.trim()) return;
    setLoading(true);
    try {
      const results = await searchNodes(searchQuery, 20, projectId);
      setSearchResults(results);
    } catch {
      setSearchResults([]);
    } finally {
      setLoading(false);
    }
  }, [searchQuery, projectId]);

  const handleNodeSelect = useCallback(
    async (nodeId: string) => {
      const node = searchResults.find((n) => n.id === nodeId);
      if (!node) return;
      setSelectedNode(node);
      setReachability(null);
      setTargetQuery('');
      setAnalysisLoading(true);
      try {
        const results = await Promise.allSettled([
          getNodeScope(node.id, projectId),
          getCallers(node.id, 3, undefined, projectId),
          findSkillDependencies(node.id, 3, projectId),
          findSkillImpact(node.id, projectId, 3),
        ]);
        setScope(results[0].status === 'fulfilled' ? results[0].value : null);
        setCallers(results[1].status === 'fulfilled' ? results[1].value : null);
        setSkillDeps(results[2].status === 'fulfilled' ? results[2].value : null);
        setSkillImpact(results[3].status === 'fulfilled' ? results[3].value : null);
      } catch {
        // all results remain null
      } finally {
        setAnalysisLoading(false);
      }
    },
    [searchResults, projectId],
  );

  const handleReachability = useCallback(async () => {
    if (!selectedNode || !targetQuery.trim()) return;
    setReachLoading(true);
    try {
      const targets = await searchNodes(targetQuery, 5, projectId);
      if (targets.length === 0) {
        setReachability(null);
        return;
      }
      const result = await getReachability(selectedNode.id, targets[0].id, 8, projectId);
      setReachability(result);
    } catch {
      setReachability(null);
    } finally {
      setReachLoading(false);
    }
  }, [selectedNode, targetQuery, projectId]);

  return (
    <div style={{ padding: 24 }}>
      <Title level={3}>
        <NodeIndexOutlined /> Skill Analysis
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Deep node analysis with reachability, scope, skill dependencies, and impact tracing
      </Text>

      {/* Search Section */}
      <Card style={{ marginBottom: 16 }}>
        <Space.Compact style={{ width: '100%' }}>
          <Input
            size="large"
            placeholder="Search for a node by name..."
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
              placeholder="Select a node to analyze"
              optionFilterProp="label"
              onChange={handleNodeSelect}
              options={searchResults.map((n) => ({
                value: n.id,
                label: (
                  <Space>
                    <Tag>{n.type}</Tag>
                    <span>{n.displayName || n.name}</span>
                  </Space>
                ),
              }))}
              optionRender={(opt) => opt.label}
            />
          </div>
        )}
      </Card>

      {/* Selected Node Card */}
      {selectedNode && (
        <Card
          title={
            <Space>
              <NodeIndexOutlined />
              <span>{selectedNode.displayName || selectedNode.name}</span>
              <Tag>{selectedNode.type}</Tag>
              <Link onClick={() => goToGraph(selectedNode.id)}>View in Graph</Link>
            </Space>
          }
          style={{ marginBottom: 16 }}
        >
          {analysisLoading && (
            <div style={{ textAlign: 'center', padding: 24 }}>
              <Spin tip="Loading analyses..." />
            </div>
          )}

          {!analysisLoading && (
            <Row gutter={16}>
              {/* Left: Reachability */}
              <Col span={12}>
                <Card
                  title={
                    <Space>
                      <AimOutlined />
                      <span>Reachability</span>
                    </Space>
                  }
                  size="small"
                  style={{ marginBottom: 16 }}
                >
                  <Space.Compact style={{ width: '100%', marginBottom: 12 }}>
                    <Input
                      placeholder="Search target node..."
                      prefix={<SearchOutlined />}
                      value={targetQuery}
                      onChange={(e) => setTargetQuery(e.target.value)}
                      onPressEnter={handleReachability}
                    />
                    <Button type="primary" onClick={handleReachability} loading={reachLoading}>
                      Find Path
                    </Button>
                  </Space.Compact>

                  {reachLoading && <Spin />}

                  {reachability && !reachLoading && (
                    <div>
                      {reachability.totalPaths === 0 ? (
                        <Empty description="No paths found" />
                      ) : (
                        <div>
                          <Alert
                            message={`${reachability.totalPaths} path(s) found`}
                            type="success"
                            showIcon
                            style={{ marginBottom: 8 }}
                          />
                          {reachability.paths.map((path, pi) => (
                            <Card key={pi} size="small" style={{ marginBottom: 8 }}>
                              <Text strong>Path {pi + 1}</Text>
                              <div style={{ marginTop: 4 }}>
                                {path.nodes.map((node, ni) => (
                                  <span key={node.id}>
                                    {ni > 0 && <Text type="secondary"> {' -> '} </Text>}
                                    <Link onClick={() => goToGraph(node.id)}>
                                      {node.displayName || node.name}
                                    </Link>
                                  </span>
                                ))}
                              </div>
                            </Card>
                          ))}
                        </div>
                      )}
                    </div>
                  )}
                </Card>
              </Col>

              {/* Right: Skill Dependencies */}
              <Col span={12}>
                <Card
                  title={
                    <Space>
                      <BranchesOutlined />
                      <span>Skill Dependencies</span>
                    </Space>
                  }
                  size="small"
                >
                  {skillDeps ? (
                    <div>
                      <Descriptions column={2} size="small">
                        <Descriptions.Item label="Total Dependencies">{skillDeps.totalDependencies}</Descriptions.Item>
                        <Descriptions.Item label="Nodes in Chain">{skillDeps.nodes.length}</Descriptions.Item>
                      </Descriptions>

                      {skillDeps.nodes.length > 0 && (
                        <div style={{ marginTop: 8 }}>
                          <Divider style={{ margin: '8px 0' }} />
                          {skillDeps.nodes.slice(0, 10).map((dep) => (
                            <Card key={dep.id} size="small" style={{ marginBottom: 4 }}>
                              <Space>
                                <Link onClick={() => goToGraph(dep.id)}>
                                  {String(dep.displayName || dep.name || dep.id)}
                                </Link>
                                <Tag color="blue">{String(dep.type)}</Tag>
                                {typeof dep.pathStrength === 'number' && (
                                  <Tag color="cyan">strength: {dep.pathStrength.toFixed(2)}</Tag>
                                )}
                              </Space>
                            </Card>
                          ))}
                          {skillDeps.nodes.length > 10 && (
                            <Text type="secondary" style={{ fontSize: 11 }}>
                              +{skillDeps.nodes.length - 10} more — open in graph for the full chain
                            </Text>
                          )}
                        </div>
                      )}
                    </div>
                  ) : (
                    <Empty description="No dependency data" />
                  )}
                </Card>
              </Col>
            </Row>
          )}
        </Card>
      )}

      {/* Bottom Section */}
      {selectedNode && !analysisLoading && (
        <Row gutter={16}>
          {/* Left: Semantic Tags / Scope */}
          <Col span={8}>
            <Card
              title={
                <Space>
                  <TagOutlined />
                  <span>Scope</span>
                </Space>
              }
              size="small"
            >
              {scope ? (
                <div>
                  <Descriptions column={1} size="small">
                    <Descriptions.Item label="Outgoing">{scope.outgoingCalls.length}</Descriptions.Item>
                    <Descriptions.Item label="Incoming">{scope.incomingCalls.length}</Descriptions.Item>
                    <Descriptions.Item label="Summary">{scope.summary}</Descriptions.Item>
                  </Descriptions>
                  {scope.outgoingCalls.length > 0 && (
                    <div style={{ marginTop: 8 }}>
                      <Text strong>Outgoing:</Text>
                      <div style={{ marginTop: 4 }}>
                        {scope.outgoingCalls.slice(0, 5).map((call) => (
                          <Tag key={call.targetId} style={{ marginBottom: 4 }}>{call.targetName} ({call.edgeType})</Tag>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              ) : (
                <Empty description="No scope data" />
              )}
            </Card>
          </Col>

          {/* Middle: Skill Impact */}
          <Col span={8}>
            <Card
              title={
                <Space>
                  <AimOutlined />
                  <span>Impact</span>
                </Space>
              }
              size="small"
            >
              {skillImpact ? (
                <div>
                  <Descriptions column={1} size="small">
                    <Descriptions.Item label="Affected Nodes">
                      <Statistic value={skillImpact.totalAffectedNodes} />
                    </Descriptions.Item>
                    <Descriptions.Item label="Risk Level">
                      <Tag color={skillImpact.riskLevel === 'high' ? 'red' : skillImpact.riskLevel === 'medium' ? 'orange' : 'green'}>
                        {skillImpact.riskLevel}
                      </Tag>
                    </Descriptions.Item>
                    <Descriptions.Item label="Weighted Blast Mass">
                      {skillImpact.totalEdgeWeight.toFixed(2)} / {skillImpact.weightedEdgeCount} edges
                    </Descriptions.Item>
                  </Descriptions>
                  {skillImpact.affectedByType.length > 0 && (
                    <div style={{ marginTop: 8, maxHeight: 200, overflow: 'auto' }}>
                      {skillImpact.affectedByType.slice(0, 10).map((t) => (
                        <Card key={t.nodeType} size="small" style={{ marginBottom: 4 }}>
                          <Space>
                            <Tag>{t.nodeType}</Tag>
                            <Text style={{ fontSize: 12 }}>{t.count} node(s)</Text>
                          </Space>
                        </Card>
                      ))}
                    </div>
                  )}
                </div>
              ) : (
                <Empty description="No impact data" />
              )}
            </Card>
          </Col>

          {/* Right: Callers */}
          <Col span={8}>
            <Card
              title={
                <Space>
                  <NodeIndexOutlined />
                  <span>Callers</span>
                </Space>
              }
              size="small"
            >
              {callers ? (
                <div>
                  <Statistic
                    title="Caller Count"
                    value={callers.nodes.length}
                    style={{ marginBottom: 12 }}
                  />
                  {callers.nodes.length > 0 ? (
                    <div>
                      {callers.nodes.map((caller) => (
                        <Card key={caller.id} size="small" style={{ marginBottom: 4 }}>
                          <Space>
                            <Link onClick={() => goToGraph(caller.id)}>
                              {caller.displayName || caller.name}
                            </Link>
                            <Tag>{caller.type}</Tag>
                          </Space>
                        </Card>
                      ))}
                    </div>
                  ) : (
                    <Empty description="No callers found" />
                  )}
                </div>
              ) : (
                <Empty description="No caller data" />
              )}
            </Card>
          </Col>
        </Row>
      )}

      {!selectedNode && !loading && searchResults.length === 0 && (
        <Card>
          <Empty
            description="Search for a node to begin analysis"
            image={Empty.PRESENTED_IMAGE_SIMPLE}
          />
        </Card>
      )}
    </div>
  );
};

export default SkillAnalysis;
