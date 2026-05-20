import React, { useState, useEffect } from 'react';
import { Typography, Card, Spin, Empty, Alert } from 'antd';
import { FileSearchOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { analyzeStringIntelligence } from '../services/api';

const { Title } = Typography;

const ResourceRefsView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    analyzeStringIntelligence(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3}><FileSearchOutlined /> Resource References</Title>
      <Card>{data ? <Alert message={String(data.summary ?? 'No resource data')} type="info" /> : <Empty />}</Card>
    </div>
  );
};

export default ResourceRefsView;
