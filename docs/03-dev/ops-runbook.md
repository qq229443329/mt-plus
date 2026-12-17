# 运维手册（值班用）

> 文档编号：`mtrbac-ops-runbook-v1.0` ｜ 阶段：G5 发布准备 ｜ 日期：2026-12-09
> **读者**：一线运维 / 值班工程师。目标：**凌晨三点出问题，照着做就能定位与处置**。
> 配套文档：`deployment-notes.md`（部署与配置）、`datasource-verification.md`（多数据源取证）、`dev-log.md`（开发侧细节）。

---

## 0. 30 秒速查

| 症状 | 先看这里 |
|---|---|
| 服务起不来 | §3.1 ~ §3.4 |
| 接口大面积 503 | §3.5 |
| 接口大面积 401 | §3.6 |
| 中文乱码 | §3.7 |
| 多实例偶发 401 | §3.8 |
| Redis 挂了会怎样 | §4（**必读**） |
| 容量/性能基线 | §5 |

---

## 1. 启动后必查清单（每次发布/重启都做）

```bash
# ① 启动横幅：确认连的是哪个库（密码已脱敏）
grep -A2 "Active profiles" app.log
#   期望：Active profiles: [mysql]
#         Datasource URL : jdbc:mysql://...&password=***（或独立 password 属性）

# ② 健康检查
curl -s http://127.0.0.1:8090/actuator/health
#   期望：{"status":"UP","groups":["liveness","readiness"]}
curl -s http://127.0.0.1:8090/actuator/health/readiness   # 期望 {"status":"UP"}

# ③ 表结构校验（F-62）——没有这行说明校验没跑或没过
grep "启动期表结构校验通过" app.log
#   期望：启动期表结构校验通过：12 张业务表均含 tenant_id，唯一索引均以 tenant_id 为最左前缀，@DataScope 列均存在

# ④ 启用主从时：必须出现装配日志（没有这行 = 读写分离没生效）
grep "读写分离已装配" app.log

# ⑤ 日志无 ERROR
grep -c " ERROR " app.log        # 期望 0（或仅已知可忽略项）

# ⑥ 冒烟一条业务链路
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/api/auth/captcha   # 期望 200
```

**发现 `Active profiles: [h2]` 或 ⚠️ H2 横幅 → 立即停止**：说明跑在内存演示库上，数据会丢（DEP-8）。

---

## 2. 健康检查与 K8s 探针

| 端点 | 用途 | 说明 |
|---|---|---|
| `/actuator/health` | 综合健康 | 含 `db`（主库）与 `redis` 指示器；`show-details: never`，只返回 `{"status":"UP"}` |
| `/actuator/health/liveness` | **存活**探针 | 进程是否还能处理请求；失败 → K8s 重启 Pod |
| `/actuator/health/readiness` | **就绪**探针 | 是否可接流量；失败 → K8s 摘掉流量但不重启 |

```yaml
# K8s 探针建议值（单实例启动实测 ~7~9s）
livenessProbe:
  httpGet: { path: /actuator/health/liveness, port: 8090 }
  initialDelaySeconds: 40      # 留足 JVM + Spring 启动时间
  periodSeconds: 15
  timeoutSeconds: 3
  failureThreshold: 3
readinessProbe:
  httpGet: { path: /actuator/health/readiness, port: 8090 }
  initialDelaySeconds: 25
  periodSeconds: 10
  timeoutSeconds: 3
  failureThreshold: 3
```

> **为什么 liveness 的 initialDelay 要比 readiness 长**：启动期读不到 Redis/DB 是暂时的，
> 若 liveness 太早开始探测会把"正在启动"误判成"已死"而反复重启，形成重启风暴。

---

## 3. 常见故障处置手册

> 格式：**现象 → 诊断命令 → 处置动作 → 升级联系人**

### 3.1 启动失败：未指定 profile

| 项 | 内容 |
|---|---|
| **现象** | 进程立刻退出；日志 `java.lang.IllegalStateException: 未指定 profile，拒绝启动。请显式设置 MT_PROFILE=mysql\|rw\|full...`；Tomcat 未绑定端口 |
| **诊断** | `env \| grep MT_PROFILE`；`grep "未指定 profile" app.log` |
| **处置** | 设置 `MT_PROFILE=mysql`（或 `rw`/`full`）后重启。**不要**改配置给 profile 加默认值绕过 |
| **升级** | 应用负责人（开发）。这是刻意设计（DEP-8），不是 bug |

### 3.2 启动失败：`CannotFindDataSourceException`（P-01）

| 项 | 内容 |
|---|---|
| **现象** | `CannotFindDataSourceException: dynamic-datasource can not find primary datasource` |
| **诊断** | 检查 `application-<profile>.yml`：`spring.datasource.dynamic.primary: master` 是否存在；`dynamic.datasource.master` 块是否缺失（如 profile 文件被裁剪） |
| **处置** | 补回 `primary: master` 与 `master` 数据源块；确认 `strict: true` 未被改动（DEP-1/2） |
| **升级** | 应用负责人 |

### 3.3 启动失败：YAML 密码含 `@` 未加引号

| 项 | 内容 |
|---|---|
| **现象** | 启动即报 YAML 解析错误，如 `mapping values are not allowed here` / `found character '@' that cannot start any token` |
| **诊断** | 查看启动第一屏异常；`grep -n 'password' application-*.yml` |
| **处置** | 密码值加双引号：`password: "Yxl06@@Mysql"`。环境变量注入时也确认外层引号正确 |
| **升级** | 应用负责人（若引号已加仍失败，可能是特殊字符需整体加单引号） |

### 3.4 启动失败：F-62 表结构校验失败

| 项 | 内容 |
|---|---|
| **现象** | 启动中断，日志 `TableVerifyException` / `启动期表结构校验无法执行` / `表结构校验不通过` |
| **什么情况会触发** | ① 某张 `sys_*`/`biz_*` 表缺 `tenant_id` 列；② 唯一索引未以 `tenant_id` 为**最左前缀**（如 `uk_code(code)` 而非 `uk(tenant_id,code)`）；③ `@DataScope` 声明的 `dept_id`/`create_by` 列不存在；④ 数据库连不上（**注意**：主从启用时若从库不可达，早期版本会因此报"从库不可用"） |
| **诊断** | `grep -A5 "表结构校验" app.log`；按报错表名执行 `SHOW CREATE TABLE <table>` 核对 |
| **处置** | 补齐 `tenant_id` / 调整唯一索引顺序 / 补列；若因从库不可达 → 检查 `MT_SLAVE_URL` 与从库连通性 |
| **升级** | 应用负责人 + DBA。**不要**通过关闭校验绕过（会放行跨租户数据风险） |

### 3.5 运行期 503 `A0110`

| 项 | 内容 |
|---|---|
| **现象** | 某个模块接口返回 `{"code":"A0110","msg":"服务暂不可用，请稍后重试"}`，其它接口正常 |
| **含义** | **这是 F-47/F-46 的正常降级表现，不是 bug**：模块库未配置/不可达，或从库不可达（读写分离按规则**不降级**到主库） |
| **诊断** | ① 看日志 `逻辑库未配置：key=demo` 或 `从库不可用，按 F-46 规则不降级到主库`；② `telnet <host> <port>` 测连通；③ 核对 `MT_DEMO_URL` / `MT_SLAVE_URL` |
| **处置** | 恢复对应库的连接；若该模块本不该启用 → 关闭 `mt.datasource.demo.enabled`。**不要**为消除 503 而把 `strict` 改 false（会导致写错库） |
| **升级** | DBA（库故障）/ 应用负责人（配置问题） |

### 3.6 运行期大量 401 `A0230`

| 项 | 内容 |
|---|---|
| **现象** | 用户反馈"刚登录就被踢"，接口返回 `401 A0230 登录状态已失效，请重新登录` |
| **诊断** | ① `redis-cli -h <host> -a <pwd> -n 5 PING`；② `redis-cli ... -n 5 KEYS 'mt:sess:*' \| head`；③ 检查是否刚重启过 Redis / 是否切换了 `MT_REDIS_DATABASE`；④ 应用日志有无 `RedisConnectionFailureException` |
| **处置** | 恢复 Redis；确认 db 索引与密码未变。**Redis 数据丢失后会话无法恢复，只能让用户重新登录**（这是设计使然，不是可修复的缺陷） |
| **升级** | 应用负责人 + 中间件负责人 |

### 3.7 中文乱码（P-02）

| 项 | 内容 |
|---|---|
| **现象** | 菜单/租户名显示为"涓汉涓績"这类乱码 |
| **诊断** | ① 确认启动参数含 `-Dfile.encoding=UTF-8`；② 若用过 `spring.sql.init`，确认 `spring.sql.init.encoding: UTF-8`；③ 查库：`SELECT menu_name FROM sys_menu WHERE menu_id=1800;` |
| **处置** | 用正确字符集重新导入种子脚本（脚本内已 `SET NAMES utf8mb4`）；应用启动固定加 `-Dfile.encoding=UTF-8` |
| **升级** | 应用负责人 |

### 3.8 多实例部署下偶发 401 / 权限不生效

| 项 | 内容 |
|---|---|
| **现象** | 单实例正常，多实例后"有时能访问有时 401"，或改权限后部分实例不生效 |
| **根因** | ① `mt.cache.store` / `mt.session.store` 用了 `memory`（DEP-4）；② `MT_INTERNAL_SECRET` 各实例不一致 |
| **诊断** | `curl /actuator/health` 逐个实例对比；确认配置文件里 `store: redis`；对比各实例环境变量 `MT_INTERNAL_SECRET` |
| **处置** | 统一改为 `redis`；`MT_INTERNAL_SECRET` 全实例统一为同一强随机值 |
| **升级** | 应用负责人 |

### 3.9 其它（速查）

| 现象 | 诊断 | 处置 |
|---|---|---|
| `Port 8090 was already in use` | `netstat -ano \| findstr 8090` | 释放端口或改 `server.port` 并同步网关/探针 |
| 访问不存在接口返回 `404 A0203` | —— | **正常**（未知路径统一 404；若 `500 A0100` 才是异常） |
| 写操作返回 `400 A0220` | 请求体是否带 `tenantId` | 前端不得在业务请求体传 `tenantId`（仅 A7/T5/T6 允许） |
| 改权限后不生效 | 是否超过 5 秒 | 正常 ≤50ms；若长期不生效查 Redis 权限版本号键 `mt:perm:ver:*` |
| `/actuator/health` 503 且日志 Redis `NOAUTH` | Redis 密码/地址错 | 修 `MT_REDIS_PASSWORD`；不接 Redis 的 profile 设 `management.health.redis.enabled: false` |

---

## 4. Redis 故障的影响面（**决定应急预案，必读**）

**结论：Redis 是本系统的强依赖，不是可选缓存。Redis 不可用 ≈ 系统整体不可用（对外表现为大面积 503/401），不是"降级运行"。**

| 依赖项 | Redis 挂了的影响 | 是否可降级 |
|---|---|---|
| **会话存储** | 所有用户会话失效，全部接口 `401 A0230` | ❌ 不可（鉴权链强依赖） |
| **权限版本号 + 权限缓存** | 无法计算权限 → 所有需权限接口失败 | ❌ 不可 |
| **数据范围版本号 + 缓存** | 无法计算数据范围 → 查询失败（不会"放开全部数据"，这是刻意的安全设计） | ❌ 不可 |
| **验证码** | 无法登录（`A0233` 类错误） | ❌ 不可 |
| **登录失败计数 / 锁定** | 无法防暴力破解 → 登录链路报错 | ❌ 不可 |
| **租户状态 / 租户参数缓存** | 无法判定租户启停与参数 | ❌ 不可（会回源 DB，但版本号机制仍依赖 Redis） |

**应急预案**：
1. Redis 故障时**不要**尝试把 `store` 切到 `memory`（多实例下会造成会话/权限不一致，比不可用更危险）；
2. 优先恢复 Redis（主从/哨兵/持久化按中间件团队预案）；
3. Redis 数据丢失后**会话不可恢复**，需公告用户重新登录；
4. 若为单实例且确认只是短暂抖动，可等待自动恢复（客户端 3s 超时，请求会快速失败而非堆积）。

> **Redis 的 db 索引必须独立**（本项目用 `db5`，禁止 `db0`）：与其它业务共库可能被 `FLUSHDB`/误删波及（DEP-5）。

---

## 5. 容量与性能基线

### 5.1 已知性能数字（本机单实例实测）

| 场景 | 实测 | 备注 |
|---|---|---|
| 登录接口 P95 | **137 ms** | E3 压测结果 |
| 权限/数据范围变更生效 | **17 ~ 50 ms** | 远优于 5 秒门槛（版本号机制，无需重新登录） |
| 应用冷启动 | **6.6 ~ 9.0 s** | 含表结构校验 |
| 单实例 JVM 建议 | `-Xms512m -Xmx512m`（当前）～ `-Xmx1g` | 需按实际并发压测后调整 |

### 5.2 单实例承载建议

- 本系统为**无状态应用**（会话在 Redis），可水平扩展；扩容前先确认 DEP-4（`store: redis`）已满足。
- 数据库连接池：主库 `maximum-pool-size: 20`（默认），从库 20，模块库 10。**单实例建议并发上限 ≈ 连接池总量 × 3**；超出后表现为请求排队（`connection-timeout: 3000` 超时 → 503）。
- 多实例部署时，总连接数 = 实例数 × 单实例池上限，务必先与 DBA 核对 MySQL `max_connections`。

### 5.3 全表扫描 / 大结果集风险点

| 风险点 | 说明 | 运维注意 |
|---|---|---|
| **平台上下文跨租户聚合列表**（在线会话 O1、登录日志 O2、操作日志 O3、用户/租户列表） | 平台管理员（`currentTenantId=0`）走"跨租户聚合"路径，会话列表依赖 **Redis 键扫描**，**上限 1000 个会话键** | 会话数接近 1000 时列表会截断；**不要**在生产频繁刷新该页面 |
| 日志表（`sys_login_log` / `sys_oper_log`） | 无自动清理（见已知限制），数据量随时间线性增长 | 需 DBA 定期归档；查询默认限 7 天、最大 90 天 |
| 菜单树 / 部门树 | 一次性加载整棵树（平台模板 **63** 菜单量级，可接受） | 若租户菜单量级到千级需评估分页/懒加载 |
| 无索引的模糊查询 | 用户/角色/字典列表的 `LIKE '%kw%'` 无法用索引 | 关键字过长或表数据量大时变慢，必要时限流 |

---

## 6. 变更与回滚要点（详见 G5 发布文档）

- **应用回滚**：镜像/jar 回滚即可，但需先确认"数据库 schema 是否向后兼容"（本期无 Flyway，见 `release-verification.md` §4）。
- **数据回滚**：逻辑删除（`del_flag=2`）可用 SQL 恢复，见 `release-verification.md` §3。
- **回滚前必做**：确认目标版本与当前库结构兼容；备份 `sys_*` 关键表。
