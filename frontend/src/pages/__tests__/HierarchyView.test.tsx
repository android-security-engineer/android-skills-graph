import { render, screen } from '@testing-library/react';
import HierarchyView from '../HierarchyView';

vi.mock('../../services/api', () => ({
  getClassHierarchy: vi.fn().mockResolvedValue({ superTypes: [], subTypes: [], interfaces: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('HierarchyView', () => {
  test('renders title', () => {
    render(<HierarchyView />);
    expect(screen.getByText('Class Hierarchy')).toBeTruthy();
  });

  test('renders search input', () => {
    render(<HierarchyView />);
    expect(screen.getByPlaceholderText('Enter class node ID')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<HierarchyView />);
    expect(container).toBeTruthy();
  });
});
