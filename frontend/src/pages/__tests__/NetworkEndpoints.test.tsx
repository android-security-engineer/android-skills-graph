import { render, screen } from '@testing-library/react';
import NetworkEndpoints from '../NetworkEndpoints';

vi.mock('../../services/api', () => ({
  analyzeNetworkEndpoints: vi.fn().mockResolvedValue({ endpoints: [], frameworks: [], totalEndpoints: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('NetworkEndpoints', () => {
  test('renders title', () => {
    render(<NetworkEndpoints />);
    expect(screen.getByText('Network Endpoints')).toBeTruthy();
  });

  test('renders stat cards', () => {
    render(<NetworkEndpoints />);
    expect(screen.getByText('Total Endpoints')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<NetworkEndpoints />);
    expect(container).toBeTruthy();
  });
});
