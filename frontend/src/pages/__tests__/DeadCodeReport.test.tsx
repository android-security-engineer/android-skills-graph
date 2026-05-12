import { render, screen, waitFor } from '@testing-library/react';
import DeadCodeReport from '../DeadCodeReport';

vi.mock('../../services/api', () => ({
  detectDeadCode: vi.fn().mockResolvedValue({ deadMethods: [], reflectionTargets: [], totalMethods: 0, reachableMethods: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('DeadCodeReport', () => {
  test('renders title after loading', async () => {
    render(<DeadCodeReport />);
    expect(await screen.findByText('Dead Code Report')).toBeTruthy();
  });

  test('renders stat cards after loading', async () => {
    render(<DeadCodeReport />);
    expect(await screen.findByText('Total Methods')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<DeadCodeReport />);
    expect(container).toBeTruthy();
  });
});
