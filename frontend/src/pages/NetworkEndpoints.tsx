import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Alert, Row, Col, Statistic, Typography, Spin } from 'antd';
import { GlobalOutlined, WarningOutlined, LockOutlined } from '@ant-design/icons';
import { analyzeNetworkEndpoints } from '../services/api';

const { Title } = Typography;

const NetworkEndpoints: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeNetworkEndpoints(projectId)
      .then(setData)
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [projectId]);

  const endpoints = (data?.endpoints as Array<Record<string, unknown>>) || [];
  const frameworks = (data?.frameworks as Array<Record<string, unknown>>) || [];
  const hasInsecure = endpoints.some(e => !e.isSecure);

  const columns = [
    { title: 'URL', dataIndex: 'url', key: 'url', ellipsis: true, width: '40%' },
    { title: 'Protocol', dataIndex: 'protocol', key: 'proto',
      render: (v: string) => <Tag color={v === 'https' ? 'green' : 'red'}>{v.toUpperCase()}</Tag> },
    { title: 'Secure', dataIndex: 'isSecure', key: 'secure',
      render: (v: boolean) => v ? <Tag color="green">Yes</Tag> : <Tag color="red">No</Tag> },
    { title: 'Sensitive', dataIndex: 'isSensitive', key: 'sensitive',
      render: (v: boolean) => v ? <Tag color="orange">Yes</Tag> : <Tag color="default">No</Tag> },
    { title: 'Risk', dataIndex: 'riskLevel', key: 'risk',
      render: (v: string) => <Tag color={v === 'critical' ? 'red' : v === 'high' ? 'orange' : v === 'medium' ? 'gold' : 'green'}>{v}</Tag> },
  ];

  return (
    <div>
      <Title level={3}>Network Endpoints</Title>
      {hasInsecure && (
        <Alert type="error" message="Insecure HTTP endpoints detected"
          description="Some network communication uses unencrypted HTTP" showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Total Endpoints" value={endpoints.length} prefix={<GlobalOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Insecure (HTTP)" value={(data?.httpCount as number) || 0} prefix={<WarningOutlined />} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={8}><Card><Statistic title="Secure (HTTPS)" value={(data?.httpsCount as number) || 0} prefix={<LockOutlined />} valueStyle={{ color: '#3f8600' }} /></Card></Col>
      </Row>
      <Card title="Discovered Endpoints" style={{ marginBottom: 16 }}>
        {loading ? <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div> :
        <Table dataSource={endpoints} columns={columns} rowKey="url" pagination={{ pageSize: 10 }} size="small" />}
      </Card>
      {frameworks.length > 0 && (
        <Card title="Network Frameworks">
          <Table dataSource={frameworks} columns={[
            { title: 'Node', dataIndex: 'nodeName', key: 'name', ellipsis: true },
            { title: 'Framework', dataIndex: 'framework', key: 'fw',
              render: (v: string) => <Tag color="blue">{v}</Tag> },
          ]} rowKey="nodeId" pagination={false} size="small" />
        </Card>
      )}
    </div>
  );
};

export default NetworkEndpoints;
