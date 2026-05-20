import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import SecurityView from '../SecurityView';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return { SafetyOutlined: createIcon('SafetyOutlined') };
});

vi.mock('../../services/api', () => ({
  getSecurityAssessment: vi.fn(() => Promise.resolve({
    findings: [],
    riskLevel: 'low',
    highSeverityCount: 0,
    mediumSeverityCount: 0,
    totalFindings: 0,
    categories: [],
    totalScanned: 100,
    summary: 'No issues found',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return { ...actual, useParams: () => ({ projectId: 'test-project' }) };
});

function renderView() {
  return render(<BrowserRouter><SecurityView /></BrowserRouter>);
}

describe('SecurityView', () => {
  beforeEach(() => { vi.clearAllMocks(); });

  test('renders Security Assessment title', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Security Assessment')).toBeInTheDocument();
    });
  });

  test('renders Risk Level statistic', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Risk Level')).toBeInTheDocument();
    });
  });

  test('renders High Severity statistic', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('High Severity')).toBeInTheDocument();
    });
  });

  test('renders Total Scanned statistic', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Total Scanned')).toBeInTheDocument();
    });
  });

  test('renders Findings card', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Findings')).toBeInTheDocument();
    });
  });
});
