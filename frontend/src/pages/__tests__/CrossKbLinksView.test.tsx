import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import CrossKbLinksView from '../CrossKbLinksView';
import type { CrossKbLink, Project } from '../../types';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    GlobalOutlined: createIcon('GlobalOutlined'),
    ReloadOutlined: createIcon('ReloadOutlined'),
    PlusOutlined: createIcon('PlusOutlined'),
    SearchOutlined: createIcon('SearchOutlined'),
  };
});

const api = vi.hoisted(() => ({
  listProjects: vi.fn(),
  listCrossKbLinks: vi.fn(),
  createCrossKbLink: vi.fn(),
  searchNodes: vi.fn(),
}));

vi.mock('../../services/api', () => ({
  listProjects: api.listProjects,
  listCrossKbLinks: api.listCrossKbLinks,
  createCrossKbLink: api.createCrossKbLink,
  searchNodes: api.searchNodes,
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'kb-a' }),
  };
});

const projects: Project[] = [
  { id: 'kb-a', name: 'KB A', description: 'first', createdAt: '2026-01-01', nodeCount: 10, edgeCount: 5 },
  { id: 'kb-b', name: 'KB B', description: 'second', createdAt: '2026-01-02', nodeCount: 20, edgeCount: 8 },
];

const links: CrossKbLink[] = [
  {
    sourceProjectId: 'kb-a',
    sourceId: 'Skill:skill:frida',
    targetProjectId: 'kb-b',
    targetId: 'Concept:concept:hook',
    type: 'RELATES_TO',
    description: 'dynamic instrumentation',
    crossKb: true,
  },
];

function renderView() {
  return render(
    <BrowserRouter>
      <CrossKbLinksView />
    </BrowserRouter>,
  );
}

describe('CrossKbLinksView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.listProjects.mockResolvedValue(projects);
    api.listCrossKbLinks.mockResolvedValue({ links, total: links.length });
    api.searchNodes.mockResolvedValue([]);
  });

  test('renders Cross-KB Links title', () => {
    renderView();
    expect(screen.getByText('Cross-KB Links')).toBeInTheDocument();
  });

  test('loads links and renders rows', async () => {
    renderView();
    await waitFor(() => {
      expect(api.listCrossKbLinks).toHaveBeenCalledWith('kb-a');
      expect(screen.getByText('Skill:skill:frida')).toBeInTheDocument();
      expect(screen.getByText('Concept:concept:hook')).toBeInTheDocument();
      expect(screen.getByText('dynamic instrumentation')).toBeInTheDocument();
    });
    expect(screen.getByText('1 link(s)')).toBeInTheDocument();
  });

  test('renders empty state when no links', async () => {
    api.listCrossKbLinks.mockResolvedValue({ links: [], total: 0 });
    renderView();
    await waitFor(() => {
      expect(screen.getByText(/No cross-KB node links yet/)).toBeInTheDocument();
    });
  });

  test('opens create modal', async () => {
    renderView();
    await waitFor(() => expect(screen.getAllByText('Create Link').length).toBeGreaterThan(0));
    fireEvent.click(screen.getAllByText('Create Link')[0]);
    await waitFor(() => {
      expect(screen.getByText('Create cross-KB node link')).toBeInTheDocument();
    });
  });

  test('searching source node fills select options', async () => {
    api.searchNodes.mockResolvedValue([
      { id: 'Skill:skill:frida', name: 'Frida', type: 'Skill' },
    ]);
    renderView();
    await waitFor(() => expect(screen.getAllByText('Create Link').length).toBeGreaterThan(0));
    fireEvent.click(screen.getAllByText('Create Link')[0]);
    await waitFor(() => expect(screen.getByText('Create cross-KB node link')).toBeInTheDocument());

    const input = screen.getByPlaceholderText('Search source node...');
    fireEvent.change(input, { target: { value: 'frida' } });
    fireEvent.click(screen.getAllByRole('button', { name: 'Find' })[0]);
    await waitFor(() => {
      expect(api.searchNodes).toHaveBeenCalledWith('frida', 10, 'kb-a');
      // A source-node select appears once results come back (its options live in a
      // lazily-rendered dropdown, so assert the rendered select, not the option text)
      expect(screen.getByText('Select source node')).toBeInTheDocument();
    });
  });
});
