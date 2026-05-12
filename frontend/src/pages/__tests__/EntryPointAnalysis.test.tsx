import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import EntryPointAnalysis from '../EntryPointAnalysis';

// Mock ant-design icons to avoid missing icon issues in jsdom
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    RocketOutlined: createIcon('RocketOutlined'),
    AppstoreOutlined: createIcon('AppstoreOutlined'),
    ThunderboltOutlined: createIcon('ThunderboltOutlined'),
    GlobalOutlined: createIcon('GlobalOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  getEntryPoints: vi.fn(() => Promise.resolve({
    entryPoints: [
      {
        id: 'ep-1',
        name: 'com.example.MainActivity',
        type: 'ActivityNode',
        displayName: 'MainActivity',
        isLauncher: true,
        actions: ['android.intent.action.MAIN'],
        reachableCount: 12,
        reachable: [
          { id: 'r-1', name: 'onCreate', type: 'MethodNode' },
        ],
      },
      {
        id: 'ep-2',
        name: 'com.example.DataService',
        type: 'ServiceNode',
        actions: [],
        reachableCount: 5,
        reachable: [],
      },
    ],
    totalEntryPoints: 2,
    launcherCount: 1,
    countByType: { ActivityNode: 1, ServiceNode: 1 },
    summary: '2 entry points detected',
  })),
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderEntryPointAnalysis() {
  return render(
    <BrowserRouter>
      <EntryPointAnalysis />
    </BrowserRouter>,
  );
}

describe('EntryPointAnalysis', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Entry Point Analysis title', async () => {
    renderEntryPointAnalysis();
    await waitFor(() => {
      expect(screen.getByText('Entry Point Analysis')).toBeInTheDocument();
    });
  });

  test('renders loading state', () => {
    renderEntryPointAnalysis();
    expect(document.querySelector('.ant-spin')).toBeInTheDocument();
  });

  test('renders type count cards', async () => {
    renderEntryPointAnalysis();
    await waitFor(() => {
      expect(screen.getAllByText('ActivityNode').length).toBeGreaterThan(0);
      expect(screen.getAllByText('ServiceNode').length).toBeGreaterThan(0);
    });
  });

  test('renders launcher count card', async () => {
    renderEntryPointAnalysis();
    await waitFor(() => {
      expect(screen.getByText('Launcher')).toBeInTheDocument();
    });
  });

  test('renders entry points table with data', async () => {
    renderEntryPointAnalysis();
    await waitFor(() => {
      expect(screen.getByText('com.example.MainActivity')).toBeInTheDocument();
      expect(screen.getByText('com.example.DataService')).toBeInTheDocument();
    });
  });

  test('renders LAUNCHER tag', async () => {
    renderEntryPointAnalysis();
    await waitFor(() => {
      expect(screen.getByText('LAUNCHER')).toBeInTheDocument();
    });
  });

  test('renders type tags in table', async () => {
    renderEntryPointAnalysis();
    await waitFor(() => {
      expect(screen.getAllByText('ActivityNode').length).toBeGreaterThan(0);
      expect(screen.getAllByText('ServiceNode').length).toBeGreaterThan(0);
    });
  });
});
