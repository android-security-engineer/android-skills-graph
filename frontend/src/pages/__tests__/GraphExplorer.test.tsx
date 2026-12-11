import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import GraphExplorer from '../GraphExplorer';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ReloadOutlined: createIcon('ReloadOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  getFullGraph: vi.fn(() => Promise.resolve({ nodes: [], edges: [] })),
  getNeighbors: vi.fn(() => Promise.resolve({ nodes: [], edges: [] })),
  searchNodes: vi.fn(() => Promise.resolve([])),
  getNode: vi.fn(() => Promise.resolve({})),
}));

// Mock GraphChart component (G6 canvas doesn't work in jsdom)
vi.mock('../../components/GraphChart', () => ({
  __esModule: true,
  default: () => <div data-testid="graph-chart">GraphChart</div>,
}));

// Mock NodeDetail component
vi.mock('../../components/NodeDetail', () => ({
  __esModule: true,
  default: ({ open }: { open: boolean }) =>
    open ? <div data-testid="node-detail">NodeDetail</div> : null,
}));

// Mock react-router-dom
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
    useSearchParams: () => [new URLSearchParams()],
  };
});

function renderGraphExplorer() {
  return render(
    <BrowserRouter>
      <GraphExplorer />
    </BrowserRouter>,
  );
}

describe('GraphExplorer', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Knowledge Graph title', () => {
    renderGraphExplorer();
    expect(screen.getByText('Knowledge Graph')).toBeInTheDocument();
  });

  test('renders search input with placeholder', () => {
    renderGraphExplorer();
    expect(screen.getByPlaceholderText('Search nodes...')).toBeInTheDocument();
  });

  test('renders Reload button', () => {
    renderGraphExplorer();
    expect(screen.getByRole('button', { name: /Reload/i })).toBeInTheDocument();
  });

  test('renders node and edge count tags after loading', async () => {
    renderGraphExplorer();
    await waitFor(() => {
      expect(screen.getByText('0 nodes')).toBeInTheDocument();
      expect(screen.getByText('0 edges')).toBeInTheDocument();
    });
  });

  test('renders Force Layout option', () => {
    renderGraphExplorer();
    expect(screen.getByText('Force Layout')).toBeInTheDocument();
  });

  test('renders layer legend tags', () => {
    renderGraphExplorer();
    expect(screen.getByText('Skill')).toBeInTheDocument();
    expect(screen.getByText('Category')).toBeInTheDocument();
    expect(screen.getByText('Tool')).toBeInTheDocument();
    expect(screen.getByText('Concept')).toBeInTheDocument();
    expect(screen.getByText('Parameter')).toBeInTheDocument();
  });

  test('renders empty state when no data', async () => {
    renderGraphExplorer();
    await waitFor(() => {
      expect(screen.getByText('No graph data. Import a skill definition file to get started.')).toBeInTheDocument();
    });
  });
});
