import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { DeleteOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { getGraphStats, getEntryPoints, findNodesPaged } from '../services/api';
import type { GraphStats, EntryPointResult, GraphNode } from '../types';

const { Title, Text } = Typography;

const DeadCodeView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [entries, setEntries] = useState<EntryPointResult | null>(null);
  const [isolated, setIsolated] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [s, e, paged] = await Promise.all([
        getGraphStats(projectId).catch(() => null),
        getEntryPoints(projectId).catch(() => null),
        findNodesPaged({ projectId, limit: 200, offset: 0 }).catch(() => null),
      ]);
      setStats(s);
      setEntries(e);
      setIsolated((paged?.nodes ?? []).slice(0, 50));
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const totalNodes = stats?.totalNodes ?? 0;
  const reachable = entries?.totalEntryPoints ?? 0;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <DeleteOutlined style={{ marginRight: 8 }} />Dead Code Analysis
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Unreachable-code heuristics — graph totals versus reachable entry points, plus a candidate-node sample to triage.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Total Nodes" value={totalNodes} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Entry Points" value={reachable} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic
              title="Triage Sample"
              value={isolated.length}
              valueStyle={{ color: '#fa8c16' }}
            />
          </Card>
        </Col>
      </Row>

      <Alert
        message={stats ? `Graph holds ${totalNodes} nodes / ${stats.totalEdges} edges; ${reachable} entry points seed reachability.` : 'No dead code data'}
        description="True dead-code detection needs full reachability from all entries — use Chain Trace reachability per candidate to confirm before deleting."
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
      />

      <Card
        size="small"
        title={`Triage candidates (${isolated.length})`}
        extra={<Button size="small" onClick={load}>Refresh</Button>}
      >
        {isolated.length ? (
          <Table
            dataSource={isolated}
            rowKey="id"
            size="small"
            pagination={{ pageSize: 10 }}
            columns={[
              {
                title: 'Node', dataIndex: 'name', key: 'name', ellipsis: true,
                render: (v: string, r: GraphNode) => <Text strong style={{ fontSize: 12 }}>{String(r.displayName ?? v ?? r.id)}</Text>,
              },
              { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag>{v}</Tag> },
              {
                title: '', key: 'actions', width: 160,
                render: (_: unknown, r: GraphNode) => (
                  <Space size={4}>
                    <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(r.id)}`)}>Trace</Button>
                    <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(r.id)}`)}>Graph</Button>
                  </Space>
                ),
              },
            ]}
          />
        ) : <Empty description="No candidate nodes sampled" />}
      </Card>

      {stats && Object.keys(stats.nodesByType).length > 0 && (
        <Card size="small" title="Nodes by Type" style={{ marginTop: 16 }}>
          {Object.entries(stats.nodesByType).map(([t, c]) => (
            <Tag key={t} color="blue" style={{ marginBottom: 4 }}>{t}: {String(c)}</Tag>
          ))}
        </Card>
      )}
    </div>
  );
};

export default DeadCodeView;
