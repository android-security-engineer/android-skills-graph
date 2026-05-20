import axios from 'axios';
import { message as antMessage } from 'antd';
import type {
  ApiResponse, GraphStats, GraphNode, NeighborResult, Project, PagedNodesResult,
  StringSearchResult, ExportResult, CallersResult, StringBackrefResult, ScopeResult,
  ReachabilityResult, BatchQueryItem, BatchResult, ProjectDiffResult,
  SkillDependenciesResult, SkillConflictsResult, SkillComplementsResult,
  SkillCoverageResult, SkillImpactResult, SkillSubstitutesResult,
  SkillGraphAnalysis, ImportSkillsResult,
  SecurityAssessmentResult, EntryPointResult, PatternDetectionResult,
} from '../types';

const api = axios.create({
  baseURL: '/api/v1',
  timeout: 10000,
});

api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.code === 'ERR_CANCELED') return Promise.reject(error);

    const status = error.response?.status;
    const msg = error.response?.data?.message
      || error.response?.statusText
      || (error.code === 'ECONNABORTED' ? 'Request timeout' : 'Network error');

    console.error('[API Error]', error.config?.url, status, msg);

    if (!status || status >= 500) {
      antMessage.error(`Server error: ${msg}`);
    }

    return Promise.reject(error);
  },
);

// ==================== Graph API ====================

export async function getGraphStats(projectId?: string, summaryOnly = false): Promise<GraphStats> {
  const res = await api.get<ApiResponse<GraphStats>>('/graph/stats', {
    params: { ...(projectId ? { projectId } : {}), summaryOnly },
  });
  return res.data.data;
}

export async function findNodesPaged(params: {
  type?: string;
  layer?: string;
  search?: string;
  projectId?: string;
  limit?: number;
  offset?: number;
}): Promise<PagedNodesResult> {
  const res = await api.get<ApiResponse<PagedNodesResult>>('/graph/nodes', { params });
  return res.data.data;
}

export async function getNode(id: string): Promise<GraphNode> {
  const res = await api.get<ApiResponse<GraphNode>>('/graph/nodes/detail', { params: { id } });
  return res.data.data;
}

export async function getNeighbors(id: string, depth = 1): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/nodes/neighbors', { params: { id, depth } });
  return res.data.data;
}

export async function searchNodes(query: string, limit = 20, projectId?: string): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>('/graph/search', {
    params: { q: query, limit, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getFullGraph(limit = 500, projectId?: string): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/full', {
    params: { limit, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findPath(sourceId: string, targetId: string, projectId?: string): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/nodes/path', {
    params: { sourceId, targetId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getCallChain(startNodeId: string, depth = 5, edgeTypes?: string[]): Promise<NeighborResult> {
  const params: Record<string, unknown> = { depth };
  if (edgeTypes && edgeTypes.length > 0) {
    params.edgeTypes = edgeTypes.join(',');
  }
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/nodes/callchain', { params: { id: startNodeId, ...params } });
  return res.data.data;
}

export async function getCallers(id: string, depth = 3, edgeTypes?: string[], projectId?: string): Promise<CallersResult> {
  const res = await api.get<ApiResponse<CallersResult>>('/graph/nodes/callers', {
    params: { id, depth, ...(edgeTypes?.length ? { edgeTypes } : {}), ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getStringBackrefs(value: string, projectId?: string): Promise<StringBackrefResult> {
  const res = await api.get<ApiResponse<StringBackrefResult>>('/graph/strings/backref', {
    params: { value, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getNodeScope(id: string, projectId?: string): Promise<ScopeResult> {
  const res = await api.get<ApiResponse<ScopeResult>>('/graph/nodes/scope', {
    params: { id, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getReachability(sourceId: string, targetId: string, maxDepth = 6, projectId?: string): Promise<ReachabilityResult> {
  const res = await api.get<ApiResponse<ReachabilityResult>>('/graph/nodes/reachability', {
    params: { sourceId, targetId, maxDepth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function batchQuery(queries: BatchQueryItem[]): Promise<BatchResult> {
  const res = await api.post<ApiResponse<BatchResult>>('/graph/batch', { queries });
  return res.data.data;
}

export async function searchStrings(query?: string, projectId?: string, limit = 50, offset = 0): Promise<StringSearchResult> {
  const res = await api.get<ApiResponse<StringSearchResult>>('/graph/strings', {
    params: { ...(query ? { query } : {}), ...(projectId ? { projectId } : {}), limit, offset },
  });
  return res.data.data;
}

export async function findMethodPatterns(pattern: string, projectId?: string, limit = 100): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>(`/graph/patterns/${pattern}`, {
    params: { ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}

export async function exportGraph(format = 'json', projectId?: string, limit = 5000): Promise<ExportResult> {
  const res = await api.get<ApiResponse<ExportResult>>('/graph/export', {
    params: { format, ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}

export async function renameNode(id: string, displayName: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>('/graph/nodes/rename', {
    nodeId: id,
    displayName,
  });
  return res.data.data;
}

export async function annotateNode(id: string, key: string, value: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>('/graph/nodes/annotate', {
    nodeId: id,
    key,
    value,
  });
  return res.data.data;
}

// ==================== Project API ====================

export async function listProjects(): Promise<Project[]> {
  const res = await api.get<ApiResponse<Project[]>>('/projects');
  return res.data.data;
}

export async function createProject(name: string, sourceName?: string): Promise<Project> {
  const res = await api.post<ApiResponse<Project>>('/projects', { name, sourceName: sourceName ?? '' });
  return res.data.data;
}

export async function getProject(id: string): Promise<Project> {
  const res = await api.get<ApiResponse<Project>>(`/projects/${encodeURIComponent(id)}`);
  return res.data.data;
}

export async function deleteProject(id: string): Promise<string> {
  const res = await api.delete<ApiResponse<string>>(`/projects/${encodeURIComponent(id)}`);
  return res.data.data;
}

export async function getCrossProjectDiff(projectA: string, projectB: string): Promise<ProjectDiffResult> {
  const res = await api.get<ApiResponse<ProjectDiffResult>>('/graph/diff', {
    params: { projectA, projectB },
  });
  return res.data.data;
}

// ==================== Skill Knowledge Graph API ====================

export async function importSkills(file: File, projectId: string): Promise<ImportSkillsResult> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<ImportSkillsResult>>('/skills/import', formData, {
    params: { projectId },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
  return res.data.data;
}

export async function findSkillDependencies(skillId: string, maxDepth = 3, projectId?: string): Promise<SkillDependenciesResult> {
  const res = await api.get<ApiResponse<SkillDependenciesResult>>('/skills/dependencies', {
    params: { skillId, maxDepth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillConflicts(skillId: string, projectId?: string): Promise<SkillConflictsResult> {
  const res = await api.get<ApiResponse<SkillConflictsResult>>('/skills/conflicts', {
    params: { skillId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillComplements(skillId: string, projectId?: string): Promise<SkillComplementsResult> {
  const res = await api.get<ApiResponse<SkillComplementsResult>>('/skills/complements', {
    params: { skillId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeSkillCoverage(projectId?: string): Promise<SkillCoverageResult> {
  const res = await api.get<ApiResponse<SkillCoverageResult>>('/skills/coverage', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillsByCategory(category: string, projectId?: string): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>('/skills/by-category', {
    params: { category, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillImpact(skillId: string, projectId?: string, maxDepth = 3): Promise<SkillImpactResult> {
  const res = await api.get<ApiResponse<SkillImpactResult>>(`/skills/impact/${encodeURIComponent(skillId)}`, {
    params: { ...(projectId ? { projectId } : {}), maxDepth },
  });
  return res.data.data;
}

export async function findSkillSubstitutes(skillId: string, projectId?: string): Promise<SkillSubstitutesResult> {
  const res = await api.get<ApiResponse<SkillSubstitutesResult>>('/skills/substitutes', {
    params: { skillId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeSkillGraph(projectId?: string): Promise<SkillGraphAnalysis> {
  const res = await api.get<ApiResponse<SkillGraphAnalysis>>('/skills/graph/analysis', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

// ==================== Advanced Analysis API ====================

export async function getSecurityAssessment(projectId?: string): Promise<SecurityAssessmentResult> {
  const res = await api.get<ApiResponse<SecurityAssessmentResult>>('/graph/security', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getEntryPoints(projectId?: string): Promise<EntryPointResult> {
  const res = await api.get<ApiResponse<EntryPointResult>>('/graph/entrypoints', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectFrameworkPatterns(projectId?: string): Promise<PatternDetectionResult> {
  const res = await api.get<ApiResponse<PatternDetectionResult>>('/graph/frameworks', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function scanMalware(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/malware', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function extractSecrets(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/secrets', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeAntiRE(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/anti-re', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeBackgroundTasks(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/background', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeJniInteraction(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/jni-interaction', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getClassHierarchy(nodeId: string, projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/hierarchy', {
    params: { nodeId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeStringIntelligence(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/strings-intel', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
