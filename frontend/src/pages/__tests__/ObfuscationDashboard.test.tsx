import { render, screen, waitFor } from '@testing-library/react';
import ObfuscationDashboard from '../ObfuscationDashboard';

vi.mock('../../services/api', () => ({
  analyzeObfuscation: vi.fn().mockResolvedValue({ techniques: [], inferredNames: [], totalNodes: 0, obfuscatedNodes: 0, obfuscationRatio: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('ObfuscationDashboard', () => {
  test('renders title after loading', async () => {
    render(<ObfuscationDashboard />);
    expect(await screen.findByText('Obfuscation Dashboard')).toBeTruthy();
  });

  test('renders stat cards after loading', async () => {
    render(<ObfuscationDashboard />);
    expect(await screen.findByText('Total Nodes')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<ObfuscationDashboard />);
    expect(container).toBeTruthy();
  });
});
