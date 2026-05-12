# Round 17: Backend Logging + Config Externalization + Docker Polish

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 为后端核心操作添加 SLF4J 日志，将 application.yml 硬编码值改为环境变量+默认值，优化 .dockerignore 减小构建上下文。

**Architecture:** GraphRepository 是 Neo4j 操作的核心实现类，为关键方法添加 Logger + 日志输出。application.yml 使用 `${ENV_VAR:default}` 语法外部化配置。.dockerignore 添加常见构建产物排除规则。

**Tech Stack:** SLF4J (Spring Boot 内置), Spring Boot 3.3 `${}` 占位符, Docker .dockerignore

**Risks:**
- GraphRepository 文件较大，修改时需精确定位方法 → 缓解：先读取文件，按方法逐个添加
- 环境变量改名可能影响 docker-compose.yml → 缓解：保持与现有 env var 名称一致

---

### Task 1: Backend SLF4J Logging

**Depends on:** None
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`

- [ ] **Step 1: 读取 GraphRepository.java 了解结构**

Run: `wc -l graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
Run: `grep -n 'public ' graph-store/src/main/java/com/codegraph/store/GraphRepository.java`

记录所有 public 方法名和行号，用于后续精确修改。

- [ ] **Step 2: 添加 SLF4J Logger 和关键方法日志**

文件: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`

在类声明后添加 Logger：
```java
private static final Logger log = org.slf4j.LoggerFactory.getLogger(GraphRepository.class);
```

为以下关键方法添加日志（先读取文件确认精确行号）：
- `createProject` — 记录项目创建：`log.info("Creating project: {}", name);`
- `listProjects` — 记录查询：`log.debug("Listing all projects");`
- `findNodeById` — 记录查询：`log.debug("Finding node by id: {}", id);`
- `findPathBetweenNodes` — 记录路径查询：`log.info("Finding path from {} to {}, maxDepth={}", sourceId, targetId, maxDepth);`
- `getStats` — 记录统计：`log.debug("Getting graph stats for project: {}", projectId);`
- `analyzeReachability` — 记录可达性分析：`log.info("Analyzing reachability: {} -> {}, maxDepth={}", source, target, maxDepth);`
- `assessSecurity` — 记录安全评估：`log.info("Running security assessment for project: {}", projectId);`
- 每个方法的 catch 块添加：`log.error("... failed: {}", e.getMessage(), e);`（如果存在 catch 块）

- [ ] **Step 3: 验证后端编译和测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn test -B 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - BUILD SUCCESS

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add graph-store/src/main/java/com/codegraph/store/GraphRepository.java && git commit -m "$(cat <<'EOF'
feat(backend): add SLF4J logging to GraphRepository core operations

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 2: application.yml Config Externalization

**Depends on:** None
**Files:**
- Modify: `web-server/src/main/resources/application.yml`

- [ ] **Step 1: 读取当前 application.yml**

Run: `cat web-server/src/main/resources/application.yml`

记录所有硬编码值和行号。

- [ ] **Step 2: 替换硬编码值为环境变量+默认值**

文件: `web-server/src/main/resources/application.yml`

将所有硬编码值替换为 `${ENV_VAR:default}` 格式：

- 端口: `43230` → `${SERVER_PORT:43230}`
- Neo4j URI: `bolt://localhost:7687` → `${NEO4J_URI:bolt://localhost:7687}`
- Neo4j 用户: `neo4j` → `${NEO4J_USER:neo4j}`
- Neo4j 密码: `codegraph123` → `${NEO4J_PASSWORD:codegraph123}`
- Upload 目录: 如有硬编码路径 → `${CODEGRAPH_UPLOAD_DIR:/tmp/codegraph-uploads}`
- 文件大小限制: 如有 → 保留默认值但用 `${MAX_FILE_SIZE:100MB}` 格式

注意：docker-compose.yml 中已经通过 environment 设置了这些变量，所以外部化不会破坏 Docker 部署。

- [ ] **Step 3: 验证后端编译和测试通过**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn test -B 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - BUILD SUCCESS

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add web-server/src/main/resources/application.yml && git commit -m "$(cat <<'EOF'
refactor(config): externalize application.yml values via env vars with defaults

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 3: .dockerignore Optimization

**Depends on:** None
**Files:**
- Modify: `.dockerignore`
- Modify: `frontend/.dockerignore`

- [ ] **Step 1: 读取当前 .dockerignore 文件**

Run: `cat .dockerignore`
Run: `cat frontend/.dockerignore`

- [ ] **Step 2: 优化根目录 .dockerignore — 排除更多构建产物**

文件: `.dockerignore`

添加缺失的排除规则：
```text
build/
dependency-reduced-pom.xml
*.log
.git/
docs/
*.md
!README.md
```

- [ ] **Step 3: 优化 frontend/.dockerignore — 排除更多前端产物**

文件: `frontend/.dockerignore`

添加缺失的排除规则：
```text
.env
.env.local
.env.*.local
.npmrc
coverage/
```

- [ ] **Step 4: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add .dockerignore frontend/.dockerignore && git commit -m "$(cat <<'EOF'
chore(docker): optimize .dockerignore to reduce build context size

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`

---

### Task 4: Update Documentation

**Depends on:** Task 1, Task 2, Task 3
**Files:**
- Modify: `docs/ROADMAP.md`

- [ ] **Step 1: 更新 ROADMAP.md — 添加 Round 17 完成记录**

文件: `docs/ROADMAP.md`

在 Round 16 交付内容之后、`---` 分隔线之前添加：

```markdown
## Round 17: Backend Logging + Config Externalization + Docker Polish ✅ COMPLETED

**目标：** 为后端核心操作添加 SLF4J 日志，外部化配置，优化 Docker 构建

**交付内容：**
- GraphRepository SLF4J 日志 — 8 个关键方法添加 info/debug/error 级别日志
- application.yml 环境变量化 — 端口/URI/密码/上传目录全部支持 ${ENV:default}
- .dockerignore 优化 — 排除 docs/*.log/coverage 等，减小构建上下文
```

- [ ] **Step 2: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && git add docs/ROADMAP.md docs/superpowers/plans/2026-05-02-round17-logging-config-docker.md && git commit -m "$(cat <<'EOF'
docs: update ROADMAP with Round 17 Backend Logging + Config + Docker

Co-Authored-By: Claude Opus 4.7 <noreply@anthropic.com>
EOF
)"`
