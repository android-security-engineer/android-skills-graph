import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button } from 'antd';
import { SafetyCertificateOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getSecurityAssessment, searchNodes } from '../services/api';
import type { SecurityAssessmentResult, GraphNode } from '../types';

const { Title, Text } = Typography;

const PERMISSION_KEYWORDS = ['permission', 'auth', 'grant', 'requestpermission', 'checkpermission', 'role', 'privilege'];

const PermissionsFlowView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [permNodes, setPermNodes] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [s, ...lists] = await Promise.all([
        getSecurityAssessment(projectId).catch(() => null),
        ...PERMISSION_KEYWORDS.slice(0, 4).map((k) => searchNodes(k, 30, projectId).catch(() => [] as GraphNode[])),
      ]);
      setSecurity(s);
      const seen = new Map<string, GraphNode>();
      (lists as GraphNode[][]).flat().forEach((n) => { if (!seen.has(n.id)) seen.set(n.id, n); });
      setPermNodes([...seen.values()]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const permFindings = (security?.findings ?? []).filter((f) =>
    new RegExp(PERMISSION_KEYWORDS.join('|'), 'i').test(f.name),
  );
  const highPerm = permFindings.filter((f) => f.severity === 'high').length;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <SafetyCertificateOutlined style={{ marginRight: 8 }} />Permissions Flow
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Permission and auth surface — permission-related nodes plus auth findings from the security assessment.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Permission Nodes" value={permNodes.length} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Permission Findings" value={permFindings.length} valueStyle={{ color: '#fa8c16' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="High Severity" value={highPerm} valueStyle={{ color: '#cf1322' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Total Scanned" value={security?.totalScanned ?? 0} />
          </Card>
        </Col>
      </Row>

      {security?.summary ? <Alert message={security.summary} type="info" showIcon style={{ marginBottom: 16 }} /> : <Empty description="No permissions data" />}

      <Row gutter={16}>
        <Col span={12}>
          <Card size="small" title={`Permission nodes (${permNodes.length})`} extra={<Button size="small" onClick={load}>Refresh</Button>}>
            {permNodes.length ? (
              <Table
                dataSource={permNodes} rowKey="id" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  {
                    title: 'Node', dataIndex: 'name', key: 'name', ellipsis: true,
                    render: (v: string, r: GraphNode) => <Text strong style={{ fontSize: 12 }}>{String(r.displayName ?? v ?? r.id)}</Text>,
                  },
                  { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag color="blue">{v}</Tag> },
                ]}
              />
            ) : <Empty description="No permission nodes found" />}
          </Card>
        </Col>
        <Col span={12}>
          <Card size="small" title={`Auth findings (${permFindings.length})`}>
            {permFindings.length ? (
              <Table
                dataSource={permFindings} rowKey="nodeId" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
                  {
                    title: 'Severity', dataIndex: 'severity', key: 'severity',
                    render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag>,
                  },
                ]}
              />
            ) : <Empty description="No permission-related findings" />}
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default PermissionsFlowView;
