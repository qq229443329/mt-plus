# 发布前技术验证清单（G5 可直接引用）

> 文档编号：`mtrbac-release-verify-v1.1` ｜ 阶段：G5 发布准备 → **Boot 4.2 维护准出** ｜ 日期：2026-12-17（v1.0：2026-12-09）
> 用途：把 `datasource-verification.md` + `deployment-notes.md §8` 的必跑验证整合成**可勾选清单**。
> **「阻断」列 = 是 的项，任一条不通过即不得发布。**
>
> **维护准出说明（2026-12-17）**：主分支已升级 **Spring Boot 4.2.0**（见 `tech-spec.md` §1.5）。下列期望已与 `seed-data.sql` **v1.2**、`db/init.sql` 对齐：**63** 平台菜单 / **60** 权限码 / **128** 模板授权；契约 **84** 端点。构建目录为 **`mt-server/`**（非历史文档中的 `mt-plus/mvn` 根）。

图例：✅ = 已通过（含本次本地复跑）；☐ = 待环境侧复勾（§2～§3 部署后项）

---

## 1. 构建与自动化测试

| # | 验证项 | 命令 | 期望输出 | 不通过怎么办 | 阻断 | 2026-12-17 |
|---|---|---|---|---|---|---|
| 1.1 | 全量构建与测试 | `cd mt-server && mvn -o -B clean verify` | `BUILD SUCCESS`；合计 **229** 例（framework **84** + system **5** + admin **140**），Failures/Errors/Skipped 均为 **0** | 看 `target/surefire-reports/*.txt` 定位；**不允许 skip 掉失败用例**；勿设空 `MT_DB_PASSWORD`，用 `MT_MYSQL_PASSWORD` | **是** | ✅ |
| 1.2 | 三形态真实启动 | 包含在 1.1（`AllProfilesStartupIT`） | `Tests run: 3`（`mysql` / `rw` / `full`），Skipped: 0；本机无 MySQL+Redis 时会 **assume 跳过** | 补齐 3306/6379 后重跑；`h2` profile 已移除（DEP-8） | **是** | ✅（3/3） |
| 1.3 | 产物完整性 | `jar tf mt-admin/target/mt-admin-1.0.0.jar` 过滤 `application` | **4** 份：`application.yml` + `application-mysql.yml` + `application-rw.yml` + `application-full.yml` | 重新 `mvn -o -B package` | **是** | ✅ |

---

## 2. 启动与配置验证（每个环境部署后必做）

| # | 验证项 | 命令 | 期望输出 | 不通过怎么办 | 阻断 |
|---|---|---|---|---|---|
| 2.1 | **profile 已显式指定** | `env \| grep MT_PROFILE` | `mysql` / `rw` / `full` | 未设会启动失败（DEP-8 刻意设计），按 `ops-runbook §3.1` 处置 | **是** |
| 2.2 | **启动横幅正确** | `grep -A2 "Active profiles" app.log` | `Active profiles: [mysql]`（rw→`[rw, mysql]`，full→`[full, mysql, rw]`）；`Datasource URL` 中密码为 `***` | 横幅 profile 不符 → 检查 `MT_PROFILE`；active profiles 为空则 DEP-8 启动失败 | **是** |
| 2.3 | 健康检查 | `curl -s localhost:8090/actuator/health` | `{"status":"UP","groups":["liveness","readiness"]}` | 见 `ops-runbook §3.5/§4`（多为 Redis/DB 不可用） | **是** |
| 2.4 | 就绪/存活探针 | `curl -s .../actuator/health/readiness`、`.../liveness` | 均 `{"status":"UP"}` | 同上 | **是** |
| 2.5 | 表结构校验（F-62） | `grep "启动期表结构校验通过" app.log` | `...12 张业务表均含 tenant_id，唯一索引均以 tenant_id 为最左前缀，@DataScope 列均存在` | 见 `ops-runbook §3.4` | **是** |
| 2.6 | 无启动 ERROR | `grep -c " ERROR " app.log` | `0` | 逐条确认是否为已知可忽略项 | 否（需评估） |
| 2.7 | 业务冒烟 | `curl -s -o /dev/null -w '%{http_code}' localhost:8090/api/auth/captcha` | `200` | 见 `ops-runbook §3` | **是** |
| 2.8 | 数据库初始化 | 执行 `docs/04-qa/automation/sql-asserts.sql` **A-1～A-1 后三段**（平台菜单/授权/中文） | 见脚本注释：**63** 平台菜单、**60** 权限码、**128** 模板授权（`tenant_id=0`）、`个人中心` 无乱码 | `db/init.sql` 或 `seed-data.sql` v1.2 | **是** |
| 2.11 | 接口冒烟（可选） | **PS 5.1**：`powershell -NoProfile -ExecutionPolicy Bypass -File docs/04-qa/automation/run-utf8.ps1 -Script run-smoke.ps1 -Params "PlatformUser=admin;PlatformPassword=***"`（PS 7+ 可直接 `pwsh -File run-smoke.ps1 …`） | 退出码 **0**；SM-* 全通过（**SM-08** 在仅 H2 单租户库上记 **SKIP** 不计失败）；脚本化时后端加 `--mt.auth.captcha-enabled=false`，或 `redis-cli` 取码后传 `-CaptchaKey/-CaptchaCode` | `automation/README.md` §3 | 否 |
| 2.9 | 生产关闭文档 | `curl -s -o /dev/null -w '%{http_code}' localhost:8090/v3/api-docs` | `404`（`MT_SWAGGER_ENABLED=false`） | 设置该环境变量后重启 | 否（建议） |
| 2.10 | 日志级别 | `grep "com.mt" app.log \| head` | 无 `DEBUG` 刷屏（`MT_LOG_LEVEL=INFO`） | 设置 `MT_LOG_LEVEL=INFO` | 否 |

---

## 3. 多数据源能力验证（**启用主从/模块库时强制**）

> 原理与方法见 `datasource-verification.md`。判断标准只有一条：**数据库自己说 SQL 在哪个库执行**。

### 3.1 读写分离（`rw` / `full`）

| # | 验证项 | 命令 | 期望输出 | 不通过怎么办 | 阻断 |
|---|---|---|---|---|---|
| 3.1.1 | **装配日志** | `grep "读写分离已装配" app.log` | `读写分离已装配：逻辑库 master → RwRoutingDataSource(master + slave)；...` | **没有这行 = 没装配**（BUG-006 现场）：检查 `mt.datasource.rw.enabled` 是否被其它 profile 文件覆盖为 false | **是** |
| 3.1.2 | 基线读 | 登录取 `$SID` 后 `curl -H "Authorization: Session $SID" .../api/auth/routers` | `200` | 检查主/从连通性 | **是** |
| 3.1.3 | **反面断言：读真走从库** | `MT_SLAVE_URL` 指向**不存在的库**（如 `mtrbac_absent_db`）重启后，同 `$SID` 读 `/api/auth/routers` | **`503`**，body `{"code":"A0110",...}` | 若返回 `200` → 读仍走主库，**禁止上线** | **是** |
| 3.1.4 | 写不受影响 | 同上环境 `curl -X POST -H "Authorization: Session $SID" .../api/auth/logout` | `200` | 说明写也被路由到从库 → 检查 `RwContext` 打标 | **是** |
| 3.1.5 | 恢复后正常 | 从库改回真实地址重启，读接口 | `200` | —— | **是** |

### 3.2 模块独立库（`demo` / `full`）

| # | 验证项 | 命令 | 期望输出 | 不通过怎么办 | 阻断 |
|---|---|---|---|---|---|
| 3.2.1 | 数据可区分 | `SELECT COUNT(*) FROM mtrbac_demo.demo_product;` / `... FROM mtrbac.demo_product;` | 前者有数据（测试用 6 行）、后者 `0` | 按 `seed-test-data-demo.sql` 造数 | **是** |
| 3.2.2 | 读到的是模块库 | `curl -H "Authorization: Session $SID" '.../api/demo/product/page?pageSize=10'` | `total` = 模块库行数，且数据就是那几行 | 检查 `MT_DEMO_URL` 与 `@DS("demo")` 是否标在 Service | **是** |
| 3.2.3 | 库名自证 | `curl -H "Authorization: Session $SID" .../api/demo/product/db-name` | `{"database":"mtrbac_demo"}` | 同上 | **是** |
| 3.2.4 | 故障隔离 | `MT_DEMO_URL` 指向死端口（如 `:3399`）重启 | 应用**仍启动**；`/api/demo/product/page` → `503 A0110`；`/api/auth/captcha` → `200` | 若应用起不来 → `initialization-fail-timeout: -1` 未生效（OBS-004） | **是** |

### 3.3 租户隔离

| # | 验证项 | 命令 | 期望输出 | 不通过怎么办 | 阻断 |
|---|---|---|---|---|---|
| 3.3.1 | 跨租户读 | A 租户账号 `GET /api/system/user/{B租户用户id}` | `403 A0302`，响应体不含对方字段 | 检查 `OwnershipChecker` 探测链 | **是** |
| 3.3.2 | 同租户超范围 | A 租户受限账号访问范围外记录 | `403 A0304` | 检查 `@DataScope` 声明 | **是** |
| 3.3.3 | 伪造 tenantId | 业务写接口请求体带 `tenantId` | `400 A0220` | 检查 `TenantIdGuardAdvice`；确认未被误加 `@AllowTenantIdInBody` | **是** |

---

## 4. 数据回滚与版本回滚

### 4.1 逻辑删除的数据怎么恢复（"撤销删除操作"）

系统所有删除都是**逻辑删除**：`del_flag` 从 `'0'` 改为 `'2'`，并**改写唯一列**避免唯一索引冲突。
改写规则（`LogicalDeleteHelper`）：`原值 + "_d" + 7 位零填充主键`，例如：

```
username = 'a_dev'  →  'a_dev_d0000402'
role_key = 'r_dev'  →  'r_dev_d0001006'
```

**恢复一条删除记录的完整步骤**（以用户为例）：

```sql
-- ① 先确认要恢复的记录（用改写后的值模糊匹配）
SELECT user_id, tenant_id, username, del_flag, update_time
FROM sys_user
WHERE tenant_id = 1 AND del_flag = '2' AND username LIKE 'a_dev_d%';

-- ② 恢复：把 del_flag 改回 '0'，同时把唯一列后缀去掉
--    ⚠️ 注意：若原值已被新记录占用（同名新建过），此步会触发唯一索引冲突，需先处理新记录
UPDATE sys_user
SET del_flag = '0',
    username = REGEXP_REPLACE(username, '_d[0-9]{7}$', ''),
    update_time = NOW()
WHERE tenant_id = 1 AND user_id = 402 AND del_flag = '2';
```

**各表被改写的唯一列**（恢复时要一并还原）：

| 表 | 改写列 | 说明 |
|---|---|---|
| `sys_user` | `username` | 用户名租户内唯一 |
| `sys_role` | `role_key` | 角色标识租户内唯一 |
| `sys_menu` | `menu_name`（同父节点内唯一） | 菜单名 |
| `sys_dept` | `dept_name`（同父节点内唯一） | 部门名 |
| `sys_tenant` | `tenant_code`（**全局唯一，不含 `del_flag`**） | D-17：删除后改写后缀，防止重建同 code |
| `sys_dict_type` | `dict_type`、`dict_name` | 字典类型 |
| `sys_dict_data` | `dict_value` | 字典项值 |
| `demo_product` | `product_code` | 商品编码 |

**关联数据恢复**：删除用户时会**删除其会话**（墓碑键 `mt:sess:tomb:*`，TTL 1800s）与 `sys_user_role` 绑定。
恢复用户后需**手工补回角色绑定**：

```sql
INSERT INTO sys_user_role (tenant_id, user_id, role_id, create_by, create_time, del_flag)
VALUES (1, 402, 1002, 0, NOW(), '0');
```

**注意**：删除角色会连带删除 `sys_role_menu` / `sys_role_dept` 与用户绑定；恢复角色后需重新授权（建议用管理界面重新分配，而不是拼 SQL）。

**是否必须手工改库**：**是**。本期没有"回收站/撤销删除"功能（见 §5 已知限制），恢复只能靠 DBA 执行上述 SQL。

### 4.2 应用回滚时数据库 schema 是否兼容

**本期无 Flyway/Liquibase，schema 变更靠手工 SQL，因此"能否回滚"取决于变更类型**：

| 变更类型 | 新版本 → 旧版本回滚 | 说明 |
|---|---|---|
| **只加表**（如新增业务模块表） | ✅ **可回滚** | 旧版本不读新表，无影响 |
| **只加列**（且新列可空或有默认值） | ✅ **可回滚** | 旧版本 INSERT 不写该列 → 用默认值/NULL；旧版本 SELECT 不查该列 |
| **加列但 NOT NULL 且无默认值** | ❌ **不可回滚** | 旧版本 INSERT 会失败 → 必须先给默认值 |
| **改列名 / 改类型 / 缩短长度** | ❌ **不可回滚** | 旧版本 SQL 直接报错 |
| **删列 / 删表** | ❌ **不可回滚** | 数据已丢失 |
| **改唯一索引 / 索引顺序** | ⚠️ 需评估 | 影响 F-62 校验与唯一约束行为 |
| **仅数据变更（种子/字典）** | ✅ 可回滚 | 反向脚本恢复 |

**结论与硬性要求**：
1. 本期上线（首次发布）属于"**建库建表**"，回滚 = 停应用即可，无兼容问题；
2. **后续版本**若需支持快速回滚，schema 变更必须遵守**只增不改**原则（加表、加可空列），
   并在发布单里明确标注"本次变更是否向后兼容"；
3. **回滚前必须先备份** `sys_*` 关键表（`mysqldump --single-transaction`），否则无法恢复被删列/改类型的数据；
4. 旧版本应用**不会**校验"库里有新表/新列"，因此**多出的结构不会导致旧版本启动失败**（F-62 只校验必查清单内的表与 `@DataScope` 列）。

---

## 5. 已知限制清单（进发布说明"已知限制"章节）

> 均为**本期设计范围之外**或**已裁决接受**的限制，非缺陷。

### 5.1 数据源与部署

| # | 限制 | 影响 | 规避/说明 |
|---|---|---|---|
| L-01 | **读写分离未验证物理复制延迟** | 从库数据可能滞后于主库 | R-13：真实主从链路为 **G5 环境前置**；`mt.datasource.rw.lag-tolerance-ms` 可设 500~1000 规避"写后立即跨请求读" |
| L-02 | 从库不可用时**读请求直接 503**，不降级到主库 | 读能力不可用 | F-46 规则 3 刻意设计（避免雪崩）；需从库高可用（主从/哨兵） |
| L-03 | 模块库（`demo`）不可用时**该模块 503**，不影响其它数据源 | 仅该模块不可用 | F-47/D-25 设计；`initialization-fail-timeout: -1` 保证不拖垮启动 |
| L-04 | **多实例会话/权限共享强依赖 Redis** | Redis 故障 → 系统整体不可用（非降级） | `ops-runbook §4`；Redis 必须做主从/持久化 |
| L-05 | Redis 数据丢失后**会话不可恢复** | 全部用户需重新登录 | 设计使然（会话不落库） |
| L-06 | **无 Flyway/Liquibase**，schema 变更靠手工 SQL | 无法自动迁移与版本追踪 | §4.2 的"只增不改"原则 + 发布单标注兼容性 |
| L-07 | `h2` profile 仅用于离线演示 | 内存库、重启即丢 | DEP-8：未指定 profile 直接启动失败 |

### 5.2 功能范围

| # | 限制 | 影响 | 说明 |
|---|---|---|---|
| L-08 | **菜单模板变更不同步存量租户** | 修改平台模板后，已开通租户的菜单副本不变 | D-13 裁决：不自动同步；如需同步须逐租户手工处理 |
| L-09 | **字典无缓存** | 每次下拉都查库 | F-64 为 P2 下限（单表维护 + 下拉），高并发下拉场景需评估加缓存 |
| L-10 | **审计日志（登录/操作）不自动清理** | 表数据线性增长 | 需 DBA 定期归档；查询默认限 7 天、最大 90 天（仅限制查询范围，不删数据） |
| L-11 | ~~个人中心端点未实现~~（**G4 已交付** BUG-007：`ProfileIT`） | — | 保留条目仅作 G5 历史记录；维护准出以 IT 为准 |
| L-12 | 角色/菜单/部门**没有数据范围**（仅用户与示例商品有 `@DataScope`） | 这三类资源只有租户级隔离，无"按部门过滤" | 设计如此；`A0304` 只出现在用户/商品 |
| L-13 | **会话墓碑 TTL 1800s** | 停用用户 30 分钟后，旧 sessionId 返回 `A0230` 而非 `A0236` | D-QA-02：墓碑必须有限期；30 分钟内行为完全符合 AC-15-2 |
| L-14 | 平台上下文跨租户聚合列表**上限 1000 个会话键** | 会话数接近上限时列表截断 | 见 `ops-runbook §5.3`；不宜作为高频页面 |
| L-15 | 验证码为**4 位图片验证码**，无短信/邮件二次验证 | 安全性依赖密码强度 | 本期范围；生产建议配合网关限流 |
| L-16 | `@AllowTenantIdInBody` **仅 3 个端点**（A7/T5/T6） | 其它写接口请求体带 `tenantId` 一律 `400 A0220` | `tech-spec §5.4.1` 清单化，新增端点须查表判断 |
| L-17 | 日志表**不豁免**租户拦截器 | 登录失败（租户未识别）时以 `tenant_id=0` 记录并标注 | 设计如此，便于平台侧统一排查 |

### 5.3 性能

| # | 限制 | 影响 | 说明 |
|---|---|---|---|
| L-18 | 模糊查询 `LIKE '%kw%'` 无法用索引 | 大数据量时变慢 | 见 `ops-runbook §5.3` |
| L-19 | 性能基线为**单实例本机实测**（登录 P95 137ms） | 生产需按实际压测复核 | 多实例扩容前确认 DEP-4 已满足 |

---

## 6. 签署

| 项 | 结论 |
|---|---|
| 构建与自动化测试（§1） | ✅ 通过（2026-12-17 09:18，`mvn -o -B clean verify`，**229** 例 0 失败；含 P-05、OSS 文案、rw 默认从库 **127.0.0.1**） |
| 前端构建（维护轮） | ✅ 通过（2026-12-17，`mt-ui` `npm run build`，dist 73 文件） |
| 启动与配置（§2） | ✅ 通过（2026-12-17：`MT_PROFILE=mysql` 横幅/health/captcha；**sql-asserts 已在 MySQL 执行**；后端 **8090** 常驻） |
| 接口自动化 trilogy（§2.11 + A） | ✅ **83/83**（2026-12-17 09:05：`run-smoke` **24/24**、`run-crud` **24/24**、`run-security` **35/35**；E2=`seed-test-data.sql`；`DevUser=a_scope5`；报告见 `automation/reports/*-0905*.json`） |
| 人工冒烟（§5 第 8 步，B） | ✅ **2026-12-17**：`ui-accept.mjs` **19/19**（63 节点，报告 `ui-accept-2026-12-17T0151.json`）+ API 子集；**dist 73** |
| 数据回滚预案（§4.1） | ✅ **桌面演练**（2026-12-17：停 8090 → 保留 jar → 重启 UP；逻辑删除 SQL 走读未改库；证据 `.tmp/incident-20261217-0906/`） |
| 多数据源能力（§3，启用时必填） | ☐ 通过 / ✅ **未启用**（当前仅 `mysql` 单库） |
| schema 兼容性确认（§4.2） | ✅ 已确认（2026-12-17：**无** DDL/种子结构变更，仅应用与文档；回滚 = 停应用 + 上一 jar，见 §4.2 首版说明） |
| 已知限制已写入发布说明（§5） | ✅ 已确认（`release-notes.md` §9） |
| 仓库准线（双远程） | ✅ **`ceeb8bf`**（`origin/master` 与 `github/main` 已对齐，2026-12-17） |

验证人：dev（自动化 §1）  日期：2026-12-17  
复核人：shang（维护轮文档与合码核对）  日期：2026-12-17
