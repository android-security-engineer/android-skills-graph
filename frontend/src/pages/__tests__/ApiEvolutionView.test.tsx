import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import ApiEvolutionView from '../ApiEvolutionView';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    FieldTimeOutlined: createIcon('FieldTimeOutlined'),
    RightOutlined: createIcon('RightOutlined'),
    ArrowRightOutlined: createIcon('ArrowRightOutlined'),
    WarningOutlined: createIcon('WarningOutlined'),
  };
});

// Shared fixtures mirroring the real seed (android-system-api), kept in sync with the
// Vue-less version-timeline contract: VersionsResult / VersionApisResult / ApiTimeline.
const versions = {
  versions: [
    { id: 'Version:android:v14', name: 'Android API 14', version: '14', product: 'android', releasedAt: '2011-10-18', description: 'Release 14' },
    { id: 'Version:android:v15', name: 'Android API 15', version: '15', product: 'android', releasedAt: '2011-12-09', description: 'Release 15' },
  ],
  total: 2,
  summary: '2 version(s) tracked',
};

const v14Apis = {
  version: { id: 'Version:android:v14', name: 'Android API 14', version: '14', releasedAt: '2011-10-18', description: 'Release 14' },
  apis: [
    {
      id: 'Api:android:Binder.transact@v14',
      stableKey: 'android.os.Binder.transact',
      name: 'Binder.transact',
      signature: '(int code, Parcel data, Parcel reply, int flags) → boolean',
      params: '',
      apiSince: '1',
      deprecatedIn: null,
    },
  ],
  total: 1,
  summary: 'Android API 14 defines 1 API(s)',
};

const onCreatedTimeline = {
  stableKey: 'android.app.Activity.startActivityForResult',
  nodes: [
    {
      id: 'Api:android:startActivityForResult@v14',
      version: '14',
      signature: '(Intent requestCode) → void',
      params: '',
      apiSince: '1',
      deprecatedIn: null,
      versionId: 'Version:android:v14',
      version: '14',
      releasedAt: '2011-10-18',
    },
    {
      id: 'Api:android:startActivityForResult@v30',
      version: '30',
      signature: '(Intent requestCode) → void',
      params: '',
      apiSince: '1',
      deprecatedIn: '30',
      versionId: 'Version:android:v30',
      version: '30',
      releasedAt: '2021-02-08',
    },
  ],
  edges: [
    {
      from: 'Api:android:startActivityForResult@v14',
      to: 'Api:android:startActivityForResult@v30',
      description: 'Deprecated in favor of registerForActivityResult',
      weight: 0.8,
      strength: '0.8',
    },
  ],
  totalVersions: 2,
  summary: 'android.app.Activity.startActivityForResult tracked across 2 version(s)',
};

vi.mock('../../services/api', () => ({
  listVersions: vi.fn(() => Promise.resolve(versions)),
  listVersionApis: vi.fn(() => Promise.resolve(v14Apis)),
  getApiTimeline: vi.fn(() => Promise.resolve(onCreatedTimeline)),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof import('react-router-dom')>('react-router-dom');
  return { ...actual, useParams: () => ({ projectId: 'test-project' }) };
});

function renderView() {
  return render(<BrowserRouter><ApiEvolutionView /></BrowserRouter>);
}

describe('ApiEvolutionView', () => {
  beforeEach(() => { vi.clearAllMocks(); });

  test('renders the API Evolution title', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('API Evolution')).toBeInTheDocument();
    });
  });

  test('renders versions list with release cards', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Releases')).toBeInTheDocument();
    });
    // Full versions table renders oldest-first release rows.
    expect(await screen.findByText('Android API 14')).toBeInTheDocument();
    expect(screen.getByText('Android API 15')).toBeInTheDocument();
  });

  test('auto-selects the newest version and loads its API surface', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('APIs in Android API 14')).toBeInTheDocument();
    });
    expect(await screen.findByText('Binder.transact')).toBeInTheDocument();
  });

  test('clicking a version loads that version\'s APIs', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('Android API 15')).toBeInTheDocument();
    });
    fireEvent.click(screen.getByText('Android API 15'));
    expect(await screen.findByText('APIs in Android API 15')).toBeInTheDocument();
  });

  test('renders the empty-state prompt and selects a timeline when an API is picked', async () => {
    renderView();
    await waitFor(() => {
      expect(screen.getByText('API Timeline')).toBeInTheDocument();
    });
    // Before any API is selected, the timeline pane encourages a pick.
    expect(screen.getByText('Pick an API from the middle pane to see its evolution')).toBeInTheDocument();

    // Selecting an API from the middle pane triggers the timeline fetch and renders its
    // evolution snapshots (oldest first) with the change description + weight badge.
    fireEvent.click(await screen.findByText('Binder.transact'));
    expect(await screen.findByText('Deprecated in favor of registerForActivityResult')).toBeInTheDocument();
    expect(screen.getByText('first appearance')).toBeInTheDocument();
  });
});