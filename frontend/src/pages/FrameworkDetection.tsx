import React, { useState, useEffect } from 'react';
import { Typography, Card, Row, Col, Tag, Spin, Empty, Table, Space, Alert, Button } from 'antd';
import { AppstoreOutlined, SafetyCertificateOutlined, CodeOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { detectFrameworkPatterns } from '../services/api';
import type { PatternDetectionResult, FrameworkDetection } from '../types';

const { Title, Text } = Typography;

const categoryColors: Record<string, string> = {
  network: '#2563eb',
  crypto: '#ef4444',
  serialization: '#8b5cf6',
  di: '#0891b2',
  database: '#f59e0b',
  anti_analysis: '#dc2626',
  ui: '#10b981',
};

const protectionAlertType: Record<string, 'error' | 'warning' | 'info'> = {
  heavy: 'error',
  moderate: 'warning',
  light: 'info',
};

const protectionColor: Record<string, string> = {
  heavy: '#dc2626',
  moderate: '#ea580c',
  light: '#3b82f6',
  none: '#10b981',
};

const FrameworkDetectionPage: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [data, setData] = useState<PatternDetectionResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const load = async () => {
      setLoading(true);
      setError(null);
      try {
        const result = await detectFrameworkPatterns(projectId);
        setData(result);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load framework detection');
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [projectId]);

  const handleViewNode = (nodeId: string) => {
    navigate(`/projects/${projectId}/nodes?node=${encodeURIComponent(nodeId)}`);
  };

  const columns = [
    {
      title: 'Framework',
      key: 'framework',
      ellipsis: true,
      render: (_: unknown, record: FrameworkDetection) => {
        const catColor = categoryColors[record.category] || '#6b7280';
        return (
          <div>
            <Space size={6}>
              <AppstoreOutlined style={{ color: catColor }} />
              <Text strong style={{ fontSize: 13 }}>{record.frameworkName}</Text>
            </Space>
            <div style={{ marginTop: 2 }}>
              <Tag style={{ fontSize: 10, margin: 0, color: catColor, borderColor: catColor }}>{record.category}</Tag>
            </div>
          </div>
        );
      },
    },
    {
      title: 'Matches',
      dataIndex: 'matchCount',
      key: 'matchCount',
      width: 100,
      sorter: (a: FrameworkDetection, b: FrameworkDetection) => a.matchCount - b.matchCount,
      render: (count: number) => <Tag color="blue">{count}</Tag>,
    },
    {
      title: 'Sample Signatures',
      dataIndex: 'matchedNodes',
      key: 'signatures',
      width: 300,
      render: (nodes: FrameworkDetection['matchedNodes']) => {
        if (!nodes || nodes.length === 0) return <Text type="secondary">-</Text>;
        const shown = nodes.slice(0, 3);
        return (
          <Space size={4} wrap>
            {shown.map((n, i) => (
              <Tag key={i} style={{ fontSize: 11 }}>{n.matchedSignature}</Tag>
            ))}
            {nodes.length > 3 && <Tag style={{ fontSize: 11 }}>+{nodes.length - 3}</Tag>}
          </Space>
        );
      },
    },
    {
      title: '',
      key: 'view',
      width: 60,
      render: (_: unknown, record: FrameworkDetection) => {
        if (record.matchedNodes.length === 0) return null;
        return (
          <a onClick={() => handleViewNode(record.matchedNodes[0].nodeId)}>View</a>
        );
      },
    },
  ];

  if (loading) {
    return <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>;
  }

  if (error) {
    return (
      <Empty description={<span style={{ color: '#ef4444' }}>{error}</span>}>
        <Button type="primary" onClick={() => window.location.reload()}>Retry</Button>
      </Empty>
    );
  }

  if (!data) {
    return <Empty description="No framework detection data" />;
  }

  const showAntiAnalysis = data.antiAnalysis && data.antiAnalysis.protectionLevel !== 'none';

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <SafetyCertificateOutlined style={{ marginRight: 8 }} />
        Framework Detection
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Detect third-party libraries, SDKs, and anti-analysis protections
      </Text>

      {showAntiAnalysis && (
        <Alert
          type={protectionAlertType[data.antiAnalysis.protectionLevel] || 'info'}
          message={`Anti-analysis protection detected: ${data.antiAnalysis.protectionLevel.toUpperCase()}`}
          description={`${data.antiAnalysis.totalTechniques} technique(s) detected. Anti-debug: ${data.antiAnalysis.hasAntiDebug ? 'Yes' : 'No'}, Anti-hook: ${data.antiAnalysis.hasAntiHook ? 'Yes' : 'No'}, Obfuscation: ${data.antiAnalysis.hasObfuscation ? 'Yes' : 'No'}`}
          showIcon
          style={{ marginBottom: 16 }}
        />
      )}

      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        <Col xs={12} sm={8}>
          <Card styles={{ body: { padding: 20 } }}>
            <Space>
              <AppstoreOutlined style={{ fontSize: 24, color: '#2563eb' }} />
              <div>
                <div style={{ fontWeight: 700, fontSize: 20, color: '#1e293b' }}>{data.totalFrameworks}</div>
                <Text type="secondary" style={{ fontSize: 12 }}>Frameworks Detected</Text>
              </div>
            </Space>
          </Card>
        </Col>
        <Col xs={12} sm={8}>
          <Card styles={{ body: { padding: 20 } }}>
            <Space>
              <CodeOutlined style={{ fontSize: 24, color: '#8b5cf6' }} />
              <div>
                <div style={{ fontWeight: 700, fontSize: 20, color: '#1e293b' }}>{data.categories.length}</div>
                <Text type="secondary" style={{ fontSize: 12 }}>Categories</Text>
              </div>
            </Space>
          </Card>
        </Col>
        <Col xs={12} sm={8}>
          <Card styles={{ body: { padding: 20 } }}>
            <Space>
              <SafetyCertificateOutlined style={{ fontSize: 24, color: protectionColor[data.antiAnalysis?.protectionLevel || 'none'] }} />
              <div>
                <div style={{ fontWeight: 700, fontSize: 20, color: protectionColor[data.antiAnalysis?.protectionLevel || 'none'], textTransform: 'uppercase' }}>
                  {data.antiAnalysis?.protectionLevel || 'none'}
                </div>
                <Text type="secondary" style={{ fontSize: 12 }}>Protection Level</Text>
              </div>
            </Space>
          </Card>
        </Col>
      </Row>

      {data.frameworks.length > 0 ? (
        <Table
          dataSource={data.frameworks}
          columns={columns}
          rowKey="frameworkId"
          size="small"
          pagination={{ pageSize: 15, showSizeChanger: false }}
        />
      ) : (
        <Empty description="No frameworks detected" />
      )}
    </div>
  );
};

export default FrameworkDetectionPage;
