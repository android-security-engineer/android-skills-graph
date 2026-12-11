# 启动前后端开发服务并开放局域网访问 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 在物理机 local-server-001(LAN 192.168.1.83)上启动 Neo4j + Spring Boot 后端 + Vite 前端开发服务,使局域网内其他设备可通过 `http://192.168.1.83:43231` 访问前端、`http://192.168.1.83:43230` 访问后端 API,以便查看界面当前迭代程度。

**Architecture:** 启动顺序按依赖链:Neo4j(bolt 7687,后端硬依赖)→ Spring Boot 后端(43230,连 Neo4j+MySQL+Redis,首次启动加载 android-knowledge-graph.json 种子数据)→ Vite 前端(43231,`/api` 代理到 43230,加 `--host 0.0.0.0` 绑定所有网卡)。后端 Spring Boot 默认已绑 `0.0.0.0`(未设 `server.address`),无需改配置;Vite 默认只绑 localhost,必须显式 `--host 0.0.0.0`。

**Tech Stack:** Neo4j 5 Community(本地镜像 `neo4j:5`),Java 21 + Spring Boot 3.3.5(Maven 3.9.9 @ `/tmp/apache-maven-3.9.9/bin/mvn`),React 19 + Vite(Node/npm),MySQL 8(local-server-002:30306,已运行),Redis(local-server-002:30379,已运行)。

**Risks:**
- Task 1 Neo4j 首次启动需 10-15s 才开放 bolt 端口 → 缓解:轮询 7687 端口就绪后再进入 Task 2。
- Task 2 后端首次 `mvn` 编译 + 下载依赖耗时长,且依赖 MySQL/Redis 连通;启动失败无明显提示 → 缓解:后台运行 + Monitor 日志关键字(`Started WebServerApplication` 成功 / `APPLICATION FAILED TO START` 失败)。
- Task 2 Seed 首次导入 ~145 节点,期间日志会刷 `Graph seeding` → 缓解:Monitor 关键字确认种子完成(`Project 'android-knowledge-graph'` + 节点计数)。
- Task 3 Vite 不加 `--host` 会只绑 localhost,局域网访问失败 → 缓解:固定 `--host 0.0.0.0`。
- 端口冲突:43230/43231/7687 当前未监听(已确认),但启动期间其他容器可能抢占 → 缓解:每个 Task 启动后用 `ss -tlnp` 复核端口。

---

### Task 1: 启动 Neo4j 容器 — 提供后端硬依赖的图数据库

**Depends on:** None
**Files:** 无(纯运维)

- [ ] **Step 1: 启动 neo4j:5 容器 — 暴露 bolt(7687)与 http(7474),密码 password 与后端默认配置一致**

```bash
docker run -d --name akg-neo4j \
  -p 7474:7474 -p 7687:7687 \
  -e NEO4J_AUTH=neo4j/password \
  -e NEO4J_PLUGINS='["apoc"]' \
  --restart unless-stopped \
  neo4j:5
```

- [ ] **Step 2: 轮询 bolt 端口就绪 — 等 Neo4j 完成初始化再起后端**

```bash
for i in $(seq 1 30); do
  if timeout 1 bash -c 'echo > /dev/tcp/127.0.0.1/7687' 2>/dev/null; then
    echo "Neo4j bolt READY"; break
  fi
  sleep 1
done
docker logs --tail 20 akg-neo4j 2>&1 | grep -iE "Bolt|Started|Listening" | tail -5
```

- [ ] **Step 3: 验证 Neo4j 可连接**

```bash
docker exec akg-neo4j cypher-shell -u neo4j -p password 'RETURN 1 AS ok;'
```

Expected:
  - Exit code: 0
  - Output contains: `1` 和 `ok`

- [ ] **Step 4: 提交**(无代码变更,跳过 git commit)

---

### Task 2: 启动 Spring Boot 后端 — 加载种子数据并开放 43230 给局域网

**Depends on:** Task 1
**Files:** 无(通过环境变量开启 seed,不改文件)

- [ ] **Step 1: 后台启动后端 — 编译并运行 web-server,开启 seed,绑 43230**

```bash
cd /home/cc11001100/github/android-security-engineer/android-skills-graph
nohup env -u CLASSPATH \
  NEO4J_URI=bolt://localhost:7687 \
  NEO4J_USER=neo4j \
  NEO4J_PASSWORD=password \
  SERVER_PORT=43230 \
  app.seed.enabled=true \
  /tmp/apache-maven-3.9.9/bin/mvn -B -pl web-server spring-boot:run \
  > /tmp/akg-backend.log 2>&1 &
echo "backend pid: $!"
```

- [ ] **Step 2: 监控后端日志关键字 — 确认 Tomcat 启动成功或捕获启动失败**

监控 `/tmp/akg-backend.log`,匹配成功标志或失败标志:

```bash
tail -f /tmp/akg-backend.log | grep -E --line-buffered "Started WebServerApplication|APPLICATION FAILED TO START|Graph seeding|ERROR|Exception|BUILD FAILURE"
```

Expected:
  - 输出出现 `Started WebServerApplication` = 启动成功
  - 出现 `APPLICATION FAILED TO START` / `BUILD FAILURE` = 失败,需排查

- [ ] **Step 3: 验证后端健康端点 — 确认 43230 已监听且 API 可达**

```bash
curl -sf http://localhost:43230/api/v1/graph/stats | head -c 300; echo
ss -tlnp | grep 43230
```

Expected:
  - Exit code: 0(curl)
  - 输出包含 `success` 与 `totalNodes`(种子已加载)
  - `ss` 显示 43230 处于 LISTEN

- [ ] **Step 4: 验证后端局域网可达 — 从 LAN IP 访问**

```bash
curl -sf http://192.168.1.83:43230/api/v1/graph/stats | head -c 200; echo
```

Expected:
  - Exit code: 0
  - 输出包含 `success`

- [ ] **Step 5: 提交**(无代码变更,跳过 git commit)

---

### Task 3: 启动 Vite 前端 — 绑 0.0.0.0:43231 开放局域网访问

**Depends on:** Task 2
**Files:** 无

- [ ] **Step 1: 后台启动前端 — 加 --host 0.0.0.0 绑定所有网卡**

```bash
cd /home/cc11001100/github/android-security-engineer/android-skills-graph/frontend
nohup npm run dev -- --host 0.0.0.0 --port 43231 > /tmp/akg-frontend.log 2>&1 &
echo "frontend pid: $!"
```

- [ ] **Step 2: 监控前端启动 — 确认 Vite 就绪并监听 0.0.0.0**

```bash
tail -f /tmp/akg-frontend.log | grep -E --line-buffered "ready in|Local:|Network:|error|EADDRINUSE"
```

Expected:
  - 输出包含 `ready in`(启动成功)
  - 输出包含 `Network: http://192.168.1.83:43231`(局域网绑定确认)

- [ ] **Step 3: 验证前端本地与局域网可达**

```bash
curl -sf http://localhost:43231/ | head -c 200; echo
curl -sf http://192.168.1.83:43231/ | head -c 200; echo
ss -tlnp | grep 43231
```

Expected:
  - 两次 curl Exit code: 0,输出含 `<!doctype html>` 或 `<div id="root">`
  - `ss` 显示 43231 绑在 `0.0.0.0` 或 `*`(非仅 127.0.0.1)

- [ ] **Step 4: 验证前端 /api 代理打通后端**

```bash
curl -sf http://192.168.1.83:43231/api/v1/graph/stats | head -c 200; echo
```

Expected:
  - Exit code: 0
  - 输出包含 `success`(代理到后端 43230 成功)

- [ ] **Step 5: 提交**(无代码变更,跳过 git commit)
