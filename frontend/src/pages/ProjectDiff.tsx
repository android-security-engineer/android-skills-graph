import React, { useState, useEffect } from 'react';
import { Typography, Card, Row, Col, Statistic, Select, Table, Tag, Space, Spin, Empty } from 'antd';
import { SwapOutlined, PlusOutlined, MinusOutlined, LinkOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getCrossProjectDiff, listProjects } from '../services/api';
import type { ProjectDiffResult, Project } from '../types';

const { Title, Text } = Typography;

const ProjectDiff: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [projects, setProjects] = useState<Project[]>([]);
  const [projectA, setProjectA] = useState<string | undefined>(projectId);
  const [projectB, setProjectB] = useState<string | undefined>();
  const [diff, setDiff] = useState<ProjectDiffResult | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    listProjects().then(setProjects).catch(() => {});
  }, []);

  useEffect(() => {
    if (!projectA || !projectB || projectA === projectB) {
      setDiff(null);
      return;
    }
    setLoading(true);
    getCrossProjectDiff(projectA, projectB)
      .then(setDiff)
      .catch(() => setDiff(null))
      .finally(() => setLoading(false));
  }, [projectA, projectB]);

  const projectOptions = projects.map((p) => ({
    value: p.id,
    label: p.name || p.id,
  }));

  const addedColumns = [
    { title: '#', key: 'idx', width: 50, render: (_: unknown, __: unknown, i: number) => i + 1 },
    { title: 'Added Node', dataIndex: 'node', key: 'node', ellipsis: true,
      render: (text: string) => <Text style={{ fontSize: 12 }}>{text}</Text> },
  ];

  const removedColumns = [
    { title: '#', key: 'idx', width: 50, render: (_: unknown, __: unknown, i: number) => i + 1 },
    { title: 'Removed Node', dataIndex: 'node', key: 'node', ellipsis: true,
      render: (text: string) => <Text style={{ fontSize: 12 }}>{text}</Text> },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <SwapOutlined style={{ marginRight: 8 }} />Project Diff
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Compare two projects to identify added, removed, and common code nodes
      </Text>

      <Card style={{ marginBottom: 16, borderRadius: 4, border: '1px solid #e2e8f0' }}
            styles={{ body: { padding: 16 } }}>
        <Row gutter={16} align="middle">
          <Col span={10}>
            <Text strong style={{ display: 'block', marginBottom: 4 }}>Project A (base)</Text>
            <Select style={{ width: '100%' }} placeholder="Select base project"
                    value={projectA} onChange={setProjectA} options={projectOptions}
                    showSearch optionFilterProp="label" />
          </Col>
          <Col span={4} style={{ textAlign: 'center' }}>
            <SwapOutlined style={{ fontSize: 24, color: '#64748b', marginTop: 20 }} />
          </Col>
          <Col span={10}>
            <Text strong style={{ display: 'block', marginBottom: 4 }}>Project B (target)</Text>
            <Select style={{ width: '100%' }} placeholder="Select target project"
                    value={projectB} onChange={setProjectB} options={projectOptions}
                    showSearch optionFilterProp="label" />
          </Col>
        </Row>
      </Card>

      {loading && <div style={{ textAlign: 'center', padding: 40 }}><Spin size="large" /></div>}

      {!loading && diff && (
        <>
          <Row gutter={16} style={{ marginBottom: 16 }}>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Added" value={diff.totalAdded}
                  prefix={<PlusOutlined style={{ color: '#10b981' }} />}
                  valueStyle={{ color: '#10b981' }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Removed" value={diff.totalRemoved}
                  prefix={<MinusOutlined style={{ color: '#ef4444' }} />}
                  valueStyle={{ color: '#ef4444' }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Common" value={diff.common}
                  prefix={<LinkOutlined style={{ color: '#2563eb' }} />}
                  valueStyle={{ color: '#2563eb' }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Summary" value={diff.summary}
                  valueStyle={{ fontSize: 12, color: '#64748b' }} />
              </Card>
            </Col>
          </Row>

          <Row gutter={16}>
            <Col span={12}>
              <Card title={<Space><PlusOutlined style={{ color: '#10b981' }} />Added in B</Space>}
                    size="small" style={{ borderRadius: 4 }}>
                {diff.added.length > 0 ? (
                  <Table dataSource={diff.added.map((n, i) => ({ key: i, node: n }))}
                         columns={addedColumns} size="small" pagination={{ pageSize: 10 }} />
                ) : <Empty description="No additions" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
              </Card>
            </Col>
            <Col span={12}>
              <Card title={<Space><MinusOutlined style={{ color: '#ef4444' }} />Removed in B</Space>}
                    size="small" style={{ borderRadius: 4 }}>
                {diff.removed.length > 0 ? (
                  <Table dataSource={diff.removed.map((n, i) => ({ key: i, node: n }))}
                         columns={removedColumns} size="small" pagination={{ pageSize: 10 }} />
                ) : <Empty description="No removals" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
              </Card>
            </Col>
          </Row>
        </>
      )}

      {!loading && !diff && projectA && projectB && (
        <Empty description="Select two different projects to compare" />
      )}
    </div>
  );
};

export default ProjectDiff;
