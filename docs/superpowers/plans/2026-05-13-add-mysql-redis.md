# Add MySQL and Redis to Skills Graph

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 给 Skills Graph 项目添加 MySQL（元信息存储）和 Redis（异步任务队列）支持，部署到 local-server-001。

**Architecture:** MySQL 存储项目元信息和导入任务状态（JPA 实体）→ Redis 作为异步导入任务队列（BLPOP 消费）→ Neo4j 继续存储图数据。Project CRUD 从 Neo4j Cypher 迁移到 MySQL JPA；Skill 导入从同步改为异步（提交返回 jobId → Redis 队列 → worker 消费执行）。

**Tech Stack:** Spring Boot 3.3.5, Spring Data JPA, MySQL 8.0, Spring Data Redis, Redis 7, Neo4j 5

**Risks:**
- Spring Boot BOM 版本冲突 → 缓解：BOM 已管理 mysql-connector-j 和 lettuce 版本
- Project CRUD 迁移后 GraphRepository 中 project 方法需清理 → 缓解：Task 2 只添加新代码，不删除旧方法，避免破坏现有功能
- Redis consumer 线程池需要优雅关闭 → 缓解：使用 Spring DisposableBean

---

### Task 1: Add MySQL and Redis Dependencies and Configuration

**Depends on:** None
**Files:**
- Modify: `pom.xml` (add mysql version)
- Modify: `web-server/pom.xml` (add JPA, MySQL, Redis starters)
- Modify: `web-server/src/main/resources/application.yml`
- Modify: `docker-compose.yml`

- [ ] **Step 1: Add MySQL version to root pom.xml**
文件: `pom.xml` — 在 `<slf4j.version>` 行之后添加 `<mysql.version>8.0.33</mysql.version>`

- [ ] **Step 2: Add JPA, MySQL, Redis dependencies to web-server/pom.xml**
文件: `web-server/pom.xml` — 在 skill-importer 依赖之后添加:

```xml
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-redis</artifactId>
        </dependency>
```

- [ ] **Step 3: Update application.yml**

```yaml
server:
  port: ${SERVER_PORT:43230}

spring:
  servlet:
    multipart:
      max-file-size: ${MAX_FILE_SIZE:50MB}
      max-request-size: ${MAX_FILE_SIZE:50MB}
  datasource:
    url: ${MYSQL_URI:jdbc:mysql://localhost:3306/skillsgraph?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC}
    username: ${MYSQL_USER:root}
    password: ${MYSQL_PASSWORD:password}
    driver-class-name: com.mysql.cj.jdbc.Driver
  jpa:
    hibernate:
      ddl-auto: update
    show-sql: false
    properties:
      hibernate:
        dialect: org.hibernate.dialect.MySQLDialect
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:}

neo4j:
  uri: ${NEO4J_URI:bolt://localhost:7687}
  user: ${NEO4J_USER:neo4j}
  password: ${NEO4J_PASSWORD:password}

skillsgraph:
  upload-dir: ${SKILLSGRAPH_UPLOAD_DIR:/tmp/skills-uploads}

springdoc:
  api-docs:
    path: /api-docs
  swagger-ui:
    path: /swagger-ui.html
    operations-sorter: method
    tags-sorter: alpha

logging:
  level:
    com.codegraph: ${LOG_LEVEL:INFO}
```

- [ ] **Step 4: Update docker-compose.yml — add mysql and redis services**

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

  mysql:
    image: mysql:8.0
    restart: unless-stopped
    ports:
      - '3306:3306'
    environment:
      MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD:-skillsgraph123}
      MYSQL_DATABASE: skillsgraph
    volumes:
      - mysql-data:/var/lib/mysql
    healthcheck:
      test: ["CMD-SHELL", "mysqladmin ping -h localhost -u root -p${MYSQL_ROOT_PASSWORD:-skillsgraph123}"]
      interval: 10s
      timeout: 5s
      retries: 5
    deploy:
      resources:
        limits:
          memory: 1G

  redis:
    image: redis:7-alpine
    restart: unless-stopped
    ports:
      - '6379:6379'
    volumes:
      - redis-data:/data
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 10s
      timeout: 5s
      retries: 5
    deploy:
      resources:
        limits:
          memory: 256M

  backend:
    build: .
    restart: unless-stopped
    ports:
      - '43230:43230'
    environment:
      NEO4J_URI: bolt://neo4j:7687
      NEO4J_USER: neo4j
      NEO4J_PASSWORD: skillsgraph123
      MYSQL_URI: jdbc:mysql://mysql:3306/skillsgraph?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
      MYSQL_USER: root
      MYSQL_PASSWORD: ${MYSQL_ROOT_PASSWORD:-skillsgraph123}
      REDIS_HOST: redis
      REDIS_PORT: 6379
      SKILLSGRAPH_UPLOAD_DIR: /app/uploads
    volumes:
      - uploads:/app/uploads
    depends_on:
      neo4j:
        condition: service_healthy
      mysql:
        condition: service_healthy
      redis:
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
  mysql-data:
  redis-data:
  uploads:
```

- [ ] **Step 5: Verify compilation**
Run: `mvn compile -pl web-server -am -B 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: Commit**
Run: `git add pom.xml web-server/pom.xml web-server/src/main/resources/application.yml docker-compose.yml && git commit -m "feat(deps): add MySQL, Redis dependencies and configuration"`

---

### Task 2: Create JPA Entities and Migrate Project CRUD to MySQL

**Depends on:** Task 1
**Files:**
- Create: `web-server/src/main/java/com/codegraph/web/entity/Project.java`
- Create: `web-server/src/main/java/com/codegraph/web/repository/ProjectRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/ProjectController.java`
- Modify: `web-server/src/main/java/com/codegraph/web/WebServerApplication.java`

- [ ] **Step 1: Create Project JPA entity**

```java
package com.codegraph.web.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "projects")
public class Project {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "node_count")
    private int nodeCount = 0;

    @Column(name = "edge_count")
    private int edgeCount = 0;

    public Project() {
        this.createdAt = Instant.now();
    }

    public Project(String name, String description) {
        this.name = name;
        this.description = description;
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getCreatedAt() { return createdAt; }
    public int getNodeCount() { return nodeCount; }
    public void setNodeCount(int nodeCount) { this.nodeCount = nodeCount; }
    public int getEdgeCount() { return edgeCount; }
    public void setEdgeCount(int edgeCount) { this.edgeCount = edgeCount; }
}
```

- [ ] **Step 2: Create ProjectRepository**

```java
package com.codegraph.web.repository;

import com.codegraph.web.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProjectRepository extends JpaRepository<Project, String> {
    List<Project> findAllByOrderByCreatedAtDesc();
}
```

- [ ] **Step 3: Update ProjectController to use ProjectRepository**
文件: `web-server/src/main/java/com/codegraph/web/controller/ProjectController.java` — 替换整个文件

```java
package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.entity.Project;
import com.codegraph.web.repository.ProjectRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Projects", description = "Project management")
public class ProjectController {

    private final ProjectRepository projectRepository;
    private final GraphStore repository;

    public ProjectController(ProjectRepository projectRepository, GraphStore repository) {
        this.projectRepository = projectRepository;
        this.repository = repository;
    }

    @GetMapping
    @Operation(summary = "List all projects")
    public ResponseEntity<ApiResponse<List<Project>>> listProjects() {
        return ResponseEntity.ok(ApiResponse.ok(projectRepository.findAllByOrderByCreatedAtDesc()));
    }

    @PostMapping
    @Operation(summary = "Create a new project")
    public ResponseEntity<ApiResponse<Project>> createProject(@RequestBody Map<String, String> body) {
        String name = body.getOrDefault("name", "Untitled");
        String description = body.getOrDefault("description", null);
        Project project = projectRepository.save(new Project(name, description));
        return ResponseEntity.ok(ApiResponse.ok(project));
    }

    @GetMapping("/{projectId}")
    @Operation(summary = "Get project details")
    public ResponseEntity<ApiResponse<Project>> getProject(@PathVariable String projectId) {
        return projectRepository.findById(projectId)
            .map(p -> ResponseEntity.ok(ApiResponse.ok(p)))
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{projectId}")
    @Operation(summary = "Delete a project")
    public ResponseEntity<ApiResponse<String>> deleteProject(@PathVariable String projectId) {
        if (projectRepository.existsById(projectId)) {
            repository.deleteProject(projectId);
            projectRepository.deleteById(projectId);
            return ResponseEntity.ok(ApiResponse.ok("Deleted: " + projectId));
        }
        return ResponseEntity.notFound().build();
    }
}
```

- [ ] **Step 4: Add @EnableJpaRepositories to WebServerApplication**
文件: `web-server/src/main/java/com/codegraph/web/WebServerApplication.java`
添加 import `org.springframework.data.jpa.repository.config.EnableJpaRepositories`
添加注解 `@EnableJpaRepositories(basePackages = "com.codegraph.web.repository")` 到类声明上

- [ ] **Step 5: Verify compilation**
Run: `mvn compile -pl web-server -am -B 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: Commit**
Run: `git add web-server/src/main/java/com/codegraph/web/entity/Project.java web-server/src/main/java/com/codegraph/web/repository/ProjectRepository.java web-server/src/main/java/com/codegraph/web/controller/ProjectController.java web-server/src/main/java/com/codegraph/web/WebServerApplication.java && git commit -m "feat(jpa): add Project entity and migrate CRUD from Neo4j to MySQL"`

---

### Task 3: Add Redis Async Task Queue for Skill Import

**Depends on:** Task 1, Task 2
**Files:**
- Create: `web-server/src/main/java/com/codegraph/web/entity/ImportJob.java`
- Create: `web-server/src/main/java/com/codegraph/web/repository/ImportJobRepository.java`
- Create: `web-server/src/main/java/com/codegraph/web/service/ImportTaskService.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/SkillController.java`

- [ ] **Step 1: Create ImportJob entity**

```java
package com.codegraph.web.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "import_jobs")
public class ImportJob {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "project_id")
    private String projectId;

    @Column(name = "file_name")
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportStatus status = ImportStatus.PENDING;

    @Column(name = "node_count")
    private int nodeCount;

    @Column(name = "edge_count")
    private int edgeCount;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    public ImportJob() { this.createdAt = Instant.now(); }

    public ImportJob(String projectId, String fileName) {
        this.projectId = projectId;
        this.fileName = fileName;
        this.createdAt = Instant.now();
    }

    public enum ImportStatus { PENDING, RUNNING, COMPLETED, FAILED }

    public String getId() { return id; }
    public String getProjectId() { return projectId; }
    public String getFileName() { return fileName; }
    public ImportStatus getStatus() { return status; }
    public void setStatus(ImportStatus status) { this.status = status; }
    public int getNodeCount() { return nodeCount; }
    public void setNodeCount(int nodeCount) { this.nodeCount = nodeCount; }
    public int getEdgeCount() { return edgeCount; }
    public void setEdgeCount(int edgeCount) { this.edgeCount = edgeCount; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String msg) { this.errorMessage = msg; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant t) { this.completedAt = t; }
}
```

- [ ] **Step 2: Create ImportJobRepository**

```java
package com.codegraph.web.repository;

import com.codegraph.web.entity.ImportJob;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ImportJobRepository extends JpaRepository<ImportJob, String> {
    List<ImportJob> findByProjectIdOrderByCreatedAtDesc(String projectId);
}
```

- [ ] **Step 3: Create ImportTaskService — Redis queue producer + consumer**

```java
package com.codegraph.web.service;

import com.codegraph.model.SkillGraph;
import com.codegraph.store.GraphStore;
import com.codegraph.web.entity.ImportJob;
import com.codegraph.web.repository.ImportJobRepository;
import com.skillsgraph.importer.SkillImporter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
public class ImportTaskService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ImportTaskService.class);
    private static final String QUEUE_KEY = "skillsgraph:import:queue";

    private final StringRedisTemplate redis;
    private final ImportJobRepository jobRepo;
    private final GraphStore graphStore;
    private final SkillImporter importer;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    public ImportTaskService(StringRedisTemplate redis, ImportJobRepository jobRepo,
                             GraphStore graphStore, SkillImporter importer) {
        this.redis = redis;
        this.jobRepo = jobRepo;
        this.graphStore = graphStore;
        this.importer = importer;
        startConsumer();
    }

    public ImportJob submitImport(String projectId, String filePath) {
        ImportJob job = jobRepo.save(new ImportJob(projectId, new File(filePath).getName()));
        redis.opsForList().rightPush(QUEUE_KEY, job.getId() + ":" + filePath);
        return job;
    }

    public ImportJob getJobStatus(String jobId) {
        return jobRepo.findById(jobId).orElse(null);
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
        try { executor.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    }

    private void startConsumer() {
        executor.submit(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    String msg = redis.opsForList().leftPop(QUEUE_KEY);
                    if (msg == null) { Thread.sleep(1000); continue; }
                    String[] parts = msg.split(":", 2);
                    processImport(parts[0], parts[1]);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    log.error("Consumer error: {}", e.getMessage());
                }
            }
        });
    }

    private void processImport(String jobId, String filePath) {
        ImportJob job = jobRepo.findById(jobId).orElse(null);
        if (job == null) return;
        job.setStatus(ImportJob.ImportStatus.RUNNING);
        jobRepo.save(job);
        try {
            SkillGraph graph = job.getProjectId() != null
                ? importer.importFromFile(new File(filePath), job.getProjectId())
                : importer.importFromFile(new File(filePath));
            graphStore.importNodes(graph.nodes(), job.getProjectId());
            graphStore.importEdges(graph.edges(), job.getProjectId());
            job.setStatus(ImportJob.ImportStatus.COMPLETED);
            job.setNodeCount(graph.nodes().size());
            job.setEdgeCount(graph.edges().size());
        } catch (Exception e) {
            log.error("Import {} failed: {}", jobId, e.getMessage());
            job.setStatus(ImportJob.ImportStatus.FAILED);
            job.setErrorMessage(e.getMessage());
        }
        job.setCompletedAt(Instant.now());
        jobRepo.save(job);
    }
}
```

- [ ] **Step 4: Update SkillController to use async import**
文件: `web-server/src/main/java/com/codegraph/web/controller/SkillController.java` — 替换整个文件

```java
package com.codegraph.web.controller;

import com.codegraph.store.GraphStore;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.entity.ImportJob;
import com.codegraph.web.service.ImportTaskService;
import com.skillsgraph.importer.SkillImporter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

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
    private final ImportTaskService taskService;

    public SkillController(GraphStore repository, SkillImporter importer, ImportTaskService taskService) {
        this.repository = repository;
        this.importer = importer;
        this.taskService = taskService;
    }

    @PostMapping("/import")
    @Operation(summary = "Import skills asynchronously — returns jobId")
    public ResponseEntity<ApiResponse<Map<String, Object>>> importSkills(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String projectId) throws Exception {
        Path uploadDir = Path.of(System.getProperty("skillsgraph.upload-dir", "/tmp/skills-uploads"));
        Files.createDirectories(uploadDir);
        Path dest = uploadDir.resolve(System.currentTimeMillis() + "_" + file.getOriginalFilename());
        file.transferTo(dest);
        ImportJob job = taskService.submitImport(projectId, dest.toString());
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
            "jobId", job.getId(), "status", job.getStatus().name(),
            "message", "Poll /api/v1/skills/import/" + job.getId() + "/status"
        )));
    }

    @GetMapping("/import/{jobId}/status")
    @Operation(summary = "Get import job status")
    public ResponseEntity<ApiResponse<ImportJob>> getImportStatus(@PathVariable String jobId) {
        ImportJob job = taskService.getJobStatus(jobId);
        if (job == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(ApiResponse.ok(job));
    }

    @GetMapping("/{skillId}/dependencies")
    @Operation(summary = "Find skill dependencies")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDependencies(
            @PathVariable String skillId, @RequestParam(defaultValue = "3") @Min(1) int maxDepth) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillDependencies(skillId, maxDepth)));
    }

    @GetMapping("/{skillId}/conflicts")
    @Operation(summary = "Find conflicting skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConflicts(@PathVariable String skillId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillConflicts(skillId)));
    }

    @GetMapping("/{skillId}/complements")
    @Operation(summary = "Find complementing skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getComplements(@PathVariable String skillId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillComplements(skillId)));
    }

    @GetMapping("/coverage")
    @Operation(summary = "Analyze skill coverage")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCoverage(@RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeSkillCoverage(projectId)));
    }

    @GetMapping("/category/{category}")
    @Operation(summary = "Find skills by category")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getByCategory(
            @PathVariable String category, @RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillsByCategory(category, projectId)));
    }

    @GetMapping("/{skillId}/impact")
    @Operation(summary = "Analyze skill impact")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getImpact(
            @PathVariable String skillId, @RequestParam(defaultValue = "5") @Min(1) int maxDepth) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillImpact(skillId, maxDepth)));
    }

    @GetMapping("/{skillId}/substitutes")
    @Operation(summary = "Find substitute skills")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSubstitutes(@PathVariable String skillId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.findSkillSubstitutes(skillId)));
    }

    @GetMapping("/analysis")
    @Operation(summary = "Full skill graph analysis")
    public ResponseEntity<ApiResponse<Map<String, Object>>> analyzeGraph(@RequestParam(required = false) String projectId) {
        return ResponseEntity.ok(ApiResponse.ok(repository.analyzeSkillGraph(projectId)));
    }
}
```

- [ ] **Step 5: Verify compilation**
Run: `mvn compile -pl web-server -am -B 2>&1 | tail -5`
Expected:
  - Exit code: 0
  - Output contains: "BUILD SUCCESS"

- [ ] **Step 6: Commit**
Run: `git add web-server/src/main/java/com/codegraph/web/entity/ImportJob.java web-server/src/main/java/com/codegraph/web/repository/ImportJobRepository.java web-server/src/main/java/com/codegraph/web/service/ImportTaskService.java web-server/src/main/java/com/codegraph/web/controller/SkillController.java && git commit -m "feat(redis): add async skill import with Redis task queue"`
