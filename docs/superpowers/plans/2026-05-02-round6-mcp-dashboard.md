# Round 6: MCP Completion + Dashboard Enhancement

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为 MCP Server 添加 R4 的 4 个缺失工具（入口点、安全评估、框架检测、项目对比），升级 Dashboard 展示安全风险和快速分析概览。

**Architecture:** MCP Server 新增 4 个 tool 定义 → 调用现有 REST API (`/entrypoints`, `/security/assessment`, `/patterns/detect`, `/diff`) → 返回 JSON 结果。Dashboard 在加载时并行调用 `getSecurityAssessment` + `getEntryPoints` + `detectFrameworkPatterns`，用 Statistic 卡片展示摘要，点击导航到详细页面。

**Tech Stack:** TypeScript 5, @modelcontextprotocol/sdk 1.12, zod 3.24, React 19, Ant Design 6

**Risks:**
- Dashboard 新增 3 个并行 API 调用可能拖慢首屏 → 缓解：用 Promise.allSettled 容错 + 单独 loading 状态
- MCP Server 编译需要 Node.js 环境 → 缓解：已有 tsconfig.json 和 node_modules

---

### Task 1: Add R4 Tools to MCP Server

**Depends on:** None
**Files:**
- Modify: `mcp-server/src/index.ts:126-135`（在 `batch_query` 工具之后、`main()` 函数之前插入 4 个新工具）

- [ ] **Step 1: 在 MCP Server 添加 4 个新工具 — 入口点、安全评估、框架检测、项目对比**

文件: `mcp-server/src/index.ts`（在 `batch_query` 工具定义之后、`async function main()` 之前插入）

```typescript
server.tool("analyze_entrypoints", "Identify Android app entry points: activities, services, receivers, providers with their reachable call chains", {
  projectId: z.string().optional().describe("Project ID to analyze"),
}, async (params) => {
  return textResult(await callAPI("/entrypoints", { projectId: params.projectId }));
});

server.tool("assess_security", "Run security risk assessment: detect hardcoded keys, insecure networking, WebView vulnerabilities, dynamic loading, anti-debugging", {
  projectId: z.string().optional().describe("Project ID to assess"),
}, async (params) => {
  return textResult(await callAPI("/security/assessment", { projectId: params.projectId }));
});

server.tool("detect_frameworks", "Detect Android frameworks and libraries used: OkHttp, Retrofit, Gson, Dagger, Room, and anti-analysis techniques", {
  projectId: z.string().optional().describe("Project ID to analyze"),
}, async (params) => {
  return textResult(await callAPI("/patterns/detect", { projectId: params.projectId }));
});

server.tool("compare_projects", "Compare two APK versions to identify added, removed, and common code nodes", {
  projectA: z.string().describe("First project ID (older version)"),
  projectB: z.string().describe("Second project ID (newer version)"),
}, async (params) => {
  return textResult(await callAPI("/diff", { projectA: params.projectA, projectB: params.projectB }));
});
```

- [ ] **Step 2: 验证 MCP Server 编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/mcp-server && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error"

- [ ] **Step 3: 提交**
Run: `git add mcp-server/src/index.ts && git commit -m "feat(mcp): add entry points, security, frameworks, and diff tools"`

---

### Task 2: Enhance Dashboard with Analysis Summary

**Depends on:** None
**Files:**
- Modify: `frontend/src/pages/Dashboard.tsx`（完整重写）

- [ ] **Step 1: 重写 Dashboard — 添加安全风险、入口点、框架检测的快速概览卡片**

文件: `frontend/src/pages/Dashboard.tsx`（完整替换）

```typescript
import React, { useEffect, useState } from 'react';
import { Card, Col, Row, Statistic, Typography, Tag, Alert, Button, Space, Spin } from 'antd';
import {
  ApartmentOutlined,
  NodeIndexOutlined,
  CloudUploadOutlined,
  DownloadOutlined,
  ShieldOutlined,
  RocketOutlined,
  AppstoreOutlined,
  WarningOutlined,
  CheckCircleOutlined,
} from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { getGraphStats, exportGraph, getSecurityAssessment, getEntryPoints, detectFrameworkPatterns } from '../services/api';
import type { GraphStats, SecurityAssessmentResult, EntryPointResult, PatternDetectionResult } from '../types';

const { Title, Text } = Typography;

const cardStyle: React.CSSProperties = {
  borderRadius: 8,
  border: '1px solid #e2e8f0',
};

const riskColors: Record<string, string> = {
  critical: '#dc2626', high: '#ef4444', medium: '#f59e0b', low: '#3b82f6', clean: '#10b981', unknown: '#6b7280',
};

const Dashboard: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [security, setSecurity] = useState<SecurityAssessmentResult | null>(null);
  const [entryPoints, setEntryPoints] = useState<EntryPointResult | null>(null);
  const [frameworks, setFrameworks] = useState<PatternDetectionResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [dbConnected, setDbConnected] = useState(true);
  const navigate = useNavigate();
  const base = `/projects/${projectId}`;

  useEffect(() => {
    if (!projectId) { setLoading(false); return; }
    Promise.allSettled([
      getGraphStats(projectId).then((data) => { setStats(data); setDbConnected(data.neo4jConnected !== false); }),
      getSecurityAssessment(projectId).then(setSecurity).catch(() => {}),
      getEntryPoints(projectId).then(setEntryPoints).catch(() => {}),
      detectFrameworkPatterns(projectId).then(setFrameworks).catch(() => {}),
    ]).finally(() => setLoading(false));
  }, [projectId]);

  const riskLevel = security?.riskLevel ?? 'unknown';

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>Dashboard</Title>

      {!dbConnected && (
        <Alert type="warning" message="Neo4j database is not connected"
          description="Start Neo4j with `docker compose up -d` to enable graph features."
          showIcon style={{ marginBottom: 20, borderRadius: 4 }} />
      )}

      {security && riskLevel !== 'clean' && riskLevel !== 'unknown' && (
        <Alert
          type={riskLevel === 'critical' || riskLevel === 'high' ? 'error' : 'warning'}
          message={`Security Risk: ${riskLevel.toUpperCase()}`}
          description={`${security.totalFindings} issues found (${security.highSeverityCount} high, ${security.mediumSeverityCount} medium). Click to view details.`}
          showIcon icon={riskLevel === 'critical' || riskLevel === 'high' ? <WarningOutlined /> : <ShieldOutlined />}
          style={{ marginBottom: 16, cursor: 'pointer', borderRadius: 4 }}
          onClick={() => navigate(`${base}/security`)}
        />
      )}

      <Row gutter={16}>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/graph`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic title="Total Nodes" value={stats?.totalNodes ?? 0}
              prefix={<NodeIndexOutlined style={{ color: '#2563eb' }} />}
              loading={loading} valueStyle={{ color: '#2563eb' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/graph`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic title="Total Edges" value={stats?.totalEdges ?? 0}
              prefix={<ApartmentOutlined style={{ color: '#0891b2' }} />}
              loading={loading} valueStyle={{ color: '#0891b2' }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/security`)} style={{
            ...cardStyle,
            border: security && riskLevel !== 'clean' && riskLevel !== 'unknown' ? `2px solid ${riskColors[riskLevel]}` : cardStyle.border,
          }} styles={{ body: { padding: 20 } }}>
            <Statistic title="Security Risk" value={riskLevel.toUpperCase()}
              prefix={<ShieldOutlined style={{ color: riskColors[riskLevel] }} />}
              loading={loading} valueStyle={{ color: riskColors[riskLevel], fontSize: 20, fontWeight: 700 }} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate(`${base}/upload`)} style={cardStyle} styles={{ body: { padding: 20 } }}>
            <Statistic title="Upload" value="APK"
              prefix={<CloudUploadOutlined style={{ color: '#d97706' }} />}
              valueStyle={{ fontSize: 24, color: '#d97706' }} />
          </Card>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginTop: 16 }}>
        <Col span={8}>
          <Card hoverable onClick={() => navigate(`${base}/entrypoints`)} style={cardStyle} styles={{ body: { padding: 16 } }}
            title={<Space><RocketOutlined /><Text style={{ fontSize: 14 }}>Entry Points</Text></Space>}
            size="small">
            {entryPoints ? (
              <Space direction="vertical" size={4}>
                <Text strong style={{ fontSize: 24 }}>{entryPoints.totalEntryPoints}</Text>
                <Space size={4}>
                  {Object.entries(entryPoints.countByType).map(([t, c]) => (
                    <Tag key={t} style={{ fontSize: 10 }}>{c} {t.replace('Node', '')}s</Tag>
                  ))}
                </Space>
              </Space>
            ) : <Spin size="small" />}
          </Card>
        </Col>
        <Col span={8}>
          <Card hoverable onClick={() => navigate(`${base}/frameworks`)} style={cardStyle} styles={{ body: { padding: 16 } }}
            title={<Space><AppstoreOutlined /><Text style={{ fontSize: 14 }}>Frameworks</Text></Space>}
            size="small">
            {frameworks ? (
              <Space direction="vertical" size={4}>
                <Text strong style={{ fontSize: 24 }}>{frameworks.totalFrameworks}</Text>
                <Space size={4} wrap>
                  {frameworks.categories.slice(0, 4).map((c) => (
                    <Tag key={c} style={{ fontSize: 10 }}>{c}</Tag>
                  ))}
                </Space>
              </Space>
            ) : <Spin size="small" />}
          </Card>
        </Col>
        <Col span={8}>
          <Card hoverable onClick={() => navigate(`${base}/security`)} style={cardStyle} styles={{ body: { padding: 16 } }}
            title={<Space><ShieldOutlined /><Text style={{ fontSize: 14 }}>Security Findings</Text></Space>}
            size="small">
            {security ? (
              <Space direction="vertical" size={4}>
                <Space>
                  <Text strong style={{ fontSize: 24, color: riskColors[riskLevel] }}>{security.totalFindings}</Text>
                  <Text type="secondary">issues</Text>
                </Space>
                <Space size={4}>
                  <Tag color="red" style={{ fontSize: 10 }}>{security.highSeverityCount} high</Tag>
                  <Tag color="orange" style={{ fontSize: 10 }}>{security.mediumSeverityCount} medium</Tag>
                </Space>
              </Space>
            ) : <Spin size="small" />}
          </Card>
        </Col>
      </Row>

      <Row gutter={16} style={{ marginTop: 16 }}>
        <Col>
          <Button type="default" icon={<DownloadOutlined />} onClick={async () => {
            try {
              const data = await exportGraph('json', projectId);
              const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
              const url = URL.createObjectURL(blob);
              const a = document.createElement('a'); a.href = url; a.download = `codegraph-export-${projectId || 'all'}.json`; a.click();
              URL.revokeObjectURL(url);
            } catch { /* ignore */ }
          }}>Export JSON</Button>
        </Col>
        <Col>
          <Button type="default" onClick={async () => {
            try {
              const data = await exportGraph('csv', projectId);
              const nodes = data.nodes as Record<string, unknown>[];
              if (nodes.length === 0) return;
              const headers = Object.keys(nodes[0]);
              const csv = [headers.join(','), ...nodes.map((n) => headers.map((h) => JSON.stringify(n[h] ?? '')).join(','))].join('\n');
              const blob = new Blob([csv], { type: 'text/csv' });
              const url = URL.createObjectURL(blob);
              const a = document.createElement('a'); a.href = url; a.download = `codegraph-nodes-${projectId || 'all'}.csv`; a.click();
              URL.revokeObjectURL(url);
            } catch { /* ignore */ }
          }}>Export CSV</Button>
        </Col>
      </Row>

      {stats && Object.keys(stats.nodesByType).length > 0 && (
        <>
          <Title level={5} style={{ marginTop: 28, color: '#475569' }}>Nodes by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.nodesByType).map(([type, count]) => (
              <Col key={type}><Tag color="blue" style={{ fontSize: 13, padding: '4px 12px' }}>{type}: {String(count)}</Tag></Col>
            ))}
          </Row>
          <Title level={5} style={{ marginTop: 20, color: '#475569' }}>Edges by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.edgesByType).map(([type, count]) => (
              <Col key={type}><Tag color="cyan" style={{ fontSize: 13, padding: '4px 12px' }}>{type}: {String(count)}</Tag></Col>
            ))}
          </Row>
        </>
      )}
    </div>
  );
};

export default Dashboard;
```

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/Dashboard.tsx && git commit -m "feat(frontend): enhance Dashboard with security risk, entry points, and framework summary"`

---

### Task 3: Update ROADMAP

**Depends on:** Task 1, Task 2
**Files:**
- Modify: `docs/ROADMAP.md`（追加 R5-R6 完成记录）

- [ ] **Step 1: 更新 ROADMAP 追加 R5 和 R6 完成记录**

文件: `docs/ROADMAP.md`（在文件末尾 `## 成功指标` 之前插入）

在 ROADMAP 的 `## Round 4` 部分之后、`## Round 优先级排序` 之前，追加：

```markdown

---

## Round 5: Frontend Analysis Pages ✅ COMPLETED

**目标：** 为 Round 1-4 的 10+ 个后端分析 API 构建完整的前端 UI 页面

**交付内容：**
- Security Assessment 页面 — 安全漏洞检测 + 风险等级仪表盘
- Entry Points 页面 — Activity/Service/Receiver/Provider 入口分析
- Framework Detection 页面 — 框架识别 + 反分析技术检测
- Analysis Dashboard 页面 — 综合分析面板（可达性/权限/语义/调用者）
- 路由和导航集成 — 4 个新页面加入侧边栏导航

## Round 6: MCP Completion + Dashboard Enhancement ✅ COMPLETED

**目标：** 补全 MCP Server 的 R4 工具，升级 Dashboard 为智能分析概览

**交付内容：**
- MCP Server 新增 4 个工具：analyze_entrypoints, assess_security, detect_frameworks, compare_projects
- Dashboard 增强：安全风险指示器、入口点摘要、框架检测摘要、Security Alert 横幅
```

- [ ] **Step 2: 提交**
Run: `git add docs/ROADMAP.md && git commit -m "docs: update ROADMAP with Round 5 and Round 6 completion"`
