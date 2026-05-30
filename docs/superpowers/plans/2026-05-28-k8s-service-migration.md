# Infrastructure: 连接服务迁移至 K8s 集群

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 将项目依赖的 MySQL 和 Redis 服务从本地 docker-compose 实例迁移到 K8s 集群，保持 Neo4j 本地运行（集群上无 Neo4j）

**Architecture:** 开发机 → K8s NodePort(30306/30379) → 集群内 MySQL/Redis；Neo4j 仍走 localhost:7687。数据流不变，仅改连接地址和凭据。

**Tech Stack:** Spring Boot 3.3, MySQL 8.0 (K8s), Redis 7 (K8s), Neo4j 5 (本地)

**Scope:** Small

**Risk:** Medium

**Risks:**
- K8s MySQL 上没有 skillsgraph 数据库 → 首次启动 Hibernate ddl-auto=update 会自动建表
- 旧本地数据不会自动迁移 → 需要手动导出/导入（不在本 Plan 范围）
- docker-compose 仍可本地启动但 MySQL/Redis 不再由它管理 → 简化 compose 移除这两个服务

**Autonomy Level:** Full

---

### Task 1: 修改 application.yml 默认连接 — 指向 K8s 集群外访问地址

**Depends on:** None
**Files:**
- Modify: `web-server/src/main/resources/application.yml:9-30`

- [ ] **Step 1: 修改 MySQL/Redis/Neo4j 默认连接参数**

文件: `web-server/src/main/resources/application.yml:9-30`（datasource + redis + neo4j 配置区块）

替换整个 spring.datasource / spring.data.redis / neo4j 区块：

```yaml
  datasource:
    url: ${MYSQL_URI:jdbc:mysql://192.168.1.81:30306/skillsgraph?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC}
    username: ${MYSQL_USER:root}
    password: ${MYSQL_PASSWORD:nopasswd}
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
      host: ${REDIS_HOST:192.168.1.81}
      port: ${REDIS_PORT:30379}
      password: ${REDIS_PASSWORD:}

neo4j:
  uri: ${NEO4J_URI:bolt://localhost:7687}
  user: ${NEO4J_USER:neo4j}
  password: ${NEO4J_PASSWORD:password}
```

变更说明：
- MySQL: `localhost:3306` → `192.168.1.81:30306`, password `password` → `nopasswd`
- Redis: host `localhost` → `192.168.1.81`, port `6379` → `30379`
- Neo4j: 保持 `localhost:7687` 不变（K8s 无 Neo4j）

- [ ] **Step 2: 验证配置语法**

Run: `cd /home/cc11001100/github/android-security-engineer/android-skills-graph && python3 -c "import yaml; yaml.safe_load(open('web-server/src/main/resources/application.yml')); print('YAML valid')"`
Expected:
  - Exit code: 0
  - Output contains: "YAML valid"

- [ ] **Step 3: 提交**

Run: `git add web-server/src/main/resources/application.yml && git commit -m "infra: update default MySQL and Redis connections to K8s cluster"`

---

### Task 2: 修改 docker-compose.yml — 移除本地 MySQL/Redis 服务，连接集群

**Depends on:** Task 1
**Files:**
- Modify: `docker-compose.yml`

- [ ] **Step 1: 精简 docker-compose.yml — 移除 MySQL/Redis 服务定义，更新 backend 环境变量**

文件: `docker-compose.yml`（整个文件替换）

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
      MYSQL_URI: jdbc:mysql://192.168.1.81:30306/skillsgraph?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
      MYSQL_USER: root
      MYSQL_PASSWORD: nopasswd
      REDIS_HOST: 192.168.1.81
      REDIS_PORT: 30379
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

变更说明：
- 移除 `mysql` 和 `redis` 服务定义（改用 K8s 集群实例）
- backend 环境变量指向 K8s: MySQL `192.168.1.81:30306`, Redis `192.168.1.81:30379`
- backend depends_on 只保留 neo4j
- volumes 移除 `mysql-data` 和 `redis-data`
- Neo4j 仍通过 docker 内部网络 `bolt://neo4j:7687` 连接

- [ ] **Step 2: 验证 YAML 语法**

Run: `cd /home/cc11001100/github/android-security-engineer/android-skills-graph && python3 -c "import yaml; yaml.safe_load(open('docker-compose.yml')); print('YAML valid')"`
Expected:
  - Exit code: 0
  - Output contains: "YAML valid"

- [ ] **Step 3: 提交**

Run: `git add docker-compose.yml && git commit -m "infra: remove local MySQL/Redis from docker-compose, point to K8s cluster"`
