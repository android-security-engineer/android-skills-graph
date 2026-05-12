import { render, screen } from '@testing-library/react';
import ComponentExport from '../ComponentExport';

vi.mock('../../services/api', () => ({
  analyzeAttackSurface: vi.fn().mockResolvedValue({ components: [], totalExported: 0 }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('ComponentExport', () => {
  test('renders title after loading', async () => {
    render(<ComponentExport />);
    expect(await screen.findByText('Attack Surface')).toBeTruthy();
  });

  test('renders high risk stat', async () => {
    render(<ComponentExport />);
    expect(await screen.findByText('High Risk')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<ComponentExport />);
    expect(container).toBeTruthy();
  });
});
