import { render, screen } from '@testing-library/react';
import PermissionFlow from '../PermissionFlow';

vi.mock('../../services/api', () => ({
  analyzePermissionFlow: vi.fn().mockResolvedValue({ checks: [], protectedApis: [], uncheckedPermissions: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('PermissionFlow', () => {
  test('renders title after loading', async () => {
    render(<PermissionFlow />);
    expect(await screen.findByText('Permission Flow')).toBeTruthy();
  });

  test('renders permission checks stat', async () => {
    render(<PermissionFlow />);
    expect((await screen.findAllByText('Permission Checks')).length).toBeGreaterThan(0);
  });

  test('renders without errors', () => {
    const { container } = render(<PermissionFlow />);
    expect(container).toBeTruthy();
  });
});
