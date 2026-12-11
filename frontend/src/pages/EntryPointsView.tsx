import React, { useState, useEffect } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty } from 'antd';
import { RocketOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getEntryPoints } from '../services/api';
import type { EntryPointResult } from '../types';

const { Title } = Typography;

const EntryPointsView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<EntryPointResult | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    getEntryPoints(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3}><RocketOutlined /> Entry Points</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Total Entry Points" value={data?.totalEntryPoints ?? 0} /></Card></Col>
        <Col span={16}><Card title="By Type">{data?.countByType ? Object.entries(data.countByType).map(([k, v]) => <Tag key={k} color="blue">{k}: {v}</Tag>) : <Empty />}</Card></Col>
      </Row>
      <Card title="Entry Point Details">
        {data?.entryPoints?.length ? (
          <Table dataSource={data.entryPoints} rowKey="nodeId" pagination={{ pageSize: 10 }} columns={[
            { title: 'Name', dataIndex: 'name', key: 'name' },
            { title: 'Type', dataIndex: 'nodeType', key: 'nodeType', render: (v: string) => <Tag>{v}</Tag> },
          ]} />
        ) : <Empty description="No entry points found" />}
      </Card>
    </div>
  );
};

export default EntryPointsView;
