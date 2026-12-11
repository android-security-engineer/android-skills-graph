import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import SkillMap from '../SkillMap';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ApartmentOutlined: createIcon('ApartmentOutlined'),
    ReloadOutlined: createIcon('ReloadOutlined'),
    SearchOutlined: createIcon('SearchOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  getFullGraph: vi.fn(() => Promise.resolve({ nodes: [], edges: [] })),
  searchNodes: vi.fn(() => Promise.resolve([])),
  getNode: vi.fn(() => Promise.resolve({})),
}));

vi.mock('../../components/GraphChart', () => ({
  __esModule: true,
  default: () => <div data-testid="graph-chart">GraphChart</div>,
}));

vi.mock('../../components/NodeDetail', () => ({
  __esModule: true,
  default: ({ open }: { open: boolean }) =>
    open ? <div data-testid="node-detail">NodeDetail</div> : null,
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderSkillMap() {
  return render(
    <BrowserRouter>
      <SkillMap />
    </BrowserRouter>,
  );
}

describe('SkillMap', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Skill Map title', () => {
    renderSkillMap();
    expect(screen.getByText('Skill Map')).toBeInTheDocument();
  });

  test('renders directed-map subtitle', () => {
    renderSkillMap();
    expect(screen.getByText(/Directed skill dependency map/)).toBeInTheDocument();
  });

  test('renders edge legend tags', () => {
    renderSkillMap();
    // Statistic card titles and legend tags both render these labels — assert presence, not uniqueness.
    expect(screen.getAllByText(/Depends On/).length).toBeGreaterThan(0);
    expect(screen.getByText(/Conflicts With/)).toBeInTheDocument();
    expect(screen.getAllByText(/Complements/).length).toBeGreaterThan(0);
    expect(screen.getByText(/Extends/)).toBeInTheDocument();
  });

  test('renders Reload button', () => {
    renderSkillMap();
    expect(screen.getByRole('button', { name: /Reload/i })).toBeInTheDocument();
  });

  test('renders empty state when no skill data', async () => {
    renderSkillMap();
    await waitFor(() => {
      expect(screen.getByText(/No skill relations yet/)).toBeInTheDocument();
    });
  });

  test('renders category filter select', async () => {
    const { getFullGraph } = await import('../../services/api');
    vi.mocked(getFullGraph).mockResolvedValueOnce({
      nodes: [
        { id: 'Skill:skill:a', type: 'Skill', layer: 'skill', name: 'a', category: 'reverse-engineering' },
        { id: 'Skill:skill:b', type: 'Skill', layer: 'skill', name: 'b', category: 'development' },
      ],
      edges: [
        { source: 'Skill:skill:a', target: 'Skill:skill:b', type: 'DEPENDS_ON' },
      ],
    });
    renderSkillMap();
    await waitFor(() => {
      expect(screen.getByTestId('graph-chart')).toBeInTheDocument();
    });
    // Category filter placeholder is rendered alongside difficulty/edge filters.
    expect(document.body.textContent).toMatch(/Filter category/);
  });
});
