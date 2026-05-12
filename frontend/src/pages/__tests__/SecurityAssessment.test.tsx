import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import SecurityAssessment from '../SecurityAssessment';

// Mock ant-design icons to avoid missing icon issues in jsdom
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    ShieldOutlined: createIcon('ShieldOutlined'),
    SafetyOutlined: createIcon('SafetyOutlined'),
    WarningOutlined: createIcon('WarningOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
    ExclamationCircleOutlined: createIcon('ExclamationCircleOutlined'),
  };
});

// Mock echarts-for-react (lazy loaded, must support dynamic import)
vi.mock('echarts-for-react', () => ({
  default: () => null,
  __esModule: true,
}));
vi.mock('echarts', () => ({ default: {} }));

// Mock the API module
vi.mock('../../services/api', () => ({
  getSecurityAssessment: vi.fn(() => Promise.resolve({
    findings: [
      {
        nodeId: 'node-1',
        nodeName: 'com.example vulnMethod',
        nodeType: 'MethodNode',
        patternId: 'CRYPTO_WEAK',
        description: 'Uses weak cryptographic algorithm',
        severity: 'high',
        confidence: 'high',
        matchedKeywords: ['MD5', 'DES'],
      },
      {
        nodeId: 'node-2',
        nodeName: 'com.example logData',
        nodeType: 'MethodNode',
        patternId: 'DATA_LEAK',
        description: 'Sensitive data logged',
        severity: 'medium',
        confidence: 'medium',
        matchedKeywords: ['Log.d'],
      },
    ],
    riskLevel: 'high',
    highSeverityCount: 1,
    mediumSeverityCount: 1,
    totalFindings: 2,
    categories: ['Crypto', 'Data Leak'],
    totalScanned: 150,
    summary: '2 security findings detected',
  })),
}));

// Mock useParams
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return {
    ...actual,
    useParams: () => ({ projectId: 'test-project' }),
  };
});

function renderSecurityAssessment() {
  return render(
    <BrowserRouter>
      <SecurityAssessment />
    </BrowserRouter>,
  );
}

describe('SecurityAssessment', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Security Assessment title', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Security Assessment')).toBeInTheDocument();
    });
  });

  test('renders loading state', () => {
    renderSecurityAssessment();
    expect(document.querySelector('.ant-spin')).toBeInTheDocument();
  });

  test('renders Risk Level statistic', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Risk Level')).toBeInTheDocument();
    });
  });

  test('renders Total Findings statistic', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Total Findings')).toBeInTheDocument();
    });
  });

  test('renders High Severity statistic', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('High Severity')).toBeInTheDocument();
    });
  });

  test('renders Nodes Scanned statistic', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Nodes Scanned')).toBeInTheDocument();
    });
  });

  test('renders severity distribution chart', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Severity Distribution')).toBeInTheDocument();
    });
  });

  test('renders findings table with data', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('CRYPTO_WEAK')).toBeInTheDocument();
    });
  });

  test('renders category tags', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      expect(screen.getByText('Crypto')).toBeInTheDocument();
      expect(screen.getByText('Data Leak')).toBeInTheDocument();
    });
  });

  test('renders Chain and Graph action links for findings', async () => {
    renderSecurityAssessment();
    await waitFor(() => {
      const chainLinks = screen.getAllByText('Chain');
      const graphLinks = screen.getAllByText('Graph');
      expect(chainLinks.length).toBeGreaterThanOrEqual(1);
      expect(graphLinks.length).toBeGreaterThanOrEqual(1);
    });
  });
});
