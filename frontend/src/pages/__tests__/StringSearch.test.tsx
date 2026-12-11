import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import StringSearch from '../StringSearch';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    SearchOutlined: createIcon('SearchOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  searchStrings: vi.fn(() =>
    Promise.resolve({
      strings: [],
      total: 0,
    }),
  ),
  getNeighbors: vi.fn(() =>
    Promise.resolve({
      nodes: [],
      edges: [],
    }),
  ),
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderStringSearch() {
  return render(
    <BrowserRouter>
      <StringSearch />
    </BrowserRouter>,
  );
}

describe('StringSearch', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders String Search title', async () => {
    renderStringSearch();
    expect(screen.getByText('String Search')).toBeInTheDocument();
  });

  test('renders search input with placeholder', async () => {
    renderStringSearch();
    expect(
      screen.getByPlaceholderText(
        'Search string constants (URL, key, error message, class name...)',
      ),
    ).toBeInTheDocument();
  });

  test('renders empty state before search', async () => {
    renderStringSearch();
    await waitFor(() => {
      expect(
        screen.getByText('Enter a search term to find string constants in the knowledge base'),
      ).toBeInTheDocument();
    });
  });
});
