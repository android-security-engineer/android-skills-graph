import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import SystemAdminView from '../SystemAdminView';
import type { HealthResult } from '../../types';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    HeartOutlined: createIcon('HeartOutlined'),
    DatabaseOutlined: createIcon('DatabaseOutlined'),
    ClearOutlined: createIcon('ClearOutlined'),
    ReloadOutlined: createIcon('ReloadOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
    CloseCircleOutlined: createIcon('CloseCircleOutlined'),
    WarningOutlined: createIcon('WarningOutlined'),
  };
});

const api = vi.hoisted(() => ({
  getHealth: vi.fn(),
  clearProjectGraph: vi.fn(),
}));

vi.mock('../../services/api', () => ({
  getHealth: api.getHealth,
  clearProjectGraph: api.clearProjectGraph,
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'kb-a' }),
  };
});

const health: HealthResult = {
  neo4j: 'connected',
  totalNodes: 145,
  totalEdges: 127,
};

function renderView() {
  return render(
    <BrowserRouter>
      <SystemAdminView />
    </BrowserRouter>,
  );
}

describe('SystemAdminView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.getHealth.mockResolvedValue(health);
    api.clearProjectGraph.mockResolvedValue('cleared');
  });

  test('renders System Administration title', () => {
    renderView();
    expect(screen.getByText('System Administration')).toBeInTheDocument();
  });

  test('shows current knowledge base tag', () => {
    renderView();
    expect(screen.getByText('kb-a')).toBeInTheDocument();
  });

  test('runs health check and shows reachable state', async () => {
    renderView();
    fireEvent.click(screen.getByText('Check'));
    await waitFor(() => {
      expect(api.getHealth).toHaveBeenCalled();
      expect(screen.getByText('Neo4j reachable')).toBeInTheDocument();
      expect(screen.getByText('145')).toBeInTheDocument();
      expect(screen.getByText('127')).toBeInTheDocument();
    });
  });

  test('shows unreachable state when health reports failure', async () => {
    api.getHealth.mockResolvedValue({ ...health, neo4j: 'down' });
    renderView();
    fireEvent.click(screen.getByText('Check'));
    await waitFor(() => {
      expect(screen.getByText('Neo4j unreachable')).toBeInTheDocument();
    });
  });

  test('shows destructive warning alert', () => {
    renderView();
    expect(screen.getByText(/Clearing deletes every node and edge/)).toBeInTheDocument();
    expect(screen.getByText('Clear Knowledge Base')).toBeInTheDocument();
  });

  test('clearing calls clearProjectGraph then re-checks health', async () => {
    renderView();
    fireEvent.click(screen.getByText('Check'));
    await waitFor(() => expect(api.getHealth).toHaveBeenCalledTimes(1));
    fireEvent.click(screen.getByText('Clear Knowledge Base'));
    // Popconfirm confirm button appears
    await waitFor(() => expect(screen.getByText(/Clear this knowledge base\?/)).toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: /^Clear$/ }));
    await waitFor(() => {
      expect(api.clearProjectGraph).toHaveBeenCalledWith('kb-a');
    });
    // Clear triggers a re-check → health called once more
    expect(api.getHealth).toHaveBeenCalledTimes(2);
  });
});
