import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { FileSearchOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { analyzeStringIntelligence, findMethodPatterns } from '../services/api';
import type { GraphNode } from '../types';

const { Title, Text } = Typography;

interface ClassifiedString {
  nodeId: string;
  value: string;
  category: string;
  risk: string;
}

const ResourceRefsView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [resources, setResources] = useState<ClassifiedString[]>([]);
  const [fileMethods, setFileMethods] = useState<GraphNode[]>([]);
  const [totalClassified, setTotalClassified] = useState(0);
  const [summary, setSummary] = useState('');
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [intel, files] = await Promise.all([
        analyzeStringIntelligence(projectId).catch(() => null as unknown as Record<string, unknown>),
        findMethodPatterns('file_io', projectId, 200).catch(() => [] as GraphNode[]),
      ]);
      const strings = ((intel?.strings as ClassifiedString[]) ?? []).filter((s) =>
        /path|file|res|asset|drawable|layout|config|url/i.test(`${s.category} ${s.value}`),
      );
      setResources(strings);
      setTotalClassified(Number(intel?.totalClassified ?? 0));
      setSummary(String(intel?.summary ?? ''));
      setFileMethods(files);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <FileSearchOutlined style={{ marginRight: 8 }} />Resource References
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Files, assets and resource paths — resource-like strings plus file I/O call sites that touch them.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Resource Strings" value={resources.length} valueStyle={{ color: '#0891b2' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="File I/O Methods" value={fileMethods.length} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Strings Classified" value={totalClassified} />
          </Card>
        </Col>
      </Row>

      {summary ? <Alert message={summary} type="info" showIcon style={{ marginBottom: 16 }} /> : <Empty description="No resource data" />}

      <Row gutter={16}>
        <Col span={12}>
          <Card size="small" title={`Resource strings (${resources.length})`} extra={<Button size="small" onClick={load}>Refresh</Button>}>
            {resources.length ? (
              <Table
                dataSource={resources} rowKey="nodeId" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  { title: 'Value', dataIndex: 'value', key: 'value', ellipsis: true },
                  { title: 'Category', dataIndex: 'category', key: 'category', render: (v: string) => <Tag color="cyan">{v}</Tag> },
                  {
                    title: 'Risk', dataIndex: 'risk', key: 'risk',
                    render: (v: string) => <Tag color={v === 'high' ? 'red' : v === 'medium' ? 'orange' : 'green'}>{v}</Tag>,
                  },
                ]}
              />
            ) : <Empty description="No resource-like strings found" />}
          </Card>
        </Col>
        <Col span={12}>
          <Card size="small" title={`File I/O call sites (${fileMethods.length})`}>
            {fileMethods.length ? (
              <Table
                dataSource={fileMethods} rowKey="id" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  {
                    title: 'Method', dataIndex: 'name', key: 'name', ellipsis: true,
                    render: (v: string) => <Text strong style={{ fontSize: 12 }}>{String(v)}</Text>,
                  },
                  {
                    title: '', key: 'actions', width: 130,
                    render: (_: unknown, r: GraphNode) => (
                      <Space size={4}>
                        <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(r.id)}`)}>Chain</Button>
                        <Button type="link" size="small" onClick={() => navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(r.id)}`)}>Graph</Button>
                      </Space>
                    ),
                  },
                ]}
              />
            ) : <Empty description="No file I/O methods found" />}
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default ResourceRefsView;
