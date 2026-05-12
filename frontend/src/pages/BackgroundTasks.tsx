import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { ClockCircleOutlined } from '@ant-design/icons';
import { analyzeBackgroundTasks } from '../services/api';

const { Title } = Typography;

const BackgroundTasks: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeBackgroundTasks(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const tasks = (data?.tasks as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Background Tasks</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={12}><Card><Statistic title="Tasks Detected" value={tasks.length} prefix={<ClockCircleOutlined />} /></Card></Col>
        <Col span={12}><Card><Statistic title="Categories" value={Object.keys((data?.byCategory as Record<string, unknown>) || {}).length} /></Card></Col>
      </Row>
      <Card title="Detected Background Tasks">
        <Table dataSource={tasks} columns={[
          { title: 'Name', dataIndex: 'name', key: 'name',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Description', dataIndex: 'description', key: 'desc', ellipsis: true },
          { title: 'Confidence', dataIndex: 'confidence', key: 'conf',
            render: (v: number) => `${Math.round(v * 100)}%` },
        ]} rowKey="taskId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default BackgroundTasks;
