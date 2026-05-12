import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";

const API_BASE = process.env.CODE_GRAPH_API_URL || "http://localhost:8080/api/v1/graph";

async function callAPI(path: string, params?: Record<string, unknown>): Promise<unknown> {
  const url = new URL(path, API_BASE);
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

async function postAPI(path: string, body: unknown): Promise<unknown> {
  const url = new URL(path, API_BASE);
  const res = await fetch(url.toString(), {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "application/json" },
    body: JSON.stringify(body),
  });
  if (!res.ok) throw new Error(`API error: ${res.status} ${res.statusText}`);
  const json = (await res.json()) as { success: boolean; data: unknown };
  return json.data;
}

function textResult(data: unknown) {
  return { content: [{ type: "text" as const, text: JSON.stringify(data, null, 2) }] };
}

const server = new McpServer({ name: "code-graph", version: "1.0.0" });

server.tool("search_nodes", "Search for code nodes by name, ID, or display name", {
  query: z.string().describe("Search query string"),
  limit: z.number().optional().default(20).describe("Maximum results to return"),
  projectId: z.string().optional().describe("Project ID to scope the search"),
}, async (params) => {
  return textResult(await callAPI("/search", { q: params.query, limit: params.limit, projectId: params.projectId }));
});

server.tool("trace_callchain", "Trace forward call chain from a method node", {
  id: z.string().describe("Starting node ID"),
  depth: z.number().optional().default(5).describe("Maximum traversal depth"),
  edgeTypes: z.array(z.string()).optional().describe("Filter by edge types (e.g. INVOKE_VIRTUAL, INVOKE_STATIC)"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/callchain", { id: params.id, depth: params.depth, edgeTypes: params.edgeTypes, projectId: params.projectId }));
});

server.tool("find_callers", "Find all callers (reverse trace) of a node - who calls this method?", {
  id: z.string().describe("Target node ID"),
  depth: z.number().optional().default(3).describe("Maximum reverse traversal depth"),
  edgeTypes: z.array(z.string()).optional().describe("Filter by edge types"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/callers", { id: params.id, depth: params.depth, edgeTypes: params.edgeTypes, projectId: params.projectId }));
});

server.tool("get_scope", "Get complete scope/profile of a node: outgoing calls, incoming calls, contained members", {
  id: z.string().describe("Node ID to profile"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/scope", { id: params.id, projectId: params.projectId }));
});

server.tool("find_path", "Find shortest path between two nodes in the code graph", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/path", { sourceId: params.sourceId, targetId: params.targetId, projectId: params.projectId }));
});

server.tool("search_strings", "Search for string constants in the code", {
  query: z.string().optional().describe("String search query"),
  projectId: z.string().optional().describe("Project ID"),
  limit: z.number().optional().default(50).describe("Maximum results"),
}, async (params) => {
  return textResult(await callAPI("/strings", { query: params.query, projectId: params.projectId, limit: params.limit }));
});

server.tool("detect_patterns", "Detect code patterns: crypto, network, file_io, reflection, native_method", {
  pattern: z.enum(["crypto", "network", "file_io", "reflection", "native_method"]).describe("Pattern type to detect"),
  projectId: z.string().optional().describe("Project ID"),
  limit: z.number().optional().default(100).describe("Maximum results"),
}, async (params) => {
  return textResult(await callAPI(`/patterns/${params.pattern}`, { projectId: params.projectId, limit: params.limit }));
});

server.tool("analyze_reachability", "Analyze if and how source node can reach target node - finds all paths", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  maxDepth: z.number().optional().default(6).describe("Maximum path depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/reachability", { sourceId: params.sourceId, targetId: params.targetId, maxDepth: params.maxDepth, projectId: params.projectId }));
});

server.tool("analyze_permissions", "Analyze Android permissions required by a call chain", {
  ids: z.array(z.string()).describe("List of node IDs in the call chain"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/chain/permissions", { ids: params.ids, projectId: params.projectId }));
});

server.tool("analyze_semantics", "Label call chain with semantic roles and assess risk level", {
  id: z.string().describe("Starting node ID"),
  depth: z.number().optional().default(5).describe("Traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/nodes/semantics", { id: params.id, depth: params.depth, projectId: params.projectId }));
});

server.tool("batch_query", "Execute multiple queries in a single request to reduce roundtrips", {
  queries: z.array(z.object({
    type: z.string().describe("Query type: stats, callchain, callers, scope, reachability, permissions, semantics, search"),
    params: z.record(z.unknown()).describe("Query parameters matching the API endpoint"),
  })).describe("Array of queries to execute"),
}, async (params) => {
  return textResult(await postAPI("/batch", { queries: params.queries }));
});

server.tool("analyze_entrypoints", "Identify Android app entry points: activities, services, receivers, providers with their reachable call chains", {
  projectId: z.string().optional().describe("Project ID to analyze"),
}, async (params) => {
  return textResult(await callAPI("/entrypoints", { projectId: params.projectId }));
});

server.tool("assess_security", "Run security risk assessment: detect hardcoded keys, insecure networking, WebView vulnerabilities, dynamic loading, anti-debugging", {
  projectId: z.string().optional().describe("Project ID to assess"),
}, async (params) => {
  return textResult(await callAPI("/security/assessment", { projectId: params.projectId }));
});

server.tool("detect_frameworks", "Detect Android frameworks and libraries used: OkHttp, Retrofit, Gson, Dagger, Room, and anti-analysis techniques", {
  projectId: z.string().optional().describe("Project ID to analyze"),
}, async (params) => {
  return textResult(await callAPI("/patterns/detect", { projectId: params.projectId }));
});

server.tool("trace_dataflow", "Trace how a field or variable flows through method calls in the code", {
  sourceId: z.string().describe("Source node ID to start tracing from"),
  fieldName: z.string().describe("Field or variable name to trace"),
  maxDepth: z.number().optional().default(5).describe("Maximum traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/dataflow", { sourceId: params.sourceId, fieldName: params.fieldName, maxDepth: params.maxDepth, projectId: params.projectId }));
});

server.tool("compare_projects", "Compare two APK versions to identify added, removed, and common code nodes", {
  projectA: z.string().describe("First project ID (older version)"),
  projectB: z.string().describe("Second project ID (newer version)"),
}, async (params) => {
  return textResult(await callAPI("/diff", { projectA: params.projectA, projectB: params.projectB }));
});

server.tool("analyze_taint", "Trace taint flow from a source node (user input, Intent extras, network response) to dangerous sinks (command execution, file write, network send, crypto, SQL). Identifies security vulnerabilities in Android apps.", {
  sourceId: z.string().describe("Source node ID to start taint analysis from"),
  sinkTypes: z.array(z.string()).optional().describe("Filter by sink types: exec, file, network, crypto, sql, log"),
  maxDepth: z.number().optional().default(10).describe("Maximum propagation depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/taint", {
    sourceId: params.sourceId,
    sinkTypes: params.sinkTypes,
    maxDepth: params.maxDepth,
    projectId: params.projectId,
  }));
});

server.tool("analyze_hierarchy", "Analyze class inheritance hierarchy, method override chains, and resolve virtual dispatch targets. Essential for understanding Android's polymorphic code.", {
  id: z.string().describe("Class or method node ID"),
  analysisType: z.string().optional().default("hierarchy").describe("Type: hierarchy, overrides, or dispatch"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  const pathMap: Record<string, string> = {
    hierarchy: "/graph/hierarchy",
    overrides: "/graph/overrides",
    dispatch: "/graph/dispatch",
  };
  const path = pathMap[params.analysisType] || "/graph/hierarchy";
  return textResult(await callAPI(path, {
    id: params.id,
    projectId: params.projectId,
  }));
});

server.tool("analyze_icc", "Analyze Android inter-component communication: Intent flows between Activities/Services/Receivers, exported components, and data flow across component boundaries.", {
  projectId: z.string().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/icc", { projectId: params.projectId }));
});

server.tool("analyze_feature_chain", "Analyze end-to-end feature chains using templates: authentication, network_request, crypto, data_persistence, dynamic_loading. Identifies complete code paths for common Android operations.", {
  template: z.string().describe("Template name: authentication, network_request, crypto, data_persistence, dynamic_loading"),
  projectId: z.string().describe("Project ID"),
  maxDepth: z.number().optional().default(15).describe("Maximum chain depth"),
}, async (params) => {
  return textResult(await callAPI("/graph/chains/" + params.template, { projectId: params.projectId, maxDepth: params.maxDepth }));
});

server.tool("analyze_obfuscation", "Detect obfuscation techniques (ProGuard/DexGuard), infer purpose of obfuscated methods and classes based on their usage context, suggest human-readable names.", {
  projectId: z.string().describe("Project ID"),
  nodeId: z.string().optional().describe("Specific node ID to analyze (omit for full project scan)"),
}, async (params) => {
  if (params.nodeId) {
    return textResult(await callAPI("/graph/deobfuscation/infer", { id: params.nodeId, projectId: params.projectId }));
  }
  return textResult(await callAPI("/graph/deobfuscation", { projectId: params.projectId }));
});

server.tool("analyze_dead_code", "Detect unreachable code, reflection targets, dynamically loaded classes, and suspicious hidden functionality (potential backdoors) in Android apps.", {
  projectId: z.string().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/deadcode", { projectId: params.projectId }));
});

// Round 19: Deep chain analysis tools
server.tool("analyze_crypto_chains", "Analyze complete cryptographic operation chains: key sources, algorithms, weak configurations (DES/MD5/ECB mode), encryption/decryption flows", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/crypto/chain", { projectId: params.projectId }));
});

server.tool("analyze_network_endpoints", "Discover all network endpoints (URLs, domains) in an APK. Detect insecure HTTP, sensitive APIs, map to network frameworks (OkHttp/Retrofit).", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/network/endpoints", { projectId: params.projectId }));
});

server.tool("analyze_semantic_diff", "Semantic diff between two APK versions: permission changes, network endpoint changes, security pattern changes, crypto algorithm changes.", {
  projectA: z.string().describe("First project ID (older version)"),
  projectB: z.string().describe("Second project ID (newer version)"),
}, async (params) => {
  return textResult(await callAPI("/graph/semantic-diff", { projectA: params.projectA, projectB: params.projectB }));
});

server.tool("generate_analysis_report", "Generate a comprehensive APK analysis report in one call. Combines all analysis engines: security, entry points, frameworks, crypto chains, network endpoints, ICC, obfuscation, dead code.", {
  projectId: z.string().describe("Project ID to analyze"),
}, async (params) => {
  return textResult(await callAPI("/graph/report", { projectId: params.projectId }));
});

// Round 20: RE defense & attack surface
server.tool("analyze_anti_re", "Detect anti-reverse engineering techniques in Android APK: anti-debugging, anti-hooking (Frida/Xposed), root detection, emulator detection, certificate pinning, integrity checks. Provides bypass suggestions for each technique.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/anti-re", { projectId: params.projectId }));
});

server.tool("analyze_attack_surface", "Analyze exported Android component attack surface: Activities, Services, ContentProviders, BroadcastReceivers. Identify unauthorized access risks, SQL injection, intent injection, data leakage vectors.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/attack-surface", { projectId: params.projectId }));
});

server.tool("analyze_string_intelligence", "Auto-classify APK string constants by type: URLs, IPs, file paths, Base64 encoded data, credentials, config keys, class names. Risk-score each string for reverse engineering value.", {
  projectId: z.string().optional().describe("Project ID"),
  limit: z.number().optional().describe("Max strings to analyze (1-500, default 100)"),
}, async (params) => {
  return textResult(await callAPI("/graph/strings/intelligence", { projectId: params.projectId, limit: params.limit }));
});

// Round 21: Malware config library
server.tool("scan_malware", "Scan APK against known Android malware family signatures (DroidKungFu, Pegasus, xHelper, Joker, Cerberus, etc.) and detect behavioral indicators (SMS fraud, data exfil, root exploit, overlay attack). Returns risk score.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/malware/scan", { projectId: params.projectId }));
});

server.tool("audit_config_security", "Audit AndroidManifest security configuration: debuggable flag, allowBackup, cleartext traffic, network security config, exported components, dangerous permissions, WebView settings. Provides recommendations.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/config/security", { projectId: params.projectId }));
});

server.tool("scan_library_vulnerabilities", "Identify third-party Android libraries (OkHttp, Retrofit, Gson, Jackson, WebView, etc.) and match against known CVEs. Provides upgrade recommendations.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/libraries/vulnerabilities", { projectId: params.projectId }));
});

// Round 22: Secret similarity impact instruction
server.tool("extract_secrets", "Deep extraction of hardcoded secrets and credentials: AWS keys, Firebase URLs, Google API keys, JWT secrets, SSH keys, GitHub/Slack/Stripe tokens. Detects Base64/Hex encoding and char array obfuscation patterns.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/secrets/extract", { projectId: params.projectId }));
});

server.tool("detect_code_similarity", "Detect similar/duplicate code blocks by comparing method call target signatures. Identifies code clones, malware kit shared code, library code reuse. Uses Jaccard similarity.", {
  projectId: z.string().optional().describe("Project ID"),
  threshold: z.number().optional().describe("Similarity threshold (0.0-1.0, default 0.5)"),
}, async (params) => {
  return textResult(await callAPI("/graph/similarity/detect", { projectId: params.projectId, threshold: params.threshold }));
});

server.tool("analyze_impact", "Analyze the blast radius of modifying or hooking a specific code node. Shows direct callers, transitive callers, affected Android entry points, and risk assessment. Critical for evaluating hook/patch safety.", {
  nodeId: z.string().describe("Node ID to analyze"),
  projectId: z.string().optional().describe("Project ID"),
  maxDepth: z.number().optional().default(5).describe("Maximum traversal depth (1-15)"),
}, async (params) => {
  return textResult(await callAPI("/graph/impact/" + params.nodeId, { projectId: params.projectId, maxDepth: params.maxDepth }));
});

server.tool("analyze_instruction_patterns", "Detect Smali instruction-level behavioral patterns: JNI registration, dynamic DEX loading, reflection invocation, crypto constants, anti-debugging, command execution, WebView JS injection, SMS operations.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/instructions/patterns", { projectId: params.projectId }));
});

// ==================== Round 23: Background Permission Datastructure Report ====================

server.tool("analyze_background_tasks", "Detect Android background tasks and scheduled work: AlarmManager (exact/inexact), WorkManager, JobScheduler, boot receivers, periodic tasks, foreground services, sync adapters, Firebase push handlers, content observers.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/background/tasks", { projectId: params.projectId }));
});

server.tool("analyze_permission_flow", "Map Android permission check points to protected API calls. Identify code that uses protected APIs (SMS, Camera, Location, Contacts, Storage, Phone) without proper permission checks. Find security gaps.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/permissions/flow", { projectId: params.projectId }));
});

server.tool("analyze_data_structures", "Detect Android data storage patterns: SharedPreferences keys and operations, SQLite queries and tables, Bundle/Intent extra keys, File I/O, Room/ORM entities and DAOs. Track what data is stored and accessed.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/data/structures", { projectId: params.projectId }));
});

// ==================== Round 24: Resource JNI Manifest ControlFlow ====================

server.tool("analyze_resource_refs", "Trace Android resource references to code: R.string, R.layout, R.id, R.drawable references. Find suspicious resources indicating hidden features, debug menus, backdoors, hardcoded URLs, or secret API endpoints.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/resource/refs", { projectId: params.projectId }));
});

server.tool("analyze_jni_interaction", "Analyze Java-Native (JNI) interaction chains: native method declarations, JNI bridges, dynamic registration via JNI_OnLoad/RegisterNatives, Java callbacks from native code. Critical for analyzing advanced malware.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/jni/interaction", { projectId: params.projectId }));
});

server.tool("analyze_manifest_deep", "Deep analysis of AndroidManifest.xml: component relationships (Activity/Service/Receiver/Provider), permission declaration vs actual usage gaps, task affinity issues, exported component security risks.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/manifest/deep", { projectId: params.projectId }));
});

server.tool("analyze_controlflow_features", "Detect Android control flow security features: license validation, root detection, integrity checks, emulator detection, SSL pinning, conditional gates (auth/premium/feature flags), try-catch wrapped sensitive operations.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/controlflow/features", { projectId: params.projectId }));
});

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
}

main().catch(console.error);
