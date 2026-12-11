import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";
import * as fs from "fs";

const BACKEND_URL = process.env.BACKEND_URL || "http://localhost:43230";

async function callAPI(path: string, params?: Record<string, unknown>): Promise<unknown> {
  const url = new URL(path, BACKEND_URL);
  if (params) {
    for (const [k, v] of Object.entries(params)) {
      if (v !== undefined && v !== null && v !== "") {
        if (Array.isArray(v)) {
          url.searchParams.set(k, v.join(","));
        } else {
          url.searchParams.set(k, String(v));
        }
      }
    }
  }
  const res = await fetch(url.toString(), {
    headers: { Accept: "application/json" },
  });
  if (!res.ok) throw new Error(`API error: ${res.status} ${res.statusText}`);
  const json = (await res.json()) as { success: boolean; data: unknown };
  return json.data;
}

async function postAPI(path: string, body: unknown, isFormData = false): Promise<unknown> {
  const url = new URL(path, BACKEND_URL);
  const options: RequestInit = {
    method: "POST",
  };
  if (isFormData) {
    options.body = body as FormData;
  } else {
    options.headers = { "Content-Type": "application/json", Accept: "application/json" };
    options.body = JSON.stringify(body);
  }
  const res = await fetch(url.toString(), options);
  if (!res.ok) throw new Error(`API error: ${res.status} ${res.statusText}`);
  const json = (await res.json()) as { success: boolean; data: unknown };
  return json.data;
}

// JSON write helper for POST/PUT/DELETE endpoints. `params` (for DELETE) become query
// string; `body` (for POST/PUT) is JSON-encoded. Mirrors callAPI's { success, data } unwrap.
async function writeAPI(
  path: string,
  method: "POST" | "PUT" | "DELETE",
  opts?: { body?: unknown; params?: Record<string, unknown> },
): Promise<unknown> {
  const url = new URL(path, BACKEND_URL);
  if (opts?.params) {
    for (const [k, v] of Object.entries(opts.params)) {
      if (v !== undefined && v !== null && v !== "") {
        url.searchParams.set(k, String(v));
      }
    }
  }
  const options: RequestInit = { method, headers: { Accept: "application/json" } };
  if (opts?.body !== undefined) {
    (options.headers as Record<string, string>)["Content-Type"] = "application/json";
    options.body = JSON.stringify(opts.body);
  }
  const res = await fetch(url.toString(), options);
  if (!res.ok) throw new Error(`API error: ${res.status} ${res.statusText}`);
  const json = (await res.json()) as { success: boolean; message?: string; data: unknown };
  if (!json.success) throw new Error(json.message || "API returned success=false");
  return json.data;
}

function textResult(data: unknown) {
  return { content: [{ type: "text" as const, text: JSON.stringify(data, null, 2) }] };
}

const server = new McpServer({ name: "skills-graph", version: "1.0.0" });

// ==================== Graph Tools ====================

server.tool("get_graph_stats", "Get statistics about the skill knowledge graph: total nodes, edges, skill counts by category, etc.", {
  projectId: z.string().optional().describe("Project ID to scope the stats"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/stats", { projectId: params.projectId }));
});

server.tool("search_nodes", "Search for nodes in the skill knowledge graph by name, ID, or display name", {
  query: z.string().describe("Search query string"),
  limit: z.number().optional().default(20).describe("Maximum results to return"),
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/search", { query: params.query, limit: params.limit, projectId: params.projectId }));
});

server.tool("get_node_detail", "Get detailed information about a specific node in the knowledge graph", {
  id: z.string().describe("Node ID to retrieve details for"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/nodes/detail", { id: params.id }));
});

server.tool("get_node_neighbors", "Get neighbors of a node in the knowledge graph within a given traversal depth", {
  nodeId: z.string().describe("Node ID to get neighbors for"),
  depth: z.number().optional().default(1).describe("Traversal depth (default 1)"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/nodes/neighbors", { nodeId: params.nodeId, depth: params.depth }));
});

server.tool("find_shortest_path", "Find the shortest path between two nodes in the skill knowledge graph", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/nodes/path", { sourceId: params.sourceId, targetId: params.targetId, projectId: params.projectId }));
});

server.tool("find_call_chain", "Trace a forward call chain from a starting node in the knowledge graph", {
  startNodeId: z.string().describe("Starting node ID for the call chain"),
  maxDepth: z.number().optional().default(5).describe("Maximum traversal depth"),
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/nodes/callchain", { startNodeId: params.startNodeId, maxDepth: params.maxDepth, projectId: params.projectId }));
});

server.tool("export_graph", "Export the skill knowledge graph in a specified format", {
  format: z.enum(["json", "dot", "svg"]).describe("Export format: json, dot, or svg"),
  projectId: z.string().optional().describe("Project ID to scope the export"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/export", { format: params.format, projectId: params.projectId }));
});

// ==================== Skill Tools ====================

server.tool("import_skills", "Import skills into the knowledge graph from a file (supports JSON skill definitions)", {
  filePath: z.string().describe("Absolute path to the skill file to import"),
  projectId: z.string().optional().describe("Project ID to import into (defaults to the backend's default project)"),
}, async (params) => {
  const formData = new FormData();
  const fileBuffer = fs.readFileSync(params.filePath);
  const fileName = params.filePath.split("/").pop() || "skills.json";
  formData.append("file", new Blob([fileBuffer]), fileName);
  if (params.projectId) formData.append("projectId", params.projectId);
  return textResult(await postAPI("/api/v1/skills/import", formData, true));
});

server.tool("find_skill_dependencies", "Find dependencies of a skill: other skills it requires or depends on", {
  skillId: z.string().describe("Skill ID to analyze dependencies for"),
  maxDepth: z.number().optional().default(3).describe("Maximum dependency traversal depth"),
}, async (params) => {
  return textResult(await callAPI(`/api/v1/skills/${params.skillId}/dependencies`, { maxDepth: params.maxDepth }));
});

server.tool("find_skill_conflicts", "Find skills that conflict with the given skill: incompatible skills, overlapping roles, or version clashes", {
  skillId: z.string().describe("Skill ID to check for conflicts"),
}, async (params) => {
  return textResult(await callAPI(`/api/v1/skills/${params.skillId}/conflicts`));
});

server.tool("find_skill_complements", "Find skills that complement the given skill: skills that work well together, fill gaps, or enhance capabilities", {
  skillId: z.string().describe("Skill ID to find complements for"),
}, async (params) => {
  return textResult(await callAPI(`/api/v1/skills/${params.skillId}/complements`));
});

server.tool("analyze_skill_coverage", "Analyze skill coverage for a project: identify gaps, redundancies, and coverage metrics", {
  projectId: z.string().optional().describe("Project ID to analyze coverage for"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/skills/coverage", { projectId: params.projectId }));
});

server.tool("find_skills_by_category", "Find all skills belonging to a specific category", {
  category: z.string().describe("Category name to filter skills by"),
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI(`/api/v1/skills/category/${params.category}`, { projectId: params.projectId }));
});

server.tool("find_skill_impact", "Analyze the impact of modifying or removing a skill: affected dependent skills, downstream effects, and risk assessment", {
  skillId: z.string().describe("Skill ID to analyze impact for"),
  maxDepth: z.number().optional().default(3).describe("Maximum traversal depth for impact analysis"),
}, async (params) => {
  return textResult(await callAPI(`/api/v1/skills/${params.skillId}/impact`, { maxDepth: params.maxDepth }));
});

server.tool("find_skill_substitutes", "Find substitute skills that can replace the given skill: alternative skills with similar capabilities", {
  skillId: z.string().describe("Skill ID to find substitutes for"),
}, async (params) => {
  return textResult(await callAPI(`/api/v1/skills/${params.skillId}/substitutes`));
});

server.tool("analyze_skill_graph", "Perform comprehensive analysis of the skill knowledge graph: clusters, central skills, orphan skills, and overall structure", {
  projectId: z.string().optional().describe("Project ID to scope the analysis"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/skills/analysis", { projectId: params.projectId }));
});

// ==================== Analysis Tools ====================

server.tool("security_assessment", "Scan the skill knowledge graph for security-relevant nodes and assess risk level", {
  projectId: z.string().optional().describe("Project ID to scope the assessment"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/security", { projectId: params.projectId }));
});

server.tool("entry_points", "Identify potential entry points in the skill knowledge graph: externally accessible nodes, public interfaces, and initial access paths", {
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/entrypoints", { projectId: params.projectId }));
});

server.tool("framework_detection", "Identify framework patterns and node type distribution in the skill knowledge graph", {
  projectId: z.string().optional().describe("Project ID to scope the detection"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/frameworks", { projectId: params.projectId }));
});

server.tool("malware_scan", "Scan the skill knowledge graph for suspicious nodes that may indicate malware patterns", {
  projectId: z.string().optional().describe("Project ID to scope the scan"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/malware", { projectId: params.projectId }));
});

server.tool("secrets_extraction", "Find nodes in the skill knowledge graph that may contain secrets, credentials, or sensitive data", {
  projectId: z.string().optional().describe("Project ID to scope the extraction"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/secrets", { projectId: params.projectId }));
});

server.tool("anti_re_analysis", "Detect anti-reverse-engineering defenses in the skill knowledge graph: obfuscation, anti-debug, anti-emulator patterns", {
  projectId: z.string().optional().describe("Project ID to scope the analysis"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/anti-re", { projectId: params.projectId }));
});

server.tool("background_tasks", "Analyze background operations in the skill knowledge graph: async tasks, threaded operations, scheduled processes", {
  projectId: z.string().optional().describe("Project ID to scope the analysis"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/background", { projectId: params.projectId }));
});

server.tool("jni_interaction", "Identify JNI/native method interactions in the skill knowledge graph: native method calls, dynamic registration, and cross-boundary flows", {
  projectId: z.string().optional().describe("Project ID to scope the analysis"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/jni-interaction", { projectId: params.projectId }));
});

server.tool("class_hierarchy", "Traverse EXTENDS and IMPLEMENTS edges for a node to show its class hierarchy: parent classes, interfaces, and subclasses", {
  nodeId: z.string().describe("Node ID to traverse hierarchy for"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/hierarchy", { nodeId: params.nodeId }));
});

server.tool("string_intelligence", "Classify and assess risk of string constants in the skill knowledge graph: URLs, paths, keys, and suspicious patterns", {
  projectId: z.string().optional().describe("Project ID to scope the analysis"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/strings-intel", { projectId: params.projectId }));
});

// ==================== Version Timeline Tools ====================
// A versioned knowledge base (one product = one projectId) tracks its release history as
// :Version nodes, each release's API surface as :Api snapshot nodes, wired via DEFINED_IN
// (Api→Version) and EVOLVED_FROM (Api@vN→Api@vN-1). These three read tools back the timeline.

server.tool("list_versions", "List every release version tracked in a knowledge base, oldest first", {
  projectId: z.string().optional().describe("Knowledge base (project) to list versions from"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/versions", { projectId: params.projectId }));
});

server.tool("list_version_apis", "List the API surface defined in a single release version", {
  versionId: z.string().describe("Version node id, e.g. 'Version:android:v14'"),
  projectId: z.string().optional().describe("Knowledge base (project) the version lives in"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/version-apis", {
    versionId: params.versionId,
    projectId: params.projectId,
  }));
});

server.tool("get_api_timeline", "Build the cross-version evolution timeline of one logical API (by stableKey): every version snapshot plus the EVOLVED_FROM change edges", {
  stableKey: z.string().describe("Cross-version stable identifier, e.g. 'android.app.Activity.startActivityForResult'"),
  projectId: z.string().optional().describe("Knowledge base (project) the API lives in"),
}, async (params) => {
  return textResult(await callAPI("/api/v1/graph/api-timeline", {
    stableKey: params.stableKey,
    projectId: params.projectId,
  }));
});

// ==================== Knowledge-base Write Tools ====================
// These let an agent UPDATE the knowledge graph (not just query it): create/edit/delete
// nodes and relations. They upsert on the composite (projectId, id) identity, so re-running
// a create is idempotent. Prefer these for incremental edits; use import_skills for bulk loads.

server.tool("create_node", "Create a new node (skill/concept/tool/category/parameter) in the knowledge graph. Idempotent upsert on (projectId, id): re-running updates the existing node.", {
  id: z.string().describe("Unique node id (namespaced, e.g. 'Skill:skill:frida-basics')"),
  type: z.enum(["Skill", "Category", "Tool", "Concept", "Parameter", "Version", "Api"]).describe("Node type"),
  name: z.string().describe("Human-readable name"),
  description: z.string().optional().describe("Node description"),
  category: z.string().optional().describe("Category id this node belongs to (for Skills)"),
  domain: z.string().optional().describe("Domain (for Concepts)"),
  toolType: z.string().optional().describe("Tool type: mcp/claude-skill/custom (for Tools)"),
  projectId: z.string().optional().describe("Knowledge base to scope the node to"),
}, async (params) => {
  const { id, type, name, description, category, domain, toolType, projectId } = params;
  return textResult(await writeAPI("/api/v1/graph/nodes", "POST", {
    body: { id, type, name, description, category, domain, toolType, projectId },
  }));
});

server.tool("update_node", "Update properties of an existing node (upsert on (projectId, id)). Only the fields you pass are changed; omitted fields are preserved.", {
  id: z.string().describe("Id of the node to update"),
  type: z.enum(["Skill", "Category", "Tool", "Concept", "Parameter", "Version", "Api"]).optional().describe("Node type (keeps existing if omitted)"),
  name: z.string().optional().describe("New name"),
  description: z.string().optional().describe("New description"),
  category: z.string().optional().describe("New category id"),
  domain: z.string().optional().describe("New domain"),
  projectId: z.string().optional().describe("Knowledge base the node lives in"),
}, async (params) => {
  const body: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined) body[k] = v;
  }
  return textResult(await writeAPI("/api/v1/graph/nodes", "POST", { body }));
});

server.tool("delete_node", "Delete a node and all its relationships from the knowledge graph. Returns 404 if the node does not exist.", {
  id: z.string().describe("Id of the node to delete"),
  projectId: z.string().optional().describe("Knowledge base the node lives in"),
}, async (params) => {
  return textResult(await writeAPI(`/api/v1/graph/nodes/${encodeURIComponent(params.id)}`, "DELETE", {
    params: { projectId: params.projectId },
  }));
});

server.tool("create_relation", "Create or update a typed relation (edge) between two EXISTING nodes. Both endpoints must already exist (404 otherwise). Edge types: DEPENDS_ON, EXTENDS, COMPLEMENTS, CONFLICTS_WITH, USES_TOOL, BELONGS_TO, IMPLEMENTS, REQUIRES_PARAM, plus version-timeline EVOLVED_FROM (Api@vN→Api@vN-1) and DEFINED_IN (Api→Version).", {
  sourceId: z.string().describe("Source node id"),
  targetId: z.string().describe("Target node id"),
  type: z.enum(["DEPENDS_ON", "EXTENDS", "COMPLEMENTS", "CONFLICTS_WITH", "USES_TOOL", "BELONGS_TO", "IMPLEMENTS", "REQUIRES_PARAM", "EVOLVED_FROM", "DEFINED_IN"]).describe("Relation type"),
  strength: z.string().optional().describe("Relation strength: 'weak'/'medium'/'strong' or a number 0..1 (normalized to a numeric weight)"),
  description: z.string().optional().describe("Optional relation description"),
  projectId: z.string().optional().describe("Knowledge base both nodes live in"),
}, async (params) => {
  const { sourceId, targetId, type, strength, description, projectId } = params;
  return textResult(await writeAPI("/api/v1/graph/edges", "POST", {
    body: { sourceId, targetId, type, strength, description, projectId },
  }));
});

server.tool("delete_relation", "Delete a typed relation between two nodes. Symmetric types (COMPLEMENTS/CONFLICTS_WITH) are matched regardless of stored direction. Returns 404 if no matching edge exists.", {
  sourceId: z.string().describe("Source node id"),
  targetId: z.string().describe("Target node id"),
  type: z.string().describe("Relation type to delete"),
  projectId: z.string().optional().describe("Knowledge base both nodes live in"),
}, async (params) => {
  return textResult(await writeAPI("/api/v1/graph/edges", "DELETE", {
    params: {
      sourceId: params.sourceId,
      targetId: params.targetId,
      type: params.type,
      projectId: params.projectId,
    },
  }));
});

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
}

main().catch(console.error);
