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
      api.upsertNode, api.deleteNode, api.upsertEdge, api.deleteEdge,
      api.getHealth, api.clearProjectGraph,
      api.listKnowledgeBaseRelations, api.linkKnowledgeBases, api.unlinkKnowledgeBases,
      api.createCrossKbLink, api.listCrossKbLinks,
    ];
    for (const fn of fns) {
      expect(typeof fn).toBe('function');
    }
  });

  test('upsertNode POSTs the node body to /graph/nodes', async () => {
    mockPost.mockResolvedValue(wrapData({ id: 'Skill:skill:x', name: 'X' }));

    const result = await api.upsertNode({ id: 'Skill:skill:x', type: 'Skill', name: 'X', projectId: 'kb1' });
    expect(result.id).toBe('Skill:skill:x');
    expect(mockPost).toHaveBeenCalledWith('/graph/nodes',
      expect.objectContaining({ id: 'Skill:skill:x', type: 'Skill', projectId: 'kb1' }));
  });

  test('deleteNode DELETEs /graph/nodes/{id} with projectId param', async () => {
    mockDelete.mockResolvedValue(wrapData('Deleted node: Skill:skill:x'));

    await api.deleteNode('Skill:skill:x', 'kb1');
    expect(mockDelete).toHaveBeenCalledWith('/graph/nodes/Skill%3Askill%3Ax',
      expect.objectContaining({ params: { projectId: 'kb1' } }));
  });

  test('upsertEdge POSTs the edge body to /graph/edges', async () => {
    mockPost.mockResolvedValue(wrapData({ type: 'DEPENDS_ON', weight: 1.0 }));

    await api.upsertEdge({ sourceId: 'a', targetId: 'b', type: 'DEPENDS_ON', strength: 'strong', projectId: 'kb1' });
    expect(mockPost).toHaveBeenCalledWith('/graph/edges',
      expect.objectContaining({ sourceId: 'a', targetId: 'b', type: 'DEPENDS_ON', strength: 'strong' }));
  });

  test('deleteEdge DELETEs /graph/edges with source/target/type params', async () => {
    mockDelete.mockResolvedValue(wrapData('Deleted edge'));

    await api.deleteEdge('a', 'b', 'DEPENDS_ON', 'kb1');
    expect(mockDelete).toHaveBeenCalledWith('/graph/edges',
      expect.objectContaining({ params: { sourceId: 'a', targetId: 'b', type: 'DEPENDS_ON', projectId: 'kb1' } }));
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
    mockGet.mockResolvedValue(wrapData({ nodes: [], total: 0 }));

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

  test('getHealth calls /graph/health', async () => {
    mockGet.mockResolvedValue(wrapData({ neo4j: 'UP', totalNodes: 145, totalEdges: 251 }));

    const result = await api.getHealth();
    expect(result.neo4j).toBe('UP');
    expect(result.totalNodes).toBe(145);
    expect(mockGet).toHaveBeenCalledWith('/graph/health');
  });

  test('clearProjectGraph DELETEs /graph/clear with projectId', async () => {
    mockDelete.mockResolvedValue(wrapData('Graph cleared for project kb1'));

    await api.clearProjectGraph('kb1');
    expect(mockDelete).toHaveBeenCalledWith('/graph/clear',
      expect.objectContaining({ params: { projectId: 'kb1' } }));
  });

  test('linkKnowledgeBases POSTs target/type to relations endpoint', async () => {
    mockPost.mockResolvedValue(wrapData({ target: 'kb2', type: 'EXTENDS' }));

    const result = await api.linkKnowledgeBases('kb1', 'kb2', 'EXTENDS', 'extends kb2');
    expect(result.target).toBe('kb2');
    expect(mockPost).toHaveBeenCalledWith('/projects/kb1/relations',
      expect.objectContaining({ target: 'kb2', type: 'EXTENDS' }));
  });

  test('listKnowledgeBaseRelations GETs relations endpoint', async () => {
    mockGet.mockResolvedValue(wrapData([{ target: 'kb2', type: 'EXTENDS' }]));

    const result = await api.listKnowledgeBaseRelations('kb1');
    expect(result).toHaveLength(1);
    expect(mockGet).toHaveBeenCalledWith('/projects/kb1/relations');
  });

  test('unlinkKnowledgeBases DELETEs relation with optional type', async () => {
    mockDelete.mockResolvedValue(wrapData('Unlinked kb1 ↔ kb2'));

    await api.unlinkKnowledgeBases('kb1', 'kb2', 'EXTENDS');
    expect(mockDelete).toHaveBeenCalledWith('/projects/kb1/relations/kb2',
      expect.objectContaining({ params: { type: 'EXTENDS' } }));
  });

  test('createCrossKbLink POSTs to /graph/nodes/cross-link', async () => {
    mockPost.mockResolvedValue(wrapData({ sourceId: 'a', targetId: 'b', crossKb: true }));

    const result = await api.createCrossKbLink({
      sourceProjectId: 'kb1', sourceId: 'a', targetProjectId: 'kb2', targetId: 'b', type: 'DEPENDS_ON',
    });
    expect(result.crossKb).toBe(true);
    expect(mockPost).toHaveBeenCalledWith('/graph/nodes/cross-link',
      expect.objectContaining({ sourceProjectId: 'kb1', targetId: 'b' }));
  });

  test('listCrossKbLinks GETs /graph/cross-kb-links with projectId', async () => {
    mockGet.mockResolvedValue(wrapData({ links: [{ sourceId: 'a' }], total: 1 }));

    const result = await api.listCrossKbLinks('kb1');
    expect(result.total).toBe(1);
    expect(mockGet).toHaveBeenCalledWith('/graph/cross-kb-links',
      expect.objectContaining({ params: { projectId: 'kb1' } }));
  });

  test('getCrossProjectDiff composes diff from stats + full graphs', async () => {
    mockGet
      .mockResolvedValueOnce(wrapData({ totalNodes: 3, totalEdges: 2 }))
      .mockResolvedValueOnce(wrapData({ totalNodes: 4, totalEdges: 3 }))
      .mockResolvedValueOnce(wrapData({ nodes: [{ id: 'a' }, { id: 'b' }, { id: 'c' }], edges: [] }))
      .mockResolvedValueOnce(wrapData({ nodes: [{ id: 'b' }, { id: 'c' }, { id: 'd' }], edges: [] }));

    const result = await api.getCrossProjectDiff('kb1', 'kb2');
    expect(result.totalAdded).toBe(1);
    expect(result.totalRemoved).toBe(1);
    expect(result.common).toBe(2);
    expect(result.added).toEqual(['d']);
    expect(result.removed).toEqual(['a']);
  });

  test('getNodeScope composes scope from detail + neighbors', async () => {
    mockGet
      .mockResolvedValueOnce(wrapData({ id: 'n1', type: 'Skill', layer: 'skill', name: 'N1' }))
      .mockResolvedValueOnce(wrapData({
        nodes: [{ id: 'n2', type: 'Skill', layer: 'skill', name: 'N2' }],
        edges: [{ source: 'n1', target: 'n2', type: 'DEPENDS_ON' }],
      }));

    const result = await api.getNodeScope('n1', 'kb1');
    expect(result.node.id).toBe('n1');
    expect(result.outgoingCalls).toHaveLength(1);
    expect(result.outgoingCalls[0].targetId).toBe('n2');
    expect(result.incomingCalls).toHaveLength(0);
  });

  test('getStringBackrefs composes backrefs from string search', async () => {
    mockGet.mockResolvedValue(wrapData({
      strings: [{ id: 's1', type: 'StringConst', layer: 'data', name: 'https://x' }],
      total: 1,
    }));

    const result = await api.getStringBackrefs('https://x', 'kb1');
    expect(result.total).toBe(1);
    expect(result.methods).toHaveLength(1);
  });

  test('getNode passes projectId to detail endpoint', async () => {
    mockGet.mockResolvedValue(wrapData({ id: 'n1', type: 'Skill', layer: 'skill', name: 'N1' }));

    await api.getNode('n1', 'kb1');
    expect(mockGet).toHaveBeenCalledWith('/graph/nodes/detail',
      expect.objectContaining({ params: expect.objectContaining({ id: 'n1', projectId: 'kb1' }) }));
  });

  test('findMethodPatterns unwraps nodes envelope', async () => {
    mockGet.mockResolvedValue(wrapData({
      nodes: [{ id: 'm1', type: 'SmaliMethod', layer: 'code', name: 'encrypt' }],
      total: 1,
    }));

    const result = await api.findMethodPatterns('crypto', 'kb1');
    expect(result).toHaveLength(1);
    expect(result[0].id).toBe('m1');
  });
});
