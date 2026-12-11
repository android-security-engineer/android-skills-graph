import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ProjectDiff from '../ProjectDiff';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SwapOutlined: createIcon('SwapOutlined'),
    PlusOutlined: createIcon('PlusOutlined'),
    MinusOutlined: createIcon('MinusOutlined'),
    LinkOutlined: createIcon('LinkOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  listProjects: vi.fn(() => Promise.resolve([
    { id: 'p1', name: 'Project One', description: 'first kb', createdAt: '2025-01-01', nodeCount: 100, edgeCount: 200 },
    { id: 'p2', name: 'Project Two', description: 'second kb', createdAt: '2025-01-02', nodeCount: 150, edgeCount: 300 },
  ])),
  getCrossProjectDiff: vi.fn(() => Promise.resolve({
    projectA: 'p1',
    projectB: 'p2',
    statsA: { nodes: 100, edges: 200 },
    statsB: { nodes: 150, edges: 300 },
    added: ['com.example.NewClass'],
    removed: ['com.example.OldClass'],
    common: 90,
    totalAdded: 1,
    totalRemoved: 1,
    summary: '1 added, 1 removed',
  })),
}));

// Mock react-router-dom
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'p1' }),
  };
});

function renderProjectDiff() {
  return render(
    <BrowserRouter>
      <ProjectDiff />
    </BrowserRouter>,
  );
}

describe('ProjectDiff', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Project Diff title', () => {
    renderProjectDiff();
    expect(screen.getByText('Project Diff')).toBeInTheDocument();
  });

  test('renders project selector labels', () => {
    renderProjectDiff();
    expect(screen.getByText('Project A (base)')).toBeInTheDocument();
    expect(screen.getByText('Project B (target)')).toBeInTheDocument();
  });

  test('renders initial state with no diff data', () => {
    renderProjectDiff();
    // No diff shown because only projectA is set (projectB is undefined)
    expect(screen.queryByText('Added')).not.toBeInTheDocument();
    expect(screen.queryByText('Removed')).not.toBeInTheDocument();
  });
});
