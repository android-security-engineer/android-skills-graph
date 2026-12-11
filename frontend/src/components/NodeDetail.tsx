import React, { useState, useEffect } from 'react';
import { Drawer, Descriptions, Tag, Typography, Divider, Space, Input, Button, message } from 'antd';
import { EditOutlined, SaveOutlined, PlusOutlined } from '@ant-design/icons';
import type { GraphNode } from '../types';
import { renameNode, annotateNode } from '../services/api';

const { Text, Paragraph } = Typography;

const layerColors: Record<string, string> = {
  skill: 'green',
  category: 'blue',
  tool: 'orange',
  concept: 'purple',
  parameter: 'default',
};

const difficultyColors: Record<string, string> = {
  beginner: 'green',
  intermediate: 'blue',
  advanced: 'orange',
  expert: 'red',
};

interface Props {
  node: GraphNode | null;
  open: boolean;
  onClose: () => void;
  onRenamed?: () => void;
  projectId?: string;
}

function SkillSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.description && (
        <Descriptions.Item label="Description">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>{String(node.description)}</Paragraph>
        </Descriptions.Item>
      )}
      {node.category && (
        <Descriptions.Item label="Category">
          <Tag color="blue">{String(node.category)}</Tag>
        </Descriptions.Item>
      )}
      {node.difficulty && (
        <Descriptions.Item label="Difficulty">
          <Tag color={difficultyColors[String(node.difficulty)] ?? 'default'}>{String(node.difficulty)}</Tag>
        </Descriptions.Item>
      )}
      {node.tags && (
        <Descriptions.Item label="Tags">
          <Space wrap size={4}>
            {(node.tags as string[]).map((tag) => (
              <Tag key={tag} style={{ fontSize: 11 }}>{tag}</Tag>
            ))}
          </Space>
        </Descriptions.Item>
      )}
      {node.version && (
        <Descriptions.Item label="Version">
          <Text code style={{ fontSize: 12 }}>{String(node.version)}</Text>
        </Descriptions.Item>
      )}
      {node.author && (
        <Descriptions.Item label="Author">
          <Text style={{ fontSize: 12 }}>{String(node.author)}</Text>
        </Descriptions.Item>
      )}
    </>
  );
}

function CategorySection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.description && (
        <Descriptions.Item label="Description">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>{String(node.description)}</Paragraph>
        </Descriptions.Item>
      )}
      {node.parentCategory && (
        <Descriptions.Item label="Parent Category">
          <Tag color="blue">{String(node.parentCategory)}</Tag>
        </Descriptions.Item>
      )}
      {node.skillCount && (
        <Descriptions.Item label="Skill Count">
          <Text strong>{String(node.skillCount)}</Text>
        </Descriptions.Item>
      )}
    </>
  );
}

function ToolSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.description && (
        <Descriptions.Item label="Description">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>{String(node.description)}</Paragraph>
        </Descriptions.Item>
      )}
      {node.version && (
        <Descriptions.Item label="Version">
          <Text code style={{ fontSize: 12 }}>{String(node.version)}</Text>
        </Descriptions.Item>
      )}
      {node.url && (
        <Descriptions.Item label="URL">
          <Typography.Link href={String(node.url)} target="_blank" style={{ fontSize: 12 }}>{String(node.url)}</Typography.Link>
        </Descriptions.Item>
      )}
      {node.category && (
        <Descriptions.Item label="Category">
          <Tag color="blue">{String(node.category)}</Tag>
        </Descriptions.Item>
      )}
    </>
  );
}

function ConceptSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.description && (
        <Descriptions.Item label="Description">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>{String(node.description)}</Paragraph>
        </Descriptions.Item>
      )}
      {node.domain && (
        <Descriptions.Item label="Domain">
          <Tag color="purple">{String(node.domain)}</Tag>
        </Descriptions.Item>
      )}
      {node.relatedConcepts && (
        <Descriptions.Item label="Related Concepts">
          <Space wrap size={4}>
            {(node.relatedConcepts as string[]).map((c) => (
              <Tag key={c} color="geekblue" style={{ fontSize: 11 }}>{c}</Tag>
            ))}
          </Space>
        </Descriptions.Item>
      )}
    </>
  );
}

function ParameterSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.description && (
        <Descriptions.Item label="Description">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>{String(node.description)}</Paragraph>
        </Descriptions.Item>
      )}
      {node.paramType && (
        <Descriptions.Item label="Parameter Type">
          <Tag>{String(node.paramType)}</Tag>
        </Descriptions.Item>
      )}
      {node.required !== undefined && (
        <Descriptions.Item label="Required">
          <Tag color={node.required ? 'red' : 'default'}>{String(node.required)}</Tag>
        </Descriptions.Item>
      )}
      {node.defaultValue && (
        <Descriptions.Item label="Default Value">
          <Text code style={{ fontSize: 12 }}>{String(node.defaultValue)}</Text>
        </Descriptions.Item>
      )}
    </>
  );
}

const NodeDetail: React.FC<Props> = ({ node, open, onClose, onRenamed, projectId }) => {
  const [editingName, setEditingName] = useState(false);
  const [displayNameValue, setDisplayNameValue] = useState('');
  const [saving, setSaving] = useState(false);
  const [annotationKey, setAnnotationKey] = useState('');
  const [annotationValue, setAnnotationValue] = useState('');

  useEffect(() => {
    if (node) {
      setEditingName(false);
      setDisplayNameValue(node.displayName ?? node.name ?? '');
    }
  }, [node]);

  if (!node) return null;

  const effectiveName = node.displayName || node.name || node.id;
  const shortTitle = effectiveName.includes('/') ? effectiveName.split('/').pop() || effectiveName : effectiveName;
  const hasCustomName = node.displayName && node.displayName !== node.name;

  const handleSaveName = async () => {
    if (!displayNameValue.trim()) return;
    setSaving(true);
    try {
      await renameNode(node.id, displayNameValue.trim(), projectId);
      message.success('Renamed successfully');
      setEditingName(false);
      onRenamed?.();
    } catch {
      message.error('Rename failed');
    } finally {
      setSaving(false);
    }
  };

  const handleAddAnnotation = async () => {
    if (!annotationKey.trim() || !annotationValue.trim()) return;
    setSaving(true);
    try {
      await annotateNode(node.id, annotationKey.trim(), annotationValue.trim(), projectId);
      message.success('Annotation added');
      setAnnotationKey('');
      setAnnotationValue('');
      onRenamed?.();
    } catch {
      message.error('Annotation failed');
    } finally {
      setSaving(false);
    }
  };

  const annotations = Object.entries(node)
    .filter(([key]) => key.startsWith('annotation_'))
    .map(([key, value]) => [key.replace('annotation_', ''), String(value)] as [string, string]);

  return (
    <Drawer
      title={
        <Space>
          <Tag color={layerColors[node.layer] ?? 'default'}>{node.layer}</Tag>
          <span style={{ color: '#1e293b', fontWeight: 600 }}>{shortTitle}</span>
          <Tag color="blue">{node.type}</Tag>
          {hasCustomName && <Tag color="green">renamed</Tag>}
        </Space>
      }
      placement="right"
      onClose={onClose}
      open={open}
      width={440}
    >
      <div style={{ marginBottom: 16 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 4 }}>
          <Text type="secondary" style={{ fontSize: 12, minWidth: 80 }}>Display Name:</Text>
          {editingName ? (
            <Space.Compact style={{ flex: 1 }}>
              <Input
                value={displayNameValue}
                onChange={(e) => setDisplayNameValue(e.target.value)}
                onPressEnter={handleSaveName}
                style={{ fontSize: 13 }}
                autoFocus
              />
              <Button type="primary" icon={<SaveOutlined />} onClick={handleSaveName} loading={saving} />
            </Space.Compact>
          ) : (
            <Space>
              <Text strong style={{ fontSize: 13 }}>{effectiveName}</Text>
              <Button type="text" size="small" icon={<EditOutlined />} onClick={() => setEditingName(true)} />
            </Space>
          )}
        </div>
        {hasCustomName && (
          <Text type="secondary" style={{ fontSize: 11 }}>Original: {node.name}</Text>
        )}
      </div>

      <Descriptions column={1} size="small" bordered>
        <Descriptions.Item label="Full ID">
          <Text copyable style={{ fontSize: 11, wordBreak: 'break-all' }}>{node.id}</Text>
        </Descriptions.Item>

        {node.type === 'Skill' && <SkillSection node={node} />}
        {node.type === 'Category' && <CategorySection node={node} />}
        {node.type === 'Tool' && <ToolSection node={node} />}
        {node.type === 'Concept' && <ConceptSection node={node} />}
        {node.type === 'Parameter' && <ParameterSection node={node} />}
      </Descriptions>

      {!['Skill', 'Category', 'Tool', 'Concept', 'Parameter'].includes(node.type) && (
        <>
          <Divider titlePlacement="left" style={{ fontSize: 13 }}>All Properties</Divider>
          <Descriptions column={1} size="small" bordered>
            {Object.entries(node)
              .filter(([key]) => !['id', 'type', 'layer', 'name', 'displayName'].includes(key) && !key.startsWith('annotation_'))
              .map(([key, value]) => (
                <Descriptions.Item key={key} label={key}>
                  <Text style={{ fontSize: 12 }}>{String(value)}</Text>
                </Descriptions.Item>
              ))}
          </Descriptions>
        </>
      )}

      <Divider titlePlacement="left" style={{ fontSize: 13 }}>Annotations</Divider>

      {annotations.length > 0 && (
        <Descriptions column={1} size="small" bordered style={{ marginBottom: 12 }}>
          {annotations.map(([key, value]) => (
            <Descriptions.Item key={key} label={key}>
              <Text style={{ fontSize: 12 }}>{value}</Text>
            </Descriptions.Item>
          ))}
        </Descriptions>
      )}

      <Space.Compact style={{ width: '100%' }}>
        <Input
          placeholder="Key"
          value={annotationKey}
          onChange={(e) => setAnnotationKey(e.target.value)}
          style={{ width: '30%' }}
        />
        <Input
          placeholder="Value"
          value={annotationValue}
          onChange={(e) => setAnnotationValue(e.target.value)}
          style={{ flex: 1 }}
        />
        <Button
          type="primary"
          icon={<PlusOutlined />}
          onClick={handleAddAnnotation}
          loading={saving}
          disabled={!annotationKey.trim() || !annotationValue.trim()}
        >
          Add
        </Button>
      </Space.Compact>
    </Drawer>
  );
};

export default NodeDetail;
