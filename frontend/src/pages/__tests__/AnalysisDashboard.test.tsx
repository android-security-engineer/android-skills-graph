import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import AnalysisDashboard from '../AnalysisDashboard';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SearchOutlined: createIcon('SearchOutlined'),
    AimOutlined: createIcon('AimOutlined'),
    KeyOutlined: createIcon('KeyOutlined'),
    TagOutlined: createIcon('TagOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
    BranchesOutlined: createIcon('BranchesOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  searchNodes: vi.fn(() => Promise.resolve([])),
  getReachability: vi.fn(() =>
    Promise.resolve({
      totalPaths: 0,
      paths: [],
      sourceId: 'src',
      targetId: 'tgt',
    }),
  ),
  analyzePermissions: vi.fn(() =>
    Promise.resolve({
      riskLevel: 'low',
      totalPermissions: 0,
      uniquePermissions: [],
      findings: [],
    }),
  ),
  analyzeChainSemantics: vi.fn(() =>
    Promise.resolve({
      riskLevel: 'low',
      totalNodes: 0,
      tags: [],
      chain: [],
    }),
  ),
  getCallers: vi.fn(() =>
    Promise.resolve({
      nodes: [],
      edges: [],
      totalCallers: 0,
    }),
  ),
  traceDataFlow: vi.fn(() =>
    Promise.resolve({
      totalFlows: 0,
      uniqueTargets: 0,
      flows: [],
    }),
  ),
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderAnalysisDashboard() {
  return render(
    <BrowserRouter>
      <AnalysisDashboard />
    </BrowserRouter>,
  );
}

describe('AnalysisDashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Analysis Dashboard title', async () => {
    renderAnalysisDashboard();
    expect(screen.getByText('Analysis Dashboard')).toBeInTheDocument();
  });

  test('renders search input with placeholder', async () => {
    renderAnalysisDashboard();
    expect(
      screen.getByPlaceholderText('Search for a node by name...'),
    ).toBeInTheDocument();
  });

  test('renders Search button', async () => {
    renderAnalysisDashboard();
    expect(screen.getByRole('button', { name: /search/i })).toBeInTheDocument();
  });

  test('renders empty state when no node is selected', async () => {
    renderAnalysisDashboard();
    await waitFor(() => {
      expect(
        screen.getByText('Search for a node to begin analysis'),
      ).toBeInTheDocument();
    });
  });
});
