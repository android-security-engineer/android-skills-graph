import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { SafetyCertificateOutlined } from '@ant-design/icons';
import { analyzePermissionFlow } from '../services/api';

const { Title } = Typography;

const PermissionFlow: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzePermissionFlow(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const checks = (data?.checks as Array<Record<string, unknown>>) || [];
  const apis = (data?.protectedApis as Array<Record<string, unknown>>) || [];
  const unchecked = (data?.uncheckedPermissions as string[]) || [];

  return (
    <div>
      <Title level={3}>Permission Flow</Title>
      {unchecked.length > 0 && (
        <Alert type="warning" message="Unchecked permissions detected"
          description={`${unchecked.length} permission(s) used without checks: ${unchecked.join(', ')}`}
          showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Permission Checks" value={checks.length} prefix={<SafetyCertificateOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Protected APIs" value={apis.length} /></Card></Col>
        <Col span={8}><Card><Statistic title="Unchecked" value={unchecked.length} valueStyle={{ color: unchecked.length > 0 ? '#fa8c16' : '#52c41a' }} /></Card></Col>
      </Row>
      <Card title="Protected API Calls" style={{ marginBottom: 16 }}>
        <Table dataSource={apis} columns={[
          { title: 'Permission', dataIndex: 'requiredPermission', key: 'perm',
            render: (v: string) => <Tag color="orange">{v}</Tag> },
          { title: 'Trigger', dataIndex: 'trigger', key: 'trigger',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
      <Card title="Permission Checks">
        <Table dataSource={checks} columns={[
          { title: 'Check Type', dataIndex: 'checkType', key: 'type',
            render: (v: string) => <Tag color="green">{v}</Tag> },
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default PermissionFlow;
