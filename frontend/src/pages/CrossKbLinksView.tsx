import React, { useEffect, useState, useCallback } from 'react';
import {
  Typography,
  Table,
  Space,
  Tag,
  Button,
  Modal,
  Form,
  Input,
  Select,
  Alert,
  message,
  Card,
  Empty,
  Spin,
  Divider,
} from 'antd';
import {
  GlobalOutlined,
  ReloadOutlined,
  PlusOutlined,
  SearchOutlined,
} from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import {
  listProjects,
  listCrossKbLinks,
  createCrossKbLink,
  searchNodes,
} from '../services/api';
import type { CrossKbLink, CrossKbLinksResult, Project, GraphNode } from '../types';

const { Title, Text } = Typography;

const LINK_TYPES = ['RELATES_TO', 'REFERS_TO', 'SHARES_CONCEPTS', 'EXTENDS', 'COMPLEMENTS', 'CONFLICTS_WITH'];

const CrossKbLinksView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [result, setResult] = useState<CrossKbLinksResult>({ links: [], total: 0 });
  const [projects, setProjects] = useState<Project[]>([]);
  const [loading, setLoading] = useState(false);
  const [modalOpen, setModalOpen] = useState(false);
  const [form] = Form.useForm();

  // Source node search (for the current KB)
  const [sourceQuery, setSourceQuery] = useState('');
  const [sourceResults, setSourceResults] = useState<GraphNode[]>([]);
  const [sourceSearching, setSourceSearching] = useState(false);
  // Target node search (for the other KB)
  const [targetQuery, setTargetQuery] = useState('');
  const [targetResults, setTargetResults] = useState<GraphNode[]>([]);
  const [targetSearching, setTargetSearching] = useState(false);

  const load = useCallback(async () => {
    if (!projectId) return;
    setLoading(true);
    try {
      const [links, projs] = await Promise.all([
        listCrossKbLinks(projectId),
        listProjects(),
      ]);
      setResult(links ?? { links: [], total: 0 });
      setProjects(projs ?? []);
    } catch {
      setResult({ links: [], total: 0 });
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    load();
  }, [load]);

  const handleCreate = async (values: {
    sourceId: string;
    targetProjectId: string;
    targetId: string;
    type?: string;
    description?: string;
  }) => {
    if (!projectId) return;
    try {
      await createCrossKbLink({
        sourceProjectId: projectId,
        sourceId: values.sourceId,
        targetProjectId: values.targetProjectId,
        targetId: values.targetId,
        type: values.type,
        description: values.description,
      });
      message.success('Cross-KB link created');
      setModalOpen(false);
      form.resetFields();
      setSourceResults([]);
      setTargetResults([]);
      load();
    } catch {
      message.error('Failed to create link — both nodes must already exist');
    }
  };

  const searchSource = useCallback(async () => {
    if (!sourceQuery.trim()) return;
    setSourceSearching(true);
    try {
      const results = await searchNodes(sourceQuery, 10, projectId);
      setSourceResults(results);
    } catch {
      setSourceResults([]);
    } finally {
      setSourceSearching(false);
    }
  }, [sourceQuery, projectId]);

  const searchTarget = useCallback(async () => {
    if (!targetQuery.trim()) return;
    const targetProjectId = form.getFieldValue('targetProjectId');
    if (!targetProjectId) {
      message.warning('Pick a target knowledge base first');
      return;
    }
    setTargetSearching(true);
    try {
      const results = await searchNodes(targetQuery, 10, targetProjectId);
      setTargetResults(results);
    } catch {
      setTargetResults([]);
    } finally {
      setTargetSearching(false);
    }
  }, [targetQuery, form]);

  const projectName = (id?: string) => {
    if (!id) return '—';
    const p = projects.find((x) => x.id === id);
    return p ? p.name : id;
  };

  const nodeLabel = (n: GraphNode) => String(n.displayName ?? n.name ?? n.id);

  const columns = [
    {
      title: 'Source',
      dataIndex: 'sourceId',
      key: 'sourceId',
      width: 220,
      ellipsis: true,
      render: (text: string, record: CrossKbLink) => (
        <Space size={4} direction="vertical" style={{ gap: 0 }}>
          <Text code style={{ fontSize: 11 }}>{text}</Text>
          {record.sourceProjectId && (
            <Tag color="geekblue" style={{ fontSize: 10 }}>{projectName(record.sourceProjectId)}</Tag>
          )}
        </Space>
      ),
    },
    {
      title: 'Target',
      dataIndex: 'targetId',
      key: 'targetId',
      width: 220,
      ellipsis: true,
      render: (text: string, record: CrossKbLink) => (
        <Space size={4} direction="vertical" style={{ gap: 0 }}>
          <Text code style={{ fontSize: 11 }}>{text}</Text>
          {record.targetProjectId && (
            <Tag color="green" style={{ fontSize: 10 }}>{projectName(record.targetProjectId)}</Tag>
          )}
        </Space>
      ),
    },
    {
      title: 'Link Type',
      dataIndex: 'type',
      key: 'type',
      width: 160,
      render: (text: string) => <Tag color="purple" style={{ fontSize: 11 }}>{text || 'RELATES_TO'}</Tag>,
    },
    {
      title: 'Description',
      dataIndex: 'description',
      key: 'description',
      ellipsis: true,
      render: (text: string) => text ? (
        <Text type="secondary" style={{ fontSize: 12 }}>{text}</Text>
      ) : <Text type="secondary" style={{ fontSize: 12 }}>—</Text>,
    },
    {
      title: '',
      key: 'flags',
      width: 110,
      render: (_: unknown, record: CrossKbLink) => (
        <Space size={4}>
          {record.crossKb && <Tag color="orange" style={{ fontSize: 10 }}>cross-KB</Tag>}
          {record.sourceProjectId !== projectId && <Tag style={{ fontSize: 10 }}>inbound</Tag>}
        </Space>
      ),
    },
  ];

  const targetOptions = projects
    .filter((p) => p.id !== projectId)
    .map((p) => ({ value: p.id, label: `${p.name} (${p.id})` }));

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <GlobalOutlined /> Cross-KB Links
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Node-level links between knowledge bases — connect an existing node in this KB to an existing
        node in another KB. Both endpoints must already exist.
      </Text>

      <Card style={{ marginBottom: 16, border: '1px solid #e2e8f0', borderRadius: 8 }}>
        <Space wrap style={{ width: '100%', justifyContent: 'space-between' }}>
          <Space wrap>
            <Tag color="geekblue">{result.total} link(s)</Tag>
            <Text type="secondary" style={{ fontSize: 12 }}>
              visible from <Text strong>{projectId}</Text> (outbound + inbound)
            </Text>
          </Space>
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setModalOpen(true)}>
            Create Link
          </Button>
        </Space>
      </Card>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 60 }}><Spin size="large" /></div>
      ) : result.links.length > 0 ? (
        <Table
          dataSource={result.links}
          columns={columns}
          rowKey={(l) => `${l.sourceProjectId}|${l.sourceId}|${l.targetProjectId}|${l.targetId}`}
          size="small"
          pagination={false}
        />
      ) : (
        <Empty description="No cross-KB node links yet — connect nodes across knowledge bases.">
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setModalOpen(true)}>
            Create Link
          </Button>
        </Empty>
      )}

      <Modal
        title="Create cross-KB node link"
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        onOk={() => form.submit()}
        okText="Create"
        width={520}
      >
        <Alert
          type="info"
          showIcon
          message="Both nodes must already exist in their knowledge bases (a missing endpoint returns 404)."
          style={{ marginBottom: 16 }}
        />
        <Form form={form} layout="vertical" onFinish={handleCreate}>
          <Form.Item label={`Source node (in ${projectId})`} required>
            <Space.Compact style={{ width: '100%', marginBottom: 4 }}>
              <Input
                placeholder="Search source node..."
                value={sourceQuery}
                onChange={(e) => setSourceQuery(e.target.value)}
                onPressEnter={searchSource}
                prefix={<SearchOutlined />}
              />
              <Button onClick={searchSource} loading={sourceSearching}>Find</Button>
            </Space.Compact>
            {sourceResults.length > 0 && (
              <Form.Item name="sourceId" noStyle rules={[{ required: true, message: 'Pick the source node' }]}>
                <Select
                  showSearch
                  style={{ width: '100%' }}
                  placeholder="Select source node"
                  optionFilterProp="label"
                  options={sourceResults.map((n) => ({
                    value: n.id,
                    label: `${nodeLabel(n)} (${n.type})`,
                  }))}
                />
              </Form.Item>
            )}
          </Form.Item>

          <Divider style={{ margin: '12px 0' }} />

          <Form.Item name="targetProjectId" label="Target Knowledge Base" rules={[{ required: true, message: 'Pick the target KB' }]}>
            <Select
              showSearch
              optionFilterProp="label"
              placeholder="Select target project"
              options={targetOptions}
            />
          </Form.Item>
          <Form.Item label="Target node" required>
            <Space.Compact style={{ width: '100%', marginBottom: 4 }}>
              <Input
                placeholder="Search target node..."
                value={targetQuery}
                onChange={(e) => setTargetQuery(e.target.value)}
                onPressEnter={searchTarget}
                prefix={<SearchOutlined />}
              />
              <Button onClick={searchTarget} loading={targetSearching}>Find</Button>
            </Space.Compact>
            {targetResults.length > 0 && (
              <Form.Item name="targetId" noStyle rules={[{ required: true, message: 'Pick the target node' }]}>
                <Select
                  showSearch
                  style={{ width: '100%' }}
                  placeholder="Select target node"
                  optionFilterProp="label"
                  options={targetResults.map((n) => ({
                    value: n.id,
                    label: `${nodeLabel(n)} (${n.type})`,
                  }))}
                />
              </Form.Item>
            )}
          </Form.Item>

          <Form.Item name="type" label="Link Type" initialValue="RELATES_TO">
            <Select options={LINK_TYPES.map((t) => ({ value: t, label: t }))} />
          </Form.Item>
          <Form.Item name="description" label="Description">
            <Input.TextArea rows={2} placeholder="Why do these nodes relate across KBs?" />
          </Form.Item>
        </Form>
      </Modal>

      <Button icon={<ReloadOutlined />} onClick={load} loading={loading} style={{ marginTop: 16 }}>
        Refresh
      </Button>
    </div>
  );
};

export default CrossKbLinksView;
