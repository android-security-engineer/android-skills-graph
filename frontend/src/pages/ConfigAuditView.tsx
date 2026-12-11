import React, { useState, useEffect, useCallback } from 'react';
import { Typography, Card, Table, Tag, Spin, Statistic, Row, Col, Empty, Alert, Button, Space } from 'antd';
import { SettingOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { analyzeStringIntelligence } from '../services/api';

const { Title, Text } = Typography;

interface ClassifiedString {
  nodeId: string;
  value: string;
  category: string;
  risk: string;
}

const ConfigAuditView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [strings, setStrings] = useState<ClassifiedString[]>([]);
  const [totalClassified, setTotalClassified] = useState(0);
  const [summary, setSummary] = useState('');
  const [riskFilter, setRiskFilter] = useState<string | undefined>();
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await analyzeStringIntelligence(projectId) as unknown as {
        strings: ClassifiedString[]; totalClassified: number; summary: string;
      };
      const configs = (data.strings ?? []).filter((s) =>
        /config|url|path|endpoint|host|key|prop|setting/i.test(`${s.category} ${s.value}`),
      );
      setStrings(configs);
      setTotalClassified(Number(data.totalClassified ?? 0));
      setSummary(String(data.summary ?? ''));
    } catch {
      setStrings([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => { load(); }, [load]);

  if (loading) return <Spin size="large" style={{ display: 'block', margin: '100px auto' }} />;

  const high = strings.filter((s) => s.risk === 'high').length;
  const medium = strings.filter((s) => s.risk === 'medium').length;
  const filtered = riskFilter ? strings.filter((s) => s.risk === riskFilter) : strings;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <SettingOutlined style={{ marginRight: 8 }} />Config Audit
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Configuration surface — config/URL/path-like parameter strings with risk ratings from string intelligence.
      </Text>

      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Config Strings" value={strings.length} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="High Risk" value={high} valueStyle={{ color: '#cf1322' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Medium Risk" value={medium} valueStyle={{ color: '#fa8c16' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card size="small" style={{ textAlign: 'center' }}>
            <Statistic title="Strings Classified" value={totalClassified} />
          </Card>
        </Col>
      </Row>

      {summary ? <Alert message={summary} type="info" showIcon style={{ marginBottom: 16 }} /> : <Empty description="No config audit data" />}

      <Card
        size="small"
        title={`Config entries (${filtered.length})`}
        extra={<Button size="small" onClick={load}>Refresh</Button>}
      >
        <Space wrap style={{ marginBottom: 12 }}>
          {['high', 'medium', 'low'].map((r) => (
            <Tag
              key={r}
              color={riskFilter === r ? (r === 'high' ? 'red' : r === 'medium' ? 'orange' : 'green') : 'default'}
              style={{ cursor: 'pointer' }}
              onClick={() => setRiskFilter(riskFilter === r ? undefined : r)}
            >
              {r}
            </Tag>
          ))}
        </Space>
        {filtered.length ? (
          <Table
            dataSource={filtered}
            rowKey="nodeId"
            size="small"
            pagination={{ pageSize: 10 }}
            columns={[
              { title: 'Value', dataIndex: 'value', key: 'value', ellipsis: true },
              { title: 'Category', dataIndex: 'category', key: 'category', render: (v: string) => <Tag color="cyan">{v}</Tag> },
              {
                title: 'Risk', dataIndex: 'risk', key: 'risk',
                render: (v: string) => (
                  <Tag color={v === 'high' ? 'red' : v === 'medium' ? 'orange' : 'green'}>{v}</Tag>
                ),
              },
            ]}
          />
        ) : <Empty description="No config entries found" />}
      </Card>
    </div>
  );
};

export default ConfigAuditView;
