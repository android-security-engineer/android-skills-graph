import React, { useState, useEffect } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty } from 'antd';
import { ApiOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { analyzeJniInteraction } from '../services/api';

const { Title } = Typography;

const JniView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    analyzeJniInteraction(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const nativeMethods = (data?.nativeMethods as Array<Record<string, string>>) ?? [];

  return (
    <div>
      <Title level={3}><ApiOutlined /> JNI Interaction</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Native Methods" value={Number(data?.nativeMethodCount ?? 0)} /></Card></Col>
        <Col span={8}><Card><Statistic title="Dynamic Registration" value={Number(data?.dynamicRegistrationCount ?? 0)} /></Card></Col>
      </Row>
      <Card title="Native Methods">
        {nativeMethods.length ? (
          <Table dataSource={nativeMethods} rowKey="nodeId" pagination={{ pageSize: 10 }} columns={[
            { title: 'Name', dataIndex: 'name', key: 'name' },
            { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag>{v}</Tag> },
          ]} />
        ) : <Empty />}
      </Card>
    </div>
  );
};

export default JniView;
