import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import NodeDetail from '../NodeDetail';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    EditOutlined: createIcon('EditOutlined'),
    SaveOutlined: createIcon('SaveOutlined'),
    PlusOutlined: createIcon('PlusOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  renameNode: vi.fn(() => Promise.resolve()),
  annotateNode: vi.fn(() => Promise.resolve()),
}));

const mockNode = {
  id: 'n1',
  type: 'SmaliMethod',
  layer: 'smali',
  name: 'Lcom/example/MainActivity;->onCreate',
  displayName: 'MainActivity.onCreate',
  classDescriptor: 'Lcom/example/MainActivity;',
  signature: '(Landroid/os/Bundle;)V',
  returnType: 'V',
  accessFlags: 'public, static',
  isNative: false,
  isAbstract: false,
};

describe('NodeDetail', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders nothing when node is null', () => {
    const { container } = render(
      <NodeDetail node={null} open={true} onClose={vi.fn()} />,
    );
    expect(container.innerHTML).toBe('');
  });

  test('renders node display name when open', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    // Display name appears in both the Drawer title and the display name section
    const elements = screen.getAllByText('MainActivity.onCreate');
    expect(elements.length).toBeGreaterThanOrEqual(1);
  });

  test('renders node type tag', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    expect(screen.getByText('SmaliMethod')).toBeInTheDocument();
  });

  test('renders layer tag', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    expect(screen.getByText('smali')).toBeInTheDocument();
  });

  test('renders Full ID in descriptions', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    expect(screen.getByText('n1')).toBeInTheDocument();
  });

  test('renders Annotations section', () => {
    render(
      <NodeDetail node={mockNode} open={true} onClose={vi.fn()} />,
    );
    expect(screen.getByText('Annotations')).toBeInTheDocument();
  });

  test('calls onClose when close button clicked', () => {
    const onClose = vi.fn();
    render(
      <NodeDetail node={mockNode} open={true} onClose={onClose} />,
    );
    // Ant Design Drawer renders a close button with aria-label="Close"
    const closeBtn = screen.getByRole('button', { name: /close/i });
    fireEvent.click(closeBtn);
    expect(onClose).toHaveBeenCalledOnce();
  });
});
