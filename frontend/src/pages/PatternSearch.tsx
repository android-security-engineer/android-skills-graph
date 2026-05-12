import React, { useState, useCallback } from 'react';
import { Typography, Card, Row, Col, Tag, Space, Spin, Empty, Button, Table } from 'antd';
import { BugOutlined, LockOutlined, GlobalOutlined, FileOutlined, ThunderboltOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { findMethodPatterns } from '../services/api';
import type { GraphNode } from '../types';

const { Title, Text } = Typography;

const patternDefs = [
  { key: 'crypto', label: 'Crypto / Encryption', icon: <LockOutlined />, color: '#ef4444', desc: 'Cipher, encrypt, decrypt, key generation' },
  { key: 'network', label: 'Network / HTTP', icon: <GlobalOutlined />, color: '#2563eb', desc: 'HTTP connections, URL handling, network requests' },
  { key: 'file_io', label: 'File I/O', icon: <FileOutlined />, color: '#0891b2', desc: 'File read/write, stream operations' },
  { key: 'reflection', label: 'Reflection', icon: <ThunderboltOutlined />, color: '#8b5cf6', desc: 'Dynamic class loading, method invocation' },
  { key: 'native_method', label: 'Native Methods', icon: <BugOutlined />, color: '#d97706', desc: 'Methods declared as native (JNI bridge)' },
];

const PatternSearch: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [results, setResults] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(false);
  const [activePattern, setActivePattern] = useState<string>('');

  const handleSearch = useCallback(async (pattern: string) => {
    setActivePattern(pattern);
    setLoading(true);
    try {
      const data = await findMethodPatterns(pattern, projectId, 200);
      setResults(data);
    } catch {
      setResults([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  const handleViewChain = (methodId: string) => {
    navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(methodId)}`);
  };

  const handleViewInGraph = (methodId: string) => {
    navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(methodId)}`);
  };

  const columns = [
    {
      title: 'Method',
      dataIndex: 'name',
      key: 'name',
      ellipsis: true,
      render: (text: string, record: GraphNode) => (
        <div>
          <Text strong style={{ fontSize: 13 }}>{text}</Text>
          {typeof record.accessFlags === 'string' && record.accessFlags && (
            <div style={{ marginTop: 2 }}>
              {String(record.accessFlags).split(',').map((f) => (
                <Tag key={f} style={{ fontSize: 10, margin: 0, marginRight: 2 }}>{f}</Tag>
              ))}
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Class',
      dataIndex: 'classDescriptor',
      key: 'classDescriptor',
      ellipsis: true,
      width: '40%',
      render: (text: string) => (
        <Text code style={{ fontSize: 11 }}>{text ? String(text).replace(/\//g, '.').replace(/^L|;$/g, '') : 'N/A'}</Text>
      ),
    },
    {
      title: 'Signature',
      dataIndex: 'signature',
      key: 'signature',
      ellipsis: true,
      width: '25%',
      render: (text: string) => (
        <Text code style={{ fontSize: 10 }}>{text || 'N/A'}</Text>
      ),
    },
    {
      title: '',
      key: 'actions',
      width: 120,
      render: (_: unknown, record: GraphNode) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => handleViewChain(record.id)}>Chain</Button>
          <Button type="link" size="small" onClick={() => handleViewInGraph(record.id)}>Graph</Button>
        </Space>
      ),
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>Pattern Search</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Search for code patterns including crypto, network, file I/O, reflection, and native methods
      </Text>

      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        {patternDefs.map((p) => (
          <Col key={p.key} xs={24} sm={12} md={8}>
            <Card
              hoverable
              onClick={() => handleSearch(p.key)}
              style={{
                borderRadius: 8,
                border: activePattern === p.key ? `2px solid ${p.color}` : '1px solid #e2e8f0',
                background: activePattern === p.key ? '#fafbfc' : '#fff',
              }}
              styles={{ body: { padding: 16 } }}
            >
              <Space>
                <span style={{ fontSize: 20, color: p.color }}>{p.icon}</span>
                <div>
                  <div style={{ fontWeight: 600, color: '#1e293b', fontSize: 14 }}>{p.label}</div>
                  <Text type="secondary" style={{ fontSize: 11 }}>{p.desc}</Text>
                </div>
              </Space>
            </Card>
          </Col>
        ))}
      </Row>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
      ) : activePattern ? (
        <>
          <div style={{ marginBottom: 12 }}>
            <Tag color="blue">{results.length} methods found</Tag>
            <Tag>{patternDefs.find((p) => p.key === activePattern)?.label}</Tag>
          </div>
          {results.length > 0 ? (
            <Table
              dataSource={results}
              columns={columns}
              rowKey="id"
              size="small"
              pagination={{ pageSize: 20, showSizeChanger: false }}
            />
          ) : (
            <Empty description="No methods matching this pattern" />
          )}
        </>
      ) : (
        <Empty description="Select a pattern category to search for suspicious code patterns" />
      )}
    </div>
  );
};

export default PatternSearch;
