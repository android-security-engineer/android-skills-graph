import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Typography, Spin, Input, Button, Select, Space, List } from 'antd';
import { BranchesOutlined } from '@ant-design/icons';
import { traceTaintFlow } from '../services/api';

const { Title } = Typography;
const { Search } = Input;

const TaintAnalysisPage: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);
  const [sourceId, setSourceId] = useState('');

  const analyze = (id?: string) => {
    const sid = id || sourceId;
    if (!sid) return;
    setLoading(true);
    traceTaintFlow(sid, undefined, 10, projectId)
      .then(setData)
      .catch(() => {})
      .finally(() => setLoading(false));
  };

  const flows = (data?.flows as Array<Record<string, unknown>>) || [];
  const sources = (data?.sources as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Taint Analysis</Title>
      <Card style={{ marginBottom: 16 }}>
        <Space direction="vertical" style={{ width: '100%' }}>
          <Space>
            <Search
              placeholder="Enter source node ID"
              value={sourceId}
              onChange={e => setSourceId(e.target.value)}
              onSearch={() => analyze()}
              enterButton="Trace Taint"
              style={{ width: 500 }}
            />
          </Space>
        </Space>
      </Card>

      {loading && <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>}

      {data && !loading && (
        <>
          {sources.length > 0 && (
            <Card title="Sources Detected" style={{ marginBottom: 16 }}>
              <List size="small" dataSource={sources}
                renderItem={(item: Record<string, unknown>) => (
                  <List.Item>
                    <Tag color="blue">{String(item.type || 'source')}</Tag>
                    <span>{String(item.name || item.nodeId)}</span>
                  </List.Item>
                )}
              />
            </Card>
          )}
          <Card title="Taint Flows">
            <Table dataSource={flows} columns={[
              { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
              { title: 'Type', dataIndex: 'nodeType', key: 'type',
                render: (v: string) => <Tag>{v}</Tag> },
              { title: 'Role', dataIndex: 'role', key: 'role',
                render: (v: string) => <Tag color={v === 'sink' ? 'red' : v === 'source' ? 'green' : 'blue'}>{v || 'propagator'}</Tag> },
              { title: 'Depth', dataIndex: 'depth', key: 'depth' },
            ]} rowKey="nodeId" pagination={{ pageSize: 10 }} size="small" />
          </Card>
        </>
      )}
    </div>
  );
};

export default TaintAnalysisPage;
