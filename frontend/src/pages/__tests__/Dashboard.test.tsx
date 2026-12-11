import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import Dashboard from '../Dashboard';

// Mock ant-design icons to avoid missing icon issues in jsdom
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ApartmentOutlined: createIcon('ApartmentOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
    CloudUploadOutlined: createIcon('CloudUploadOutlined'),
    DownloadOutlined: createIcon('DownloadOutlined'),
    SafetyOutlined: createIcon('SafetyOutlined'),
    SafetyOutlined: createIcon('SafetyOutlined'),
    RocketOutlined: createIcon('RocketOutlined'),
    AppstoreOutlined: createIcon('AppstoreOutlined'),
    WarningOutlined: createIcon('WarningOutlined'),
    SearchOutlined: createIcon('SearchOutlined'),
    BugOutlined: createIcon('BugOutlined'),
    KeyOutlined: createIcon('KeyOutlined'),
    ClockCircleOutlined: createIcon('ClockCircleOutlined'),
    ApiOutlined: createIcon('ApiOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  getGraphStats: vi.fn(() => Promise.resolve({
    totalNodes: 150,
    totalEdges: 300,
    nodesByType: { Method: 100, Class: 50 },
    edgesByType: { CALLS: 300 },
    neo4jConnected: true,
  })),
  exportGraph: vi.fn(() => Promise.resolve({
    nodes: [],
    edges: [],
    format: 'json',
    totalNodes: 0,
    totalEdges: 0,
  })),
  getSecurityAssessment: vi.fn(() => Promise.resolve({
    findings: [],
    riskLevel: 'clean',
    highSeverityCount: 0,
    mediumSeverityCount: 0,
    totalFindings: 0,
    categories: [],
    totalScanned: 150,
    summary: 'No issues found',
  })),
  getEntryPoints: vi.fn(() => Promise.resolve({
    entryPoints: [],
    totalEntryPoints: 5,
    launcherCount: 1,
    countByType: { Activity: 3, Service: 2 },
    summary: '5 entry points',
  })),
  detectFrameworkPatterns: vi.fn(() => Promise.resolve({
    frameworks: [],
    totalFrameworks: 2,
    categories: ['Network', 'UI'],
    antiAnalysis: {
      techniques: [],
      totalTechniques: 0,
      hasAntiDebug: false,
      hasAntiHook: false,
      hasObfuscation: false,
      protectionLevel: 'none',
    },
    summary: '2 frameworks detected',
  })),
  scanMalware: vi.fn(() => Promise.resolve({ riskScore: 0 })),
  extractSecrets: vi.fn(() => Promise.resolve({ totalSecrets: 0 })),
  analyzeAntiRE: vi.fn(() => Promise.resolve({ totalDefenses: 0 })),
  analyzeBackgroundTasks: vi.fn(() => Promise.resolve({ totalTasks: 0 })),
  analyzeJniInteraction: vi.fn(() => Promise.resolve({ nativeMethodCount: 0, dynamicRegistrationCount: 0 })),
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderDashboard() {
  return render(
    <BrowserRouter>
      <Dashboard />
    </BrowserRouter>,
  );
}

describe('Dashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Dashboard title', async () => {
    renderDashboard();
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
  });

  test('renders Total Nodes statistic', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getByText('Total Nodes')).toBeInTheDocument();
    });
  });

  test('renders Total Edges statistic', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getByText('Total Edges')).toBeInTheDocument();
    });
  });

  test('renders Security Risk card', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getByText('Security Risk')).toBeInTheDocument();
    });
  });

  test('renders Export JSON button', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getByText('Export JSON')).toBeInTheDocument();
    });
  });

  test('renders Export CSV button', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getByText('Export CSV')).toBeInTheDocument();
    });
  });

  test('renders Entry Points card', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getAllByText('Entry Points').length).toBeGreaterThanOrEqual(1);
    });
  });

  test('renders Frameworks card', async () => {
    renderDashboard();
    await waitFor(() => {
      expect(screen.getAllByText('Frameworks').length).toBeGreaterThanOrEqual(1);
    });
  });
});
