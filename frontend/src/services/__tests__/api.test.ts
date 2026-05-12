import { describe, test, expect, vi, beforeEach } from 'vitest';

// Create mock functions that will be returned by axios.create
const mockGet = vi.fn();
const mockPost = vi.fn();
const mockPut = vi.fn();
const mockDelete = vi.fn();

vi.mock('axios', () => ({
  default: {
    create: vi.fn(() => ({
      get: mockGet,
      post: mockPost,
      put: mockPut,
      delete: mockDelete,
      interceptors: {
        response: {
          use: vi.fn(),
        },
      },
    })),
  },
}));

// Must import after mock setup
const api = await import('../api');

function wrapData<T>(data: T) {
  return { data: { success: true, message: null, data } };
}

describe('api service', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('all exported functions exist and are callable', () => {
    const fns = [
      api.getGraphStats, api.findNodesPaged, api.getNode, api.getNeighbors, api.searchNodes,
      api.getFullGraph, api.findPath, api.getCallChain, api.getCallers, api.getStringBackrefs,
      api.getNodeScope, api.getReachability,
      api.batchQuery, api.searchStrings, api.findMethodPatterns, api.exportGraph,
      api.renameNode, api.annotateNode, api.listProjects, api.createProject,
      api.getProject, api.deleteProject, api.getCrossProjectDiff,
      api.importSkills, api.findSkillDependencies, api.findSkillConflicts,
      api.findSkillComplements, api.analyzeSkillCoverage, api.findSkillsByCategory,
      api.findSkillImpact, api.findSkillSubstitutes, api.analyzeSkillGraph,
    ];
    for (const fn of fns) {
      expect(typeof fn).toBe('function');
    }
  });

  test('getGraphStats returns stats data', async () => {
    const mockData = {
      totalNodes: 100,
      totalEdges: 200,
      nodesByType: { Method: 50, Class: 50 },
      edgesByType: { CALLS: 200 },
      neo4jConnected: true,
    };
    mockGet.mockResolvedValue(wrapData(mockData));

    const result = await api.getGraphStats('test-project');
    expect(result.totalNodes).toBe(100);
    expect(result.totalEdges).toBe(200);
    expect(result.neo4jConnected).toBe(true);
    expect(mockGet).toHaveBeenCalledWith('/graph/stats', expect.objectContaining({
      params: expect.objectContaining({ projectId: 'test-project' }),
    }));
  });

  test('searchNodes passes query and limit params', async () => {
    mockGet.mockResolvedValue(wrapData([]));

    await api.searchNodes('onClick', 10, 'proj-1');
    expect(mockGet).toHaveBeenCalledWith('/graph/search', expect.objectContaining({
      params: expect.objectContaining({ q: 'onClick', limit: 10, projectId: 'proj-1' }),
    }));
  });

  test('listProjects calls /projects endpoint', async () => {
    const mockProjects = [
      { id: 'p1', name: 'App1', description: 'Test project', createdAt: '2025-01-01', nodeCount: 10, edgeCount: 20 },
    ];
    mockGet.mockResolvedValue(wrapData(mockProjects));

    const result = await api.listProjects();
    expect(result).toHaveLength(1);
    expect(result[0].id).toBe('p1');
    expect(mockGet).toHaveBeenCalledWith('/projects');
  });

  test('exportGraph sends format and projectId', async () => {
    const mockExport = { nodes: [], edges: [], format: 'json', totalNodes: 0, totalEdges: 0 };
    mockGet.mockResolvedValue(wrapData(mockExport));

    const result = await api.exportGraph('json', 'proj-x');
    expect(result.format).toBe('json');
    expect(mockGet).toHaveBeenCalledWith('/graph/export', expect.objectContaining({
      params: expect.objectContaining({ format: 'json', projectId: 'proj-x' }),
    }));
  });
});
