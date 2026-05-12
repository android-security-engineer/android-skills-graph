export interface GraphStats {
  totalNodes: number;
  totalEdges: number;
  nodesByType: Record<string, number>;
  edgesByType: Record<string, number>;
  neo4jConnected?: boolean;
}

export interface GraphNode {
  id: string;
  type: string;
  layer: string;
  name: string;
  displayName?: string;
  [key: string]: unknown;
}

export interface GraphEdge {
  source: string;
  target: string;
  type: string;
  [key: string]: unknown;
}

export interface NeighborResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface ParseResult {
  apkName: string;
  filename: string;
  totalNodes: number;
  totalEdges: number;
  nativeMethods: number;
  projectId?: string;
}

export interface ApiResponse<T> {
  success: boolean;
  message: string | null;
  data: T;
}

export interface NodeTypeStat {
  type: string;
  count: number;
}

export interface Project {
  id: string;
  name: string;
  apkName: string;
  createdAt: string;
  nodeCount: number;
  edgeCount: number;
  nodesByType?: NodeTypeStat[];
  layers?: string[];
}

export interface PagedNodesResult {
  nodes: GraphNode[];
  total: number;
}

export interface StringSearchResult {
  strings: GraphNode[];
  total: number;
}

export interface ExportResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
  format: string;
  totalNodes: number;
  totalEdges: number;
}

export interface CallersResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
  summary: string;
}

export interface StringBackrefResult {
  methods: GraphNode[];
  total: number;
  summary: string;
}

export interface ScopeResult {
  node: GraphNode;
  outgoingCalls: { edgeType: string; targetId: string; targetType: string; targetName: string }[];
  incomingCalls: { edgeType: string; sourceId: string; sourceType: string; sourceName: string }[];
  members?: { id: string; type: string; name: string }[];
  summary: string;
}

export interface ReachabilityResult {
  paths: Array<{ nodes: GraphNode[]; edges: GraphEdge[] }>;
  totalPaths: number;
  summary: string;
}

export interface PermissionFinding {
  nodeId: string;
  nodeName: string;
  nodeType: string;
  permissions: string[];
  matchedPattern: string;
}

export interface PermissionAnalysisResult {
  findings: PermissionFinding[];
  uniquePermissions: string[];
  totalPermissions: number;
  riskLevel: string;
  summary: string;
}

export interface SemanticNode {
  nodeId: string;
  nodeName: string;
  nodeType: string;
  role: string;
}

export interface SemanticAnalysisResult {
  chain: SemanticNode[];
  tags: string[];
  riskLevel: string;
  totalNodes: number;
  summary: string;
}

export interface BatchQueryItem {
  type: string;
  params: Record<string, unknown>;
}

export interface BatchResult {
  results: Record<string, unknown>;
  summary: string;
}

export type ViewMode = 'card' | 'list';

/** User type placeholder — will be expanded when authentication is introduced */
export interface User {
  id: string;
}

export interface EntryPoint {
  id: string;
  name: string;
  type: string;
  displayName?: string;
  isLauncher?: boolean;
  actions?: string[];
  reachableCount: number;
  reachable: { id: string; name: string; type: string }[];
}

export interface EntryPointResult {
  entryPoints: EntryPoint[];
  totalEntryPoints: number;
  launcherCount: number;
  countByType: Record<string, number>;
  summary: string;
}

export interface ProjectDiffResult {
  projectA: string;
  projectB: string;
  statsA: { nodes: number; edges: number };
  statsB: { nodes: number; edges: number };
  added: string[];
  removed: string[];
  common: number;
  totalAdded: number;
  totalRemoved: number;
  summary: string;
}

export interface SecurityFinding {
  nodeId: string;
  nodeName: string;
  nodeType: string;
  patternId: string;
  description: string;
  severity: string;
  confidence: string;
  matchedKeywords: string[];
}

export interface SecurityAssessmentResult {
  findings: SecurityFinding[];
  riskLevel: string;
  highSeverityCount: number;
  mediumSeverityCount: number;
  totalFindings: number;
  categories: string[];
  totalScanned: number;
  summary: string;
}

export interface FrameworkDetection {
  frameworkId: string;
  frameworkName: string;
  category: string;
  matchCount: number;
  matchedNodes: { nodeId: string; nodeName: string; matchedSignature: string }[];
}

export interface PatternDetectionResult {
  frameworks: FrameworkDetection[];
  totalFrameworks: number;
  categories: string[];
  antiAnalysis: {
    techniques: FrameworkDetection[];
    totalTechniques: number;
    hasAntiDebug: boolean;
    hasAntiHook: boolean;
    hasObfuscation: boolean;
    protectionLevel: string;
  };
  summary: string;
}

export interface DataFlowPath {
  sourceName: string;
  sourceType: string;
  sourceId: string;
  targetName: string;
  targetType: string;
  targetId: string;
  edgeTypes: string[];
  pathLength: number;
  chain: { id: string; name: string; type: string }[];
}

export interface DataFlowResult {
  flows: DataFlowPath[];
  totalFlows: number;
  fieldName: string;
  maxDepth: number;
  uniqueTargets: number;
  summary: string;
}
