import { render, screen } from '@testing-library/react';
import SecretExtraction from '../SecretExtraction';

vi.mock('../../services/api', () => ({
  extractSecrets: vi.fn().mockResolvedValue({ secrets: [], riskLevel: 'clean' }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('SecretExtraction', () => {
  test('renders title after loading', async () => {
    render(<SecretExtraction />);
    expect(await screen.findByText('Secret Extraction')).toBeTruthy();
  });

  test('renders secrets found stat', async () => {
    render(<SecretExtraction />);
    expect(await screen.findByText('Secrets Found')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<SecretExtraction />);
    expect(container).toBeTruthy();
  });
});
