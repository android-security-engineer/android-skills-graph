import React, { useEffect, useState, useCallback } from 'react';
import { Table, Select, Input, Tag, Typography, Space, Button } from 'antd';
import { ReloadOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { findNodesPaged, getNode } from '../services/api';
import NodeDetail from '../components/NodeDetail';
import type { GraphNode } from '../types';

const { Title, Text } = Typography;
const { Search } = Input;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'cyan',
  native: 'orange',
  external: 'default',
};

const NodeBrowser: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [typeFilter, setTypeFilter] = useState<string | undefined>();
  const [layerFilter, setLayerFilter] = useState<string | undefined>();
  const [searchText, setSearchText] = useState('');
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const navigate = useNavigate();
  const base = `/projects/${projectId}`;

  const loadNodes = useCallback(async (search?: string) => {
    setLoading(true);
    try {
      const result = await findNodesPaged({
        type: typeFilter,
        layer: layerFilter,
        search: search ?? (searchText || undefined),
        projectId,
        limit: pageSize,
        offset: (page - 1) * pageSize,
      });
      setNodes((result.nodes as GraphNode[]) || []);
      setTotal(result.total ?? 0);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [typeFilter, layerFilter, searchText, page, pageSize, projectId]);

  useEffect(() => {
    loadNodes();
  }, [loadNodes]);

  useEffect(() => {
    setPage(1);
  }, [typeFilter, layerFilter, projectId]);

  const handleRowClick = async (record: GraphNode) => {
    try {
      const node = await getNode(record.id);
      setSelectedNode(node);
      setDetailOpen(true);
    } catch {
      // ignore
    }
  };

  const columns = [
    {
      title: 'Display Name',
      key: 'displayName',
      width: 280,
      render: (_: unknown, record: GraphNode) => {
        const name = record.displayName || record.name;
        const shortName = name.includes('.') ? name.split('.').pop() ?? name : name;
        return (
          <Space size={4}>
            <a
              onClick={(e) => { e.stopPropagation(); navigate(`${base}/graph?node=${encodeURIComponent(record.id)}`); }}
              style={{ color: '#2563eb', fontWeight: 500 }}
            >
              {shortName}
            </a>
            {record.displayName && record.displayName !== record.name && (
              <Tag color="green" style={{ fontSize: 10, lineHeight: '16px', padding: '0 4px' }}>renamed</Tag>
            )}
          </Space>
        );
      },
    },
    {
      title: 'Full Name',
      dataIndex: 'name',
      key: 'name',
      ellipsis: true,
      width: 300,
      render: (text: string) => (
        <span style={{ color: '#64748b', fontSize: 12 }}>{text}</span>
      ),
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      width: 120,
      render: (text: string) => <Tag color="blue" style={{ fontSize: 11 }}>{text}</Tag>,
    },
    {
      title: 'Layer',
      dataIndex: 'layer',
      key: 'layer',
      width: 90,
      render: (text: string) => <Tag color={layerColors[text] ?? 'default'} style={{ fontSize: 11 }}>{text}</Tag>,
    },
  ];

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 16 }}>
        <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Node Browser</Title>
        <Text type="secondary" style={{ display: 'block', fontSize: 13, marginTop: 2 }}>
          Browse and search all code nodes (classes, methods, fields) in the project
        </Text>
        <Tag color="blue">{total} total nodes</Tag>
      </div>

      <Space style={{ marginBottom: 16 }} wrap>
        <Select
          placeholder="Layer"
          allowClear
          style={{ width: 120 }}
          value={layerFilter}
          onChange={(v) => { setLayerFilter(v); }}
          options={[
            { value: 'apk', label: 'APK' },
            { value: 'smali', label: 'Smali' },
            { value: 'native', label: 'Native' },
            { value: 'external', label: 'External' },
          ]}
        />
        <Select
          placeholder="Node Type"
          allowClear
          style={{ width: 150 }}
          value={typeFilter}
          onChange={setTypeFilter}
          options={[
            { value: 'SmaliClass', label: 'SmaliClass' },
            { value: 'SmaliMethod', label: 'SmaliMethod' },
            { value: 'SmaliField', label: 'SmaliField' },
            { value: 'NativeFunction', label: 'NativeFunction' },
            { value: 'NativeExport', label: 'NativeExport' },
            { value: 'Activity', label: 'Activity' },
            { value: 'AndroidManifest', label: 'AndroidManifest' },
            { value: 'External', label: 'External' },
          ]}
        />
        <Search
          placeholder="Search nodes (name or displayName)..."
          allowClear
          enterButton
          style={{ width: 300 }}
          onSearch={(v) => { setSearchText(v); setPage(1); }}
        />
        <Button icon={<ReloadOutlined />} onClick={() => loadNodes()} loading={loading}>
          Refresh
        </Button>
      </Space>

      <Table
        dataSource={nodes}
        columns={columns}
        rowKey="id"
        loading={loading}
        size="small"
        onRow={(record) => ({
          onClick: () => handleRowClick(record),
          style: { cursor: 'pointer' },
        })}
        pagination={{
          current: page,
          pageSize,
          total,
          showSizeChanger: true,
          showTotal: (t) => `${t} nodes`,
          onChange: (p, ps) => { setPage(p); setPageSize(ps); },
        }}
      />

      <NodeDetail
        node={selectedNode}
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
        onRenamed={() => {
          if (selectedNode) {
            getNode(selectedNode.id).then(setSelectedNode);
          }
          loadNodes();
        }}
      />
    </div>
  );
};

export default NodeBrowser;
