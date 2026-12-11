import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Select, Space } from 'antd';
import { BranchesOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getSecurityAssessment, getEntryPoints, getReachability, findPath } from '../services/api';
import type { SecurityAssessmentResult, EntryPointResult, GraphNode, GraphEdge } from '../types';

const { Title, Text } = Typography;

const TaintView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [entries, setEntries] = useState<EntryPointResult | null>(null);
  const [loading, setLoading] = useState(true);

  const [sourceId, setSourceId] = useState<string | undefined>();
  const [sinkId, setSinkId] = useState<string | undefined>();
  const [checking, setChecking] = useState(false);
  const [tainted, setTainted] = useState<boolean | null>(null);
  const [taintPath, setTaintPath] = useState<{ nodes: GraphNode[]; edges: GraphEdge[] } | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [s, e] = await Promise.all([
        getSecurityAssessment(projectId).catch(() => null),
        getEntryPoints(projectId).catch(() => null),
      ]);
      setSecurity(s);
      setEntries(e);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  const handleCheck = useCallback(async () => {
    if (!sourceId || !sinkId) return;
    setChecking(true);
    try {
      const [reach, path] = await Promise.all([
        getReachability(sourceId, sinkId, 6, projectId).catch(() => null),
        findPath(sourceId, sinkId, projectId).catch(() => null),
      ]);
      const pathCount = reach?.totalPaths ?? (path && path.nodes.length > 0 ? 1 : 0);
      setTainted(pathCount > 0);
      setTaintPath(path ? { nodes: path.nodes ?? [], edges: path.edges ?? [] } : null);
    } finally {
      setChecking(false);
    }
  }, [sourceId, sinkId, projectId]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const sinks = security?.findings ?? [];
  const sources = entries?.entryPoints ?? [];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <BranchesOutlined style={{ marginRight: 8 }} />Taint Analysis
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Source-to-sink reachability — entry points as taint sources, security findings as sinks, verified by real graph reachability.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Taint Sources" value={sources.length} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Taint Sinks" value={sinks.length} valueStyle={{ color: '#cf1322' }} />
          </Card>
        </Col>
        <Col span={8}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Total Scanned" value={security?.totalScanned ?? 0} />
          </Card>
        </Col>
      </Row>

      <Card size="small" title="Check source → sink taint" style={{ marginBottom: 16 }}>
        <Space wrap style={{ width: '100%' }}>
          <Select
            showSearch
            style={{ width: 300 }}
            placeholder="Select source (entry point)"
            optionFilterProp="label"
            value={sourceId}
            onChange={setSourceId}
            options={sources.map((s) => ({ value: s.nodeId, label: `${s.name} (${s.nodeType})` }))}
          />
          <Select
            showSearch
            style={{ width: 300 }}
            placeholder="Select sink (finding)"
            optionFilterProp="label"
            value={sinkId}
            onChange={setSinkId}
            options={sinks.map((f) => ({ value: f.nodeId, label: `${f.name} [${f.severity}]` }))}
          />
          <Button type="primary" onClick={handleCheck} loading={checking} disabled={!sourceId || !sinkId}>
            Check Taint
          </Button>
        </Space>
        {tainted !== null && (
          <div style={{ marginTop: 12 }}>
            {tainted ? (
              <Alert
                message={`Tainted — reachable path found (${taintPath?.nodes.length ?? 0} nodes)`}
                description={taintPath?.nodes.map((n) => String(n.displayName ?? n.name ?? n.id)).join(' → ')}
                type="error"
                showIcon
              />
            ) : (
              <Alert message="Clean — no reachable path within depth 6" type="success" showIcon />
            )}
          </div>
        )}
      </Card>

      <Row gutter={16}>
        <Col span={12}>
          <Card size="small" title={`Sources (${sources.length})`}>
            {sources.length ? (
              <Table
                dataSource={sources} rowKey="nodeId" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
                  { title: 'Type', dataIndex: 'nodeType', key: 'nodeType', render: (v: string) => <Tag color="blue">{v}</Tag> },
                ]}
              />
            ) : <Empty description="No entry points found" />}
          </Card>
        </Col>
        <Col span={12}>
          <Card size="small" title={`Sinks (${sinks.length})`}>
            {sinks.length ? (
              <Table
                dataSource={sinks} rowKey="nodeId" size="small" pagination={{ pageSize: 8 }}
                columns={[
                  { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
                  {
                    title: 'Severity', dataIndex: 'severity', key: 'severity',
                    render: (v: string) => <Tag color={v === 'high' ? 'red' : 'orange'}>{v}</Tag>,
                  },
                ]}
              />
            ) : <Empty description="No sinks found" />}
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default TaintView;
