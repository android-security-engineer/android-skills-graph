import React, { useState, useEffect, useMemo } from 'react';
import {
  Typography, Card, Table, Tag, Spin, Row, Col, Empty, List, Space, Tooltip, Alert,
} from 'antd';
import {
  FieldTimeOutlined, RightOutlined, ArrowRightOutlined, WarningOutlined,
} from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { listVersions, listVersionApis, getApiTimeline } from '../services/api';
import type { VersionsResult, VersionApisResult, ApiTimeline, VersionNode, VersionApi } from '../types';
import { strengthLabel, strengthTier } from '../utils/strength';

const { Title, Text } = Typography;

/** Parses an ApiNode's JSON-stringified `params` into a readable signature string. */
function parseParams(params?: string): string {
  if (!params || params === '[]') return '()';
  try {
    const parsed = JSON.parse(params) as Array<{ name?: string; type?: string; required?: boolean }>;
    if (!Array.isArray(parsed)) return params;
    return parsed.map((p) => `${p.type ?? ''}${p.required === false ? '?' : ''} ${p.name ?? ''}`.trim()).join(', ');
  } catch {
    return params;
  }
}

/** Renders a weight/strength tag with the tiered color scheme shared with SkillExplorer. */
function WeightTag({ weight, strength }: { weight?: number; strength?: string }) {
  const label = strengthLabel(weight, strength);
  if (!label) return null;
  const tier = strengthTier(weight);
  const color = tier === 'strong' ? 'green' : tier === 'medium' ? 'cyan' : 'default';
  return <Tag color={color} style={{ marginInlineStart: 8 }}>Δ {label}</Tag>;
}

/** True when two version snapshots of the same API have a different signature. */
function signaturesDiffer(a?: string, b?: string): boolean {
  if (a === b) return false;
  return Boolean(a && b);
}

const ApiEvolutionView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [versions, setVersions] = useState<VersionsResult | null>(null);
  const [selectedVersion, setSelectedVersion] = useState<string | null>(null);
  const [apis, setApis] = useState<VersionApisResult | null>(null);
  const [selectedStableKey, setSelectedStableKey] = useState<string | null>(null);
  const [timeline, setTimeline] = useState<ApiTimeline | null>(null);
  const [loading, setLoading] = useState(true);
  const [apisLoading, setApisLoading] = useState(false);
  const [timelineLoading, setTimelineLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    listVersions(projectId)
      .then((data) => {
        setVersions(data);
        // Auto-select the newest version so the middle pane has content immediately.
        if (data.versions?.length) setSelectedVersion((prev) => prev ?? data.versions[0].id);
      })
      .finally(() => setLoading(false));
  }, [projectId]);

  useEffect(() => {
    if (!selectedVersion) return;
    setApisLoading(true);
    setApis(null);
    setSelectedStableKey(null);
    setTimeline(null);
    listVersionApis(selectedVersion, projectId)
      .then(setApis)
      .finally(() => setApisLoading(false));
  }, [selectedVersion, projectId]);

  useEffect(() => {
    if (!selectedStableKey) return;
    setTimelineLoading(true);
    getApiTimeline(selectedStableKey, projectId)
      .then(setTimeline)
      .finally(() => setTimelineLoading(false));
  }, [selectedStableKey, projectId]);

  const versionById = useMemo(() => {
    const m = new Map<string, VersionNode>();
    versions?.versions?.forEach((v) => m.set(v.id, v));
    return m;
  }, [versions]);

  // Timeline snapshots are already ascending by numeric version (backend sorts).
  // Pair each snapshot with the EVOLVED_FROM edge that brought it into being. The edge
  // is stored newer→older so the API projects `to` = the successor it describes — key
  // the card by `to`, otherwise the change description lands on the previous version's
  // card and the oldest card never reads "first appearance".
  const timelinePairs = useMemo(() => {
    if (!timeline) return [];
    const changeByNode = new Map<string, ApiTimeline['edges'][number]>();
    timeline.edges.forEach((e) => changeByNode.set(e.to, e));
    return timeline.nodes.map((n, i) => ({
      node: n,
      change: changeByNode.get(n.id),
      prevSignature: i > 0 ? timeline.nodes[i - 1].signature : undefined,
    }));
  }, [timeline]);

  const versionColumns = [
    { title: 'Version', dataIndex: 'version', key: 'version', width: 90 },
    { title: 'Name', dataIndex: 'name', key: 'name', ellipsis: true },
    { title: 'Released', dataIndex: 'releasedAt', key: 'releasedAt', width: 110 },
  ];

  const apiColumns = [
    { title: 'API', dataIndex: 'name', key: 'name', ellipsis: true },
    { title: 'Since', dataIndex: 'apiSince', key: 'apiSince', width: 70, render: (v?: string) => (v ? <Tag color="blue">API {v}</Tag> : null) },
    {
      title: 'Status', dataIndex: 'deprecatedIn', key: 'deprecatedIn', width: 130,
      render: (v?: string) => (v ? <Tag color="orange"><WarningOutlined /> deprecated {v}</Tag> : <Tag color="green">active</Tag>),
    },
    { title: 'Signature', dataIndex: 'signature', key: 'signature', ellipsis: true },
  ];

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  return (
    <div>
      <Title level={3}><FieldTimeOutlined /> API Evolution</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16 }}>
        Pick a version to see its API surface, then pick an API to trace how its signature and parameters
        evolved across releases.
      </Text>

      <Row gutter={16}>
        {/* Left: release versions */}
        <Col span={6}>
          <Card title="Releases" size="small">
            {versions?.versions?.length ? (
              <Table
                dataSource={versions.versions}
                rowKey="id"
                size="small"
                pagination={false}
                columns={versionColumns}
                rowClassName={(record) => (record.id === selectedVersion ? 'ant-table-row-selected' : '')}
                onRow={(record) => ({ onClick: () => setSelectedVersion(record.id), style: { cursor: 'pointer' } })}
              />
            ) : <Empty description="No versions" />}
          </Card>
        </Col>

        {/* Middle: APIs defined in the selected version */}
        <Col span={9}>
          <Card title={selectedVersion ? `APIs in ${versionById.get(selectedVersion)?.name ?? selectedVersion}` : 'Version APIs'} size="small">
            {apisLoading ? <Spin /> : apis?.apis?.length ? (
              <Table
                dataSource={apis.apis}
                rowKey="id"
                size="small"
                pagination={{ pageSize: 8 }}
                columns={apiColumns}
                rowClassName={(record) => (record.stableKey === selectedStableKey ? 'ant-table-row-selected' : '')}
                onRow={(record) => ({ onClick: () => setSelectedStableKey(record.stableKey), style: { cursor: 'pointer' } })}
              />
            ) : <Empty description="No APIs in this version" />}
          </Card>
        </Col>

        {/* Right: evolution timeline of the selected API */}
        <Col span={9}>
          <Card
            title={selectedStableKey ? `Timeline: ${selectedStableKey}` : 'API Timeline'}
            size="small"
            extra={timeline ? <Tag color="purple">{timeline.totalVersions} versions</Tag> : null}
          >
            {timelineLoading ? <Spin /> : timelinePairs.length ? (
              <List
                size="small"
                dataSource={timelinePairs}
                renderItem={({ node, change, prevSignature }, i) => {
                  const differ = signaturesDiffer(prevSignature, node.signature);
                  return (
                    <List.Item style={{ display: 'block' }}>
                      <Space direction="vertical" size={0} style={{ width: '100%' }}>
                        <Space size={6}>
                          <Tag color="geekblue">API {node.version}</Tag>
                          {node.releasedAt ? <Text type="secondary" style={{ fontSize: 12 }}>{node.releasedAt}</Text> : null}
                          {node.apiSince ? <Tag>since {node.apiSince}</Tag> : null}
                          {node.deprecatedIn ? <Tag color="orange"><WarningOutlined /> deprecated {node.deprecatedIn}</Tag> : null}
                        </Space>
                        {node.signature ? (
                          <div style={{ fontFamily: 'monospace', fontSize: 12, marginTop: 2 }}>
                            {differ ? <Tag color="volcano" style={{ marginRight: 6 }}>changed</Tag> : null}
                            {node.signature}
                          </div>
                        ) : null}
                        <div style={{ fontSize: 11, color: '#64748b', marginTop: 2 }}>
                          {parseParams(node.params)}
                        </div>
                        {change ? (
                          <div style={{ fontSize: 12, marginTop: 4, color: '#334155' }}>
                            <ArrowRightOutlined style={{ marginRight: 6, color: '#99f' }} />
                            {change.description}
                            <WeightTag weight={change.weight} strength={change.strength} />
                          </div>
                        ) : i === 0 ? (
                          <div style={{ fontSize: 12, marginTop: 4, color: '#94a3b8' }}>
                            <RightOutlined style={{ marginRight: 6 }} /> first appearance
                          </div>
                        ) : null}
                      </Space>
                      {i < timelinePairs.length - 1 ? <div style={{ borderLeft: '2px solid #e2e8f0', margin: '6px 0 2px 10px', height: 14 }} /> : null}
                    </List.Item>
                  );
                }}
              />
            ) : selectedStableKey ? (
              <Empty description="No timeline data" />
            ) : (
              <Empty description="Pick an API from the middle pane to see its evolution" />
            )}
          </Card>
        </Col>
      </Row>

      {timeline && timeline.summary ? <Alert type="info" showIcon style={{ marginTop: 16 }} message={timeline.summary} /> : null}
    </div>
  );
};

export default ApiEvolutionView;
