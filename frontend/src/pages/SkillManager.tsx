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
} from 'antd';
import {
  UploadOutlined,
  SearchOutlined,
  AppstoreOutlined,
  FileTextOutlined,
} from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { importSkills, searchNodes, findSkillsByCategory } from '../services/api';
import type { GraphNode, ImportSkillsResult } from '../types';

const { Title, Text } = Typography;

const SkillManager: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [uploading, setUploading] = useState(false);
  const [importResult, setImportResult] = useState<ImportSkillsResult | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [searching, setSearching] = useState(false);
  const [selectedCategory, setSelectedCategory] = useState<string | undefined>(undefined);
  const [categorySkills, setCategorySkills] = useState<GraphNode[]>([]);
  const [categoryLoading, setCategoryLoading] = useState(false);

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
      message.success(`Imported ${result.totalImported} items successfully`);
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
        ['Skill', 'Category', 'Tool', 'Concept', 'Parameter'].includes(n.type)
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
                message="Import Complete"
                description={
                  <div>
                    <div>Total imported: {importResult.totalImported}</div>
                    <div>Skills: {importResult.skillsCreated} | Categories: {importResult.categoriesCreated} | Tools: {importResult.toolsCreated}</div>
                    <div>Edges created: {importResult.edgesCreated}</div>
                    {importResult.summary && <div style={{ marginTop: 4 }}>{importResult.summary}</div>}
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
            pagination={{ pageSize: 15 }}
          />
        ) : (
          <Empty description="Search or browse by category to view skills" image={Empty.PRESENTED_IMAGE_SIMPLE} />
        )}
      </Card>
    </div>
  );
};

export default SkillManager;
