import React, { useState, useEffect, lazy, Suspense } from 'react';
const ReactECharts = lazy(() => import('echarts-for-react'));
import { Typography, Card, Row, Col, Tag, Spin, Empty, Table, Statistic, Space, Alert, Button } from 'antd';
import { SafetyOutlined, WarningOutlined, CheckCircleOutlined, ExclamationCircleOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { getSecurityAssessment } from '../services/api';
import type { SecurityAssessmentResult, SecurityFinding } from '../types';

const { Title, Text } = Typography;

const riskColors: Record<string, string> = {
  critical: '#dc2626',
  high: '#ef4444',
  medium: '#f59e0b',
  low: '#3b82f6',
  clean: '#10b981',
};

const severityColors: Record<string, string> = {
  critical: '#dc2626',
  high: '#ef4444',
  medium: '#f59e0b',
  low: '#3b82f6',
  info: '#6b7280',
};

const SecurityAssessment: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [data, setData] = useState<SecurityAssessmentResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const load = async () => {
      setLoading(true);
      setError(null);
      try {
        const result = await getSecurityAssessment(projectId);
        setData(result);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load security assessment');
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [projectId]);

  const handleViewNode = (nodeId: string) => {
    navigate(`/projects/${projectId}/nodes?node=${encodeURIComponent(nodeId)}`);
  };

  const riskColor = data ? (riskColors[data.riskLevel] || '#6b7280') : '#6b7280';

  const getRiskIcon = () => {
    if (!data) return <SafetyOutlined />;
    switch (data.riskLevel) {
      case 'critical':
      case 'high':
        return <WarningOutlined />;
      case 'medium':
        return <ExclamationCircleOutlined />;
      default:
        return <CheckCircleOutlined />;
    }
  };

  const columns = [
    {
      title: 'Severity',
      dataIndex: 'severity',
      key: 'severity',
      width: 110,
      render: (severity: string) => (
        <Tag color={severityColors[severity] || '#6b7280'} style={{ fontWeight: 600, textTransform: 'uppercase' }}>
          {severity}
        </Tag>
      ),
    },
    {
      title: 'Category',
      dataIndex: 'patternId',
      key: 'patternId',
      width: 140,
      render: (text: string) => <Text style={{ fontSize: 12 }}>{text}</Text>,
    },
    {
      title: 'Node',
      key: 'node',
      ellipsis: true,
      render: (_: unknown, record: SecurityFinding) => (
        <div>
          <Text strong style={{ fontSize: 13 }}>{record.nodeName}</Text>
          <div><Tag style={{ fontSize: 10, margin: 0 }}>{record.nodeType}</Tag></div>
        </div>
      ),
    },
    {
      title: 'Description',
      dataIndex: 'description',
      key: 'description',
      ellipsis: true,
      render: (text: string) => <Text style={{ fontSize: 12 }}>{text}</Text>,
    },
    {
      title: 'Confidence',
      dataIndex: 'confidence',
      key: 'confidence',
      width: 100,
      render: (text: string) => <Tag>{text}</Tag>,
    },
    {
      title: '',
      key: 'actions',
      width: 140,
      render: (_: unknown, record: SecurityFinding) => (
        <Space size={4}>
          <a onClick={() => handleViewNode(record.nodeId)}>View</a>
          <a onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(record.nodeId)}`)}>Chain</a>
          <a onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(record.nodeId)}`)}>Graph</a>
        </Space>
      ),
    },
  ];

  const severityChartOption = data && data.findings.length > 0 ? {
    tooltip: { trigger: 'item' as const, formatter: '{b}: {c} ({d}%)' },
    legend: { bottom: 0, type: 'scroll' as const },
    series: [{
      type: 'pie',
      radius: ['40%', '70%'],
      avoidLabelOverlap: false,
      label: { show: true, formatter: '{b}: {c}' },
      data: Object.entries(
        data.findings.reduce((acc, f) => {
          acc[f.severity] = (acc[f.severity] || 0) + 1;
          return acc;
        }, {} as Record<string, number>)
      ).map(([name, value]) => ({
        name: name.charAt(0).toUpperCase() + name.slice(1),
        value,
        itemStyle: { color: severityColors[name] || '#6b7280' },
      })),
    }],
  } : null;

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
    return <Empty description="No security assessment data" />;
  }

  const showRiskAlert = data.riskLevel === 'critical' || data.riskLevel === 'high';

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <SafetyOutlined style={{ marginRight: 8 }} />
        Security Assessment
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Automated vulnerability scan detecting crypto misuse, data leaks, and insecure patterns
      </Text>

      {showRiskAlert && (
        <Alert
          type={data.riskLevel === 'critical' ? 'error' : 'warning'}
          message={`Project risk level: ${data.riskLevel.toUpperCase()}`}
          description={data.summary}
          showIcon
          style={{ marginBottom: 16 }}
        />
      )}

      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        <Col xs={12} sm={6}>
          <Card styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Risk Level"
              value={data.riskLevel.toUpperCase()}
              valueStyle={{ color: riskColor, fontSize: 20, fontWeight: 700 }}
              prefix={getRiskIcon()}
            />
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Total Findings"
              value={data.totalFindings}
              valueStyle={{ color: '#1e293b' }}
            />
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card styles={{ body: { padding: 20 } }}>
            <Statistic
              title="High Severity"
              value={data.highSeverityCount}
              valueStyle={{ color: riskColors.high }}
            />
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card styles={{ body: { padding: 20 } }}>
            <Statistic
              title="Nodes Scanned"
              value={data.totalScanned}
              valueStyle={{ color: '#1e293b' }}
            />
          </Card>
        </Col>
      </Row>

      {data.categories.length > 0 && (
        <div style={{ marginBottom: 16 }}>
          <Space wrap>
            {data.categories.map((cat) => (
              <Tag key={cat} color="blue">{cat}</Tag>
            ))}
          </Space>
        </div>
      )}

      {severityChartOption && (
        <Card title="Severity Distribution" size="small"
              style={{ marginBottom: 16, borderRadius: 4, maxWidth: 500 }}>
          <Suspense fallback={<Spin />}><ReactECharts option={severityChartOption} style={{ height: 250 }} /></Suspense>
        </Card>
      )}

      {data.findings.length > 0 ? (
        <Table
          dataSource={data.findings}
          columns={columns}
          rowKey="nodeId"
          size="small"
          pagination={{ pageSize: 15, showSizeChanger: false }}
        />
      ) : (
        <Empty description="No security findings detected" />
      )}
    </div>
  );
};

export default SecurityAssessment;
