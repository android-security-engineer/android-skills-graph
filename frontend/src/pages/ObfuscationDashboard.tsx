import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Progress } from 'antd';
import { EyeInvisibleOutlined } from '@ant-design/icons';
import { analyzeObfuscation } from '../services/api';

const { Title } = Typography;

const ObfuscationDashboard: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!projectId) return;
    setLoading(true);
    analyzeObfuscation(projectId)
      .then(setData)
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const techniques = (data?.techniques as Array<Record<string, unknown>>) || [];
  const inferred = (data?.inferredNames as Array<Record<string, unknown>>) || [];
  const obfuscationRatio = (data?.obfuscationRatio as number) || 0;
  const totalNodes = (data?.totalNodes as number) || 0;
  const obfuscatedNodes = (data?.obfuscatedNodes as number) || 0;

  return (
    <div>
      <Title level={3}>Obfuscation Dashboard</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Total Nodes" value={totalNodes} /></Card></Col>
        <Col span={8}><Card><Statistic title="Obfuscated" value={obfuscatedNodes} prefix={<EyeInvisibleOutlined />} valueStyle={{ color: '#722ed1' }} /></Card></Col>
        <Col span={8}>
          <Card>
            <div style={{ textAlign: 'center' }}>
              <div style={{ marginBottom: 8 }}>Obfuscation Ratio</div>
              <Progress type="circle" percent={Math.round(obfuscationRatio * 100)} size={80}
                strokeColor={obfuscationRatio > 0.5 ? '#722ed1' : '#52c41a'} />
            </div>
          </Card>
        </Col>
      </Row>
      {techniques.length > 0 && (
        <Card title="Detected Techniques" style={{ marginBottom: 16 }}>
          <Table dataSource={techniques} columns={[
            { title: 'Technique', dataIndex: 'name', key: 'name',
              render: (v: string) => <Tag color="purple">{v}</Tag> },
            { title: 'Description', dataIndex: 'description', key: 'desc' },
          ]} rowKey="name" pagination={false} size="small" />
        </Card>
      )}
      <Card title="Inferred Names">
        <Table dataSource={inferred} columns={[
          { title: 'Original', dataIndex: 'originalName', key: 'orig', ellipsis: true },
          { title: 'Inferred', dataIndex: 'inferredName', key: 'inf',
            render: (v: string) => <Tag color="green">{v}</Tag> },
          { title: 'Confidence', dataIndex: 'confidence', key: 'conf',
            render: (v: string) => <Tag color={v === 'high' ? 'green' : v === 'medium' ? 'gold' : 'default'}>{v}</Tag> },
        ]} rowKey="originalName" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default ObfuscationDashboard;
