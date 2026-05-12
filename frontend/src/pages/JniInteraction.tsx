import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { ApiOutlined } from '@ant-design/icons';
import { analyzeJniInteraction } from '../services/api';

const { Title } = Typography;

const JniInteraction: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeJniInteraction(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const nativeMethods = (data?.nativeMethods as Array<Record<string, unknown>>) || [];
  const bridges = (data?.jniBridges as Array<Record<string, unknown>>) || [];
  const dynamicRegs = (data?.dynamicRegistrations as Array<Record<string, unknown>>) || [];
  const callbacks = (data?.callbacks as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>JNI Interaction</Title>
      {dynamicRegs.length > 0 && (
        <Alert type="error" message="Dynamic JNI registration detected"
          description="Method bindings are determined at runtime — harder to analyze statically"
          showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}><Card><Statistic title="Native Methods" value={nativeMethods.length} prefix={<ApiOutlined />} /></Card></Col>
        <Col span={6}><Card><Statistic title="JNI Bridges" value={bridges.length} /></Card></Col>
        <Col span={6}><Card><Statistic title="Dynamic Regs" value={dynamicRegs.length} valueStyle={{ color: dynamicRegs.length > 0 ? '#f5222d' : '#52c41a' }} /></Card></Col>
        <Col span={6}><Card><Statistic title="Callbacks" value={callbacks.length} /></Card></Col>
      </Row>
      <Card title="Native Methods" style={{ marginBottom: 16 }}>
        <Table dataSource={nativeMethods} columns={[
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Declared', dataIndex: 'isDeclaredNative', key: 'decl',
            render: (v: boolean) => v ? <Tag color="green">Yes</Tag> : <Tag>No</Tag>, width: 90 },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
      <Card title="JNI Bridges">
        <Table dataSource={bridges} columns={[
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
          { title: 'Type', dataIndex: 'bridgeType', key: 'type',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Risk', dataIndex: 'risk', key: 'risk',
            render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag>, width: 80 },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default JniInteraction;
