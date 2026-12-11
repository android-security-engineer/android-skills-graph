import React, { useState, useCallback } from 'react';
import {
  Typography,
  Card,
  Row,
  Col,
  Statistic,
  Tag,
  Space,
  Button,
  Popconfirm,
  Alert,
  message,
  Spin,
  Descriptions,
  Empty,
} from 'antd';
import {
  HeartOutlined,
  DatabaseOutlined,
  ClearOutlined,
  ReloadOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getHealth, clearProjectGraph } from '../services/api';
import type { HealthResult } from '../types';

const { Title, Text } = Typography;

const SystemAdminView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [health, setHealth] = useState<HealthResult | null>(null);
  const [loading, setLoading] = useState(false);
  const [clearing, setClearing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const checkHealth = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const h = await getHealth();
      setHealth(h);
    } catch {
      setHealth(null);
      setError('Health check failed — backend unreachable');
    } finally {
      setLoading(false);
    }
  }, []);

  const handleClear = useCallback(async () => {
    if (!projectId) return;
    setClearing(true);
    try {
      await clearProjectGraph(projectId);
      message.success(`Cleared knowledge base "${projectId}"`);
      checkHealth();
    } catch {
      message.error('Failed to clear knowledge base');
    } finally {
      setClearing(false);
    }
  }, [projectId, checkHealth]);

  const neo4jHealthy = Array.isArray(health?.neo4j)
    ? false
    : typeof health?.neo4j === 'string'
      ? /connected|up|ok|healthy/i.test(health.neo4j)
      : health?.neo4j === true;
  const ok = neo4jHealthy;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <HeartOutlined /> System Administration
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Backend health check and destructive maintenance for the current knowledge base.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={12}>
          <Card style={{ border: '1px solid #e2e8f0', borderRadius: 8 }}>
            <Space direction="vertical" size={8} style={{ width: '100%' }}>
              <Space>
                <HeartOutlined style={{ color: ok ? '#16a34a' : '#94a3b8' }} />
                <Text strong style={{ fontSize: 14 }}>Neo4j / Backend Health</Text>
                <Button
                  size="small"
                  icon={<ReloadOutlined />}
                  onClick={checkHealth}
                  loading={loading}
                  style={{ marginLeft: 'auto' }}
                >
                  Check
                </Button>
              </Space>
              {health === null && !loading && !error && (
                <Empty description="Run a health check" image={Empty.PRESENTED_IMAGE_SIMPLE} />
              )}
              {loading && <div style={{ textAlign: 'center', padding: 16 }}><Spin /></div>}
              {error && <Alert type="error" message={error} showIcon />}
              {health && !loading && !error && (
                <>
                  <Space>
                    {ok ? (
                      <Tag color="green" icon={<CheckCircleOutlined />}>Neo4j reachable</Tag>
                    ) : (
                      <Tag color="red" icon={<CloseCircleOutlined />}>Neo4j unreachable</Tag>
                    )}
                  </Space>
                  <Descriptions column={2} size="small" bordered style={{ fontSize: 12 }}>
                    <Descriptions.Item label="Total Nodes">{health.totalNodes ?? '—'}</Descriptions.Item>
                    <Descriptions.Item label="Total Edges">{health.totalEdges ?? '—'}</Descriptions.Item>
                  </Descriptions>
                  {health.error && (
                    <Text type="danger" style={{ fontSize: 12 }}>{String(health.error)}</Text>
                  )}
                </>
              )}
            </Space>
          </Card>
        </Col>
        <Col span={12}>
          <Card style={{ border: '1px solid #e2e8f0', borderRadius: 8 }}>
            <Space direction="vertical" size={8} style={{ width: '100%' }}>
              <Space>
                <DatabaseOutlined style={{ color: '#f59e0b' }} />
                <Text strong style={{ fontSize: 14 }}>Current Knowledge Base</Text>
              </Space>
              <Tag color="blue">{projectId}</Tag>
              <Alert
                type="warning"
                showIcon
                icon={<WarningOutlined />}
                message="Clearing deletes every node and edge in this knowledge base."
                description="This is destructive and cannot be undone. Use the confirmation dialog with care."
              />
              <Popconfirm
                title="Clear this knowledge base?"
                description={`Delete all nodes and edges in "${projectId}"? This cannot be undone.`}
                okText="Clear"
                okButtonProps={{ danger: true }}
                cancelText="Cancel"
                onConfirm={handleClear}
              >
                <Button danger type="primary" icon={<ClearOutlined />} loading={clearing} block>
                  Clear Knowledge Base
                </Button>
              </Popconfirm>
            </Space>
          </Card>
        </Col>
      </Row>

      <Card size="small" title="Management APIs exposed to this page">
        <Row gutter={16}>
          <Col span={12}>
            <Text strong style={{ fontSize: 12 }}>GET /api/v1/graph/health</Text>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Neo4j reachability + global node/edge counts.</Text></div>
          </Col>
          <Col span={12}>
            <Text strong style={{ fontSize: 12 }}>DELETE /api/v1/graph/clear?projectId=</Text>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Destructive full wipe of one knowledge base.</Text></div>
          </Col>
        </Row>
      </Card>
    </div>
  );
};

export default SystemAdminView;
