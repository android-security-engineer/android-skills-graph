import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { WarningOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import { analyzeAttackSurface } from '../services/api';

const { Title } = Typography;

const ComponentExport: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeAttackSurface(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const components = (data?.components as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Attack Surface</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Exported Components" value={components.length} /></Card></Col>
        <Col span={8}><Card><Statistic title="High Risk" value={(data?.highRiskCount as number) || 0} prefix={<WarningOutlined />} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Medium Risk" value={(data?.mediumRiskCount as number) || 0} prefix={<SafetyCertificateOutlined />} valueStyle={{ color: '#fa8c16' }} /></Card></Col>
      </Row>
      <Card title="Exported Components">
        <Table dataSource={components} columns={[
          { title: 'Type', dataIndex: 'componentType', key: 'type',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Name', dataIndex: 'nodeName', key: 'name', ellipsis: true },
          { title: 'Risk', dataIndex: 'riskLevel', key: 'risk',
            render: (v: string) => <Tag color={v === 'high' ? 'red' : v === 'medium' ? 'orange' : 'green'}>{v}</Tag> },
          { title: 'Attack Vectors', dataIndex: 'attackVectors', key: 'vectors',
            render: (v: string[]) => v?.map((av, i) => <Tag key={i} color="volcano">{av}</Tag>) || 'None' },
        ]} rowKey="nodeId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default ComponentExport;
