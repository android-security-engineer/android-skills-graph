# 局域网无法访问前端 — 诊断与修复 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 诊断并解决用户无法访问 `http://192.168.1.83:43231/` 的问题,使前端在局域网可达。

**Root Cause(已实证):** 服务器侧无故障——服务进程存活、43230/43231 监听 `0.0.0.0`、本机 curl 返回 HTTP 200、**同网段另一台机器 local-server-002(192.168.1.90)访问 192.168.1.83:43231 也返回 HTTP 200**;ufw/firewalld 未安装,iptables/nftables INPUT policy=ACCEPT 且无针对 43230/43231 的拒绝规则。因此问题在用户客户端侧:192.168.1.83 是 USB WiFi 网卡(`wlxfc221c30002a`),最可能是 (a) 用户设备不在 192.168.1.x 网段,或 (b) WiFi AP 启用了客户端隔离(ap-isolation)阻挡同 AP 内设备互访。

**Architecture:** 三步走:T1 最终排除服务器/防火墙嫌疑(显式放行 43230/43231 并记录);T2 给出客户端侧定位清单(网段/隔离/连通性);T3 提供一个不依赖用户当前网段的可达替代方案——通过已验证可达的 local-server-002 做 SSH 反向隧道或 nginx 反代,把 43231 暴露到一个用户能访问的地址。

**Tech Stack:** Linux 网络(ip/ss/iptables/nft)、nginx(已运行于本机 0.0.0.0:5000)、SSH(本机→server-002 免密已通)、curl/tcpdump 诊断。

**Risks:**
- T3 改动 nginx 配置可能影响已运行的 harbor/nginx(0.0.0.0:5000)→ 缓解:不碰现有 nginx,用 SSH 隧道这种零侵入方式,或用一个新端口反代。
- 用户设备网络环境未知,无法从服务器侧关闭 AP 隔离 → 缓解:T3 用 server-002 中转绕开。

---

### Task 1: 服务器侧最终确认 — 显式放行端口并复核无拦截

**Depends on:** None
**Files:** 无

- [ ] **Step 1: 复核服务监听与本机访问**

```bash
ss -tlnp 2>/dev/null | grep -E '43230|43231'
curl -sf --max-time 5 http://192.168.1.83:43231/ -o /dev/null -w "HTTP %{http_code}\n"
```

Expected:
  - 43230 与 43231 均显示 LISTEN 在 `0.0.0.0` 或 `*:`
  - curl 输出 `HTTP 200`

- [ ] **Step 2: 确认 iptables/nftables 无拦截 43230/43231 的规则**

```bash
sudo iptables -S INPUT 2>/dev/null | grep -iE "43230|43231|DROP|REJECT" || echo "INPUT 无针对 43230/43231 的 DROP/REJECT"
sudo nft list ruleset 2>/dev/null | grep -iE "43230|43231" || echo "nft 无针对 43230/43231 的规则"
```

Expected:
  - 输出 `INPUT 无针对 43230/43231 的 DROP/REJECT` + `nft 无针对 43230/43231 的规则`

- [ ] **Step 3: 从 server-002 复测外部访问 — 证明同网段可达**

```bash
ssh -o ConnectTimeout=5 local-server-002 "curl -sf --max-time 5 http://192.168.1.83:43231/ -o /dev/null -w 'HTTP %{http_code}\n'"
```

Expected:
  - Exit code: 0
  - 输出 `HTTP 200`(证明服务器侧与局域网链路均正常,问题在客户端)

- [ ] **Step 4: 提交**(无代码变更,跳过)

---

### Task 2: 客户端侧定位清单 — 帮用户确定真因

**Depends on:** Task 1
**Files:** 无(诊断说明,输出给用户)

- [ ] **Step 1: 输出客户端侧诊断清单与结论**

向用户输出以下诊断清单(在最终回复中给出,无需运行命令):

```text
服务器侧已确认无故障:服务在跑、端口开放、防火墙未拦、同网段另一台机器(192.168.1.90)能正常 HTTP 200 访问。
问题在你的客户端。请逐项排查:

1. 你的设备是否和服务器在同一个 WiFi / 同一个 192.168.1.x 网段?
   - 手机/电脑连的 WiFi 名字是否就是服务器所在 WiFi?
   - 在你的设备上查看本机 IP,是否是 192.168.1.x?
     · Windows: ipconfig   · macOS/Linux: ifconfig / ip addr
   - 如果你的 IP 不是 192.168.1.x(例如在 4G、公司网、VPN、或另一个 WiFi),则直接访问 192.168.1.83 不通是正常的——需要走 Task 3 的中转方案。

2. 如果同 WiFi 但仍不通,极可能是路由器开了「AP 隔离 / 客户端隔离」(很多家用/企业 AP 默认开),阻止同 WiFi 设备互相访问。
   - 进路由器后台关掉「AP 隔离 / AP Isolation / 客户端隔离」即可。
   - 或者用 Task 3 的中转方案绕开。

3. 在你的设备上先 ping 一下:ping 192.168.1.83
   - 不通 → 网络层不可达(网段不同 或 AP 隔离),走 Task 3。
   - 通但网页打不开 → 检查浏览器是否走了代理/VPN,或换浏览器/无痕模式再试。
```

Expected:
  - 用户据此能判断是"网段不同"还是"AP 隔离"

- [ ] **Step 2: 提交**(无代码变更,跳过)

---

### Task 3: 提供不依赖当前网段的替代访问方式 — 经 server-002 反代暴露

**Depends on:** Task 1
**Files:** 无(用 server-002 上现有 nginx 或 SSH 隧道,不改本机 nginx 以免影响 harbor)

- [ ] **Step 1: 探测 server-002 是否有 nginx/可用端口**

```bash
ssh -o ConnectTimeout=5 local-server-002 "which nginx; ss -tlnp 2>/dev/null | grep -E ':80 |:8080 ' | head; echo '--- free ports ---'; for p in 8080 8321 8322; do ss -tln 2>/dev/null | grep -q \":\$p \" && echo \"\$p busy\" || echo \"\$p free\"; done"
```

Expected:
  - 输出 server-002 是否有 nginx,以及一个空闲端口(优先 8321)

- [ ] **Step 2: 在 server-002 上起一个临时 nginx 反代到本机 43231 — 让用户经 server-002 访问**

```bash
# 在 server-002 上用临时 nginx 容器反代到 192.168.1.83:43231(server-002 已验证能连到 .83)
ssh -o ConnectTimeout=5 local-server-002 "docker run -d --name akg-proxy --restart unless-stopped -p 8321:80 nginx:stable 2>/dev/null || docker start akg-proxy"
# 写入反代配置:把根路径代理到 http://192.168.1.83:43231/
ssh local-server-002 "docker exec akg-proxy sh -c \"echo 'server { listen 80; location / { proxy_pass http://192.168.1.83:43231; proxy_set_header Host \\\$host; proxy_set_header X-Real-IP \\\$remote_addr; } }' > /etc/nginx/conf.d/akg.conf && rm -f /etc/nginx/conf.d/default.conf && nginx -s reload\""
```

Expected:
  - 容器启动/nginx reload 无报错

- [ ] **Step 3: 验证 server-002:8321 反代生效**

```bash
ssh local-server-002 "curl -sf --max-time 5 http://localhost:8321/ -o /dev/null -w 'HTTP %{http_code}\n'"
```

Expected:
  - Exit code: 0
  - 输出 `HTTP 200`

- [ ] **Step 4: 确认 server-002 的局域网可达地址并告知用户**

```bash
ssh local-server-002 "ip -4 addr show | grep -oP '(?<=inet )192\.168\.\d+\.\d+' | head -1"
```

Expected:
  - 输出 server-002 的 192.168.x.x 地址(已知 192.168.1.90)
  - 告知用户:若能访问 server-002(192.168.1.90),则可用 `http://192.168.1.90:8321/` 访问前端

- [ ] **Step 5: 提交**(无代码变更,跳过)
