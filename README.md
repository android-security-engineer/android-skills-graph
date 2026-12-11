# Android RE Skills Knowledge Graph

An Android reverse-engineering knowledge base, modeled as a **knowledge graph** — for humans and AI agents.

Android RE know-how (静态/动态分析、脱壳、Native/JNI、反混淆、加固对抗、密码学、协议还原、Frida/Unidbg/Qiling 实战、DEX/ELF 结构、packer/anti-RE 绕过……) is captured as **nodes** (skills, concepts, tools) and the **relations between them** as learning/guidance paths: `DEPENDS_ON` (先学它), `EXTENDS` (进阶), `COMPLEMENTS` (搭配), `CONFLICTS_WITH` (攻防对抗). The graph is stored in Neo4j and exposed through a REST API, a React web UI, and an MCP server so agents can query it directly. The bundled dataset ships **~145 nodes / 68 skills** spanning both Android development and reverse engineering.

## Why this exists

- **Knowledge fragmentation**: Android reverse-engineering know-how is scattered across blogs, books, and personal notes, with no machine-readable dependency map.
- **Hard to teach agents**: LLM agents can only use what is exposed as structured tools; a graph-backed knowledge base lets agents reason over skill prerequisites, conflicts, and impact instead of relying on brittle prompt-injected lists.
- **Learning path ambiguity**: It is unclear which skills depend on others, which tools complement each other, or which techniques conflict in adversarial scenarios.
- **Scattered analysis context**: Malware triage, secret extraction, anti-RE detection, and JNI interaction each produce isolated findings; the project gives them a common graph substrate so results are queryable and linkable.

## What it does

- Stores skills/concepts/tools/categories/parameters as typed graph nodes and 8 typed edge types.
- Answers graph queries: stats, search, neighbors, paths, call chains, reachability, hierarchy, full-graph export, batch query.
- Answers skill-relation analysis: dependencies, conflicts, complements, substitutes, impact, coverage, category breakdown.
- Performs security/reverse-engineering analysis: malware scan, secret extraction, anti-RE analysis, framework detection, entry points, JNI interaction, background tasks, class hierarchy, string intelligence.
- Provides fine-grained knowledge-base management: create/update/delete nodes and relations, async JSON/YAML import, project isolation, cross-KB links, KB-to-KB relations.
- Exposes the same capabilities to AI agents through an MCP server with 31 tools.

## How it works

```text
Knowledge (JSON/YAML skills) → skill-importer → Neo4j Graph → REST API → Web UI / AI Agent
                                                                   ↕
                                                              MCP Server
```

### Tech stack

| Layer | Technology |
|-------|-----------|
| Backend | Java 21, Spring Boot 3.3, Neo4j 5.26 (Maven multi-module) |
| Frontend | React 19, Ant Design 6, TypeScript, Vite, AntV G6 |
| MCP Server | TypeScript, `@modelcontextprotocol/sdk` |
| Deployment | App: Docker Compose; **Base services (Neo4j/PostgreSQL/Redis): Kubernetes** |

### Module structure

```text
android-skills-graph/
├── graph-model/       # Shared POJOs: BaseNode, BaseEdge, node types, RelationSemantics/Strength, CrossKbLink
├── skill-importer/    # Parse/validate JSON/YAML skill definitions (com.skillsgraph.importer)
├── graph-store/       # Neo4j access + all query/analysis logic (GraphRepository, GraphStore, Neo4jClient)
├── web-server/        # Spring Boot app: REST controllers, DTOs, JPA entities, seeding, async import
├── frontend/          # React web UI (AntV G6 graph visualization)
├── mcp-server/        # Standalone MCP server (31 tools proxying the REST API)
└── scripts/           # KB generator (build_android_re_kb.py), feature-tree renderer
```

## Knowledge model

Everything is a generic graph of typed nodes and typed edges.

**Node types (5):** `Skill` (一个知识点), `Category` (分类，可层级), `Tool` (工具，如 jadx/frida/unidbg), `Concept` (概念，如 Binder 驱动、DEX Header), `Parameter`.

**Edge types (8):** `DEPENDS_ON`, `EXTENDS`, `IMPLEMENTS` + `USES_TOOL`, `BELONGS_TO`, `REQUIRES_PARAM` + `CONFLICTS_WITH`, `COMPLEMENTS`. `COMPLEMENTS`/`CONFLICTS_WITH` are **symmetric** (queried undirected); the rest are **directed**. Each relation carries a `strength` that is normalized to a numeric `weight ∈ [0,1]`, which drives weighted transitive dependency strength, weighted impact analysis, and result ordering.

### Weighted relations

- **Normalization**: raw `strength` is a free-form string; the importer normalizes ordinal labels (`weak/medium/strong` plus synonyms) and numeric strings (`0.8`) to `weight ∈ [0,1]`.
- **Transitive decay**: multi-hop dependency strength is computed as the product of edge weights along each path, taking the strongest fully-weighted path to a target. A dependency path with any unweighted hop yields no transitive strength, preserving honest uncertainty.
- **Symmetric ordering**: conflicts and complements are ordered by weight, strongest synergy or conflict first.
- **Impact mass**: blast-radius analysis now reports weighted edge counts and total edge weight, and fixes a pre-existing over-count where shared edges were counted once per path instead of once per edge.

### Knowledge-base isolation

- A **knowledge base = project = `projectId`**.
- Neo4j runs as a **dedicated instance** for this project on K8s (independent namespace/PVC/NodePort), so it is *physically* isolated from other projects sharing the cluster's Neo4j. Logical `projectId` scoping remains as defense-in-depth, and an omitted `projectId` defaults to `android-knowledge-graph`.
- Each KB has a `:Project` hub node owned via `(:Project)-[:CONTAINS]->(:CodeNode)`.
- Every traversing read query can be scoped to a single project. When `projectId` is supplied, path queries carry a containment guard that prevents multi-hop traversals from leaking across knowledge bases or `CONTAINS` edges into another KB.
- Cross-KB node links connect existing nodes in different projects with `crossKb=true` edges; import-time relations with `target_project` are routed to cross-KB links automatically.

## Bundled dataset

The flagship dataset is `web-server/src/main/resources/seed/android-knowledge-graph.json` — **~145 nodes / 68 skills** (23 categories, 20 tools, 31 concepts, 3 params, 127 relations) spanning **Android development** (fundamentals, components, UI/Compose, data, concurrency, networking, build, hardening, **system internals** — Binder/Zygote/ART/SELinux) and **reverse-engineering** (static/dynamic analysis, smali/bytecode & **DEX format**, native/JNI, unpacking + **memory-dump/frida-dexdump/invoke-based/dex-fixup**, SSL-pinning bypass, protocol/**sign-algorithm** analysis, anti-RE + **anti-debug/root/frida detection bypass**, **obfuscation/deobfuscation**, **packing (壳) principles**, **emulation (unidbg/qiling)**, **crypto (识别/白盒/密钥提取)**, **malware triage**), wired together with all 8 edge types (e.g. `unpacking → dynamic-frida → static-analysis-jadx → android-fundamentals`).

> **The seed JSON is generated, not hand-edited.** `scripts/build_android_re_kb.py` is its authoritative source: it preserves the first 23 hand-written skills (asserted by tests) and appends the rest, validating referential integrity (every relation target must resolve; no dup ids) and printing counts. Regenerate with `python3 scripts/build_android_re_kb.py`; `--check` validates without writing. Add knowledge by appending `S(...)`/`R(...)` entries there.

- `GraphSeeder` (an `ApplicationRunner`) loads it on startup when `app.seed.enabled=true` (idempotent MERGE; `app.seed.force=true` re-imports; `app.seed.project-id` defaults to `android-knowledge-graph`).
- Node IDs are namespaced by the importer: `Skill:skill:<id>`, `Category:skill:<cat>`, `Tool:skill:<id>`, etc. Query the REST API with the **full** namespaced id (e.g. `GET /api/v1/skills/Skill:skill:unpacking/dependencies`).

## Features

```mermaid
mindmap
  root((Skills Knowledge Graph))
    🧩 Graph Data Modeling
      Node types x5
        Skill
        Category
        Tool
        Concept
        Parameter
      Edge types x8
        DEPENDS_ON · EXTENDS · IMPLEMENTS
        USES_TOOL · BELONGS_TO · REQUIRES_PARAM
        CONFLICTS_WITH · COMPLEMENTS symmetric
      Relation semantics
        Directional vs symmetric RelationSemantics
        Strength to numeric weight 0..1 RelationStrength
        Weighted transitive pathStrength decay
      Knowledge-base layer
        Project hub + CONTAINS ownership
        KB to KB relations
        Cross-KB node links
        projectId isolation anti-leak traversal
    🔍 Graph Query & Traversal
      Stats, node browsing & search
      Neighbors · call chain · callers
      Shortest path · reachability · hierarchy
      Full graph · export · batch query
    🛠️ Skill Relation Analysis
      Dependencies · conflicts · complements
      Substitutes · impact analysis
      Coverage & category breakdown
      Weighted dependency strength
    🛡️ Security & RE Analysis
      Malware scan · secret extraction
      Anti-RE & framework detection
      Entry points · JNI interaction · background
      Security assessment & coverage
    📚 Knowledge Base Management
      CRUD + async import JSON/YAML
      KB relations & cross-KB links
      Import-time cross_project links
    🔌 Integration & UI
      REST API
        3 controllers @ /api/v1
        ApiResponse envelope
        Swagger UI
      MCP Server
        31 tools proxying REST
        Claude · agent integration
      Web Frontend
        AntV G6 graph visualization
        Skill explorer · manager · coverage
        Analysis views · project isolation
    🤖 Bundled Dataset
      Android RE knowledge graph ~145 nodes, 68 skills
      Dev + reverse-engineering domains
      Auto-seeding on startup
```

## Quick start

> **All base services (Neo4j graph, PostgreSQL, Redis) run on the Kubernetes cluster** — the project treats K8s as its infrastructure base. Neo4j is a **dedicated instance for this project** (independent K8s `skillsgraph` namespace/PVC/NodePort, physically isolated from the shared instance other projects reuse). App code connects via hostname-based NodePorts: `bolt://local-server-001:30788` (Neo4j), `jdbc:postgresql://local-server-001:30432/skillsgraph` (PostgreSQL), `local-server-002:30379` (Redis). No local base services are required; defaults in `application.yml` / `docker-compose.yml` / `Dockerfile` all point at the cluster and can be overridden via env vars.

### Docker

```bash
docker compose up -d
```

Opens:
- Frontend: http://localhost:43231
- Backend API: http://localhost:43230/api/v1
- Neo4j Browser (K8s, dedicated instance): http://local-server-001:30768

### Manual development

```bash
# No local Neo4j needed — it runs on K8s. Just start backend + frontend;
# defaults already target the cluster (override with NEO4J_URI/PGSQL_URI/REDIS_HOST if needed).

# Backend (port 43230)
mvn spring-boot:run -pl web-server

# Frontend (port 43231, proxies /api to backend)
cd frontend && npm run dev
```

## Testing

```bash
# Backend tests
mvn test -B

# Frontend tests
cd frontend && npm test

# MCP server tests
cd mcp-server && npm test

# All tests
make test
```

## Configuration

| Variable | Default | Description |
|----------|---------|-------------|
| `NEO4J_URI` | `bolt://local-server-001:30788` | Neo4j connection URI (dedicated on K8s, NodePort via hostname) |
| `NEO4J_USER` | `neo4j` | Neo4j username |
| `NEO4J_PASSWORD` | `e57456d03b1197695493d566002bdc56` | Neo4j password |
| `PGSQL_URI` | `jdbc:postgresql://local-server-001:30432/skillsgraph` | PostgreSQL JDBC URI (K8s NodePort via hostname) |
| `PGSQL_USER` | `root` | PostgreSQL username |
| `PGSQL_PASSWORD` | `nopasswd` | PostgreSQL password |
| `SERVER_PORT` | `43230` | Backend HTTP port |
| `UPLOAD_DIR` | `./uploads` | Import upload directory |
| `BACKEND_URL` | `http://localhost:43230` | MCP Server → backend base URL |
| `APP_SEED_ENABLED` | `true` | Seed the default project on startup (idempotent); seeds the dedicated instance on first boot |
| `SKILLSGRAPH_DEFAULT_PROJECT_ID` | `android-knowledge-graph` | Default project scope when a request omits `projectId` (keeps all ops inside this project's KB) |
| `SKILLSGRAPH_STRICT_SCOPE` | `false` | When `true`, write ops with an omitted `projectId` are rejected (400) instead of falling back to the default |

## API surface

Three controllers under `/api/v1`:

- **GraphController** — stats, node CRUD, neighbors, path, call chain, callers, reachability, full graph, search, batch query, cross-KB links, rename/annotate, export, plus security/RE analyzers: `/security`, `/malware`, `/secrets`, `/anti-re`, `/frameworks`, `/entrypoints`, `/jni-interaction`, `/background`, `/coverage`.
- **SkillController** — skill-graph-specific endpoints: dependencies, conflicts, complements, coverage, category breakdown, impact, substitutes, graph overview.
- **ProjectController** — project CRUD, async JSON/YAML import with status polling, KB relations, cross-KB relations.

All responses use the `{ success, message, data }` envelope. Exceptions are handled centrally by `GraphExceptionHandler`.

## MCP tools

The MCP server registers 31 tools that proxy the REST API, organized as:

- Graph queries: stats, search, node detail, neighbors, shortest path, call chain, export.
- Skill analysis: dependencies, conflicts, complements, coverage, category lookup, impact, substitutes, graph overview.
- Security/RE analysis: malware scan, secret extraction, anti-RE analysis, framework detection, entry points, JNI interaction, background tasks, class hierarchy, string intelligence.
- Write operations: create/update/delete node, create/delete relation.

Agents can use these without knowing Neo4j or the REST schema.

## Extending the knowledge base

The seed JSON is generated from an authoritative, referentially-validated Python source:

```bash
python3 scripts/build_android_re_kb.py           # regenerate & validate seed JSON
python3 scripts/build_android_re_kb.py --check    # validate only (dangling/duplicate ids → non-zero exit)
```

Add a knowledge point by appending an `S(...)` entry (with `R(...)` relations) in `scripts/build_android_re_kb.py`; the script fails if any relation target is undefined. You can also import your own skills via `POST /api/v1/projects/{id}/import` (JSON/YAML).

## Implementation highlights

- **Project isolation**: traversing reads are scoped by `projectId` with a containment guard on var-length paths, preventing cross-KB leakage; omitting `projectId` keeps the legacy global view.
- **Typed edge storage**: edges are stored with native Neo4j relationship types after sanitization, so typed skill-relation queries remain correct.
- **Symmetric relations**: `COMPLEMENTS` and `CONFLICTS_WITH` are matched undirected at query time, while storage remains directed for simplicity.
- **Weighted analysis**: transitive dependency strength decays across hops; impact analysis aggregates weighted blast radius without double-counting shared edges.
- **Async import**: imports run through a Redis-backed queue with `ImportJob` status polling, keeping the API responsive for large skill libraries.

## License

Apache License 2.0
