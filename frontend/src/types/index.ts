// ==================== Core Graph Types ====================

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
  /** Original strength label as stored on the edge (e.g. "0.8" or "strong"). */
  strength?: string;
  /** Canonical numeric weight in [0,1] derived from strength; absent when unparseable. */
  weight?: number;
  description?: string;
  [key: string]: unknown;
}

export interface NeighborResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface ApiResponse<T> {
  success: boolean;
  message: string | null;
  data: T;
}

export interface PagedNodesResult {
  nodes: GraphNode[];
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

export interface BatchQueryItem {
  type: string;
  params: Record<string, unknown>;
}

export interface BatchResult {
  summary: string;
  /** Backend returns one `query_<i>_<type>` key per sub-query plus `summary`. */
  [key: string]: unknown;
}

// ==================== Management / KB Types ====================

export interface HealthResult {
  neo4j: string;
  totalNodes: number;
  totalEdges: number;
  error?: string;
}

export interface KnowledgeBaseRelation {
  source?: string;
  target?: string;
  type?: string;
  description?: string;
  [key: string]: unknown;
}

export interface CrossKbLink {
  sourceProjectId?: string;
  sourceId?: string;
  targetProjectId?: string;
  targetId?: string;
  type?: string;
  description?: string;
  crossKb?: boolean;
  [key: string]: unknown;
}

export interface CrossKbLinksResult {
  links: CrossKbLink[];
  total: number;
}

export type ViewMode = 'card' | 'list';

/** User type placeholder -- will be expanded when authentication is introduced */
export interface User {
  id: string;
}

// ==================== Project Types ====================

export interface Project {
  id: string;
  name: string;
  description?: string;
  createdAt: string;
  nodeCount: number;
  edgeCount: number;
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

// ==================== Search Types ====================

export interface StringSearchResult {
  strings: GraphNode[];
  total: number;
}

// ==================== Skill Knowledge Graph Types ====================

export type SkillNodeType = 'Skill' | 'Category' | 'Tool' | 'Concept' | 'Parameter';

export interface SkillNode extends GraphNode {
  type: 'Skill';
  description?: string;
  category?: string;
  difficulty?: 'beginner' | 'intermediate' | 'advanced' | 'expert';
  tags?: string[];
  version?: string;
  author?: string;
}

export interface CategoryNode extends GraphNode {
  type: 'Category';
  description?: string;
  parentCategory?: string;
  skillCount?: number;
}

export interface ToolNode extends GraphNode {
  type: 'Tool';
  description?: string;
  version?: string;
  url?: string;
  category?: string;
}

export interface ConceptNode extends GraphNode {
  type: 'Concept';
  description?: string;
  domain?: string;
  relatedConcepts?: string[];
}

export interface ParameterNode extends GraphNode {
  type: 'Parameter';
  description?: string;
  paramType?: string;
  required?: boolean;
  defaultValue?: string;
}

// ==================== Skill Relation Types ====================

export type SkillRelationType =
  | 'DEPENDS_ON'
  | 'CONFLICTS_WITH'
  | 'COMPLEMENTS'
  | 'EXTENDS'
  | 'USES_TOOL'
  | 'BELONGS_TO'
  | 'IMPLEMENTS'
  | 'REQUIRES_PARAM';

export interface SkillRelation extends GraphEdge {
  type: SkillRelationType;
  description?: string;
  /** Raw strength label as stored (string) — see GraphEdge.weight for the numeric form. */
  strength?: string;
  weight?: number;
}

// ==================== Skill API Result Types (aligned to backend GraphRepository) ====================
// NOTE: these mirror the real REST payloads (nodes/edges maps + aggregates).
// The old shapes (rootSkill/dependencies[]/coveragePercentage/gaps/clusters/...) never existed
// server-side and rendered as undefined — do not reintroduce them.

export interface SkillDependencyNode extends GraphNode {
  /** Weighted transitive strength along the strongest fully-weighted DEPENDS_ON path; absent when unknown. */
  pathStrength?: number;
}

export interface SkillDependenciesResult {
  nodes: SkillDependencyNode[];
  edges: GraphEdge[];
  totalDependencies: number;
  summary: string;
}

export interface SkillConflictNode extends GraphNode {
  /** Canonical numeric edge weight in [0,1] from the conflict relation (absent when unweighted). */
  weight?: number;
  /** Raw strength label as stored on the edge. */
  strength?: string;
  description?: string;
}

export interface SkillConflict {
  skillA: string;
  skillB: string;
  conflictType: string;
  description: string;
  severity: 'low' | 'medium' | 'high';
  /** Canonical numeric edge weight in [0,1] from the conflict relation (absent when unweighted). */
  weight?: number;
  /** Raw strength label as stored on the edge. */
  strength?: string;
}

export interface SkillConflictsResult {
  conflicts: SkillConflictNode[];
  total: number;
  summary: string;
}

export interface SkillComplementNode extends GraphNode {
  /** Canonical numeric edge weight in [0,1] from the complement relation (absent when unweighted). */
  weight?: number;
  /** Raw strength label as stored on the edge. */
  strength?: string;
  description?: string;
}

export interface SkillComplement {
  skillId: string;
  skillName: string;
  complementType: string;
  synergyScore: number;
  description: string;
  /** Canonical numeric edge weight in [0,1] from the complement relation (absent when unweighted). */
  weight?: number;
  /** Raw strength label as stored on the edge. */
  strength?: string;
}

export interface SkillComplementsResult {
  complements: SkillComplementNode[];
  total: number;
  summary: string;
}

export interface SkillCoverageEntry {
  id: string;
  name: string;
  category: string | null;
  dependencyCount: number;
  complementCount: number;
  conflictCount: number;
}

export interface CategoryBreakdown {
  category: string;
  skillCount: number;
  percentage: number;
  avgDifficulty: string;
  tools: string[];
}

export interface SkillCoverageResult {
  skills: SkillCoverageEntry[];
  totalSkills: number;
  totalDependencies: number;
  totalComplements: number;
  totalConflicts: number;
  summary: string;
}

export interface SkillImpactByType {
  nodeType: string;
  count: number;
}

export interface SkillImpactEdgeBreakdown {
  edgeType: string;
  usageCount: number;
  weightedCount: number;
  totalWeight: number;
  avgWeight?: number;
}

export interface SkillImpactResult {
  skillId: string;
  affectedByType: SkillImpactByType[];
  edgeBreakdown: SkillImpactEdgeBreakdown[];
  totalAffectedNodes: number;
  weightedEdgeCount: number;
  totalEdgeWeight: number;
  maxDepth: number;
  riskLevel: string;
  summary: string;
  // Legacy aliases — kept so old consumers keep compiling while they migrate.
  /** @deprecated use totalAffectedNodes */
  totalAffected?: number;
  /** @deprecated use affectedByType */
  affectedSkills?: { id: string; name: string; relationType: string; distance: number }[];
  /** @deprecated not returned by backend */
  directlyAffected?: number;
  /** @deprecated not returned by backend */
  indirectlyAffected?: number;
}

export interface SkillSubstituteEntry extends GraphNode {
  category?: string;
}

export interface SkillSubstitute {
  skillId: string;
  skillName: string;
  similarity: number;
  sharedTools: string[];
  sharedConcepts: string[];
}

export interface SkillSubstitutesResult {
  substitutes: SkillSubstituteEntry[];
  sharedParents: { id: string; name: string }[];
  total: number;
  summary: string;
}

export interface SkillGraphAnalysis {
  totalNodes: number;
  totalEdges: number;
  nodesByType: Record<string, number>;
  edgesByType: Record<string, number>;
  categories: Record<string, number>;
  summary: string;
  // Legacy aliases — kept so old consumers keep compiling while they migrate.
  /** @deprecated not returned by backend */
  avgConnectivity?: number;
  /** @deprecated not returned by backend */
  clusters?: { id: string; name: string; size: number; skills: string[] }[];
  /** @deprecated not returned by backend */
  centralSkills?: { id: string; name: string; centrality: number }[];
  /** @deprecated not returned by backend */
  orphanSkills?: { id: string; name: string }[];
}

export interface SecurityAssessmentResult {
  findings: Array<{ nodeId: string; name: string; type: string; layer: string; severity: string; category: string }>;
  riskLevel: string;
  highSeverityCount: number;
  mediumSeverityCount: number;
  totalFindings: number;
  totalScanned: number;
  summary: string;
}

export interface EntryPointResult {
  entryPoints: Array<{ nodeId: string; name: string; nodeType: string }>;
  totalEntryPoints: number;
  countByType: Record<string, number>;
  summary: string;
}

export interface PatternDetectionResult {
  frameworks: Array<Record<string, unknown>>;
  totalFrameworks: number;
  categories: string[];
  summary: string;
}

// ==================== Version Timeline Types ====================
// A versioned knowledge base (one product = one projectId) tracks its release history as
// :Version nodes, each release's API surface as :Api snapshot nodes (id carries the version
// suffix), wired via (:Api)-[:DEFINED_IN]->(:Version) and (:Api@vN)-[:EVOLVED_FROM]->(:Api@vN-1).
// These mirror the real REST payloads (listVersions / listVersionApis / getApiTimeline).

export interface VersionNode extends GraphNode {
  type: 'Version';
  /** Sortable numeric version string, e.g. "14". */
  version: string;
  product?: string;
  releasedAt?: string;
  description?: string;
}

export interface VersionApi extends GraphNode {
  type: 'Api';
  /** Cross-version stable identifier — the same logical API across snapshots shares one key. */
  stableKey: string;
  signature?: string;
  /** JSON-stringified parameter list, e.g. [{"name":"code","type":"int","required":true}]. */
  params?: string;
  apiSince?: string;
  deprecatedIn?: string;
  version?: string;
}

export interface VersionsResult {
  versions: VersionNode[];
  total: number;
  summary: string;
}

export interface VersionApisResult {
  /** The owning version, or null when versionId is unknown. */
  version: Pick<VersionNode, 'id' | 'name' | 'version' | 'releasedAt' | 'description'> | null;
  apis: VersionApi[];
  total: number;
  summary: string;
}

export interface ApiTimelineEdge {
  from: string;
  to: string;
  description?: string;
  weight?: number;
  strength?: string;
}

export interface ApiTimelineNode {
  id: string;
  name: string;
  stableKey?: string;
  signature?: string;
  params?: string;
  apiSince?: string;
  deprecatedIn?: string;
  versionId?: string;
  version: string;
  releasedAt?: string;
}

export interface ApiTimeline {
  stableKey: string;
  nodes: ApiTimelineNode[];
  edges: ApiTimelineEdge[];
  totalVersions: number;
  summary: string;
}

/** Parsed parameter descriptor from an ApiNode's JSON-stringified `params`. */
export interface ApiParam {
  name: string;
  type: string;
  required?: boolean;
}
