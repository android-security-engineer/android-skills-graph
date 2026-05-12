import { render, screen } from '@testing-library/react';
import CodeSimilarity from '../CodeSimilarity';

vi.mock('../../services/api', () => ({
  detectCodeSimilarity: vi.fn().mockResolvedValue({ pairs: [], totalMethodsAnalyzed: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('CodeSimilarity', () => {
  test('renders title after loading', async () => {
    render(<CodeSimilarity />);
    expect(await screen.findByText('Code Similarity')).toBeTruthy();
  });

  test('renders similar pairs stat', async () => {
    render(<CodeSimilarity />);
    expect(await screen.findByText('Similar Pairs')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<CodeSimilarity />);
    expect(container).toBeTruthy();
  });
});
