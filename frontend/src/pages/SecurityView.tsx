import React, { useState, useEffect } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert } from 'antd';
import { SafetyOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getSecurityAssessment } from '../services/api';
import type { SecurityAssessmentResult } from '../types';

const { Title } = Typography;

const SecurityView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<SecurityAssessmentResult | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    getSecurityAssessment(projectId).then(setData).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const riskColor = data?.riskLevel === 'high' ? 'red' : data?.riskLevel === 'medium' ? 'orange' : 'green';

  return (
    <div>
      <Title level={3}><SafetyOutlined /> Security Assessment</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}><Card><Statistic title="Risk Level" value={data?.riskLevel ?? 'N/A'} valueStyle={{ color: riskColor }} /></Card></Col>
        <Col span={6}><Card><Statistic title="High Severity" value={data?.highSeverityCount ?? 0} valueStyle={{ color: '#cf1322' }} /></Card></Col>
        <Col span={6}><Card><Statistic title="Medium Severity" value={data?.mediumSeverityCount ?? 0} valueStyle={{ color: '#fa8c16' }} /></Card></Col>
        <Col span={6}><Card><Statistic title="Total Scanned" value={data?.totalScanned ?? 0} /></Card></Col>
      </Row>
      {data?.summary && <Alert message={data.summary} type={riskColor === 'green' ? 'success' : 'warning'} style={{ marginBottom: 16 }} />}
      <Card title="Findings">
        {data?.findings?.length ? (
          <Table dataSource={data.findings} rowKey="nodeId" pagination={{ pageSize: 10 }} columns={[
            { title: 'Name', dataIndex: 'name', key: 'name' },
            { title: 'Type', dataIndex: 'type', key: 'type' },
            { title: 'Layer', dataIndex: 'layer', key: 'layer' },
            { title: 'Severity', dataIndex: 'severity', key: 'severity', render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag> },
          ]} />
        ) : <Empty description="No security findings" />}
      </Card>
    </div>
  );
};

export default SecurityView;
