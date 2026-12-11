import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ProjectList from '../ProjectList';

// Mock ant-design icons to avoid missing icon issues in jsdom
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    PlusOutlined: createIcon('PlusOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
    ClockCircleOutlined: createIcon('ClockCircleOutlined'),
    FileZipOutlined: createIcon('FileZipOutlined'),
    AppstoreOutlined: createIcon('AppstoreOutlined'),
    UnorderedListOutlined: createIcon('UnorderedListOutlined'),
    DeleteOutlined: createIcon('DeleteOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  listProjects: vi.fn(() => Promise.resolve([
    {
      id: 'proj-1',
      name: 'Test Project 1',
      description: 'first knowledge base',
      createdAt: new Date().toISOString(),
      nodeCount: 100,
      edgeCount: 200,

    },
    {
      id: 'proj-2',
      name: 'Test Project 2',
      description: 'second knowledge base',
      createdAt: new Date().toISOString(),
      nodeCount: 50,
      edgeCount: 80,

    },
  ])),
  deleteProject: vi.fn(() => Promise.resolve('deleted')),
}));

// Mock storage utils (IndexedDB not available in jsdom)
vi.mock('../../utils/storage', () => ({
  getUserPreference: vi.fn(() => Promise.resolve('card')),
  setUserPreference: vi.fn(() => Promise.resolve()),
}));

// Mock ProjectCard component
vi.mock('../../components/ProjectCard', () => ({
  default: ({ project }: { project: { id: string; name: string } }) => (
    <div data-testid="project-card">{project.name}</div>
  ),
}));

function renderProjectList() {
  return render(
    <BrowserRouter>
      <ProjectList />
    </BrowserRouter>,
  );
}

describe('ProjectList', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Projects title', async () => {
    renderProjectList();
    await waitFor(() => {
      expect(screen.getByText('Projects')).toBeInTheDocument();
    });
  });

  test('renders New Knowledge Base button', async () => {
    renderProjectList();
    await waitFor(() => {
      expect(screen.getByText('New Knowledge Base')).toBeInTheDocument();
    });
  });

  test('renders project cards after loading', async () => {
    renderProjectList();
    await waitFor(() => {
      expect(screen.getByText('Test Project 1')).toBeInTheDocument();
      expect(screen.getByText('Test Project 2')).toBeInTheDocument();
    });
  });

  test('renders project card elements', async () => {
    renderProjectList();
    await waitFor(() => {
      const cards = screen.getAllByTestId('project-card');
      expect(cards).toHaveLength(2);
    });
  });
});
