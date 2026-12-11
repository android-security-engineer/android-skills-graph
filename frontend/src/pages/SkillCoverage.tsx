import React, { useEffect, useState, useMemo } from 'react';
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
  Statistic,
  Divider,
  Table,
} from 'antd';
import {
  PieChartOutlined,
  AppstoreOutlined,
  LinkOutlined,
  SwapOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import { analyzeSkillCoverage, analyzeSkillGraph } from '../services/api';
import type { SkillCoverageResult, SkillGraphAnalysis } from '../types';

const { Title, Text, Link } = Typography;

const SkillCoverage: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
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

  const goToGraph = (nodeId: string) => {
    navigate(`/projects/${projectId}/graph?node=${nodeId}`);
  };

  // Top connected skills by total relation count.
  const topConnected = useMemo(() => {
    if (!coverage) return [];
    return [...coverage.skills]
      .map((s) => ({ ...s, total: s.dependencyCount + s.complementCount + s.conflictCount }))
      .sort((a, b) => b.total - a.total)
      .slice(0, 10);
  }, [coverage]);

  // Orphan skills (no relations at all) — derived from real counts.
  const orphans = useMemo(() => {
    if (!coverage) return [];
    return coverage.skills.filter(
      (s) => s.dependencyCount === 0 && s.complementCount === 0 && s.conflictCount === 0,
    );
  }, [coverage]);

  const maxTotal = topConnected.length > 0 ? topConnected[0].total : 1;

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
        Per-skill relation counts and knowledge-graph distribution — {coverage?.summary}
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
              title="Dependencies"
              value={coverage?.totalDependencies ?? 0}
              prefix={<LinkOutlined style={{ color: '#2196F3' }} />}
              valueStyle={{ color: '#2196F3' }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card style={{ textAlign: 'center' }}>
            <Statistic
              title="Complements"
              value={coverage?.totalComplements ?? 0}
              prefix={<SwapOutlined style={{ color: '#4CAF50' }} />}
              valueStyle={{ color: '#4CAF50' }}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card style={{ textAlign: 'center' }}>
            <Statistic
              title="Conflicts"
              value={coverage?.totalConflicts ?? 0}
              prefix={<WarningOutlined style={{ color: '#ef4444' }} />}
              valueStyle={{ color: '#ef4444' }}
            />
          </Card>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginTop: 16 }}>
        {/* Most connected skills */}
        <Col span={14}>
          <Card title="Most Connected Skills">
            {topConnected.length > 0 ? (
              topConnected.map((s) => (
                <Card key={s.id} size="small" style={{ marginBottom: 8 }}>
                  <Row align="middle" gutter={8}>
                    <Col span={8}>
                      <Link onClick={() => goToGraph(s.id)}>
                        {String(s.name || s.id).split('/').pop()}
                      </Link>
                      {s.category && (
                        <div><Tag style={{ fontSize: 10, marginTop: 2 }}>{String(s.category)}</Tag></div>
                      )}
                    </Col>
                    <Col span={8}>
                      <Space wrap size={4}>
                        <Tag color="blue">{s.dependencyCount} deps</Tag>
                        <Tag color="green">{s.complementCount} comp</Tag>
                        <Tag color={s.conflictCount > 0 ? 'red' : 'default'}>{s.conflictCount} conf</Tag>
                      </Space>
                    </Col>
                    <Col span={8}>
                      <Progress
                        percent={maxTotal > 0 ? Math.round((s.total / maxTotal) * 100) : 0}
                        size="small"
                        format={() => `${s.total}`}
                      />
                    </Col>
                  </Row>
                </Card>
              ))
            ) : (
              <Empty description="No skill data available" image={Empty.PRESENTED_IMAGE_SIMPLE} />
            )}
          </Card>

          {/* Full per-skill table */}
          {coverage && coverage.skills.length > 10 && (
            <Card title="All Skills" style={{ marginTop: 16 }}>
              <Table
                size="small"
                rowKey="id"
                pagination={{ pageSize: 10, showSizeChanger: false }}
                dataSource={coverage.skills}
                columns={[
                  {
                    title: 'Skill',
                    dataIndex: 'name',
                    key: 'name',
                    render: (v: unknown, r) => (
                      <Link onClick={() => goToGraph(r.id)}>
                        {String(v || r.id).split('/').pop()}
                      </Link>
                    ),
                  },
                  { title: 'Category', dataIndex: 'category', key: 'category', render: (v: unknown) => v ? String(v) : <Text type="secondary">—</Text> },
                  { title: 'Deps', dataIndex: 'dependencyCount', key: 'deps', sorter: (a, b) => a.dependencyCount - b.dependencyCount },
                  { title: 'Comp', dataIndex: 'complementCount', key: 'comp', sorter: (a, b) => a.complementCount - b.complementCount },
                  { title: 'Conf', dataIndex: 'conflictCount', key: 'conf', sorter: (a, b) => a.conflictCount - b.conflictCount },
                ]}
              />
            </Card>
          )}
        </Col>

        {/* Graph distribution + orphans */}
        <Col span={10}>
          <Card title="Graph Distribution">
            {graphAnalysis ? (
              <>
                <Descriptions column={1} size="small">
                  <Descriptions.Item label="Total Nodes">{graphAnalysis.totalNodes}</Descriptions.Item>
                  <Descriptions.Item label="Total Edges">{graphAnalysis.totalEdges}</Descriptions.Item>
                </Descriptions>

                {Object.keys(graphAnalysis.nodesByType ?? {}).length > 0 && (
                  <>
                    <Divider titlePlacement="left" style={{ fontSize: 13 }}>Nodes by Type</Divider>
                    <Space wrap>
                      {Object.entries(graphAnalysis.nodesByType).map(([t, c]) => (
                        <Tag key={t} color="blue">{t}: {c}</Tag>
                      ))}
                    </Space>
                  </>
                )}

                {Object.keys(graphAnalysis.edgesByType ?? {}).length > 0 && (
                  <>
                    <Divider titlePlacement="left" style={{ fontSize: 13 }}>Edges by Type</Divider>
                    <Space wrap>
                      {Object.entries(graphAnalysis.edgesByType).map(([t, c]) => (
                        <Tag key={t} color="cyan">{t}: {c}</Tag>
                      ))}
                    </Space>
                  </>
                )}

                {Object.keys(graphAnalysis.categories ?? {}).length > 0 && (
                  <>
                    <Divider titlePlacement="left" style={{ fontSize: 13 }}>Skill Categories</Divider>
                    <Space wrap>
                      {Object.entries(graphAnalysis.categories).map(([c, n]) => (
                        <Tag key={c} color="purple">{c}: {n}</Tag>
                      ))}
                    </Space>
                  </>
                )}
              </>
            ) : (
              <Empty description="No graph analysis data" image={Empty.PRESENTED_IMAGE_SIMPLE} />
            )}
          </Card>

          <Card title={`Orphan Skills (${orphans.length})`} style={{ marginTop: 16 }}>
            {orphans.length > 0 ? (
              <>
                <Text type="secondary" style={{ display: 'block', marginBottom: 8, fontSize: 12 }}>
                  Skills with no dependency, complement, or conflict relations — candidates for wiring up.
                </Text>
                <Space wrap>
                  {orphans.slice(0, 20).map((s) => (
                    <Tag key={s.id} style={{ marginBottom: 4 }}>
                      <Link onClick={() => goToGraph(s.id)}>{String(s.name || s.id).split('/').pop()}</Link>
                    </Tag>
                  ))}
                </Space>
                {orphans.length > 20 && (
                  <Text type="secondary" style={{ fontSize: 11 }}>+{orphans.length - 20} more in the table</Text>
                )}
              </>
            ) : (
              <Empty description="No orphans — every skill is connected" image={Empty.PRESENTED_IMAGE_SIMPLE} />
            )}
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default SkillCoverage;
