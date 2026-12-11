---
name: update-knowledge-graph
description: Update the Android RE knowledge graph — create, edit, or delete skill/concept/tool nodes and the typed relations between them. Use when the user wants to add a new knowledge point, correct or enrich an existing one, wire up dependencies/complements/conflicts, or remove stale entries. Works over the REST API (or the equivalent MCP tools create_node/update_node/delete_node/create_relation/delete_relation).
---

# Updating the Knowledge Graph

This knowledge base is a Neo4j graph of Android development + reverse-engineering know-how:
**nodes** are knowledge points (Skill / Concept / Tool / Category / Parameter) and **edges**
are the guidance relations between them (learn-this-first, works-well-with, conflicts-with…).
It is meant to be *updated*, not frozen — by humans in the web UI and by agents through this skill.

## When to use this skill

- "Add a knowledge point / skill / tool / concept for X"
- "Link A to B" / "A depends on B" / "these two complement each other"
- "Fix the description of …" / "rename …" / "recategorize …"
- "Remove the stale node / wrong edge …"

## Core model (must respect)

- **Node types (7):** `Skill`, `Category`, `Tool`, `Concept`, `Parameter` (the 5-classical) plus two version-tracking types.
  - `Version` — one release of a product; a **knowledge base = one product = one `projectId`** that organizes its releases via these nodes. Props: `{ id: "Version:<product>:v14", name, version: "14", product, releasedAt, description }`.
  - `Api` — a per-version **snapshot** of a single interface. Every snapshot carries the same `stableKey` (the cross-version logical identity, e.g. `android.app.Activity.onCreate`) so the same API across releases forms one evolution timeline. The `id` is namespaced with the version suffix: `Api:<product>:<name>@v14`. Props: `{ id, name, stableKey, signature, params (JSON string), apiSince, deprecatedIn? }`.
- **Edge types (10):** the 8 classical — `DEPENDS_ON`, `EXTENDS`, `COMPLEMENTS`, `CONFLICTS_WITH`,
  `USES_TOOL`, `BELONGS_TO`, `IMPLEMENTS`, `REQUIRES_PARAM` — plus two version-model edges.
  - `DEFINED_IN` — `(:Api@vN)-[:DEFINED_IN]->(:Version vN)`, an API snapshot belongs to a release.
  - `EVOLVED_FROM` — `(:Api@vN)-[:EVOLVED_FROM {description, strength/weight}]->(:Api@vN-1)`, an API snapshot derives from its predecessor. Stored **newer → older** (the successor points back at the previous snapshot); the timeline API projects it back so `to` = the successor. Add `strength` (change magnitude) when known.
  - `COMPLEMENTS` and `CONFLICTS_WITH` are **symmetric** (direction doesn't matter — matched undirected at query time). The other eight are **directed** (`source → target`).
- **Node identity is the composite `(projectId, id)`.** The same `id` in a different knowledge base is a different node. Always pass the `projectId` of the knowledge base you're editing (e.g. `android-knowledge-graph`).
- **IDs are namespaced by convention:** `Skill:skill:<slug>`, `Category:skill:<slug>`, `Tool:skill:<slug>`, `Concept:skill:<slug>`. Reuse the existing scheme when adding to an existing KB — inspect a neighbouring node first with a search/detail call to copy its `id` shape and `category`.
- **Edges require both endpoints to already exist.** Create the nodes first, then the relation. A relation to a missing node returns 404 — it never fabricates a phantom node.
- **`strength`** on a relation may be `weak`/`medium`/`strong` or a number in `0..1`; it is normalized to a numeric `weight` used for weighted traversal and result ordering. Include it when you know it.

## Endpoints (base `http://localhost:43230/api/v1`)

All responses use the `{ success, message, data }` envelope.

| Action | Method + path | Body / params |
|--------|---------------|---------------|
| Create/update node | `POST /graph/nodes` | `{ id, type, name, description?, category?, domain?, toolType?, projectId }` |
| Delete node | `DELETE /graph/nodes/{id}?projectId=` | (path id + query projectId) |
| Create/update edge | `POST /graph/edges` | `{ sourceId, targetId, type, strength?, description?, projectId }` |
| Delete edge | `DELETE /graph/edges?sourceId=&targetId=&type=&projectId=` | query params |
| Look up a node | `GET /graph/search?query=&projectId=` or `GET /graph/nodes/detail?id=&projectId=` | to find the right id before editing |
| List releases | `GET /graph/versions?projectId=` | versions oldest→newest |
| APIs of a release | `GET /graph/version-apis?versionId=&projectId=` | `versionId` = a `Version` node id (e.g. `Version:android:v14`) |
| Evolution timeline | `GET /graph/api-timeline?stableKey=&projectId=` | snapshots of one `stableKey` oldest→newest + `EVOLVED_FROM` edges (`to` = successor) |

`POST /graph/nodes` is an **upsert** (MERGE on `(projectId, id)`): the same call creates a new
node or updates an existing one. Only the fields you send are changed; omitted fields are preserved.

### Equivalent MCP tools

If the MCP server (`skills-graph`) is connected, prefer these — they proxy the same endpoints:
`create_node`, `update_node`, `delete_node`, `create_relation`, `delete_relation`
(plus the read tools `search_nodes`, `get_node_detail`, `find_skill_dependencies`, `get_api_timeline`, … to inspect first).

## Workflow

1. **Identify the knowledge base** (`projectId`). Default flagship KB: `android-knowledge-graph`.
2. **Inspect before you write.** Search for existing nodes so you (a) reuse the right `id`
   namespace + `category`, and (b) don't duplicate a node that already exists. Editing = same `id`.
3. **Create/patch the node(s)** with `POST /graph/nodes`.
4. **Wire the relations** with `POST /graph/edges` — only after both endpoints exist. Pick the
   correct edge type and direction (see model above); add `strength` when known.
5. **Verify.** Re-query (search / `find_skill_dependencies`) to confirm the node and edges landed.
6. **Report** what changed (ids created, edges added), concisely.

## Examples

Create a new skill node:

```bash
curl -s -X POST http://localhost:43230/api/v1/graph/nodes \
  -H 'Content-Type: application/json' \
  -d '{"id":"Skill:skill:frida-stalker","type":"Skill","name":"Frida Stalker Tracing",
       "description":"Instruction-level tracing with Frida Stalker for anti-anti-debug and coverage",
       "category":"dynamic-analysis","projectId":"android-knowledge-graph"}'
```

Link it: Frida Stalker depends on dynamic-frida basics, and complements native-jni:

```bash
curl -s -X POST http://localhost:43230/api/v1/graph/edges \
  -H 'Content-Type: application/json' \
  -d '{"sourceId":"Skill:skill:frida-stalker","targetId":"Skill:skill:dynamic-frida",
       "type":"DEPENDS_ON","strength":"strong","projectId":"android-knowledge-graph"}'

curl -s -X POST http://localhost:43230/api/v1/graph/edges \
  -H 'Content-Type: application/json' \
  -d '{"sourceId":"Skill:skill:frida-stalker","targetId":"Skill:skill:native-jni",
       "type":"COMPLEMENTS","strength":"medium","projectId":"android-knowledge-graph"}'
```

Fix a description (upsert, same id):

```bash
curl -s -X POST http://localhost:43230/api/v1/graph/nodes \
  -H 'Content-Type: application/json' \
  -d '{"id":"Skill:skill:frida-stalker","type":"Skill","name":"Frida Stalker Tracing",
       "description":"Corrected: instruction-tracing + call-following for coverage & AAD bypass",
       "projectId":"android-knowledge-graph"}'
```

Delete a wrong edge, then a stale node:

```bash
curl -s -X DELETE "http://localhost:43230/api/v1/graph/edges?sourceId=Skill:skill:frida-stalker&targetId=Skill:skill:native-jni&type=COMPLEMENTS&projectId=android-knowledge-graph"

curl -s -X DELETE "http://localhost:43230/api/v1/graph/nodes/Skill:skill:frida-stalker?projectId=android-knowledge-graph"
```

## Guardrails

- **Never** invent an `id` scheme that conflicts with the KB's existing convention — inspect first.
- **Never** create an edge before both endpoints exist (you'll get a 404). Order: nodes → edges.
- Respect edge **direction** for the six directed types; for `COMPLEMENTS`/`CONFLICTS_WITH` direction is irrelevant.
- Deletes are `DETACH DELETE` for nodes (they take their relations with them) — confirm intent for anything you didn't just create.
- For **bulk** additions (dozens of nodes), prefer the import path (`POST /api/v1/projects/{id}/import` with a JSON/YAML skill file, or extend `scripts/build_android_re_kb.py`) instead of many single calls.
