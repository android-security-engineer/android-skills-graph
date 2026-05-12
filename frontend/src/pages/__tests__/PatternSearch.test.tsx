import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import PatternSearch from '../PatternSearch';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    BugOutlined: createIcon('BugOutlined'),
    LockOutlined: createIcon('LockOutlined'),
    GlobalOutlined: createIcon('GlobalOutlined'),
    FileOutlined: createIcon('FileOutlined'),
    ThunderboltOutlined: createIcon('ThunderboltOutlined'),
  };
});

// Mock the API module - only the function PatternSearch uses
vi.mock('../../services/api', () => ({
  findMethodPatterns: vi.fn(() => Promise.resolve([])),
}));

// Mock useParams and useNavigate
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
    useNavigate: () => vi.fn(),
  };
});

function renderPatternSearch() {
  return render(
    <BrowserRouter>
      <PatternSearch />
    </BrowserRouter>,
  );
}

describe('PatternSearch', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Pattern Search title', () => {
    renderPatternSearch();
    expect(screen.getByText('Pattern Search')).toBeInTheDocument();
  });

  test('renders all pattern category cards', () => {
    renderPatternSearch();
    expect(screen.getByText('Crypto / Encryption')).toBeInTheDocument();
    expect(screen.getByText('Network / HTTP')).toBeInTheDocument();
    expect(screen.getByText('File I/O')).toBeInTheDocument();
    expect(screen.getByText('Reflection')).toBeInTheDocument();
    expect(screen.getByText('Native Methods')).toBeInTheDocument();
  });

  test('renders pattern descriptions', () => {
    renderPatternSearch();
    expect(screen.getByText('Cipher, encrypt, decrypt, key generation')).toBeInTheDocument();
    expect(screen.getByText('HTTP connections, URL handling, network requests')).toBeInTheDocument();
    expect(screen.getByText('File read/write, stream operations')).toBeInTheDocument();
    expect(screen.getByText('Dynamic class loading, method invocation')).toBeInTheDocument();
    expect(screen.getByText('Methods declared as native (JNI bridge)')).toBeInTheDocument();
  });

  test('renders initial empty state', () => {
    renderPatternSearch();
    expect(screen.getByText('Select a pattern category to search for suspicious code patterns')).toBeInTheDocument();
  });
});
