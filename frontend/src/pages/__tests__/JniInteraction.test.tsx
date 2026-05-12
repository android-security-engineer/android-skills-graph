import { render, screen } from '@testing-library/react';
import JniInteraction from '../JniInteraction';

vi.mock('../../services/api', () => ({
  analyzeJniInteraction: vi.fn().mockResolvedValue({ nativeMethods: [], jniBridges: [], dynamicRegistrations: [], callbacks: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('JniInteraction', () => {
  test('renders title after loading', async () => {
    render(<JniInteraction />);
    expect(await screen.findByText('JNI Interaction')).toBeTruthy();
  });

  test('renders native methods stat', async () => {
    render(<JniInteraction />);
    expect((await screen.findAllByText('Native Methods')).length).toBeGreaterThan(0);
  });

  test('renders without errors', () => {
    const { container } = render(<JniInteraction />);
    expect(container).toBeTruthy();
  });
});
