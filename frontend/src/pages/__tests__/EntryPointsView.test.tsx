import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import EntryPointsView from '../EntryPointsView';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return { RocketOutlined: createIcon('RocketOutlined') };
});

vi.mock('../../services/api', () => ({
  getEntryPoints: vi.fn(() => Promise.resolve({
    entryPoints: [],
    totalEntryPoints: 3,
    launcherCount: 1,
    countByType: { Activity: 2, Service: 1 },
    summary: '3 entry points found',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return { ...actual, useParams: () => ({ projectId: 'test-project' }) };
});

function renderView() {
  return render(<BrowserRouter><EntryPointsView /></BrowserRouter>);
}

describe('EntryPointsView', () => {
  beforeEach(() => { vi.clearAllMocks(); });

  test('renders Entry Points title', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Entry Points')).toBeInTheDocument();
    });
  });

  test('renders Total Entry Points statistic', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Total Entry Points')).toBeInTheDocument();
    });
  });

  test('renders By Type card', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('By Type')).toBeInTheDocument();
    });
  });
});
