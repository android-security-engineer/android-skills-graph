import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import NodeBrowser from '../NodeBrowser';

// Mock ant-design icons to avoid missing icon issues in jsdom
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ReloadOutlined: createIcon('ReloadOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  findNodesPaged: vi.fn(() => Promise.resolve({
    nodes: [
      { id: 'node-1', type: 'SmaliClass', layer: 'smali', name: 'com.example.MyClass', displayName: 'MyClass' },
      { id: 'node-2', type: 'SmaliMethod', layer: 'smali', name: 'com.example.MyMethod', displayName: 'MyMethod' },
    ],
    total: 42,
  })),
  getNode: vi.fn(() => Promise.resolve({
    id: 'node-1',
    type: 'SmaliClass',
    layer: 'smali',
    name: 'com.example.MyClass',
    displayName: 'MyClass',
  })),
}));

// Mock NodeDetail component
vi.mock('../../components/NodeDetail', () => ({
  default: () => <div data-testid="node-detail" />,
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderNodeBrowser() {
  return render(
    <BrowserRouter>
      <NodeBrowser />
    </BrowserRouter>,
  );
}

describe('NodeBrowser', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Node Browser title', async () => {
    renderNodeBrowser();
    expect(screen.getByText('Node Browser')).toBeInTheDocument();
  });

  test('renders total nodes tag', async () => {
    renderNodeBrowser();
    await waitFor(() => {
      expect(screen.getByText('42 total nodes')).toBeInTheDocument();
    });
  });

  test('renders Refresh button', async () => {
    renderNodeBrowser();
    expect(screen.getByText('Refresh')).toBeInTheDocument();
  });

  test('renders table headers', async () => {
    renderNodeBrowser();
    await waitFor(() => {
      expect(screen.getByText('Display Name')).toBeInTheDocument();
      expect(screen.getByText('Full Name')).toBeInTheDocument();
    });
  });

  test('renders Layer and Type columns', async () => {
    renderNodeBrowser();
    // "Layer" and "Type" also appear in Select placeholders/options, so use getAllByText
    await waitFor(() => {
      expect(screen.getAllByText('Layer').length).toBeGreaterThanOrEqual(1);
      expect(screen.getAllByText('Type').length).toBeGreaterThanOrEqual(1);
    });
  });

  test('renders node data after loading', async () => {
    renderNodeBrowser();
    await waitFor(() => {
      expect(screen.getByText('MyClass')).toBeInTheDocument();
      expect(screen.getByText('MyMethod')).toBeInTheDocument();
    });
  });
});
