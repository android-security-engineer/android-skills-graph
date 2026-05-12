import React, { Component, Suspense, lazy } from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { Spin } from 'antd';
import RootLayout from './layouts/RootLayout';
import ProjectLayout from './layouts/ProjectLayout';

const ProjectList = lazy(() => import('./pages/ProjectList'));
const About = lazy(() => import('./pages/About'));
const Home = lazy(() => import('./pages/Home'));
const Dashboard = lazy(() => import('./pages/Dashboard'));
const StringSearch = lazy(() => import('./pages/StringSearch'));
const PatternSearch = lazy(() => import('./pages/PatternSearch'));
const SkillAnalysis = lazy(() => import('./pages/SkillAnalysis'));
const GraphExplorer = lazy(() => import('./pages/GraphExplorer'));
const NodeBrowser = lazy(() => import('./pages/NodeBrowser'));
const SkillManager = lazy(() => import('./pages/SkillManager'));
const ProjectDiff = lazy(() => import('./pages/ProjectDiff'));
const HierarchyView = lazy(() => import('./pages/HierarchyView'));
const StringIntelligence = lazy(() => import('./pages/StringIntelligence'));
const SkillExplorer = lazy(() => import('./pages/SkillExplorer'));
const SkillCoverage = lazy(() => import('./pages/SkillCoverage'));

const PageLoader = () => (
  <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', height: '60vh' }}>
    <Spin size="large" />
  </div>
);

interface ErrorBoundaryState {
  hasError: boolean;
  error: string;
}

class ErrorBoundary extends Component<{ children: React.ReactNode }, ErrorBoundaryState> {
  state: ErrorBoundaryState = { hasError: false, error: '' };

  static getDerivedStateFromError(error: Error) {
    return { hasError: true, error: error.message };
  }

  render() {
    if (this.state.hasError) {
      return (
        <div style={{ padding: 48, textAlign: 'center' }}>
          <h2>Something went wrong</h2>
          <p style={{ color: '#64748b' }}>{this.state.error}</p>
          <button onClick={() => window.location.reload()} style={{ padding: '8px 16px', cursor: 'pointer' }}>
            Reload Page
          </button>
        </div>
      );
    }
    return this.props.children;
  }
}

const App: React.FC = () => (
  <ErrorBoundary>
  <BrowserRouter>
    <Suspense fallback={<PageLoader />}>
    <Routes>
      <Route element={<RootLayout />}>
        <Route path="/" element={<Home />} />
        <Route path="/projects" element={<ProjectList />} />
        <Route path="/about" element={<About />} />
      </Route>
      <Route path="/projects/:projectId" element={<ProjectLayout />}>
        <Route index element={<Dashboard />} />
        <Route path="strings" element={<StringSearch />} />
        <Route path="patterns" element={<PatternSearch />} />
        <Route path="analysis" element={<SkillAnalysis />} />
        <Route path="graph" element={<GraphExplorer />} />
        <Route path="nodes" element={<NodeBrowser />} />
        <Route path="skills" element={<SkillManager />} />
        <Route path="skills/explorer" element={<SkillExplorer />} />
        <Route path="skills/coverage" element={<SkillCoverage />} />
        <Route path="diff" element={<ProjectDiff />} />
        <Route path="hierarchy" element={<HierarchyView />} />
        <Route path="strings-intel" element={<StringIntelligence />} />
      </Route>
    </Routes>
    </Suspense>
  </BrowserRouter>
  </ErrorBoundary>
);

export default App;
