import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { GlobalOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { findMethodPatterns, analyzeStringIntelligence } from '../services/api';
import type { GraphNode } from '../types';

const { Title, Text } = Typography;

interface ClassifiedString {
  nodeId: string;
  value: string;
  category: string;
  risk: string;
}

const NetworkView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [methods, setMethods] = useState<GraphNode[]>([]);
  const [urlStrings, setUrlStrings] = useState<ClassifiedString[]>([]);
  const [totalClassified, setTotalClassified] = useState(0);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [m, intel] = await Promise.all([
        findMethodPatterns('network', projectId, 200).catch(() => [] as GraphNode[]),
        analyzeStringIntelligence(projectId).catch(() => null as unknown as Record<string, unknown>),
      ]);
      setMethods(m);
      const strings = ((intel?.strings as ClassifiedString[]) ?? []).filter((s) =>
        /url|http|host|endpoint|socket/i.test(`${s.category} ${s.value}`),
      );
      setUrlStrings(strings);
      setTotalClassified(Number(intel?.totalClassified ?? 0));
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <GlobalOutlined style={{ marginRight: 8 }} />Network Analysis
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        HTTP connections, URL handling, network requests — network call sites plus URL-like strings from string intelligence.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Network Methods" value={methods.length} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="URL-like Strings" value={urlStrings.length} valueStyle={{ color: '#0891b2' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Strings Classified" value={totalClassified} />
          </Card>
        </Col>
      </Row>

      <Card
        size="small"
        title={`Network call sites (${methods.length})`}
        extra={<Button size="small" onClick={load}>Refresh</Button>}
        style={{ marginBottom: 16 }}
      >
        {methods.length ? (
          <Table
            dataSource={methods}
            rowKey="id"
            size="small"
            pagination={{ pageSize: 10 }}
            columns={[
              {
                title: 'Method', dataIndex: 'name', key: 'name', ellipsis: true,
                render: (v: string) => <Text strong style={{ fontSize: 12 }}>{String(v)}</Text>,
              },
              {
                title: 'Class', dataIndex: 'classDescriptor', key: 'classDescriptor', ellipsis: true,
                render: (v: string) => (
                  <Text code style={{ fontSize: 11 }}>
                    {v ? String(v).replace(/\//g, '.').replace(/^L|;$/g, '') : 'N/A'}
                  </Text>
                ),
              },
              {
                title: '', key: 'actions', width: 130,
                render: (_: unknown, r: GraphNode) => (
                  <Space size={4}>
                    <Button
                      type="link" size="small"
                      onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(r.id)}`)}
                    >
                      Chain
                    </Button>
                    <Button
                      type="link" size="small"
                      onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(r.id)}`)}
                    >
                      Graph
                    </Button>
                  </Space>
                ),
              },
            ]}
          />
        ) : <Empty description="No network call sites found" />}
      </Card>

      <Card size="small" title={`URL-like strings (${urlStrings.length})`}>
        {urlStrings.length ? (
          <Table
            dataSource={urlStrings}
            rowKey="nodeId"
            size="small"
            pagination={{ pageSize: 10 }}
            columns={[
              { title: 'Value', dataIndex: 'value', key: 'value', ellipsis: true },
              { title: 'Category', dataIndex: 'category', key: 'category', render: (v: string) => <Tag color="cyan">{v}</Tag> },
              {
                title: 'Risk', dataIndex: 'risk', key: 'risk',
                render: (v: string) => (
                  <Tag color={v === 'high' ? 'red' : v === 'medium' ? 'orange' : 'green'}>{v}</Tag>
                ),
              },
            ]}
          />
        ) : (
          <Alert
            message="No URL-like strings classified"
            description="String intelligence classifies Parameter nodes — import data with Parameter nodes to populate this table."
            type="info"
            showIcon
          />
        )}
      </Card>
    </div>
  );
};

export default NetworkView;
