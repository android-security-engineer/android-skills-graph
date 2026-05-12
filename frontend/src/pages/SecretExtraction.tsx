import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { KeyOutlined } from '@ant-design/icons';
import { extractSecrets } from '../services/api';

const { Title } = Typography;

const SecretExtraction: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    extractSecrets(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const secrets = (data?.secrets as Array<Record<string, unknown>>) || [];
  const riskLevel = String(data?.riskLevel || 'clean');

  return (
    <div>
      <Title level={3}>Secret Extraction</Title>
      {riskLevel !== 'clean' && (
        <Alert type={riskLevel === 'critical' ? 'error' : 'warning'}
          message={`Secret risk: ${riskLevel.toUpperCase()}`}
          description="Potential hardcoded secrets detected" showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Secrets Found" value={secrets.length} prefix={<KeyOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Critical" value={(data?.criticalCount as number) || 0} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="High" value={(data?.highCount as number) || 0} valueStyle={{ color: '#fa8c16' }} /></Card></Col>
      </Row>
      <Card title="Extracted Secrets">
        <Table dataSource={secrets} columns={[
          { title: 'Type', dataIndex: 'type', key: 'type',
            render: (v: string) => <Tag color="purple">{v}</Tag> },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Value', dataIndex: 'matchedValue', key: 'val', ellipsis: true },
          { title: 'Confidence', dataIndex: 'confidence', key: 'conf' },
          { title: 'Severity', dataIndex: 'severity', key: 'sev',
            render: (v: string) => <Tag color={v === 'critical' ? 'red' : v === 'high' ? 'orange' : 'gold'}>{v}</Tag> },
        ]} rowKey={(r) => String(r.type) + String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default SecretExtraction;
