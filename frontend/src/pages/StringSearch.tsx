import React, { useState, useCallback, useEffect } from 'react';
import { Typography, Input, Table, Tag, Space, Spin, Card, Empty, Button, Pagination } from 'antd';
import { SearchOutlined, NodeIndexOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { searchStrings, getNeighbors } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title, Text } = Typography;

const StringSearch: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [strings, setStrings] = useState<GraphNode[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [page, setPage] = useState(1);
  const pageSize = 50;

  const [chainNodes, setChainNodes] = useState<GraphNode[]>([]);
  const [chainEdges, setChainEdges] = useState<GraphEdge[]>([]);
  const [selectedString, setSelectedString] = useState<GraphNode | null>(null);
  const [chainLoading, setChainLoading] = useState(false);

  const doSearch = useCallback(async (q: string, p: number) => {
    if (!q.trim()) return;
    setLoading(true);
    try {
      const offset = (p - 1) * pageSize;
      const result = await searchStrings(q, projectId, pageSize, offset);
      setStrings(result.strings);
      setTotal(result.total);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    if (query) doSearch(query, page);
  }, [page]);

  const handleSearch = (value: string) => {
    setQuery(value);
    setPage(1);
    setSelectedString(null);
    setChainNodes([]);
    setChainEdges([]);
    if (value.trim()) doSearch(value, 1);
  };

  const handleStringClick = async (stringNode: GraphNode) => {
    setSelectedString(stringNode);
    setChainLoading(true);
    try {
      const methodId = stringNode.usedInMethod as string;
      if (methodId) {
        const result = await getNeighbors(methodId, 2, projectId);
        const allNodes = [stringNode, ...((result.nodes as GraphNode[]) || [])];
        const uniqueMap = new Map<string, GraphNode>();
        allNodes.forEach((n) => uniqueMap.set(n.id, n));
        setChainNodes(Array.from(uniqueMap.values()));
        setChainEdges((result.edges as GraphEdge[]) || []);
      }
    } catch {
      // ignore
    } finally {
      setChainLoading(false);
    }
  };

  const handleViewChain = (methodId: string) => {
    navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(methodId)}`);
  };

  const columns = [
    {
      title: 'String Value',
      dataIndex: 'value',
      key: 'value',
      ellipsis: true,
      width: '45%',
      render: (text: string, record: GraphNode) => (
        <a onClick={() => handleStringClick(record)} style={{ fontFamily: 'monospace', fontSize: 12, color: '#2563eb', wordBreak: 'break-all' }}>
          {text}
        </a>
      ),
    },
    {
      title: 'Used In Method',
      dataIndex: 'usedInMethod',
      key: 'usedInMethod',
      ellipsis: true,
      width: '40%',
      render: (text: string) => (
        <Text code style={{ fontSize: 11 }}>{text ? text.split('->')[0]?.split(':').pop()?.replace(/\//g, '.').replace(/^L|;$/g, '') + '->' + text.split('->').pop() : 'N/A'}</Text>
      ),
    },
    {
      title: '',
      key: 'actions',
      width: 80,
      render: (_: unknown, record: GraphNode) => {
        const methodId = record.usedInMethod as string;
        return methodId ? (
          <Button type="link" size="small" onClick={() => handleViewChain(methodId)}>
            Chain
          </Button>
        ) : null;
      },
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>String Search</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Search string constants across the knowledge base to find URLs, keys, error messages, and more
      </Text>

      <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
        <Input.Search
          placeholder="Search string constants (URL, key, error message, class name...)"
          allowClear
          enterButton={<><SearchOutlined /> Search</>}
          size="large"
          onSearch={handleSearch}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          loading={loading}
        />
        {total > 0 && (
          <div style={{ marginTop: 8 }}>
            <Tag color="blue"><NodeIndexOutlined /> {total} string constants found</Tag>
          </div>
        )}
      </Card>

      {query.trim() ? (
        loading ? (
          <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
        ) : strings.length > 0 ? (
          <>
            <Table
              dataSource={strings}
              columns={columns}
              rowKey="id"
              size="small"
              pagination={false}
              style={{ marginBottom: 16 }}
            />
            {total > pageSize && (
              <div style={{ textAlign: 'center', marginBottom: 16 }}>
                <Pagination
                  current={page}
                  total={total}
                  pageSize={pageSize}
                  onChange={(p) => setPage(p)}
                  showSizeChanger={false}
                  showTotal={(t) => `${t} strings`}
                />
              </div>
            )}

            {selectedString && (
              <Card
                title={<Space><Tag color="orange">String Detail</Tag><Text code style={{ fontSize: 11, maxWidth: 400 }}>{String(selectedString.value)}</Text></Space>}
                size="small"
                style={{ borderRadius: 4, border: '1px solid #e2e8f0' }}
              >
                {chainLoading ? (
                  <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>
                ) : chainNodes.length > 0 ? (
                  <div>
                    <Space style={{ marginBottom: 8 }}>
                      <Tag color="blue">{chainNodes.length} related nodes</Tag>
                      <Tag color="cyan">{chainEdges.length} edges</Tag>
                    </Space>
                    <div style={{ maxHeight: 200, overflow: 'auto' }}>
                      {chainNodes.filter((n) => n.type === 'Skill').slice(0, 10).map((n) => (
                        <div key={n.id} style={{ marginBottom: 4 }}>
                          <Button type="link" size="small" onClick={() => handleViewChain(n.id)}>
                            <Text code style={{ fontSize: 11 }}>{n.name}</Text>
                          </Button>
                          <Tag style={{ fontSize: 10 }}>{n.type}</Tag>
                          {typeof n.classDescriptor === 'string' && (
                            <Text type="secondary" style={{ fontSize: 10 }}>
                              {String(n.classDescriptor).replace(/\//g, '.').replace(/^L|;$/g, '')}
                            </Text>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                ) : (
                  <Empty description="No related methods found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                )}
              </Card>
            )}
          </>
        ) : (
          <Empty description={`No strings matching "${query}"`} />
        )
      ) : (
        <Empty description="Enter a search term to find string constants in the knowledge base" />
      )}
    </div>
  );
};

export default StringSearch;
