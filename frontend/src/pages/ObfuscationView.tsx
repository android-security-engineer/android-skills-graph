import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { EyeInvisibleOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { getSecurityAssessment, findMethodPatterns } from '../services/api';
import type { SecurityAssessmentResult, GraphNode } from '../types';

const { Title, Text } = Typography;

const OBFUSCATION_KEYWORDS = ['obfusc', 'proguard', 'r8', 'dexguard', 'encrypt', 'reflect', 'native', 'loader'];

const ObfuscationView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [indicators, setIndicators] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [s, refl, nat] = await Promise.all([
        getSecurityAssessment(projectId).catch(() => null),
        findMethodPatterns('reflection', projectId, 100).catch(() => [] as GraphNode[]),
        findMethodPatterns('native_method', projectId, 100).catch(() => [] as GraphNode[]),
      ]);
      setSecurity(s);
      const seen = new Map<string, GraphNode>();
      [...refl, ...nat].forEach((n) => { if (!seen.has(n.id)) seen.set(n.id, n); });
      setIndicators([...seen.values()]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const obfFindings = (security?.findings ?? []).filter((f) =>
    new RegExp(OBFUSCATION_KEYWORDS.join('|'), 'i').test(f.name),
  );

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <EyeInvisibleOutlined style={{ marginRight: 8 }} />Obfuscation Detection
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Packing and obfuscation signals — reflection / native-method indicators plus matching security findings.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Obfuscation Findings" value={obfFindings.length} valueStyle={{ color: '#722ed1' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Reflection / Native Indicators" value={indicators.length} valueStyle={{ color: '#8b5cf6' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Total Scanned" value={security?.totalScanned ?? 0} />
          </Card>
        </Col>
      </Row>

      {security?.summary ? <Alert message={security.summary} type="info" showIcon style={{ marginBottom: 16 }} /> : <Empty description="No obfuscation data" />}

      <Card
        size="small"
        title={`Indicators (${indicators.length})`}
        extra={<Button size="small" onClick={load}>Refresh</Button>}
        style={{ marginBottom: 16 }}
      >
        {indicators.length ? (
          <Table
            dataSource={indicators}
            rowKey="id"
            size="small"
            pagination={{ pageSize: 10 }}
            columns={[
              {
                title: 'Method', dataIndex: 'name', key: 'name', ellipsis: true,
                render: (v: string) => <Text strong style={{ fontSize: 12 }}>{String(v)}</Text>,
              },
              {
                title: 'Class', dataIndex: 'classDescriptor', key: 'classDescriptor', ellipsis: true,
                render: (v: string) => (
                  <Text code style={{ fontSize: 11 }}>
                    {v ? String(v).replace(/\//g, '.').replace(/^L|;$/g, '') : 'N/A'}
                  </Text>
                ),
              },
              {
                title: '', key: 'actions', width: 130,
                render: (_: unknown, r: GraphNode) => (
                  <Space size={4}>
                    <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(r.id)}`)}>Chain</Button>
                    <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(r.id)}`)}>Graph</Button>
                  </Space>
                ),
              },
            ]}
          />
        ) : <Empty description="No reflection/native indicators found" />}
      </Card>

      <Card size="small" title={`Matching findings (${obfFindings.length})`}>
        {obfFindings.length ? (
          <Table
            dataSource={obfFindings}
            rowKey="nodeId"
            size="small"
            pagination={{ pageSize: 10 }}
            columns={[
              { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
              { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag>{v}</Tag> },
              {
                title: 'Severity', dataIndex: 'severity', key: 'severity',
                render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag>,
              },
            ]}
          />
        ) : <Empty description="No obfuscation-related findings" />}
      </Card>
    </div>
  );
};

export default ObfuscationView;
