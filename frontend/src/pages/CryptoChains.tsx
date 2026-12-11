import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { LockOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { findMethodPatterns, getSecurityAssessment } from '../services/api';
import type { GraphNode, SecurityAssessmentResult } from '../types';

const { Title, Text } = Typography;

const CryptoChains: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [methods, setMethods] = useState<GraphNode[]>([]);
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [m, s] = await Promise.all([
        findMethodPatterns('crypto', projectId, 200).catch(() => [] as GraphNode[]),
        getSecurityAssessment(projectId).catch(() => null),
      ]);
      setMethods(m);
      setSecurity(s);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const cryptoFindings = (security?.findings ?? []).filter((f) =>
    /crypto|encrypt|decrypt|cipher|ssl|tls|auth|password|secret|token/i.test(f.name),
  );

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <LockOutlined style={{ marginRight: 8 }} />Crypto Chains
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Cipher usage, encrypt/decrypt call sites and crypto-related security findings — Cipher, encrypt, decrypt, key generation.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Crypto Methods" value={methods.length} valueStyle={{ color: '#ef4444' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Crypto Findings" value={cryptoFindings.length} valueStyle={{ color: '#fa8c16' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Total Scanned" value={security?.totalScanned ?? 0} />
          </Card>
        </Col>
      </Row>

      {security?.summary && (
        <Alert message={security.summary} type="info" showIcon style={{ marginBottom: 16 }} />
      )}

      <Card
        size="small"
        title={`Crypto call sites (${methods.length})`}
        extra={<Button size="small" onClick={load}>Refresh</Button>}
        style={{ marginBottom: 16 }}
      >
        {methods.length ? (
          <Table
            dataSource={methods}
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
                    <Button
                      type="link" size="small"
                      onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(r.id)}`)}
                    >
                      Chain
                    </Button>
                    <Button
                      type="link" size="small"
                      onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(r.id)}`)}
                    >
                      Graph
                    </Button>
                  </Space>
                ),
              },
            ]}
          />
        ) : <Empty description="No crypto call sites found" />}
      </Card>

      <Card size="small" title={`Crypto-related findings (${cryptoFindings.length})`}>
        {cryptoFindings.length ? (
          <Table
            dataSource={cryptoFindings}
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
        ) : <Empty description="No crypto-related security findings" />}
      </Card>
    </div>
  );
};

export default CryptoChains;
