import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { DeleteOutlined, CheckCircleOutlined, ExclamationCircleOutlined } from '@ant-design/icons';
import { detectDeadCode } from '../services/api';

const { Title } = Typography;

const DeadCodeReport: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!projectId) return;
    setLoading(true);
    detectDeadCode(projectId)
      .then(setData)
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const deadMethods = (data?.deadMethods as Array<Record<string, unknown>>) || [];
  const reflectionTargets = (data?.reflectionTargets as Array<Record<string, unknown>>) || [];
  const totalMethods = (data?.totalMethods as number) || 0;
  const reachableMethods = (data?.reachableMethods as number) || 0;
  const deadCount = totalMethods - reachableMethods;

  return (
    <div>
      <Title level={3}>Dead Code Report</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}><Card><Statistic title="Total Methods" value={totalMethods} /></Card></Col>
        <Col span={6}><Card><Statistic title="Reachable" value={reachableMethods} prefix={<CheckCircleOutlined />} valueStyle={{ color: '#3f8600' }} /></Card></Col>
        <Col span={6}><Card><Statistic title="Dead" value={deadCount} prefix={<DeleteOutlined />} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={6}><Card><Statistic title="Ratio" value={totalMethods ? Math.round((deadCount / totalMethods) * 100) : 0} suffix="%" prefix={<ExclamationCircleOutlined />} /></Card></Col>
      </Row>
      <Card title="Unreachable Methods" style={{ marginBottom: 16 }}>
        <Table dataSource={deadMethods} columns={[
          { title: 'Method', dataIndex: 'name', key: 'name', ellipsis: true },
          { title: 'Class', dataIndex: 'className', key: 'cls', ellipsis: true },
        ]} rowKey="id" pagination={{ pageSize: 10 }} size="small" />
      </Card>
      {reflectionTargets.length > 0 && (
        <Card title="Reflection Targets">
          <Table dataSource={reflectionTargets} columns={[
            { title: 'Caller', dataIndex: 'callerName', key: 'caller', ellipsis: true },
          ]} rowKey="callerId" pagination={{ pageSize: 10 }} size="small" />
        </Card>
      )}
    </div>
  );
};

export default DeadCodeReport;
