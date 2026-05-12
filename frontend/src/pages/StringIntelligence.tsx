import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Typography, Spin, Select } from 'antd';
import { analyzeStringIntelligence } from '../services/api';

const { Title } = Typography;

const CATEGORY_COLORS: Record<string, string> = {
  url: 'blue', ip_address: 'cyan', file_path: 'geekblue', base64: 'orange',
  hex_encoded: 'volcano', credential: 'red', config_key: 'purple', class_name: 'green',
  email: 'magenta', config_file: 'gold', long_text: 'default', general: 'default',
};

const StringIntelligence: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);
  const [filter, setFilter] = useState<string | undefined>(undefined);

  useEffect(() => {
    setLoading(true);
    analyzeStringIntelligence(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const strings = ((data?.strings as Array<Record<string, unknown>>) || [])
    .filter(s => !filter || s.category === filter);

  return (
    <div>
      <Title level={3}>String Intelligence</Title>
      <Card style={{ marginBottom: 16 }}>
        <Select
          placeholder="Filter by category"
          allowClear
          style={{ width: 200 }}
          value={filter}
          onChange={setFilter}
          options={[
            { value: 'url', label: 'URL' },
            { value: 'ip_address', label: 'IP Address' },
            { value: 'credential', label: 'Credential' },
            { value: 'base64', label: 'Base64' },
            { value: 'hex_encoded', label: 'Hex Encoded' },
            { value: 'file_path', label: 'File Path' },
            { value: 'config_key', label: 'Config Key' },
            { value: 'class_name', label: 'Class Name' },
          ]}
        />
      </Card>
      <Card title="Classified Strings">
        <Table dataSource={strings} columns={[
          { title: 'Value', dataIndex: 'value', key: 'val', ellipsis: true, width: '50%' },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag color={CATEGORY_COLORS[v] || 'default'}>{v}</Tag> },
          { title: 'Risk', dataIndex: 'risk', key: 'risk',
            render: (v: string) => <Tag color={v === 'critical' ? 'red' : v === 'high' ? 'orange' : v === 'medium' ? 'gold' : 'green'}>{v}</Tag> },
        ]} rowKey="nodeId" pagination={{ pageSize: 20 }} size="small" />
      </Card>
    </div>
  );
};

export default StringIntelligence;
