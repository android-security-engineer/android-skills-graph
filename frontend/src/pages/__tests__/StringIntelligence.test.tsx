import { render, screen } from '@testing-library/react';
import StringIntelligence from '../StringIntelligence';

vi.mock('../../services/api', () => ({
  analyzeStringIntelligence: vi.fn().mockResolvedValue({ strings: [], totalClassified: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('StringIntelligence', () => {
  test('renders title after loading', async () => {
    render(<StringIntelligence />);
    expect(await screen.findByText('String Intelligence')).toBeTruthy();
  });

  test('renders table', async () => {
    render(<StringIntelligence />);
    expect(await screen.findByText('Classified Strings')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<StringIntelligence />);
    expect(container).toBeTruthy();
  });
});
