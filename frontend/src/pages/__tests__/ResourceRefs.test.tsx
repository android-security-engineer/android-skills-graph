import { render, screen } from '@testing-library/react';
import ResourceRefs from '../ResourceRefs';

vi.mock('../../services/api', () => ({
  analyzeResourceRefs: vi.fn().mockResolvedValue({ resources: [], suspiciousResources: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('ResourceRefs', () => {
  test('renders title after loading', async () => {
    render(<ResourceRefs />);
    expect((await screen.findAllByText('Resource References')).length).toBeGreaterThan(0);
  });

  test('renders resources stat', async () => {
    render(<ResourceRefs />);
    expect(await screen.findByText('Resources')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<ResourceRefs />);
    expect(container).toBeTruthy();
  });
});
