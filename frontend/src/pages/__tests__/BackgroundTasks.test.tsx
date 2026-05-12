import { render, screen } from '@testing-library/react';
import BackgroundTasks from '../BackgroundTasks';

vi.mock('../../services/api', () => ({
  analyzeBackgroundTasks: vi.fn().mockResolvedValue({ tasks: [], byCategory: {} }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('BackgroundTasks', () => {
  test('renders title after loading', async () => {
    render(<BackgroundTasks />);
    expect(await screen.findByText('Background Tasks')).toBeTruthy();
  });

  test('renders tasks detected stat', async () => {
    render(<BackgroundTasks />);
    expect(await screen.findByText('Tasks Detected')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<BackgroundTasks />);
    expect(container).toBeTruthy();
  });
});
