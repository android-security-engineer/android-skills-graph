import React, { useEffect, useState } from 'react';
import {
  Col, Row, Typography, Empty, Spin, Button, Table, Space,
  Segmented, Tooltip, Tag, Progress,
} from 'antd';
import {
  PlusOutlined,
  NodeIndexOutlined,
  ClockCircleOutlined,
  FileZipOutlined,
  AppstoreOutlined,
  UnorderedListOutlined,
  DeleteOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { ProjectListProvider, useProjectList } from '../contexts/ProjectContext';
import { getUserPreference, setUserPreference } from '../utils/storage';
import { deleteProject } from '../services/api';
import ProjectCard from '../components/ProjectCard';
import type { ViewMode, Project } from '../types';

const { Title } = Typography;

const LAYER_COLORS: Record<string, string> = {
  dex: 'blue',
  native: 'purple',
  manifest: 'green',
  smali: 'blue',
  external: 'default',
};

function relativeTime(iso: string): string {
  try {
    const diff = Date.now() - new Date(iso).getTime();
    const mins = Math.floor(diff / 60000);
    if (mins < 1) return 'just now';
    if (mins < 60) return `${mins}m ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours}h ago`;
    const days = Math.floor(hours / 24);
    if (days < 30) return `${days}d ago`;
    const months = Math.floor(days / 30);
    return `${months}mo ago`;
  } catch {
    return iso;
  }
}

const ProjectGrid: React.FC = () => {
  const { projects, refreshProjects, loading, error } = useProjectList();
  const navigate = useNavigate();
  const [viewMode, setViewMode] = useState<ViewMode>('card');

  useEffect(() => {
    refreshProjects();
    getUserPreference<ViewMode>('projectListView', 'card').then(setViewMode);
  }, [refreshProjects]);

  const handleViewChange = async (mode: string) => {
    const m = mode as ViewMode;
    setViewMode(m);
    await setUserPreference('projectListView', m);
  };

  const handleDelete = async (e: React.MouseEvent, projectId: string) => {
    e.stopPropagation();
    await deleteProject(projectId);
    refreshProjects();
  };

  const handleCardClick = (projectId: string) => {
    navigate(`/projects/${projectId}`);
  };

  if (loading) {
    return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;
  }

  if (error) {
    return (
      <div style={{ textAlign: 'center', padding: 80 }}>
        <Empty
          description={<span style={{ color: '#ef4444' }}>Failed to load projects: {error}</span>}
        >
          <Button type="primary" onClick={() => refreshProjects()}>Retry</Button>
        </Empty>
      </div>
    );
  }

  const toolbar = (
    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 24 }}>
      <Title level={3} style={{ margin: 0, color: '#1e293b' }}>Projects</Title>
      <Space>
        <Segmented
          value={viewMode}
          onChange={handleViewChange}
          options={[
            { value: 'card', icon: <AppstoreOutlined /> },
            { value: 'list', icon: <UnorderedListOutlined /> },
          ]}
        />
        <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/projects/new/upload')}>
          New Project
        </Button>
      </Space>
    </div>
  );

  if (projects.length === 0) {
    return (
      <div>
        {toolbar}
        <div style={{ textAlign: 'center', padding: 80 }}>
          <Empty
            image={Empty.PRESENTED_IMAGE_SIMPLE}
            description={<span style={{ color: '#64748b' }}>No projects yet</span>}
          >
            <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/projects/new/upload')}>
              Upload APK to Create Project
            </Button>
          </Empty>
        </div>
      </div>
    );
  }

  if (viewMode === 'list') {
    const columns = [
      {
        title: 'Project',
        dataIndex: 'name',
        key: 'name',
        render: (text: string, record: Project) => (
          <a onClick={() => handleCardClick(record.id)} style={{ fontWeight: 600, color: '#2563eb', fontSize: 14 }}>{text}</a>
        ),
      },
      {
        title: 'APK',
        dataIndex: 'apkName',
        key: 'apkName',
        width: 200,
        render: (text: string) => (
          <span style={{ fontSize: 12, color: '#64748b', display: 'flex', alignItems: 'center', gap: 4 }}>
            <FileZipOutlined style={{ fontSize: 11 }} /> {text || 'N/A'}
          </span>
        ),
      },
      {
        title: 'Code Nodes',
        dataIndex: 'nodeCount',
        key: 'nodeCount',
        width: 90,
        sorter: (a: Project, b: Project) => (a.nodeCount ?? 0) - (b.nodeCount ?? 0),
        render: (v: number) => <Tag color="blue" style={{ fontSize: 12, borderRadius: 4 }}>{v ?? 0}</Tag>,
      },
      {
        title: 'Links',
        dataIndex: 'edgeCount',
        key: 'edgeCount',
        width: 90,
        sorter: (a: Project, b: Project) => (a.edgeCount ?? 0) - (b.edgeCount ?? 0),
        render: (v: number) => <Tag color="cyan" style={{ fontSize: 12, borderRadius: 4 }}>{v ?? 0}</Tag>,
      },
      {
        title: 'Layers',
        key: 'layers',
        width: 180,
        render: (_: unknown, record: Project) => (
          <Space size={4}>
            {(record.layers ?? []).map((l) => (
              <Tag key={l} color={LAYER_COLORS[l] || 'default'} style={{ fontSize: 10, margin: 0, borderRadius: 4, textTransform: 'uppercase' }}>{l}</Tag>
            ))}
          </Space>
        ),
      },
      {
        title: 'Types',
        key: 'types',
        width: 120,
        render: (_: unknown, record: Project) => {
          const types = (record.nodesByType ?? []).slice(0, 3);
          const total = (record.nodesByType ?? []).reduce((s, t) => s + t.count, 0) || 1;
          return (
            <Tooltip title={types.map((t) => `${t.type}: ${t.count}`).join('\n')}>
              <Progress
                percent={100}
                success={{ percent: types.length > 0 ? Math.round((types[0].count / total) * 100) : 0 }}
                size="small"
                format={() => `${(record.nodesByType ?? []).length} types`}
                strokeColor="#8b5cf6"
              />
            </Tooltip>
          );
        },
      },
      {
        title: 'Created',
        dataIndex: 'createdAt',
        key: 'createdAt',
        width: 120,
        sorter: (a: Project, b: Project) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime(),
        render: (text: string) => (
          <Tooltip title={new Date(text).toLocaleString()}>
            <span style={{ fontSize: 12, color: '#64748b', display: 'flex', alignItems: 'center', gap: 4 }}>
              <ClockCircleOutlined style={{ fontSize: 11 }} />
              {relativeTime(text)}
            </span>
          </Tooltip>
        ),
      },
      {
        title: '',
        key: 'actions',
        width: 48,
        render: (_: unknown, record: Project) => (
          <Button
            type="text"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={(e) => handleDelete(e, record.id)}
          />
        ),
      },
    ];

    return (
      <div>
        {toolbar}
        <Table
          dataSource={projects}
          columns={columns}
          rowKey="id"
          size="middle"
          onRow={(record) => ({
            onClick: () => handleCardClick(record.id),
            style: { cursor: 'pointer' },
          })}
          pagination={false}
        />
      </div>
    );
  }

  return (
    <div>
      {toolbar}
      <Row gutter={[16, 16]}>
        {projects.map((project) => (
          <Col key={project.id} xs={24} sm={12} md={8} lg={6}>
            <ProjectCard
              project={project}
              onClick={() => handleCardClick(project.id)}
              onDelete={(e) => handleDelete(e, project.id)}
            />
          </Col>
        ))}
      </Row>
    </div>
  );
};

const ProjectList: React.FC = () => (
  <ProjectListProvider>
    <ProjectGrid />
  </ProjectListProvider>
);

export default ProjectList;
