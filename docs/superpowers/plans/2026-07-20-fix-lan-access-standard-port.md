# 修复前端局域网不可达 — 迁移到标准 80 端口 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 让用户能访问前端界面。诊断已证明服务器侧无故障(43231 监听 0.0.0.0、本机 200、从 server-002 外部 HTTP 200、iptables policy=ACCEPT 无 DROP、无 firewalld/ufw),真因是用户客户端到 192.168.1.83 的高位端口 43231 被网络策略拦截(标准口 5000 不受影响,故"其它服务没问题")。修复:把前端经 server-002 反代到标准 80 端口,用户访问 `http://192.168.1.90/` 即可。

**Architecture:** server-002(192.168.1.90,有线稳定)上已有的 nginx 容器 `akg-proxy` 反代 `http://192.168.1.83:43231`。本轮把它的宿主端口从 8321 改为 80(标准 HTTP 口,网络策略几乎不拦)。数据流:用户浏览器 → `192.168.1.90:80` → nginx 容器 → `http://192.168.1.83:43231`(Vite 前端)→ `/api/*` 经 Vite proxy → `192.168.1.83:43230`(后端)。

**Tech Stack:** nginx:stable(docker 容器)、Linux 网络(ss/curl)。

**Risks:**
- server-002:80 未来被其它服务抢占 → 缓解:`--restart unless-stopped` + 当前确认空闲。
- 若用户连 192.168.1.90 都不可达(极低概率,有线机)→ 缓解:T2 验证后若仍失败,提供 SSH 隧道兜底。

---

### Task 1: 把反代迁移到 server-002:80 标准端口

**Depends on:** None
**Files:** 无(容器配置)

- [ ] **Step 1: 重建 akg-proxy 容器,宿主端口映射到 80 — 用标准 HTTP 端口避开高位端口拦截**

```bash
ssh local-server-002 "docker rm -f akg-proxy && docker run -d --name akg-proxy --restart unless-stopped -p 80:80 nginx:stable"
```

- [ ] **Step 2: 写入反代配置 — 把根路径代理到前端 43231**

```bash
ssh local-server-002 "docker exec akg-proxy sh -c \"cat > /etc/nginx/conf.d/akg.conf <<'EOF'
server {
  listen 80;
  server_name _;
  location / {
    proxy_pass http://192.168.1.83:43231;
    proxy_set_header Host \\\$host;
    proxy_set_header X-Real-IP \\\$remote_addr;
    proxy_set_header X-Forwarded-For \\\$proxy_add_x_forwarded_for;
    proxy_http_version 1.1;
    proxy_set_header Upgrade \\\$http_upgrade;
    proxy_set_header Connection upgrade;
  }
}
EOF
rm -f /etc/nginx/conf.d/default.conf
nginx -t && nginx -s reload\""
```

- [ ] **Step 3: 验证 server-002:80 反代生效**

```bash
ssh local-server-002 "curl -sf --max-time 5 http://localhost/ -o /dev/null -w 'HTTP %{http_code}\n'"
```

Expected:
  - Exit code: 0
  - 输出 `HTTP 200`

- [ ] **Step 4: 提交**(无代码变更,跳过)

---

### Task 2: 端到端验证用户可访问的 URL

**Depends on:** Task 1
**Files:** 无

- [ ] **Step 1: 从本机(.83)经 server-002:80 访问前端**

```bash
curl -sf --max-time 6 http://192.168.1.90/ -o /dev/null -w "http://192.168.1.90/ -> HTTP %{http_code}\n"
```

Expected:
  - Exit code: 0
  - 输出 `HTTP 200`

- [ ] **Step 2: 验证 /api 代理打通后端**

```bash
curl -sf --max-time 6 http://192.168.1.90/api/v1/graph/stats | head -c 200
```

Expected:
  - Exit code: 0
  - 输出包含 `success` 和 `totalNodes`(145)

- [ ] **Step 3: 确认 80 端口对局域网监听 0.0.0.0**

```bash
ssh local-server-002 "ss -tlnp | grep ':80 '"
```

Expected:
  - 输出 `0.0.0.0:80` LISTEN(对外可达,非仅 127.0.0.1)

- [ ] **Step 4: 提交**(无代码变更,跳过)
