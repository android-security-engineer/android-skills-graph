import React, { useEffect, useState, useCallback } from 'react';
import { Layout, Menu, Typography, Space, Spin, Tag, Empty, Button, Breadcrumb } from 'antd';
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
  SwapRightOutlined,
  SwapOutlined,
  SearchOutlined,
  BugOutlined,
  SafetyOutlined,
  RocketOutlined,
  AppstoreOutlined,
  NodeIndexOutlined,
  LockOutlined,
  GlobalOutlined,
  BranchesOutlined,
  EyeInvisibleOutlined,
  DeleteOutlined,
  ShieldOutlined,
  AlertOutlined,
  FileSearchOutlined,
  SettingOutlined,
  KeyOutlined,
  CopyOutlined,
  ClockCircleOutlined,
  SafetyCertificateOutlined,
  FileSearchOutlined,
  ApiOutlined,
} from '@ant-design/icons';
import { Outlet, useNavigate, useParams, useLocation } from 'react-router-dom';
import type { Project } from '../types';
import { getProject } from '../services/api';

const { Header, Sider, Content } = Layout;

const topNavItems = [
  { key: '/', icon: <HomeOutlined />, label: 'Home' },
  { key: '/projects', icon: <FolderOutlined />, label: 'Projects' },
  { key: '/about', icon: <InfoCircleOutlined />, label: 'About' },
];

const ProjectLayout: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const [project, setProject] = useState<Project | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);

  const loadProject = useCallback(async () => {
    if (!projectId) return;
    setLoading(true);
    setLoadError(false);
    try {
      const data = await getProject(projectId);
      setProject(data);
    } catch {
      setLoadError(true);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadProject();
  }, [loadProject]);

  const basePath = `/projects/${projectId}`;
  const sideMenuItems = [
    { type: 'group' as const, label: 'Overview', key: 'grp-overview',
      children: [
        { key: basePath, icon: <DashboardOutlined />, label: 'Dashboard' },
      ],
    },
    { type: 'group' as const, label: 'Analysis', key: 'grp-analysis',
      children: [
        { key: `${basePath}/security`, icon: <SafetyOutlined />, label: 'Security' },
        { key: `${basePath}/entrypoints`, icon: <RocketOutlined />, label: 'Entry Points' },
        { key: `${basePath}/frameworks`, icon: <AppstoreOutlined />, label: 'Frameworks' },
        { key: `${basePath}/analysis`, icon: <NodeIndexOutlined />, label: 'Deep Analysis' },
        { key: `${basePath}/crypto`, icon: <LockOutlined />, label: 'Crypto Chains' },
        { key: `${basePath}/network`, icon: <GlobalOutlined />, label: 'Network' },
        { key: `${basePath}/taint`, icon: <BranchesOutlined />, label: 'Taint Analysis' },
        { key: `${basePath}/hierarchy`, icon: <ApartmentOutlined />, label: 'Hierarchy' },
        { key: `${basePath}/anti-re`, icon: <ShieldOutlined />, label: 'Anti-RE' },
        { key: `${basePath}/attack-surface`, icon: <AlertOutlined />, label: 'Attack Surface' },
        { key: `${basePath}/malware`, icon: <BugOutlined />, label: 'Malware Scan' },
        { key: `${basePath}/config-security`, icon: <SettingOutlined />, label: 'Config Audit' },
        { key: `${basePath}/secrets`, icon: <KeyOutlined />, label: 'Secrets' },
        { key: `${basePath}/similarity`, icon: <CopyOutlined />, label: 'Similarity' },
        { key: `${basePath}/background`, icon: <ClockCircleOutlined />, label: 'Background' },
        { key: `${basePath}/permissions-flow`, icon: <SafetyCertificateOutlined />, label: 'Perm Flow' },
        { key: `${basePath}/resource-refs`, icon: <FileSearchOutlined />, label: 'Resources' },
        { key: `${basePath}/jni-interaction`, icon: <ApiOutlined />, label: 'JNI' },
      ],
    },
    { type: 'group' as const, label: 'Explorer', key: 'grp-explorer',
      children: [
        { key: `${basePath}/graph`, icon: <ApartmentOutlined />, label: 'Call Graph' },
        { key: `${basePath}/chain`, icon: <SwapRightOutlined />, label: 'Chain Trace' },
        { key: `${basePath}/strings`, icon: <SearchOutlined />, label: 'Strings' },
        { key: `${basePath}/strings-intel`, icon: <FileSearchOutlined />, label: 'String Intel' },
        { key: `${basePath}/patterns`, icon: <BugOutlined />, label: 'Patterns' },
        { key: `${basePath}/nodes`, icon: <TableOutlined />, label: 'Node List' },
      ],
    },
    { type: 'group' as const, label: 'Tools', key: 'grp-tools',
      children: [
        { key: `${basePath}/upload`, icon: <UploadOutlined />, label: 'Upload APK' },
        { key: `${basePath}/diff`, icon: <SwapOutlined />, label: 'Diff' },
        { key: `${basePath}/obfuscation`, icon: <EyeInvisibleOutlined />, label: 'Obfuscation' },
        { key: `${basePath}/deadcode`, icon: <DeleteOutlined />, label: 'Dead Code' },
      ],
    },
  ];

  const activeSideKey = location.pathname === basePath
    ? basePath
    : sideMenuItems.find((m) => location.pathname.startsWith(m.key) && m.key !== basePath)?.key ?? basePath;

  const activeTopKey = '/projects';

  const pageLabels: Record<string, string> = {
    [basePath]: 'Dashboard',
    [`${basePath}/security`]: 'Security',
    [`${basePath}/entrypoints`]: 'Entry Points',
    [`${basePath}/frameworks`]: 'Frameworks',
    [`${basePath}/analysis`]: 'Deep Analysis',
    [`${basePath}/graph`]: 'Call Graph',
    [`${basePath}/chain`]: 'Chain Trace',
    [`${basePath}/strings`]: 'Strings',
    [`${basePath}/patterns`]: 'Patterns',
    [`${basePath}/nodes`]: 'Node List',
    [`${basePath}/upload`]: 'Upload APK',
    [`${basePath}/diff`]: 'Diff',
    [`${basePath}/crypto`]: 'Crypto Chains',
    [`${basePath}/network`]: 'Network Endpoints',
    [`${basePath}/taint`]: 'Taint Analysis',
    [`${basePath}/hierarchy`]: 'Class Hierarchy',
    [`${basePath}/obfuscation`]: 'Obfuscation',
    [`${basePath}/deadcode`]: 'Dead Code',
    [`${basePath}/anti-re`]: 'Anti-RE',
    [`${basePath}/attack-surface`]: 'Attack Surface',
    [`${basePath}/strings-intel`]: 'String Intel',
    [`${basePath}/malware`]: 'Malware Scan',
    [`${basePath}/config-security`]: 'Config Audit',
    [`${basePath}/secrets`]: 'Secrets',
    [`${basePath}/similarity`]: 'Similarity',
    [`${basePath}/background`]: 'Background Tasks',
    [`${basePath}/permissions-flow`]: 'Permission Flow',
    [`${basePath}/resource-refs`]: 'Resource References',
    [`${basePath}/jni-interaction`]: 'JNI Interaction',
  };

  const breadcrumbItems = [
    { title: <a onClick={() => navigate('/projects')}>Projects</a> },
    { title: project ? project.name : projectId },
    { title: pageLabels[location.pathname] || 'Page' },
  ];

  return (
    <Layout style={{ minHeight: '100vh', background: '#f8fafc' }}>
      <Header style={{
        background: '#ffffff',
        borderBottom: '1px solid #e2e8f0',
        display: 'flex',
        alignItems: 'center',
        padding: '0 24px',
        height: 56,
        lineHeight: '56px',
        gap: 32,
      }}>
        <span
          onClick={() => navigate('/')}
          style={{ fontSize: 18, fontWeight: 700, color: '#1e293b', cursor: 'pointer', whiteSpace: 'nowrap' }}
        >
          Code Graph
        </span>
        <Menu
          mode="horizontal"
          selectedKeys={[activeTopKey]}
          items={topNavItems}
          onClick={({ key }) => navigate(key)}
          style={{ border: 'none', flex: 1, background: 'transparent', lineHeight: '54px' }}
        />
      </Header>
      <Layout style={{ background: '#f8fafc' }}>
        <Sider
          width={200}
          style={{ background: '#ffffff', borderRight: '1px solid #e2e8f0' }}
        >
          <div style={{ padding: '12px 16px', borderBottom: '1px solid #f1f5f9' }}>
            {loading ? (
              <Spin size="small" />
            ) : loadError ? (
              <div>
                <Typography.Text type="danger" style={{ fontSize: 12 }}>Project not found</Typography.Text>
                <div><Typography.Link style={{ fontSize: 12 }} onClick={() => navigate('/projects')}>Back to projects</Typography.Link></div>
              </div>
            ) : project ? (
              <div>
                <div style={{ fontSize: 14, fontWeight: 600, color: '#1e293b', marginBottom: 4 }}>{project.name}</div>
                <Space size={4}>
                  <Tag color="blue" style={{ fontSize: 10, padding: '0 4px' }}>{project.nodeCount ?? 0} nodes</Tag>
                  <Tag color="cyan" style={{ fontSize: 10, padding: '0 4px' }}>{project.edgeCount ?? 0} edges</Tag>
                </Space>
              </div>
            ) : null}
          </div>
          <Menu
            mode="inline"
            selectedKeys={[activeSideKey]}
            items={sideMenuItems}
            onClick={({ key }) => navigate(key)}
            style={{ border: 'none', marginTop: 4, padding: '0 8px' }}
          />
        </Sider>
        <Content style={{
          margin: 24,
          padding: 24,
          background: '#ffffff',
          borderRadius: 4,
          border: '1px solid #e2e8f0',
          overflow: 'auto',
        }}>
          {!loading && !loadError && project && (
            <Breadcrumb items={breadcrumbItems} style={{ marginBottom: 16 }} />
          )}
          {loading ? <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div> :
           loadError ? (
             <Empty description="Project not found or server unreachable">
               <Button type="primary" onClick={() => navigate('/projects')}>Back to Projects</Button>
             </Empty>
           ) : <Outlet />}
        </Content>
      </Layout>
    </Layout>
  );
};

export default ProjectLayout;
