import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import TaintView from '../TaintView';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return { BranchesOutlined: createIcon('BranchesOutlined') };
});

vi.mock('../../services/api', () => ({
  getEntryPoints: vi.fn(() => Promise.resolve({ entryPoints: [], totalEntryPoints: 0, countByType: {}, summary: '' })),
  getReachability: vi.fn(() => Promise.resolve({ paths: [], totalPaths: 0, summary: '' })),
  findPath: vi.fn(() => Promise.resolve({ nodes: [], edges: [] })),
  getSecurityAssessment: vi.fn(() => Promise.resolve({
    findings: [],
    riskLevel: 'low',
    highSeverityCount: 0,
    mediumSeverityCount: 0,
    totalFindings: 0,
    categories: [],
    totalScanned: 50,
    summary: 'No taint sources found',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return { ...actual, useParams: () => ({ projectId: 'test-project' }) };
});

function renderView() {
  return render(<BrowserRouter><TaintView /></BrowserRouter>);
}

describe('TaintView', () => {
  beforeEach(() => { vi.clearAllMocks(); });

  test('renders Taint Analysis title', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Taint Analysis')).toBeInTheDocument();
    });
  });
});
