import React, { useState, useEffect } from 'react';
import { Typography, Card, Tag, Spin, Statistic, Row, Col, Empty } from 'antd';
import { AppstoreOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { detectFrameworkPatterns } from '../services/api';
import type { PatternDetectionResult } from '../types';

const { Title } = Typography;

const FrameworksView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<PatternDetectionResult | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    detectFrameworkPatterns(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3}><AppstoreOutlined /> Framework Detection</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Frameworks Detected" value={data?.totalFrameworks ?? 0} /></Card></Col>
        <Col span={16}><Card title="Categories">{data?.categories?.length ? data.categories.map(c => <Tag key={c} color="geekblue">{c}</Tag>) : <Empty />}</Card></Col>
      </Row>
    </div>
  );
};

export default FrameworksView;
