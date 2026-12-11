import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import CryptoChains from '../CryptoChains';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return { LockOutlined: createIcon('LockOutlined') };
});

vi.mock('../../services/api', () => ({
  findMethodPatterns: vi.fn(() => Promise.resolve([])),
  getSecurityAssessment: vi.fn(() => Promise.resolve({
    findings: [],
    riskLevel: 'low',
    highSeverityCount: 0,
    mediumSeverityCount: 0,
    totalFindings: 0,
    categories: [],
    totalScanned: 50,
    summary: 'No crypto chains detected',
  })),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return { ...actual, useParams: () => ({ projectId: 'test-project' }) };
});

function renderView() {
  return render(<BrowserRouter><CryptoChains /></BrowserRouter>);
}

describe('CryptoChains', () => {
  beforeEach(() => { vi.clearAllMocks(); });

  test('renders Crypto Chains title', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Crypto Chains')).toBeInTheDocument();
    });
  });
});
