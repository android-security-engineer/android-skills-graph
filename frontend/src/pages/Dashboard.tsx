import React, { useEffect, useState } from 'react';
import { Card, Col, Row, Statistic, Typography, Tag, Alert, Button, Space, Spin, Empty } from 'antd';
import {
  ApartmentOutlined,
  NodeIndexOutlined,
  CloudUploadOutlined,
  DownloadOutlined,
  SafetyOutlined,
  RocketOutlined,
  AppstoreOutlined,
  WarningOutlined,
  SearchOutlined,
  BugOutlined,
  KeyOutlined,
  ShieldOutlined,
  ClockCircleOutlined,
  ApiOutlined,
} from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { getGraphStats, exportGraph, getSecurityAssessment, getEntryPoints, detectFrameworkPatterns, scanMalware, extractSecrets, analyzeAntiRE, analyzeBackgroundTasks, analyzeJniInteraction } from '../services/api';
import type { GraphStats, SecurityAssessmentResult, EntryPointResult, PatternDetectionResult } from '../types';

const { Title, Text } = Typography;

const cardStyle: React.CSSProperties = {
  borderRadius: 8,
  border: '1px solid #e2e8f0',
};

const riskColors: Record<string, string> = {
  critical: '#dc2626', high: '#ef4444', medium: '#f59e0b', low: '#3b82f6', clean: '#10b981', unknown: '#6b7280',
};

const Dashboard: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [entryPoints, setEntryPoints] = useState<EntryPointResult | null>(null);
  const [frameworks, setFrameworks] = useState<PatternDetectionResult | null>(null);
  const [analysisSummary, setAnalysisSummary] = useState<Record<string, Record<string, unknown>>>({});
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [dbConnected, setDbConnected] = useState(true);
  const navigate = useNavigate();
  const base = `/projects/${projectId}`;

  useEffect(() => {
    if (!projectId) { setLoading(false); return; }
    setLoadError(false);
    Promise.allSettled([
      getGraphStats(projectId).then((data) => { setStats(data); setDbConnected(data.neo4jConnected !== false); }).catch(() => setLoadError(true)),
      getSecurityAssessment(projectId).then(setSecurity).catch(() => {}),
      getEntryPoints(projectId).then(setEntryPoints).catch(() => {}),
      detectFrameworkPatterns(projectId).then(setFrameworks).catch(() => {}),
    ]).finally(() => setLoading(false));

    // Load analysis summary in background (non-blocking)
    Promise.allSettled([
      scanMalware(projectId).catch(() => ({})),
      extractSecrets(projectId).catch(() => ({})),
      analyzeAntiRE(projectId).catch(() => ({})),
      analyzeBackgroundTasks(projectId).catch(() => ({})),
      analyzeJniInteraction(projectId).catch(() => ({})),
    ]).then((results) => {
      const keys = ['malware', 'secrets', 'antiRE', 'background', 'jni'] as const;
      const summary: Record<string, Record<string, unknown>> = {};
      results.forEach((r, i) => {
        if (r.status === 'fulfilled' && r.value) summary[keys[i]] = r.value as Record<string, unknown>;
      });
      setAnalysisSummary(summary);
    });
  }, [projectId]);

  const riskLevel = security?.riskLevel ?? 'unknown';

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>Dashboard</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Project overview with key metrics and quick access to analysis tools
      </Text>

      {loading && (
        <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
      )}

      {!loading && loadError && !stats && (
        <Empty description="Unable to connect to analysis backend">
          <Button type="primary" onClick={() => window.location.reload()}>Retry</Button>
        </Empty>
      )}

      {!loading && !loadError && (
      <>
      {!dbConnected && (
        <Alert type="warning" message="Neo4j database is not connected"
          description="Start Neo4j with `docker compose up -d` to enable graph features."
          showIcon style={{ marginBottom: 20, borderRadius: 4 }} />
      )}

      {security && riskLevel !== 'clean' && riskLevel !== 'unknown' && (
        <Alert
          type={riskLevel === 'critical' || riskLevel === 'high' ? 'error' : 'warning'}
          message={`Security Risk: ${riskLevel.toUpperCase()}`}
          description={`${security.totalFindings} issues found (${security.highSeverityCount} high, ${security.mediumSeverityCount} medium). Click to view details.`}
          showIcon icon={riskLevel === 'critical' || riskLevel === 'high' ? <WarningOutlined /> : <SafetyOutlined />}
          style={{ marginBottom: 16, cursor: 'pointer', borderRadius: 4 }}
          onClick={() => navigate(`${base}/security`)}
        />
      )}

      <Row gutter={16}>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/graph`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic title="Total Nodes" value={stats?.totalNodes ?? 0}
              prefix={<NodeIndexOutlined style={{ color: '#2563eb' }} />}
              loading={loading} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/graph`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic title="Total Edges" value={stats?.totalEdges ?? 0}
              prefix={<ApartmentOutlined style={{ color: '#0891b2' }} />}
              loading={loading} valueStyle={{ color: '#0891b2' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/security`)} style={{
            ...cardStyle,
            border: security && riskLevel !== 'clean' && riskLevel !== 'unknown' ? `2px solid ${riskColors[riskLevel]}` : cardStyle.border,
          }} styles={{ body: { padding: 20 } }}>
            <Statistic title="Security Risk" value={riskLevel.toUpperCase()}
              prefix={<SafetyOutlined style={{ color: riskColors[riskLevel] }} />}
              loading={loading} valueStyle={{ color: riskColors[riskLevel], fontSize: 20, fontWeight: 700 }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/upload`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic title="Upload" value="APK"
              prefix={<CloudUploadOutlined style={{ color: '#d97706' }} />}
              valueStyle={{ fontSize: 24, color: '#d97706' }} />
          </Card>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginTop: 16 }}>
        <Col span={8}>
          <Card hoverable onClick={() => navigate(`${base}/entrypoints`)} style={cardStyle} styles={{ body: { padding: 16 } }}
            title={<Space><RocketOutlined /><Text style={{ fontSize: 14 }}>Entry Points</Text></Space>}
            size="small">
            {entryPoints ? (
              <Space direction="vertical" size={4}>
                <Text strong style={{ fontSize: 24 }}>{entryPoints.totalEntryPoints}</Text>
                <Space size={4}>
                  {Object.entries(entryPoints.countByType).map(([t, c]) => (
                    <Tag key={t} style={{ fontSize: 10 }}>{c} {t.replace('Node', '')}s</Tag>
                  ))}
                </Space>
              </Space>
            ) : <Spin size="small" />}
          </Card>
        </Col>
        <Col span={8}>
          <Card hoverable onClick={() => navigate(`${base}/frameworks`)} style={cardStyle} styles={{ body: { padding: 16 } }}
            title={<Space><AppstoreOutlined /><Text style={{ fontSize: 14 }}>Frameworks</Text></Space>}
            size="small">
            {frameworks ? (
              <Space direction="vertical" size={4}>
                <Text strong style={{ fontSize: 24 }}>{frameworks.totalFrameworks}</Text>
                <Space size={4} wrap>
                  {frameworks.categories.slice(0, 4).map((c) => (
                    <Tag key={c} style={{ fontSize: 10 }}>{c}</Tag>
                  ))}
                </Space>
              </Space>
            ) : <Spin size="small" />}
          </Card>
        </Col>
        <Col span={8}>
          <Card hoverable onClick={() => navigate(`${base}/security`)} style={cardStyle} styles={{ body: { padding: 16 } }}
            title={<Space><SafetyOutlined /><Text style={{ fontSize: 14 }}>Security Findings</Text></Space>}
            size="small">
            {security ? (
              <Space direction="vertical" size={4}>
                <Space>
                  <Text strong style={{ fontSize: 24, color: riskColors[riskLevel] }}>{security.totalFindings}</Text>
                  <Text type="secondary">issues</Text>
                </Space>
                <Space size={4}>
                  <Tag color="red" style={{ fontSize: 10 }}>{security.highSeverityCount} high</Tag>
                  <Tag color="orange" style={{ fontSize: 10 }}>{security.mediumSeverityCount} medium</Tag>
                </Space>
              </Space>
            ) : <Spin size="small" />}
          </Card>
        </Col>
      </Row>

      {Object.keys(analysisSummary).length > 0 && (
        <>
          <Title level={5} style={{ marginTop: 24, marginBottom: 12 }}>Analysis Summary</Title>
          <Row gutter={[12, 12]}>
            {analysisSummary.malware && (
              <Col xs={12} sm={8} md={4}>
                <Card hoverable size="small" onClick={() => navigate(`${base}/malware`)} style={{ textAlign: 'center' }}>
                  <BugOutlined style={{ fontSize: 22, color: Number(analysisSummary.malware.riskScore) > 50 ? '#ef4444' : '#10b981' }} />
                  <div style={{ marginTop: 4, fontSize: 13 }}>Malware</div>
                  <Tag color={Number(analysisSummary.malware.riskScore) > 50 ? 'red' : 'green'} style={{ fontSize: 10 }}>
                    Risk: {String(analysisSummary.malware.riskScore ?? 0)}
                  </Tag>
                </Card>
              </Col>
            )}
            {analysisSummary.secrets && (
              <Col xs={12} sm={8} md={4}>
                <Card hoverable size="small" onClick={() => navigate(`${base}/secrets`)} style={{ textAlign: 'center' }}>
                  <KeyOutlined style={{ fontSize: 22, color: '#f59e0b' }} />
                  <div style={{ marginTop: 4, fontSize: 13 }}>Secrets</div>
                  <Tag color={Number(analysisSummary.secrets.totalSecrets) > 0 ? 'orange' : 'green'} style={{ fontSize: 10 }}>
                    {String(analysisSummary.secrets.totalSecrets ?? 0)} found
                  </Tag>
                </Card>
              </Col>
            )}
            {analysisSummary.antiRE && (
              <Col xs={12} sm={8} md={4}>
                <Card hoverable size="small" onClick={() => navigate(`${base}/anti-re`)} style={{ textAlign: 'center' }}>
                  <ShieldOutlined style={{ fontSize: 22, color: '#8b5cf6' }} />
                  <div style={{ marginTop: 4, fontSize: 13 }}>Anti-RE</div>
                  <Tag color={Number(analysisSummary.antiRE.totalDefenses) > 0 ? 'purple' : 'default'} style={{ fontSize: 10 }}>
                    {String(analysisSummary.antiRE.totalDefenses ?? 0)} defenses
                  </Tag>
                </Card>
              </Col>
            )}
            {analysisSummary.background && (
              <Col xs={12} sm={8} md={4}>
                <Card hoverable size="small" onClick={() => navigate(`${base}/background`)} style={{ textAlign: 'center' }}>
                  <ClockCircleOutlined style={{ fontSize: 22, color: '#0891b2' }} />
                  <div style={{ marginTop: 4, fontSize: 13 }}>Background</div>
                  <Tag color="cyan" style={{ fontSize: 10 }}>
                    {String(analysisSummary.background.totalTasks ?? 0)} tasks
                  </Tag>
                </Card>
              </Col>
            )}
            {analysisSummary.jni && (
              <Col xs={12} sm={8} md={4}>
                <Card hoverable size="small" onClick={() => navigate(`${base}/jni-interaction`)} style={{ textAlign: 'center' }}>
                  <ApiOutlined style={{ fontSize: 22, color: '#2563eb' }} />
                  <div style={{ marginTop: 4, fontSize: 13 }}>JNI</div>
                  <Tag color={Number(analysisSummary.jni.dynamicRegistrationCount) > 0 ? 'red' : 'blue'} style={{ fontSize: 10 }}>
                    {String(analysisSummary.jni.nativeMethodCount ?? 0)} native
                  </Tag>
                </Card>
              </Col>
            )}
          </Row>
        </>
      )}

      <Title level={5} style={{ marginTop: 24, marginBottom: 12 }}>Quick Actions</Title>
      <Row gutter={[12, 12]}>
        <Col xs={12} sm={6}>
          <Card hoverable size="small" onClick={() => navigate(`${base}/security`)} style={{ textAlign: 'center' }}>
            <SafetyOutlined style={{ fontSize: 24, color: '#ef4444' }} />
            <div style={{ marginTop: 4, fontSize: 13 }}>Security Scan</div>
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card hoverable size="small" onClick={() => navigate(`${base}/entrypoints`)} style={{ textAlign: 'center' }}>
            <RocketOutlined style={{ fontSize: 24, color: '#3b82f6' }} />
            <div style={{ marginTop: 4, fontSize: 13 }}>Entry Points</div>
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card hoverable size="small" onClick={() => navigate(`${base}/graph`)} style={{ textAlign: 'center' }}>
            <ApartmentOutlined style={{ fontSize: 24, color: '#8b5cf6' }} />
            <div style={{ marginTop: 4, fontSize: 13 }}>Call Graph</div>
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card hoverable size="small" onClick={() => navigate(`${base}/strings`)} style={{ textAlign: 'center' }}>
            <SearchOutlined style={{ fontSize: 24, color: '#10b981' }} />
            <div style={{ marginTop: 4, fontSize: 13 }}>String Search</div>
          </Card>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginTop: 16 }}>
        <Col>
          <Button type="default" icon={<DownloadOutlined />} onClick={async () => {
            try {
              const data = await exportGraph('json', projectId);
              const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
              const url = URL.createObjectURL(blob);
              const a = document.createElement('a'); a.href = url; a.download = `codegraph-export-${projectId || 'all'}.json`; a.click();
              URL.revokeObjectURL(url);
            } catch { /* ignore */ }
          }}>Export JSON</Button>
        </Col>
        <Col>
          <Button type="default" onClick={async () => {
            try {
              const data = await exportGraph('csv', projectId);
              const nodes = data.nodes as Record<string, unknown>[];
              if (nodes.length === 0) return;
              const headers = Object.keys(nodes[0]);
              const csv = [headers.join(','), ...nodes.map((n) => headers.map((h) => JSON.stringify(n[h] ?? '')).join(','))].join('\n');
              const blob = new Blob([csv], { type: 'text/csv' });
              const url = URL.createObjectURL(blob);
              const a = document.createElement('a'); a.href = url; a.download = `codegraph-nodes-${projectId || 'all'}.csv`; a.click();
              URL.revokeObjectURL(url);
            } catch { /* ignore */ }
          }}>Export CSV</Button>
        </Col>
      </Row>

      {stats && Object.keys(stats.nodesByType).length > 0 && (
        <>
          <Title level={5} style={{ marginTop: 28, color: '#475569' }}>Nodes by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.nodesByType).map(([type, count]) => (
              <Col key={type}><Tag color="blue" style={{ fontSize: 13, padding: '4px 12px' }}>{type}: {String(count)}</Tag></Col>
            ))}
          </Row>
          <Title level={5} style={{ marginTop: 20, color: '#475569' }}>Edges by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.edgesByType).map(([type, count]) => (
              <Col key={type}><Tag color="cyan" style={{ fontSize: 13, padding: '4px 12px' }}>{type}: {String(count)}</Tag></Col>
            ))}
          </Row>
        </>
      )}
      </>
      )}
    </div>
  );
};

export default Dashboard;
