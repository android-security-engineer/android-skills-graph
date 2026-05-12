import axios from 'axios';
import { message as antMessage } from 'antd';
import type { ApiResponse, GraphStats, GraphNode, NeighborResult, Project, PagedNodesResult, StringSearchResult, ExportResult, CallersResult, StringBackrefResult, ScopeResult, ReachabilityResult, PermissionAnalysisResult, SemanticAnalysisResult, BatchQueryItem, BatchResult, EntryPointResult, ProjectDiffResult, SecurityAssessmentResult, PatternDetectionResult, DataFlowResult } from '../types';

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

export async function analyzePermissions(ids: string[], projectId?: string): Promise<PermissionAnalysisResult> {
  const res = await api.get<ApiResponse<PermissionAnalysisResult>>('/graph/chain/permissions', {
    params: { ids: ids.join(','), ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeChainSemantics(id: string, depth = 5, projectId?: string): Promise<SemanticAnalysisResult> {
  const res = await api.get<ApiResponse<SemanticAnalysisResult>>('/graph/nodes/semantics', {
    params: { id, depth, ...(projectId ? { projectId } : {}) },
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

export async function uploadApk(file: File, projectName?: string): Promise<Record<string, unknown>> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<Record<string, unknown>>>('/apk/upload', formData, {
    params: projectName ? { projectName } : undefined,
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
  return res.data.data;
}

export async function uploadNative(file: File, soPath: string, arch = 'arm64'): Promise<Record<string, unknown>> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<Record<string, unknown>>>('/apk/native/upload', formData, {
    params: { soPath, arch },
    headers: { 'Content-Type': 'multipart/form-data' },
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

export async function createProject(name: string, apkName?: string): Promise<Project> {
  const res = await api.post<ApiResponse<Project>>('/projects', { name, apkName: apkName ?? '' });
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

export async function getEntryPoints(projectId?: string): Promise<EntryPointResult> {
  const res = await api.get<ApiResponse<EntryPointResult>>('/graph/entrypoints', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getCrossProjectDiff(projectA: string, projectB: string): Promise<ProjectDiffResult> {
  const res = await api.get<ApiResponse<ProjectDiffResult>>('/graph/diff', {
    params: { projectA, projectB },
  });
  return res.data.data;
}

export async function getSecurityAssessment(projectId?: string): Promise<SecurityAssessmentResult> {
  const res = await api.get<ApiResponse<SecurityAssessmentResult>>('/graph/security/assessment', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectFrameworkPatterns(projectId?: string): Promise<PatternDetectionResult> {
  const res = await api.get<ApiResponse<PatternDetectionResult>>('/graph/patterns/detect', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function traceDataFlow(sourceId: string, fieldName: string, maxDepth = 5, projectId?: string): Promise<DataFlowResult> {
  const res = await api.get<ApiResponse<DataFlowResult>>('/graph/dataflow', {
    params: { sourceId, fieldName, maxDepth, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function traceTaintFlow(sourceId: string, sinkTypes?: string[], maxDepth = 10, projectId?: string): Promise<Record<string, unknown>> {
  const params: Record<string, unknown> = { sourceId, maxDepth, ...(projectId ? { projectId } : {}) };
  if (sinkTypes && sinkTypes.length > 0) params.sinkTypes = sinkTypes.join(',');
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/taint', { params });
  return res.data.data;
}

export async function getClassHierarchy(id: string, projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/hierarchy', {
    params: { id, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function getOverrideChain(methodId: string, projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/overrides', {
    params: { methodId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function resolveVirtualDispatch(methodId: string, projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/dispatch', {
    params: { methodId, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeIcc(projectId: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/icc', {
    params: { projectId },
  });
  return res.data.data;
}

export async function analyzeFeatureChain(template: string, projectId: string, maxDepth = 15): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>(`/graph/chains/${template}`, {
    params: { projectId, maxDepth },
  });
  return res.data.data;
}

export async function analyzeObfuscation(projectId: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/deobfuscation', {
    params: { projectId },
  });
  return res.data.data;
}

export async function inferNodePurpose(id: string, projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/deobfuscation/infer', {
    params: { id, ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectDeadCode(projectId: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/deadcode', {
    params: { projectId },
  });
  return res.data.data;
}

// ==================== Round 19: Deep Chain Analysis ====================

export async function analyzeCryptoChains(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/crypto/chain', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeNetworkEndpoints(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/network/endpoints', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function generateAnalysisReport(projectId: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/report', {
    params: { projectId },
  });
  return res.data.data;
}

// ==================== Round 20: RE Defense & Attack Surface ====================

export async function analyzeAntiRE(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/anti-re', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeAttackSurface(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/attack-surface', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeStringIntelligence(projectId?: string, limit = 100): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/strings/intelligence', {
    params: { ...(projectId ? { projectId } : {}), limit },
  });
  return res.data.data;
}

// ==================== Round 21: Malware Config Library ====================

export async function scanMalware(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/malware/scan', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function auditConfigSecurity(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/config/security', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function scanLibraryVulnerabilities(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/libraries/vulnerabilities', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

// ==================== Round 22: Secret Similarity Impact Instruction ====================

export async function extractSecrets(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/secrets/extract', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function detectCodeSimilarity(projectId?: string, threshold = 0.5): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/similarity/detect', {
    params: { ...(projectId ? { projectId } : {}), threshold },
  });
  return res.data.data;
}

export async function analyzeImpact(nodeId: string, projectId?: string, maxDepth = 5): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>(`/graph/impact/${encodeURIComponent(nodeId)}`, {
    params: { ...(projectId ? { projectId } : {}), maxDepth },
  });
  return res.data.data;
}

export async function analyzeInstructionPatterns(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/instructions/patterns', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

// ==================== Round 23: Background Permission Datastructure Report ====================

export async function analyzeBackgroundTasks(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/background/tasks', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzePermissionFlow(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/permissions/flow', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeDataStructures(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/data/structures', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

// ==================== Round 24: Resource JNI Manifest ControlFlow ====================

export async function analyzeResourceRefs(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/resource/refs', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeJniInteraction(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/jni/interaction', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeManifestDeep(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/manifest/deep', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeControlFlowFeatures(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/controlflow/features', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
