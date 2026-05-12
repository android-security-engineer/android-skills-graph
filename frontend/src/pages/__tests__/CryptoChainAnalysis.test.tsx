import { render, screen } from '@testing-library/react';
import CryptoChainAnalysis from '../CryptoChainAnalysis';

vi.mock('../../services/api', () => ({
  analyzeCryptoChains: vi.fn().mockResolvedValue({ chains: [], totalChains: 0, weakChains: 0, strongChains: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('CryptoChainAnalysis', () => {
  test('renders title', () => {
    render(<CryptoChainAnalysis />);
    expect(screen.getByText('Crypto Chain Analysis')).toBeTruthy();
  });

  test('renders stat cards', () => {
    render(<CryptoChainAnalysis />);
    expect(screen.getByText('Total Chains')).toBeTruthy();
    expect(screen.getByText('Weak')).toBeTruthy();
    expect(screen.getByText('Strong')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<CryptoChainAnalysis />);
    expect(container).toBeTruthy();
  });
});
