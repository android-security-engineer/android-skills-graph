import { render, screen } from '@testing-library/react';
import ConfigSecurity from '../ConfigSecurity';

vi.mock('../../services/api', () => ({
  auditConfigSecurity: vi.fn().mockResolvedValue({ findings: [], overallRisk: 'clean' }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('ConfigSecurity', () => {
  test('renders title after loading', async () => {
    render(<ConfigSecurity />);
    expect(await screen.findByText('Config Security Audit')).toBeTruthy();
  });

  test('renders findings stat', async () => {
    render(<ConfigSecurity />);
    expect(await screen.findByText('Findings')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<ConfigSecurity />);
    expect(container).toBeTruthy();
  });
});
