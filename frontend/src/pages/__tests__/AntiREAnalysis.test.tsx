import { render, screen } from '@testing-library/react';
import AntiREAnalysis from '../AntiREAnalysis';

vi.mock('../../services/api', () => ({
  analyzeAntiRE: vi.fn().mockResolvedValue({ defenses: [], totalDefenses: 0, reDifficulty: 'easy' }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('AntiREAnalysis', () => {
  test('renders title after loading', async () => {
    render(<AntiREAnalysis />);
    expect(await screen.findByText('Anti-RE Analysis')).toBeTruthy();
  });

  test('renders defense stat', async () => {
    render(<AntiREAnalysis />);
    expect(await screen.findByText('Defenses Detected')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<AntiREAnalysis />);
    expect(container).toBeTruthy();
  });
});
