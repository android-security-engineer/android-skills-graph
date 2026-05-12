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
  KeyOutlined,
  TagOutlined,
  NodeIndexOutlined,
  BranchesOutlined,
} from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import {
  searchNodes,
  getReachability,
  analyzePermissions,
  analyzeChainSemantics,
  getCallers,
  traceDataFlow,
} from '../services/api';
import type {
  GraphNode,
  ReachabilityResult,
  PermissionAnalysisResult,
  SemanticAnalysisResult,
  CallersResult,
  DataFlowResult,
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

const AnalysisDashboard: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();

  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [loading, setLoading] = useState(false);

  const [reachability, setReachability] = useState<ReachabilityResult | null>(null);
  const [permissions, setPermissions] = useState<PermissionAnalysisResult | null>(null);
  const [semantics, setSemantics] = useState<SemanticAnalysisResult | null>(null);
  const [callers, setCallers] = useState<CallersResult | null>(null);

  const [dataFlowField, setDataFlowField] = useState('');
  const [dataFlow, setDataFlow] = useState<DataFlowResult | null>(null);
  const [dataFlowLoading, setDataFlowLoading] = useState(false);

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
        const [permResult, semResult, callersResult] = await Promise.all([
          analyzePermissions([node.id], projectId),
          analyzeChainSemantics(node.id, 5, projectId),
          getCallers(node.id, 3, undefined, projectId),
        ]);
        setPermissions(permResult);
        setSemantics(semResult);
        setCallers(callersResult);
      } catch {
        setPermissions(null);
        setSemantics(null);
        setCallers(null);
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

  const handleDataFlow = useCallback(async () => {
    if (!selectedNode || !dataFlowField.trim()) return;
    setDataFlowLoading(true);
    try {
      const result = await traceDataFlow(selectedNode.id, dataFlowField, 5, projectId);
      setDataFlow(result);
    } catch {
      setDataFlow(null);
    } finally {
      setDataFlowLoading(false);
    }
  }, [selectedNode, dataFlowField, projectId]);

  return (
    <div style={{ padding: 24 }}>
      <Title level={3}>
        <NodeIndexOutlined /> Analysis Dashboard
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Deep node analysis with reachability, permissions, data flow, and caller tracing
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

              {/* Right: Permissions */}
              <Col span={12}>
                <Card
                  title={
                    <Space>
                      <KeyOutlined />
                      <span>Permissions</span>
                    </Space>
                  }
                  size="small"
                >
                  {permissions ? (
                    <div>
                      <Descriptions column={1} size="small">
                        <Descriptions.Item label="Risk Level">
                          {riskTag(permissions.riskLevel)}
                        </Descriptions.Item>
                        <Descriptions.Item label="Total Permissions">
                          {permissions.totalPermissions}
                        </Descriptions.Item>
                      </Descriptions>

                      {permissions.uniquePermissions.length > 0 && (
                        <div style={{ marginTop: 8 }}>
                          <Text strong>Unique Permissions:</Text>
                          <div style={{ marginTop: 4 }}>
                            {permissions.uniquePermissions.map((p) => (
                              <Tag key={p} color="blue" style={{ marginBottom: 4 }}>
                                {p}
                              </Tag>
                            ))}
                          </div>
                        </div>
                      )}

                      {permissions.findings.length > 0 && (
                        <div style={{ marginTop: 8 }}>
                          <Divider style={{ margin: '8px 0' }} />
                          {permissions.findings.map((f, i) => (
                            <Card key={i} size="small" style={{ marginBottom: 4 }}>
                              <Space>
                                <Link onClick={() => goToGraph(f.nodeId)}>
                                  {f.nodeName}
                                </Link>
                                <Tag>{f.nodeType}</Tag>
                              </Space>
                              <div style={{ marginTop: 4 }}>
                                {f.permissions.map((p) => (
                                  <Tag key={p} color="blue" style={{ marginBottom: 2 }}>
                                    {p}
                                  </Tag>
                                ))}
                              </div>
                            </Card>
                          ))}
                        </div>
                      )}
                    </div>
                  ) : (
                    <Empty description="No permission data" />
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
          {/* Left: Semantic Tags */}
          <Col span={8}>
            <Card
              title={
                <Space>
                  <TagOutlined />
                  <span>Semantic Tags</span>
                </Space>
              }
              size="small"
            >
              {semantics ? (
                <div>
                  <Descriptions column={2} size="small">
                    <Descriptions.Item label="Risk Level">
                      {riskTag(semantics.riskLevel)}
                    </Descriptions.Item>
                    <Descriptions.Item label="Total Nodes">
                      <Statistic value={semantics.totalNodes} />
                    </Descriptions.Item>
                  </Descriptions>

                  {semantics.tags.length > 0 && (
                    <div style={{ marginTop: 8 }}>
                      <Text strong>Tags:</Text>
                      <div style={{ marginTop: 4 }}>
                        {semantics.tags.map((t) => (
                          <Tag key={t} color="purple" style={{ marginBottom: 4 }}>
                            {t}
                          </Tag>
                        ))}
                      </div>
                    </div>
                  )}

                  {semantics.chain.length > 0 && (
                    <div style={{ marginTop: 8 }}>
                      <Divider style={{ margin: '8px 0' }} />
                      <Text strong>Chain Preview:</Text>
                      <div style={{ marginTop: 4 }}>
                        {semantics.chain.map((sn) => (
                          <Card key={sn.nodeId} size="small" style={{ marginBottom: 4 }}>
                            <Space>
                              <Link onClick={() => goToGraph(sn.nodeId)}>
                                {sn.nodeName}
                              </Link>
                              <Tag>{sn.nodeType}</Tag>
                              <Tag color="geekblue">{sn.role}</Tag>
                            </Space>
                          </Card>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              ) : (
                <Empty description="No semantic data" />
              )}
            </Card>
          </Col>

          {/* Middle: Data Flow */}
              <Col span={8}>
                <Card
                  title={
                    <Space>
                      <BranchesOutlined />
                      <span>Data Flow</span>
                    </Space>
                  }
                  size="small"
                >
                  <Space.Compact style={{ width: '100%', marginBottom: 12 }}>
                    <Input
                      placeholder="Field/variable name..."
                      value={dataFlowField}
                      onChange={(e) => setDataFlowField(e.target.value)}
                      onPressEnter={handleDataFlow}
                    />
                    <Button type="primary" onClick={handleDataFlow} loading={dataFlowLoading}>
                      Trace
                    </Button>
                  </Space.Compact>

                  {dataFlowLoading && <Spin />}

                  {dataFlow && !dataFlowLoading && (
                    <div>
                      <Descriptions column={1} size="small">
                        <Descriptions.Item label="Total Flows">
                          <Statistic value={dataFlow.totalFlows} />
                        </Descriptions.Item>
                        <Descriptions.Item label="Unique Targets">
                          <Statistic value={dataFlow.uniqueTargets} />
                        </Descriptions.Item>
                      </Descriptions>

                      {dataFlow.flows.length > 0 && (
                        <div style={{ marginTop: 8, maxHeight: 200, overflow: 'auto' }}>
                          {dataFlow.flows.slice(0, 10).map((flow, i) => (
                            <Card key={i} size="small" style={{ marginBottom: 4 }}>
                              <div>
                                <Link onClick={() => goToGraph(flow.sourceId)}>
                                  {flow.sourceName}
                                </Link>
                                <Text type="secondary"> → </Text>
                                <Link onClick={() => goToGraph(flow.targetId)}>
                                  {flow.targetName}
                                </Link>
                              </div>
                              <div>
                                <Tag style={{ fontSize: 10 }}>{flow.pathLength} hops</Tag>
                              </div>
                            </Card>
                          ))}
                          {dataFlow.flows.length > 10 && (
                            <Text type="secondary" style={{ fontSize: 11 }}>
                              +{dataFlow.flows.length - 10} more flows
                            </Text>
                          )}
                        </div>
                      )}
                    </div>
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

export default AnalysisDashboard;
