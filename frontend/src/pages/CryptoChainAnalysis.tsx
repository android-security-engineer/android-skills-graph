import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Alert, Row, Col, Statistic, Typography, Spin } from 'antd';
import { LockOutlined, WarningOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import { analyzeCryptoChains } from '../services/api';

const { Title } = Typography;

const CryptoChainAnalysis: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeCryptoChains(projectId)
      .then(setData)
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [projectId]);

  const chains = (data?.chains as Array<Record<string, unknown>>) || [];
  const hasWeaknesses = chains.some(c => ((c.weaknesses as string[]) || []).length > 0);

  const columns = [
    { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
    { title: 'Algorithm', dataIndex: 'algorithm', key: 'algo',
      render: (v: string) => <Tag color={v.includes('weak') ? 'red' : 'blue'}>{v}</Tag> },
    { title: 'Key Source', dataIndex: 'keySource', key: 'key' },
    { title: 'Weaknesses', dataIndex: 'weaknesses', key: 'weak',
      render: (v: string[]) => v?.length ? v.map((w, i) => <Tag key={i} color="red">{w}</Tag>) : <Tag color="green">None</Tag> },
    { title: 'Severity', dataIndex: 'severity', key: 'sev',
      render: (v: string) => <Tag color={v === 'high' ? 'red' : v === 'medium' ? 'orange' : 'green'}>{v}</Tag> },
  ];

  return (
    <div>
      <Title level={3}>Crypto Chain Analysis</Title>
      {hasWeaknesses && (
        <Alert type="warning" message="Weak crypto detected"
          description="Some crypto operations use weak algorithms or configurations" showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Total Chains" value={chains.length} prefix={<LockOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Weak" value={(data?.weakChains as number) || 0} prefix={<WarningOutlined />} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Strong" value={(data?.strongChains as number) || 0} prefix={<SafetyCertificateOutlined />} valueStyle={{ color: '#3f8600' }} /></Card></Col>
      </Row>
      <Card title="Crypto Operation Chains">
        {loading ? <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div> :
        <Table dataSource={chains} columns={columns} rowKey="nodeId" pagination={{ pageSize: 10 }} size="small" />}
      </Card>
    </div>
  );
};

export default CryptoChainAnalysis;
