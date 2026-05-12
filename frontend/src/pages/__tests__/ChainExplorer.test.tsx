import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ChainExplorer from '../ChainExplorer';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SwapRightOutlined: createIcon('SwapRightOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  searchNodes: vi.fn(() => Promise.resolve([])),
  findPath: vi.fn(() => Promise.resolve({ nodes: [], edges: [] })),
  getCallChain: vi.fn(() => Promise.resolve({ nodes: [], edges: [] })),
}));

// Mock GraphChart component (G6 canvas doesn't work in jsdom)
vi.mock('../../components/GraphChart', () => ({
  __esModule: true,
  default: () => <div data-testid="graph-chart">GraphChart</div>,
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderChainExplorer() {
  return render(
    <BrowserRouter>
      <ChainExplorer />
    </BrowserRouter>,
  );
}

describe('ChainExplorer', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Chain Explorer title', () => {
    renderChainExplorer();
    expect(screen.getByText('Chain Explorer')).toBeInTheDocument();
  });

  test('renders Shortest Path as default mode', () => {
    renderChainExplorer();
    expect(screen.getByText('Shortest Path')).toBeInTheDocument();
  });

  test('renders Source node search placeholder', () => {
    renderChainExplorer();
    expect(screen.getByText('Source node (type to search)')).toBeInTheDocument();
  });

  test('renders Target node search placeholder', () => {
    renderChainExplorer();
    expect(screen.getByText('Target node (type to search)')).toBeInTheDocument();
  });

  test('renders Find Path button', () => {
    renderChainExplorer();
    expect(screen.getByRole('button', { name: /Find Path/i })).toBeInTheDocument();
  });

  test('renders empty state when no nodes selected', () => {
    renderChainExplorer();
    expect(screen.getByText('Select nodes and query a code chain')).toBeInTheDocument();
  });
});
