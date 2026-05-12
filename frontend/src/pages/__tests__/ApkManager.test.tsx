import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ApkManager from '../ApkManager';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    InboxOutlined: createIcon('InboxOutlined'),
    CheckCircleOutlined: createIcon('CheckCircleOutlined'),
  };
});

// Mock the API module - only the function ApkManager uses
vi.mock('../../services/api', () => ({
  uploadApk: vi.fn(() => Promise.resolve({})),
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

function renderApkManager() {
  return render(
    <BrowserRouter>
      <ApkManager />
    </BrowserRouter>,
  );
}

describe('ApkManager', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders Upload APK title for existing project', () => {
    renderApkManager();
    expect(screen.getByText('Upload APK')).toBeInTheDocument();
  });

  test('renders drag area text', () => {
    renderApkManager();
    expect(screen.getByText('Click or drag APK/DEX file to upload')).toBeInTheDocument();
  });

  test('renders hint text for existing project', () => {
    renderApkManager();
    expect(screen.getByText('File will be imported into the current project')).toBeInTheDocument();
  });

  test('does not show error alert initially', () => {
    renderApkManager();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  test('does not show success card initially', () => {
    renderApkManager();
    expect(screen.queryByText('Upload Successful')).not.toBeInTheDocument();
  });
});
