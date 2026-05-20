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

export interface NodeTypeStat {
  type: string;
  count: number;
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
  results: Record<string, unknown>;
  summary: string;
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
  sourceName: string;
  createdAt: string;
  nodeCount: number;
  edgeCount: number;
  nodesByType?: NodeTypeStat[];
  layers?: string[];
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
  strength?: number;
}

// ==================== Skill API Result Types ====================

export interface SkillDependency {
  skillId: string;
  skillName: string;
  dependencyType: SkillRelationType;
  depth: number;
  path: string[];
}

export interface SkillDependenciesResult {
  rootSkill: string;
  dependencies: SkillDependency[];
  totalDependencies: number;
  maxDepth: number;
  summary: string;
}

export interface SkillConflict {
  skillA: string;
  skillB: string;
  conflictType: string;
  description: string;
  severity: 'low' | 'medium' | 'high';
}

export interface SkillConflictsResult {
  conflicts: SkillConflict[];
  totalConflicts: number;
  highSeverityCount: number;
  summary: string;
}

export interface SkillComplement {
  skillId: string;
  skillName: string;
  complementType: string;
  synergyScore: number;
  description: string;
}

export interface SkillComplementsResult {
  sourceSkill: string;
  complements: SkillComplement[];
  totalComplements: number;
  summary: string;
}

export interface CategoryBreakdown {
  category: string;
  skillCount: number;
  percentage: number;
  avgDifficulty: string;
  tools: string[];
}

export interface SkillCoverageResult {
  totalSkills: number;
  coveredCategories: number;
  totalCategories: number;
  coveragePercentage: number;
  categories: CategoryBreakdown[];
  gaps: string[];
  summary: string;
}

export interface SkillImpactResult {
  skillId: string;
  skillName: string;
  directlyAffected: number;
  indirectlyAffected: number;
  totalAffected: number;
  affectedSkills: { id: string; name: string; relationType: string; distance: number }[];
  summary: string;
}

export interface SkillSubstitute {
  skillId: string;
  skillName: string;
  similarity: number;
  sharedTools: string[];
  sharedConcepts: string[];
}

export interface SkillSubstitutesResult {
  sourceSkill: string;
  substitutes: SkillSubstitute[];
  totalSubstitutes: number;
  summary: string;
}

export interface SkillGraphAnalysis {
  totalNodes: number;
  totalEdges: number;
  avgConnectivity: number;
  clusters: { id: string; name: string; size: number; skills: string[] }[];
  centralSkills: { id: string; name: string; centrality: number }[];
  orphanSkills: { id: string; name: string }[];
  summary: string;
}

export interface ImportSkillsResult {
  totalImported: number;
  skillsCreated: number;
  categoriesCreated: number;
  toolsCreated: number;
  edgesCreated: number;
  projectId: string;
  summary: string;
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
