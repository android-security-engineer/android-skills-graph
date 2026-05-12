import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { CopyOutlined } from '@ant-design/icons';
import { detectCodeSimilarity } from '../services/api';

const { Title } = Typography;

const CodeSimilarity: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    detectCodeSimilarity(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const pairs = (data?.pairs as Array<Record<string, unknown>>) || [];
  const highSim = (data?.highSimilarityPairs as number) || 0;

  return (
    <div>
      <Title level={3}>Code Similarity</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Similar Pairs" value={pairs.length} prefix={<CopyOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="High Similarity" value={highSim} valueStyle={{ color: highSim > 0 ? '#fa8c16' : '#52c41a' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Methods Analyzed" value={(data?.totalMethodsAnalyzed as number) || 0} /></Card></Col>
      </Row>
      <Card title="Similar Code Pairs">
        <Table dataSource={pairs} columns={[
          { title: 'Method A', dataIndex: 'methodA', key: 'a', ellipsis: true },
          { title: 'Method B', dataIndex: 'methodB', key: 'b', ellipsis: true },
          { title: 'Similarity', dataIndex: 'similarity', key: 'sim',
            render: (v: string) => {
              const num = parseFloat(v);
              return <Tag color={num >= 0.8 ? 'red' : num >= 0.6 ? 'orange' : 'gold'}>{v}</Tag>;
            }},
          { title: 'Common Targets', dataIndex: 'commonTargetCount', key: 'ct' },
        ]} rowKey={(r) => String(r.methodAId) + String(r.methodBId)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default CodeSimilarity;
