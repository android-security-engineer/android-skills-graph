import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import FrameworkDetectionPage from '../FrameworkDetection';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    AppstoreOutlined: createIcon('AppstoreOutlined'),
    SafetyCertificateOutlined: createIcon('SafetyCertificateOutlined'),
    CodeOutlined: createIcon('CodeOutlined'),
  };
});

// Mock the API module
vi.mock('../../services/api', () => ({
  detectFrameworkPatterns: vi.fn(() => Promise.resolve({
    frameworks: [
      {
        frameworkId: 'okhttp',
        frameworkName: 'OkHttp',
        category: 'network',
        matchCount: 5,
        matchedNodes: [
          { nodeId: 'n1', nodeName: 'OkHttpClient', matchedSignature: 'com.squareup.okhttp.*' },
        ],
      },
    ],
    totalFrameworks: 1,
    categories: ['network'],
    antiAnalysis: {
      techniques: [],
      totalTechniques: 0,
      hasAntiDebug: false,
      hasAntiHook: false,
      hasObfuscation: false,
      protectionLevel: 'none',
    },
    summary: '1 framework detected',
  })),
}));

// Mock react-router-dom
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
    useNavigate: () => vi.fn(),
  };
});

function renderFrameworkDetection() {
  return render(
    <BrowserRouter>
      <FrameworkDetectionPage />
    </BrowserRouter>,
  );
}

describe('FrameworkDetection', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders loading spinner initially', () => {
    renderFrameworkDetection();
    // The component shows a Spin while loading=true on first render
    expect(document.querySelector('.ant-spin')).toBeInTheDocument();
  });

  test('renders Framework Detection title after loading', async () => {
    renderFrameworkDetection();
    await waitFor(() => {
      expect(screen.getByText('Framework Detection')).toBeInTheDocument();
    });
  });

  test('renders data cards after loading', async () => {
    renderFrameworkDetection();
    await waitFor(() => {
      expect(screen.getByText('Frameworks Detected')).toBeInTheDocument();
    });
    expect(screen.getByText('Categories')).toBeInTheDocument();
    expect(screen.getByText('Protection Level')).toBeInTheDocument();
  });

  test('renders framework table after loading', async () => {
    renderFrameworkDetection();
    await waitFor(() => {
      expect(screen.getByText('OkHttp')).toBeInTheDocument();
    });
    expect(screen.getByText('network')).toBeInTheDocument();
  });
});
