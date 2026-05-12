import React, { useState, useEffect } from 'react';
import { Drawer, Descriptions, Tag, Typography, Divider, Space, Input, Button, message } from 'antd';
import { EditOutlined, SaveOutlined, PlusOutlined } from '@ant-design/icons';
import type { GraphNode } from '../types';
import { renameNode, annotateNode } from '../services/api';

const { Text, Paragraph } = Typography;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'cyan',
  native: 'orange',
  external: 'default',
};

interface Props {
  node: GraphNode | null;
  open: boolean;
  onClose: () => void;
  onRenamed?: () => void;
}

function formatDescriptor(desc: string): string {
  return desc
    .replace(/^\[/, '[]')
    .replace(/^L(.+);$/, '$1')
    .replace(/\//g, '.')
    .replace(/\$/g, '.');
}

function AccessFlags({ flags }: { flags: string }) {
  const list = flags.split(',').map((f) => f.trim()).filter(Boolean);
  const colorMap: Record<string, string> = {
    public: 'green', private: 'red', protected: 'orange',
    static: 'blue', final: 'purple', abstract: 'cyan',
    native: 'volcano', synchronized: 'gold',
    interface: 'geekblue', synthetic: 'lime',
  };
  return (
    <Space wrap size={4}>
      {list.map((flag) => (
        <Tag key={flag} color={colorMap[flag] ?? 'default'} style={{ fontSize: 11 }}>{flag}</Tag>
      ))}
    </Space>
  );
}

function ClassSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.descriptor && (
        <Descriptions.Item label="Descriptor">
          <Text code copyable style={{ fontSize: 11 }}>{String(node.descriptor)}</Text>
        </Descriptions.Item>
      )}
      {node.superDescriptor && (
        <Descriptions.Item label="Extends">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.superDescriptor))}</Text>
        </Descriptions.Item>
      )}
      {node.interfaceDescriptors && (
        <Descriptions.Item label="Implements">
          <Paragraph style={{ margin: 0, fontSize: 12 }}>
            {(node.interfaceDescriptors as string[]).map((d) => formatDescriptor(d)).join(', ')}
          </Paragraph>
        </Descriptions.Item>
      )}
      {node.accessFlags && (
        <Descriptions.Item label="Access"><AccessFlags flags={String(node.accessFlags)} /></Descriptions.Item>
      )}
    </>
  );
}

function MethodSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.classDescriptor && (
        <Descriptions.Item label="Class">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.classDescriptor))}</Text>
        </Descriptions.Item>
      )}
      {node.signature && (
        <Descriptions.Item label="Signature">
          <Text code copyable style={{ fontSize: 11, wordBreak: 'break-all' }}>{String(node.signature)}</Text>
        </Descriptions.Item>
      )}
      {node.returnType && (
        <Descriptions.Item label="Return Type">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.returnType))}</Text>
        </Descriptions.Item>
      )}
      {node.accessFlags && (
        <Descriptions.Item label="Access"><AccessFlags flags={String(node.accessFlags)} /></Descriptions.Item>
      )}
      <Descriptions.Item label="Native">{String(node.isNative ?? false)}</Descriptions.Item>
      <Descriptions.Item label="Abstract">{String(node.isAbstract ?? false)}</Descriptions.Item>
    </>
  );
}

function FieldSection({ node }: { node: GraphNode }) {
  return (
    <>
      {node.classDescriptor && (
        <Descriptions.Item label="Class">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.classDescriptor))}</Text>
        </Descriptions.Item>
      )}
      {node.fieldType && (
        <Descriptions.Item label="Field Type">
          <Text code style={{ fontSize: 12 }}>{formatDescriptor(String(node.fieldType))}</Text>
        </Descriptions.Item>
      )}
      {node.accessFlags && (
        <Descriptions.Item label="Access"><AccessFlags flags={String(node.accessFlags)} /></Descriptions.Item>
      )}
    </>
  );
}

const NodeDetail: React.FC<Props> = ({ node, open, onClose, onRenamed }) => {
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
      await renameNode(node.id, displayNameValue.trim());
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
      await annotateNode(node.id, annotationKey.trim(), annotationValue.trim());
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

        {node.type === 'SmaliClass' && <ClassSection node={node} />}
        {node.type === 'SmaliMethod' && <MethodSection node={node} />}
        {node.type === 'SmaliField' && <FieldSection node={node} />}
      </Descriptions>

      {node.type !== 'SmaliClass' && node.type !== 'SmaliMethod' && node.type !== 'SmaliField' && (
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
