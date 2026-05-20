import React, { useState, useEffect } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty } from 'antd';
import { ClockCircleOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { analyzeBackgroundTasks } from '../services/api';

const { Title } = Typography;

const BackgroundView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    analyzeBackgroundTasks(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const tasks = (data?.tasks as Array<Record<string, string>>) ?? [];

  return (
    <div>
      <Title level={3}><ClockCircleOutlined /> Background Tasks</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Total Tasks" value={Number(data?.totalTasks ?? 0)} /></Card></Col>
      </Row>
      <Card title="Tasks">
        {tasks.length ? (
          <Table dataSource={tasks} rowKey="nodeId" pagination={{ pageSize: 10 }} columns={[
            { title: 'Name', dataIndex: 'name', key: 'name' },
            { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag>{v}</Tag> },
          ]} />
        ) : <Empty />}
      </Card>
    </div>
  );
};

export default BackgroundView;
