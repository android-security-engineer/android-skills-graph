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
const SkillMap = lazy(() => import('./pages/SkillMap'));
const SkillCoverage = lazy(() => import('./pages/SkillCoverage'));
const SecurityView = lazy(() => import('./pages/SecurityView'));
const EntryPointsView = lazy(() => import('./pages/EntryPointsView'));
const FrameworksView = lazy(() => import('./pages/FrameworksView'));
const CryptoChains = lazy(() => import('./pages/CryptoChains'));
const NetworkView = lazy(() => import('./pages/NetworkView'));
const TaintView = lazy(() => import('./pages/TaintView'));
const AntiREView = lazy(() => import('./pages/AntiREView'));
const AttackSurfaceView = lazy(() => import('./pages/AttackSurfaceView'));
const MalwareView = lazy(() => import('./pages/MalwareView'));
const ConfigAuditView = lazy(() => import('./pages/ConfigAuditView'));
const SecretsView = lazy(() => import('./pages/SecretsView'));
const SimilarityView = lazy(() => import('./pages/SimilarityView'));
const BackgroundView = lazy(() => import('./pages/BackgroundView'));
const PermissionsFlowView = lazy(() => import('./pages/PermissionsFlowView'));
const ResourceRefsView = lazy(() => import('./pages/ResourceRefsView'));
const JniView = lazy(() => import('./pages/JniView'));
const ChainTrace = lazy(() => import('./pages/ChainTrace'));
const UploadView = lazy(() => import('./pages/UploadView'));
const ObfuscationView = lazy(() => import('./pages/ObfuscationView'));
const DeadCodeView = lazy(() => import('./pages/DeadCodeView'));
const KbRelationsView = lazy(() => import('./pages/KbRelationsView'));
const CrossKbLinksView = lazy(() => import('./pages/CrossKbLinksView'));
const SystemAdminView = lazy(() => import('./pages/SystemAdminView'));
const ApiEvolutionView = lazy(() => import('./pages/ApiEvolutionView'));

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
        <Route path="skills/map" element={<SkillMap />} />
        <Route path="skills/explorer" element={<SkillExplorer />} />
        <Route path="skills/coverage" element={<SkillCoverage />} />
        <Route path="diff" element={<ProjectDiff />} />
        <Route path="hierarchy" element={<HierarchyView />} />
        <Route path="strings-intel" element={<StringIntelligence />} />
        <Route path="security" element={<SecurityView />} />
        <Route path="entrypoints" element={<EntryPointsView />} />
        <Route path="frameworks" element={<FrameworksView />} />
        <Route path="crypto" element={<CryptoChains />} />
        <Route path="network" element={<NetworkView />} />
        <Route path="taint" element={<TaintView />} />
        <Route path="anti-re" element={<AntiREView />} />
        <Route path="attack-surface" element={<AttackSurfaceView />} />
        <Route path="malware" element={<MalwareView />} />
        <Route path="config-security" element={<ConfigAuditView />} />
        <Route path="secrets" element={<SecretsView />} />
        <Route path="similarity" element={<SimilarityView />} />
        <Route path="background" element={<BackgroundView />} />
        <Route path="permissions-flow" element={<PermissionsFlowView />} />
        <Route path="resource-refs" element={<ResourceRefsView />} />
        <Route path="jni-interaction" element={<JniView />} />
        <Route path="chain" element={<ChainTrace />} />
        <Route path="upload" element={<UploadView />} />
        <Route path="obfuscation" element={<ObfuscationView />} />
        <Route path="deadcode" element={<DeadCodeView />} />
        <Route path="kb-relations" element={<KbRelationsView />} />
        <Route path="cross-kb-links" element={<CrossKbLinksView />} />
        <Route path="system" element={<SystemAdminView />} />
        <Route path="api-evolution" element={<ApiEvolutionView />} />
      </Route>
    </Routes>
    </Suspense>
  </BrowserRouter>
  </ErrorBoundary>
);

export default App;
