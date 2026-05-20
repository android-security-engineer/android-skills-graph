import React, { useState, useEffect } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty } from 'antd';
import { KeyOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { extractSecrets } from '../services/api';

const { Title } = Typography;

const SecretsView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    extractSecrets(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const secrets = (data?.secrets as Array<Record<string, string>>) ?? [];

  return (
    <div>
      <Title level={3}><KeyOutlined /> Secrets Extraction</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Potential Secrets" value={Number(data?.totalSecrets ?? 0)} valueStyle={{ color: '#cf1322' }} /></Card></Col>
      </Row>
      <Card title="Secrets">
        {secrets.length ? (
          <Table dataSource={secrets} rowKey="nodeId" pagination={{ pageSize: 10 }} columns={[
            { title: 'Name', dataIndex: 'name', key: 'name' },
            { title: 'Type', dataIndex: 'type', key: 'type', render: (v: string) => <Tag color="red">{v}</Tag> },
          ]} />
        ) : <Empty description="No secrets found" />}
      </Card>
    </div>
  );
};

export default SecretsView;
