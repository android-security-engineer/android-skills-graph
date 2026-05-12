import { render, screen } from '@testing-library/react';
import TaintAnalysisPage from '../TaintAnalysisPage';

vi.mock('../../services/api', () => ({
  traceTaintFlow: vi.fn().mockResolvedValue({ flows: [], sources: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('TaintAnalysisPage', () => {
  test('renders title', () => {
    render(<TaintAnalysisPage />);
    expect(screen.getByText('Taint Analysis')).toBeTruthy();
  });

  test('renders search input', () => {
    render(<TaintAnalysisPage />);
    expect(screen.getByPlaceholderText('Enter source node ID')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<TaintAnalysisPage />);
    expect(container).toBeTruthy();
  });
});
