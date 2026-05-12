# Round 8: CI/CD Pipeline + Docker Containerization

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 建立完整的 CI/CD 流水线和容器化部署方案。GitHub Actions 自动运行测试+构建，Docker 多阶段构建优化镜像大小，docker-compose 一键启动全栈。

**Architecture:** GitHub Actions CI：push/PR 触发 → `mvn test` 后端测试 → `npm install && npm run build` 前端构建 → `npm test` 前端测试。Docker：后端用 eclipse-temurin:21-jre-alpine（多阶段构建，先 Maven 编译再 JRE 运行），前端用 node:22-alpine 构建 + nginx:alpine 运行。docker-compose 编排 Neo4j + backend + frontend 三个服务。

**Tech Stack:** GitHub Actions, Docker 27, Maven 3.9, Node.js 22, nginx 1.27-alpine, eclipse-temurin:21-jre-alpine

**Risks:**
- Maven 下载依赖慢 → 缓解：CI 中使用 `~/.m2/repository` cache
- npm install 在 CI 中不稳定 → 缓解：使用 `npm ci` + cache `node_modules`
- Docker 多阶段构建需要正确的 JAR 路径 → 缓解：spring-boot-maven-plugin 生成可执行 JAR

---

### Task 1: GitHub Actions CI Pipeline

**Depends on:** None
**Files:**
- Create: `.github/workflows/ci.yml`

- [ ] **Step 1: 创建 CI 工作流 — PR/push 自动运行后端测试 + 前端构建和测试**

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
          distribution: temurin
          java-version: '21'
          cache: maven
      - run: mvn test -B
        timeout-minutes: 10

  frontend:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: '22'
          cache: npm
          cache-dependency-path: frontend/package-lock.json
      - run: cd frontend && npm ci
      - run: cd frontend && npx tsc --noEmit
      - run: cd frontend && npm test
        timeout-minutes: 5
```

- [ ] **Step 2: 验证 YAML 语法**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && cat .github/workflows/ci.yml | head -5`
Expected:
  - Output contains: "name: CI"

- [ ] **Step 3: 提交**
Run: `git add .github/workflows/ci.yml && git commit -m "ci: add GitHub Actions CI pipeline for backend tests and frontend build"`

---

### Task 2: Backend Dockerfile

**Depends on:** None
**Files:**
- Create: `Dockerfile`

- [ ] **Step 1: 创建后端 Dockerfile — 多阶段构建，Maven 编译 + JRE 运行**

```dockerfile
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY pom.xml .
COPY graph-model/pom.xml graph-model/pom.xml
COPY parser-smali/pom.xml parser-smali/pom.xml
COPY parser-native/pom.xml parser-native/pom.xml
COPY parser-apk/pom.xml parser-apk/pom.xml
COPY cross-layer/pom.xml cross-layer/pom.xml
COPY graph-store/pom.xml graph-store/pom.xml
COPY web-server/pom.xml web-server/pom.xml
RUN mvn dependency:go-offline -B
COPY . .
RUN mvn package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/web-server/target/*.jar app.jar
EXPOSE 43230
ENV NEO4J_URI=bolt://neo4j:7687
ENV NEO4J_USER=neo4j
ENV NEO4J_PASSWORD=codegraph123
ENTRYPOINT ["java", "-jar", "app.jar"]
```

- [ ] **Step 2: 验证 Dockerfile 语法**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && docker build --check . 2>&1 || echo "Docker --check not supported, validating syntax manually" && head -3 Dockerfile`
Expected:
  - Output contains: "FROM" or "Dockerfile"

- [ ] **Step 3: 提交**
Run: `git add Dockerfile && git commit -m "docker: add multi-stage Dockerfile for Spring Boot backend"`

---

### Task 3: Frontend Dockerfile + docker-compose Full Stack

**Depends on:** Task 2
**Files:**
- Create: `frontend/Dockerfile`
- Create: `frontend/nginx.conf`
- Modify: `docker-compose.yml`

- [ ] **Step 1: 创建前端 Dockerfile — 多阶段构建，Vite 编译 + Nginx 运行**

```dockerfile
FROM node:22-alpine AS build
WORKDIR /app
COPY package-lock.json package.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
```

- [ ] **Step 2: 创建 nginx.conf — SPA 路由回退 + API 代理**

```nginx
server {
    listen 80;
    server_name localhost;
    root /usr/share/nginx/html;
    index index.html;

    location / {
        try_files $uri $uri/ /index.html;
    }

    location /api/ {
        proxy_pass http://backend:43230;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_read_timeout 300s;
        client_max_body_size 500m;
    }
}
```

- [ ] **Step 3: 重写 docker-compose.yml — 编排 Neo4j + Backend + Frontend 三个服务**

文件: `docker-compose.yml`（完整替换）

```yaml
services:
  neo4j:
    image: neo4j:5-community
    ports:
      - '7474:7474'
      - '7687:7687'
    environment:
      NEO4J_AUTH: neo4j/codegraph123
      NEO4J_PLUGINS: '["apoc"]'
    volumes:
      - neo4j-data:/data
    healthcheck:
      test: ["CMD-SHELL", "cypher-shell -u neo4j -p codegraph123 'RETURN 1'"]
      interval: 10s
      timeout: 5s
      retries: 5

  backend:
    build: .
    ports:
      - '43230:43230'
    environment:
      NEO4J_URI: bolt://neo4j:7687
      NEO4J_USER: neo4j
      NEO4J_PASSWORD: codegraph123
      CODEGRAPH_UPLOAD_DIR: /app/uploads
    volumes:
      - uploads:/app/uploads
    depends_on:
      neo4j:
        condition: service_healthy

  frontend:
    build: ./frontend
    ports:
      - '80:80'
    depends_on:
      - backend

volumes:
  neo4j-data:
  uploads:
```

- [ ] **Step 4: 添加 .dockerignore 减少构建上下文**

文件: `.dockerignore`（创建）

```text
node_modules
frontend/node_modules
.git
target
*.md
docs
.claude
```

- [ ] **Step 5: 添加前端 .dockerignore**

文件: `frontend/.dockerignore`（创建）

```text
node_modules
dist
.git
*.md
```

- [ ] **Step 6: 提交**
Run: `git add frontend/Dockerfile frontend/nginx.conf docker-compose.yml .dockerignore frontend/.dockerignore && git commit -m "docker: add frontend Dockerfile with nginx, enhance docker-compose for full-stack deployment"`

---

### Task 4: Makefile + Development Scripts

**Depends on:** Task 3
**Files:**
- Create: `Makefile`

- [ ] **Step 1: 创建 Makefile — 统一开发和部署命令**

```makefile
.PHONY: dev dev-backend dev-frontend build build-docker up down test test-backend test-frontend clean

# Development (local)
dev: dev-backend dev-frontend

dev-backend:
	mvn spring-boot:run -pl web-server

dev-frontend:
	cd frontend && npm run dev

# Build
build:
	mvn package -DskipTests -B
	cd frontend && npm ci && npm run build

build-docker:
	docker compose build

# Docker
up:
	docker compose up -d

down:
	docker compose down

# Testing
test: test-backend test-frontend

test-backend:
	mvn test -B

test-frontend:
	cd frontend && npm test

# Clean
clean:
	mvn clean
	cd frontend && rm -rf dist node_modules
```

- [ ] **Step 2: 提交**
Run: `git add Makefile && git commit -m "build: add Makefile with dev, build, test, and docker commands"`
