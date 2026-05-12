import React, { useState, useEffect } from 'react';
import { Typography, Card, Row, Col, Tag, Spin, Empty, Table, Space, Badge, Button } from 'antd';
import { RocketOutlined, AppstoreOutlined, ThunderboltOutlined, GlobalOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { getEntryPoints } from '../services/api';
import type { EntryPointResult, EntryPoint } from '../types';

const { Title, Text } = Typography;

const typeIcons: Record<string, { icon: React.ReactNode; color: string }> = {
  ActivityNode: { icon: <AppstoreOutlined />, color: '#2563eb' },
  ServiceNode: { icon: <ThunderboltOutlined />, color: '#7c3aed' },
  ReceiverNode: { icon: <GlobalOutlined />, color: '#ea580c' },
  ProviderNode: { icon: <GlobalOutlined />, color: '#0891b2' },
};

const typeTagColors: Record<string, string> = {
  ActivityNode: 'blue',
  ServiceNode: 'purple',
  ReceiverNode: 'orange',
  ProviderNode: 'cyan',
};

const EntryPointAnalysis: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [data, setData] = useState<EntryPointResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const load = async () => {
      setLoading(true);
      setError(null);
      try {
        const result = await getEntryPoints(projectId);
        setData(result);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load entry points');
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [projectId]);

  const handleViewChain = (id: string) => {
    navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(id)}`);
  };

  const handleViewGraph = (id: string) => {
    navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(id)}`);
  };

  const columns = [
    {
      title: 'Component',
      key: 'component',
      ellipsis: true,
      render: (_: unknown, record: EntryPoint) => {
        const typeInfo = typeIcons[record.type] || { icon: <RocketOutlined />, color: '#6b7280' };
        return (
          <div>
            <Space size={6}>
              <span style={{ color: typeInfo.color, fontSize: 16 }}>{typeInfo.icon}</span>
              <div>
                <Text strong style={{ fontSize: 13 }}>{record.name}</Text>
                {record.displayName && (
                  <div><Text type="secondary" style={{ fontSize: 11 }}>{record.displayName}</Text></div>
                )}
              </div>
              {record.isLauncher && <Tag color="green" style={{ fontSize: 10, margin: 0 }}>LAUNCHER</Tag>}
            </Space>
          </div>
        );
      },
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      width: 130,
      render: (type: string) => (
        <Tag color={typeTagColors[type] || 'default'}>{type}</Tag>
      ),
    },
    {
      title: 'Actions',
      dataIndex: 'actions',
      key: 'actions',
      width: 200,
      render: (actions: string[]) => {
        if (!actions || actions.length === 0) return <Text type="secondary">-</Text>;
        const shown = actions.slice(0, 2);
        const remaining = actions.length - 2;
        return (
          <Space size={4} wrap>
            {shown.map((a, i) => (
              <Tag key={i} style={{ fontSize: 11 }}>{a}</Tag>
            ))}
            {remaining > 0 && <Tag style={{ fontSize: 11 }}>+{remaining}</Tag>}
          </Space>
        );
      },
    },
    {
      title: 'Reachable',
      dataIndex: 'reachableCount',
      key: 'reachableCount',
      width: 100,
      render: (count: number) => <Badge count={count} showZero color="blue" style={{ marginLeft: 4 }} />,
    },
    {
      title: '',
      key: 'actions_col',
      width: 120,
      render: (_: unknown, record: EntryPoint) => (
        <Space size={4}>
          <a onClick={() => handleViewChain(record.id)}>Chain</a>
          <a onClick={() => handleViewGraph(record.id)}>Graph</a>
        </Space>
      ),
    },
  ];

  if (loading) {
    return <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>;
  }

  if (error) {
    return (
      <Empty description={<span style={{ color: '#ef4444' }}>{error}</span>}>
        <Button type="primary" onClick={() => window.location.reload()}>Retry</Button>
      </Empty>
    );
  }

  if (!data) {
    return <Empty description="No entry points data" />;
  }

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <RocketOutlined style={{ marginRight: 8 }} />
        Entry Point Analysis
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Identify Android components (Activities, Services, Receivers) and their reachability
      </Text>

      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        {Object.entries(data.countByType).map(([type, count]) => {
          const typeInfo = typeIcons[type] || { icon: <RocketOutlined />, color: '#6b7280' };
          return (
            <Col key={type} xs={12} sm={8} md={6}>
              <Card styles={{ body: { padding: 16 } }}>
                <Space>
                  <span style={{ fontSize: 20, color: typeInfo.color }}>{typeInfo.icon}</span>
                  <div>
                    <div style={{ fontWeight: 600, color: '#1e293b', fontSize: 14 }}>{count}</div>
                    <Text type="secondary" style={{ fontSize: 11 }}>{type}</Text>
                  </div>
                </Space>
              </Card>
            </Col>
          );
        })}
        <Col xs={12} sm={8} md={6}>
          <Card styles={{ body: { padding: 16, background: '#f0fdf4' } }} style={{ background: '#f0fdf4', borderRadius: 8 }}>
            <Space>
              <span style={{ fontSize: 20, color: '#10b981' }}><RocketOutlined /></span>
              <div>
                <div style={{ fontWeight: 600, color: '#10b981', fontSize: 14 }}>{data.launcherCount}</div>
                <Text type="secondary" style={{ fontSize: 11 }}>Launcher{data.launcherCount !== 1 ? 's' : ''}</Text>
              </div>
            </Space>
          </Card>
        </Col>
      </Row>

      {data.entryPoints.length > 0 ? (
        <Table
          dataSource={data.entryPoints}
          columns={columns}
          rowKey="id"
          size="small"
          pagination={{ pageSize: 20, showSizeChanger: false }}
        />
      ) : (
        <Empty description="No entry points detected" />
      )}
    </div>
  );
};

export default EntryPointAnalysis;
