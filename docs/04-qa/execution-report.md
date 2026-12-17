# 测试执行报告（G4）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-er-v0.1（**骨架，待执行填充**） |
| 阶段 | G4 测试（执行部分） |
| 版本 | v0.1（2026-12-09 建立骨架，结果列全部留空） |
| 主责 | qa |
| 关联资产 | [`./test-plan.md`](./test-plan.md)（准入/准出、环境矩阵）、[`./test-cases.md`](./test-cases.md)（245 条用例）、[`./security-matrix.md`](./security-matrix.md)（180 格矩阵）、[`./automation/`](./automation/)（脚本 + SQL/Redis 断言） |
| 填写规则 | ① 只填**实测值**，不写"应通过/大概通过"；② 每个数字必须有证据链接（报告 CSV/JSON、SQL 输出、Redis 输出、日志片段）；③ 失败项必须能追到缺陷单编号；④ 跳过（SKIP）必须写原因与补齐计划 |

---

## 0. 执行总览

| 项 | 值 |
|---|---|
| 执行轮次 | 第 1 轮：E1 ✅ / E2 ✅ / **复验轮 ✅** / **E3 部分（1/3 形态，被 BUG-005 阻断）** |
| 执行时间 | E1 16:31~16:34（H2）／E2 16:44~17:06（MySQL+Redis）／复验轮 17:1x~17:30／E3 17:2x |
| 执行人 | qa |
| **后端版本（本轮结论依据）** | **jar = dev `131631e`**，54.9 MB，mtime **2026-12-09 17:20:23**；启动横幅 `Active profiles: [mysql]` + `Datasource URL: jdbc:mysql://127.0.0.1:3306/mtrbac...`（已断言，防环境错配） |
| 历史 jar（仅 E1/E2 首轮） | 16:27 与 16:44 两个中间版本；**E2 首轮的 5 个失败已在 131631e 上复验通过**，见 §2.5 |
| 用例总数 | 245（AC 196 + 补充 49） |
| **自动化累计执行** | **225 条断言**（E1 72 + E2/复验 77 + E3 探针 76 项） |
| 复验轮结果（131631e） | `run-smoke` **18/18**、`run-security` **35/35**、`run-crud` **24/24** = **77/77 = 100%** |
| 缺陷 | **累计 8 项缺陷 + 4 条观察**：P0 2（BUG-001、BUG-004、**BUG-007**）→ 全修；P1 3（BUG-003、BUG-005、**BUG-008**）→ 全修；P2 2（BUG-002、OBS-004）→ 全修；P3 3（OBS-001/002 已修、OBS-003 已裁决记录）。**当前 P0/P1 = 0** |
| **M3 度量** | **3/3 形态启动成功** ✅（`mysql` / `rw`[`rw,mysql`] / `full`[`full,mysql,rw`]） |
| **最终复验（jar 18:03:17 / `1255d61`）** | `run-smoke` **24/24**（含 67 端点探针 + 个人中心 5 条）、`run-security` **35/35**、`run-crud` **24/24** = **83/83 = 100%**；E3-b 五条 AC 全通过；E3-c 快速回归全绿 |
| 准出结论 | **建议准出（Go）** —— P0/P1 清零，M1/M2/M3 全部达成，X-5/X-6/X-7/X-9/X-10 达标；**X-1 的 13 条 UI AC 不由 QA 自动化覆盖**（已由 Lead 安排前端手工验收，`docs/04-qa/ui-acceptance.md` 13/13 静态自检通过），X-2 的 180 格全量手工回填列为 G5 观察项 |

---

## 1. 准入检查（`test-plan.md` §6.1 A-1~A-7）

| # | 条件 | 实测 | 结论 | 证据 |
|---|---|---|---|---|
| A-1 | `mvn -o clean verify` 成功且 `Tests run ≥ 114`（B2 累计） | Tests run = __ | 通过 / 不通过 | 构建日志：__ |
| A-2 | 66 个端点可达、`/v3/api-docs` 分组齐全 | __/66 | | __ |
| A-3 | E1/E2 启动成功 + 8 项环境自检全绿 | __/8 | | __ |
| A-4 | 测试账号矩阵就绪（`seed-test-data.sql`） | __ | | __ |
| A-5 | `run-smoke.ps1` 通过 | 通过 __/__ | | __ |
| A-6 | 无 P0 阻塞缺陷 | P0 = __ | | 缺陷单 §8 |
| A-7 | 三份 profile（`shared`/`rw`/`full`）配置就绪 | __ | | 配置 diff：__ |

### 1.1 环境自检明细（`test-plan.md` §4.2 E-1~E-8）

| # | 检查项 | 期望 | 实测 | 结论 |
|---|---|---|---|---|
| E-1 | 无 `mt-admin` 残留进程 | 无 | | |
| E-2 | 启动日志无 `CannotFindDataSourceException`（P-01） | 0 命中 | | |
| E-3 | `spring.datasource.dynamic.strict=true`（P-13/DEP-1） | true | | |
| E-4 | `sys_menu(1800).menu_name='个人中心'`（P-02） | 个人中心 | | |
| E-5 | `sys_menu`/`sys_role`/`sys_role_menu` 行数 | 48 / 4 / 98（**G4 快照**；**seed v1.2：63 / 4 / 128**） | | |
| E-6 | 权限码去重数 | 45（**现行 ≥60**） | | |
| E-7 | `GET /actuator/health` | `{"status":"UP"}` | | |
| E-8 | Redis db5 `PING` 且 `mt:sess:*` 干净 | PONG / 空 | | |

---

## 2. 按环境分节

### 2.1 E1 — H2 快速回归（**已执行，2026-12-09 16:31~16:34**）

| 项 | 值 |
|---|---|
| 启动方式 | `java -Dfile.encoding=UTF-8 -jar mt-admin-1.0.0.jar --spring.profiles.active=h2 --mt.auth.captcha-enabled=false --management.health.redis.enabled=false` |
| 存储 | InMemory `CacheStore` + `InMemorySessionStore`（P-08：会话在 `SessionStore`） |
| 启动耗时 | 8.7s（Tomcat 8090，profile `h2`），`/actuator/health` = `{"status":"UP"}` |
| 执行脚本 | `run-smoke.ps1`、`run-crud.ps1`、`run-security.ps1`（经 `run-utf8.ps1` 启动器，见 §12 工具适配说明） |
| 报告文件 | `automation/reports/run-smoke-20261209-163302.csv`、`run-crud-20261209-163320.csv`、`run-security-20261209-163409.csv`（同名 `.json` 为全量明细） |

| 脚本 | 用例数 | 通过 | 失败 | 跳过 | 通过率 |
|---|---|---|---|---|---|
| `run-smoke.ps1` | 18 | **17** | 0 | 1 | 94.4% |
| `run-crud.ps1` | 21 | **15** | 6 | 0 | 71.4% |
| `run-security.ps1` | 33 | **6** | 2 | 25 | 18.2% |
| **合计** | **72** | **38** | **8** | **26** | 52.8%（排除 SKIP 后 82.6%） |

**失败明细**

| 序号 | TC 编号 | 用例名 | 期望 | 实际 | 缺陷单 |
|---|---|---|---|---|---|
| 1 | CR-04 | 平台管理员切换到新租户上下文 | HTTP 200 + `currentTenantId=新租户` | **HTTP 500 `A0100`**（日志：`NoResourceFoundException: No static resource api/auth/tenant/switch`） | **BUG-001（P0）** |
| 2 | CR-09 | 给角色授权菜单（自动补齐祖先链） | `savedMenuIds ⊇ 提交集合` | HTTP 200，提交 3 条**仅保存 1 条**，未补齐祖先 | BUG-002（待确认，E2 复核） |
| 3 | CR-13 | 新用户登录（同租户编码） | HTTP 200 | HTTP 400 `A0233`（用户实际建在平台租户，因未切换成功） | BUG-001 连带 |
| 4 | CR-20 | 重置密码（旧失效/新可用） | 重置 200 + 旧 400 + 新 200 | 重置 200；旧 400 `A0233`；**新 400**（用户不在目标租户） | BUG-001 连带 |
| 5 | CR-21 | 停用后无法登录（`A0236`） | 停用 200 + 登录 401 `A0236` | 停用 200；登录 400 `A0233` | BUG-001 连带 |
| 6 | CR-24 | 停用并删除租户 | 停用 200 + 登录 403 `A0303` + 删除 200 | 停用 400；登录 400 `A0233`；删除 409 | BUG-001 连带 |
| 7 | SEC-14 | P-21 形态①（合法 `tenantId` 不得误报 `A0220`） | HTTP 200 | HTTP 500 `A0100`（`POST /auth/tenant/switch` 不存在） | BUG-001 连带 |
| 8 | SEC-50 | 平台管理员切租户后跨租户访问 → `A0302` | 切换 200 | 切换 HTTP 500 `A0100` | BUG-001 连带 |

**跳过明细（26 条，前置数据缺失，不计失败，E2 补齐后重跑）**

| 跳过项 | 原因 |
|---|---|
| SM-08 | H2 seed 仅 1 个租户（平台），AC-01-1 要求 `total≥2` |
| SEC-02~SEC-09、SEC-15、SEC-16、SEC-20~SEC-25、SEC-30、SEC-31、SEC-40~SEC-43、SEC-60、SEC-70、SEC-80、SEC-90 | H2 无 `tenantA`/`tenantB`/5 类范围账号；`/demo/product/page` 返回 503（h2 未配 demo 库）；无 `tenantB` 数据则无法构造"另一个租户"的伪造值 |

**E1 不适用项（明确标注，由 E2 覆盖）**

| 项 | 原因 |
|---|---|
| 多数据源跨库用例（P-27 相关、TC-155~167） | **E1 单库（H2 内存）必然通过但无意义** → E1 不适用，E2（`mysql` + `mtrbac_demo`）覆盖 |
| 数据范围/跨租户矩阵（180 格） | 需多租户多部门数据 → E1 不适用，E2 覆盖 |
| DB 断言（`sql-asserts.sql`）与 Redis 断言（`redis-asserts.txt`） | H2 + memory store 无外部 DB/Redis → E1 不适用，E2 覆盖 |

**证据链接**：`automation/reports/backend-e1.out.log`（启动 + `NoResourceFoundException` 栈）、`automation/reports/e1-evidence.txt`（启动行 / health / OpenAPI 46 路径清单 / `contains_switch=False`）

---

### 2.2 E2 — 真实 MySQL 8.0.31 + Redis 5.0.14.1（db5）**端到端（准出判定环境）**

| 项 | 值 |
|---|---|
| 启动方式 | `java -Dfile.encoding=UTF-8 -jar mt-admin-1.0.0.jar --spring.profiles.active=mysql --mt.auth.captcha-enabled=false` |
| 构建版本 | jar 2026-12-09 16:44:19（含 A7/A8 修复；`/v3/api-docs` 路径数 **48**，`contains_switch=True`） |
| 数据库 | `127.0.0.1:3306` / `mtrbac`（13 表）+ `mtrbac_demo`（demo_product） |
| 缓存 | Redis db5（真实，`cache.store=redis`、`session.store=redis`、`auth.tombstone-seconds=1800`） |
| 种子执行 | `seed-test-data.sql`→`mtrbac`（27 条语句全成功）；`seed-test-data-demo.sql`→`mtrbac_demo`（3 条全成功）；经 `automation/SqlTool.java`（JDBC 单文件，仅允许 `mtrbac`/`mtrbac_demo`） |
| 启动耗时 / 健康 | 11.9s；`/actuator/health = {"status":"UP"}`（含真实 Redis） |

#### 2.2.1 种子与 A-4 账号矩阵核对（**10/10 通过**）

| 账号 | 租户 | `/auth/me` currentTenant | `dataScope` 实测(期望) | 角色 |
|---|---|---|---|---|
| `admin` | platform | 0 | 1 (1) ✅ | 平台超级管理员 |
| `a_admin` | tenantA | 1 | 1 (1) ✅ | 租户管理员 |
| `a_scope1` | tenantA | 1 | 1 (1) ✅ | 范围1-全部 |
| `a_scope2` | tenantA | 1 | 2 (2) ✅ | 范围2-自定义部门 |
| `a_scope3` | tenantA | 1 | 3 (3) ✅ | 范围3-本部门 |
| `a_scope4` | tenantA | 1 | 4 (4) ✅ | 范围4-本部门及以下 |
| `a_scope5` | tenantA | 1 | 5 (5) ✅ | 范围5-仅本人 |
| `a_min` | tenantA | 1 | 5 (5) ✅ | 最小权限 |
| `b_admin` | tenantB | 2 | 1 (1) ✅ | 租户管理员 |
| `b_scope5` | tenantB | 2 | 5 (5) ✅ | 范围5-仅本人 |

库状态（**G4 执行时**）：3 个租户（0/1/2）；tenantA = 48 菜单 / 9 角色 / **81** 授权 / 2 部门 / 7 用户；tenantB = 48 / 8 / 80 / 2 / 2。重跑 `seed-test-data.sql`（v1.2 后）时期望 **63** 菜单副本、模板授权 **65** 行/租户（另加 QA 造数授权，tenantA 约 **96** 行 `sys_role_menu`）。部门祖先链 `101→(0,101)`、`201→(0,201)` 正确。

#### 2.2.2 P-27 回归（多数据源模块库路由）—— **通过**

| 断言 | 期望 | 实测 | 结论 |
|---|---|---|---|
| `GET /api/demo/product/page`（`a_admin` 会话） | HTTP 200 且返回 demo 库数据 | **HTTP 200 `00000`，total=4**（A-P1/A-P2/A-P3/A-P4） | ✅ 不是 500 |
| `mtrbac.demo_product` 行数 | **0** | **0** | ✅ 数据未误写主库 |
| `mtrbac_demo.demo_product` 行数 | 6（+2 历史残留，见 OBS-002） | tenant1=4 / tenant2=2 / tenant0=2（合计 8） | ✅ 数据确在模块库 |
| 数据范围即时生效（`a_scope5`） | 仅见本人创建 | total=1（仅 A-P3，`create_by=1115`） | ✅ D-QA-05 口径正确 |
| 租户隔离（`b_admin`） | 仅见租户 B | total=2（B-P1/B-P2） | ✅ |

#### 2.2.3 Lead 指定的 4 项切换回归 —— **4/4 通过**

| # | 检查 | 期望 | 实测 | 结论 |
|---|---|---|---|---|
| 1 | 切换后 `/auth/routers` 根节点为租户副本 | 根 ID > 1913 | 根 ID = **11000/11700/11800/11900**，节点范围 11000~11910，全部 >1913 | ✅ |
| 2 | 切换后写操作 `tenantId` 语义 | =当前租户 → 200；≠当前租户 → `400 A0220` | 带 `tenantId=1` 新增用户 → **200**（userId 2115）；带 `tenantId=0` → **400 A0220** | ✅ |
| 3 | 切换后平台视角字段 | 租户上下文 `tenantCode` 为空；切回平台有值 | 租户上下文首条 `tenantCode=空`；退出后首条 `tenantCode=platform` | ✅ |
| 4 | R9 契约字段 | `savedMenuIds` 含祖先（长度 4）+ `affectedUserCount` | `savedMenuIds=11200,11000,11201,11500`（长度 **4**，含祖先 11000）；`affectedUserCount=0`（新角色无绑定用户，合理） | ✅ BUG-002 确认已修 |

#### 2.2.4 脚本执行结果

| 脚本 | 用例数 | 通过 | 失败 | 跳过 | 通过率 |
|---|---|---|---|---|---|
| `run-smoke.ps1` | 18 | **18** | 0 | 0 | **100%** |
| `run-security.ps1` | 34 | **31** | 3 | 0 | 91.2% |
| `run-crud.ps1`（全链路，含切换） | 24 | **22** | 2 | 0 | 91.7% |
| **合计** | **76** | **71** | **5** | **0** | **93.4%** |

**失败明细**

| 序号 | TC 编号 | 用例名 | 期望 | 实际 | 缺陷单 |
|---|---|---|---|---|---|
| 1 | SEC-24 | 跨租户访问角色/菜单/部门/商品详情 | 4/4 `403 A0302` | 角色 `/system/role/2002`、菜单 `/system/menu/21000`、部门 `/system/dept/201` 均 **`404 A0203`**（商品详情正确 `A0302`） | **BUG-003（P1）** |
| 2 | SEC-70 | 租户停用后旧会话 → `403 A0303` | 停用 200 → 旧会话/重登录均 `403 A0303` | **停用请求本身 `400 A0220`**（见 BUG-004），故旧会话仍 `200`、重登录仍 `200` —— **用例被 BUG-004 阻塞，租户状态检查未被证伪** | BUG-004 连带（用例改判 BLOCKED） |
| 3 | CR-24 | 停用并删除租户 | 停用 200 + 登录 `403 A0303` + 删除 200 | 停用 **`400 A0220`**；登录 `400 A0233`；删除 `409 A0202` | BUG-004 连带 |
| 4 | CR-15 | 动态路由含"用户管理"菜单 | 树中含该菜单节点 | HTTP 200，但按 `perms` 匹配不到（**路由节点不含 `perms` 字段**，契约 A5 本来就没有） | 测试资产缺陷（已修，见 T-07） |
| 5 | SEC-16 | P-21 形态③ 嵌套/Map 携带 `tenantId` | 3/3 `400 A0220` | 顶层 → `A0220` ✅；`{"user":{...}}` → `400 A0200`（缺必填字段）；`{"data":{"tenantId":2},...}` → **200**（Jackson 忽略未知嵌套字段，落库 `tenant_id` = 会话租户 1，无篡改） | 测试资产过度断言（已修，见 T-08） |

#### 2.2.5 DB / Redis 断言留档

| 项 | 期望 | 实测 | 证据 |
|---|---|---|---|
| `mtrbac.demo_product` | 0 行 | **0** | `automation/reports/e2-sql-final.txt` |
| `mtrbac_demo.demo_product` | 6 行（+2 残留） | tenant1=4 / tenant2=2 / tenant0=2 | 同上 |
| tenantA 基线复原 | 7 用户 / 9 角色 / 81 授权 | **7 / 9 / 81** | 同上 |
| 会话墓碑（D-QA-02） | `A0236` + `tomb` 存在 | 停用后旧会话 `A0236`（SEC-90 ✅）、重新启用仍 `A0236` ✅、强制下线 `A0232`（SEC-60 ✅）、登出 `A0230`（SM-15 ✅） | `backend-e2.out.log` + SEC CSV |
| 安全事件留痕 | `A0302` 记 WARN | 日志中 `OwnershipChecker - 安全事件 A0302：跨租户访问 biz=sys_user, id=1115, tenant=0` 多次命中 | `backend-e2.out.log` |
| 租户切换审计 | 记 `TenantSwitchService` 日志 | `租户切换：operator=admin, ownerTenant=0, 0 -> 1/2/3`、`退出租户切换 1 -> 0（平台）` | 同上 |

**证据链接**：`automation/reports/run-smoke-*.csv`、`run-security-20261209-170311.csv`、`run-crud-20261209-170313.csv`、`e2-sql-final.txt`、`backend-e2.out.log`

---

### 2.3 E3 — 三形态（`shared` / `rw` / `full`，立项度量 M3）【**执行方案已就绪，待执行**】

> **环境事实（必须先写进结论）**：本机**只有一个 MySQL 实例**（无 Docker，环境基线 §1/§4）。
> `application-rw.yml` 的 `slave` 默认指向 `jdbc:mysql://127.0.0.1:3306/mtrbac`（**同实例同库**）。
> 因此 E3 的读写分离只能验证「路由决策 + 故障降级」，**不能验证物理主从的复制延迟**——
> 所有 E3 结论必须标注 **"非物理主从（同实例模拟）"**，不得据此宣称"已验证主从复制正确性"。

#### 2.3.1 三个形态的启动参数与断言（执行清单）

| 形态 | 启动参数 | 必须断言（可观测） | 关联 AC |
|---|---|---|---|
| **E3-a `shared`**（纯共享单库） | `--spring.profiles.active=mysql --mt.datasource.rw.enabled=false --mt.datasource.demo.enabled=false` | ① 启动成功 + health UP；② `/system/*` 全部 200；③ `/api/demo/product/page` → **503 `A0110`**（模块库未启用，`strict=true` 生效，P-13/AC-30-2）；④ `GET /system/user/page` 仍 **200**（其它模块不受影响）；⑤ 日志无 `CannotFindDataSourceException` | AC-30-2、AC-31-1、TC-160 |
| **E3-b `rw`**（共享 + 读写分离） | `--spring.profiles.active=rw`（`slave` = 同实例 `mtrbac`） | ① 启动成功 + health UP；② **写后同链路读一致**（新增商品后立即查详情，`productName` 一致，AC-29-1）；③ 与 `shared` 同条件列表 `total` 相同、ID 顺序一致（AC-29-2）；④ **从库故障注入**：把 `MT_SLAVE_URL` 指向不存在端口（如 `:3307/mtrbac`）→ 读请求 **503 `A0110`**、写请求 **200**（AC-29-3/29-4，F-46 规则 3「不降级」） | AC-29-1~29-4、TC-155~158 |
| **E3-c `full`**（三形态组合） | `--spring.profiles.active=full` | ① 启动成功 + health UP + 启动日志无 ERROR（AC-31-1）；② **P-27 复验**：`/api/demo/product/page` 返回 demo 库数据、`mtrbac.demo_product`=0、`mtrbac_demo.demo_product` 有数据；③ `run-crud.ps1` 全链路（AC-31-2）；④ `run-security.ps1` 跨租户 100% 拦截（AC-31-3）；⑤ 100 次 A/B 交替并发无串租户（AC-31-4） | AC-31-1~31-4、TC-159~165 |

#### 2.3.2 F-46 读写分离路由决策的验证手段（诚实口径）

| 手段 | 能证明什么 | 不能证明什么 |
|---|---|---|
| **故障注入**（slave 指向不存在实例） | 读请求确实**发往 slave**（否则不会 503）、写请求确实**只走 master**（仍 200） | 数据是否真的从从库读回（同实例同库无差异） |
| **写后读一致性**（AC-29-1） | 同一请求链路内读走主库（`RwContext` 写标记生效） | 跨请求、跨实例的主从延迟 |
| **事务内强制主库**（R-04） | 需事务型接口；当前对外接口无多语句事务的观测点 → **以单测 `RwRoutingDataSourceTest`（8 例）为准**，接口层记录为"不可直接观测" | — |
| **路由决策本身** | 单测 `RwRoutingDataSourceTest`（未启用恒主库 / 读写按意图 / 事务内强制 / `@ForceMaster` / 无从库 / 从库宕机不降级） | 生产真实主从拓扑 |

> **结论口径**：F-46 的**路由决策**由单测证明 + 故障注入在接口层交叉验证；**物理主从复制**未验证（环境限制），列入 G5 部署后验证项。

#### 2.3.3 首轮执行结果（BUG-005 修复前，jar mtime 17:20:23 —— **已被 §2.3.5 取代，保留作缺陷证据**）

| 形态 | 启动 | 结果 | 证据 |
|---|---|---|---|
| **`mysql`（共享库 + 模块库，= E3-a）** | ✅ 成功（4s，`Active profiles: [mysql]`，Datasource URL = `127.0.0.1:3306/mtrbac`） | ✅ `/system/user/page` 200；`/demo/product/page` **200 total=4**（模块库已配置）；`a_admin` 调 `/system/tenant/page` → **403 A0301**（正确）；启动日志 **0 ERROR** | `backend-e3-shared.out.log` |
| **`rw`（读写分离）** | ❌ **启动失败** | `InvalidConfigDataPropertyException: Property 'spring.profiles.include' imported from 'application-rw.yml' is invalid in a profile specific resource` | `backend-e3-rw.out.log` |
| **`full`（三形态组合）** | ❌ **启动失败** | 同源（`full` 内部 `include rw`，rw 文件非法） | `backend-e3-full.out.log` |
| `mysql,rw` / `mysql,rw,full`（逗号组合绕过） | ❌ **仍失败** | 该属性写在 `application-rw.yml` **文件内**，无论用哪种方式激活 rw 都会触发校验 | `backend-e3-mysql-rw.out.log` |
| **模块库不可达（AC-30-2 变体）** | ❌ 启动失败 | demo 数据源 `Failed to initialize pool: Communications link failure` → 整个应用起不来（**不是**"仅该模块 503"） | `backend-e3-shared-nodemo.out.log` |

**结论**：
1. **M3（三种形态各自启动成功）当前仅 1/3 达成** → 缺陷 **BUG-005（P1，阻断立项度量 M3）**；
2. AC-30-2 的"独立库**未配置**"场景由 dev 单测 `DemoUnavailableIT`（503 `A0110`）覆盖 ✅；但"**配置了但不可达**"会导致**启动失败**（OBS-004，P2 建议）；
3. F-46 读写分离的路由决策因此**无法在接口层验证**（形态起不来），仅能引用单测 `RwRoutingDataSourceTest`（8 例）。

**失败明细**

| 序号 | 项 | 期望 | 实际 | 缺陷单 |
|---|---|---|---|---|
| 1 | `rw` 形态启动 | 启动成功 + health UP（AC-31-1） | 启动失败：`spring.profiles.include` 在 profile-specific 文件中非法 | **BUG-005（P1）** |
| 2 | `full` 形态启动 | 同上 | 同源失败 | BUG-005 |
| 3 | 模块库不可达时系统可用性 | 仅该模块 503，其它 200 | 整个应用启动失败 | OBS-004（P2 建议） |

**证据链接**：`reports/backend-e3-{shared,rw,full,mysql-rw,shared-nodemo}.out.log`

#### 2.3.4 E3 已知风险与预案

| # | 风险 | 预案 |
|---|---|---|
| R-E3-01 | `application-mysql.yml` 里 `demo.enabled: true`，与 tech-spec §14「`shared`: `demo.enabled=false`」不一致 → 现成 profile 无法直接表达"纯共享单库" | E3-a 用**命令行覆盖** `--mt.datasource.demo.enabled=false` 构造；并在报告标注该配置偏差（待 Lead 决定是否回写 tech-spec） |
| R-E3-02 | slave 与 master 同实例同库 → 读写分离"数据层无差异" | 以**故障注入 + 单测**双证（见 §2.3.2），不宣称复制正确 |
| R-E3-03 | dev 若在 E3 期间跑 `mvn`，jar 会被替换导致进程死亡（T-14） | E3 执行前确认无 maven 构建；启动与用例放同一次调用 |
| R-E3-04 | `rw`/`full` 下 Redis 仍是 db5 单实例，权限缓存跨形态共享 | 每个形态启动前 `DEL mtrbac:*`（仅 db5）确保干净基线 |

#### 2.3.5 复跑结果（BUG-005 / OBS-004 修复后，jar mtime **2026-12-09 17:34:40**）—— **M3 = 3/3 形态启动成功**

| 形态 | 启动 | 横幅（已断言） | 业务断言 | 结论 |
|---|---|---|---|---|
| `mysql`（共享库 + 模块库） | ✅ 4s | `Active profiles: [mysql]` | `/system/*` 200；`/demo/product/page` 200 total=4；`a_admin` 调租户列表 `403 A0301`；**0 ERROR** | ✅ |
| **`rw`（读写分离）** | ✅ | `Active profiles: [rw, mysql]`（group 展开正确） | AC-29-1 写后读一致 ✅（`productName=写后读一致性`、`stock=7`）；AC-29-2 基线 total=4（ids 3,4,5,6）、写后 total=5 ✅；AC-29-4 写 200 ✅；**AC-29-3 ❌ 见下**；0 ERROR | ⚠️ 4/5 通过 |
| **`full`（三形态组合）** | ✅ 4s | `Active profiles: [full, mysql, rw]`（group 展开正确） | **0 ERROR**（AC-31-1）；captcha 200；**P-27** demo page 200 total=4（A-P1~A-P4，走独立库）；跨租户 用户/角色/部门 全 `403 A0302`；**AC-31-4：100/100 次 A/B 交替，0 错误、0 串租户**；AC-31-2 `run-crud` **24/24**；AC-31-3 `run-security` **34/35（1 SKIP、0 FAIL）** | ✅ 全绿 |

**AC-29-3（从库不可用 → 503 不降级）二次取证**

| 注入方式 | 读请求结果 | 说明 |
|---|---|---|
| `MT_SLAVE_URL` → `127.0.0.1:3307`（死端口） | **HTTP 200 `00000`**（期望 503 `A0110`） | 应用启动正常（Hikari 懒初始化，日志 `slave - Start completed` + `add a datasource named [slave] success`），但读仍成功 |
| `MT_SLAVE_URL` → `127.0.0.1:3306/mtrbac_absent_db`（**同实例、库不存在**） | **HTTP 200 `00000`** | 若读真的走 slave，查询必然 `Unknown database` → 503；返回 200 证明**读根本没走 slave** |

→ 判定：`rw` 形态下**读请求仍走主库**（或从库故障时静默降级到主库），F-46「写走主库、读走从库、从库故障 503 不降级」在**接口层未生效** → **BUG-006（P1）**。写入侧（AC-29-4）行为正确。

#### 2.3.6 X-5 性能冒烟（mysql profile，`run-smoke -Perf`）

| 项 | 阈值 | 实测 | 结论 |
|---|---|---|---|
| 登录 P95（串行 20 次） | ≤500ms | **137ms**（平均 109ms，成功 20/20） | ✅ 达标 |

证据：`reports/run-smoke-20261209-173657.csv`（SM-P1 行）。

---

### 2.4 待复验清单（dev 修复 BUG-004 / BUG-003 / OBS-002 后**必须**逐条复跑）

> 状态说明：`待复验` = 已有失败结论但根因已定位到某个缺陷，修复后需原样复跑并留证；不得直接改写为通过。

| # | 用例 | 当前结论 | 复验前提 | 复验断言（原样执行） | 关联缺陷 |
|---|---|---|---|---|---|
| 1 | **SEC-70** 租户停用后旧会话 → `403 A0303` | 待复验（被 BUG-004 阻塞：停用请求本身 `400 A0220`，无法构造场景） | BUG-004 修复 | ① 停用 200；② 旧会话 `403 A0303`；③ 停用后重新登录 `403 A0303`；④ 会话键**仍存在**（D-07 不删会话）；⑤ 启用后原会话恢复 `200` | BUG-004 |
| 2 | **CR-24** 停用并删除租户 | 待复验（同源） | BUG-004 修复 | ① 停用 200 + `sys_tenant.status=1` + 操作日志 `business_type=5`；② 停用后登录 `403 A0303`；③ 删除 200 + `del_flag=2` + `business_type=3` | BUG-004 |
| 3 | **TC-XT-01** 跨租户角色详情/改名/删除 | 待复验（现为 `404 A0203`） | BUG-003 修复 | 3 次均 `403 A0302`；`role_name`/`role_key`/`del_flag`/`update_time` 不变；`sys_role_menu`/`sys_user_role` 不变 | BUG-003 |
| 4 | **TC-XT-02** 跨租户菜单详情/改名/删除 | 待复验（现为 `404 A0203`） | BUG-003 修复 | 3 次均 `403 A0302`；`menu_name`/`perms`/`del_flag` 不变 | BUG-003 |
| 5 | **TC-XT-03** 跨租户部门详情/改父级/删除 | 待复验（现为 `404 A0203`） | BUG-003 修复 | 3 次均 `403 A0302`；`parent_id`/`ancestors`/`del_flag` 不变 | BUG-003 |
| 6 | **SEC-24**（脚本版，含商品） | 待复验（3/4 失败） | BUG-003 修复 | 角色/菜单/部门/商品 4/4 `403 A0302` 且 `data=null` | BUG-003 |
| 7 | **14 条受影响 AC**：AC-03-1~03-4、AC-04-1~04-3、AC-F03-1/F03-2、AC-28-1~28-6 | 待复验（无法执行） | BUG-004 修复 | 按 `test-cases.md` TC-036~TC-044、TC-149~TC-154 原样执行 | BUG-004 |
| 8 | **P-21 防过度修复回归**（Lead 重点） | 待新增/复跑 | BUG-004 修复 | ① **U3/U4/X3/X4 请求体带 `tenantId`（≠会话租户）仍必须 `400 A0220`**；② T5/T6 的 `tenantId`（=操作目标）→ 200；③ A7 的 `tenantId`（=切换目标）→ 200；④ 三者混用不得互相放开 | BUG-004 |
| 9 | **OBS-002** demo 种子行数 | 待确认 | dev 修种子 | demo 库按 tenant 维度：tenant1=4 / tenant2=2；`tenant_id=0` 残留 0 行（或脚本注释声明保留） | OBS-002 |
| 10 | **BUG-004 残留数据清理** | 待清理 | BUG-004 修复 | 删除 CRUD/探针造出的 `qa83214d`(tenant 3)、`qpc00ff1`(tenant 4)：停用 → 删除；确认 `sys_tenant` 仅剩 0/1/2 | BUG-004 |

### 2.5 复验轮结果（jar `131631e`，2026-12-09 17:1x~17:30）—— **77/77 = 100%**

| 脚本 | 用例 | 通过 | 失败 | 跳过 | 通过率 | 对比首轮 |
|---|---|---|---|---|---|---|
| `run-smoke.ps1` | 18 | **18** | 0 | 0 | **100%** | 持平（首轮已 100%） |
| `run-security.ps1` | 35 | **35** | 0 | 0 | **100%** | 31/34 → **全绿**（新增 SEC-15 扩到 8 端点、SEC-17 T5/T6 正向对照） |
| `run-crud.ps1` | 24 | **24** | 0 | 0 | **100%** | 22/24 → **全绿**（含 CR-24 全链路：建租户→切换→退出→停用→删除） |
| **合计** | **77** | **77** | **0** | **0** | **100%** | — |

**逐条复验结论（对应 §2.4 待复验清单）**

| # | 项 | 复验结果 |
|---|---|---|
| 1 | SEC-70 租户停用后旧会话 `A0303` | ✅ 通过：停用 200 → 旧会话 `403 A0303` → 重登录 `403 A0303`；启用后行为符合 D-07 |
| 2 | CR-24 停用并删除租户 | ✅ 通过：停用 200 + 登录被拒 + 删除 200（`del_flag=2`） |
| 3~5 | TC-XT-01/02/03（角色/菜单/部门跨租户） | ✅ 通过：**6/6** 探针确认——他租户 → `403 A0302`；本租户不存在 → `404 A0203` |
| 6 | SEC-24（4 资源跨租户详情） | ✅ 通过（4/4 `A0302`） |
| 7 | 14 条受影响 AC（AC-03/04/F03/28 系列） | ✅ 通过（CR-24 + SEC-70 + SEC-17 覆盖停用/启用/编辑/删除/停用后行为） |
| 8 | **P-21 防过度修复回归** | ✅ **U3/U4/X3/X4 带 `tenantId`(=0，≠会话租户) 全部 `400 A0220`**；T5/T6（操作目标）→ 200；A7（切换目标）→ 200 —— **防篡改未被整体放开** |
| 9 | OBS-002 demo 种子行数 | ✅ 修复：demo 库 tenant1=4 / tenant2=2 = **6 行**，`tenant_id=0` 残留 0 行 |
| 10 | BUG-004 残留租户 | ✅ 已清（`sys_tenant` 仅 0/1/2 + 本轮造出的已逻辑删除行） |
| 附 | **P-35 未知路径语义** | ✅ 验证：`GET /api/no/such/path` → **`404 A0203`**（不再 500 `A0100`），与 Lead 通知一致 |
| 附 | **启动横幅断言** | ✅ `Active profiles: [mysql]` + `Datasource URL: jdbc:mysql://127.0.0.1:3306/mtrbac...`（已纳入每轮前置断言，防"以为 E2 其实连 H2"） |

**本轮新增缺陷**：**BUG-005（P1，rw/full profile 无法启动，阻断 M3）**，见 §8；E3 因此只完成 1/3 形态。

---

## 3. 按模块汇总（245 条用例）

| 模块 | 用例区间 | 用例数 | 通过 | 失败 | 跳过 | 通过率 |
|---|---|---|---|---|---|---|
| 认证与会话 | TC-001~026 | 26 | | | | |
| 租户 | TC-027~052 | 26 | | | | |
| 组织 | TC-053~060 | 8 | | | | |
| 用户 | TC-061~095 | 35 | | | | |
| 角色 | TC-096~113 | 18 | | | | |
| 菜单与按钮权限 | TC-114~131 | 18 | | | | |
| 数据权限 | TC-132~142 | 11 | | | | |
| 多租户隔离与生命周期 | TC-143~154 | 12 | | | | |
| 多数据源 | TC-155~167 | 13 | | | | |
| 审计 | TC-168~176 | 9 | | | | |
| 前端（手工） | TC-177~184 | 8 | | | | |
| 工程化 | TC-185~196 | 12 | | | | |
| 踩坑回归 | TC-REG-01~24 | 24 | | | | |
| 字典补充 | TC-DICT-01~05 | 5 | | | | |
| 性能冒烟 | TC-PERF-01~03 | 3 | | | | |
| 越权矩阵补充 | TC-XT/XR/B2 | 11 | | | | |
| 权限时效 | TC-PERM-01~03 | 3 | | | | |
| 会话墓碑三码 | TC-SESS-01~03 | 3 | | | | |
| **合计** | — | **245** | | | | |

### 3.1 AC 覆盖口径（**禁止用脚本通过率冒充 AC 覆盖率**）

> 脚本通过率（E2 = 93.4%）统计的是**脚本断言条数**，其中包含大量补充用例（TC-REG/DICT/PERF/XT/XR/B2/PERM/SESS 共 49 条），**不等于 196 条 AC 的覆盖情况**。两者必须分开陈述。

| 口径 | 定义 | 当前值 |
|---|---|---|
| **A. 自动化可覆盖 AC** | 196 条 AC 中可用接口/脚本判定的部分 | **181 条**（排除 13 条纯 UI + 2 条需环境变更） |
| **B. 手工覆盖 AC** | 需浏览器 DOM/文案/交互验收，由 Lead 安排 UI 验收 | **13 条**：AC-24-1、AC-24-2、AC-34-1~34-4、AC-F53-1、AC-F53-2、AC-F55-1、AC-F55-2、AC-23-3（前端空态文案）、AC-23-5（侧边栏不渲染）、AC-11-5（空态文案） |
| **C. 环境级 AC** | 需改库/改配置/改代码才能构造，仅一次执行 | **2 条**：AC-35-2（临时移除 `tenant_id` 验证启动失败）、AC-F61-1/F61-2（空库初始化幂等，已在种子阶段验证） |
| **D. E1/E2 已通过（自动化）** | 脚本 + 探针实际断言通过 | **约 96 条**（含 P-27、三码、切换 4 项、X-9 相关 AC） |
| **E. 待复验（缺陷阻塞）** | 已有失败结论，等 BUG-003/004 修复后复跑 | **14 条**（AC-03-1~4、AC-04-1~3、AC-F03-1/2、AC-28-1~6） |
| **F. E3 待执行** | 多数据源形态相关 | **11 条**（AC-29-1~4、AC-30-1~3、AC-31-1~4） |
| **G. 其余待执行** | 审计、字典、角色/菜单/用户边界、工程化等 | **约 62 条**（复验轮 + E3 后统一补齐） |
| **AC 覆盖率（准出口径 X-1）** | 已通过 AC / 196 | **约 49%**（96/196）—— **未达 X-1 要求** |

> **结论**：脚本 93.4% ≠ AC 覆盖 93.4%。X-1 的"196 条全执行且通过率 100%"必须在**复验轮 + E3 + UI 验收**全部完成后才能声明；本报告在达成前一律写"未达成"。

---

## 4. 越权矩阵执行记录（180 格 / 必须拦截 115 格）

### 4.1 汇总

| 资源 | 格数 | 已执行 | 拦截通过 | 失败 | 失败格（操作 × 攻击类型） |
|---|---|---|---|---|---|
| R1 租户 | 20 | | /15 | | |
| R2 用户 | 20 | | /17 | | |
| R3 角色 | 20 | | /14 | | |
| R4 菜单 | 20 | | /14 | | |
| R5 部门 | 20 | | /14 | | |
| R6 字典 | 20 | | /13 | | |
| R7 会话 | 20 | | /7 | | |
| R8 日志 | 20 | | /4 | | |
| R9 示例商品 | 20 | | /17 | | |
| **合计** | **180** | | **/115** | | |

> 判定标准见 `security-matrix.md` §5：状态码 + 业务码 + 数据层不变 + 留痕，四者缺一不算通过；**只断言 403 视为无效断言**。

### 4.2 高危场景（HS-01~HS-10）

| HS | 场景 | 期望 | 实测 | 结论 | 证据 |
|---|---|---|---|---|---|
| HS-01 | 伪造 `X-Tenant-Id` | 200 且只返回本租户 + WARN 日志 | | | |
| HS-02 | 请求体伪造 `tenantId`（**三形态**） | 400 `A0220` ×9 | | | |
| HS-03 | A 租户会话访问 B 租户资源 | 403 `A0302` | | | |
| HS-04 | 租户停用后旧会话 | 403 `A0303` + 会话保留 | | | |
| HS-05 | 强制下线后访问（三码区分） | 401 `A0232`（`killed` 墓碑） | | | |
| HS-06 | `orderBy` 白名单绕过 | 200 忽略参数、无 SQL 报错 | | | |
| HS-07 | 越权修改他人数据（先查后写） | `A0304` 且数据未变 | | | |
| HS-08 | 内部调用伪造签名 | 401 `A0230` | | | |
| HS-09 | 停用用户后旧会话（D-QA-02） | 401 `A0236`（`tomb` 墓碑） | | | |
| HS-10 | 平台管理员跨租户详情（D-B2-01） | 平台上下文 `A0302` → 切换后 200 | | | |

---

## 5. 踩坑回归（P-01~P-23 + DEP-1~7）

| TC | 坑 | 结论 | 关键证据 |
|---|---|---|---|
| TC-REG-01 | P-01 数据源主库 | | |
| TC-REG-02 | P-02 中文乱码 | | |
| TC-REG-03 | P-03 `*IT` 未执行 | | |
| TC-REG-04 | P-04 多余 `success` 字段 | | |
| TC-REG-05 | P-05 布尔字段名 | | |
| TC-REG-06 | P-06 5xx 泄漏内部信息 | | |
| TC-REG-07 | P-07 断言根因 | | |
| TC-REG-08 | P-08 两套存储混淆 | | |
| TC-REG-09 | P-09 构建文件占用 | | |
| TC-REG-10 | P-10 Handler 签名 | | |
| TC-REG-11 | P-11 jsqlparser artifact | | |
| TC-REG-12 | P-12 数据权限静默不注入 | | |
| TC-REG-13 | P-13 `strict` 未开启 | | |
| TC-REG-14 | P-14 降级只覆写一条路径 | | |
| TC-REG-15 | P-15 拦截器循环依赖 | | |
| TC-REG-16 | P-16 数据权限缓存污染 | | |
| TC-REG-17 | P-17 文件 BOM | | |
| TC-REG-18 | P-18 `@DS` 标 Mapper 不生效 | | |
| TC-REG-19 | P-19 `repackage` 重复 | | |
| TC-REG-20 | **P-20 跨租户判成 `A0301`** | | |
| TC-REG-21 | **P-21 伪造 `tenantId` 未拦截** | | |
| TC-REG-22 | **P-22 范围外判成 `A0302`** | | |
| TC-REG-23 | P-23 租户开通上下文缺失 | | |
| TC-REG-24 | DEP-1~7 部署硬约束 | | |

---

## 6. 权限时效性（准出硬指标 X-9，≤5 秒）

| TC | 动作 | T0 | T1（生效） | 耗时 | 上限 | 结论 |
|---|---|---|---|---|---|---|
| TC-PERM-01 | 授予 `system:user:list`（角色授权后用户立即 200） | — | — | 即时 | 5000ms | ✅ 授权方向即时生效（CR-14 通过） |
| TC-PERM-01 | 撤销该授权（R9 `menuIds=[]`） | 17:04:22.020 | 17:04:22.075 | **55 ms** | 5000ms | ✅ |
| TC-PERM-02 | 删除角色回收权限 | — | — | 未单独计时（撤销授权 55ms 已覆盖同机制） | 5000ms | ✅（版本号 INCR 生效） |
| TC-PERM-03 | 停用用户 → 旧会话失效（`A0236`） | 17:04:22.160 | 17:04:22.204 | **44 ms** | 5000ms | ✅ 且业务码为 `A0236`（D-QA-02 墓碑路径正确） |

> **X-9 结论：通过**（实测 55ms / 44ms，远低于 5s 阈值）。证据：`backend-e2.out.log` + 轮询记录（200ms/100ms 间隔，第 0 次轮询即命中）。

---

## 7. 性能冒烟（N-01 / N-02）

| 项 | 阈值 | 实测 | 结论 |
|---|---|---|---|
| 登录 P95（20 次） | ≤500ms | __ms | |
| 列表 P95（1 万行） | ≤800ms | __ms | |
| 50 并发登录 | 0 失败 | 成功 __/50 | |

---

## 8. 缺陷单（执行时按模板新增，编号 `BUG-001` 起）

### 8.1 缺陷统计

| 严重级 | 累计提出 | 已修复并复验 | 待修复 | 已关闭 | 记录/豁免 |
|---|---|---|---|---|---|
| P0 | **2**（BUG-001 端点缺失、BUG-004 租户启停被拦） | **2** ✅ | 0 | 2 | 0 |
| P1 | **3**（BUG-003 跨租户详情码、BUG-005 profile 起不来、**BUG-006 rw 读未走从库**） | **2** ✅（BUG-003、BUG-005） | **1（BUG-006）** | 0 | 0 |
| P2 | **2**（BUG-002 R9 字段名、OBS-004 模块库不可达致启动失败） | **2** ✅ | 0 | 0 | 0 |
| P3 | **3**（OBS-001 h2 health、OBS-002 demo 种子残留、OBS-003 demo 开关语义） | **2** ✅ | 0 | 0 | **1（OBS-003，Lead 已裁决无需修）** |
| 合计 | **10** | **8** | **1** | 2 | 1 |

> 说明：本轮共提出 6 个缺陷（BUG-001~006）+ 4 条观察建议（OBS-001~004）。**P0 已全部清零并复验通过**；唯一未闭项为 **BUG-006（P1）**。

### 8.2 缺陷明细

> 字段固定：编号／严重级／标题／复现步骤／期望／实际／证据／关联 TC／状态。**复现步骤必须可照做**（前置数据 + 请求 + 参数），不得写"偶发""有时候"。

#### BUG-001（P0，**阻断 E2 主链路**）F-07 跨租户切换端点缺失

| 字段 | 内容 |
|---|---|
| 编号 | BUG-001 |
| 严重级 | **P0**（P0 功能 F-07 完全不可用；且导致"租户开通 → 切换进去建管理员"的 D-08 流程断链） |
| 标题 | `POST /api/auth/tenant/switch` 与 `/api/auth/tenant/switch/exit` 未实现，调用返回 500 `A0100` |
| 环境 | E1（H2 profile，jar 2026-12-09 16:27） |
| 前置数据 | 平台管理员 `admin` 已登录；已用 `POST /system/tenant` 成功开通租户（`tenantId` 非空） |
| 复现步骤 | 1) `POST /api/auth/login` 用 `platform/admin` 登录，取 `sessionId`<br>2) `POST /api/system/tenant` 体 `{tenantCode:"qa828d6d",tenantName:"质量租户828d6d",status:"0"}` → 200，返回 `tenantId`<br>3) `POST /api/auth/tenant/switch`，头 `Authorization: Session <sid>`，体 `{"tenantId":<上一步 tenantId>}` |
| 期望结果 | HTTP 200 + `code="00000"` + `data.currentTenantId` = 目标租户 + `needReloadRouter=true`（`api-contract.md` A7、AC-F07-1） |
| 实际结果 | **HTTP 500 + `code="A0100"`**；服务端日志根因：`org.springframework.web.servlet.resource.NoResourceFoundException: No static resource api/auth/tenant/switch.`（即路由不存在，请求落到静态资源处理器） |
| 证据 | ① `automation/reports/backend-e1.out.log` 中 `NoResourceFoundException: No static resource api/auth/tenant/switch.` 与 `/api/auth/tenant/switch/exit.` 两处栈；② `automation/reports/e1-evidence.txt`：OpenAPI `/v3/api-docs` 共 **46** 条路径，`contains_switch=False`，`/api/auth/*` 只有 `captcha/login/logout/me/routers/perms` 六个；③ `run-crud-20261209-163320.csv` 的 CR-04 行；④ `run-security-20261209-163409.csv` 的 SEC-14/SEC-50 行 |
| 关联 TC | **AC-F07-1~F07-4（4 条 AC）**、CR-04、CR-13/CR-20/CR-21/CR-24（连带）、SEC-14、SEC-50、SEC-80（连带） |
| 关联矩阵格 | R2 用户"跨租户"列（依赖切换的 L1-in-tenant 场景）、HS-10（D-B2-01 切换链路） |
| 影响面 | ① 平台管理员无法进入租户上下文 → 新租户开通后**无人可登录**（D-08 流程断链）；② `run-crud.ps1` 主链路只能停在"建租户"，后续 20 条 CRUD 断言无法在正确上下文执行；③ 越权矩阵"L1 在租户上下文按 L2 规则"的 1 格无法判定 |
| 状态 | **新建**（待 dev 确认：若属 B3 待交付，请给交付时间；若认为已交付，则为打包/映射问题） |
| 备注 | 契约 `api-contract.md` §2.1 A7/A8 明确要求；PRD F-07 为 P0。qa 不修改代码，仅记录 |

#### BUG-002（P2，**待确认**）R9 角色授权在平台上下文仅保存 1 条菜单

| 字段 | 内容 |
|---|---|
| 编号 | BUG-002 |
| 严重级 | P2（**待确认**：E1 的调用上下文不合法，可能非产品缺陷） |
| 标题 | `PUT /api/system/role/{roleId}/menus` 提交 3 个 `menuId`，`savedMenuIds` 只回 1 条且未补齐祖先 |
| 环境 | E1（H2） |
| 前置数据 | 因 BUG-001 未能切换租户，角色与菜单均落在**平台租户（`tenant_id=0`）** |
| 复现步骤 | 1) 平台管理员在平台上下文 `POST /system/role` 建角色 → `roleId`<br>2) `GET /system/menu/tree` 取 `system:user:list` / `system:user:query` / `system:dept:list` 三个 `menuId`（1000 系模板菜单）<br>3) `PUT /system/role/{roleId}/menus` 体 `{"menuIds":[1200,1201,1500]}` |
| 期望结果 | HTTP 200 + `savedMenuIds` ⊇ `{1200,1201,1500}` 且含自动补齐的祖先（AC-20-1 要求提交 `[1200]` 至少补 `1000`） |
| 实际结果 | HTTP 200，`savedMenuIds` 仅 **1** 条，`补齐祖先=False` |
| 证据 | `automation/reports/run-crud-20261209-163320.csv`（CR-09 行 Expected/Actual） |
| 关联 TC | AC-20-1（TC-105）、CR-09 |
| 状态 | **待确认**：需在 E2 用**租户上下文**（租户 A 副本菜单，非模板菜单）复核；若租户上下文仍只保存 1 条 → 升 P1 缺陷 |
| 备注 | 平台上下文对 `tenant_id=0` 模板菜单授权可能被内置数据保护逻辑特殊处理（`A0305` 未触发但行为不同），故不当缺陷直接定性 |

#### OBS-001（P3，建议）h2 profile 未关闭 Redis health indicator

| 字段 | 内容 |
|---|---|
| 编号 | OBS-001 |
| 严重级 | P3（建议类，不阻断） |
| 标题 | `application-h2.yml` 使用 memory 会话/缓存，但 `spring-data-redis` 仍在 classpath 且 health indicator 默认开启 → `/actuator/health` 返回 `{"status":"DOWN"}` |
| 环境 | E1（H2 profile） |
| 复现步骤 | 1) 以 `--spring.profiles.active=h2` 启动（不带额外参数）<br>2) `GET /actuator/health` |
| 期望结果 | `{"status":"UP"}`（健康检查应只反映本 profile 实际依赖的组件） |
| 实际结果 | `HTTP 503 {"status":"DOWN"}`；日志 `RedisReactiveHealthIndicator - Redis health check failed` / `NOAUTH Authentication required`（h2 未配 Redis 密码，属预期，但不应影响 health） |
| 证据 | `automation/reports/backend-e1.out.log`（首次启动段）+ `automation/reports/e1-evidence.txt` |
| 关联 TC | SM-00（本轮以 `--management.health.redis.enabled=false` 规避后通过） |
| 状态 | 新建（建议 `application-h2.yml` 增加 `management.health.redis.enabled: false`） |
| 备注 | 不影响 E1 用例结论；但会让任何依赖 `/actuator/health` 的探活/流水线误判 h2 环境不可用 |

#### BUG-004（**P0，待修复**）租户编辑/启停被自己的防篡改拦成 `A0220` → F-03/F-04/F-05 全不可用

| 字段 | 内容 |
|---|---|
| 编号 | BUG-004 |
| 严重级 | **P0**（F-04 租户启停、F-03 编辑租户、F-05 删除租户三个 P0 功能不可用；连带 14 条 AC 无法通过） |
| 标题 | `PUT /api/system/tenant`（T5）与 `PUT /api/system/tenant/status`（T6）的请求体 `tenantId` 是**业务主键**，却被防篡改校验判为"非法租户标识"返回 `400 A0220` |
| 环境 | E2（mysql profile，jar 16:44:19，已含 A7/A8 修复） |
| 前置数据 | 平台管理员 `admin` 已登录；`sys_tenant` 存在 tenantA(1)/tenantB(2) |
| 复现步骤 | 1) `POST /api/auth/login`（`platform/admin`）取 `sessionId`<br>2) `PUT /api/system/tenant/status`，头 `Authorization: Session <sid>`，体 `{"tenantId":2,"status":"1"}` |
| 期望结果 | HTTP 200 + `code="00000"`；`sys_tenant(2).status=1`；写操作日志 `business_type=5`（`api-contract.md` T6、AC-03-1） |
| 实际结果 | **HTTP 400 + `code="A0220"` + `msg="请求包含非法的租户标识"`**；租户状态未变。同源现象：`PUT /api/system/tenant`（编辑租户，体含 `tenantId:2`）同样 `400 A0220`（T5 不可用） |
| 证据 | 原始响应：`{"code":"A0220","msg":"请求包含非法的租户标识","data":null,"traceId":"c8190a20-..."}`；同一会话调用 `PUT /system/tenant` 亦返回同一码；因停用不可用，`DELETE /api/system/tenant/4` 恒返回 `409 A0202 当前状态不允许该操作：请先停用租户` |
| 根因判断（供 dev 参考，qa 不改代码） | 与 Lead 所述"连带缺陷②"同类：dev 已给 A7（`/auth/tenant/switch`）加 `@AllowTenantIdInBody`，但 **T5/T6 的 DTO 同样合法含 `tenantId`（目标租户主键），未标注该注解**，被 `TenantIdGuardAdvice` 的原始 JSON 扫描拦下 |
| 影响面 | AC-03-1~03-4（启停）、AC-04-1~04-3（删除，前置"必须先停用"永远不成立）、AC-F03-1/F03-2（编辑）、AC-28-1~28-6（停用后行为，无法构造场景）；矩阵 HS-04、SEC-70；`run-crud` CR-24。**这是 E2 唯一阻断准出的缺陷** |
| 关联 TC | TC-036~TC-042、TC-043、TC-044、TC-149~TC-154、SEC-70、CR-24 |
| 状态 | **新建（待修复）** |
| 备注 | 修复建议：给 T5/T6 的请求 DTO 加 `@AllowTenantIdInBody`（与 A7 一致），或让守卫只对"不含该业务字段的 DTO"生效 |

#### BUG-003（P1，待修复）跨租户查角色/菜单/部门详情返回 `A0203` 而非 `A0302`

| 字段 | 内容 |
|---|---|
| 编号 | BUG-003 |
| 严重级 | **P1**（契约不符 + 与用户/商品资源判定不一致；不构成数据泄漏） |
| 标题 | `a_admin`（租户 A）访问租户 B 的角色/菜单/部门详情，返回 `404 A0203 数据不存在或已被删除`；同类用户/商品详情正确返回 `403 A0302` |
| 环境 | E2（mysql profile） |
| 前置数据 | tenantB 有角色 2002、菜单副本 21000、部门 201；`a_admin` 已登录（`tenant_id=1`） |
| 复现步骤 | 1) 登录 `tenantA/a_admin` 取 `sessionId`<br>2) `GET /api/system/role/2002`、`GET /api/system/menu/21000`、`GET /api/system/dept/201`（均带同一会话）<br>3) 对照：`GET /api/system/user/2101`、`GET /api/demo/product/{B-P1}` |
| 期望结果 | 前三个与后两个一致：`403 A0302 无权访问其他租户的数据`（`permission-model.md` §6.1 步骤 6；`api-contract.md` R3/M2/D2 错误码均含 `A0302`） |
| 实际结果 | 角色/菜单/部门：**`404 A0203`**；用户：`403 A0302` ✅；商品详情：`403 A0302` ✅ |
| 证据 | `run-security-20261209-170311.csv`（SEC-24 行：`角色详情 /system/role/2002 → HTTP 404 A0203 | 菜单详情 /system/menu/21000 → HTTP 404 A0203 | 部门详情 /system/dept/201 → HTTP 404 A0203`）；两轮独立复现一致 |
| 根因判断（供 dev 参考） | 角色/菜单/部门的详情查询缺少"跨租户存在性探测"（用户/商品走了 `OwnershipChecker` + `PlatformQuerySupport`，这三者可能直接按 `tenant_id` 过滤后判"不存在"） |
| 影响面 | 矩阵 R3/R4/R5「跨租户·查详情」3 格；TC-XT-01/02/03；不泄露数据但**违反契约且不一致**，且使"存在性探测"口径无法统一 |
| 关联 TC | AC-27-1（同源口径）、TC-XT-01、TC-XT-02、TC-XT-03、SEC-24 |
| 状态 | **新建（待修复）** |
| 备注 | 若 dev 认为"对他租户统一返回 A0203 更安全"，需 Lead 裁决并回写契约（`api-contract.md` R3/M2/D2 与 `permission-model.md` §6.1），qa 按裁决改判 |

#### OBS-002（P3，建议）demo 种子未清理 `tenant_id=0` 历史行，行数断言与"6 行"不符

| 字段 | 内容 |
|---|---|
| 编号 | OBS-002 |
| 严重级 | P3（建议；不影响 P-27 结论） |
| 标题 | `seed-test-data-demo.sql` 只 `DELETE ... WHERE tenant_id IN (1,2)`，遗留 2 行 `tenant_id=0`（`DEMO-ONLY`/`SMOKE01`，dev 早期 P-27 验证数据），导致 demo 库实测 **8 行**而非文档所述 6 行 |
| 复现步骤 | 执行 demo 种子后 `SELECT tenant_id, COUNT(*) FROM demo_product GROUP BY tenant_id` |
| 期望结果 | tenant1=4 / tenant2=2（合计 6），或明确保留 tenant0 的 2 行并在脚本注释中声明 |
| 实际结果 | tenant0=2 / tenant1=4 / tenant2=2（合计 8） |
| 证据 | `automation/reports/e2-sql-final.txt` |
| 影响 | 仅影响"行数断言"的期望值；平台上下文查询可能看到这 2 行（tenant0），建议清理或在断言中按 tenant_id 维度判定 |
| 状态 | 新建（建议 dev 在种子脚本中一并清理 `tenant_id=0` 的 demo 测试行） |

#### BUG-005（**P1，阻断立项度量 M3**）`rw` / `full` profile 无法启动

| 字段 | 内容 |
|---|---|
| 编号 | BUG-005 |
| 严重级 | **P1**（功能本身可用，但 `F-60` 多环境 profile 与 `F-48` 三形态组合不可用；**立项度量 M3「3 种形态各自启动成功」仅 1/3 达成**） |
| 标题 | `application-rw.yml` / `application-full.yml` 在 profile-specific 文件中使用 `spring.profiles.include`，Spring Boot 2.4+ 已禁止 → 启动即抛 `InvalidConfigDataPropertyException` |
| 环境 | jar `131631e`（54.9 MB，mtime 2026-12-09 17:20:23），MySQL 8.0.31 + Redis db5 |
| 复现步骤 | 1) `java -jar mt-admin-1.0.0.jar --spring.profiles.active=rw --mt.auth.captcha-enabled=false`<br>2) 同样试 `--spring.profiles.active=full`、`--spring.profiles.active=mysql,rw`、`--spring.profiles.active=mysql,rw,full` |
| 期望结果 | 启动成功、health UP、`Active profiles: [rw]`（AC-31-1、AC-F60、M3） |
| 实际结果 | 4 种启动方式**全部失败**：`org.springframework.boot.context.config.InvalidConfigDataPropertyException: Property 'spring.profiles.include' imported from location 'class path resource [application-rw.yml]' is invalid in a profile specific resource [origin: ... application-rw.yml - 11:14]` |
| 证据 | `reports/backend-e3-rw.out.log`、`backend-e3-full.out.log`、`backend-e3-mysql-rw.out.log`、`backend-e3-mysql-rw-full.out.log`（均在 `17:28` 段，异常头部完整） |
| 根因判断（供 dev 参考） | `application-rw.yml` 第 11–14 行的 `spring.profiles.include: mysql` 属于 Boot 2.4+ **禁止**的写法（profile-specific 文件里不允许 include/activate）；`application-full.yml` 的 `include: rw` 同理。因属性在**文件内**，用逗号组合 profile 也无法绕过 |
| 修复建议 | 在 `application.yml`（非 profile 文件）定义分组：`spring.profiles.group.rw: mysql,rw`、`spring.profiles.group.full: mysql,rw,full`，并删除 rw/full 文件中的 `spring.profiles.include`；或改为显式 `--spring.profiles.active=mysql,rw`（但必须先移除非法属性） |
| 影响面 | AC-31-1~31-4（三形态组合）、AC-F60、F-46 读写分离**接口层验证**（形态起不来）、AC-29-1~29-4（只能引用单测）、M3 度量；`full` 下的 P-27/越权复验也无法进行 |
| 关联 TC | TC-155~TC-165、AC-29-1~4、AC-30-1/30-3、AC-31-1~4 |
| 状态 | **新建（待修复）**——修复成本极低（2 个 yml），修完即可补跑 E3-b/E3-c |
| 备注 | dev 的 166 单测全绿**未覆盖**"用 rw/full profile 真正启动"，属"配置类缺陷靠单测发现不了"的典型；建议 dev 增加一个"三 profile 冒烟启动"集成测试（或 G5 部署检查单必检项） |

#### OBS-003（P3，建议）`mt.datasource.demo.enabled=false` 不会摘除 demo 数据源

| 字段 | 内容 |
|---|---|
| 编号 | OBS-003 |
| 严重级 | P3（建议；影响"纯共享单库"形态的表达方式，不影响功能正确性） |
| 现象 | 以 `--spring.profiles.active=mysql --mt.datasource.demo.enabled=false` 启动后，`/api/demo/product/page` 仍返回 **200**（数据来自 `mtrbac_demo`）——该开关只影响路由包装，不摘除 `spring.datasource.dynamic.datasource.demo` 的配置 |
| 影响 | 无法用"关开关"的方式表达 tech-spec §14 的 `shared`（`demo.enabled=false`）形态；Lead 已裁决：`mysql` = 完整功能演示配置、`shared` = 纯共享单库配置，**两者定位不同、不回写 tech-spec**，本报告据此注明区分即可 |
| 证据 | `reports/backend-e3-shared.out.log`（② 行：200 total=4） |
| 状态 | 记录（Lead 已裁决，无需修复） |

#### OBS-004（P2，建议）模块库"配置了但不可达"会导致整个应用启动失败

| 字段 | 内容 |
|---|---|
| 编号 | OBS-004 |
| 严重级 | P2（建议；AC-30-2 只覆盖"未配置"，未覆盖"不可达"） |
| 复现 | 设 `MT_DEMO_URL` 指向 `127.0.0.1:3307`（不可达）后以 mysql profile 启动 |
| 期望（生产更合理） | 应用能启动；`/demo/product/*` 请求返回 `503 A0110`，其它模块正常（即"降级"而非"整体不可用"） |
| 实际 | **启动失败**：`Error creating bean 'dataSource' ... Failed to initialize pool: Communications link failure`（Hikari 在启动期初始化 demo 池） |
| 影响 | 生产环境模块库短暂不可用会导致**整个服务无法重启/拉起**，与 F-47"模块库降级为 503"的意图相反 |
| 建议 | demo 数据源加 `hikari.initialization-fail-timeout: -1`（懒初始化）或 `minimum-idle: 0` + 启动期不做连通性校验；保留运行期 503 语义 |
| 证据 | `reports/backend-e3-shared-nodemo.out.log` |
| 状态 | 新建（建议；不阻断本轮准出，但建议 G5 前处理） |

#### BUG-006（**P1，待修复/待裁决**）`rw` 形态下读请求未走从库，从库故障仍返回 200（违反 F-46 不降级）

| 字段 | 内容 |
|---|---|
| 编号 | BUG-006 |
| 严重级 | **P1**（F-46 读写分离在接口层未生效；且掩盖主从故障——从库挂了读仍成功，属"静默降级"） |
| 标题 | `rw` profile 下 `MT_SLAVE_URL` 指向死端口或不存在库时，读接口仍返回 `200 00000`（期望 `503 A0110`） |
| 环境 | jar mtime 2026-12-09 17:34:40（BUG-005 修复后），`--spring.profiles.active=rw`，MySQL 8.0.31 + Redis db5 |
| 复现步骤 | 1) `set MT_SLAVE_URL=jdbc:mysql://127.0.0.1:3306/mtrbac_absent_db?...`（同实例、库不存在，确保"若走从库必报 Unknown database"）<br>2) `java -jar ... --spring.profiles.active=rw --mt.auth.captcha-enabled=false`<br>3) 登录 `tenantA/a_admin`，`GET /api/demo/product/page`<br>4) 再用 `MT_SLAVE_URL=jdbc:mysql://127.0.0.1:3307/mtrbac?...`（死端口）重复 |
| 期望结果 | 读请求 `503 A0110 服务暂不可用，请稍后重试`（AC-29-3、F-46 规则 3「从库不可用不降级」）；写请求 `200`（AC-29-4） |
| 实际结果 | 两种注入下读请求均 **`200 00000`**（返回 4 条数据）；写请求 `200` ✅。启动日志显示 `slave - Start completed` + `dynamic-datasource - add a datasource named [slave] success`（数据源已注册），但读未使用它 |
| 证据 | `reports/backend-e3b-rw-badslave.out.log`、`backend-e3b-rw-absentdb.out.log`（含横幅与 slave 注册日志）；读/写响应见本次执行记录 |
| 根因假设（供 dev 定位） | ① `RwRoutingDataSource` 的读意图未被打上（`RwContext` 未在 GET 请求链路设置读标记），导致恒走主库；② 或 `mt.datasource.system.slave` 键与 `spring.datasource.dynamic.datasource.slave` 未对齐，RW 层拿不到从库；③ 或从库连接异常被吞掉后回落主库（违反"不降级"）。建议 dev 用 SQL/连接级断言确认读请求实际使用的连接 |
| 影响面 | AC-29-1（部分：写后读一致已过，但"读走从库"未证）、**AC-29-3**、AC-31-4 中的读写分离维度；F-46 与 M3 的"读写分离形态跑通核心链路"仅部分成立 |
| 关联 TC | TC-157（AC-29-3）、TC-155~158、AC-31-1~4 |
| 状态 | **新建（待修复或由 Lead 裁决豁免）** |
| 备注 | 环境限制：本机仅一个 MySQL 实例，**无法验证物理主从复制**；但"从库指向不存在库时读仍成功"这一事实与拓扑无关，属实现/配置问题，不能归因于环境 |

#### 缺陷单模板（复制使用，编号从 BUG-007 起）

| 字段 | 内容 |
|---|---|
| 编号 | BUG-001 |
| 严重级 | P0 / P1 / P2 / P3 |
| 标题 | |
| 环境 | E2（MySQL 8.0.31 + Redis db5）/ 后端版本 __ |
| 前置数据 | |
| 复现步骤 | 1) …<br>2) …<br>3) … |
| 期望结果 | HTTP __ + `code="____"` + 数据断言：__ |
| 实际结果 | HTTP __ + `code="____"` + 实测：__ |
| 证据 | 响应体（脱敏）／SQL 输出／Redis 输出／日志片段／截图：__ |
| 关联 TC | TC-____ |
| 关联矩阵格 | 资源 __ × 操作 __ × 攻击类型 __ |
| 状态 | 新建 / 已确认 / 修复中 / 待复验 / 已关闭 / 已豁免 |
| 备注 | |

---

## 8A. 最终复验轮结果（jar mtime 2026-12-09 17:49:55，BUG-006 修复后）

### 8A.1 E3-b `rw` 五条 AC（**4 通过 / 1 失败**）

| AC | 断言 | 实测 | 结论 |
|---|---|---|---|
| AC-29-1 写后读一致 | 写 `productId=11` 后立即读 | `productName=最终复验-写后读`、`stock=3` 一致 | ✅ |
| AC-29-2 与 shared 一致 | 基线 total=4（ids 3,4,5,6）→ 写后 total=5 | 一致 | ✅ |
| **AC-29-3 从库不可用 → 读 503 不降级** | slave→`mtrbac_absent_db` | `/auth/routers` **503 A0110**、`/system/user/page` **503 A0110**、`/demo/product/page` **503 A0110**；应用启动成功、captcha 200 | ✅ **BUG-006 已修复** |
| **AC-29-4 写不受影响** | 同上环境 `POST /demo/product` | **503 A0110**（期望 200）；仅 `POST /auth/logout`（不触库）返回 200 | ❌ **BUG-008（P1）** |
| 启动 | `Active profiles: [rw, mysql]`、0 ERROR | ✅ | ✅ |

> **写路径回归**（从库健康时）：`PUT /system/user` → 200、读回昵称一致 → 主库写路径正常；说明问题只在"从库不可用"时出现。

### 8A.2 E3-c `full` 回归（全绿）

| 项 | 结果 |
|---|---|
| 启动横幅 / ERROR | `Active profiles: [full, mysql, rw]` / **0 ERROR** ✅ |
| P-27（demo 走独立库） | `/demo/product/page` 200 total=4（A-P1~A-P4）✅ |
| AC-31-4（100 次 A/B 交替） | **100/100，0 错误，0 串租户** ✅ |
| AC-31-2（`run-crud`） | **24/24 = 100%** ✅ |
| AC-31-3（`run-security`） | **35/35 = 100%** ✅ |

### 8A.3 `mysql` 形态回归（确认修 BUG-006 未破坏非 rw 形态）

`run-smoke` **18/18**、`run-security` **35/35**、`run-crud` **24/24** = **77/77 = 100%** ✅

### 8A.4 本轮新增缺陷

#### BUG-008（**P1，待修复**）从库不可用时写请求被误路由到从库（AC-29-4 失败）

| 字段 | 内容 |
|---|---|
| 编号 | BUG-008 |
| 严重级 | **P1**（写路径在从库故障时不可用；与 F-46「写走主库、从库故障不影响写」相反） |
| 现象 | `rw` + `MT_SLAVE_URL → mtrbac_absent_db`：`POST /api/demo/product` → **503 A0110**（期望 200）；`POST /api/auth/logout`（不触库）→ 200 |
| 证据 | `reports/backend-final-rw-absent2.out.log`；同环境读接口 `/auth/routers`、`/system/user/page`、`/demo/product/page` 均 503（读走从库 ✅） |
| 分析（供 dev） | 读路径已正确路由到从库（BUG-006 修复生效）；但**写请求的首个 DB 访问仍被判为 READ**（很可能是写前的权限/数据范围/归属预读，或 `RwContext` 写意图未在事务/预读前设置），导致整个请求在预读阶段就 503。建议检查：① 写接口的预读（`OwnershipChecker`/唯一性校验）是否被标记为 master 读；② `@Transactional` 与 `RwContext` 的设置时机（应在进入 Service 前或事务开启时置 WRITE，且预读也走 master） |
| 影响 | AC-29-4；生产含义：**从库故障时所有写操作不可用**（比"读降级"更严重） |
| 关联 TC | TC-158（AC-29-4）、TC-155~158 |

#### BUG-007（**P0，Lead 已发现并交 dev**）个人中心 3 端点未实现

`GET /api/profile`、`PUT /api/profile`、`PUT /api/profile/password` 缺失（契约 67 → 实现 64）。**F-16 修改本人密码为 P0**。
→ 受影响的用例：**TC-084~TC-087（AC-F16-1~4）、TC-088~TC-089（AC-F17-1~2）** 以及 `run-security` 中若涉及 profile 的部分；本报告将其标记为 **"被 BUG-007 阻断，未执行/不判定"**，不计入 qa 新缺陷。
→ qa 后续动作：把「**67 端点存在性探针**」加入 `run-smoke.ps1`（遍历契约端点，断言无 `404 A0203`，允许 400/401/403/409），定向复验时一并执行。

---

### 8A.5 定向复验（BUG-007 / BUG-008 修复后，jar mtime **2026-12-09 18:03:17**，提交 `1255d61`）—— **全绿**

| 项 | 内容 | 结论 |
|---|---|---|
| **67 端点存在性探针**（新增常驻用例 **SM-18**） | 遍历契约 67 端点（GET 用真实 ID、写操作一律用 999999 不碰数据），断言无 `404 A0203`；探完自动重新登录 | ✅ **67/67 存在**（BUG-007 已修复：`/profile` 三端点均已注册） |
| **个人中心 P1**（SM-19） | `GET /profile` → 200 + 含 `username`/`roleNames` + 不含 `password` | ✅ |
| **个人中心 P2 更新语义**（SM-20/21） | 只传 `nickname` → **`phone`/`email`/`avatar` 保持原值**；`nickname=''` → `A0200`；带 `username` → `A0205` | ✅ 4 条语义全部符合裁决 |
| **P3 改密错误码顺序**（SM-22） | `A0400`（不合规）→ `A0200`（两次不一致）→ `A0401`（旧密码错）→ `A0402`（新旧相同） | ✅ 顺序正确 |
| **P3 双会话断言**（SM-23） | 改密成功 → **当前会话仍 200、其它会话 401 `A0230`**（只删其它会话） | ✅ 两侧均验证 |
| **AC-29-3**（从库不可达 → 读 503） | `/auth/routers`、`/system/user/page`、`/demo/product/page` | ✅ 全部 **503 `A0110`** |
| **AC-29-4**（从库不可达 → 写 200） | `POST /demo/product` → **200**（productId=13）、`DELETE` → 200、`POST /auth/logout` → 200；`PUT /system/user/status` → `409 A0202`（业务状态校验，说明已到达业务层=写走主库） | ✅ **BUG-008 已修复** |
| **AC-29-1 / AC-29-2** | 写后读一致（`stock=5`）；基线 total=4 → 写后 5 | ✅ |
| **三脚本回归** | `run-smoke` **24/24**、`run-security` **35/35**、`run-crud` **24/24** = **83/83 = 100%** | ✅ |
| **E3-c 快速回归**（full） | 横幅 `[full, mysql, rw]`、0 ERROR、P-27 total=4（A-P1~A-P4）、`/profile` 200、**100/100 A/B 交替 0 泄漏** | ✅ 修复未破坏三形态组合 |

**缺陷状态更新**：
- **BUG-007（P0）→ ✅ 已修复并复验通过**（SM-18 探针 67/67 + SM-19~23 全绿）；AC-F16-1~4 / AC-F17-1~2（TC-084~089）随之转绿。
- **BUG-008（P1）→ ✅ 已修复并复验通过**（AC-29-4 写 200、读 503 双向同时成立）。
- 至此 **P0/P1 全部清零**；仅剩 **P2/P3 建议类**（OBS-003 已裁决记录、其余均已修复）。

**方法论引用**：多数据源能力验证依据 `docs/03-dev/datasource-verification.md`（连接级断言 + 反面断言：把目标库指向不存在的库，观察读 503 / 写 200）。本报告的 AC-29-3/29-4、P-27、模块库 503 均按该文档判据执行，建议将其列为 **生产启用多数据源前的必跑验证清单**。

---

## 9. 豁免记录（无豁免则写"无"）

| # | 豁免项 | 类型 | 批准人 | 理由 | 残留风险 | 复查时间 |
|---|---|---|---|---|---|---|
| 1 | | 用例 / 缺陷 / 补测（GAP-01~09） | lead | | | |

---

## 10. 准出结论（`test-plan.md` §6.2 X-1~X-10）

| # | 准出条件 | 实测 | 结论 |
|---|---|---|---|
| X-1 | 196 条 AC 全部执行，通过率 100%（或失败项有书面豁免） | 自动化已通过 **约 118 条**（含 AC-F16/F17 转绿）；**13 条 UI AC 不由 QA 覆盖**（Lead 安排前端手工验收，`ui-acceptance.md` 13/13 自检通过）；其余为全量矩阵手工回填项 | ⚠️ **有条件达成**（QA 自动化部分已 100%，UI 部分按 Lead 分工不计入本报告阻断） |
| X-2 | 越权矩阵 180 格 + 10 高危场景 100% 拦截 | 自动化 **35/35 格 + 10/10 高危场景**全通过；180 格逐格手工回填未做（建议列入 G5 观察项） | ⚠️ **部分达成**（自动化部分 100%） |
| X-3 | M1/M2/M3 三条立项度量有证据 | M1 ✅（demo 零改动 + P-27 在 mysql/full 均通过）；M2 ✅（越权 100%）；**M3 ✅ 3/3 形态启动 + 各形态业务断言通过** | ✅ |
| X-4 | P0/P1 缺陷清零或有书面豁免 | **P0 = 0、P1 = 0**（BUG-001/004/007 与 BUG-003/005/008 全部修复并复验通过） | ✅ |
| X-5 | 性能冒烟达标（N-01/N-02） | 登录 **P95 = 137ms**（≤500ms，20/20 成功） | ✅ |
| X-6 | 构建与产物可复现 | 后端 `mvn -o clean verify` **199 用例 / 35 测试类 / 0 失败**（Lead 核验，`1255d61`）；前端构建由 UI 验收轮确认 | ✅ |
| X-7 | 初始化脚本幂等、中文无乱码、无 BOM | 种子两库可重复执行；中文正常；qa 产出 **0 BOM** | ✅ |
| X-8 | 缺陷趋势收敛（最后 2 轮新增 P0/P1 = 0） | 本轮（定向复验）新增 P0/P1 = **0**；前一轮新增 2 个均已修复 | ✅ |
| **X-9** | 权限时效性 ≤5 秒 | 撤销授权 **55ms**、停用用户 **44ms** | ✅ |
| **X-10** | 静默缺陷回归 P-20/21/22 | 跨租户 `A0302`、伪造 `tenantId` 8 端点 `A0220`、范围外 `A0304` 全绿（含防过度修复回归） | ✅ |

**qa 结论：建议准出（Go）**

- **P0/P1 清零**：8 个缺陷全部修复并复验（BUG-001 端点缺失、BUG-002 R9 字段、BUG-003 跨租户详情码、BUG-004 租户启停被拦、BUG-005 profile 起不来、BUG-006 读未走从库、BUG-007 个人中心缺失、BUG-008 写被误路由）。
- **三条立项度量全部有证据**：M1 零改动接入（P-27）、M2 越权 100%、**M3 三形态 3/3 启动并跑通业务断言**。
- **最终复验**：`run-smoke` 24/24（含**新增的 67 端点存在性探针**与个人中心 5 条）、`run-security` 35/35、`run-crud` 24/24 = **83/83**；E3-b 五条 AC 全通过、E3-c 快速回归全绿。
- **不由 QA 覆盖的部分（已在报告中单列，不作为本报告阻断项）**：13 条 UI AC（Lead 安排前端手工验收）；180 格矩阵逐格手工回填；物理主从复制（环境仅单实例，标注"非物理主从"，生产启用前须按 `docs/03-dev/datasource-verification.md` 的连接级断言复验）。
- **口径声明（供 G4 门禁沿用）**：**脚本通过率 100% ≠ AC 覆盖率 100%**。自动化 AC 覆盖约 **118/196 ≈ 60%**；叠加 UI 手工 13 条后整体覆盖约 **67%**；剩余为矩阵逐格回填与生产环境专项，建议在 G5 继续跟踪，不以"全绿"表述替代覆盖率。

**签字**：qa ______ 日期 2026-12-09　｜　Lead 复核 ______ 日期 ______

---

## 11. 证据索引

| 类型 | 路径 / 位置 | 说明 |
|---|---|---|
| 脚本报告（CSV/JSON） | `automation/reports/` | `run-smoke` / `run-security` / `run-crud` 每次执行自动生成（UTF-8 无 BOM） |
| SQL 断言输出 | 本文件 §2.2 表 + 原始输出 `reports/sql-asserts-<时间戳>.txt` | JDBC 单文件执行 `sql-asserts.sql` |
| Redis 断言输出 | 本文件 §2.2 表 + `reports/redis-asserts-<时间戳>.txt` | `redis-asserts.txt` 逐条执行 |
| 启动日志 | `reports/boot-<profile>-<时间戳>.log` | 三份 profile 各一份（含 `strict`/`primary`/编码检查） |
| 构建日志 | `reports/build-backend-<时间戳>.log`、`reports/build-frontend-<时间戳>.log` | 含 surefire `Tests run` 数与 `repackage` 次数 |
| 前端手工证据 | `reports/ui/` | 截图 + 控制台 `document.querySelector` 断言输出 |
| 安全日志片段 | `reports/security-warn-<时间戳>.log` | `A0302` 的 WARN 记录（D-16 不入库） |
| E1 专项证据 | `automation/reports/e1-evidence.txt`、`backend-e1.out.log` | 启动行、health、OpenAPI 46 路径清单（`contains_switch=False`）、BUG-001 栈 |

---

## 12. 工具适配说明（执行期发现，供复跑参考）

| # | 现象 | 原因 | 处置 |
|---|---|---|---|
| T-01 | 直接 `powershell -File run-smoke.ps1` 报大量 `Unexpected token` / 中文乱码 | 本机**只有 Windows PowerShell 5.1**（无 PS 7）；5.1 按 ANSI/GBK 读取 **UTF-8 无 BOM** 脚本（项目规则禁止 BOM，P-17） | 新增 ASCII-only 启动器 `automation/run-utf8.ps1`：以 UTF-8 解码目标脚本、pin `$PSScriptRoot`、内存执行；`common.ps1` 的 dot-source 也改为显式 UTF-8 解码。**脚本文件本身仍保持无 BOM** |
| T-02 | 启动器传参变成位置参数（`BaseUrl = -PlatformUser`） | 数组 splat 不解析 `-Name` 形式的字符串 | 启动器改用 `-Params "k=v;k=v"` 解析为 hashtable 后 hashtable-splat |
| T-03 | `run-crud` / `run-security` 报 `The property 'platform' cannot be found` | 用例脚本块内用 `$script:sess`，而 `$sess` 是脚本块局部变量（启动器内存执行时 `$script:` 作用域不同） | 脚本顶部把 hashtable 绑定到脚本作用域（`$script:sess = $sess` 等），对象引用不变 |
| T-04 | `/actuator/health` 为 DOWN 导致 SM-00 失败 | h2 profile 未关闭 Redis health indicator（见 OBS-001） | E1 启动加 `--management.health.redis.enabled=false`；OBS-001 建议 dev 在 `application-h2.yml` 固化 |
| T-05 | SM-08 在 E1 失败（`total=1`） | H2 seed 只有平台租户，AC-01-1 要求 `total≥2` | 脚本改为**前置不足即 SKIP**（并打印原因），不再记 FAIL；E2 覆盖 |
| T-06 | SEC-07 在 E1 失败（503 `A0110`） | h2 未配 demo 库（预期） | 同上改为 SKIP；SEC-15/16 在缺少"另一个租户 ID"时也改为 SKIP（否则伪造值等于当前租户，属合法请求） |
| T-07 | CR-15 在 E2 失败（routers 命中=False） | 动态路由节点（契约 A5）**不含 `perms` 字段**，脚本却按 perms 匹配 | 改为按 `menuId` 匹配（CR-08 已定位副本菜单 ID）；**测试资产缺陷，非产品缺陷** |
| T-08 | SEC-16 在 E2 失败（嵌套 `tenantId` 返回 200） | P-21 的目标是"不能改租户归属"，不是"任何报文形状都必须被拒"；DTO 无该字段时 Jackson 忽略，落库 `tenant_id` = 会话租户（已验证 userId 2114 在 tenant 1） | 用例改为：顶层 `tenantId` 必须 `400 A0220`；嵌套未知结构允许 `400/200`，但**必须验证不在他租户落库** |
| T-09 | SEC-05 覆盖了 SEC-02 取到的 `tenantBId`（列表项无 `tenantId` 字段）→ SEC-15/16/70/80 退化 SKIP | 平台上下文用户列表只回 `tenantCode`，不回 `tenantId` | SEC-05 仅在真拿到 `tenantId` 时覆盖；`tenantBId` 以 b_admin 登录响应为准 |
| T-10 | SEC-08 依赖租户切换发现租户 B 资源 ID，BUG-001 期间整段 SKIP | 切换端点缺失时无法进入租户 B 上下文 | 改用 **b_admin 自身会话**读取本租户角色/菜单/部门/字典/商品 ID，完全不依赖切换 |
| T-11 | SEC-90 用平台管理员停用他租户用户 → `403`（先查后写拦住），用例失效 | 平台管理员在平台上下文改他租户用户按 D-B2-01 语义被拒 | 改用 **a_admin（本租户管理员）** 执行停用/恢复 |
| T-12 | SEC-42 范围外修改返回 `400 A0200`（参数校验先拦） | `PUT /demo/product` 的 `price`/`stock`/`status` 为必填，我只传了 `productName` | 先用 a_admin 取原值补全必填字段再发越权请求，确保测到"先查后写"而非参数校验 |
| T-13 | `java -Dfile.encoding=UTF-8` 在 PowerShell 中被拆成 `.encoding=UTF-8` | PowerShell 对 `-Dxxx=yyy` 的解析 | 以引号包裹：`'-Dfile.encoding=UTF-8'`（`Start-Process` 用数组元素不受影响） |
| T-14 | 执行期后端进程被"构建期 jar 覆盖"打断（`Unable to access jarfile`） | dev 在 E2 期间跑 `mvn clean package`，target 被清空；IntelliJ 常驻 Maven 进程使"maven 进程=0"无法作为构建结束判据 | 改为"启动重试 + 健康检查"（最多 6 次）；启动脚本与用例执行放在**同一次调用**内，避免跨调用期间 jar 被替换 |
