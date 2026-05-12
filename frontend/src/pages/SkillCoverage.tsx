import React, { useEffect, useState } from 'react';
import {
  Typography,
  Card,
  Row,
  Col,
  Tag,
  Spin,
  Empty,
  Descriptions,
  Space,
  Progress,
  Alert,
  Statistic,
  Divider,
} from 'antd';
import {
  PieChartOutlined,
  CheckCircleOutlined,
  ExclamationCircleOutlined,
  AppstoreOutlined,
} from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { analyzeSkillCoverage, analyzeSkillGraph } from '../services/api';
import type { SkillCoverageResult, SkillGraphAnalysis } from '../types';

const { Title, Text } = Typography;

const difficultyColors: Record<string, string> = {
  beginner: 'green',
  intermediate: 'blue',
  advanced: 'orange',
  expert: 'red',
};

const SkillCoverage: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [coverage, setCoverage] = useState<SkillCoverageResult | null>(null);
  const [graphAnalysis, setGraphAnalysis] = useState<SkillGraphAnalysis | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  useEffect(() => {
    if (!projectId) { setLoading(false); return; }
    setLoading(true);
    setError(false);
    Promise.allSettled([
      analyzeSkillCoverage(projectId).then(setCoverage).catch(() => setError(true)),
      analyzeSkillGraph(projectId).then(setGraphAnalysis).catch(() => {}),
    ]).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) {
    return (
      <div style={{ textAlign: 'center', padding: 80 }}>
        <Spin size="large" />
        <div style={{ marginTop: 12 }}>Analyzing skill coverage...</div>
      </div>
    );
  }

  if (error && !coverage) {
    return (
      <Empty description="Unable to load coverage data">
        <Typography.Link onClick={() => window.location.reload()}>Retry</Typography.Link>
      </Empty>
    );
  }

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <PieChartOutlined /> Skill Coverage
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Analyze skill distribution, coverage gaps, and knowledge graph connectivity
      </Text>

      {/* Overview Cards */}
      <Row gutter={16}>
        <Col span={6}>
          <Card style={{ textAlign: 'center' }}>
            <Statistic
              title="Total Skills"
              value={coverage?.totalSkills ?? 0}
              prefix={<AppstoreOutlined style={{ color: '#4CAF50' }} />}
              valueStyle={{ color: '#4CAF50' }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card style={{ textAlign: 'center' }}>
            <Statistic
              title="Categories Covered"
              value={coverage?.coveredCategories ?? 0}
              suffix={`/ ${coverage?.totalCategories ?? 0}`}
              prefix={<CheckCircleOutlined style={{ color: '#2196F3' }} />}
              valueStyle={{ color: '#2196F3' }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card style={{ textAlign: 'center' }}>
            <Statistic
              title="Coverage"
              value={coverage?.coveragePercentage ?? 0}
              suffix="%"
              prefix={<PieChartOutlined style={{ color: '#FF9800' }} />}
              valueStyle={{ color: '#FF9800' }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card style={{ textAlign: 'center' }}>
            <Statistic
              title="Coverage Gaps"
              value={coverage?.gaps.length ?? 0}
              prefix={<ExclamationCircleOutlined style={{ color: coverage?.gaps.length ? '#ef4444' : '#10b981' }} />}
              valueStyle={{ color: coverage?.gaps.length ? '#ef4444' : '#10b981' }}
            />
          </Card>
        </Col>
      </Row>

      {/* Coverage Progress */}
      {coverage && (
        <Card title="Coverage Progress" style={{ marginTop: 16 }}>
          <Progress
            percent={Math.round(coverage.coveragePercentage)}
            strokeColor={{
              '0%': '#4CAF50',
              '100%': '#2196F3',
            }}
            size="default"
          />
          <div style={{ marginTop: 8 }}>
            <Text type="secondary">
              {coverage.coveredCategories} of {coverage.totalCategories} categories covered
            </Text>
          </div>
        </Card>
      )}

      {/* Gaps Alert */}
      {coverage && coverage.gaps.length > 0 && (
        <Alert
          type="warning"
          message="Coverage Gaps Detected"
          description={
            <div>
              <Text>The following categories have no skills defined:</Text>
              <div style={{ marginTop: 8 }}>
                {coverage.gaps.map((gap) => (
                  <Tag key={gap} color="red" style={{ marginBottom: 4 }}>{gap}</Tag>
                ))}
              </div>
            </div>
          }
          showIcon
          style={{ marginTop: 16 }}
        />
      )}

      <Row gutter={16} style={{ marginTop: 16 }}>
        {/* Category Breakdown */}
        <Col span={14}>
          <Card title="Category Breakdown">
            {coverage && coverage.categories.length > 0 ? (
              coverage.categories.map((cat, i) => (
                <Card key={i} size="small" style={{ marginBottom: 8 }}>
                  <Row align="middle">
                    <Col span={8}>
                      <Text strong>{cat.category}</Text>
                    </Col>
                    <Col span={8}>
                      <Space>
                        <Tag color="blue">{cat.skillCount} skills</Tag>
                        <Tag color={difficultyColors[cat.avgDifficulty] ?? 'default'}>
                          {cat.avgDifficulty}
                        </Tag>
                      </Space>
                    </Col>
                    <Col span={8}>
                      <Progress percent={Math.round(cat.percentage)} size="small" />
                    </Col>
                  </Row>
                  {cat.tools.length > 0 && (
                    <div style={{ marginTop: 4 }}>
                      <Text type="secondary" style={{ fontSize: 11 }}>Tools: </Text>
                      {cat.tools.slice(0, 5).map((tool) => (
                        <Tag key={tool} style={{ fontSize: 10, marginBottom: 2 }}>{tool}</Tag>
                      ))}
                      {cat.tools.length > 5 && (
                        <Text type="secondary" style={{ fontSize: 10 }}>+{cat.tools.length - 5} more</Text>
                      )}
                    </div>
                  )}
                </Card>
              ))
            ) : (
              <Empty description="No category data available" image={Empty.PRESENTED_IMAGE_SIMPLE} />
            )}
          </Card>
        </Col>

        {/* Graph Analysis */}
        <Col span={10}>
          <Card title="Graph Analysis">
            {graphAnalysis ? (
              <>
                <Descriptions column={1} size="small">
                  <Descriptions.Item label="Total Nodes">{graphAnalysis.totalNodes}</Descriptions.Item>
                  <Descriptions.Item label="Total Edges">{graphAnalysis.totalEdges}</Descriptions.Item>
                  <Descriptions.Item label="Avg Connectivity">
                    {graphAnalysis.avgConnectivity.toFixed(2)}
                  </Descriptions.Item>
                </Descriptions>

                {graphAnalysis.clusters.length > 0 && (
                  <>
                    <Divider orientation="left" style={{ fontSize: 13 }}>Clusters ({graphAnalysis.clusters.length})</Divider>
                    {graphAnalysis.clusters.slice(0, 5).map((cluster) => (
                      <Card key={cluster.id} size="small" style={{ marginBottom: 4 }}>
                        <Space>
                          <Text strong>{cluster.name}</Text>
                          <Tag>{cluster.size} skills</Tag>
                        </Space>
                      </Card>
                    ))}
                  </>
                )}

                {graphAnalysis.centralSkills.length > 0 && (
                  <>
                    <Divider orientation="left" style={{ fontSize: 13 }}>Central Skills</Divider>
                    {graphAnalysis.centralSkills.slice(0, 5).map((skill) => (
                      <Card key={skill.id} size="small" style={{ marginBottom: 4 }}>
                        <Space>
                          <Text>{skill.name}</Text>
                          <Tag color="purple">centrality: {skill.centrality.toFixed(3)}</Tag>
                        </Space>
                      </Card>
                    ))}
                  </>
                )}

                {graphAnalysis.orphanSkills.length > 0 && (
                  <>
                    <Divider orientation="left" style={{ fontSize: 13 }}>Orphan Skills (No Connections)</Divider>
                    {graphAnalysis.orphanSkills.slice(0, 10).map((skill) => (
                      <Tag key={skill.id} color="default" style={{ marginBottom: 4 }}>{skill.name}</Tag>
                    ))}
                    {graphAnalysis.orphanSkills.length > 10 && (
                      <Text type="secondary" style={{ fontSize: 11 }}>
                        +{graphAnalysis.orphanSkills.length - 10} more
                      </Text>
                    )}
                  </>
                )}
              </>
            ) : (
              <Empty description="No graph analysis data" image={Empty.PRESENTED_IMAGE_SIMPLE} />
            )}
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default SkillCoverage;
