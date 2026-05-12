import React, { Component, Suspense, lazy } from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { Spin } from 'antd';
import RootLayout from './layouts/RootLayout';
import ProjectLayout from './layouts/ProjectLayout';

const ProjectList = lazy(() => import('./pages/ProjectList'));
const About = lazy(() => import('./pages/About'));
const Home = lazy(() => import('./pages/Home'));
const Dashboard = lazy(() => import('./pages/Dashboard'));
const ChainExplorer = lazy(() => import('./pages/ChainExplorer'));
const StringSearch = lazy(() => import('./pages/StringSearch'));
const PatternSearch = lazy(() => import('./pages/PatternSearch'));
const SecurityAssessment = lazy(() => import('./pages/SecurityAssessment'));
const EntryPointAnalysis = lazy(() => import('./pages/EntryPointAnalysis'));
const FrameworkDetection = lazy(() => import('./pages/FrameworkDetection'));
const AnalysisDashboard = lazy(() => import('./pages/AnalysisDashboard'));
const GraphExplorer = lazy(() => import('./pages/GraphExplorer'));
const NodeBrowser = lazy(() => import('./pages/NodeBrowser'));
const ApkManager = lazy(() => import('./pages/ApkManager'));
const ProjectDiff = lazy(() => import('./pages/ProjectDiff'));
const CryptoChainAnalysis = lazy(() => import('./pages/CryptoChainAnalysis'));
const NetworkEndpoints = lazy(() => import('./pages/NetworkEndpoints'));
const TaintAnalysisPage = lazy(() => import('./pages/TaintAnalysisPage'));
const HierarchyView = lazy(() => import('./pages/HierarchyView'));
const ObfuscationDashboard = lazy(() => import('./pages/ObfuscationDashboard'));
const DeadCodeReport = lazy(() => import('./pages/DeadCodeReport'));
const AntiREAnalysis = lazy(() => import('./pages/AntiREAnalysis'));
const ComponentExport = lazy(() => import('./pages/ComponentExport'));
const StringIntelligence = lazy(() => import('./pages/StringIntelligence'));
const MalwareScan = lazy(() => import('./pages/MalwareScan'));
const ConfigSecurity = lazy(() => import('./pages/ConfigSecurity'));
const SecretExtraction = lazy(() => import('./pages/SecretExtraction'));
const CodeSimilarity = lazy(() => import('./pages/CodeSimilarity'));
const BackgroundTasks = lazy(() => import('./pages/BackgroundTasks'));
const PermissionFlow = lazy(() => import('./pages/PermissionFlow'));
const ResourceRefs = lazy(() => import('./pages/ResourceRefs'));
const JniInteraction = lazy(() => import('./pages/JniInteraction'));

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
        <Route path="diff" element={<ProjectDiff />} />
        <Route path="crypto" element={<CryptoChainAnalysis />} />
        <Route path="network" element={<NetworkEndpoints />} />
        <Route path="taint" element={<TaintAnalysisPage />} />
        <Route path="hierarchy" element={<HierarchyView />} />
        <Route path="obfuscation" element={<ObfuscationDashboard />} />
        <Route path="deadcode" element={<DeadCodeReport />} />
        <Route path="anti-re" element={<AntiREAnalysis />} />
        <Route path="attack-surface" element={<ComponentExport />} />
        <Route path="strings-intel" element={<StringIntelligence />} />
        <Route path="malware" element={<MalwareScan />} />
        <Route path="config-security" element={<ConfigSecurity />} />
        <Route path="secrets" element={<SecretExtraction />} />
        <Route path="similarity" element={<CodeSimilarity />} />
        <Route path="background" element={<BackgroundTasks />} />
        <Route path="permissions-flow" element={<PermissionFlow />} />
        <Route path="resource-refs" element={<ResourceRefs />} />
        <Route path="jni-interaction" element={<JniInteraction />} />
      </Route>
    </Routes>
    </Suspense>
  </BrowserRouter>
  </ErrorBoundary>
);

export default App;
