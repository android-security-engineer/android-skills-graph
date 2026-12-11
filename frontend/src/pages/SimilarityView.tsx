import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { CopyOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { detectFrameworkPatterns, getGraphStats, analyzeSkillGraph } from '../services/api';
import type { PatternDetectionResult, GraphStats, SkillGraphAnalysis } from '../types';

const { Title, Text } = Typography;

const SimilarityView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [patterns, setPatterns] = useState<PatternDetectionResult | null>(null);
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [skillGraph, setSkillGraph] = useState<SkillGraphAnalysis | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [p, s, g] = await Promise.all([
        detectFrameworkPatterns(projectId).catch(() => null),
        getGraphStats(projectId).catch(() => null),
        analyzeSkillGraph(projectId).catch(() => null),
      ]);
      setPatterns(p);
      setStats(s);
      setSkillGraph(g);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const categories = patterns?.categories ?? [];
  const typeEntries = stats ? Object.entries(stats.nodesByType).sort((a, b) => Number(b[1]) - Number(a[1])) : [];
  // Heuristic clusters: node types with more than one node hint at repeated / similar structures.
  const clusters = typeEntries.filter(([, c]) => Number(c) > 1);

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <CopyOutlined style={{ marginRight: 8 }} />Similarity Analysis
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Repeated structures — node-type distribution as similarity clusters, plus framework categories and skill-graph shape.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Frameworks" value={patterns?.totalFrameworks ?? 0} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Node Types" value={typeEntries.length} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Repeated Types" value={clusters.length} valueStyle={{ color: '#722ed1' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Skill Nodes" value={skillGraph?.totalNodes ?? 0} />
          </Card>
        </Col>
      </Row>

      {patterns?.summary ? (
        <Alert message={patterns.summary} type="info" showIcon style={{ marginBottom: 16 }} />
      ) : <Empty description="No similarity data" />}

      <Card size="small" title={`Similarity clusters (${clusters.length})`} extra={<Button size="small" onClick={load}>Refresh</Button>} style={{ marginBottom: 16 }}>
        {clusters.length ? (
          <Space wrap>
            {clusters.map(([t, c]) => (
              <Tag key={t} color="purple">{t}: {String(c)} nodes</Tag>
            ))}
          </Space>
        ) : <Empty description="No repeated node types — nothing looks duplicated" />}
      </Card>

      <Row gutter={16}>
        <Col span={12}>
          <Card size="small" title={`Framework categories (${categories.length})`}>
            {categories.length ? (
              <Space wrap>{categories.map((c) => <Tag key={c} color="geekblue">{c}</Tag>)}</Space>
            ) : <Empty description="No categories detected" />}
          </Card>
        </Col>
        <Col span={12}>
          <Card size="small" title="Skill graph shape">
            {skillGraph ? (
              <Space wrap>
                {Object.entries(skillGraph.nodesByType).map(([t, c]) => (
                  <Tag key={t} color="blue">{t}: {String(c)}</Tag>
                ))}
                {Object.entries(skillGraph.edgesByType).map(([t, c]) => (
                  <Tag key={t} color="cyan">{t}: {String(c)}</Tag>
                ))}
              </Space>
            ) : <Empty description="No skill graph data" />}
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default SimilarityView;
