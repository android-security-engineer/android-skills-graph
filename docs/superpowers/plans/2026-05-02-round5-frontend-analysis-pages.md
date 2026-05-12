# Round 5: Frontend Analysis Pages Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 Round 1-4 的 10+ 个后端分析 API 构建完整的前端 UI 页面，包括安全评估、入口点分析、框架检测、综合分析面板。

**Architecture:** 新增 4 个页面组件挂载到 ProjectLayout 侧边栏导航 → 页面调用 api.ts 中已有的函数 → 用 Ant Design 6 组件展示结果（Table、Card、Tag、Progress、Statistic）。复用 PatternSearch 页面的设计模式（选择器 + 结果表格 + 导航按钮）。

**Tech Stack:** React 19, TypeScript 5, Ant Design 6, React Router 7

**Risks:**
- Task 5 修改 App.tsx 和 ProjectLayout.tsx，影响全局导航 → 缓解：仅追加新路由和菜单项，不改现有代码
- SecurityAssessmentResult 等类型在 types/index.ts 中已定义，需确保字段名匹配 → 缓解：使用已有类型定义

---

### Task 1: Security Assessment Page

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/SecurityAssessment.tsx`

- [ ] **Step 1: 创建 SecurityAssessment 页面 — 展示安全漏洞发现和风险等级**

```typescript
import React, { useState, useCallback } from 'react';
import { Typography, Card, Row, Col, Tag, Spin, Empty, Table, Progress, Statistic, Space, Alert } from 'antd';
import { ShieldOutlined, WarningOutlined, CheckCircleOutlined, ExclamationCircleOutlined } from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import { getSecurityAssessment } from '../services/api';
import type { SecurityFinding } from '../types';

const { Title, Text } = Typography;

const severityColors: Record<string, string> = {
  high: '#ef4444',
  medium: '#f59e0b',
  low: '#3b82f6',
  info: '#6b7280',
};

const riskColors: Record<string, string> = {
  critical: '#dc2626',
  high: '#ef4444',
  medium: '#f59e0b',
  low: '#3b82f6',
  clean: '#10b981',
  unknown: '#6b7280',
};

const riskIcons: Record<string, React.ReactNode> = {
  critical: <WarningOutlined style={{ color: '#dc2626' }} />,
  high: <ExclamationCircleOutlined style={{ color: '#ef4444' }} />,
  medium: <ExclamationCircleOutlined style={{ color: '#f59e0b' }} />,
  low: <CheckCircleOutlined style={{ color: '#3b82f6' }} />,
  clean: <CheckCircleOutlined style={{ color: '#10b981' }} />,
  unknown: <CheckCircleOutlined style={{ color: '#6b7280' }} />,
};

const SecurityAssessment: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [findings, setFindings] = useState<SecurityFinding[]>([]);
  const [riskLevel, setRiskLevel] = useState<string>('');
  const [highCount, setHighCount] = useState(0);
  const [mediumCount, setMediumCount] = useState(0);
  const [totalFindings, setTotalFindings] = useState(0);
  const [categories, setCategories] = useState<string[]>([]);
  const [totalScanned, setTotalScanned] = useState(0);
  const [loading, setLoading] = useState(false);
  const [scanned, setScanned] = useState(false);

  const runAssessment = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getSecurityAssessment(projectId);
      setFindings(data.findings);
      setRiskLevel(data.riskLevel);
      setHighCount(data.highSeverityCount);
      setMediumCount(data.mediumSeverityCount);
      setTotalFindings(data.totalFindings);
      setCategories(data.categories);
      setTotalScanned(data.totalScanned);
      setScanned(true);
    } catch {
      setFindings([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  React.useEffect(() => { runAssessment(); }, [runAssessment]);

  const handleViewNode = (nodeId: string) => {
    navigate(`/projects/${projectId}/nodes?search=${encodeURIComponent(nodeId)}`);
  };

  const columns = [
    {
      title: 'Severity',
      dataIndex: 'severity',
      key: 'severity',
      width: 100,
      render: (s: string) => <Tag color={severityColors[s] ?? '#6b7280'} style={{ textTransform: 'uppercase', fontWeight: 600 }}>{s}</Tag>,
    },
    {
      title: 'Category',
      dataIndex: 'patternId',
      key: 'patternId',
      width: 180,
      render: (t: string) => <Tag style={{ fontSize: 11 }}>{t.replace(/_/g, ' ')}</Tag>,
    },
    {
      title: 'Node',
      dataIndex: 'nodeName',
      key: 'nodeName',
      ellipsis: true,
      render: (name: string, record: SecurityFinding) => (
        <div>
          <Text strong style={{ fontSize: 12 }}>{name}</Text>
          <div><Text type="secondary" style={{ fontSize: 10 }}>{record.nodeType}</Text></div>
        </div>
      ),
    },
    {
      title: 'Description',
      dataIndex: 'description',
      key: 'description',
      ellipsis: true,
      width: '30%',
      render: (t: string) => <Text style={{ fontSize: 12 }}>{t}</Text>,
    },
    {
      title: 'Confidence',
      dataIndex: 'confidence',
      key: 'confidence',
      width: 100,
      render: (c: string) => <Tag color={c === 'high' ? 'green' : 'orange'}>{c}</Tag>,
    },
    {
      title: '',
      key: 'actions',
      width: 70,
      render: (_: unknown, record: SecurityFinding) => (
        <a onClick={() => handleViewNode(record.nodeId)} style={{ fontSize: 12 }}>View</a>
      ),
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <ShieldOutlined style={{ marginRight: 8 }} />Security Assessment
      </Title>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
      ) : scanned ? (
        <>
          {riskLevel === 'critical' || riskLevel === 'high' ? (
            <Alert
              type="error"
              message={`Security risk level: ${riskLevel.toUpperCase()}`}
              description={`Found ${highCount} high-severity and ${mediumCount} medium-severity issues. Immediate review recommended.`}
              showIcon
              style={{ marginBottom: 16 }}
            />
          ) : riskLevel === 'medium' ? (
            <Alert
              type="warning"
              message={`Security risk level: ${riskLevel.toUpperCase()}`}
              description={`${mediumCount} medium-severity issues found. Review recommended.`}
              showIcon
              style={{ marginBottom: 16 }}
            />
          ) : null}

          <Row gutter={16} style={{ marginBottom: 16 }}>
            <Col span={6}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic
                  title="Risk Level"
                  value={riskLevel.toUpperCase()}
                  valueStyle={{ color: riskColors[riskLevel] ?? '#6b7280', fontSize: 20, fontWeight: 700 }}
                  prefix={riskIcons[riskLevel]}
                />
              </Card>
            </Col>
            <Col span={6}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic title="Total Findings" value={totalFindings} valueStyle={{ fontSize: 20 }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic title="High Severity" value={highCount} valueStyle={{ color: '#ef4444', fontSize: 20 }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <Statistic title="Nodes Scanned" value={totalScanned} valueStyle={{ fontSize: 20 }} />
              </Card>
            </Col>
          </Row>

          {categories.length > 0 && (
            <div style={{ marginBottom: 16 }}>
              <Text strong style={{ marginRight: 8 }}>Categories:</Text>
              {categories.map((c) => <Tag key={c} style={{ marginBottom: 4 }}>{c.replace(/_/g, ' ')}</Tag>)}
            </div>
          )}

          {findings.length > 0 ? (
            <Table
              dataSource={findings}
              columns={columns}
              rowKey={(r) => `${r.nodeId}-${r.patternId}`}
              size="small"
              pagination={{ pageSize: 20, showSizeChanger: false }}
            />
          ) : (
            <Empty description="No security issues detected" />
          )}
        </>
      ) : (
        <Empty description="Run assessment to analyze security risks" />
      )}
    </div>
  );
};

export default SecurityAssessment;
```

- [ ] **Step 2: 验证 TypeScript 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/SecurityAssessment.tsx && git commit -m "feat(frontend): add Security Assessment page with risk dashboard"`

---

### Task 2: Entry Points Page

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/EntryPointAnalysis.tsx`

- [ ] **Step 1: 创建 EntryPointAnalysis 页面 — 展示 APK 四大组件入口点和可达方法**

```typescript
import React, { useState, useCallback } from 'react';
import { Typography, Card, Row, Col, Tag, Spin, Empty, Table, Space, Badge } from 'antd';
import { RocketOutlined, AppstoreOutlined, ThunderboltOutlined, GlobalOutlined } from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import { getEntryPoints } from '../services/api';
import type { EntryPoint } from '../types';

const { Title, Text } = Typography;

const typeIcons: Record<string, React.ReactNode> = {
  ActivityNode: <AppstoreOutlined style={{ color: '#3b82f6' }} />,
  ServiceNode: <ThunderboltOutlined style={{ color: '#8b5cf6' }} />,
  ReceiverNode: <GlobalOutlined style={{ color: '#f59e0b' }} />,
  ProviderNode: <GlobalOutlined style={{ color: '#0891b2' }} />,
};

const typeColors: Record<string, string> = {
  ActivityNode: 'blue',
  ServiceNode: 'purple',
  ReceiverNode: 'orange',
  ProviderNode: 'cyan',
};

const EntryPointAnalysis: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [entryPoints, setEntryPoints] = useState<EntryPoint[]>([]);
  const [countByType, setCountByType] = useState<Record<string, number>>({});
  const [launcherCount, setLauncherCount] = useState(0);
  const [loading, setLoading] = useState(false);
  const [loaded, setLoaded] = useState(false);

  const loadEntryPoints = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getEntryPoints(projectId);
      setEntryPoints(data.entryPoints);
      setCountByType(data.countByType);
      setLauncherCount(data.launcherCount);
      setLoaded(true);
    } catch {
      setEntryPoints([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  React.useEffect(() => { loadEntryPoints(); }, [loadEntryPoints]);

  const handleViewChain = (nodeId: string) => {
    navigate(`/projects/${projectId}/chain?source=${encodeURIComponent(nodeId)}`);
  };

  const handleViewGraph = (nodeId: string) => {
    navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(nodeId)}`);
  };

  const columns = [
    {
      title: 'Component',
      dataIndex: 'name',
      key: 'name',
      render: (name: string, record: EntryPoint) => (
        <Space>
          {typeIcons[record.type] ?? <AppstoreOutlined />}
          <div>
            <div>
              <Text strong style={{ fontSize: 13 }}>{record.displayName ?? name}</Text>
              {record.isLauncher && <Tag color="green" style={{ marginLeft: 6, fontSize: 10 }}>LAUNCHER</Tag>}
            </div>
            <Text type="secondary" style={{ fontSize: 11 }}>{name}</Text>
          </div>
        </Space>
      ),
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      width: 130,
      render: (t: string) => <Tag color={typeColors[t] ?? 'default'}>{t?.replace('Node', '') ?? 'Unknown'}</Tag>,
    },
    {
      title: 'Actions',
      dataIndex: 'actions',
      key: 'actions',
      width: 200,
      render: (actions: string[] | undefined) => (
        <Space size={4} wrap>
          {(actions ?? []).slice(0, 2).map((a) => (
            <Tag key={a} style={{ fontSize: 10, maxWidth: 150 }} ellipsis>{a.replace('android.intent.action.', '')}</Tag>
          ))}
          {actions && actions.length > 2 && <Tag style={{ fontSize: 10 }}>+{actions.length - 2}</Tag>}
        </Space>
      ),
    },
    {
      title: 'Reachable',
      dataIndex: 'reachableCount',
      key: 'reachableCount',
      width: 100,
      sorter: (a: EntryPoint, b: EntryPoint) => a.reachableCount - b.reachableCount,
      render: (count: number) => <Badge count={count} showZero color="blue" style={{ fontSize: 12 }} />,
    },
    {
      title: '',
      key: 'actions',
      width: 120,
      render: (_: unknown, record: EntryPoint) => (
        <Space size={4}>
          <a onClick={() => handleViewChain(record.id)} style={{ fontSize: 12 }}>Chain</a>
          <a onClick={() => handleViewGraph(record.id)} style={{ fontSize: 12 }}>Graph</a>
        </Space>
      ),
    },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <RocketOutlined style={{ marginRight: 8 }} />Entry Points
      </Title>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
      ) : loaded ? (
        <>
          <Row gutter={12} style={{ marginBottom: 16 }}>
            {Object.entries(countByType).map(([type, count]) => (
              <Col key={type} xs={12} sm={6}>
                <Card size="small" style={{ textAlign: 'center' }}>
                  <div style={{ fontSize: 13, color: '#64748b', marginBottom: 4 }}>{type.replace('Node', '')}s</div>
                  <div style={{ fontSize: 24, fontWeight: 700, color: '#1e293b' }}>{count}</div>
                </Card>
              </Col>
            ))}
            <Col xs={12} sm={6}>
              <Card size="small" style={{ textAlign: 'center', background: '#f0fdf4' }}>
                <div style={{ fontSize: 13, color: '#64748b', marginBottom: 4 }}>Launchers</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: '#16a34a' }}>{launcherCount}</div>
              </Card>
            </Col>
          </Row>

          {entryPoints.length > 0 ? (
            <Table
              dataSource={entryPoints}
              columns={columns}
              rowKey="id"
              size="small"
              pagination={{ pageSize: 20, showSizeChanger: false }}
            />
          ) : (
            <Empty description="No entry points found. Upload an APK with manifest data." />
          )}
        </>
      ) : (
        <Empty description="Failed to load entry points" />
      )}
    </div>
  );
};

export default EntryPointAnalysis;
```

- [ ] **Step 2: 验证 TypeScript 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/EntryPointAnalysis.tsx && git commit -m "feat(frontend): add Entry Point Analysis page with component overview"`

---

### Task 3: Framework Detection Page

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/FrameworkDetection.tsx`

- [ ] **Step 1: 创建 FrameworkDetection 页面 — 展示检测到的框架和反分析技术**

```typescript
import React, { useState, useCallback } from 'react';
import { Typography, Card, Row, Col, Tag, Spin, Empty, Table, Space, Progress, Alert } from 'antd';
import { AppstoreOutlined, BugOutlined, SafetyCertificateOutlined, CodeOutlined } from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import { detectFrameworkPatterns } from '../services/api';
import type { FrameworkDetection as FrameworkDet } from '../types';

const { Title, Text } = Typography;

const categoryColors: Record<string, string> = {
  network: '#2563eb',
  crypto: '#ef4444',
  serialization: '#8b5cf6',
  di: '#0891b2',
  database: '#f59e0b',
  anti_analysis: '#dc2626',
  ui: '#10b981',
};

const categoryLabels: Record<string, string> = {
  network: 'Network',
  crypto: 'Crypto',
  serialization: 'Serialization',
  di: 'Dependency Injection',
  database: 'Database',
  anti_analysis: 'Anti-Analysis',
  ui: 'UI',
};

const protectionLevels: Record<string, { color: string; label: string }> = {
  heavy: { color: '#dc2626', label: 'Heavy Protection' },
  moderate: { color: '#f59e0b', label: 'Moderate Protection' },
  light: { color: '#3b82f6', label: 'Light Protection' },
  none: { color: '#10b981', label: 'No Protection' },
};

const FrameworkDetection: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [frameworks, setFrameworks] = useState<FrameworkDet[]>([]);
  const [categories, setCategories] = useState<string[]>([]);
  const [antiAnalysis, setAntiAnalysis] = useState<{
    techniques: FrameworkDet[];
    totalTechniques: number;
    hasAntiDebug: boolean;
    hasAntiHook: boolean;
    hasObfuscation: boolean;
    protectionLevel: string;
  }>({ techniques: [], totalTechniques: 0, hasAntiDebug: false, hasAntiHook: false, hasObfuscation: false, protectionLevel: 'none' });
  const [loading, setLoading] = useState(false);
  const [loaded, setLoaded] = useState(false);

  const loadFrameworks = useCallback(async () => {
    setLoading(true);
    try {
      const data = await detectFrameworkPatterns(projectId);
      setFrameworks(data.frameworks);
      setCategories(data.categories);
      setAntiAnalysis(data.antiAnalysis);
      setLoaded(true);
    } catch {
      setFrameworks([]);
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  React.useEffect(() => { loadFrameworks(); }, [loadFrameworks]);

  const handleViewNode = (nodeId: string) => {
    navigate(`/projects/${projectId}/nodes?search=${encodeURIComponent(nodeId)}`);
  };

  const columns = [
    {
      title: 'Framework',
      dataIndex: 'frameworkName',
      key: 'frameworkName',
      render: (name: string, record: FrameworkDet) => (
        <Space>
          <CodeOutlined style={{ color: categoryColors[record.category] ?? '#6b7280' }} />
          <div>
            <Text strong style={{ fontSize: 13 }}>{name}</Text>
            <div><Tag color={categoryColors[record.category] ?? 'default'} style={{ fontSize: 10 }}>{categoryLabels[record.category] ?? record.category}</Tag></div>
          </div>
        </Space>
      ),
    },
    {
      title: 'Matches',
      dataIndex: 'matchCount',
      key: 'matchCount',
      width: 120,
      sorter: (a: FrameworkDet, b: FrameworkDet) => a.matchCount - b.matchCount,
      defaultSortOrder: 'descend',
      render: (count: number) => <Text strong style={{ fontSize: 14 }}>{count}</Text>,
    },
    {
      title: 'Sample Signatures',
      dataIndex: 'matchedNodes',
      key: 'matchedNodes',
      ellipsis: true,
      width: '40%',
      render: (nodes: FrameworkDet['matchedNodes'], record: FrameworkDet) => (
        <Space size={4} wrap>
          {nodes.slice(0, 3).map((n, i) => (
            <Tag key={i} style={{ fontSize: 10 }} onClick={() => handleViewNode(n.nodeId)} className="cursor-pointer">
              {n.matchedSignature}
            </Tag>
          ))}
        </Space>
      ),
    },
    {
      title: '',
      key: 'actions',
      width: 60,
      render: (_: unknown, record: FrameworkDet) => (
        record.matchedNodes.length > 0 ? (
          <a onClick={() => handleViewNode(record.matchedNodes[0].nodeId)} style={{ fontSize: 12 }}>View</a>
        ) : null
      ),
    },
  ];

  const prot = protectionLevels[antiAnalysis.protectionLevel] ?? protectionLevels.none;

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <AppstoreOutlined style={{ marginRight: 8 }} />Framework Detection
      </Title>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 80 }}><Spin size="large" /></div>
      ) : loaded ? (
        <>
          {antiAnalysis.protectionLevel !== 'none' && (
            <Alert
              type={antiAnalysis.protectionLevel === 'heavy' ? 'error' : antiAnalysis.protectionLevel === 'moderate' ? 'warning' : 'info'}
              message={`Anti-Analysis Protection: ${prot.label}`}
              description={
                <Space>
                  {antiAnalysis.hasAntiDebug && <Tag color="red">Anti-Debug</Tag>}
                  {antiAnalysis.hasAntiHook && <Tag color="red">Anti-Hook</Tag>}
                  {antiAnalysis.hasObfuscation && <Tag color="orange">Obfuscation</Tag>}
                </Space>
              }
              showIcon
              icon={<SafetyCertificateOutlined />}
              style={{ marginBottom: 16 }}
            />
          )}

          <Row gutter={16} style={{ marginBottom: 16 }}>
            <Col span={8}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <div style={{ fontSize: 13, color: '#64748b', marginBottom: 4 }}>Frameworks Detected</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: '#1e293b' }}>{frameworks.length}</div>
              </Card>
            </Col>
            <Col span={8}>
              <Card size="small" style={{ textAlign: 'center' }}>
                <div style={{ fontSize: 13, color: '#64748b', marginBottom: 4 }}>Categories</div>
                <div style={{ fontSize: 24, fontWeight: 700, color: '#1e293b' }}>{categories.length}</div>
              </Card>
            </Col>
            <Col span={8}>
              <Card size="small" style={{ textAlign: 'center', background: antiAnalysis.protectionLevel !== 'none' ? '#fef2f2' : '#f0fdf4' }}>
                <div style={{ fontSize: 13, color: '#64748b', marginBottom: 4 }}>Protection Level</div>
                <div style={{ fontSize: 16, fontWeight: 700, color: prot.color }}>{prot.label}</div>
              </Card>
            </Col>
          </Row>

          {frameworks.length > 0 ? (
            <Table
              dataSource={frameworks}
              columns={columns}
              rowKey="frameworkId"
              size="small"
              pagination={{ pageSize: 20, showSizeChanger: false }}
            />
          ) : (
            <Empty description="No frameworks detected" />
          )}
        </>
      ) : (
        <Empty description="Failed to detect frameworks" />
      )}
    </div>
  );
};

export default FrameworkDetection;
```

- [ ] **Step 2: 验证 TypeScript 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/FrameworkDetection.tsx && git commit -m "feat(frontend): add Framework Detection page with anti-analysis indicators"`

---

### Task 4: Analysis Dashboard Page

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/AnalysisDashboard.tsx`

- [ ] **Step 1: 创建 AnalysisDashboard 页面 — 综合分析面板，整合可达性、权限、语义分析**

```typescript
import React, { useState } from 'react';
import { Typography, Card, Row, Col, Input, Button, Tag, Spin, Empty, Descriptions, Space, Divider, Table, Select, Statistic, Alert } from 'antd';
import { SearchOutlined, AimOutlined, KeyOutlined, TagOutlined, NodeIndexOutlined } from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import { searchNodes, getReachability, analyzePermissions, analyzeChainSemantics, getCallers } from '../services/api';
import type { GraphNode, ReachabilityResult, PermissionAnalysisResult, SemanticAnalysisResult, CallersResult } from '../types';

const { Title, Text } = Typography;

const AnalysisDashboard: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [loading, setLoading] = useState(false);

  const [reachability, setReachability] = useState<ReachabilityResult | null>(null);
  const [permissions, setPermissions] = useState<PermissionAnalysisResult | null>(null);
  const [semantics, setSemantics] = useState<SemanticAnalysisResult | null>(null);
  const [callers, setCallers] = useState<CallersResult | null>(null);
  const [targetQuery, setTargetQuery] = useState('');

  const handleSearch = async () => {
    if (!searchQuery.trim()) return;
    setLoading(true);
    try {
      const results = await searchNodes(searchQuery, 20, projectId);
      setSearchResults(results);
    } catch {
      setSearchResults([]);
    } finally {
      setLoading(false);
    }
  };

  const handleSelectNode = async (node: GraphNode) => {
    setSelectedNode(node);
    setLoading(true);
    try {
      const [perm, sem, call] = await Promise.all([
        analyzePermissions([node.id], projectId).catch(() => null),
        analyzeChainSemantics(node.id, 5, projectId).catch(() => null),
        getCallers(node.id, 3, undefined, projectId).catch(() => null),
      ]);
      setPermissions(perm);
      setSemantics(sem);
      setCallers(call);
      setReachability(null);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  };

  const handleReachability = async () => {
    if (!selectedNode || !targetQuery.trim()) return;
    setLoading(true);
    try {
      const targets = await searchNodes(targetQuery, 5, projectId);
      if (targets.length > 0) {
        const result = await getReachability(selectedNode.id, targets[0].id, 8, projectId);
        setReachability(result);
      }
    } catch {
      setReachability(null);
    } finally {
      setLoading(false);
    }
  };

  const handleViewInGraph = (nodeId: string) => {
    navigate(`/projects/${projectId}/graph?node=${encodeURIComponent(nodeId)}`);
  };

  const riskTag = (level: string) => {
    const colors: Record<string, string> = { high: 'red', medium: 'orange', low: 'blue', unknown: 'default' };
    return <Tag color={colors[level] ?? 'default'}>{level?.toUpperCase() ?? 'N/A'}</Tag>;
  };

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 16, color: '#1e293b' }}>
        <NodeIndexOutlined style={{ marginRight: 8 }} />Analysis Dashboard
      </Title>

      <Card size="small" style={{ marginBottom: 16 }}>
        <Space.Compact style={{ width: '100%' }}>
          <Input
            placeholder="Search for a method or class to analyze..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onPressEnter={handleSearch}
            prefix={<SearchOutlined />}
            size="large"
          />
          <Button type="primary" size="large" onClick={handleSearch} loading={loading}>Search</Button>
        </Space.Compact>

        {searchResults.length > 0 && (
          <div style={{ marginTop: 8 }}>
            <Select
              style={{ width: '100%' }}
              placeholder={`${searchResults.length} results — select a node`}
              onChange={(value: string) => {
                const node = searchResults.find((n) => n.id === value);
                if (node) handleSelectNode(node);
              }}
              options={searchResults.map((n) => ({
                value: n.id,
                label: <Space><Tag style={{ fontSize: 10 }}>{n.type}</Tag><Text style={{ fontSize: 12 }}>{n.name}</Text></Space>,
              }))}
              showSearch
              optionFilterProp="label"
            />
          </div>
        )}
      </Card>

      {selectedNode && (
        <>
          <Card size="small" title={<Text strong>Selected: {selectedNode.name}</Text>} style={{ marginBottom: 16 }}
            extra={<Space><Tag>{selectedNode.type}</Tag><a onClick={() => handleViewInGraph(selectedNode.id)}>View in Graph</a></Space>}>
            <Row gutter={16}>
              <Col span={12}>
                <Card size="small" type="inner" title={<Space><AimOutlined /> Reachability</Space>}>
                  <Space.Compact style={{ width: '100%', marginBottom: 8 }}>
                    <Input
                      placeholder="Target node name..."
                      value={targetQuery}
                      onChange={(e) => setTargetQuery(e.target.value)}
                      onPressEnter={handleReachability}
                      size="small"
                    />
                    <Button size="small" type="primary" onClick={handleReachability} loading={loading}>Find Path</Button>
                  </Space.Compact>
                  {reachability && (
                    <div>
                      <Space>
                        <Tag color="blue">{reachability.totalPaths} paths found</Tag>
                        {riskTag(reachability.summary?.includes('risk') ? 'medium' : 'low')}
                      </Space>
                      {reachability.paths.length > 0 && (
                        <div style={{ marginTop: 8 }}>
                          <Text type="secondary" style={{ fontSize: 11 }}>
                            Shortest path: {reachability.paths[0].nodes.length} nodes
                          </Text>
                          <div style={{ marginTop: 4 }}>
                            {reachability.paths[0].nodes.map((n, i) => (
                              <span key={n.id}>
                                <a onClick={() => handleViewInGraph(n.id)} style={{ fontSize: 11 }}>{n.displayName ?? n.name}</a>
                                {i < reachability.paths[0].nodes.length - 1 && <Text type="secondary" style={{ fontSize: 10 }}> → </Text>}
                              </span>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>
                  )}
                </Card>
              </Col>
              <Col span={12}>
                <Card size="small" type="inner" title={<Space><KeyOutlined /> Permissions</Space>}>
                  {permissions ? (
                    <div>
                      <Space style={{ marginBottom: 8 }}>
                        <Tag color="blue">{permissions.uniquePermissions.length} permissions</Tag>
                        {riskTag(permissions.riskLevel)}
                      </Space>
                      {permissions.uniquePermissions.length > 0 && (
                        <div>
                          {permissions.uniquePermissions.map((p) => (
                            <Tag key={p} style={{ fontSize: 10, marginBottom: 2 }}>{p}</Tag>
                          ))}
                        </div>
                      )}
                    </div>
                  ) : <Text type="secondary">Loading...</Text>}
                </Card>
              </Col>
            </Row>
          </Card>

          <Row gutter={16}>
            <Col span={12}>
              <Card size="small" title={<Space><TagOutlined /> Semantic Tags</Space>}>
                {semantics ? (
                  <div>
                    <Space style={{ marginBottom: 8 }}>
                      {riskTag(semantics.riskLevel)}
                      <Tag>{semantics.totalNodes} nodes</Tag>
                    </Space>
                    <div>
                      {semantics.tags.map((t) => (
                        <Tag key={t} color="blue" style={{ fontSize: 11, marginBottom: 2 }}>{t}</Tag>
                      ))}
                    </div>
                    {semantics.chain.length > 0 && (
                      <div style={{ marginTop: 8, maxHeight: 200, overflow: 'auto' }}>
                        {semantics.chain.slice(0, 10).map((n) => (
                          <div key={n.nodeId} style={{ fontSize: 11, padding: '2px 0' }}>
                            <Tag style={{ fontSize: 9 }}>{n.role}</Tag>
                            <Text style={{ fontSize: 11 }}>{n.nodeName}</Text>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                ) : <Text type="secondary">Loading...</Text>}
              </Card>
            </Col>
            <Col span={12}>
              <Card size="small" title={<Space><SearchOutlined /> Callers (Who calls this)</Space>}>
                {callers ? (
                  <div>
                    <Tag color="blue">{callers.nodes.length} callers</Tag>
                    <div style={{ marginTop: 8, maxHeight: 200, overflow: 'auto' }}>
                      {callers.nodes.slice(0, 10).map((n) => (
                        <div key={n.id} style={{ fontSize: 11, padding: '2px 0' }}>
                          <a onClick={() => handleViewInGraph(n.id)}>{n.displayName ?? n.name}</a>
                          <Tag style={{ fontSize: 9, marginLeft: 4 }}>{n.type}</Tag>
                        </div>
                      ))}
                    </div>
                  </div>
                ) : <Text type="secondary">Loading...</Text>}
              </Card>
            </Col>
          </Row>
        </>
      )}

      {!selectedNode && !loading && (
        <Empty description="Search for a node to start comprehensive analysis" />
      )}
    </div>
  );
};

export default AnalysisDashboard;
```

- [ ] **Step 2: 验证 TypeScript 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/AnalysisDashboard.tsx && git commit -m "feat(frontend): add Analysis Dashboard with reachability, permission, semantic views"`

---

### Task 5: Route & Navigation Integration

**Depends on:** Task 1, Task 2, Task 3, Task 4
**Files:**
- Modify: `frontend/src/App.tsx:1-37`（追加 import 和 Route）
- Modify: `frontend/src/layouts/ProjectLayout.tsx:1-14`（追加 import 和图标）, `frontend/src/layouts/ProjectLayout.tsx:51-59`（追加菜单项）

- [ ] **Step 1: 更新 App.tsx — 注册 4 个新页面的路由**
文件: `frontend/src/App.tsx`

```typescript
import React from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import RootLayout from './layouts/RootLayout';
import ProjectLayout from './layouts/ProjectLayout';
import ProjectList from './pages/ProjectList';
import Dashboard from './pages/Dashboard';
import GraphExplorer from './pages/GraphExplorer';
import NodeBrowser from './pages/NodeBrowser';
import ApkManager from './pages/ApkManager';
import About from './pages/About';
import ChainExplorer from './pages/ChainExplorer';
import StringSearch from './pages/StringSearch';
import PatternSearch from './pages/PatternSearch';
import SecurityAssessment from './pages/SecurityAssessment';
import EntryPointAnalysis from './pages/EntryPointAnalysis';
import FrameworkDetection from './pages/FrameworkDetection';
import AnalysisDashboard from './pages/AnalysisDashboard';

const App: React.FC = () => (
  <BrowserRouter>
    <Routes>
      <Route element={<RootLayout />}>
        <Route path="/" element={<ProjectList />} />
        <Route path="/projects" element={<ProjectList />} />
        <Route path="/about" element={<About />} />
      </Route>
      <Route path="/projects/:projectId" element={<ProjectLayout />}>
        <Route index element={<Dashboard />} />
        <Route path="chain" element={<ChainExplorer />} />
        <Route path="strings" element={<StringSearch />} />
        <Route path="patterns" element={<PatternSearch />} />
        <Route path="security" element={<SecurityAssessment />} />
        <Route path="entrypoints" element={<EntryPointAnalysis />} />
        <Route path="frameworks" element={<FrameworkDetection />} />
        <Route path="analysis" element={<AnalysisDashboard />} />
        <Route path="graph" element={<GraphExplorer />} />
        <Route path="nodes" element={<NodeBrowser />} />
        <Route path="upload" element={<ApkManager />} />
      </Route>
    </Routes>
  </BrowserRouter>
);

export default App;
```

- [ ] **Step 2: 更新 ProjectLayout.tsx — 追加导航菜单项和图标 import**
文件: `frontend/src/layouts/ProjectLayout.tsx`

```typescript
import React, { useEffect, useState, useCallback } from 'react';
import { Layout, Menu, Typography, Space, Spin, Tag } from 'antd';
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
  SwapRightOutlined,
  SearchOutlined,
  BugOutlined,
  ShieldOutlined,
  RocketOutlined,
  AppstoreOutlined,
  NodeIndexOutlined,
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

  const loadProject = useCallback(async () => {
    if (!projectId) return;
    try {
      const data = await getProject(projectId);
      setProject(data);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadProject();
  }, [loadProject]);

  const basePath = `/projects/${projectId}`;
  const sideMenuItems = [
    { key: basePath, icon: <DashboardOutlined />, label: 'Dashboard' },
    { key: `${basePath}/chain`, icon: <SwapRightOutlined />, label: 'Chain Explorer' },
    { key: `${basePath}/analysis`, icon: <NodeIndexOutlined />, label: 'Analysis' },
    { key: `${basePath}/security`, icon: <ShieldOutlined />, label: 'Security' },
    { key: `${basePath}/entrypoints`, icon: <RocketOutlined />, label: 'Entry Points' },
    { key: `${basePath}/frameworks`, icon: <AppstoreOutlined />, label: 'Frameworks' },
    { key: `${basePath}/strings`, icon: <SearchOutlined />, label: 'String Search' },
    { key: `${basePath}/patterns`, icon: <BugOutlined />, label: 'Pattern Search' },
    { key: `${basePath}/graph`, icon: <ApartmentOutlined />, label: 'Graph Explorer' },
    { key: `${basePath}/nodes`, icon: <TableOutlined />, label: 'Node Browser' },
    { key: `${basePath}/upload`, icon: <UploadOutlined />, label: 'Upload APK' },
  ];

  const activeSideKey = location.pathname === basePath
    ? basePath
    : sideMenuItems.find((m) => location.pathname.startsWith(m.key) && m.key !== basePath)?.key ?? basePath;

  const activeTopKey = '/projects';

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
            ) : project ? (
              <div>
                <div style={{ fontSize: 14, fontWeight: 600, color: '#1e293b', marginBottom: 4 }}>{project.name}</div>
                <Space size={4}>
                  <Tag color="blue" style={{ fontSize: 10, padding: '0 4px' }}>{project.nodeCount ?? 0} nodes</Tag>
                  <Tag color="cyan" style={{ fontSize: 10, padding: '0 4px' }}>{project.edgeCount ?? 0} edges</Tag>
                </Space>
              </div>
            ) : (
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>Project not found</Typography.Text>
            )}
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
          {loading ? <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div> : <Outlet />}
        </Content>
      </Layout>
    </Layout>
  );
};

export default ProjectLayout;
```

- [ ] **Step 3: 验证前端完整构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 4: 提交**
Run: `git add frontend/src/App.tsx frontend/src/layouts/ProjectLayout.tsx && git commit -m "feat(frontend): integrate 4 new analysis pages into routing and navigation"`
