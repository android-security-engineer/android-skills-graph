# Round 9: UX Enhancement — Diff UI + Charts + CLAUDE.md + CORS

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐 3 个 UX 缺口（跨项目对比页面、安全数据可视化、CORS 生产配置）+ 添加 CLAUDE.md 项目引导。所有后端 API 和类型已就绪，只需创建前端页面和修改配置。

**Architecture:** ProjectDiff 页面：用户选择两个项目 → 调用 getCrossProjectDiff API → 展示 added/removed/common 统计和列表。安全图表：在 SecurityAssessment 页面添加 ECharts 饼图展示 severity 分布。CORS：读取环境变量 CORS_ORIGINS，默认允许 localhost + Docker 网络。CLAUDE.md：总结项目架构、开发流程、关键约定。

**Tech Stack:** React 19, Ant Design 6, ECharts 6, echarts-for-react 3, Spring Boot 3.3

**Risks:**
- ECharts 已安装但未在 SecurityAssessment 中使用 → 缓解：echarts-for-react 已在 dependencies
- ProjectDiff 需要项目列表供用户选择 → 缓解：已有 listProjects API

---

### Task 1: Cross-Project Diff Page

**Depends on:** None
**Files:**
- Create: `frontend/src/pages/ProjectDiff.tsx`
- Modify: `frontend/src/App.tsx` (add import + route)
- Modify: `frontend/src/layouts/ProjectLayout.tsx` (add nav item)

- [ ] **Step 1: 创建 ProjectDiff.tsx — 跨项目对比页面**

```typescript
import React, { useState, useEffect } from 'react';
import { Typography, Card, Row, Col, Statistic, Select, Table, Tag, Space, Spin, Empty } from 'antd';
import { SwapOutlined, PlusOutlined, MinusOutlined, LinkOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';
import { getCrossProjectDiff, listProjects } from '../services/api';
import type { ProjectDiffResult, Project } from '../types';

const { Title, Text } = Typography;

const ProjectDiff: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [projects, setProjects] = useState<Project[]>([]);
  const [projectA, setProjectA] = useState<string | undefined>(projectId);
  const [projectB, setProjectB] = useState<string | undefined>();
  const [diff, setDiff] = useState<ProjectDiffResult | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    listProjects().then(setProjects).catch(() => {});
  }, []);

  useEffect(() => {
    if (!projectA || !projectB || projectA === projectB) {
      setDiff(null);
      return;
    }
    setLoading(true);
    getCrossProjectDiff(projectA, projectB)
      .then(setDiff)
      .catch(() => setDiff(null))
      .finally(() => setLoading(false));
  }, [projectA, projectB]);

  const projectOptions = projects.map((p) => ({
    value: p.id,
    label: p.name || p.id,
  }));

  const addedColumns = [
    { title: '#', key: 'idx', width: 50, render: (_: unknown, __: unknown, i: number) => i + 1 },
    { title: 'Added Node', dataIndex: 'node', key: 'node', ellipsis: true,
      render: (text: string) => <Text style={{ fontSize: 12 }}>{text}</Text> },
  ];

  const removedColumns = [
    { title: '#', key: 'idx', width: 50, render: (_: unknown, __: unknown, i: number) => i + 1 },
    { title: 'Removed Node', dataIndex: 'node', key: 'node', ellipsis: true,
      render: (text: string) => <Text style={{ fontSize: 12 }}>{text}</Text> },
  ];

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <SwapOutlined style={{ marginRight: 8 }} />Project Diff
      </Title>

      <Card style={{ marginBottom: 16, borderRadius: 4, border: '1px solid #e2e8f0' }}
            styles={{ body: { padding: 16 } }}>
        <Row gutter={16} align="middle">
          <Col span={10}>
            <Text strong style={{ display: 'block', marginBottom: 4 }}>Project A (base)</Text>
            <Select style={{ width: '100%' }} placeholder="Select base project"
                    value={projectA} onChange={setProjectA} options={projectOptions}
                    showSearch optionFilterProp="label" />
          </Col>
          <Col span={4} style={{ textAlign: 'center' }}>
            <SwapOutlined style={{ fontSize: 24, color: '#64748b', marginTop: 20 }} />
          </Col>
          <Col span={10}>
            <Text strong style={{ display: 'block', marginBottom: 4 }}>Project B (target)</Text>
            <Select style={{ width: '100%' }} placeholder="Select target project"
                    value={projectB} onChange={setProjectB} options={projectOptions}
                    showSearch optionFilterProp="label" />
          </Col>
        </Row>
      </Card>

      {loading && <div style={{ textAlign: 'center', padding: 40 }}><Spin size="large" /></div>}

      {!loading && diff && (
        <>
          <Row gutter={16} style={{ marginBottom: 16 }}>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Added" value={diff.totalAdded}
                  prefix={<PlusOutlined style={{ color: '#10b981' }} />}
                  valueStyle={{ color: '#10b981' }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Removed" value={diff.totalRemoved}
                  prefix={<MinusOutlined style={{ color: '#ef4444' }} />}
                  valueStyle={{ color: '#ef4444' }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Common" value={diff.common}
                  prefix={<LinkOutlined style={{ color: '#2563eb' }} />}
                  valueStyle={{ color: '#2563eb' }} />
              </Card>
            </Col>
            <Col span={6}>
              <Card styles={{ body: { padding: 20 } }}>
                <Statistic title="Summary" value={diff.summary}
                  valueStyle={{ fontSize: 12, color: '#64748b' }} />
              </Card>
            </Col>
          </Row>

          <Row gutter={16}>
            <Col span={12}>
              <Card title={<Space><PlusOutlined style={{ color: '#10b981' }} />Added in B</Space>}
                    size="small" style={{ borderRadius: 4 }}>
                {diff.added.length > 0 ? (
                  <Table dataSource={diff.added.map((n, i) => ({ key: i, node: n }))}
                         columns={addedColumns} size="small" pagination={{ pageSize: 10 }} />
                ) : <Empty description="No additions" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
              </Card>
            </Col>
            <Col span={12}>
              <Card title={<Space><MinusOutlined style={{ color: '#ef4444' }} />Removed in B</Space>}
                    size="small" style={{ borderRadius: 4 }}>
                {diff.removed.length > 0 ? (
                  <Table dataSource={diff.removed.map((n, i) => ({ key: i, node: n }))}
                         columns={removedColumns} size="small" pagination={{ pageSize: 10 }} />
                ) : <Empty description="No removals" image={Empty.PRESENTED_IMAGE_SIMPLE} />}
              </Card>
            </Col>
          </Row>
        </>
      )}

      {!loading && !diff && projectA && projectB && (
        <Empty description="Select two different projects to compare" />
      )}
    </div>
  );
};

export default ProjectDiff;
```

- [ ] **Step 2: 注册路由到 App.tsx**

文件: `frontend/src/App.tsx`

添加 import:
```typescript
import ProjectDiff from './pages/ProjectDiff';
```

添加 route（在 `<Route path="upload" .../>` 之后）:
```typescript
        <Route path="diff" element={<ProjectDiff />} />
```

- [ ] **Step 3: 添加导航到 ProjectLayout.tsx**

文件: `frontend/src/layouts/ProjectLayout.tsx`

添加 icon import:
```typescript
  SwapOutlined,
```

在 sideMenuItems 数组中（在 upload 项之后）添加:
```typescript
    { key: `${basePath}/diff`, icon: <SwapOutlined />, label: 'Project Diff' },
```

- [ ] **Step 4: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 5: 提交**
Run: `git add frontend/src/pages/ProjectDiff.tsx frontend/src/App.tsx frontend/src/layouts/ProjectLayout.tsx && git commit -m "feat(frontend): add cross-project diff page with side-by-side comparison"`

---

### Task 2: Security Assessment Charts

**Depends on:** None
**Files:**
- Modify: `frontend/src/pages/SecurityAssessment.tsx`

- [ ] **Step 1: 在 SecurityAssessment 页面添加 severity 分布饼图**

文件: `frontend/src/pages/SecurityAssessment.tsx`

在 import 区添加:
```typescript
import ReactECharts from 'echarts-for-react';
```

在 `const showRiskAlert = ...` 之前（columns 定义之后），添加图表配置:
```typescript
  const severityChartOption = data && data.findings.length > 0 ? {
    tooltip: { trigger: 'item' as const, formatter: '{b}: {c} ({d}%)' },
    legend: { bottom: 0, type: 'scroll' as const },
    series: [{
      type: 'pie',
      radius: ['40%', '70%'],
      avoidLabelOverlap: false,
      label: { show: true, formatter: '{b}: {c}' },
      data: Object.entries(
        data.findings.reduce((acc, f) => {
          acc[f.severity] = (acc[f.severity] || 0) + 1;
          return acc;
        }, {} as Record<string, number>)
      ).map(([name, value]) => ({
        name: name.charAt(0).toUpperCase() + name.slice(1),
        value,
        itemStyle: { color: severityColors[name] || '#6b7280' },
      })),
    }],
  } : null;
```

在 findings Table 之前（categories 区之后），添加图表渲染:
```tsx
      {severityChartOption && (
        <Card title="Severity Distribution" size="small"
              style={{ marginBottom: 16, borderRadius: 4, maxWidth: 500 }}>
          <ReactECharts option={severityChartOption} style={{ height: 250 }} />
        </Card>
      )}
```

- [ ] **Step 2: 验证前端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit 2>&1 | head -10`
Expected:
  - Exit code: 0
  - Output does NOT contain: "error TS"

- [ ] **Step 3: 提交**
Run: `git add frontend/src/pages/SecurityAssessment.tsx && git commit -m "feat(frontend): add severity distribution pie chart to Security Assessment"`

---

### Task 3: CLAUDE.md Project Guide

**Depends on:** None
**Files:**
- Create: `CLAUDE.md`

- [ ] **Step 1: 创建 CLAUDE.md — 项目架构和开发指南**

```markdown
# Code Graph

APK reverse engineering code knowledge graph query engine for AI agents.

## Architecture

- **Backend**: Java 21, Spring Boot 3.3, Neo4j 5 (Maven multi-module)
  - `graph-model` — Shared data models (BaseNode, BaseEdge)
  - `parser-smali` — DEX/Smali parsing (Baksmali)
  - `parser-native` — Native SO parsing
  - `parser-apk` — APK manifest parsing
  - `cross-layer` — JNI bridge analysis
  - `graph-store` — Neo4j repository + analysis engines (SecurityAnalyzer, PatternKnowledgeBase, SemanticAnalyzer)
  - `web-server` — REST API controllers + MCP Server config
- **Frontend**: React 19, Ant Design 6, TypeScript 6, Vite 8, AntV G6 (graph viz), ECharts
- **MCP Server**: TypeScript, `@modelcontextprotocol/sdk`, 16 tools for agent integration

## Development

```bash
# Backend (port 43230)
mvn spring-boot:run -pl web-server

# Frontend (port 43231, proxies /api to backend)
cd frontend && npm run dev

# Tests
mvn test -B                    # Backend (17 tests)
cd frontend && npm test         # Frontend (13 tests)

# Docker full stack
docker compose up -d            # Neo4j + backend + frontend
```

## Key Conventions

- All API responses use `{ success, message, data }` envelope via `ApiResponse<T>` record
- Exceptions propagate to `@ControllerAdvice` (NodeNotFoundException → 404, Neo4j errors → 503)
- Every endpoint has `@Operation` OpenAPI annotation for Swagger UI at `/swagger-ui.html`
- Frontend pages are in `src/pages/`, types in `src/types/index.ts`, API calls in `src/services/api.ts`
- MCP tools proxy REST API endpoints — no direct database access
- Project isolation: all graph queries support optional `projectId` parameter

## API Endpoints (24 total)

Key groups: `/stats`, `/nodes/*`, `/search`, `/strings`, `/patterns/*`, `/chain/*`, `/entrypoints`, `/security/*`, `/diff`, `/batch`, `/export`
```

- [ ] **Step 2: 提交**
Run: `git add CLAUDE.md && git commit -m "docs: add CLAUDE.md with project architecture and development guide"`

---

### Task 4: Production CORS Configuration

**Depends on:** None
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/config/CorsConfig.java`

- [ ] **Step 1: 修改 CorsConfig — 从环境变量读取 allowed origins**

文件: `web-server/src/main/java/com/codegraph/web/config/CorsConfig.java`（完整替换）

```java
package com.codegraph.web.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

@Configuration
public class CorsConfig {

    @Bean
    public CorsFilter corsFilter() {
        String originsEnv = System.getenv("CORS_ORIGINS");
        List<String> origins = originsEnv != null && !originsEnv.isBlank()
            ? List.of(originsEnv.split(","))
            : List.of("http://localhost:43231", "http://localhost:80");

        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return new CorsFilter(source);
    }
}
```

- [ ] **Step 2: 验证后端编译**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn compile -pl web-server -am -q 2>&1 | tail -3`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 3: 提交**
Run: `git add web-server/src/main/java/com/codegraph/web/config/CorsConfig.java && git commit -m "fix(api): make CORS origins configurable via CORS_ORIGINS env variable"`
