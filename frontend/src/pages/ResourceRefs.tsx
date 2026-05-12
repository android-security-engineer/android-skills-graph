import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { FileSearchOutlined } from '@ant-design/icons';
import { analyzeResourceRefs } from '../services/api';

const { Title } = Typography;

const ResourceRefs: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeResourceRefs(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const resources = (data?.resources as Array<Record<string, unknown>>) || [];
  const suspicious = (data?.suspiciousResources as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Resource References</Title>
      {suspicious.length > 0 && (
        <Alert type="warning" message="Suspicious resources detected"
          description={`${suspicious.length} resource(s) may indicate hidden features, debug menus, or backdoors`}
          showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Resources" value={resources.length} prefix={<FileSearchOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Suspicious" value={suspicious.length} valueStyle={{ color: suspicious.length > 0 ? '#fa8c16' : '#52c41a' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Total Refs" value={resources.reduce((sum: number, r: Record<string, unknown>) => sum + Number(r.refCount || 0), 0)} /></Card></Col>
      </Row>
      <Card title="Resource References">
        <Table dataSource={resources} columns={[
          { title: 'Resource', dataIndex: 'resourceKey', key: 'key',
            render: (v: string, r: Record<string, unknown>) =>
              <Tag color={r.isSuspicious ? 'red' : 'blue'}>{v}</Tag> },
          { title: 'Refs', dataIndex: 'refCount', key: 'count', width: 80 },
          { title: 'Suspicious', dataIndex: 'isSuspicious', key: 'sus',
            render: (v: boolean) => v ? <Tag color="red">Yes</Tag> : <Tag>No</Tag>, width: 100 },
        ]} rowKey="resourceKey" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default ResourceRefs;
