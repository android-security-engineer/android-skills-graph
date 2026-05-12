import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { SettingOutlined, WarningOutlined } from '@ant-design/icons';
import { auditConfigSecurity } from '../services/api';

const { Title } = Typography;

const ConfigSecurity: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    auditConfigSecurity(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const findings = (data?.findings as Array<Record<string, unknown>>) || [];
  const overall = String(data?.overallRisk || 'clean');
  const criticalCount = (data?.criticalCount as number) || 0;

  return (
    <div>
      <Title level={3}>Config Security Audit</Title>
      {criticalCount > 0 && (
        <Alert type="error" message="Critical config issues found"
          description={`${criticalCount} critical finding(s) require immediate attention`} showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Findings" value={findings.length} prefix={<SettingOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Critical" value={criticalCount} prefix={<WarningOutlined />} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card>
          <div style={{ textAlign: 'center', fontWeight: 700, fontSize: 20,
            color: overall === 'critical' ? '#f5222d' : overall === 'high' ? '#fa8c16' : '#52c41a' }}>
            {overall.toUpperCase()}
          </div>
          <div style={{ textAlign: 'center', color: '#666' }}>Overall Risk</div>
        </Card></Col>
      </Row>
      <Card title="Security Findings">
        <Table dataSource={findings} columns={[
          { title: 'Check', dataIndex: 'checkId', key: 'check',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Setting', dataIndex: 'setting', key: 'setting', ellipsis: true },
          { title: 'Severity', dataIndex: 'severity', key: 'sev',
            render: (v: string) => <Tag color={v === 'critical' ? 'red' : v === 'high' ? 'orange' : v === 'medium' ? 'gold' : 'blue'}>{v}</Tag> },
          { title: 'Recommendation', dataIndex: 'recommendation', key: 'rec', ellipsis: true, width: '40%' },
        ]} rowKey="checkId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default ConfigSecurity;
