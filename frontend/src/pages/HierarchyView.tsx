import React, { useState } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Typography, Spin, Input, Tree, Row, Col, Empty } from 'antd';
import { ApartmentOutlined } from '@ant-design/icons';
import { getClassHierarchy } from '../services/api';

const { Title } = Typography;
const { Search } = Input;

const HierarchyView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  const search = (id: string) => {
    if (!id) return;
    setLoading(true);
    getClassHierarchy(id, projectId)
      .then(setData)
      .catch(() => {})
      .finally(() => setLoading(false));
  };

  const supertypes = (data?.superTypes as Array<Record<string, unknown>>) || [];
  const subtypes = (data?.subTypes as Array<Record<string, unknown>>) || [];
  const interfaces = (data?.interfaces as Array<Record<string, unknown>>) || [];

  const toTreeData = (items: Array<Record<string, unknown>>, color: string) =>
    items.map((item, i) => ({
      key: String(item.nodeId || i),
      title: <span><Tag color={color}>{String(item.nodeType || 'class')}</Tag> {String(item.name || item.nodeId)}</span>,
    }));

  return (
    <div>
      <Title level={3}>Class Hierarchy</Title>
      <Card style={{ marginBottom: 16 }}>
        <Search
          placeholder="Enter class node ID"
          onSearch={search}
          enterButton="Show Hierarchy"
          style={{ width: 500 }}
        />
      </Card>

      {loading && <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>}

      {data && !loading && (
        <Row gutter={16}>
          <Col span={8}>
            <Card title="Supertypes (Parents)" size="small">
              {supertypes.length ? (
                <Tree treeData={toTreeData(supertypes, 'purple')} defaultExpandAll />
              ) : <Empty description="No supertypes found" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
            </Card>
          </Col>
          <Col span={8}>
            <Card title="Interfaces" size="small">
              {interfaces.length ? (
                <Tree treeData={toTreeData(interfaces, 'cyan')} defaultExpandAll />
              ) : <Empty description="No interfaces found" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
            </Card>
          </Col>
          <Col span={8}>
            <Card title="Subtypes (Children)" size="small">
              {subtypes.length ? (
                <Tree treeData={toTreeData(subtypes, 'blue')} defaultExpandAll />
              ) : <Empty description="No subtypes found" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
            </Card>
          </Col>
        </Row>
      )}
    </div>
  );
};

export default HierarchyView;
