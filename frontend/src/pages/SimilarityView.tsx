import React, { useState, useEffect } from 'react';
import { Typography, Card, Spin, Empty, Alert } from 'antd';
import { CopyOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { detectFrameworkPatterns } from '../services/api';

const { Title } = Typography;

const SimilarityView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    detectFrameworkPatterns(projectId).then(d => setData(d as unknown as Record<string, unknown>)).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3}><CopyOutlined /> Similarity Analysis</Title>
      <Card>{data ? <Alert message={String(data.summary ?? 'No similarity data')} type="info" /> : <Empty />}</Card>
    </div>
  );
};

export default SimilarityView;
