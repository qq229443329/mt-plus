# G3 开发门禁评审记录

| 项 | 内容 |
|---|---|
| 阶段 | G3 开发 |
| 评审人 | lead（独立复跑验证，非采信汇报） |
| 日期 | 2026-12-09 |
| 结论 | **通过**：可运行增量已交付，进入 G4 测试 |

## 1. 交付物

| 交付物 | 规模 | 主责 |
|---|---|---|
| `mt-plus/` Maven 多模块（parent + framework / system / demo / admin） | 191 个受版本管理文件，源文件约 130 | dev |
| `mt-plus/mt-ui/` Vue3 管理端 | 68 个源文件，16 个页面 | dev-ui |
| `docs/03-dev/dev-log.md` | 施工记录 + 27 个踩坑（P-01~P-27）+ 7 条部署硬约束（DEP-1~7） | dev |
| `docs/03-dev/frontend-log.md` | 前端施工记录 + 12 条踩坑 + 联调修正 | dev-ui |
| `docs/02-design/seed-test-data.sql` | 测试数据种子（含 5 类数据范围账号，禁止用于生产） | dev |

## 2. 门禁检查项（lead 独立复跑的证据）

| # | 检查项 | 我的验证方式 | 结果 |
|---|---|---|---|
| 1 | 后端可构建 | 我执行 `mvn -o -B clean verify` | **BUILD SUCCESS**，`mt-admin` 67 用例 + `mt-framework` 65 用例 = **132 用例 0 失败**，可执行 jar 产出 |
| 2 | 前端可构建 | 我执行 `node node_modules/vite/bin/vite.js build` | **EXIT=0**，dist 47 文件 / 1813.8 KB，1752 模块 |
| 3 | 离线约束 | 全程 `-o`，无联网补包 | 通过 |
| 4 | 源文件无 BOM | 逐文件严格 UTF-8 解码 | 通过（backend + frontend 全量） |
| 5 | 真实 MySQL 落库 | 我用 JDBC 独立查询 `mtrbac` 库 | 13 张表；`sys_menu(tenant0)=48`；`distinct perms=45`；`sys_role=4`；`sys_role_menu=98`；**无任何业务表缺 `tenant_id`** |
| 6 | 多数据源真实生效 | 我查 `mtrbac_demo.demo_product`=**2 行**、`mtrbac.demo_product`=**0 行** | `@DS` 路由真实切库，不是"以为切了" |
| 7 | demo 零改动 framework | `git diff --stat ba5440c 37885a1 -- mt-framework` vs `-- mt-demo` | demo 模块新增 6 文件 488 行；framework 改动 12 文件 513 行，**逐条核对均为通用能力新增（审计/OpenAPI/SystemDs）与框架自身缺陷修复（P-27），非为 demo 定制** |
| 8 | 版本管理卫生 | `git status --porcelain` = 0；`docs/`、`mt-plus/mt-ui/`、`.tmp` 跟踪数 = 0 | 通过 |
| 9 | 越权拦截 | 后端 `CrossTenantAccessIT` 9 用例 + `TenantIsolationIT` 5 用例 | 覆盖跨租户读写、范围外详情/编辑/删除、伪造 `tenant_id`、越权按钮接口，均断言 HTTP 状态 + 业务码 + 数据行数 |

## 3. 关键质量证据

### 3.1 权限时效（准出硬指标 X-9，要求 ≤5 秒）

| 场景 | 实测 |
|---|---|
| 改角色授权 → 权限生效 | **28 ms** |
| 清空授权 → 路由返回空数组 | **18 ms** |
| 删除角色 → 接口立即 403 | **29 ms** |
| 停用角色 → 权限失效 | **26 ms** |
| 停用用户 → 旧会话 `A0236` | **17 ms** |
| 改数据范围 → 列表立即变化 | 20 ms / 50 ms |

机制：事务提交后 `INCR` 版本号，缓存键含版本号，读路径先取版本号——无需重新登录、不等 TTL、无 `SCAN`、无 pub/sub。

### 3.2 数据权限最终 SQL（`SqlCaptureInterceptor` 捕获）

```
scope=3：... WHERE del_flag='0' AND tenant_id=1 AND sys_user.dept_id IN (1004) ...
scope=3∪5：... AND tenant_id=1 AND (sys_user.dept_id IN (1004) OR sys_user.create_by=301) ...
无角色：... AND tenant_id=1 AND 1=2
scope=1：... AND tenant_id=1 ...          ← 不注入 dept/create_by
```

断言：`tenant_id` 条件恒在 `dept_id` 之前、以 `AND` 连接、不含 `OR tenant_id`。

### 3.3 真实环境冒烟（MySQL 8.0.31 + Redis 5.0.14.1 db5）

- 建库 → DDL → seed 全成功；初始化断言全 PASS
- 会话键：`mt:sess:0:{sid}` / `mt:sess:loc:{sid}` / `mt:sess:user:0:1`(zset)
- **重启 JVM 后旧 sessionId 仍返回 200** —— 证明会话真在 Redis，不是内存假象
- 冒烟后：应用已停、8090 释放、**未触碰任何既有业务库**、db0 既有 key 未被改动

## 4. 本阶段最有价值的产出：P-27

> `@DS("demo")` 作用域内，框架自己的数据权限拦截器去 demo 库查 `sys_user_role` → `Table 'mtrbac_demo.sys_user_role' doesn't exist` → 500。

- **为什么 H2 单测永远发现不了**：H2 里 `demo_product` 与 `sys_*` 同库，不存在跨库问题。
- **修复**：新增 `SystemDs.call()`，框架内部 `sys_*` 读取一律显式 `push("master")`。
- **价值**：这是"多数据源组合"这一 D-01 决策最危险的暗坑——静默在错误库执行 SQL。它直接证明了「真实 MySQL 冒烟不可省」，也是 G4 必须有 E2（真实库）环境的理由。

同类静默缺陷还有 P-20（跨租户误判 `A0301`）、P-21（record DTO 导致伪造 `tenantId` 直接 200）、P-22（范围外误判 `A0302`）、P-24（停用用户返回 `A0230` 而非 `A0236`）。五条都属于"看着有防护其实没有"。

## 5. 决策记录（G3 阶段共 12 项）

| 编号 | 事项 | 裁决 |
|---|---|---|
| D-24 | `DataPermissionHandler` 签名与 MP 3.5.12 不符 | 批准改用 `MultiDataPermissionHandler`（三参），tech-spec §6.4 已标注实测修正 |
| D-25 | 模块库未配置时 `@DS` 抛异常 | 批准 `SafeRoutingDataSource` → `503 A0110`，且不影响其它数据源 |
| D-26 | `dynamic-datasource` 默认 `strict=false` 静默回落主库 | **强制 `strict: true`**，三份 profile 显式书写，列入部署必检 |
| D-27 | `@DS` 标注位置 | 统一标 **Service 实现方法/专用 DAO**，Mapper 接口一律不标（AOP 不织入 MyBatis 代理） |
| D-28 | 平台管理员跨租户单条详情 | **返回 `A0302`，需先切换租户**；已写入契约 T3/U2/R3/M2 |
| D-29 | 会话墓碑 | 停用用户删会话 + 写 `mt:sess:tomb:{sid}`（带 `reason`，TTL 1800s），使 `A0232`/`A0236`/`A0230` 三码可区分 |
| D-30 | `/auth/perms` 范围 | 返回 **C + F** 全部权限码 |
| D-31 | Redis 键前缀 | 统一 `mt:sess:*`，tech-spec 键规范表为唯一权威 |
| D-32 | `demo_product` 数据权限字段 | scope3/4 用 `dept_id`、scope5 用 `create_by`，`@DataScope` 显式声明 |
| D-33 | `repackage` 重复绑定 | 已修复，构建日志只出现 1 次 |
| D-34 | `application-rw.yml` 从库指向同实例 | **接受**，真实主从链路列为 G5 环境前置条件；路由决策由 8 条单测覆盖 |
| D-35 | `seed-test-data.sql` 是否拆分 | **批准拆分**为 `seed-test-data.sql`（主库）+ `seed-test-data-demo.sql`（demo 库），避免 QA 误执行 |

## 6. 遗留风险

| 风险 | 说明 | 处置 |
|---|---|---|
| R-13 | 读写分离无第二 MySQL 实例，真实主从链路未验证 | G5 环境前置；路由决策逻辑已由单测覆盖，G4 在报告中标注"非物理主从" |
| R-14 | 前端未做真实联调（后端刚就绪） | G4 阶段用 `mysql` profile 起后端 + `vite dev` 代理做联调 |
| R-15 | `seed-test-data.sql` 尚未执行 | G4 执行前由 QA 执行并核对账号矩阵 |
| R-16 | QA 提出的单测补测 GAP-01~09（30 条）未做 | G4 准出评审时二选一：补测完成 或 Lead 书面豁免 |

## 7. 门禁结论

G3 **通过**。可运行增量成立（后端 132 用例 + 真实 MySQL/Redis 冒烟 + 前端可构建）。进入 G4 测试执行。
