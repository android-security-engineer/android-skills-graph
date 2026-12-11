import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button } from 'antd';
import { AlertOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { scanMalware, getEntryPoints, getSecurityAssessment } from '../services/api';
import type { EntryPointResult, SecurityAssessmentResult } from '../types';

const { Title, Text } = Typography;

const AttackSurfaceView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [malware, setMalware] = useState<Record<string, unknown> | null>(null);
  const [entries, setEntries] = useState<EntryPointResult | null>(null);
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [m, e, s] = await Promise.all([
        scanMalware(projectId).catch(() => null),
        getEntryPoints(projectId).catch(() => null),
        getSecurityAssessment(projectId).catch(() => null),
      ]);
      setMalware(m);
      setEntries(e);
      setSecurity(s);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const riskScore = Number(malware?.riskScore ?? 0);
  const entryList = entries?.entryPoints ?? [];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <AlertOutlined style={{ marginRight: 8 }} />Attack Surface
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Exposed entry points, risky nodes and security findings — everything an attacker can reach first.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Entry Points" value={entries?.totalEntryPoints ?? 0} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Risk Score" value={riskScore} suffix="/100" valueStyle={{ color: riskScore > 50 ? '#cf1322' : '#3f8600' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Suspicious Nodes" value={Number(malware?.suspiciousNodeCount ?? 0)} valueStyle={{ color: '#cf1322' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Security Findings" value={security?.totalFindings ?? 0} valueStyle={{ color: '#fa8c16' }} />
          </Card>
        </Col>
      </Row>

      {malware?.summary ? (
        <Alert message={String(malware.summary)} type={riskScore > 50 ? 'error' : 'info'} showIcon style={{ marginBottom: 16 }} />
      ) : <Empty description="No attack surface data" />}

      <Row gutter={16}>
        <Col span={12}>
          <Card size="small" title={`Exposed entries (${entryList.length})`} extra={<Button size="small" onClick={load}>Refresh</Button>}>
            {entryList.length ? (
              <Table
                dataSource={entryList} rowKey="nodeId" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
                  { title: 'Type', dataIndex: 'nodeType', key: 'nodeType', render: (v: string) => <Tag color="blue">{v}</Tag> },
                  {
                    title: '', key: 'go', width: 90,
                    render: (_: unknown, r: { nodeId: string }) => (
                      <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(r.nodeId)}`)}>Trace</Button>
                    ),
                  },
                ]}
              />
            ) : <Empty description="No entry points found" />}
          </Card>
        </Col>
        <Col span={12}>
          <Card size="small" title={`Top findings (${security?.findings?.length ?? 0})`}>
            {(security?.findings?.length ?? 0) ? (
              <Table
                dataSource={security!.findings} rowKey="nodeId" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
                  {
                    title: 'Severity', dataIndex: 'severity', key: 'severity',
                    render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag>,
                  },
                ]}
              />
            ) : <Empty description="No security findings" />}
          </Card>
        </Col>
      </Row>

      {entries?.countByType && Object.keys(entries.countByType).length > 0 && (
        <Card size="small" title="By Type" style={{ marginTop: 16 }}>
          {Object.entries(entries.countByType).map(([k, v]) => (
            <Tag key={k} color="geekblue" style={{ marginBottom: 4 }}>{k}: {String(v)}</Tag>
          ))}
        </Card>
      )}
    </div>
  );
};

export default AttackSurfaceView;
