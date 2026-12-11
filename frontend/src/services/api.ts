import axios from 'axios';
import { message as antMessage } from 'antd';
import type {
  ApiResponse, GraphStats, GraphNode, GraphEdge, NeighborResult, Project, PagedNodesResult,
  StringSearchResult, ExportResult, CallersResult, StringBackrefResult, ScopeResult,
  ReachabilityResult, BatchQueryItem, BatchResult, ProjectDiffResult,
  SkillDependenciesResult, SkillConflictsResult, SkillComplementsResult,
  SkillCoverageResult, SkillImpactResult, SkillSubstitutesResult,
  SkillGraphAnalysis,
  SecurityAssessmentResult, EntryPointResult, PatternDetectionResult,
  HealthResult, KnowledgeBaseRelation, CrossKbLink, CrossKbLinksResult,
  VersionsResult, VersionApisResult, ApiTimeline,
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

export async function getNode(id: string, projectId?: string): Promise<GraphNode> {
  const res = await api.get<ApiResponse<GraphNode>>('/graph/nodes/detail', {
    params: { id, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getNeighbors(id: string, depth = 1, projectId?: string): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>('/graph/nodes/neighbors', {
    params: { id, depth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function searchNodes(query: string, limit = 20, projectId?: string): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<{ nodes: GraphNode[]; total: number }>>('/graph/search', {
    params: { q: query, limit, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data.nodes ?? [];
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

export async function getCallChain(
  startNodeId: string,
  depth = 5,
  edgeTypes?: string[],
  projectId?: string,
): Promise<NeighborResult> {
  const params: Record<string, unknown> = { depth };
  if (edgeTypes && edgeTypes.length > 0) {
    params.edgeTypes = edgeTypes.join(',');
  }
  if (projectId) params.projectId = projectId;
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
  // No dedicated `/graph/strings/backref` endpoint exists server-side — compose it from
  // the real string search: strings whose value contains `value`, surfaced as backref methods.
  const result = await searchStrings(value, projectId, 50, 0);
  const methods = (result.strings ?? []) as unknown as GraphNode[];
  return {
    methods,
    total: result.total ?? methods.length,
    summary: `Found ${result.total ?? methods.length} string(s) containing '${value}'`,
  };
}

export async function getNodeScope(id: string, projectId?: string): Promise<ScopeResult> {
  // No dedicated `/graph/nodes/scope` endpoint exists server-side — compose it from the
  // real node detail + 1-hop neighbor traversal, split into incoming/outgoing calls.
  const [node, neighbors] = await Promise.all([
    getNode(id, projectId),
    getNeighbors(id, 1, projectId),
  ]);
  const byId = new Map<string, GraphNode>();
  for (const n of neighbors.nodes ?? []) byId.set(n.id, n);
  byId.set(node.id, node);
  const outgoingCalls: ScopeResult['outgoingCalls'] = [];
  const incomingCalls: ScopeResult['incomingCalls'] = [];
  for (const e of neighbors.edges ?? []) {
    if (e.source === id) {
      const t = byId.get(e.target);
      outgoingCalls.push({
        edgeType: e.type,
        targetId: e.target,
        targetType: t?.type ?? '',
        targetName: String(t?.displayName ?? t?.name ?? e.target),
      });
    } else if (e.target === id) {
      const s = byId.get(e.source);
      incomingCalls.push({
        edgeType: e.type,
        sourceId: e.source,
        sourceType: s?.type ?? '',
        sourceName: String(s?.displayName ?? s?.name ?? e.source),
      });
    }
  }
  return {
    node,
    outgoingCalls,
    incomingCalls,
    summary: `Scope of ${id}: ${outgoingCalls.length} outgoing, ${incomingCalls.length} incoming`,
  };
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
  const res = await api.get<ApiResponse<{ nodes: GraphNode[]; total: number }>>(`/graph/patterns/${pattern}`, {
    params: { ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data.nodes ?? [];
}

export async function exportGraph(format = 'json', projectId?: string, limit = 5000): Promise<ExportResult> {
  const res = await api.get<ApiResponse<ExportResult>>('/graph/export', {
    params: { format, ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}

export async function renameNode(id: string, displayName: string, projectId?: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>('/graph/nodes/rename', {
    nodeId: id,
    displayName,
    ...(projectId ? { projectId } : {}),
  });
  return res.data.data;
}

export async function annotateNode(id: string, key: string, value: string, projectId?: string): Promise<string> {
  const res = await api.put<ApiResponse<string>>('/graph/nodes/annotate', {
    nodeId: id,
    key,
    value,
    ...(projectId ? { projectId } : {}),
  });
  return res.data.data;
}

// ==================== Node / Edge CRUD API ====================

export interface NodeInput {
  id: string;
  type: string;
  name: string;
  description?: string;
  category?: string;
  domain?: string;
  toolType?: string;
  projectId?: string;
  [key: string]: unknown;
}

export interface EdgeInput {
  sourceId: string;
  targetId: string;
  type: string;
  strength?: string;
  description?: string;
  projectId?: string;
}

// Upsert a node (create or update) on the composite (projectId, id) identity.
export async function upsertNode(node: NodeInput): Promise<GraphNode> {
  const res = await api.post<ApiResponse<GraphNode>>('/graph/nodes', node);
  return res.data.data;
}

export async function deleteNode(id: string, projectId?: string): Promise<string> {
  const res = await api.delete<ApiResponse<string>>(`/graph/nodes/${encodeURIComponent(id)}`, {
    params: projectId ? { projectId } : {},
  });
  return res.data.data;
}

// Upsert a directed edge between two existing nodes (404 if an endpoint is missing).
export async function upsertEdge(edge: EdgeInput): Promise<GraphEdge> {
  const res = await api.post<ApiResponse<GraphEdge>>('/graph/edges', edge);
  return res.data.data;
}

export async function deleteEdge(
  sourceId: string,
  targetId: string,
  type: string,
  projectId?: string,
): Promise<string> {
  const res = await api.delete<ApiResponse<string>>('/graph/edges', {
    params: { sourceId, targetId, type, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

// ==================== Project API ====================

export async function listProjects(): Promise<Project[]> {
  const res = await api.get<ApiResponse<Project[]>>('/projects');
  return res.data.data;
}

export async function createProject(name: string, description?: string): Promise<Project> {
  const res = await api.post<ApiResponse<Project>>('/projects', { name, description: description ?? '' });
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
  // No dedicated `/graph/diff` endpoint exists server-side — compose the diff from the two
  // projects' real stats + full-graph node id sets (added/removed/common over node ids).
  const [statsA, statsB, fullA, fullB] = await Promise.all([
    getGraphStats(projectA),
    getGraphStats(projectB),
    getFullGraph(500, projectA),
    getFullGraph(500, projectB),
  ]);
  const idsA = new Set((fullA.nodes ?? []).map((n) => n.id));
  const idsB = new Set((fullB.nodes ?? []).map((n) => n.id));
  const added = [...idsB].filter((id) => !idsA.has(id));
  const removed = [...idsA].filter((id) => !idsB.has(id));
  let common = 0;
  idsA.forEach((id) => { if (idsB.has(id)) common += 1; });
  return {
    projectA,
    projectB,
    statsA: { nodes: statsA.totalNodes, edges: statsA.totalEdges },
    statsB: { nodes: statsB.totalNodes, edges: statsB.totalEdges },
    added,
    removed,
    common,
    totalAdded: added.length,
    totalRemoved: removed.length,
    summary: `${added.length} added, ${removed.length} removed, ${common} common (node-id sets, capped at 500 nodes per project)`,
  };
}

// ==================== Skill Knowledge Graph API ====================

export interface ImportJobSubmitted {
  jobId: string;
  status: string;
  message: string;
}

export interface ImportJobStatus {
  id: string;
  status: string;
  [key: string]: unknown;
}

export async function importSkills(file: File, projectId: string): Promise<ImportJobSubmitted> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<ImportJobSubmitted>>('/skills/import', formData, {
    params: { projectId },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
  return res.data.data;
}

export async function getImportStatus(jobId: string): Promise<ImportJobStatus> {
  const res = await api.get<ApiResponse<ImportJobStatus>>(`/skills/import/${encodeURIComponent(jobId)}/status`);
  return res.data.data;
}

export async function findSkillDependencies(skillId: string, maxDepth = 3, projectId?: string): Promise<SkillDependenciesResult> {
  const res = await api.get<ApiResponse<SkillDependenciesResult>>(`/graph/skills/${encodeURIComponent(skillId)}/dependencies`, {
    params: { maxDepth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillConflicts(skillId: string, projectId?: string): Promise<SkillConflictsResult> {
  const res = await api.get<ApiResponse<SkillConflictsResult>>(`/graph/skills/${encodeURIComponent(skillId)}/conflicts`, {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillComplements(skillId: string, projectId?: string): Promise<SkillComplementsResult> {
  const res = await api.get<ApiResponse<SkillComplementsResult>>(`/graph/skills/${encodeURIComponent(skillId)}/complements`, {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeSkillCoverage(projectId?: string): Promise<SkillCoverageResult> {
  const res = await api.get<ApiResponse<SkillCoverageResult>>('/graph/skills/coverage', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function findSkillsByCategory(category: string, projectId?: string): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<{ skills: GraphNode[] }>>(`/graph/skills/category/${encodeURIComponent(category)}`, {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data.skills;
}

export async function findSkillImpact(skillId: string, projectId?: string, maxDepth = 3): Promise<SkillImpactResult> {
  const res = await api.get<ApiResponse<SkillImpactResult>>(`/graph/skills/${encodeURIComponent(skillId)}/impact`, {
    params: { ...(projectId ? { projectId } : {}), maxDepth },
  });
  return res.data.data;
}

export async function findSkillSubstitutes(skillId: string, projectId?: string): Promise<SkillSubstitutesResult> {
  const res = await api.get<ApiResponse<SkillSubstitutesResult>>(`/graph/skills/${encodeURIComponent(skillId)}/substitutes`, {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeSkillGraph(projectId?: string): Promise<SkillGraphAnalysis> {
  const res = await api.get<ApiResponse<SkillGraphAnalysis>>('/graph/skills/graph', {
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

// ==================== Management / KB API ====================

// ==================== Version Timeline API ====================
// A versioned knowledge base (one product = one projectId) tracks its release history as
// :Version nodes, each release's API surface as :Api snapshot nodes, wired via DEFINED_IN
// (Api→Version) and EVOLVED_FROM (Api@vN→Api@vN-1). These three GETs back the timeline views.

export async function listVersions(projectId?: string): Promise<VersionsResult> {
  const res = await api.get<ApiResponse<VersionsResult>>('/graph/versions', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function listVersionApis(versionId: string, projectId?: string): Promise<VersionApisResult> {
  const res = await api.get<ApiResponse<VersionApisResult>>('/graph/version-apis', {
    params: { versionId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getApiTimeline(stableKey: string, projectId?: string): Promise<ApiTimeline> {
  const res = await api.get<ApiResponse<ApiTimeline>>('/graph/api-timeline', {
    params: { stableKey, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getHealth(): Promise<HealthResult> {
  const res = await api.get<ApiResponse<HealthResult>>('/graph/health');
  return res.data.data;
}

export async function clearProjectGraph(projectId: string): Promise<string> {
  const res = await api.delete<ApiResponse<string>>('/graph/clear', { params: { projectId } });
  return res.data.data;
}

export async function listKnowledgeBaseRelations(projectId: string): Promise<KnowledgeBaseRelation[]> {
  const res = await api.get<ApiResponse<KnowledgeBaseRelation[]>>(
    `/projects/${encodeURIComponent(projectId)}/relations`,
  );
  return res.data.data;
}

export async function linkKnowledgeBases(
  projectId: string,
  target: string,
  type?: string,
  description?: string,
): Promise<KnowledgeBaseRelation> {
  const res = await api.post<ApiResponse<KnowledgeBaseRelation>>(
    `/projects/${encodeURIComponent(projectId)}/relations`,
    { target, ...(type ? { type } : {}), ...(description ? { description } : {}) },
  );
  return res.data.data;
}

export async function unlinkKnowledgeBases(
  projectId: string,
  targetId: string,
  type?: string,
): Promise<string> {
  const res = await api.delete<ApiResponse<string>>(
    `/projects/${encodeURIComponent(projectId)}/relations/${encodeURIComponent(targetId)}`,
    { params: type ? { type } : {} },
  );
  return res.data.data;
}

export interface CrossKbLinkInput {
  sourceProjectId: string;
  sourceId: string;
  targetProjectId: string;
  targetId: string;
  type?: string;
  description?: string;
}

export async function createCrossKbLink(link: CrossKbLinkInput): Promise<CrossKbLink> {
  const res = await api.post<ApiResponse<CrossKbLink>>('/graph/nodes/cross-link', link);
  return res.data.data;
}

export async function listCrossKbLinks(projectId: string): Promise<CrossKbLinksResult> {
  const res = await api.get<ApiResponse<CrossKbLinksResult>>('/graph/cross-kb-links', {
    params: { projectId },
  });
  return res.data.data;
}
