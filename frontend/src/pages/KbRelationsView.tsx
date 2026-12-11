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
  Popconfirm,
  message,
  Card,
  Empty,
  Spin,
} from 'antd';
import { LinkOutlined, ReloadOutlined, PlusOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import {
  listProjects,
  listKnowledgeBaseRelations,
  linkKnowledgeBases,
  unlinkKnowledgeBases,
} from '../services/api';
import type { KnowledgeBaseRelation, Project } from '../types';

const { Title, Text } = Typography;

const RELATION_TYPES = [
  'RELATES_TO',
  'SHARES_CONCEPTS',
  'EXTENDS',
  'CONFLICTS_WITH',
  'COMPLEMENTS',
  'DERIVED_FROM',
];

const KbRelationsView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [relations, setRelations] = useState<KnowledgeBaseRelation[]>([]);
  const [projects, setProjects] = useState<Project[]>([]);
  const [loading, setLoading] = useState(false);
  const [modalOpen, setModalOpen] = useState(false);
  const [form] = Form.useForm();

  const load = useCallback(async () => {
    if (!projectId) return;
    setLoading(true);
    try {
      const [rels, projs] = await Promise.all([
        listKnowledgeBaseRelations(projectId),
        listProjects(),
      ]);
      setRelations(rels ?? []);
      setProjects(projs ?? []);
    } catch {
      setRelations([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    load();
  }, [load]);

  const handleLink = async (values: { target: string; type: string; description?: string }) => {
    if (!projectId) return;
    try {
      await linkKnowledgeBases(projectId, values.target, values.type, values.description);
      message.success('Knowledge base linked');
      setModalOpen(false);
      form.resetFields();
      load();
    } catch {
      message.error('Failed to link knowledge bases');
    }
  };

  const handleUnlink = async (target: string, type?: string) => {
    if (!projectId) return;
    try {
      await unlinkKnowledgeBases(projectId, target, type);
      message.success('Relation removed');
      load();
    } catch {
      message.error('Failed to remove relation');
    }
  };

  const targetOptions = projects
    .filter((p) => p.id !== projectId)
    .map((p) => ({ value: p.id, label: `${p.name} (${p.id})` }));

  const columns = [
    {
      title: 'Target Knowledge Base',
      dataIndex: 'target',
      key: 'target',
      width: 200,
      render: (text: string) => {
        const p = projects.find((x) => x.id === text);
        return (
          <Space size={4}>
            <LinkOutlined style={{ color: '#2563eb' }} />
            <Text strong style={{ fontSize: 13 }}>{text}</Text>
            {p && <Tag color="blue" style={{ fontSize: 10 }}>{p.name}</Tag>}
          </Space>
        );
      },
    },
    {
      title: 'Relation Type',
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
      key: 'actions',
      width: 90,
      align: 'right' as const,
      render: (_: unknown, record: KnowledgeBaseRelation) => (
        <Popconfirm
          title={`Unlink ${record.target}?`}
          onConfirm={() => handleUnlink(String(record.target), record.type)}
        >
          <Button type="link" size="small" danger>Unlink</Button>
        </Popconfirm>
      ),
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <LinkOutlined /> KB Relations
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -8 }}>
        Manage :Project → :Project relationships between knowledge bases — hub-level links
        stored as native typed edges (:RELATES_TO, :EXTENDS, ...).
      </Text>

      <Card style={{ marginBottom: 16, border: '1px solid #e2e8f0', borderRadius: 8 }}>
        <Space wrap style={{ width: '100%', justifyContent: 'space-between' }}>
          <Space wrap>
            <Tag color="blue">{relations.length} outgoing relation(s)</Tag>
            <Text type="secondary" style={{ fontSize: 12 }}>
              from <Text strong>{projectId}</Text> to other knowledge bases
            </Text>
          </Space>
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setModalOpen(true)}>
            Link Knowledge Base
          </Button>
        </Space>
      </Card>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 60 }}><Spin size="large" /></div>
      ) : relations.length > 0 ? (
        <Table
          dataSource={relations}
          columns={columns}
          rowKey={(r) => `${r.target}|${r.type ?? 'RELATES_TO'}`}
          size="small"
          pagination={false}
        />
      ) : (
        <Empty description="No KB relations yet — link this knowledge base to another one.">
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setModalOpen(true)}>
            Link Knowledge Base
          </Button>
        </Empty>
      )}

      <Modal
        title="Link another knowledge base"
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        onOk={() => form.submit()}
        okText="Link"
      >
        <Form form={form} layout="vertical" onFinish={handleLink}>
          <Form.Item name="target" label="Target Knowledge Base" rules={[{ required: true, message: 'Pick a target KB' }]}>
            <Select
              showSearch
              optionFilterProp="label"
              placeholder="Select target project"
              options={targetOptions}
            />
          </Form.Item>
          <Form.Item name="type" label="Relation Type" initialValue="RELATES_TO">
            <Select options={RELATION_TYPES.map((t) => ({ value: t, label: t }))} />
          </Form.Item>
          <Form.Item name="description" label="Description">
            <Input.TextArea rows={2} placeholder="What is the relationship?" />
          </Form.Item>
        </Form>
      </Modal>

      <Button icon={<ReloadOutlined />} onClick={load} loading={loading} style={{ marginTop: 16 }}>
        Refresh
      </Button>
    </div>
  );
};

export default KbRelationsView;
