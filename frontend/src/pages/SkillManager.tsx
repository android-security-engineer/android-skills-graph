import React, { useState, useCallback } from 'react';
import {
  Typography,
  Card,
  Row,
  Col,
  Upload,
  Button,
  Tag,
  Table,
  Space,
  Alert,
  Spin,
  Empty,
  Input,
  message,
  Select,
  Modal,
  Form,
  Popconfirm,
} from 'antd';
import {
  UploadOutlined,
  SearchOutlined,
  AppstoreOutlined,
  PlusOutlined,
  EditOutlined,
  DeleteOutlined,
  ApartmentOutlined,
} from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import {
  importSkills,
  searchNodes,
  findSkillsByCategory,
  upsertNode,
  deleteNode,
  upsertEdge,
} from '../services/api';
import type { NodeInput, EdgeInput } from '../services/api';
import type { GraphNode } from '../types';
import type { ImportJobSubmitted } from '../services/api';

const { Title, Text } = Typography;

const NODE_TYPES = ['Skill', 'Category', 'Tool', 'Concept', 'Parameter'];
const EDGE_TYPES = [
  'DEPENDS_ON', 'EXTENDS', 'COMPLEMENTS', 'CONFLICTS_WITH',
  'USES_TOOL', 'BELONGS_TO', 'IMPLEMENTS', 'REQUIRES_PARAM',
];

const SkillManager: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [uploading, setUploading] = useState(false);
  const [importResult, setImportResult] = useState<ImportJobSubmitted | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [searching, setSearching] = useState(false);
  const [selectedCategory, setSelectedCategory] = useState<string | undefined>(undefined);
  const [categorySkills, setCategorySkills] = useState<GraphNode[]>([]);
  const [categoryLoading, setCategoryLoading] = useState(false);

  // Node create/edit modal
  const [nodeModalOpen, setNodeModalOpen] = useState(false);
  const [editingNode, setEditingNode] = useState<GraphNode | null>(null);
  const [nodeSaving, setNodeSaving] = useState(false);
  const [nodeForm] = Form.useForm<NodeInput>();

  // Relation create modal
  const [edgeModalOpen, setEdgeModalOpen] = useState(false);
  const [edgeSaving, setEdgeSaving] = useState(false);
  const [edgeForm] = Form.useForm<EdgeInput>();

  const handleUpload = useCallback(async (file: File) => {
    if (!projectId) {
      message.error('No project selected');
      return;
    }
    setUploading(true);
    setImportResult(null);
    try {
      const result = await importSkills(file, projectId);
      setImportResult(result);
      message.success(`Import job ${result.jobId} submitted (${result.status})`);
    } catch {
      message.error('Import failed');
    } finally {
      setUploading(false);
    }
    return false; // prevent default upload behavior
  }, [projectId]);

  const handleSearch = useCallback(async () => {
    if (!searchQuery.trim()) return;
    setSearching(true);
    try {
      const results = await searchNodes(searchQuery, 50, projectId);
      const skillResults = results.filter((n) =>
        NODE_TYPES.includes(n.type)
      );
      setSearchResults(skillResults);
    } catch {
      setSearchResults([]);
    } finally {
      setSearching(false);
    }
  }, [searchQuery, projectId]);

  const handleCategorySelect = useCallback(async (category: string) => {
    setSelectedCategory(category);
    setCategoryLoading(true);
    try {
      const results = await findSkillsByCategory(category, projectId);
      setCategorySkills(results);
    } catch {
      setCategorySkills([]);
    } finally {
      setCategoryLoading(false);
    }
  }, [projectId]);

  // Re-run whichever list view is currently populated, so edits show immediately.
  const refreshActiveView = useCallback(async () => {
    if (selectedCategory && categorySkills.length >= 0 && selectedCategory) {
      try {
        setCategorySkills(await findSkillsByCategory(selectedCategory, projectId));
      } catch { /* ignore */ }
    }
    if (searchQuery.trim()) {
      try {
        const results = await searchNodes(searchQuery, 50, projectId);
        setSearchResults(results.filter((n) => NODE_TYPES.includes(n.type)));
      } catch { /* ignore */ }
    }
  }, [selectedCategory, categorySkills.length, searchQuery, projectId]);

  const openCreateNode = () => {
    setEditingNode(null);
    nodeForm.resetFields();
    nodeForm.setFieldsValue({ type: 'Skill' } as NodeInput);
    setNodeModalOpen(true);
  };

  const openEditNode = (node: GraphNode) => {
    setEditingNode(node);
    nodeForm.resetFields();
    nodeForm.setFieldsValue({
      id: node.id,
      type: node.type,
      name: (node.displayName as string) || node.name,
      description: (node.description as string) ?? '',
      category: (node.category as string) ?? '',
    } as NodeInput);
    setNodeModalOpen(true);
  };

  const handleNodeSubmit = useCallback(async () => {
    try {
      const values = await nodeForm.validateFields();
      setNodeSaving(true);
      await upsertNode({ ...values, projectId });
      message.success(editingNode ? 'Node updated' : 'Node created');
      setNodeModalOpen(false);
      await refreshActiveView();
    } catch (err) {
      if (err && (err as { errorFields?: unknown }).errorFields) return; // validation error
      message.error('Save failed');
    } finally {
      setNodeSaving(false);
    }
  }, [nodeForm, projectId, editingNode, refreshActiveView]);

  const handleDeleteNode = useCallback(async (node: GraphNode) => {
    try {
      await deleteNode(node.id, projectId);
      message.success('Node deleted');
      setSearchResults((prev) => prev.filter((n) => n.id !== node.id));
      setCategorySkills((prev) => prev.filter((n) => n.id !== node.id));
    } catch {
      message.error('Delete failed');
    }
  }, [projectId]);

  const handleEdgeSubmit = useCallback(async () => {
    try {
      const values = await edgeForm.validateFields();
      setEdgeSaving(true);
      await upsertEdge({ ...values, projectId });
      message.success('Relation saved');
      setEdgeModalOpen(false);
      edgeForm.resetFields();
    } catch (err) {
      if (err && (err as { errorFields?: unknown }).errorFields) return;
      const status = (err as { response?: { status?: number } }).response?.status;
      message.error(status === 404 ? 'Both nodes must exist first' : 'Save failed');
    } finally {
      setEdgeSaving(false);
    }
  }, [edgeForm, projectId]);

  const columns = [
    {
      title: 'Name',
      dataIndex: 'displayName',
      key: 'name',
      render: (text: string, record: GraphNode) => text || record.name,
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      render: (type: string) => {
        const colors: Record<string, string> = {
          Skill: 'green', Category: 'blue', Tool: 'orange', Concept: 'purple', Parameter: 'default',
        };
        return <Tag color={colors[type] ?? 'default'}>{type}</Tag>;
      },
    },
    {
      title: 'Category',
      dataIndex: 'category',
      key: 'category',
      render: (val: unknown) => val ? <Tag>{String(val)}</Tag> : '-',
    },
    {
      title: 'Description',
      dataIndex: 'description',
      key: 'description',
      render: (val: unknown) => {
        const desc = String(val ?? '');
        return desc.length > 60 ? desc.slice(0, 60) + '...' : desc || '-';
      },
    },
    {
      title: 'Actions',
      key: 'actions',
      width: 140,
      render: (_: unknown, record: GraphNode) => (
        <Space size="small">
          <Button size="small" icon={<EditOutlined />} onClick={() => openEditNode(record)}>Edit</Button>
          <Popconfirm
            title="Delete this node?"
            description="This removes the node and all its relations."
            onConfirm={() => handleDeleteNode(record)}
            okText="Delete"
            okButtonProps={{ danger: true }}
          >
            <Button size="small" danger icon={<DeleteOutlined />} />
          </Popconfirm>
        </Space>
      ),
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>Skill Manager</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Import and manage skill definitions in the knowledge graph
      </Text>

      <Row gutter={16}>
        <Col span={12}>
          <Card
            title={<Space><UploadOutlined />Import Skills</Space>}
            style={{ marginBottom: 16 }}
          >
            <Upload.Dragger
              accept=".json,.yaml,.yml"
              showUploadList={false}
              beforeUpload={(file) => { handleUpload(file); return false; }}
              disabled={uploading || !projectId}
            >
              {uploading ? (
                <div style={{ padding: 24 }}>
                  <Spin size="large" />
                  <div style={{ marginTop: 12 }}>Importing...</div>
                </div>
              ) : (
                <div style={{ padding: 24 }}>
                  <UploadOutlined style={{ fontSize: 32, color: '#94a3b8' }} />
                  <div style={{ marginTop: 8 }}>Click or drag JSON/YAML file to import</div>
                  <Text type="secondary" style={{ fontSize: 12 }}>
                    Supports skill definitions in JSON or YAML format
                  </Text>
                </div>
              )}
            </Upload.Dragger>

            {importResult && (
              <Alert
                type="success"
                message="Import Submitted"
                description={
                  <div>
                    <div>Job: {importResult.jobId}</div>
                    <div>Status: {importResult.status}</div>
                    {importResult.message && <div style={{ marginTop: 4 }}>{importResult.message}</div>}
                  </div>
                }
                showIcon
                style={{ marginTop: 16 }}
              />
            )}
          </Card>
        </Col>

        <Col span={12}>
          <Card
            title={<Space><SearchOutlined />Search Skills</Space>}
            style={{ marginBottom: 16 }}
            extra={
              <Space>
                <Button icon={<PlusOutlined />} type="primary" onClick={openCreateNode} disabled={!projectId}>
                  New Node
                </Button>
                <Button icon={<ApartmentOutlined />} onClick={() => { edgeForm.resetFields(); setEdgeModalOpen(true); }} disabled={!projectId}>
                  New Relation
                </Button>
              </Space>
            }
          >
            <Space.Compact style={{ width: '100%', marginBottom: 16 }}>
              <Input
                placeholder="Search skills by name..."
                prefix={<SearchOutlined />}
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                onPressEnter={handleSearch}
              />
              <Button type="primary" onClick={handleSearch} loading={searching}>
                Search
              </Button>
            </Space.Compact>

            <div style={{ marginBottom: 12 }}>
              <Text type="secondary" style={{ fontSize: 12 }}>Browse by category:</Text>
              <Select
                style={{ width: '100%', marginTop: 4 }}
                placeholder="Select a category"
                allowClear
                onChange={handleCategorySelect}
                options={[
                  { value: 'reverse-engineering', label: 'Reverse Engineering' },
                  { value: 'binary-analysis', label: 'Binary Analysis' },
                  { value: 'network-analysis', label: 'Network Analysis' },
                  { value: 'forensics', label: 'Forensics' },
                  { value: 'exploitation', label: 'Exploitation' },
                  { value: 'defense', label: 'Defense' },
                  { value: 'mobile', label: 'Mobile' },
                  { value: 'web', label: 'Web' },
                ]}
              />
            </div>
          </Card>
        </Col>
      </Row>

      <Card title={<Space><AppstoreOutlined />Skills List</Space>}>
        {(searchResults.length > 0 || categorySkills.length > 0) ? (
          <Table
            dataSource={categorySkills.length > 0 ? categorySkills : searchResults}
            columns={columns}
            rowKey="id"
            size="small"
            loading={categoryLoading}
            pagination={{ pageSize: 15 }}
          />
        ) : (
          <Empty description="Search or browse by category to view skills" image={Empty.PRESENTED_IMAGE_SIMPLE} />
        )}
      </Card>

      {/* Node create/edit modal */}
      <Modal
        title={editingNode ? 'Edit Node' : 'Create Node'}
        open={nodeModalOpen}
        onOk={handleNodeSubmit}
        confirmLoading={nodeSaving}
        onCancel={() => setNodeModalOpen(false)}
        okText={editingNode ? 'Save' : 'Create'}
        destroyOnClose
      >
        <Form form={nodeForm} layout="vertical" preserve={false}>
          <Form.Item
            name="id"
            label="Node ID"
            rules={[{ required: true, message: 'Node ID is required' }]}
            tooltip="Unique id, e.g. Skill:skill:frida-basics"
          >
            <Input placeholder="Skill:skill:frida-basics" disabled={!!editingNode} />
          </Form.Item>
          <Form.Item
            name="type"
            label="Type"
            rules={[{ required: true, message: 'Type is required' }]}
          >
            <Select options={NODE_TYPES.map((t) => ({ value: t, label: t }))} />
          </Form.Item>
          <Form.Item
            name="name"
            label="Name"
            rules={[{ required: true, message: 'Name is required' }]}
          >
            <Input placeholder="Human-readable name" />
          </Form.Item>
          <Form.Item name="category" label="Category">
            <Input placeholder="Category id (optional)" />
          </Form.Item>
          <Form.Item name="description" label="Description">
            <Input.TextArea rows={3} placeholder="Description (optional)" />
          </Form.Item>
        </Form>
      </Modal>

      {/* Relation create modal */}
      <Modal
        title="Create Relation"
        open={edgeModalOpen}
        onOk={handleEdgeSubmit}
        confirmLoading={edgeSaving}
        onCancel={() => setEdgeModalOpen(false)}
        okText="Create"
        destroyOnClose
      >
        <Form form={edgeForm} layout="vertical" preserve={false}>
          <Form.Item
            name="sourceId"
            label="Source Node ID"
            rules={[{ required: true, message: 'Source id is required' }]}
          >
            <Input placeholder="Skill:skill:unpacking" />
          </Form.Item>
          <Form.Item
            name="targetId"
            label="Target Node ID"
            rules={[{ required: true, message: 'Target id is required' }]}
          >
            <Input placeholder="Skill:skill:dynamic-frida" />
          </Form.Item>
          <Form.Item
            name="type"
            label="Relation Type"
            rules={[{ required: true, message: 'Relation type is required' }]}
          >
            <Select options={EDGE_TYPES.map((t) => ({ value: t, label: t }))} placeholder="DEPENDS_ON" />
          </Form.Item>
          <Form.Item name="strength" label="Strength" tooltip="weak/medium/strong or a number 0..1">
            <Input placeholder="strong (or 0.8)" />
          </Form.Item>
          <Form.Item name="description" label="Description">
            <Input.TextArea rows={2} placeholder="Description (optional)" />
          </Form.Item>
        </Form>
        <Alert
          type="info"
          showIcon
          message="Both nodes must already exist. Create the nodes first, then link them."
          style={{ marginTop: 8 }}
        />
      </Modal>
    </div>
  );
};

export default SkillManager;
