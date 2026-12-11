import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import KbRelationsView from '../KbRelationsView';
import type { KnowledgeBaseRelation, Project } from '../../types';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    LinkOutlined: createIcon('LinkOutlined'),
    ReloadOutlined: createIcon('ReloadOutlined'),
    PlusOutlined: createIcon('PlusOutlined'),
  };
});

const api = vi.hoisted(() => ({
  listProjects: vi.fn(),
  listKnowledgeBaseRelations: vi.fn(),
  linkKnowledgeBases: vi.fn(),
  unlinkKnowledgeBases: vi.fn(),
}));

vi.mock('../../services/api', () => ({
  listProjects: api.listProjects,
  listKnowledgeBaseRelations: api.listKnowledgeBaseRelations,
  linkKnowledgeBases: api.linkKnowledgeBases,
  unlinkKnowledgeBases: api.unlinkKnowledgeBases,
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

const relations: KnowledgeBaseRelation[] = [
  { source: 'kb-a', target: 'kb-b', type: 'RELATES_TO', description: 'shares concepts' },
];

function renderView() {
  return render(
    <BrowserRouter>
      <KbRelationsView />
    </BrowserRouter>,
  );
}

describe('KbRelationsView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.listProjects.mockResolvedValue(projects);
    api.listKnowledgeBaseRelations.mockResolvedValue(relations);
  });

  test('renders KB Relations title', () => {
    renderView();
    expect(screen.getByText('KB Relations')).toBeInTheDocument();
  });

  test('loads relations and renders rows', async () => {
    renderView();
    await waitFor(() => {
      expect(api.listKnowledgeBaseRelations).toHaveBeenCalledWith('kb-a');
      expect(screen.getByText('kb-b')).toBeInTheDocument();
      expect(screen.getByText('KB B')).toBeInTheDocument();
      expect(screen.getByText('shares concepts')).toBeInTheDocument();
    });
    expect(screen.getByText('1 outgoing relation(s)')).toBeInTheDocument();
  });

  test('renders empty state when no relations', async () => {
    api.listKnowledgeBaseRelations.mockResolvedValue([]);
    renderView();
    await waitFor(() => {
      expect(screen.getByText(/No KB relations yet/)).toBeInTheDocument();
    });
  });

  test('opens link modal with form fields', async () => {
    renderView();
    await waitFor(() => expect(screen.getByText('Link Knowledge Base')).toBeInTheDocument());
    fireEvent.click(screen.getByText('Link Knowledge Base'));
    await waitFor(() => {
      expect(screen.getByText('Link another knowledge base')).toBeInTheDocument();
      // Form selects are present (placeholders are unique to the modal)
      expect(screen.getByText('Select target project')).toBeInTheDocument();
    });
  });

  test('submitting link form calls linkKnowledgeBases and reloads', async () => {
    api.linkKnowledgeBases.mockResolvedValue({ target: 'kb-b', type: 'RELATES_TO' });
    renderView();
    await waitFor(() => expect(screen.getByText('Link Knowledge Base')).toBeInTheDocument());
    fireEvent.click(screen.getByText('Link Knowledge Base'));
    await waitFor(() => expect(screen.getByText('Link another knowledge base')).toBeInTheDocument());

    // Open the target-KB select (first combobox) and pick KB B, then submit
    const comboboxes = screen.getAllByRole('combobox');
    fireEvent.mouseDown(comboboxes[0]);
    const option = await screen.findByTitle('KB B (kb-b)');
    fireEvent.click(option);

    fireEvent.click(screen.getByRole('button', { name: /^Link$/ }));
    await waitFor(() => {
      expect(api.linkKnowledgeBases).toHaveBeenCalledWith('kb-a', 'kb-b', 'RELATES_TO', undefined);
    });
  });

  test('unlink calls unlinkKnowledgeBases after confirming popconfirm', async () => {
    renderView();
    await waitFor(() => expect(screen.getByText('kb-b')).toBeInTheDocument());
    fireEvent.click(screen.getByText('Unlink'));
    // Popconfirm opens — click its OK button to actually fire onConfirm
    await waitFor(() => expect(screen.getByText('Unlink kb-b?')).toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: 'OK' }));
    await waitFor(() => {
      expect(api.unlinkKnowledgeBases).toHaveBeenCalledWith('kb-a', 'kb-b', 'RELATES_TO');
    });
  });
});
