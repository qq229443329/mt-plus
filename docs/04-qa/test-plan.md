# 测试计划（G4）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-tp-v1.0 |
| 阶段 | G4 测试（**设计部分**，执行部分待后端 B2~B4 交付后开始） |
| 版本 | v1.0 |
| 日期 | 2026-12-09 |
| 主责 | qa |
| 上游依据 | [`../01-product/user-stories.md`](../01-product/user-stories.md)（196 条 AC）、[`../01-product/prd.md`](../01-product/prd.md)（64 功能 / 25 错误码 / N-01~N-12）、[`../01-product/permission-model.md`](../01-product/permission-model.md)（45 权限码 / 5 类数据范围 / 鉴权 7 步）、[`../01-product/data-dictionary.md`](../01-product/data-dictionary.md)（12 张 sys_ 表 + 初始化数据）、[`../02-design/api-contract.md`](../02-design/api-contract.md)（66+ 端点）、[`../02-design/tech-spec.md`](../02-design/tech-spec.md)、[`../02-design/gate-review.md`](../02-design/gate-review.md)（13 项 Lead 裁决）、[`../00-project/environment-baseline.md`](../00-project/environment-baseline.md)、[`../03-dev/dev-log.md`](../03-dev/dev-log.md)（P-01~P-17） |
| 配套资产 | [`./test-cases.md`](./test-cases.md)、[`./security-matrix.md`](./security-matrix.md)、[`./automation/`](./automation/) |

---

## 1. 测试目标与范围

### 1.1 目标（逐条对齐立项稿 §3 的成功度量）

| # | 立项稿度量 | 本计划的验收口径 | 证据形式 |
|---|---|---|---|
| M1 | 新业务模块接入 = 1 模块 + 1 张表，**零改动**权限内核 | `demo` 模块 5 个端点全通，租户隔离/按钮权限/数据范围自动生效；`framework` 模块源码零改动（版本 diff 为空） | TC-185~TC-189 + `git diff` 记录 |
| M2 | 跨租户越权拦截率 **100%** | 越权矩阵 180 格全部符合预期（含 10 个高危场景），`run-security.ps1` 通过率 100%，失败 0 | [`./security-matrix.md`](./security-matrix.md) 执行记录 + 脚本汇总表 |
| M3 | 3 种数据源形态各自启动并跑通核心链路 | `shared` / `rw` / `full` 三份 profile 各启动一次 + 冒烟一次；组合形态下越权仍 100% 拦截 | 启动日志 + 冒烟记录（含请求/响应） |

补充目标（承接 PRD 非功能需求）：N-01 性能冒烟达标、N-04/N-05/N-06 安全断言通过、N-07 降级行为正确、N-10 构建成功、N-11 单测覆盖 ≥60%。

### 1.2 测试范围

| 覆盖 | 内容 |
|---|---|
| 在范围 | 35 个用户故事 / 196 条验收标准全覆盖（见 `test-cases.md` 覆盖率统计表）；64 个功能中 P0 56 + P1 7 + P2 1 全部有对应用例；25 个错误码 + `00000` 全部被至少一条用例断言；60 个权限码（§3.3+§3.4）全部被越权矩阵引用；5 类数据范围各有用例；3 种数据源形态；12 张表初始化数据一致性 |
| 不在范围 | 性能压测（仅冒烟，不做容量规划）；浏览器兼容矩阵（只做 Chrome/Edge 手工抽查）；渗透测试（不做工具化扫描）；`docs/01-product`、`docs/02-design`、`mt-plus/`、`mt-plus/mt-ui/` 的任何修改（发现矛盾只登记，不改文档）；Java 单测编写（属 dev 职责，qa 只复核覆盖点） |

### 1.3 交付边界（本阶段）

本阶段只交付**测试资产**（计划 / 用例 / 越权矩阵 / 自动化脚本），不产出执行结果与缺陷单。执行部分在 dev 交付 B2~B4（系统模块 66 端点 + 数据权限 + 多数据源 + 审计）后启动。

---

## 2. 分层测试策略

| 层 | 目标 | 手段 | 工具/资产 | 通过标准 | 主责 |
|---|---|---|---|---|---|
| L1 单元测试（复核） | 内核逻辑正确 | 复核 dev 已交付 102 用例的**覆盖点**，找出未覆盖分支并要求补测 | surefire 报告 + `dev-log.md` §6；qa 输出「单测覆盖点复核表」（§3） | 102 用例全绿；核心模块行覆盖 ≥60%（N-11）；复核表列出的缺口由 dev 补测或书面豁免 | dev 写 / qa 复核 |
| L2 接口测试 | 契约一致（路径/入参/出参/错误码/分页/时间格式） | 逐端点正向 + 参数边界 + 异常分支 | `automation/run-crud.ps1`、`run-smoke.ps1`、`test-cases.md` | 响应体恒为 `{code,msg,data,traceId}`；错误码与 PRD §12 逐字一致 | qa |
| L3 越权与安全测试 | 越权拦截率 100%，无数据泄漏 | 9 资源 × 5 操作 × 4 攻击类型矩阵；10 个高危场景 | `security-matrix.md`、`automation/run-security.ps1` | 180 格全部命中期望 HTTP + 业务码 + 数据断言；401/403 响应体不含对方业务字段 | qa |
| L4 多数据源测试 | 三形态可切换、降级正确、写后读一致 | profile 切换 + 故障注入（停从库 / 不配 demo 库） | `run-smoke.ps1 -Profile`、`sql-asserts.sql`、AC-29/30/31 用例 | 三形态均启动成功；从库故障 503 `A0110` 且写不受影响；`strict:true` 生效（P-13） | qa + dev |
| L5 数据一致性测试 | 多表事务一致性、逻辑删除与唯一索引、授权行数 | 建租户后核对 **63** 菜单 / 3 角色 / **65** 授权行；删除后核对关联表 | `sql-asserts.sql`（只读 SELECT）+ 用例内 DB 断言 | AC-02-1、AC-19-1、AC-22-5、AC-F61-1/2 全通；无孤儿关联行 | qa |
| L6 性能冒烟 | N-01 阈值 | 50 并发登录（N-02）、列表 1 万行 P95 | `run-smoke.ps1 -Perf`（串行 20 次取 P95，仅冒烟不压测） | 登录 P95 ≤ 500ms；列表 P95 ≤ 800ms；50 并发 0 失败 | qa |

### 2.1 执行顺序（每轮回归固定顺序）

1. 环境自检（§4 矩阵 + P-01/P-02/P-13/P-09 前置检查）→ 2. `run-smoke.ps1`（认证闭环）→ 3. `run-crud.ps1`（主链路）→ 4. `run-security.ps1`（越权矩阵）→ 5. 手工/专项用例（多数据源故障注入、前端 DOM、启动期校验）→ 6. 汇总。

> 顺序理由：越权矩阵依赖 `run-crud.ps1` 造出的「租户 A/B + 多角色用户 + 商品数据」，否则会出现「无数据可越权」的假通过。

---

## 3. 单元测试复核（qa 只复核覆盖点，不写 Java 单测）

dev 已交付 **114 个用例**（`dev-log.md` §6.1 61 + §6.2 41 + §6.3 B2 12）。qa 复核结论与缺口如下，缺口需 dev 补测或由 Lead 书面豁免：

| # | 已覆盖（复核通过） | 复核依据 |
|---|---|---|
| 1 | 26 个错误码与 PRD §12 逐条一致（含 HTTP 状态、文案、占位符渲染） | `ErrorCodeTest` 6 例 |
| 2 | 分页越界 `A0210`、排序白名单 9 列、注入串被挡 | `PageQueryTest` 6 例 |
| 3 | 租户上下文 set/get/clear、嵌套与异常恢复、跨线程 100 次 A/B 交替不串租户 | `TenantContextTest` 6 + `TenantAwareTaskDecoratorTest` 4 |
| 4 | `A0220` 三分支（含 Map 入参） | `TenantIdGuardAdviceTest` 6 |
| 5 | 5 类数据范围合并、`1` 短路、并集、无角色空集、停用角色排除 | `DataScopeServiceTest` 9 |
| 6 | 拦截器顺序 tenant→dataPermission 且 AND、scope 1/2/3/5 行数断言 | `DataPermissionOrderTest` 8 |
| 7 | 读写分离按意图路由、事务内强制主库、从库宕机 `A0110` 不降级 | `RwRoutingDataSourceTest` 8 |
| 8 | `@DS` 未配置 → 503 `A0110`（`strict:true` 生效） | `SafeRoutingDataSourceTest` 5 + `DemoUnavailableIT` 2 |
| 9 | 启动期表结构校验 V-1~V-4（缺 `tenant_id` 点名表、唯一索引首列错点名索引） | `TableStructureVerifierIT` 4 |
| 10 | 认证闭环（验证码一次性、`A0233` 不可区分、Cookie 兜底）、会话生命周期（`A0230`/`A0232`/并发 5 上限/滑动续期）、租户隔离（`A0303` 且会话保留） | `AuthFlowIT` 8 + `SessionLifecycleIT` 5 + `TenantIsolationIT` 5 |
| 11 | 初始化数据 **63** 菜单 / **60** 权限码 / **128** 授权行（含设置+OSS；`seed-data.sql` v1.2） | `MtApplicationTests` 8 |
| 12 | **B2 新增**：越权矩阵 4 类全覆盖（跨租户 `A0302`、范围外 `A0304`、无权限码 `A0301`、伪造 `tenantId` `A0220`）+ 正向对照 + 列表静默过滤；租户开通 C-01（**63** 菜单 + 3 角色 + **65** 授权行） | `CrossTenantAccessIT` 9 |
| 13 | **B2 新增**：防篡改前移到原始 JSON 扫描（数字/字符串 `tenantId`、null、非 JSON、空 body、Map 兜底） | `TenantIdGuardAdviceTest` 9（+3） |

| # | 覆盖缺口（qa 要求补测，均在 B2~B4 范围内） | 影响 | 建议用例数 |
|---|---|---|---|
| GAP-01 | `OwnershipChecker` 四类判定顺序（范围内 → `A0302` → `A0304` → `A0203`）：B2 已由 `CrossTenantAccessIT` 覆盖部分场景，但**"同租户不同部门/不同创建人 → A0304"**（P-22 回归）与"不存在 → A0203"仍缺低层单测 | 判定顺序错会让越权者探测数据存在性（R-09），且会把范围外误判成跨租户 | 4（**优先级提升：P0**） |
| GAP-02 | `OperLogAspect` 脱敏（`***`）、`oper_param` 截断 2000、失败留痕 `status=1` + `error_msg` 无单测 | AC-33-2/3/4 无低层证据 | 4 |
| GAP-03 | 登录失败锁定窗口（第 5 次正确密码仍成功 / 第 6 次 423 / 11 分钟自动解锁 / 成功清零 / 未知租户不计数） | AC-09-1~5 仅能靠接口用例，缺少边界证据 | 5 |
| GAP-04 | 菜单副本复制（`Map<oldMenuId,newMenuId>` 两遍写入）失败回滚与授权行数一致性（B2 已用真实开通逻辑覆盖正向，**回滚路径**仍缺） | AC-02-1/02-5 | 3 |
| GAP-05 | 字典模块（2 表 8 端点）零单测（CR-01 新增范围） | D-14/CR-01 交付无证据 | 4 |
| GAP-06 | 在线会话 `sessionId` 脱敏 + `sessionKey` 权限门控（D-15） | AC-F13-1 | 2 |
| GAP-07 | 租户参数 `TenantRuntimeConfig` 缓存 DEL 与生效（F-06） | AC-F06-1 | 2 |
| GAP-08 | 跨租户切换（A7/A8）会话 `currentTenantId` 改写与路由刷新 | AC-F07-1~4 | 3 |
| GAP-09 | **权限时效性**（角色授权变更/删角色/停用用户后 ≤5s 生效）无"耗时数字"单测 | 准出硬指标 X-9 依赖 B3 给出实际数字 | 3 |

> 合计建议补测 **30** 个用例。**归属已明确**：这 30 条属**开发职责**，Lead 已转 dev 评估；若最终不做，由 Lead 出具**书面豁免**（记录残留风险），**qa 不承担**该项，只负责在准出评审时核对"补测完成数 / 豁免记录"二者之一存在。
>
> **静默缺陷专项（P-20/P-21/P-22）**：这三条都是"以为防住了其实没防住"，qa 已在 `test-cases.md` 落地为 TC-REG-20/21/22（P0），并要求 **断言具体业务码**（`A0302`／`A0304`／`A0220`），只断言 `403` 的用例视为无效断言。

---

## 4. 环境矩阵

| # | 环境 | 用途 | 启动方式 | 存储 | 数据 |
|---|---|---|---|---|---|
| E1 | **MySQL 冒烟**（原 H2 profile 已移除） | 脚本化冒烟、契约探针 | `cd mt-server`；`MT_PROFILE=mysql`；`java -jar mt-admin\target\mt-admin-1.0.0.jar --mt.auth.captcha-enabled=false` | Redis **db5** + MySQL `mtrbac` | `db-schema.sql` + `seed-data.sql` |
| E2 | **真实 MySQL 8.0.31 + Redis 5.0.14.1**（端到端，唯一可判定"通过"的环境） | 全量用例、越权矩阵、多数据源、审计落库、数据一致性 | `MT_PROFILE=mysql`（或 `rw` / `full`，见 `spring.profiles.group`） | Redis **db5**（db0 有他人 key，禁用）；MySQL `mtrbac` 库 | `db-schema.sql` + `seed-data.sql`（`mysql --default-character-set=utf8mb4`） |
| E3 | **三形态**：`shared` / `rw` / `full` | M3 度量 | 同一 jar 换 profile | `rw`/`full` 需从库与 `demo` 独立库；本机无第二实例 → 用**同实例不同库**模拟（`mtrbac_slave`、`mtrbac_demo`），并在记录中注明"同实例不同库，非物理主从" | 同上 |
| E4 | **前端** | 页面/指令/DOM 断言 | `cd mt-ui`；`node node_modules/vite/bin/vite.js build` 或 dev（proxy `/api → 127.0.0.1:8090`） | — | 后端 E1/E2 |

环境事实（`environment-baseline.md` §4/§6）：端口 **8090**（8080 被占用）；MySQL `127.0.0.1:3306` root（密码 `MT_MYSQL_PASSWORD`）；Redis `127.0.0.1:6379`（`MT_REDIS_PASSWORD`，**db5**）；**无 Docker、无 mysql CLI**（DB 断言用 JDBC/应用侧只读接口）；**无外网**（Maven/npm 全离线）。

### 4.1 环境红线（违反即中止测试）

1. **只碰 `mtrbac` 库**（及测试专用 `mtrbac_slave` / `mtrbac_demo`）；本机 40+ 既有业务库禁止任何写操作。
2. Redis **只用 db5**，禁止 `FLUSHALL`/`FLUSHDB`（会清 db0 他人数据）；清理只用 `DEL mtrbac:*`（限定 db5）。
3. 构建/启动前先 `Stop-Process` 掉 `*mt-admin*`（P-09）；任何 `mvn` 调用必须带 `-o`。
4. 所有产出文件**无 BOM**（P-17）；构建前跑 BOM 检查脚本。

### 4.2 每轮开工前环境自检（8 项，全部通过才准入）

| # | 检查 | 方法 | 期望 | 关联坑 |
|---|---|---|---|---|
| E-1 | 应用进程已停止 | `Get-Process *java*` | 无 `mt-admin` 进程 | P-09 |
| E-2 | 启动日志无数据源异常 | 启动后检索日志 `CannotFindDataSourceException` | 0 命中 | P-01 |
| E-3 | `strict` 已开启 | 检查 `spring.datasource.dynamic.strict` | `true`（所有 profile） | P-13 |
| E-4 | 中文未乱码 | `SELECT menu_name FROM sys_menu WHERE menu_id=1800` | `个人中心` | P-02 |
| E-5 | 初始化行数正确 | `SELECT COUNT(*)` 于 sys_menu / sys_role / sys_user_role | **63** / 4 / 1（admin 绑定） | R-07 |
| E-6 | 权限码数量 | `SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms<>''` | **60** | R-07 |
| E-7 | 健康检查 | `GET /actuator/health` | `{"status":"UP"}` | AC-31-1 |
| E-8 | Redis 会话库可用 | `PING`（db5） | `PONG`，且 `KEYS mt:sess:*` 为空（干净启动） | N-07 |

---

## 5. 测试数据策略

### 5.1 数据基线（对齐 `user-stories.md` §0）

| 对象 | 取值 | 来源 |
|---|---|---|
| 平台租户 | `tenant_id=0`、`tenant_code=platform`、`status=0` | seed |
| 超级管理员 | `user_id=1`、`admin`、角色 `super_admin`（**60** 权限码短路全集） | seed |
| 租户 A / B | `tenant_id=1`（`tenantA`）/ `2`（`tenantB`），`status=0` | 由 `run-crud.ps1` 或手工按 F-02 开通 |
| 租户 A 部门 | 总部 `1001` → 研发部 `1002` → 前端组 `1003`；市场部 `1004`（父 `1001`） | 造数脚本（`run-crud.ps1 -SeedDepts`） |
| 租户 B 部门 | 总部 `2001` → 研发部 `2002` | 同上 |

### 5.2 账号矩阵（**5 类数据范围各一个用户**，AC 基线 + 补充）

| 账号 | 租户 | 部门 | 角色（data_scope） | 用途 |
|---|---|---|---|---|
| `admin` | 0 | — | `super_admin`(1) | 平台视角、跨租户、超管全集 |
| `a_admin` | 1 | 1001 | `tenant_admin`(1) | AC 基线：租户管理员 |
| `a_mgr` | 1 | 1004 | `qa_scope3`(**3** 本部门) | AC 基线：本部门可见 |
| `a_dev` | 1 | 1003 | `qa_scope5`(**5** 仅本人) | AC 基线：仅本人 |
| `a_other` | 1 | 1003 | `qa_scope5`(**5** 仅本人) | AC 基线：他人数据（越权目标） |
| `a_scope2`（补充） | 1 | 1002 | `qa_scope2`(**2** 自定义 `[1002,1004]`) | 自定义部门范围 |
| `a_scope4`（补充） | 1 | 1001 | `qa_scope4`(**4** 本部门及以下) | 含子孙部门 |
| `multi`（补充） | 1 | 1004 | `qa_scope3` + `qa_scope2` | 多角色并集（AC-26-1） |
| `b_admin` | 2 | 2001 | `tenant_admin`(1) | 跨租户攻击目标 |

密码策略：**不写进任何文档与脚本**，由执行人通过参数传入（`-Password` / 环境变量 `MT_QA_PWD_*`）。初始密码统一由造数脚本 `run-crud.ps1` 按 `-InitPassword` 参数设置。

### 5.3 业务数据（数据范围与越权矩阵的被攻击对象）

| 数据 | 内容 | 用途 |
|---|---|---|
| `demo_product`（租户 A） | `P1`（`a_dev` 建，dept 1003）、`P2`（`a_other` 建，dept 1003）、`P3`（`a_mgr` 建，dept 1004）、`P4`（`a_admin` 建，dept 1001） | AC-25-1~5、AC-26、越权矩阵 |
| `demo_product`（租户 B） | `PB1`（`b_admin` 建） | 跨租户目标（AC-30-3、AC-27） |
| 会话 | 每账号 1~6 个（AC-08-1 需 6 个） | 并发登录、强制下线、越权矩阵 |
| 日志 | 登录日志 ≥20 条（含失败）、操作日志 ≥10 条（含各类 `business_type`） | AC-32/33、AC-F13 |

### 5.4 造数与清理规则

1. **可重复执行**：所有脚本用"时间戳/随机后缀 + 唯一编码"命名（如 `qa_t` + 6 位随机，长度 ≤20 满足 `^[A-Za-z0-9_]{4,20}$`），避免唯一索引冲突。
2. **自清理**：`run-crud.ps1` 在 `finally` 中按"停用用户 → 删用户 → 删部门 → 停用租户 → 删租户"顺序回收；回收失败只告警不改退出码（残留数据由下一轮 `-Cleanup` 兜底）。
3. **禁止造数破坏基线**：不得修改 `tenant_id=0` 模板数据、不得改 `admin`（AC-15-4/AC-16-4/AC-18-5 只做"尝试被拒"用例，不做真实修改）。
4. **数据范围用例必须失效缓存**（P-16）：改角色绑定/数据范围后，若断言不生效，先排查权限版本号是否 `INCR`，不要靠等待 TTL 蒙混。

---

## 6. 准入与准出标准

### 6.1 准入标准（进入 G4 执行的条件，缺一不可）

| # | 条件 | 判定 |
|---|---|---|
| A-1 | `mvn -o clean verify` 成功，且 **surefire `Tests run` 总数 ≥ 114（B2 累计）并随 B3/B4 递增**，最终以 `dev-log.md` 报告的累计数为准；不是只看 BUILD SUCCESS | 构建日志贴出用例数（P-03） |
| A-2 | B2~B4 交付完成：66 个端点全部可访问（`/v3/api-docs` 分组齐全） | 端点清单勾选 |
| A-3 | E1（H2）与 E2（MySQL+Redis db5）均启动成功，§4.2 八项自检全绿 | 自检记录 |
| A-4 | 测试账号矩阵（§5.2）已就绪：由 dev B4 交付的 `seed-test-data.sql` 提供（平台租户、`tenantA`/`tenantB`、每租户 2 部门、5 类数据范围各 1 账号、`a_admin`/`b_admin`/`a_min`）；`run-crud.ps1` 的随机后缀造数逻辑保留用于自造链路数据 | 登录成功证据 + seed 脚本执行记录 |
| A-5 | `run-smoke.ps1` 通过（认证闭环 12 条断言全绿） | 脚本汇总表 |
| A-6 | 无阻塞级缺陷（P0 缺陷为 0） | 缺陷清单 |
| A-7 | 三份 profile（`shared`/`rw`/`full`）配置已就绪（含从库与 `demo` 库连接） | 配置文件 |

### 6.2 准出标准（G4 门禁通过 = 可进入 G5 发布）

| # | 条件 | 度量 |
|---|---|---|
| X-1 | 196 条 AC 全部执行，通过率 100%（或失败项有 Lead 书面豁免） | `test-cases.md` 执行结果列 |
| X-2 | 越权矩阵 180 格 + 10 高危场景 **100% 拦截**，401/403 响应体无对方业务字段（N-06） | `security-matrix.md` 执行记录 |
| X-3 | M1/M2/M3 三条立项度量全部有证据 | 冒烟记录 + 版本 diff + 三份启动日志 |
| X-4 | P0/P1 缺陷清零或有书面豁免（谁批准/理由/残留风险/复查时间） | 缺陷单 + 豁免记录 |
| X-5 | 性能冒烟达标：登录 P95 ≤500ms、列表 P95 ≤800ms、50 并发 0 失败（N-01/N-02） | `run-smoke.ps1 -Perf` 输出 |
| X-6 | 构建与产物可复现：后端 `mvn -o clean verify`、前端 `vite build` 均成功（N-10） | 构建日志 |
| X-7 | 初始化脚本幂等（AC-F61-2）、中文无乱码（P-02）、无 BOM（P-17） | SQL 断言 + BOM 检查输出 |
| X-8 | 缺陷趋势收敛：最后 2 轮回归新增 P0/P1 缺陷为 0 | 缺陷统计 |
| **X-9** | **权限时效性硬指标（Lead 追加）**：改角色授权 / 删角色 / 停用用户后，权限与数据范围 **≤5 秒**生效（回收类要求）；三条接口级用例 TC-PERM-01/02/03 全部通过且**耗时时间戳留档**（后端 B3 集成测试给实际数字，qa 接口级独立复核） | 轮询日志 + 时间戳记录；超 5 秒判 P1 |
| **X-10** | **静默缺陷回归**：P-20（跨租户须 `A0302`）、P-21（伪造 `tenantId` 三形态须 `A0220`）、P-22（同租户超范围须 `A0304`）全部通过，且**断言具体业务码**而非仅 403 | TC-REG-20/21/22 执行记录 |

---

## 7. 风险与应对

| # | 风险 | 等级 | 对测试的影响 | 应对 |
|---|---|---|---|---|
| R-QA-01 | **前端无外网，只能用既有 `node_modules`**（无 vitest/playwright 等测试框架） | 高 | AC-24-1/24-2（DOM 是否被移除）、AC-34-1~4、AC-F53/F55 等 **8 条前端 AC 无法自动化** | 降级为"手工用例 + 浏览器控制台断言脚本片段"（`document.querySelector('[data-perm="…"]')` 手敲），执行记录附截图；若 Lead 要求自动化，需变更控制引入测试框架（当前不具备离线条件） |
| R-QA-02 | 本机**无第二个 MySQL 实例**（无 Docker） | 中 | 读写分离/模块多库只能用"同实例不同库"模拟，无法验证真实主从延迟 | 在 E3 记录中显式标注"非物理主从"；AC-29-3（从库宕机）改为"把 `slave` 指向不存在的库/端口"注入故障 |
| R-QA-03 | 本机**无 mysql CLI** | ~~中~~ → 已缓解 | DB 层断言（行数、`del_flag`、`ancestors`）无法在 PowerShell 里直接执行 | Lead 已批准用 **JDBC 单文件方式**跑 SQL：`java -cp G:\mavenRepository\repository_new\com\mysql\mysql-connector-j\8.4.0\mysql-connector-j-8.4.0.jar SqlAsserts.java`（JDK 17 支持单文件执行），执行 `automation/sql-asserts.sql` 的只读断言并留档；脚本内仍保留接口侧间接断言 |
| R-QA-04 | Redis 需密码且只能用 db5 | 中 | 会话/缓存断言依赖直连 Redis | 凭据通过 `MT_REDIS_PASSWORD` 传入；断言用 `redis-cli -n 5`（若可用）或降级为接口侧断言（`/auth/me` 的 `expireSeconds`） |
| R-QA-05 | 需求/契约曾存在**互相冲突**（原 §9 D-QA-01~05） | ~~高~~ → 已消除 | 冲突项用例无法判定"通过/失败" | **5 项已于 2026-12-09 全部裁定**（§9），用例 `BLOCKED` 数 = 0；后续若再发现矛盾，仍按"登记不自行修改 → 报 Lead 裁决"处理 |
| R-QA-06 | 时延类用例（TTL 1800s、锁定 10 分钟、121 秒过期）执行成本高 | 中 | 全量跑一轮时间长 | 用租户参数（F-06）把 `session.timeout.seconds` 调到 300 做等价验证，锁定/过期类用例在 E1 用短参数跑，E2 只跑 1 次原始值 |
| R-QA-07 | 异步审计日志与业务不同步 | 低 | AC-33-1 断言"新增 1 条日志"可能瞬时查不到 | 用例内加"轮询 3 次 × 1s"的等待策略；不通过则判失败并提缺陷 |
| R-QA-08 | 越权用例依赖造数，缺数据会"假通过" | 高 | 矩阵误判为全绿 | 每条越权用例前置断言"目标数据存在"（先以平台管理员查到），查不到直接判 `BLOCKED` 而非 `PASS` |
| R-QA-09 | **静默缺陷类风险**（P-18 `@DS` 未生效、P-20 误判 `A0301`、P-21 伪造 `tenantId` 被丢弃、P-22 误判 `A0302`）：全部表现为"看起来通过了" | 高 | 越权/多库形同虚设却拿不到缺陷 | ① 断言**具体业务码**（四码互不替代），只断言 403 视为无效断言；② `@DS` 必须有**库名/SQL 断言**，不接受"注解存在"；③ 伪造字段必须测**三种形态**（DTO 有字段/无字段/Map 嵌套）；④ 范围外必须构造"同租户不同部门/不同创建人" |
| R-QA-10 | **误报风险**：D-B2-01 规定"平台管理员在平台上下文查他租户单条详情 → `A0302`"是预期行为 | 中 | 可能被误当缺陷，浪费 dev 时间并污染缺陷统计 | 报缺陷前先核对 `02-design/gate-review.md` 与 Lead 裁决清单；`security-matrix.md` HS-10 与 TC-B2-01 已标注"预期行为（非缺陷）" |

---

## 8. 进度安排（按里程碑）

| 里程碑 | 内容 | 前置 | 预计工作量 | 产出 |
|---|---|---|---|---|
| M0 **测试设计（本次）** | 计划 + 196 条用例 + 越权矩阵 + 3 个脚本 | G1/G2 冻结 | 1 人日 | 本文件 + `test-cases.md` + `security-matrix.md` + `automation/` |
| M1 单测复核 | 复核 102 用例覆盖点，输出补测清单，跟踪 dev 补 27 例 | M0 | 0.5 人日 | §3 复核表 + 缺口跟踪 |
| M2 冒烟与主链路 | E1/E2 环境自检 → `run-smoke.ps1` → `run-crud.ps1`（含 66 端点正向） | B2 交付 + A-1~A-7 | 1.5 人日 | 冒烟记录（含请求/响应） |
| M3 越权与安全 | `run-security.ps1` + 180 格矩阵逐格执行 + 10 高危场景 | M2 | 1.5 人日 | 矩阵执行记录 + 缺陷单 |
| M4 专项 | 多数据源三形态、故障注入、数据一致性、审计、前端手工 | M3 | 1 人日 | 专项记录 |
| M5 回归与准出 | 全量回归 2 轮、缺陷复验、准出评审材料 | M4 | 1 人日 | 执行结果汇总 + 准出建议 |

> 缺陷严重级别：**P0** 数据泄漏/越权可绕过/核心链路不通（阻断发布）；**P1** 契约不符、错误码或文案不一致、权限回收不及时（发布前必须清零）；**P2** 体验/文案/非关键校验（可豁免）；**P3** 建议类。

---

## 9. 需求/契约矛盾的裁决结果（D-QA-01~05，**已全部裁定，BLOCKED 清零**）

> 2026-12-09 Lead 对 qa 提出的 5 项矛盾全部裁定，qa 已按裁决口径改写用例与矩阵，**无待裁决项**。

| 编号 | 冲突点 | Lead 裁决 | qa 落地动作 | 状态 |
|---|---|---|---|---|
| **D-QA-01** | 新租户副本的**授权行数**（契约 46 vs D-21 后 50） | **批准 50（40+4+6）**；**2026-12-16 后随菜单扩至 63，现行 65（55+4+6）**，见 `seed-data.sql` v1.2 | TC-031 / `run-crud.ps1` CR-02 按 **63/3/65** 断言 | ✅ 已关闭（口径以 v1.2 为准） |
| **D-QA-02** | 用户停用后旧会话返回码（`A0236` vs `A0230`） | **不采纳 qa 建议**：PRD 要求 `A0236`。后端实现**「会话墓碑」**：删会话时写 `mt:sess:tomb:{sessionId}`（TTL 1800s），鉴权时键缺失→查墓碑→命中 `A0236`、未命中 `A0230` | TC-071/072 解除 BLOCKED，按「`A0236` + 会话键已不存在 + 墓碑键存在」三条断言；新增 **TC-SESS-01**（重新启用后旧 sessionId 仍 `A0236`）、**TC-SESS-02**（墓碑过期→`A0230`）、**TC-SESS-03**（停用/下线/登出三码区分）；矩阵 HS-05/HS-09 补三码判定表 | ✅ 已关闭 |
| **D-QA-03** | Redis 会话键名三处不一致 | **以实现为准**：统一 `mt:sess:*`；文档由 Lead 勘误 | TC-001 及全部会话类断言按 `mt:sess:*`；新增墓碑键 `mt:sess:tomb:*`、下线墓碑 `mt:sess:killed:*`、定位键 `mt:sess:loc:*` 断言（`test-cases.md` §0 第 7 条统一约定） | ✅ 已关闭 |
| **D-QA-04** | `/auth/perms` 是否含 C 节点 perms（8 vs 7） | **以 AC-23-2 为准**：返回 **C+F** 全部权限码（该场景 8 个） | TC-120 解除 BLOCKED，按 8 码断言 | ✅ 已关闭 |
| **D-QA-05** | `@DataScope` 字段口径（`create_by` vs `dept_id`） | **按现状定稿**：scope 3/4 用 `dept_id`，scope 5 用 `create_by` | TC-132/TC-136 显式写出字段口径；矩阵 §1.4 与 §3.10 同步 | ✅ 已关闭 |
| — | D-B2-01（此前已裁决） | 平台管理员在 `currentTenantId=0` 查其它租户**单条详情**返回 `A0302` 为**预期行为**，须先 `POST /auth/tenant/switch` | TC-B2-01、矩阵 HS-10、R2 备注"预期行为（非缺陷）" | ✅ 已关闭 |

> **对执行的影响**：用例 `BLOCKED` 数 = **0**；5 项裁决不改变用例总数与矩阵格数，只把 5 条原"待裁决"用例改为确定期望值，并新增 3 条会话墓碑用例（`TC-SESS-01~03`），用例总数 242 → **245**。

---

## 10. 测试资产清单

| 资产 | 路径 | 说明 |
|---|---|---|
| 测试计划 | `docs/04-qa/test-plan.md` | 本文件 |
| 测试用例 | `docs/04-qa/test-cases.md` | 196 条 AC → 可执行用例 + P-01~P-17 回归 + 覆盖率统计表 |
| 越权矩阵 | `docs/04-qa/security-matrix.md` | 9 资源 × 5 操作 × 4 攻击类型 = 180 格 + 10 高危场景 + 判定标准 |
| 自动化脚本 | `docs/04-qa/automation/` | `common.ps1`、`run-smoke.ps1`、`run-security.ps1`、`run-crud.ps1`、`sql-asserts.sql`、`redis-asserts.txt`、`README.md` |
| 执行记录模板 | `docs/04-qa/execution-report.md` | 按 E1/E2/E3 分节的结果骨架 + 缺陷单模板（执行阶段填写） |
