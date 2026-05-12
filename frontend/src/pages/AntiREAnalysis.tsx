import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Progress } from 'antd';
import { SecurityScanOutlined } from '@ant-design/icons';
import { analyzeAntiRE } from '../services/api';

const { Title } = Typography;

const DIFFICULTY_COLORS: Record<string, string> = {
  easy: '#52c41a', moderate: '#faad14', hard: '#fa8c16', very_hard: '#f5222d',
};

const AntiREAnalysis: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeAntiRE(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const defenses = (data?.defenses as Array<Record<string, unknown>>) || [];
  const difficulty = String(data?.reDifficulty || 'easy');

  return (
    <div>
      <Title level={3}>Anti-RE Analysis</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card>
            <Statistic title="Defenses Detected" value={defenses.length} prefix={<SecurityScanOutlined />} />
          </Card>
        </Col>
        <Col span={16}>
          <Card>
            <div style={{ textAlign: 'center' }}>
              <div style={{ marginBottom: 8, fontWeight: 600 }}>RE Difficulty</div>
              <Progress type="circle" percent={difficulty === 'easy' ? 25 : difficulty === 'moderate' ? 50 : difficulty === 'hard' ? 75 : 100}
                size={80} strokeColor={DIFFICULTY_COLORS[difficulty] || '#52c41a'} />
              <div style={{ marginTop: 8, color: DIFFICULTY_COLORS[difficulty], fontWeight: 600 }}>{difficulty.toUpperCase()}</div>
            </div>
          </Card>
        </Col>
      </Row>
      <Card title="Detected Defenses">
        <Table dataSource={defenses} columns={[
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag color="purple">{v}</Tag> },
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
          { title: 'Bypass Hint', dataIndex: 'bypassHint', key: 'bypass', ellipsis: true, width: '40%' },
        ]} rowKey="nodeId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default AntiREAnalysis;
