# Skills Graph

Skills Knowledge Graph — AI 技能知识图谱查询引擎。

## Architecture

- **Backend**: Java 21, Spring Boot 3.3, Neo4j 5 (Maven multi-module)
  - `graph-model` — Shared data models (BaseNode, BaseEdge)
  - `skill-importer` — JSON/YAML skill definition import
  - `graph-store` — Neo4j repository + skill analysis engines
  - `web-server` — REST API controllers + MCP Server config
- **Frontend**: React 19, Ant Design 6, TypeScript, Vite, AntV G6 (graph viz), ECharts
- **MCP Server**: TypeScript, `@modelcontextprotocol/sdk`, tools for agent integration

## Development

```bash
# Backend (port 43230)
mvn spring-boot:run -pl web-server

# Frontend (port 43231, proxies /api to backend)
cd frontend && npm run dev

# Tests
mvn test -B                    # Backend
cd frontend && npm test         # Frontend
cd mcp-server && npm test       # MCP Server
make test                       # Run all tests via Makefile

# Docker full stack
docker compose up -d            # Neo4j + backend + frontend
```

## Key Conventions

- All API responses use `{ success, message, data }` envelope via `ApiResponse<T>` record
- Exceptions propagate to `@ControllerAdvice` (NodeNotFoundException → 404, Neo4j errors → 503)
- `@Validated` on controller with `@Min/@Max` bounds on depth (1-20), limit (1-500), offset (min 0)
- Every endpoint has `@Operation` OpenAPI annotation for Swagger UI at `/swagger-ui.html`
- Frontend pages in `src/pages/`, types in `src/types/index.ts`, API calls in `src/services/api.ts`
- MCP tools proxy REST API endpoints — no direct database access
- Project isolation: all graph queries support optional `projectId` parameter

## Skill Schema

Skills are defined in JSON/YAML with this structure:
- **SkillNode**: id, name, description, category, version, parameters, capabilities
- **CategoryNode**: id, name, description, parent (hierarchical categories)
- **ToolNode**: id, name, description, toolType (mcp/claude-skill/custom)
- **ConceptNode**: id, name, description, domain
- **ParameterNode**: id, name, type, required, defaultValue, description

Edge types: DEPENDS_ON, CONFLICTS_WITH, COMPLEMENTS, EXTENDS, USES_TOOL, BELONGS_TO, IMPLEMENTS, REQUIRES_PARAM

## API Endpoints

Key groups: `/stats`, `/nodes/*`, `/search`, `/strings`, `/patterns/*`, `/chain/*`, `/batch`, `/export`, `/skills/*`
