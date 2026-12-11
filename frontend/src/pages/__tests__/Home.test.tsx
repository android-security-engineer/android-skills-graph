import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import Home from '../Home';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    RocketOutlined: createIcon('RocketOutlined'),
    SafetyCertificateOutlined: createIcon('SafetyCertificateOutlined'),
    ApartmentOutlined: createIcon('ApartmentOutlined'),
    SearchOutlined: createIcon('SearchOutlined'),
    CloudUploadOutlined: createIcon('CloudUploadOutlined'),
    BugOutlined: createIcon('BugOutlined'),
    SwapRightOutlined: createIcon('SwapRightOutlined'),
    ApiOutlined: createIcon('ApiOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
    CloseCircleOutlined: createIcon('CloseCircleOutlined'),
    RightOutlined: createIcon('RightOutlined'),
    CodeOutlined: createIcon('CodeOutlined'),
    DatabaseOutlined: createIcon('DatabaseOutlined'),
    ThunderboltOutlined: createIcon('ThunderboltOutlined'),
  };
});

vi.mock('../../services/api', () => ({
  listProjects: vi.fn(() => Promise.resolve([
    { id: 'p1', name: 'test-project', createdAt: new Date().toISOString() },
  ])),
}));

function renderHome() {
  return render(
    <BrowserRouter>
      <Home />
    </BrowserRouter>,
  );
}

describe('Home', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Skills Graph title', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('Skills Graph')).toBeInTheDocument();
    });
  });

  test('renders Browse Knowledge Bases button', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('Browse Knowledge Bases')).toBeInTheDocument();
    });
  });

  test('renders View Projects button', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('View Projects')).toBeInTheDocument();
    });
  });

  test('renders feature cards', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('Skill Map')).toBeInTheDocument();
      expect(screen.getByText('Security Analysis')).toBeInTheDocument();
      expect(screen.getByText('Entry Points')).toBeInTheDocument();
    });
  });

  test('renders How It Works section', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('How It Works')).toBeInTheDocument();
      expect(screen.getByText('1. Import Skills')).toBeInTheDocument();
      expect(screen.getByText('3. Explore & Analyze')).toBeInTheDocument();
    });
  });

  test('renders API status indicator', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('API')).toBeInTheDocument();
    });
  });

  test('shows project count when backend is online', async () => {
    renderHome();
    await waitFor(() => {
      expect(screen.getByText('1')).toBeInTheDocument();
    });
  });
});
