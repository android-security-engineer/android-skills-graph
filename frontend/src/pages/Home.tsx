import React, { useEffect, useState } from 'react';
import { Typography, Button, Row, Col, Card, Space, Tag, Divider } from 'antd';
import {
  RocketOutlined,
  SafetyCertificateOutlined,
  ApartmentOutlined,
  SearchOutlined,
  CloudUploadOutlined,
  BugOutlined,
  SwapRightOutlined,
  ApiOutlined,
  RightOutlined,
  CodeOutlined,
  DatabaseOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { listProjects } from '../services/api';

const { Title, Text, Paragraph } = Typography;

interface SystemStatus {
  loaded: boolean;
  backendOk: boolean;
  projectCount: number;
}

const Home: React.FC = () => {
  const navigate = useNavigate();
  const [status, setStatus] = useState<SystemStatus>({
    loaded: false,
    backendOk: false,
    projectCount: 0,
  });

  useEffect(() => {
    listProjects()
      .then((projects) => {
        setStatus({ loaded: true, backendOk: true, projectCount: projects.length });
      })
      .catch(() => {
        setStatus((s) => ({ ...s, loaded: true, backendOk: false }));
      });
  }, []);

  const features = [
    {
      icon: <ApartmentOutlined style={{ fontSize: 28, color: '#2563eb' }} />,
      title: 'Skill Map',
      desc: 'Interactive directed graph of skills with dependencies, conflicts, and complements',
      tag: 'Map',
    },
    {
      icon: <SafetyCertificateOutlined style={{ fontSize: 28, color: '#ef4444' }} />,
      title: 'Security Analysis',
      desc: 'Assess risk levels, blast radius, and sensitive skill relationships',
      tag: 'Analysis',
    },
    {
      icon: <RocketOutlined style={{ fontSize: 28, color: '#3b82f6' }} />,
      title: 'Entry Points',
      desc: 'Identify starting skills and learning entry points across the map',
      tag: 'Analysis',
    },
    {
      icon: <SearchOutlined style={{ fontSize: 28, color: '#10b981' }} />,
      title: 'Skill Search',
      desc: 'Search skills, tools, and concepts across the knowledge base',
      tag: 'Explorer',
    },
    {
      icon: <SwapRightOutlined style={{ fontSize: 28, color: '#8b5cf6' }} />,
      title: 'Dependency Tracing',
      desc: 'Trace dependency paths, blast radius, and cross-skill impact',
      tag: 'Analysis',
    },
    {
      icon: <BugOutlined style={{ fontSize: 28, color: '#f59e0b' }} />,
      title: 'Conflict Detection',
      desc: 'Find conflicting skills and incompatible combinations',
      tag: 'Analysis',
    },
  ];

  return (
    <div style={{ maxWidth: 1100, margin: '0 auto' }}>
      {/* Hero */}
      <div style={{ textAlign: 'center', padding: '60px 20px 40px' }}>
        <div style={{ marginBottom: 16 }}>
          <CodeOutlined style={{ fontSize: 48, color: '#2563eb' }} />
        </div>
        <Title level={1} style={{ margin: 0, marginBottom: 12, color: '#0f172a', fontSize: 42, fontWeight: 800, lineHeight: 1.2 }}>
          Skills Graph
        </Title>
        <Paragraph style={{ fontSize: 18, color: '#64748b', maxWidth: 560, margin: '0 auto 32px', lineHeight: 1.6 }}>
          Android & reverse-engineering skill knowledge map.
          Explore skills, dependencies, and relationships as an interactive directed graph.
        </Paragraph>
        <Space size={16}>
          <Button
            type="primary"
            size="large"
            icon={<CloudUploadOutlined />}
            onClick={() => navigate('/projects')}
            style={{ height: 48, paddingInline: 32, borderRadius: 6, fontSize: 15, fontWeight: 600 }}
          >
            Browse Knowledge Bases
          </Button>
          <Button
            size="large"
            icon={<ApartmentOutlined />}
            onClick={() => navigate('/projects')}
            style={{ height: 48, paddingInline: 32, borderRadius: 6, fontSize: 15 }}
          >
            View Projects
          </Button>
        </Space>
      </div>

      {/* System Status */}
      <Card
        size="small"
        style={{ maxWidth: 480, margin: '0 auto 48px', borderRadius: 6, border: '1px solid #e2e8f0' }}
      >
        <Space size={24} style={{ width: '100%', justifyContent: 'center' }}>
          <Space size={6}>
            <ApiOutlined style={{ color: '#64748b' }} />
            <Text type="secondary" style={{ fontSize: 13 }}>API</Text>
            {status.loaded ? (
              status.backendOk ? (
                <Tag color="success" style={{ margin: 0, fontSize: 11 }}>Online</Tag>
              ) : (
                <Tag color="error" style={{ margin: 0, fontSize: 11 }}>Offline</Tag>
              )
            ) : (
              <Tag style={{ margin: 0, fontSize: 11 }}>...</Tag>
            )}
          </Space>
          <Space size={6}>
            <DatabaseOutlined style={{ color: '#64748b' }} />
            <Text type="secondary" style={{ fontSize: 13 }}>Projects</Text>
            <Text strong style={{ fontSize: 13 }}>{status.loaded && status.backendOk ? status.projectCount : '-'}</Text>
          </Space>
          <Space size={6}>
            <ThunderboltOutlined style={{ color: '#64748b' }} />
            <Text type="secondary" style={{ fontSize: 13 }}>Engine</Text>
            <Tag color="processing" style={{ margin: 0, fontSize: 11 }}>Neo4j</Tag>
          </Space>
        </Space>
      </Card>

      {/* Features Grid */}
      <Title level={4} style={{ textAlign: 'center', marginBottom: 24, color: '#334155' }}>
        What You Can Do
      </Title>
      <Row gutter={[16, 16]} style={{ marginBottom: 48 }}>
        {features.map((f) => (
          <Col key={f.title} xs={24} sm={12} md={8}>
            <Card
              hoverable
              style={{ height: '100%', borderRadius: 8, border: '1px solid #e2e8f0' }}
              styles={{ body: { padding: 20 } }}
            >
              <Space direction="vertical" size={8} style={{ width: '100%' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  {f.icon}
                  <Tag style={{ fontSize: 10, margin: 0 }}>{f.tag}</Tag>
                </div>
                <Text strong style={{ fontSize: 15, color: '#1e293b' }}>{f.title}</Text>
                <Text type="secondary" style={{ fontSize: 13, lineHeight: 1.5 }}>{f.desc}</Text>
              </Space>
            </Card>
          </Col>
        ))}
      </Row>

      {/* Workflow */}
      <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 48 }}>
        <Title level={5} style={{ textAlign: 'center', marginBottom: 24, color: '#334155' }}>
          How It Works
        </Title>
        <Row gutter={16} align="middle">
          <Col span={7} style={{ textAlign: 'center' }}>
            <CloudUploadOutlined style={{ fontSize: 32, color: '#2563eb', marginBottom: 8 }} />
            <div><Text strong style={{ color: '#1e293b' }}>1. Import Skills</Text></div>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Upload a JSON/YAML skill file</Text></div>
          </Col>
          <Col span={1} style={{ textAlign: 'center' }}>
            <RightOutlined style={{ color: '#cbd5e1' }} />
          </Col>
          <Col span={7} style={{ textAlign: 'center' }}>
            <DatabaseOutlined style={{ fontSize: 32, color: '#8b5cf6', marginBottom: 8 }} />
            <div><Text strong style={{ color: '#1e293b' }}>2. Auto Wire</Text></div>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Build typed skill relations</Text></div>
          </Col>
          <Col span={1} style={{ textAlign: 'center' }}>
            <RightOutlined style={{ color: '#cbd5e1' }} />
          </Col>
          <Col span={7} style={{ textAlign: 'center' }}>
            <SearchOutlined style={{ fontSize: 32, color: '#10b981', marginBottom: 8 }} />
            <div><Text strong style={{ color: '#1e293b' }}>3. Explore & Analyze</Text></div>
            <div><Text type="secondary" style={{ fontSize: 12 }}>Query, trace, visualize</Text></div>
          </Col>
        </Row>
      </Card>

      {/* Quick Start */}
      {status.loaded && status.backendOk && status.projectCount === 0 && (
        <div style={{ textAlign: 'center', padding: '20px 0 40px' }}>
          <Divider />
          <Title level={5} style={{ color: '#64748b', fontWeight: 400 }}>
            No knowledge bases yet — create a project to get started
          </Title>
          <Button
            type="primary"
            size="large"
            icon={<CloudUploadOutlined />}
            onClick={() => navigate('/projects')}
            style={{ marginTop: 12, height: 44, paddingInline: 28, borderRadius: 6 }}
          >
            Browse Projects
          </Button>
        </div>
      )}

      {status.loaded && status.backendOk && status.projectCount > 0 && (
        <div style={{ textAlign: 'center', padding: '20px 0 40px' }}>
          <Divider />
          <Space size={24}>
            <Button size="large" onClick={() => navigate('/projects')}>
              View {status.projectCount} Project{status.projectCount > 1 ? 's' : ''}
            </Button>
            <Button size="large" type="primary" icon={<CloudUploadOutlined />} onClick={() => navigate('/projects')}>
              Browse Projects
            </Button>
          </Space>
        </div>
      )}

      {/* Footer */}
      <div style={{ textAlign: 'center', padding: '24px 0', borderTop: '1px solid #f1f5f9' }}>
        <Text type="secondary" style={{ fontSize: 12 }}>
          Skills Graph — Powered by Neo4j, Spring Boot, React
        </Text>
      </div>
    </div>
  );
};

export default Home;
