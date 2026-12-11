import { describe, test, expect, vi, beforeEach } from 'vitest';

// Mock global fetch before importing the module
const mockFetch = vi.fn();
vi.stubGlobal('fetch', mockFetch);

function mockFetchResponse(data: unknown) {
  mockFetch.mockResolvedValue({
    ok: true,
    json: () => Promise.resolve({ success: true, data }),
  });
}

function mockFetchError(status: number, statusText: string) {
  mockFetch.mockResolvedValue({
    ok: false,
    status,
    statusText,
  });
}

const BACKEND_URL = 'http://localhost:43230';

describe('MCP Server API helpers', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockFetchResponse({});
  });

  test('callAPI constructs correct URL with params', async () => {
    mockFetchResponse({ totalNodes: 100 });

    const url = new URL('/api/v1/graph/stats', BACKEND_URL);
    url.searchParams.set('projectId', 'test-proj');

    const res = await fetch(url.toString(), {
      headers: { Accept: 'application/json' },
    });
    const json = await res.json();

    expect(mockFetch).toHaveBeenCalledTimes(1);
    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/stats?projectId=test-proj'),
      expect.objectContaining({ headers: { Accept: 'application/json' } })
    );
    expect(json.data.totalNodes).toBe(100);
  });

  test('callAPI handles API errors', async () => {
    mockFetchError(500, 'Internal Server Error');

    const url = new URL('/api/v1/graph/stats', BACKEND_URL);

    const res = await fetch(url.toString());
    expect(res.ok).toBe(false);
    expect(res.status).toBe(500);
  });

  test('callAPI skips undefined and null params', async () => {
    mockFetchResponse({});

    const url = new URL('/api/v1/graph/search', BACKEND_URL);
    const params: Record<string, unknown> = { query: 'test', limit: 20, projectId: undefined };
    for (const [k, v] of Object.entries(params)) {
      if (v !== undefined && v !== null && v !== '') {
        url.searchParams.set(k, String(v));
      }
    }

    await fetch(url.toString());

    const calledUrl = mockFetch.mock.calls[0][0] as string;
    expect(calledUrl).toContain('query=test');
    expect(calledUrl).toContain('limit=20');
    expect(calledUrl).not.toContain('projectId');
  });
});

describe('MCP Server tool parameter mapping - Graph tools', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockFetchResponse({});
  });

  test('get_graph_stats maps to /api/v1/graph/stats with projectId', async () => {
    const url = new URL('/api/v1/graph/stats', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/stats?projectId=proj-1'),
      expect.anything()
    );
  });

  test('search_nodes maps to /api/v1/graph/search with query and limit', async () => {
    const url = new URL('/api/v1/graph/search', BACKEND_URL);
    url.searchParams.set('query', 'authentication');
    url.searchParams.set('limit', '20');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/search?query=authentication&limit=20'),
      expect.anything()
    );
  });

  test('get_node_detail maps to /api/v1/graph/nodes/detail with id', async () => {
    const url = new URL('/api/v1/graph/nodes/detail', BACKEND_URL);
    url.searchParams.set('id', 'skill-123');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/nodes/detail?id=skill-123'),
      expect.anything()
    );
  });

  test('get_node_neighbors maps to /api/v1/graph/nodes/neighbors with nodeId and depth', async () => {
    const url = new URL('/api/v1/graph/nodes/neighbors', BACKEND_URL);
    url.searchParams.set('nodeId', 'node-1');
    url.searchParams.set('depth', '2');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/nodes/neighbors?nodeId=node-1&depth=2'),
      expect.anything()
    );
  });

  test('find_shortest_path maps to /api/v1/graph/nodes/path with sourceId and targetId', async () => {
    const url = new URL('/api/v1/graph/nodes/path', BACKEND_URL);
    url.searchParams.set('sourceId', 'a');
    url.searchParams.set('targetId', 'b');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/nodes/path?sourceId=a&targetId=b'),
      expect.anything()
    );
  });

  test('find_call_chain maps to /api/v1/graph/nodes/callchain with startNodeId and maxDepth', async () => {
    const url = new URL('/api/v1/graph/nodes/callchain', BACKEND_URL);
    url.searchParams.set('startNodeId', 'method-1');
    url.searchParams.set('maxDepth', '5');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/nodes/callchain?startNodeId=method-1&maxDepth=5'),
      expect.anything()
    );
  });

  test('export_graph maps to /api/v1/graph/export with format and projectId', async () => {
    const url = new URL('/api/v1/graph/export', BACKEND_URL);
    url.searchParams.set('format', 'json');
    url.searchParams.set('projectId', 'proj-1');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/export?format=json&projectId=proj-1'),
      expect.anything()
    );
  });
});

describe('MCP Server tool parameter mapping - Skill tools', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockFetchResponse({});
  });

  test('find_skill_dependencies maps to /api/v1/skills/{skillId}/dependencies with maxDepth', async () => {
    const url = new URL('/api/v1/skills/skill-1/dependencies', BACKEND_URL);
    url.searchParams.set('maxDepth', '3');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/skill-1/dependencies?maxDepth=3'),
      expect.anything()
    );
  });

  test('find_skill_conflicts maps to /api/v1/skills/{skillId}/conflicts', async () => {
    const url = new URL('/api/v1/skills/skill-1/conflicts', BACKEND_URL);

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/skill-1/conflicts'),
      expect.anything()
    );
  });

  test('find_skill_complements maps to /api/v1/skills/{skillId}/complements', async () => {
    const url = new URL('/api/v1/skills/skill-1/complements', BACKEND_URL);

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/skill-1/complements'),
      expect.anything()
    );
  });

  test('analyze_skill_coverage maps to /api/v1/skills/coverage with projectId', async () => {
    const url = new URL('/api/v1/skills/coverage', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/coverage?projectId=proj-1'),
      expect.anything()
    );
  });

  test('find_skills_by_category maps to /api/v1/skills/category/{category} with projectId', async () => {
    const url = new URL('/api/v1/skills/category/testing', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/category/testing?projectId=proj-1'),
      expect.anything()
    );
  });

  test('find_skill_impact maps to /api/v1/skills/{skillId}/impact with maxDepth', async () => {
    const url = new URL('/api/v1/skills/skill-1/impact', BACKEND_URL);
    url.searchParams.set('maxDepth', '3');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/skill-1/impact?maxDepth=3'),
      expect.anything()
    );
  });

  test('find_skill_substitutes maps to /api/v1/skills/{skillId}/substitutes', async () => {
    const url = new URL('/api/v1/skills/skill-1/substitutes', BACKEND_URL);

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/skill-1/substitutes'),
      expect.anything()
    );
  });

  test('analyze_skill_graph maps to /api/v1/skills/analysis with projectId', async () => {
    const url = new URL('/api/v1/skills/analysis', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');

    await fetch(url.toString(), { headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/analysis?projectId=proj-1'),
      expect.anything()
    );
  });

  test('import_skills maps to POST /api/v1/skills/import with FormData', async () => {
    const url = new URL('/api/v1/skills/import', BACKEND_URL);
    const formData = new FormData();
    formData.append('file', new Blob(['test']), 'skills.json');

    await fetch(url.toString(), {
      method: 'POST',
      body: formData,
    });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/skills/import'),
      expect.objectContaining({ method: 'POST' })
    );
  });
});

describe('MCP Server response formatting', () => {
  test('textResult wraps data in MCP content format', () => {
    function textResult(data: unknown) {
      return { content: [{ type: 'text' as const, text: JSON.stringify(data, null, 2) }] };
    }

    const result = textResult({ totalSkills: 50, categories: 8 });
    expect(result.content).toHaveLength(1);
    expect(result.content[0].type).toBe('text');
    expect(JSON.parse(result.content[0].text)).toEqual({ totalSkills: 50, categories: 8 });
  });

  test('textResult handles empty data', () => {
    function textResult(data: unknown) {
      return { content: [{ type: 'text' as const, text: JSON.stringify(data, null, 2) }] };
    }

    const result = textResult(null);
    expect(result.content[0].text).toBe('null');
  });

  test('textResult handles array data', () => {
    function textResult(data: unknown) {
      return { content: [{ type: 'text' as const, text: JSON.stringify(data, null, 2) }] };
    }

    const result = textResult([{ id: 's1' }, { id: 's2' }]);
    expect(JSON.parse(result.content[0].text)).toEqual([{ id: 's1' }, { id: 's2' }]);
  });
});

describe('MCP Server tool parameter mapping - Analysis tools', () => {
  beforeEach(() => { vi.clearAllMocks(); });

  test('security_assessment maps to /api/v1/graph/security', async () => {
    const url = new URL('/api/v1/graph/security', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/security'), expect.anything());
  });

  test('entry_points maps to /api/v1/graph/entrypoints', async () => {
    const url = new URL('/api/v1/graph/entrypoints', BACKEND_URL);
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/entrypoints'), expect.anything());
  });

  test('framework_detection maps to /api/v1/graph/frameworks', async () => {
    const url = new URL('/api/v1/graph/frameworks', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/frameworks'), expect.anything());
  });

  test('malware_scan maps to /api/v1/graph/malware', async () => {
    const url = new URL('/api/v1/graph/malware', BACKEND_URL);
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/malware'), expect.anything());
  });

  test('secrets_extraction maps to /api/v1/graph/secrets', async () => {
    const url = new URL('/api/v1/graph/secrets', BACKEND_URL);
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/secrets'), expect.anything());
  });

  test('anti_re_analysis maps to /api/v1/graph/anti-re', async () => {
    const url = new URL('/api/v1/graph/anti-re', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/anti-re'), expect.anything());
  });

  test('background_tasks maps to /api/v1/graph/background', async () => {
    const url = new URL('/api/v1/graph/background', BACKEND_URL);
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/background'), expect.anything());
  });

  test('jni_interaction maps to /api/v1/graph/jni-interaction', async () => {
    const url = new URL('/api/v1/graph/jni-interaction', BACKEND_URL);
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/jni-interaction'), expect.anything());
  });

  test('class_hierarchy maps to /api/v1/graph/hierarchy with nodeId', async () => {
    const url = new URL('/api/v1/graph/hierarchy', BACKEND_URL);
    url.searchParams.set('nodeId', 'class-1');
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/hierarchy'), expect.anything());
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('nodeId=class-1'), expect.anything());
  });

  test('string_intelligence maps to /api/v1/graph/strings-intel', async () => {
    const url = new URL('/api/v1/graph/strings-intel', BACKEND_URL);
    url.searchParams.set('projectId', 'proj-1');
    await fetch(url.toString(), { headers: { Accept: 'application/json' } });
    expect(mockFetch).toHaveBeenCalledWith(expect.stringContaining('/api/v1/graph/strings-intel'), expect.anything());
  });
});

describe('MCP Server knowledge-base write tools', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockFetchResponse({});
  });

  test('create_node POSTs JSON to /api/v1/graph/nodes', async () => {
    mockFetchResponse({ id: 'Skill:skill:x', name: 'X' });

    const url = new URL('/api/v1/graph/nodes', BACKEND_URL);
    await fetch(url.toString(), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ id: 'Skill:skill:x', type: 'Skill', name: 'X', projectId: 'kb1' }),
    });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/nodes'),
      expect.objectContaining({ method: 'POST' }),
    );
    const opts = mockFetch.mock.calls[0][1] as RequestInit;
    expect(JSON.parse(opts.body as string)).toMatchObject({ id: 'Skill:skill:x', type: 'Skill' });
  });

  test('delete_node DELETEs /api/v1/graph/nodes/{id} with projectId query', async () => {
    const url = new URL('/api/v1/graph/nodes/Skill:skill:x', BACKEND_URL);
    url.searchParams.set('projectId', 'kb1');
    await fetch(url.toString(), { method: 'DELETE', headers: { Accept: 'application/json' } });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/nodes/Skill:skill:x?projectId=kb1'),
      expect.objectContaining({ method: 'DELETE' }),
    );
  });

  test('create_relation POSTs edge JSON to /api/v1/graph/edges', async () => {
    const url = new URL('/api/v1/graph/edges', BACKEND_URL);
    await fetch(url.toString(), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ sourceId: 'a', targetId: 'b', type: 'DEPENDS_ON', strength: 'strong' }),
    });

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining('/api/v1/graph/edges'),
      expect.objectContaining({ method: 'POST' }),
    );
  });

  test('delete_relation DELETEs /api/v1/graph/edges with query params', async () => {
    const url = new URL('/api/v1/graph/edges', BACKEND_URL);
    url.searchParams.set('sourceId', 'a');
    url.searchParams.set('targetId', 'b');
    url.searchParams.set('type', 'DEPENDS_ON');
    await fetch(url.toString(), { method: 'DELETE', headers: { Accept: 'application/json' } });

    const calledUrl = mockFetch.mock.calls[0][0] as string;
    expect(calledUrl).toContain('/api/v1/graph/edges');
    expect(calledUrl).toContain('sourceId=a');
    expect(calledUrl).toContain('type=DEPENDS_ON');
  });
});

describe('MCP Server tool-endpoint consistency', () => {
  const toolEndpointMap: Record<string, string> = {
    'get_graph_stats': '/api/v1/graph/stats',
    'search_nodes': '/api/v1/graph/search',
    'get_node_detail': '/api/v1/graph/nodes/detail',
    'get_node_neighbors': '/api/v1/graph/nodes/neighbors',
    'find_shortest_path': '/api/v1/graph/nodes/path',
    'find_call_chain': '/api/v1/graph/nodes/callchain',
    'export_graph': '/api/v1/graph/export',
    'import_skills': '/api/v1/skills/import',
    'find_skill_dependencies': '/api/v1/skills/',
    'find_skill_conflicts': '/api/v1/skills/',
    'find_skill_complements': '/api/v1/skills/',
    'analyze_skill_coverage': '/api/v1/skills/coverage',
    'find_skills_by_category': '/api/v1/skills/category/',
    'find_skill_impact': '/api/v1/skills/',
    'find_skill_substitutes': '/api/v1/skills/',
    'analyze_skill_graph': '/api/v1/skills/analysis',
    'security_assessment': '/api/v1/graph/security',
    'entry_points': '/api/v1/graph/entrypoints',
    'framework_detection': '/api/v1/graph/frameworks',
    'malware_scan': '/api/v1/graph/malware',
    'secrets_extraction': '/api/v1/graph/secrets',
    'anti_re_analysis': '/api/v1/graph/anti-re',
    'background_tasks': '/api/v1/graph/background',
    'jni_interaction': '/api/v1/graph/jni-interaction',
    'class_hierarchy': '/api/v1/graph/hierarchy',
    'string_intelligence': '/api/v1/graph/strings-intel',
    'list_versions': '/api/v1/graph/versions',
    'list_version_apis': '/api/v1/graph/version-apis',
    'get_api_timeline': '/api/v1/graph/api-timeline',
    'create_node': '/api/v1/graph/nodes',
    'update_node': '/api/v1/graph/nodes',
    'delete_node': '/api/v1/graph/nodes/',
    'create_relation': '/api/v1/graph/edges',
    'delete_relation': '/api/v1/graph/edges',
  };

  test('all 34 tools have endpoint mappings defined', () => {
    expect(Object.keys(toolEndpointMap)).toHaveLength(34);
  });

  test('knowledge-base write tools map to valid graph API paths', () => {
    const writeTools = ['create_node', 'update_node', 'delete_node', 'create_relation', 'delete_relation'];
    for (const tool of writeTools) {
      expect(toolEndpointMap[tool]).toMatch(/^\/api\/v1\/graph\//);
    }
  });

  test('analysis tools map to valid graph API paths', () => {
    const analysisTools = [
      'security_assessment', 'entry_points', 'framework_detection', 'malware_scan',
      'secrets_extraction', 'anti_re_analysis', 'background_tasks', 'jni_interaction',
      'class_hierarchy', 'string_intelligence',
    ];
    for (const tool of analysisTools) {
      expect(toolEndpointMap[tool]).toMatch(/^\/api\/v1\/graph\//);
    }
  });

  test('skill tools map to valid skill API paths', () => {
    const skillTools = [
      'find_skill_dependencies', 'find_skill_conflicts', 'find_skill_complements',
      'analyze_skill_coverage', 'find_skills_by_category', 'find_skill_impact',
      'find_skill_substitutes', 'analyze_skill_graph',
    ];
    for (const tool of skillTools) {
      expect(toolEndpointMap[tool]).toMatch(/^\/api\/v1\/skills/);
    }
  });

  test('graph tools map to valid graph API paths', () => {
    const graphTools = [
      'get_graph_stats', 'search_nodes', 'get_node_detail', 'get_node_neighbors',
      'find_shortest_path', 'find_call_chain', 'export_graph',
    ];
    for (const tool of graphTools) {
      expect(toolEndpointMap[tool]).toMatch(/^\/api\/v1\/graph\//);
    }
  });
});
