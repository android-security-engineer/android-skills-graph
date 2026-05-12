import React from 'react';
import { Typography, Card, Descriptions, Tag } from 'antd';
import { CodeOutlined, DatabaseOutlined, ApiOutlined } from '@ant-design/icons';

const { Title, Paragraph } = Typography;

const TagSpace: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <span style={{ display: 'inline-flex', gap: 4 }}>{children}</span>
);

const About: React.FC = () => (
  <div style={{ maxWidth: 800, margin: '0 auto' }}>
    <Title level={3} style={{ color: '#1e293b', marginBottom: 24 }}>About Code Graph</Title>

    <Card style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
      <Paragraph style={{ fontSize: 15, color: '#475569', lineHeight: 1.8 }}>
        Code Graph is a code lineage visualization system for APK reverse engineering.
        It parses DEX bytecode, native SO libraries, and Android manifests into a Neo4j graph database,
        enabling interactive exploration of code relationships, JNI bridges, and cross-layer dependencies.
      </Paragraph>
    </Card>

    <Card title="Tech Stack" style={{ borderRadius: 8, border: '1px solid #e2e8f0', marginBottom: 16 }}>
      <Descriptions column={2}>
        <Descriptions.Item label="Backend">
          <TagSpace><Tag icon={<CodeOutlined />} color="blue">Java 21</Tag><Tag color="green">Spring Boot 3</Tag></TagSpace>
        </Descriptions.Item>
        <Descriptions.Item label="Frontend">
          <TagSpace><Tag color="cyan">React 19</Tag><Tag color="purple">Ant Design 6</Tag><Tag color="orange">Vite 8</Tag></TagSpace>
        </Descriptions.Item>
        <Descriptions.Item label="Graph Database">
          <Tag icon={<DatabaseOutlined />} color="red">Neo4j 5</Tag>
        </Descriptions.Item>
        <Descriptions.Item label="Visualization">
          <Tag icon={<ApiOutlined />} color="geekblue">@antv/g6</Tag>
        </Descriptions.Item>
      </Descriptions>
    </Card>

    <Card title="Modules" style={{ borderRadius: 8, border: '1px solid #e2e8f0' }}>
      <Descriptions column={1} size="small">
        <Descriptions.Item label="graph-model">Node and edge type definitions</Descriptions.Item>
        <Descriptions.Item label="parser-smali">DEX bytecode parser (dexlib2)</Descriptions.Item>
        <Descriptions.Item label="parser-native">Native SO parser (objdump)</Descriptions.Item>
        <Descriptions.Item label="parser-apk">AndroidManifest binary XML parser</Descriptions.Item>
        <Descriptions.Item label="cross-layer">JNI bridge builder</Descriptions.Item>
        <Descriptions.Item label="graph-store">Neo4j graph repository</Descriptions.Item>
        <Descriptions.Item label="web-server">Spring Boot REST API</Descriptions.Item>
      </Descriptions>
    </Card>
  </div>
);

export default About;
