import React, { useState, useEffect } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty } from 'antd';
import { ShieldOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { analyzeAntiRE } from '../services/api';

const { Title } = Typography;

const AntiREView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    analyzeAntiRE(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const defenses = (data?.defenses as Array<Record<string, string>>) ?? [];

  return (
    <div>
      <Title level={3}><ShieldOutlined /> Anti-RE Defenses</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Total Defenses" value={Number(data?.totalDefenses ?? 0)} /></Card></Col>
        <Col span={8}><Card><Statistic title="Anti-Debug" value={data?.hasAntiDebug ? 'Yes' : 'No'} /></Card></Col>
        <Col span={8}><Card><Statistic title="Anti-Emulator" value={data?.hasAntiEmulator ? 'Yes' : 'No'} /></Card></Col>
      </Row>
      <Card title="Defenses">
        {defenses.length ? (
          <Table dataSource={defenses} rowKey="nodeId" pagination={{ pageSize: 10 }} columns={[
            { title: 'Name', dataIndex: 'name', key: 'name' },
            { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag>{v}</Tag> },
          ]} />
        ) : <Empty />}
      </Card>
    </div>
  );
};

export default AntiREView;
