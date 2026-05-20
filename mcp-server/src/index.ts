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
}, async (params) => {
  const formData = new FormData();
  const fileBuffer = fs.readFileSync(params.filePath);
  const fileName = params.filePath.split("/").pop() || "skills.json";
  formData.append("file", new Blob([fileBuffer]), fileName);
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

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
}

main().catch(console.error);
