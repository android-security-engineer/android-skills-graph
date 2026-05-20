import React, { useState, useEffect } from 'react';
import { Typography, Card, Spin, Empty, Alert } from 'antd';
import { LockOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getSecurityAssessment } from '../services/api';

const { Title } = Typography;

const CryptoChains: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    getSecurityAssessment(projectId).then(d => setData(d as unknown as Record<string, unknown>)).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3}><LockOutlined /> Crypto Chains</Title>
      <Card>{data ? <Alert message={String(data.summary ?? 'No crypto chain data')} type="info" /> : <Empty />}</Card>
    </div>
  );
};

export default CryptoChains;
