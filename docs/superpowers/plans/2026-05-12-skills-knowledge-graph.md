# Skills Knowledge Graph Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 基于 code-graph 项目 fork 开发 Skills Knowledge Graph 系统，用 Neo4j 存储技能节点和关系边，提供 REST API + MCP Server + 前端可视化，支持 JSON/YAML 批量导入技能数据。

**Architecture:** JSON/YAML 技能定义 → SkillImporter 解析并构建 SkillGraph（SkillNode/CategoryNode/ToolNode/ConceptNode/ParameterNode + DependsOnEdge/ConflictsWithEdge/ComplementsEdge/ExtendsEdge）→ Neo4j 持久化 → REST API 查询/遍历/搜索 → MCP Server 暴露给 AI Agent → 前端 AntV G6 可视化。复用 code-graph 的 BaseNode/BaseEdge 抽象、Neo4jClient、GraphStore 通用查询、ApiResponse 信封、MCP 工具注册框架和 Docker 基础设施。

**Tech Stack:** Java 21, Spring Boot 3.3.5, Neo4j 5 (APOC), Maven multi-module, React 19, Ant Design 6, TypeScript, AntV G6 5, @modelcontextprotocol/sdk 1.12, Docker Compose

**Risks:**
- Task 1 清理 APK 代码时可能误删通用逻辑 → 缓解：逐模块清理，每模块后 `mvn compile` 验证
- Task 3 修改 GraphRepository 需要重写大量 APK 特定 Cypher → 缓解：保留通用查询框架，只替换 APK 特定方法
- Task 4 JSON/YAML 导入器需要定义稳定 skill schema → 缓解：先定义 schema 再写导入逻辑，schema 版本化
- Task 7 前端改造涉及 GraphChart 组件硬编码 APK 类型 → 缓解：改为配置驱动，从 API 动态获取类型/颜色映射

---

### Task 1: 项目初始化与 APK 代码清理

**Depends on:** None
**Files:**
- Modify: `pom.xml` — 改 groupId/artifactId/name
- Modify: `docker-compose.yml` — 改密码和端口
- Delete: `parser-smali/` — 整个模块
- Delete: `parser-native/` — 整个模块
- Delete: `parser-apk/` — 整个模块
- Delete: `cross-layer/` — 整个模块
- Delete: `graph-store/src/.../analyzers/` — 所有 APK 分析器
- Delete: `web-server/src/.../ApkController.java`
- Delete: `web-server/src/.../ParseService.java`
- Delete: `test-data/editor.apk`
- Delete: `web-server/uploads/editor.apk`
- Create: `CLAUDE.md` — 项目文档
- Create: `README.md` — 项目说明

- [ ] **Step 1: 复制 code-graph 代码到 android-skills-graph**

```bash
# 从 code-graph 复制所有源码（不含 .git）
cp -r /Users/cc11001100/github/android-reverse-hub/code-graph/* /Users/cc11001100/github/android-reverse-hub/android-skills-graph/
cp /Users/cc11001100/github/android-reverse-hub/code-graph/.gitignore /Users/cc11001100/github/android-reverse-hub/android-skills-graph/
cp /Users/cc11001100/github/android-reverse-hub/code-graph/.env.example /Users/cc11001100/github/android-reverse-hub/android-skills-graph/
# 保留现有 .git 目录
```

- [ ] **Step 2: 删除 APK 专用模块 — 移除 smali/native/apk 解析器和 JNI 分析**

```bash
cd /Users/cc11001100/github/android-reverse-hub/android-skills-graph
rm -rf parser-smali/ parser-native/ parser-apk/ cross-layer/
rm -f test-data/editor.apk web-server/uploads/editor.apk
```

- [ ] **Step 3: 修改父 pom.xml — 更新项目标识和模块列表**
文件: `pom.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.skillsgraph</groupId>
    <artifactId>skills-graph</artifactId>
    <version>0.1.0</version>
    <packaging>pom</packaging>
    <name>Skills Graph - Knowledge Graph for AI Skills</name>

    <modules>
        <module>graph-model</module>
        <module>graph-store</module>
        <module>skill-importer</module>
        <module>web-server</module>
    </modules>

    <properties>
        <maven.compiler.source>21</maven.compiler.source>
        <maven.compiler.target>21</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <spring-boot.version>3.3.5</spring-boot.version>
        <junit.version>5.10.3</junit.version>
        <neo4j.version>5.26.0</neo4j.version>
        <jackson.version>2.17.2</jackson.version>
        <slf4j.version>2.0.16</slf4j.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-dependencies</artifactId>
                <version>${spring-boot.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
            <dependency>
                <groupId>org.neo4j.driver</groupId>
                <artifactId>neo4j-java-driver</artifactId>
                <version>${neo4j.version}</version>
            </dependency>
            <dependency>
                <groupId>com.fasterxml.jackson.core</groupId>
                <artifactId>jackson-databind</artifactId>
                <version>${jackson.version}</version>
            </dependency>
            <dependency>
                <groupId>com.fasterxml.jackson.dataformat</groupId>
                <artifactId>jackson-dataformat-yaml</artifactId>
                <version>${jackson.version}</version>
            </dependency>
            <dependency>
                <groupId>org.slf4j</groupId>
                <artifactId>slf4j-api</artifactId>
                <version>${slf4j.version}</version>
            </dependency>
            <dependency>
                <groupId>org.slf4j</groupId>
                <artifactId>slf4j-simple</artifactId>
                <version>${slf4j.version}</version>
                <scope>test</scope>
            </dependency>
            <dependency>
                <groupId>org.junit.jupiter</groupId>
                <artifactId>junit-jupiter</artifactId>
                <version>${junit.version}</version>
                <scope>test</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <pluginManagement>
            <plugins>
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-compiler-plugin</artifactId>
                    <version>3.13.0</version>
                    <configuration><source>21</source><target>21</target><parameters>true</parameters></configuration>
                </plugin>
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-surefire-plugin</artifactId>
                    <version>3.3.1</version>
                </plugin>
            </plugins>
        </pluginManagement>
    </build>
</project>
```

- [ ] **Step 4: 删除 APK 专用 web-server 代码 — 移除 ApkController 和 ParseService**

```bash
cd /Users/cc11001100/github/android-reverse-hub/android-skills-graph
find web-server/src -name "ApkController.java" -delete
find web-server/src -name "ParseService.java" -delete
```

- [ ] **Step 5: 修改 docker-compose.yml — 更新项目标识**
文件: `docker-compose.yml`

```yaml
services:
  neo4j:
    image: neo4j:5-community
    restart: unless-stopped
    ports:
      - '7474:7474'
      - '7687:7687'
    environment:
      NEO4J_AUTH: neo4j/skillsgraph123
      NEO4J_PLUGINS: '["apoc"]'
    volumes:
      - neo4j-data:/data
    healthcheck:
      test: ["CMD-SHELL", "cypher-shell -u neo4j -p skillsgraph123 'RETURN 1'"]
      interval: 10s
      timeout: 5s
      retries: 5
    deploy:
      resources:
        limits:
          memory: 2G

  backend:
    build: .
    restart: unless-stopped
    ports:
      - '43230:43230'
    environment:
      NEO4J_URI: bolt://neo4j:7687
      NEO4J_USER: neo4j
      NEO4J_PASSWORD: skillsgraph123
      SKILLSGRAPH_UPLOAD_DIR: /app/uploads
    volumes:
      - uploads:/app/uploads
    depends_on:
      neo4j:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -sf http://localhost:43230/api/v1/graph/health || exit 1"]
      interval: 15s
      timeout: 5s
      retries: 3
      start_period: 30s
    deploy:
      resources:
        limits:
          memory: 1G

  frontend:
    build: ./frontend
    restart: unless-stopped
    ports:
      - '43231:80'
    depends_on:
      - backend
    deploy:
      resources:
        limits:
          memory: 256M

volumes:
  neo4j-data:
  uploads:
```

- [ ] **Step 6: 创建 CLAUDE.md — 项目架构文档**

```markdown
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
```

- [ ] **Step 7: 验证项目结构**
Run: `ls -la && echo "---" && cat pom.xml | head -5`
Expected:
  - Exit code: 0
  - Output contains: "skills-graph"
  - parser-smali/ parser-native/ parser-apk/ cross-layer/ directories do NOT exist

- [ ] **Step 8: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/android-skills-graph && git add -A && git commit -m "feat(init): fork code-graph and remove APK-specific modules"`


---

### Task 2: 数据模型层 — Skill 节点和边类型

**Depends on:** Task 1
**Files:**
- Modify: `graph-model/src/main/java/com/codegraph/model/nodes/` — 删除 APK 节点子类，创建 Skill 节点子类
- Modify: `graph-model/src/main/java/com/codegraph/model/edges/` — 删除 APK 边子类，创建 Skill 边子类
- Modify: `graph-model/src/main/java/com/codegraph/model/ApkGraph.java` → 重命名为 `SkillGraph.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/SkillNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/CategoryNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/ToolNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/ConceptNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/ParameterNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/edges/SkillRelationEdge.java`
- Modify: `graph-model/pom.xml` — 移除 baksmali 依赖

- [ ] **Step 1: 删除 APK 专用节点子类 — 移除 Smali/Android/Native 节点**

```bash
cd /Users/cc11001100/github/android-reverse-hub/android-skills-graph
rm -f graph-model/src/main/java/com/codegraph/model/nodes/SmaliClassNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/SmaliMethodNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/SmaliFieldNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/StringConstNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/ActivityNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/AndroidManifestNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/NativeExportNode.java
rm -f graph-model/src/main/java/com/codegraph/model/nodes/NativeFunctionNode.java
rm -f graph-model/src/main/java/com/codegraph/model/edges/SmaliInvokeEdge.java
rm -f graph-model/src/main/java/com/codegraph/model/edges/JniCallEdge.java
rm -f graph-model/src/main/java/com/codegraph/model/edges/StringRefEdge.java
```

- [ ] **Step 2: 创建 SkillNode — 核心技能节点，存储技能元数据**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/SkillNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.List;
import java.util.Map;

public class SkillNode extends BaseNode {
    private final String description;
    private final String category;
    private final String version;
    private final List<String> parameters;
    private final List<String> capabilities;
    private final String triggerPattern;
    private final String author;

    public SkillNode(String id, String name, String description, String category,
                     String version, List<String> parameters, List<String> capabilities,
                     String triggerPattern, String author) {
        super(id, "Skill", "skill", name, null, null);
        this.description = description;
        this.category = category;
        this.version = version;
        this.parameters = parameters;
        this.capabilities = capabilities;
        this.triggerPattern = triggerPattern;
        this.author = author;
    }

    public String getDescription() { return description; }
    public String getCategory() { return category; }
    public String getVersion() { return version; }
    public List<String> getParameters() { return parameters; }
    public List<String> getCapabilities() { return capabilities; }
    public String getTriggerPattern() { return triggerPattern; }
    public String getAuthor() { return author; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("category", category);
        props.put("version", version);
        props.put("parameters", parameters);
        props.put("capabilities", capabilities);
        props.put("triggerPattern", triggerPattern);
        props.put("author", author);
        return props;
    }
}
```

- [ ] **Step 3: 创建 CategoryNode — 技能分类层级节点**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/CategoryNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class CategoryNode extends BaseNode {
    private final String description;
    private final String parentCategory;

    public CategoryNode(String id, String name, String description, String parentCategory) {
        super(id, "Category", "skill", name, null, null);
        this.description = description;
        this.parentCategory = parentCategory;
    }

    public String getDescription() { return description; }
    public String getParentCategory() { return parentCategory; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("parentCategory", parentCategory);
        return props;
    }
}
```

- [ ] **Step 4: 创建 ToolNode、ConceptNode、ParameterNode**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/ToolNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class ToolNode extends BaseNode {
    private final String description;
    private final String toolType;

    public ToolNode(String id, String name, String description, String toolType) {
        super(id, "Tool", "skill", name, null, null);
        this.description = description;
        this.toolType = toolType;
    }

    public String getDescription() { return description; }
    public String getToolType() { return toolType; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("toolType", toolType);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/nodes/ConceptNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class ConceptNode extends BaseNode {
    private final String description;
    private final String domain;

    public ConceptNode(String id, String name, String description, String domain) {
        super(id, "Concept", "skill", name, null, null);
        this.description = description;
        this.domain = domain;
    }

    public String getDescription() { return description; }
    public String getDomain() { return domain; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("description", description);
        props.put("domain", domain);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/nodes/ParameterNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.Map;

public class ParameterNode extends BaseNode {
    private final String paramType;
    private final boolean required;
    private final String defaultValue;
    private final String description;

    public ParameterNode(String id, String name, String paramType, boolean required,
                         String defaultValue, String description) {
        super(id, "Parameter", "skill", name, null, null);
        this.paramType = paramType;
        this.required = required;
        this.defaultValue = defaultValue;
        this.description = description;
    }

    public String getParamType() { return paramType; }
    public boolean isRequired() { return required; }
    public String getDefaultValue() { return defaultValue; }
    public String getDescription() { return description; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("paramType", paramType);
        props.put("required", required);
        props.put("defaultValue", defaultValue);
        props.put("description", description);
        return props;
    }
}
```

- [ ] **Step 5: 创建 SkillRelationEdge — 统一的技能关系边**

```java
// graph-model/src/main/java/com/codegraph/model/edges/SkillRelationEdge.java
package com.codegraph.model.edges;

import com.codegraph.model.edges.BaseEdge;
import java.util.Map;

public class SkillRelationEdge extends BaseEdge {
    private final String description;
    private final String strength;

    public SkillRelationEdge(String type, String sourceId, String targetId,
                             String description, String strength) {
        super(type, sourceId, targetId);
        this.description = description;
        this.strength = strength;
    }

    public String getDescription() { return description; }
    public String getStrength() { return strength; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("type", getType());
        props.put("description", description);
        props.put("strength", strength);
        return props;
    }
}
```

- [ ] **Step 6: 重命名 ApkGraph 为 SkillGraph — 更新图容器类型**

```java
// graph-model/src/main/java/com/codegraph/model/SkillGraph.java
package com.codegraph.model;

import java.util.List;

public record SkillGraph(
    String projectName,
    List<BaseNode> nodes,
    List<BaseEdge> edges,
    String importedAt
) {}
```

- [ ] **Step 7: 修改 graph-model/pom.xml — 移除 baksmali 依赖**
文件: `graph-model/pom.xml`（移除 dexlib2/baksmali 相关依赖，保留 Jackson 用于 YAML 解析）

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>com.skillsgraph</groupId>
        <artifactId>skills-graph</artifactId>
        <version>0.1.0</version>
    </parent>

    <artifactId>graph-model</artifactId>
    <name>Skills Graph - Data Model</name>

    <dependencies>
        <dependency>
            <groupId>com.fasterxml.jackson.core</groupId>
            <artifactId>jackson-databind</artifactId>
        </dependency>
        <dependency>
            <groupId>com.fasterxml.jackson.dataformat</groupId>
            <artifactId>jackson-dataformat-yaml</artifactId>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 8: 验证模型编译**
Run: `mvn compile -pl graph-model -am 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 9: 提交**
Run: `cd /Users/cc11001100/github/android-reverse-hub/android-skills-graph && git add -A && git commit -m "feat(model): replace APK nodes/edges with skill knowledge graph model"`


---

### Task 3: 存储层 — GraphStore 接口和 GraphRepository 改造

**Depends on:** Task 2
**Files:**
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java` — 保留通用方法，替换 APK 方法为 Skill 方法
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java` — 重写 APK 特定查询
- Modify: `graph-store/pom.xml` — 更新依赖
- Delete: `graph-store/src/.../analyzers/` — 所有 APK 分析器类

- [ ] **Step 1: 删除 APK 分析器类**

```bash
cd /Users/cc11001100/github/android-reverse-hub/android-skills-graph
find graph-store/src -name "*.java" -path "*/analyzers/*" -delete
find graph-store/src -name "*.java" -path "*/analysis/*" -delete
```

- [ ] **Step 2: 修改 GraphStore 接口 — 保留通用图操作，替换 APK 分析为 Skill 分析**

```java
// graph-store/src/main/java/com/codegraph/store/GraphStore.java
package com.codegraph.store;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface GraphStore {

    // --- Generic graph operations (kept from code-graph) ---

    Map<String, Object> getStats(String projectId);

    Map<String, Object> findNodesPaged(String type, String layer, String search,
                                        String projectId, int limit, int offset);

    Optional<Map<String, Object>> findNodeById(String id);

    Map<String, Object> findNeighbors(String nodeId, int depth);

    Map<String, Object> findShortestPath(String sourceId, String targetId, String projectId);

    Map<String, Object> findCallChain(String startNodeId, int maxDepth,
                                       List<String> edgeTypes, String projectId);

    Map<String, Object> findCallers(String nodeId, int maxDepth,
                                     List<String> edgeTypes, String projectId);

    Map<String, Object> findReachabilityPaths(String sourceId, String targetId,
                                               int maxDepth, String projectId);

    Map<String, Object> findFullGraph(int nodeLimit, String projectId);

    void clearAll();

    List<Map<String, Object>> searchNodes(String query, int limit, String projectId);

    Map<String, Object> searchStrings(String query, int limit, String projectId);

    Map<String, Object> findMethodPatterns(String patternType, String projectId, int limit);

    Map<String, Object> exportGraph(String format, String projectId, int limit);

    boolean renameNode(String nodeId, String displayName);

    boolean annotateNode(String nodeId, String key, String value);

    Map<String, Object> batchQuery(List<Map<String, Object>> queries, String projectId);

    // --- Skill-specific operations (replaces APK analysis) ---

    Map<String, Object> findSkillDependencies(String skillId, int maxDepth, String projectId);

    Map<String, Object> findSkillConflicts(String skillId, String projectId);

    Map<String, Object> findSkillComplements(String skillId, String projectId);

    Map<String, Object> analyzeSkillCoverage(String projectId);

    Map<String, Object> findSkillsByCategory(String category, String projectId, int limit);

    Map<String, Object> findSkillImpact(String skillId, String projectId);

    Map<String, Object> findSkillSubstitutes(String skillId, String projectId);

    Map<String, Object> analyzeSkillGraph(String projectId);
}
```

- [ ] **Step 3: 修改 GraphRepository — 保留通用查询实现，添加 Skill 特定方法**

保留 `GraphRepository` 中的以下通用方法实现：`getStats`, `findNodesPaged`, `findNodeById`, `findNeighbors`, `findShortestPath`, `findCallChain`, `findCallers`, `findReachabilityPaths`, `findFullGraph`, `clearAll`, `searchNodes`, `searchStrings`, `findMethodPatterns`, `exportGraph`, `renameNode`, `annotateNode`, `batchQuery`, 以及项目 CRUD 方法（`createProject`, `listProjects`, `getProject`, `deleteProject`, `importNodes`, `importEdges`）。

删除所有 APK 分析方法实现，替换为以下 Skill 特定方法：

```java
// 在 GraphRepository.java 中添加的 Skill 特定方法

@Override
public Map<String, Object> findSkillDependencies(String skillId, int maxDepth, String projectId) {
    String cypher = """
        MATCH path = (s:CodeNode {id: $skillId})-[:RELATED*1..%d {type: 'DEPENDS_ON'}]->(dep:CodeNode)
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        RETURN nodes(path) as nodes, relationships(path) as edges
        """.formatted(maxDepth);
    // 执行查询并构建结果 Map
    return executePathQuery(cypher, Map.of("skillId", skillId, "projectId", projectId));
}

@Override
public Map<String, Object> findSkillConflicts(String skillId, String projectId) {
    String cypher = """
        MATCH (s:CodeNode {id: $skillId})-[:RELATED {type: 'CONFLICTS_WITH'}]-(c:CodeNode)
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        RETURN c
        """;
    return executeNodeListQuery(cypher, Map.of("skillId", skillId, "projectId", projectId));
}

@Override
public Map<String, Object> findSkillComplements(String skillId, String projectId) {
    String cypher = """
        MATCH (s:CodeNode {id: $skillId})-[:RELATED {type: 'COMPLEMENTS'}]-(c:CodeNode)
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        RETURN c
        """;
    return executeNodeListQuery(cypher, Map.of("skillId", skillId, "projectId", projectId));
}

@Override
public Map<String, Object> analyzeSkillCoverage(String projectId) {
    String cypher = """
        MATCH (s:CodeNode {type: 'Skill'})
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        OPTIONAL MATCH (s)-[:RELATED {type: 'DEPENDS_ON'}]->(dep:CodeNode)
        OPTIONAL MATCH (s)-[:RELATED {type: 'COMPLEMENTS'}]->(comp:CodeNode)
        RETURN s.name as skill, s.category as category,
               count(DISTINCT dep) as dependencyCount,
               count(DISTINCT comp) as complementCount
        ORDER BY dependencyCount DESC
        """;
    return executeAnalysisQuery(cypher, Map.of("projectId", projectId));
}

@Override
public Map<String, Object> findSkillsByCategory(String category, String projectId, int limit) {
    String cypher = """
        MATCH (s:CodeNode {type: 'Skill', category: $category})
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        RETURN s LIMIT $limit
        """;
    return executeNodeListQuery(cypher, Map.of("category", category, "projectId", projectId, "limit", limit));
}

@Override
public Map<String, Object> findSkillImpact(String skillId, String projectId) {
    String cypher = """
        MATCH (s:CodeNode {id: $skillId})-[:RELATED*1..5]-(affected:CodeNode)
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        RETURN DISTINCT affected.type as type, count(affected) as count
        ORDER BY count DESC
        """;
    return executeAnalysisQuery(cypher, Map.of("skillId", skillId, "projectId", projectId));
}

@Override
public Map<String, Object> findSkillSubstitutes(String skillId, String projectId) {
    String cypher = """
        MATCH (s:CodeNode {id: $skillId})-[:RELATED {type: 'EXTENDS'}]-(parent:CodeNode)
        WHERE ($projectId IS NULL OR s.projectId = $projectId)
        MATCH (other:CodeNode)-[:RELATED {type: 'EXTENDS'}]-(parent)
        WHERE other.id <> $skillId
        RETURN DISTINCT other
        """;
    return executeNodeListQuery(cypher, Map.of("skillId", skillId, "projectId", projectId));
}

@Override
public Map<String, Object> analyzeSkillGraph(String projectId) {
    String cypher = """
        MATCH (n:CodeNode)
        WHERE ($projectId IS NULL OR n.projectId = $projectId)
        RETURN labels(n) as labels, count(n) as count
        ORDER BY count DESC
        """;
    return executeAnalysisQuery(cypher, Map.of("projectId", projectId));
}
```

- [ ] **Step 4: 修改 graph-store/pom.xml — 更新依赖**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>com.skillsgraph</groupId>
        <artifactId>skills-graph</artifactId>
        <version>0.1.0</version>
    </parent>

    <artifactId>graph-store</artifactId>
    <name>Skills Graph - Graph Store</name>

    <dependencies>
        <dependency>
            <groupId>com.skillsgraph</groupId>
            <artifactId>graph-model</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.neo4j.driver</groupId>
            <artifactId>neo4j-java-driver</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>org.slf4j</groupId>
            <artifactId>slf4j-api</artifactId>
        </dependency>
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.slf4j</groupId>
            <artifactId>slf4j-simple</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 5: 验证存储层编译**
Run: `mvn compile -pl graph-store -am 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: 提交**
Run: `git add -A && git commit -m "feat(store): replace APK analyzers with skill graph queries"`


---

### Task 4: Skill Importer 模块 — JSON/YAML 技能定义导入

**Depends on:** Task 2
**Files:**
- Create: `skill-importer/pom.xml`
- Create: `skill-importer/src/main/java/com/skillsgraph/importer/SkillImporter.java`
- Create: `skill-importer/src/main/java/com/skillsgraph/importer/SkillDefinition.java`
- Create: `skill-importer/src/main/java/com/skillsgraph/importer/SkillSchemaValidator.java`
- Create: `skill-importer/src/test/java/com/skillsgraph/importer/SkillImporterTest.java`
- Create: `skill-importer/src/test/resources/sample-skills.json`
- Create: `skill-importer/src/test/resources/sample-skills.yaml`

- [ ] **Step 1: 创建 skill-importer/pom.xml**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>com.skillsgraph</groupId>
        <artifactId>skills-graph</artifactId>
        <version>0.1.0</version>
    </parent>

    <artifactId>skill-importer</artifactId>
    <name>Skills Graph - Skill Importer</name>

    <dependencies>
        <dependency>
            <groupId>com.skillsgraph</groupId>
            <artifactId>graph-model</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>com.fasterxml.jackson.core</groupId>
            <artifactId>jackson-databind</artifactId>
        </dependency>
        <dependency>
            <groupId>com.fasterxml.jackson.dataformat</groupId>
            <artifactId>jackson-dataformat-yaml</artifactId>
        </dependency>
        <dependency>
            <groupId>org.slf4j</groupId>
            <artifactId>slf4j-api</artifactId>
        </dependency>
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.slf4j</groupId>
            <artifactId>slf4j-simple</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 2: 创建 SkillDefinition — 技能定义的 Java 数据结构**

```java
// skill-importer/src/main/java/com/skillsgraph/importer/SkillDefinition.java
package com.skillsgraph.importer;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

public record SkillDefinition(
    String id,
    String name,
    String description,
    String category,
    String version,
    @JsonProperty("trigger_pattern") String triggerPattern,
    String author,
    List<String> capabilities,
    List<ParamDefinition> parameters,
    List<RelationDefinition> relations
) {}

record ParamDefinition(
    String name,
    String type,
    boolean required,
    @JsonProperty("default_value") String defaultValue,
    String description
) {}

record RelationDefinition(
    String type,
    String target,
    String description,
    String strength
) {}
```

- [ ] **Step 3: 创建 SkillSchemaValidator — 验证技能定义的完整性**

```java
// skill-importer/src/main/java/com/skillsgraph/importer/SkillSchemaValidator.java
package com.skillsgraph.importer;

import java.util.ArrayList;
import java.util.List;

public class SkillSchemaValidator {

    public static List<String> validate(SkillDefinition def) {
        List<String> errors = new ArrayList<>();
        if (def.id() == null || def.id().isBlank()) {
            errors.add("Skill id is required");
        }
        if (def.name() == null || def.name().isBlank()) {
            errors.add("Skill name is required");
        }
        if (def.category() == null || def.category().isBlank()) {
            errors.add("Skill category is required");
        }
        if (def.relations() != null) {
            for (RelationDefinition rel : def.relations()) {
                if (rel.type() == null || rel.type().isBlank()) {
                    errors.add("Relation type is required for relation in skill: " + def.id());
                }
                if (rel.target() == null || rel.target().isBlank()) {
                    errors.add("Relation target is required for relation in skill: " + def.id());
                }
            }
        }
        return errors;
    }
}
```

- [ ] **Step 4: 创建 SkillImporter — 核心导入引擎，解析 JSON/YAML 并构建 SkillGraph**

```java
// skill-importer/src/main/java/com/skillsgraph/importer/SkillImporter.java
package com.skillsgraph.importer;

import com.codegraph.model.BaseEdge;
import com.codegraph.model.BaseNode;
import com.codegraph.model.SkillGraph;
import com.codegraph.model.edges.SkillRelationEdge;
import com.codegraph.model.nodes.CategoryNode;
import com.codegraph.model.nodes.ParameterNode;
import com.codegraph.model.nodes.SkillNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class SkillImporter {

    private final ObjectMapper jsonMapper = new ObjectMapper();
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory());

    public SkillGraph importFromFile(File file) throws IOException {
        List<SkillDefinition> definitions = parseFile(file);
        return buildGraph(definitions, file.getName());
    }

    public SkillGraph importFromFile(File file, String projectId) throws IOException {
        List<SkillDefinition> definitions = parseFile(file);
        return buildGraph(definitions, projectId);
    }

    private List<SkillDefinition> parseFile(File file) throws IOException {
        String name = file.getName().toLowerCase();
        ObjectMapper mapper = name.endsWith(".yaml") || name.endsWith(".yml") ? yamlMapper : jsonMapper;
        return mapper.readValue(file,
            mapper.getTypeFactory().constructCollectionType(List.class, SkillDefinition.class));
    }

    private SkillGraph buildGraph(List<SkillDefinition> definitions, String projectName) {
        List<BaseNode> nodes = new ArrayList<>();
        List<BaseEdge> edges = new ArrayList<>();
        Map<String, String> categoryCache = new LinkedHashMap<>();

        for (SkillDefinition def : definitions) {
            List<String> errors = SkillSchemaValidator.validate(def);
            if (!errors.isEmpty()) {
                throw new IllegalArgumentException(
                    "Invalid skill definition '" + def.id() + "': " + String.join(", ", errors));
            }

            List<String> paramNames = def.parameters() != null
                ? def.parameters().stream().map(ParamDefinition::name).toList()
                : List.of();

            SkillNode skillNode = new SkillNode(
                "Skill:skill:" + def.id(),
                def.name(),
                def.description(),
                def.category(),
                def.version() != null ? def.version() : "1.0.0",
                paramNames,
                def.capabilities() != null ? def.capabilities() : List.of(),
                def.triggerPattern(),
                def.author()
            );
            nodes.add(skillNode);

            if (def.category() != null && !categoryCache.containsKey(def.category())) {
                CategoryNode catNode = new CategoryNode(
                    "Category:skill:" + def.category(),
                    def.category(),
                    def.category() + " skills",
                    null
                );
                nodes.add(catNode);
                categoryCache.put(def.category(), catNode.getId());
                edges.add(new SkillRelationEdge("BELONGS_TO", skillNode.getId(), catNode.getId(), null, null));
            } else if (def.category() != null) {
                edges.add(new SkillRelationEdge("BELONGS_TO", skillNode.getId(),
                    categoryCache.get(def.category()), null, null));
            }

            if (def.parameters() != null) {
                for (ParamDefinition param : def.parameters()) {
                    ParameterNode paramNode = new ParameterNode(
                        "Parameter:skill:" + def.id() + ":" + param.name(),
                        param.name(),
                        param.type() != null ? param.type() : "string",
                        param.required(),
                        param.defaultValue(),
                        param.description()
                    );
                    nodes.add(paramNode);
                    edges.add(new SkillRelationEdge("REQUIRES_PARAM", skillNode.getId(),
                        paramNode.getId(), param.description(), null));
                }
            }

            if (def.relations() != null) {
                for (RelationDefinition rel : def.relations()) {
                    String targetId = rel.target().contains(":")
                        ? rel.target()
                        : "Skill:skill:" + rel.target();
                    edges.add(new SkillRelationEdge(
                        rel.type(),
                        skillNode.getId(),
                        targetId,
                        rel.description(),
                        rel.strength()
                    ));
                }
            }
        }

        return new SkillGraph(projectName, nodes, edges,
            java.time.Instant.now().toString());
    }
}
```

- [ ] **Step 5: 创建测试用的 sample-skills.json**

```json
[
  {
    "id": "apkpure-search",
    "name": "APKPure Search",
    "description": "Search Android apps on APKPure store",
    "category": "app-search",
    "version": "1.0.0",
    "trigger_pattern": "search.*apkpure|apkpure.*search",
    "author": "android-security-engineer",
    "capabilities": ["search", "app-info"],
    "parameters": [
      {
        "name": "query",
        "type": "string",
        "required": true,
        "description": "Search query keyword"
      },
      {
        "name": "limit",
        "type": "number",
        "required": false,
        "default_value": "10",
        "description": "Max results to return"
      }
    ],
    "relations": [
      {
        "type": "DEPENDS_ON",
        "target": "web-fetch",
        "description": "Needs web fetching capability",
        "strength": "required"
      },
      {
        "type": "COMPLEMENTS",
        "target": "apk-analyzer",
        "description": "Search results feed into analysis"
      }
    ]
  },
  {
    "id": "apk-analyzer",
    "name": "APK Analyzer",
    "description": "Analyze Android APK files for security insights",
    "category": "apk-analysis",
    "version": "2.0.0",
    "capabilities": ["static-analysis", "manifest-parse"],
    "parameters": [
      {
        "name": "apk_path",
        "type": "string",
        "required": true,
        "description": "Path to APK file"
      }
    ],
    "relations": [
      {
        "type": "DEPENDS_ON",
        "target": "code-graph",
        "description": "Uses code graph for call chain analysis",
        "strength": "required"
      }
    ]
  },
  {
    "id": "web-fetch",
    "name": "Web Fetch",
    "description": "Fetch web content from URLs",
    "category": "network",
    "capabilities": ["http-get", "http-post"],
    "relations": []
  },
  {
    "id": "code-graph",
    "name": "Code Graph",
    "description": "Code knowledge graph for reverse engineering",
    "category": "code-analysis",
    "capabilities": ["graph-query", "call-chain", "neo4j"],
    "relations": [
      {
        "type": "CONFLICTS_WITH",
        "target": "static-analyzer",
        "description": "Overlapping functionality in code analysis"
      }
    ]
  }
]
```

- [ ] **Step 6: 创建 SkillImporterTest — 单元测试**

```java
// skill-importer/src/test/java/com/skillsgraph/importer/SkillImporterTest.java
package com.skillsgraph.importer;

import com.codegraph.model.SkillGraph;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

class SkillImporterTest {

    private final SkillImporter importer = new SkillImporter();

    @Test
    void importFromJson_parsesSkillsAndBuildsGraph() throws Exception {
        File jsonFile = new File("src/test/resources/sample-skills.json");
        SkillGraph graph = importer.importFromFile(jsonFile);

        assertNotNull(graph);
        assertEquals("sample-skills.json", graph.projectName());
        assertFalse(graph.nodes().isEmpty(), "Should have nodes");
        assertFalse(graph.edges().isEmpty(), "Should have edges");

        long skillCount = graph.nodes().stream()
            .filter(n -> "Skill".equals(n.getType())).count();
        assertEquals(4, skillCount, "Should have 4 skill nodes");
    }

    @Test
    void importFromJson_createsCategoryNodes() throws Exception {
        File jsonFile = new File("src/test/resources/sample-skills.json");
        SkillGraph graph = importer.importFromFile(jsonFile);

        long categoryCount = graph.nodes().stream()
            .filter(n -> "Category".equals(n.getType())).count();
        assertTrue(categoryCount >= 3, "Should have at least 3 category nodes");
    }

    @Test
    void importFromJson_createsParameterNodes() throws Exception {
        File jsonFile = new File("src/test/resources/sample-skills.json");
        SkillGraph graph = importer.importFromFile(jsonFile);

        long paramCount = graph.nodes().stream()
            .filter(n -> "Parameter".equals(n.getType())).count();
        assertTrue(paramCount >= 3, "Should have at least 3 parameter nodes");
    }

    @Test
    void importFromJson_createsRelationEdges() throws Exception {
        File jsonFile = new File("src/test/resources/sample-skills.json");
        SkillGraph graph = importer.importFromFile(jsonFile);

        long dependsOnCount = graph.edges().stream()
            .filter(e -> "DEPENDS_ON".equals(e.getType())).count();
        assertTrue(dependsOnCount >= 2, "Should have at least 2 DEPENDS_ON edges");
    }

    @Test
    void importFromJson_validatesSchema_missingIdThrows() throws Exception {
        String invalidJson = "[{\"name\": \"No ID Skill\"}]";
        File tempFile = File.createTempFile("invalid", ".json");
        tempFile.deleteOnExit();
        java.nio.file.Files.writeString(tempFile.toPath(), invalidJson);

        assertThrows(IllegalArgumentException.class, () -> importer.importFromFile(tempFile));
    }
}
```

- [ ] **Step 7: 验证 Skill Importer**
Run: `mvn test -pl skill-importer -am 2>&1 | tail -10`
Expected:
  - Exit code: 0
  - Output contains: "Tests run:" and does NOT contain: "FAIL"

- [ ] **Step 8: 提交**
Run: `git add -A && git commit -m "feat(importer): add JSON/YAML skill definition importer with validation"`


---

### Task 5: API 层 — REST Controller 改造

**Depends on:** Task 3, Task 4
**Files:**
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java` — 保留通用端点，替换 APK 端点为 Skill 端点
- Create: `web-server/src/main/java/com/codegraph/web/controller/SkillController.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/ProjectController.java` — 保留
- Modify: `web-server/pom.xml` — 更新依赖
- Modify: `web-server/src/main/resources/application.yml` — 更新配置

- [ ] **Step 1: 修改 web-server/pom.xml — 更新依赖**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>com.skillsgraph</groupId>
        <artifactId>skills-graph</artifactId>
        <version>0.1.0</version>
    </parent>

    <artifactId>web-server</artifactId>
    <name>Skills Graph - Web Server</name>

    <dependencies>
        <dependency>
            <groupId>com.skillsgraph</groupId>
            <artifactId>graph-model</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>com.skillsgraph</groupId>
            <artifactId>graph-store</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>com.skillsgraph</groupId>
            <artifactId>skill-importer</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.neo4j.driver</groupId>
            <artifactId>neo4j-java-driver</artifactId>
        </dependency>
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <version>${spring-boot.version}</version>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 2: 创建 SkillController — 技能导入和技能专属查询端点**

```java
// web-server/src/main/java/com/codegraph/web/controller/SkillController.java
package com.codegraph.web.controller;

import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.skillsgraph.importer.SkillImporter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/skills")
@Tag(name = "Skills", description = "Skill knowledge graph operations")
@Validated
public class SkillController {

    private final GraphStore repository;
    private final SkillImporter importer;

    public SkillController(GraphStore repository, SkillImporter importer) {
        this.repository = repository;
        this.importer = importer;
    }

    @PostMapping("/import")
    @Operation(summary = "Import skill definitions from JSON/YAML file")
    public ResponseEntity<ApiResponse<Map<String, Object>>> importSkills(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String projectId) throws Exception {

        Path tempFile = Files.createTempFile("skills-import-", file.getOriginalFilename());
        file.transferTo(tempFile);

        try {
            SkillGraph graph = projectId != null
                ? importer.importFromFile(tempFile.toFile(), projectId)
                : importer.importFromFile(tempFile.toFile());

            Map<String, Object> nodeResult = repository.importNodes(
                graph.nodes().stream().map(n -> n.toProperties()).toList(), projectId);
            Map<String, Object> edgeResult = repository.importEdges(
                graph.edges().stream().map(e -> e.toProperties()).toList(), projectId);

            Map<String, Object> result = Map.of(
                "projectName", graph.projectName(),
                "nodeCount", graph.nodes().size(),
                "edgeCount", graph.edges().size(),
                "importedAt", graph.importedAt()
            );

            return ResponseEntity.ok(ApiResponse.success("Skills imported successfully", result));
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    @GetMapping("/{skillId}/dependencies")
    @Operation(summary = "Find skill dependencies")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDependencies(
            @PathVariable String skillId,
            @RequestParam(defaultValue = "3") @Min(1) int maxDepth,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Dependencies found",
            repository.findSkillDependencies(skillId, maxDepth, projectId)));
    }

    @GetMapping("/{skillId}/conflicts")
    @Operation(summary = "Find skills that conflict with this skill")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConflicts(
            @PathVariable String skillId,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Conflicts found",
            repository.findSkillConflicts(skillId, projectId)));
    }

    @GetMapping("/{skillId}/complements")
    @Operation(summary = "Find skills that complement this skill")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getComplements(
            @PathVariable String skillId,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Complements found",
            repository.findSkillComplements(skillId, projectId)));
    }

    @GetMapping("/coverage")
    @Operation(summary = "Analyze skill coverage across the graph")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCoverage(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Coverage analysis complete",
            repository.analyzeSkillCoverage(projectId)));
    }

    @GetMapping("/category/{category}")
    @Operation(summary = "Find skills by category")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getByCategory(
            @PathVariable String category,
            @RequestParam(defaultValue = "50") @Min(1) int limit,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Skills found",
            repository.findSkillsByCategory(category, projectId, limit)));
    }

    @GetMapping("/{skillId}/impact")
    @Operation(summary = "Analyze impact radius of a skill")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getImpact(
            @PathVariable String skillId,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Impact analysis complete",
            repository.findSkillImpact(skillId, projectId)));
    }

    @GetMapping("/{skillId}/substitutes")
    @Operation(summary = "Find substitute skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSubstitutes(
            @PathVariable String skillId,
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Substitutes found",
            repository.findSkillSubstitutes(skillId, projectId)));
    }

    @GetMapping("/analysis")
    @Operation(summary = "Full skill graph analysis")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeGraph(
            @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.success("Analysis complete",
            repository.analyzeSkillGraph(projectId)));
    }
}
```

- [ ] **Step 3: 修改 GraphController — 保留通用端点，移除 APK 端点**

在 GraphController.java 中：
- 保留：`/health`, `/stats`, `/nodes`, `/nodes/detail`, `/nodes/neighbors`, `/search`, `/nodes/path`, `/nodes/callchain`, `/nodes/callers`, `/nodes/scope`, `/nodes/reachability`, `/strings`, `/patterns/{pattern}`, `/batch`, `/export`, `/nodes/rename`, `/nodes/annotate`, `/full`
- 删除：所有 APK 特定端点（`/security/assessment`, `/chain/permissions`, `/entrypoints`, `/frameworks` 等）
- 删除：对 APK 分析方法的引用

- [ ] **Step 4: 修改 application.yml — 更新配置**

```yaml
server:
  port: 43230

spring:
  servlet:
    multipart:
      max-file-size: 50MB
      max-request-size: 50MB

neo4j:
  uri: ${NEO4J_URI:bolt://localhost:7687}
  user: ${NEO4J_USER:neo4j}
  password: ${NEO4J_PASSWORD:password}

skillsgraph:
  upload-dir: ${SKILLSGRAPH_UPLOAD_DIR:/tmp/skills-uploads}

cors:
  origins: ${CORS_ORIGINS:http://localhost:43231}
```

- [ ] **Step 5: 验证后端编译**
Run: `mvn compile -pl web-server -am 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: 提交**
Run: `git add -A && git commit -m "feat(api): add SkillController and remove APK-specific endpoints"`


---

### Task 6: MCP Server 改造 — Skill 工具集

**Depends on:** Task 5
**Files:**
- Modify: `mcp-server/src/index.ts` — 替换 APK 工具为 Skill 工具
- Modify: `mcp-server/package.json` — 更新项目信息

- [ ] **Step 1: 修改 mcp-server/package.json — 更新项目标识**

```json
{
  "name": "skills-graph-mcp-server",
  "version": "1.0.0",
  "description": "MCP Server for Skills Graph - AI skill knowledge graph",
  "type": "module",
  "main": "dist/index.js",
  "bin": {
    "skills-graph-mcp": "dist/index.js"
  },
  "scripts": {
    "build": "tsc",
    "dev": "tsc --watch",
    "start": "node dist/index.js",
    "test": "vitest run"
  },
  "dependencies": {
    "@modelcontextprotocol/sdk": "^1.12.1",
    "zod": "^3.24.0"
  },
  "devDependencies": {
    "@types/node": "^22.10.0",
    "typescript": "^5.6.3",
    "vitest": "^2.1.8"
  }
}
```

- [ ] **Step 2: 重写 mcp-server/src/index.ts — 替换为 Skill 工具集**

```typescript
// mcp-server/src/index.ts
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";

const API_BASE = process.env.SKILLS_GRAPH_API_URL || "http://localhost:43230/api/v1";

async function callAPI(path: string, params?: Record<string, unknown>) {
  const url = new URL(`${API_BASE}${path}`);
  if (params) {
    for (const [k, v] of Object.entries(params)) {
      if (v !== undefined && v !== null) {
        url.searchParams.set(k, Array.isArray(v) ? v.join(",") : String(v));
      }
    }
  }
  const res = await fetch(url.toString());
  return res.json();
}

async function postAPI(path: string, body?: Record<string, unknown>) {
  const res = await fetch(`${API_BASE}${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
  return res.json();
}

function textResult(data: unknown) {
  return { content: [{ type: "text" as const, text: JSON.stringify(data, null, 2) }] };
}

const server = new McpServer({ name: "skills-graph", version: "1.0.0" });

// --- Generic graph tools (kept from code-graph) ---

server.tool("search_nodes", "Search nodes by name or ID", {
  query: z.string().describe("Search query"),
  limit: z.number().optional().default(20).describe("Max results"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/search", params)));

server.tool("trace_callchain", "Trace forward call/dependency chain from a node", {
  nodeId: z.string().describe("Starting node ID"),
  maxDepth: z.number().optional().default(3).describe("Max traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/nodes/callchain", params)));

server.tool("find_callers", "Find nodes that call/depend on a given node (reverse chain)", {
  nodeId: z.string().describe("Target node ID"),
  maxDepth: z.number().optional().default(3).describe("Max traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/nodes/callers", params)));

server.tool("get_scope", "Get node profile with incoming/outgoing relationships", {
  nodeId: z.string().describe("Node ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/nodes/scope", params)));

server.tool("find_path", "Find shortest path between two nodes", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/nodes/path", params)));

server.tool("analyze_reachability", "Analyze reachability between two nodes", {
  sourceId: z.string().describe("Source node ID"),
  targetId: z.string().describe("Target node ID"),
  maxDepth: z.number().optional().default(5).describe("Max depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/nodes/reachability", params)));

server.tool("batch_query", "Execute multiple queries in one request", {
  queries: z.array(z.object({ type: z.string(), params: z.record(z.unknown()) })).describe("Batch queries"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await postAPI("/graph/batch", params)));

server.tool("get_graph_stats", "Get graph statistics (node/edge counts, type distribution)", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/stats", params)));

server.tool("find_neighbors", "Find neighbors of a node within given depth", {
  nodeId: z.string().describe("Node ID"),
  depth: z.number().optional().default(1).describe("Traversal depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/graph/nodes/neighbors", params)));

server.tool("compare_projects", "Compare two projects for differences", {
  projectId1: z.string().describe("First project ID"),
  projectId2: z.string().describe("Second project ID"),
}, async (params) => textResult(await callAPI("/graph/diff", params)));

// --- Skill-specific tools ---

server.tool("find_skill_dependencies", "Find all skills that a given skill depends on", {
  skillId: z.string().describe("Skill node ID or short ID"),
  maxDepth: z.number().optional().default(3).describe("Max dependency depth"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI(`/skills/${params.skillId}/dependencies`, params)));

server.tool("find_skill_conflicts", "Find skills that conflict with a given skill", {
  skillId: z.string().describe("Skill node ID or short ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI(`/skills/${params.skillId}/conflicts`, params)));

server.tool("find_skill_complements", "Find skills that complement a given skill", {
  skillId: z.string().describe("Skill node ID or short ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI(`/skills/${params.skillId}/complements`, params)));

server.tool("analyze_skill_coverage", "Analyze skill coverage and dependency distribution", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/skills/coverage", params)));

server.tool("find_skills_by_category", "Find all skills in a given category", {
  category: z.string().describe("Category name"),
  limit: z.number().optional().default(50).describe("Max results"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI(`/skills/category/${params.category}`, params)));

server.tool("analyze_skill_impact", "Analyze the impact radius of removing or changing a skill", {
  skillId: z.string().describe("Skill node ID or short ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI(`/skills/${params.skillId}/impact`, params)));

server.tool("find_skill_substitutes", "Find skills that can substitute a given skill (shared parent)", {
  skillId: z.string().describe("Skill node ID or short ID"),
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI(`/skills/${params.skillId}/substitutes`, params)));

server.tool("analyze_skill_graph", "Full skill graph analysis (type distribution, connectivity)", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => textResult(await callAPI("/skills/analysis", params)));

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
}

main().catch(console.error);
```

- [ ] **Step 3: 验证 MCP Server 构建**
Run: `cd mcp-server && npm install && npm run build 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - No TypeScript errors

- [ ] **Step 4: 提交**
Run: `git add -A && git commit -m "feat(mcp): replace APK tools with skill knowledge graph tools"`


---

### Task 7: 前端改造 — Skill 知识图谱可视化

**Depends on:** Task 5
**Files:**
- Modify: `frontend/src/services/api.ts` — 替换 APK API 为 Skill API
- Modify: `frontend/src/types/index.ts` — 替换 APK 类型为 Skill 类型
- Modify: `frontend/src/components/GraphChart.tsx` — 替换 APK 硬编码为 Skill 配置
- Create: `frontend/src/pages/SkillImport.tsx` — 技能导入页面
- Create: `frontend/src/pages/SkillExplorer.tsx` — 技能浏览和搜索页面
- Create: `frontend/src/pages/SkillDependencyView.tsx` — 技能依赖关系可视化
- Create: `frontend/src/pages/SkillCoverageReport.tsx` — 技能覆盖度报告
- Modify: `frontend/src/App.tsx` — 更新路由
- Modify: `frontend/src/pages/Dashboard.tsx` — 适配 Skill 数据

- [ ] **Step 1: 修改 frontend/src/types/index.ts — 替换 APK 类型为 Skill 类型**

保留通用类型：`GraphStats`, `GraphNode`, `GraphEdge`, `NeighborResult`, `ApiResponse<T>`, `PagedNodesResult`, `ExportResult`, `BatchQueryItem`, `BatchResult`, `ViewMode`

替换 APK 类型为：

```typescript
// frontend/src/types/index.ts — 新增 Skill 类型

export interface SkillNode {
  id: string;
  name: string;
  description: string;
  category: string;
  version: string;
  parameters: string[];
  capabilities: string[];
  triggerPattern?: string;
  author?: string;
}

export interface CategoryNode {
  id: string;
  name: string;
  description: string;
  parentCategory?: string;
}

export interface ToolNode {
  id: string;
  name: string;
  description: string;
  toolType: string;
}

export interface ConceptNode {
  id: string;
  name: string;
  description: string;
  domain: string;
}

export interface ParameterNode {
  id: string;
  name: string;
  paramType: string;
  required: boolean;
  defaultValue?: string;
  description?: string;
}

export type SkillEdgeType =
  | 'DEPENDS_ON'
  | 'CONFLICTS_WITH'
  | 'COMPLEMENTS'
  | 'EXTENDS'
  | 'USES_TOOL'
  | 'BELONGS_TO'
  | 'IMPLEMENTS'
  | 'REQUIRES_PARAM';

export interface SkillCoverage {
  skill: string;
  category: string;
  dependencyCount: number;
  complementCount: number;
}

export interface SkillImpact {
  type: string;
  count: number;
}

export interface Project {
  id: string;
  name: string;
  description?: string;
  createdAt: string;
  nodeCount: number;
  edgeCount: number;
}
```

- [ ] **Step 2: 修改 frontend/src/services/api.ts — 替换 APK API 为 Skill API**

保留通用 API 函数：`getGraphStats`, `findNodesPaged`, `getNode`, `getNeighbors`, `searchNodes`, `getFullGraph`, `findPath`, `getCallChain`, `getCallers`, `getNodeScope`, `getReachability`, `batchQuery`, `searchStrings`, `findMethodPatterns`, `exportGraph`, `renameNode`, `annotateNode`, `listProjects`, `createProject`, `getProject`, `deleteProject`

替换 APK API 函数为：

```typescript
// frontend/src/services/api.ts — Skill API 函数

export async function importSkills(file: File, projectId?: string) {
  const formData = new FormData();
  formData.append('file', file);
  if (projectId) formData.append('projectId', projectId);
  const res = await api.post<ApiResponse<Map<string, unknown>>>('/skills/import', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  return res.data.data;
}

export async function getSkillDependencies(skillId: string, maxDepth = 3, projectId?: string) {
  const res = await api.get<ApiResponse<Map<string, unknown>>>(`/skills/${skillId}/dependencies`, {
    params: { maxDepth, projectId },
  });
  return res.data.data;
}

export async function getSkillConflicts(skillId: string, projectId?: string) {
  const res = await api.get<ApiResponse<Map<string, unknown>>>(`/skills/${skillId}/conflicts`, {
    params: { projectId },
  });
  return res.data.data;
}

export async function getSkillComplements(skillId: string, projectId?: string) {
  const res = await api.get<ApiResponse<Map<string, unknown>>>(`/skills/${skillId}/complements`, {
    params: { projectId },
  });
  return res.data.data;
}

export async function getSkillCoverage(projectId?: string) {
  const res = await api.get<ApiResponse<SkillCoverage[]>>('/skills/coverage', {
    params: { projectId },
  });
  return res.data.data;
}

export async function getSkillsByCategory(category: string, limit = 50, projectId?: string) {
  const res = await api.get<ApiResponse<Map<string, unknown>>>(`/skills/category/${category}`, {
    params: { limit, projectId },
  });
  return res.data.data;
}

export async function getSkillImpact(skillId: string, projectId?: string) {
  const res = await api.get<ApiResponse<SkillImpact[]>>(`/skills/${skillId}/impact`, {
    params: { projectId },
  });
  return res.data.data;
}

export async function getSkillSubstitutes(skillId: string, projectId?: string) {
  const res = await api.get<ApiResponse<Map<string, unknown>>>(`/skills/${skillId}/substitutes`, {
    params: { projectId },
  });
  return res.data.data;
}

export async function analyzeSkillGraph(projectId?: string) {
  const res = await api.get<ApiResponse<Map<string, unknown>>>('/skills/analysis', {
    params: { projectId },
  });
  return res.data.data;
}
```

- [ ] **Step 3: 修改 GraphChart.tsx — 替换 APK 硬编码为 Skill 配置驱动**

将 APK 硬编码的 `layerColors`、`typeConfig`、`edgeColors`、`fmtType`、`getNodeSummary` 替换为 Skill 配置：

```typescript
// 替换 GraphChart.tsx 中的 APK 配置

const layerColors: Record<string, string> = {
  skill: '#1890ff',
};

const typeConfig: Record<string, { color: string; icon: string }> = {
  Skill: { color: '#1890ff', icon: '🔧' },
  Category: { color: '#52c41a', icon: '📂' },
  Tool: { color: '#722ed1', icon: '⚡' },
  Concept: { color: '#fa8c16', icon: '💡' },
  Parameter: { color: '#eb2f96', icon: '📝' },
};

const edgeColors: Record<string, string> = {
  DEPENDS_ON: '#ff4d4f',
  CONFLICTS_WITH: '#ff7a45',
  COMPLEMENTS: '#52c41a',
  EXTENDS: '#1890ff',
  USES_TOOL: '#722ed1',
  BELONGS_TO: '#fa8c16',
  IMPLEMENTS: '#13c2c2',
  REQUIRES_PARAM: '#eb2f96',
};

function fmtType(name: string): string {
  return name;
}

function getNodeSummary(node: GraphNode): string {
  const parts: string[] = [`Type: ${node.type}`, `Name: ${node.name}`];
  if (node.description) parts.push(`Description: ${node.description}`);
  if (node.category) parts.push(`Category: ${node.category}`);
  if (node.version) parts.push(`Version: ${node.version}`);
  return parts.join('\n');
}
```

- [ ] **Step 4: 创建 SkillImport.tsx — 技能导入页面**

```tsx
// frontend/src/pages/SkillImport.tsx
import React, { useState } from 'react';
import { Upload, Button, message, Card, Typography, Alert } from 'antd';
import { InboxOutlined } from '@ant-design/icons';
import { importSkills } from '../services/api';

const { Title, Text } = Typography;
const { Dragger } = Upload;

const SkillImport: React.FC = () => {
  const [importing, setImporting] = useState(false);
  const [result, setResult] = useState<Map<string, unknown> | null>(null);

  const handleImport = async (file: File) => {
    setImporting(true);
    try {
      const res = await importSkills(file);
      setResult(res);
      message.success('Skills imported successfully');
    } catch (err) {
      message.error('Import failed: ' + (err as Error).message);
    } finally {
      setImporting(false);
    }
    return false;
  };

  return (
    <Card>
      <Title level={3}>Import Skills</Title>
      <Text>Upload a JSON or YAML file containing skill definitions.</Text>
      <Dragger
        accept=".json,.yaml,.yml"
        beforeUpload={handleImport}
        showUploadList={false}
        disabled={importing}
        style={{ marginTop: 16 }}
      >
        <p><InboxOutlined style={{ fontSize: 48, color: '#1890ff' }} /></p>
        <p>Click or drag skill definition file here</p>
        <Text type="secondary">Supports JSON and YAML formats</Text>
      </Dragger>
      {result && (
        <Alert
          type="success"
          message="Import Complete"
          description={`Imported ${String(result.nodeCount || 0)} nodes and ${String(result.edgeCount || 0)} edges`}
          style={{ marginTop: 16 }}
        />
      )}
    </Card>
  );
};

export default SkillImport;
```

- [ ] **Step 5: 创建 SkillExplorer.tsx — 技能浏览和搜索页面**

```tsx
// frontend/src/pages/SkillExplorer.tsx
import React, { useEffect, useState } from 'react';
import { Card, Table, Input, Tag, Space, Typography } from 'antd';
import { searchNodes } from '../services/api';
import type { GraphNode } from '../types';

const { Title } = Typography;
const { Search } = Input;

const typeColors: Record<string, string> = {
  Skill: 'blue',
  Category: 'green',
  Tool: 'purple',
  Concept: 'orange',
  Parameter: 'magenta',
};

const SkillExplorer: React.FC = () => {
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(false);

  const handleSearch = async (query: string) => {
    setLoading(true);
    try {
      const results = await searchNodes(query, 50);
      setNodes(Array.isArray(results) ? results : []);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { handleSearch(''); }, []);

  const columns = [
    { title: 'Name', dataIndex: 'name', key: 'name' },
    { title: 'Type', dataIndex: 'type', key: 'type',
      render: (type: string) => <Tag color={typeColors[type] || 'default'}>{type}</Tag> },
    { title: 'Category', dataIndex: 'category', key: 'category' },
    { title: 'ID', dataIndex: 'id', key: 'id', ellipsis: true },
  ];

  return (
    <Card>
      <Title level={3}>Skill Explorer</Title>
      <Space direction="vertical" style={{ width: '100%' }}>
        <Search placeholder="Search skills..." onSearch={handleSearch} enterButton />
        <Table dataSource={nodes} columns={columns} rowKey="id" loading={loading} />
      </Space>
    </Card>
  );
};

export default SkillExplorer;
```

- [ ] **Step 6: 更新 App.tsx 路由 — 替换 APK 页面为 Skill 页面**

```tsx
// 替换 App.tsx 中的路由配置
// 删除 APK 特定页面路由，添加 Skill 页面路由
import SkillImport from './pages/SkillImport';
import SkillExplorer from './pages/SkillExplorer';

// 在路由配置中：
// <Route path="/import" element={<SkillImport />} />
// <Route path="/skills" element={<SkillExplorer />} />
// <Route path="/skills/graph" element={<GraphExplorer />} />
// <Route path="/skills/dependencies/:skillId" element={<ChainExplorer />} />
// 保留：Dashboard, GraphExplorer, ChainExplorer, NodeBrowser, StringSearch, PatternSearch
```

- [ ] **Step 7: 验证前端构建**
Run: `cd frontend && npm install && npm run build 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "built in"

- [ ] **Step 8: 提交**
Run: `git add -A && git commit -m "feat(frontend): replace APK UI with skill knowledge graph visualization"`


---

### Task 8: 集成验证与部署配置

**Depends on:** Task 5, Task 6, Task 7
**Files:**
- Modify: `Dockerfile` — 更新构建配置
- Modify: `frontend/Dockerfile` — 保留
- Modify: `Makefile` — 更新测试命令
- Modify: `.env.example` — 更新环境变量
- Create: `test-data/sample-skills.json` — 用于集成测试的示例数据
- Modify: `.github/workflows/ci.yml` — 更新 CI 配置

- [ ] **Step 1: 修改 Dockerfile — 更新后端构建配置**

```dockerfile
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY graph-model/pom.xml graph-model/
COPY graph-store/pom.xml graph-store/
COPY skill-importer/pom.xml skill-importer/
COPY web-server/pom.xml web-server/
RUN mvn dependency:go-offline -B

COPY . .
RUN mvn package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/web-server/target/*.jar app.jar
EXPOSE 43230
ENTRYPOINT ["java", "-jar", "app.jar"]
```

- [ ] **Step 2: 修改 Makefile — 更新测试命令**

```makefile
.PHONY: test backend-test frontend-test mcp-test

test: backend-test frontend-test mcp-test

backend-test:
	mvn test -B

frontend-test:
	cd frontend && npm test

mcp-test:
	cd mcp-server && npm test
```

- [ ] **Step 3: 修改 .env.example — 更新环境变量**

```text
# Neo4j Configuration
NEO4J_URI=bolt://localhost:7687
NEO4J_USER=neo4j
NEO4J_PASSWORD=password

# Application
SKILLSGRAPH_UPLOAD_DIR=/tmp/skills-uploads
CORS_ORIGINS=http://localhost:43231

# MCP Server
SKILLS_GRAPH_API_URL=http://localhost:43230/api/v1
```

- [ ] **Step 4: 创建 test-data/sample-skills.json — 集成测试用示例数据**

```json
[
  {
    "id": "apkpure-search",
    "name": "APKPure Search",
    "description": "Search Android apps on APKPure store",
    "category": "app-search",
    "version": "1.0.0",
    "trigger_pattern": "search.*apkpure|apkpure.*search",
    "author": "android-security-engineer",
    "capabilities": ["search", "app-info"],
    "parameters": [
      {"name": "query", "type": "string", "required": true, "description": "Search keyword"},
      {"name": "limit", "type": "number", "required": false, "default_value": "10", "description": "Max results"}
    ],
    "relations": [
      {"type": "DEPENDS_ON", "target": "web-fetch", "description": "Needs web fetch", "strength": "required"},
      {"type": "COMPLEMENTS", "target": "apk-analyzer", "description": "Search feeds analysis"}
    ]
  },
  {
    "id": "apk-analyzer",
    "name": "APK Analyzer",
    "description": "Analyze APK files for security",
    "category": "apk-analysis",
    "capabilities": ["static-analysis", "manifest-parse"],
    "parameters": [
      {"name": "apk_path", "type": "string", "required": true, "description": "APK file path"}
    ],
    "relations": [
      {"type": "DEPENDS_ON", "target": "code-graph", "description": "Uses code graph", "strength": "required"}
    ]
  },
  {
    "id": "web-fetch",
    "name": "Web Fetch",
    "description": "Fetch web content",
    "category": "network",
    "capabilities": ["http-get", "http-post"],
    "relations": []
  },
  {
    "id": "code-graph",
    "name": "Code Graph",
    "description": "Code knowledge graph for RE",
    "category": "code-analysis",
    "capabilities": ["graph-query", "neo4j"],
    "relations": [
      {"type": "CONFLICTS_WITH", "target": "static-analyzer", "description": "Overlapping analysis"}
    ]
  },
  {
    "id": "static-analyzer",
    "name": "Static Analyzer",
    "description": "Generic static code analysis",
    "category": "code-analysis",
    "capabilities": ["lint", "pattern-match"],
    "relations": [
      {"type": "COMPLEMENTS", "target": "apk-analyzer", "description": "Complementary analysis"}
    ]
  }
]
```

- [ ] **Step 5: 更新 CI 配置 — .github/workflows/ci.yml**

```yaml
name: CI

on:
  push:
    branches: [main]
  pull_request:
    branches: [main]

jobs:
  backend:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          java-version: '21'
          distribution: 'temurin'
      - run: mvn test -B

  frontend:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: '20'
      - run: cd frontend && npm ci && npm test

  mcp-server:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: '20'
      - run: cd mcp-server && npm ci && npm test
```

- [ ] **Step 6: 全栈编译验证**
Run: `mvn compile -B 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 7: 提交**
Run: `git add -A && git commit -m "feat(deploy): update Dockerfile, CI, and test data for skills graph"`

