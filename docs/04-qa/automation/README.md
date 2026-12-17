# G4 接口自动化脚本（纯离线）

> 项目：mtrbac 多租户 RBAC 通用框架 ｜ 阶段：G4 测试 ｜ 主责：qa
> 对应资产：[`../test-plan.md`](../test-plan.md)、[`../test-cases.md`](../test-cases.md)、[`../security-matrix.md`](../security-matrix.md)

## 1. 脚本清单

| 文件 | 作用 | 覆盖 |
|---|---|---|
| `common.ps1` | 公共库：HTTP 调用、断言、用例框架、汇总报告（被其余脚本 dot-source） | — |
| `run-smoke.ps1` | 冒烟：健康检查 → 验证码契约 → 登录 → `/auth/me` → `/auth/routers` → `/auth/perms` → 分页/排序契约 → 未登录 401 → 登出失效；可选性能冒烟 | SM-00~SM-17、SM-P1 |
| `run-security.ps1` | 越权矩阵核心场景：跨租户 `A0302`、数据范围外 `A0304`、无权限码 `A0301`、未登录 `A0230` + 高危场景 HS-01/HS-02/HS-03/HS-04/HS-05/HS-08/HS-10 + **P-20/P-21/P-22 静默缺陷回归** + D-B2-01 切换链路 | SEC-00~SEC-80 |
| `run-crud.ps1` | 主链路 CRUD：建租户 → 建部门（祖先链）→ 建角色 → 授权 → 数据范围 → 建用户 → 用户登录 → 菜单可见 → 范围生效 → 改/重置/停用/删除 → 删租户（自清理） | CR-01~CR-24 |
| `sql-asserts.sql` | 数据层断言（**只读 SELECT**）：初始化行数、唯一索引最左前缀、跨租户未变、数据范围、逻辑删除一致性、审计、多数据源、字典 | A~H 八段 |
| `redis-asserts.txt` | Redis 层断言清单（db5）：会话键/定位键/`killed` 墓碑/`tomb` 墓碑/权限版本号/租户状态/验证码/失败计数 + 精确键清理 | B~G 段 |

## 2. 前置条件

1. **PowerShell 5.1 及以上**（Windows 自带 5.1 即可；7+ 自动使用 `-SkipHttpErrorCheck`，5.1 走 `try/catch` 取错误响应体，行为一致）。
2. 后端已启动在 **8090**（业务路径前缀 `/api`）：
   ```powershell
   # 在仓库 mt-server/ 目录；推荐关闭验证码（见 dev-log §5）
   cd D:\workspaces\my-project\mt-plus\mt-server
   $env:MT_PROFILE = "mysql"
   java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -jar mt-admin\target\mt-admin-1.0.0.jar `
        --mt.auth.captcha-enabled=false
   ```
3. 若后端开启了验证码：必须同时传 `-CaptchaKey <uuid> -CaptchaCode <4位>`（从 `/api/auth/captcha` 图片人工识别）；否则脚本以退出码 `2` 终止并提示。
4. **凭据一律通过参数传入**，脚本内不含任何密码：
   ```powershell
   $env:MT_QA_PWD = Read-Host -AsSecureString   # 或由 CI 注入，勿写进文件
   ```
5. 造数基线（`test-plan.md` §5）：平台租户 `platform` + 租户 A（`tenantA`）+ 租户 B（`tenantB`），以及 `a_admin`／`a_scope5`（数据范围 5，替代历史文档中的 `a_dev`）／`a_min`／`b_admin` 等账号（口令见 `seed-test-data.sql`：**Test@1234**）。`run-security.ps1` 会自行发现目标 ID，**缺数据时相关用例记 SKIP 而不是 PASS**。
6. **本机无 `mysql` CLI 时**：可执行 `python docs/04-qa/automation/_load_seed_test_data.py`（需 PyMySQL）导入 `seed-test-data.sql` + `seed-test-data-demo.sql`（环境变量 `MT_MYSQL_PASSWORD` 与后端一致）。

## 3. 用法

> **本机必读**：本机只有 Windows PowerShell 5.1（无 PS 7），而脚本是 UTF-8 **无 BOM**（项目规则 P-17），5.1 会按 GBK 读导致解析失败。
> 因此请用 ASCII-only 启动器 `run-utf8.ps1` 调用（它以 UTF-8 解码脚本后内存执行；脚本文件本身仍保持无 BOM）：
> ```powershell
> powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
>     -Script run-smoke.ps1 -Params "PlatformUser=admin;PlatformPassword=***"
> ```
> 参数用 `名=值;名=值` 传递，开关写裸名（如 `-Params "Perf"`）；值中不要含 `;` 或 `=`。
> 若在装有 PowerShell 7 的机器上执行，可直接 `pwsh -File .\run-smoke.ps1 -PlatformUser ... -PlatformPassword ...`。

```powershell
cd docs\04-qa\automation

# 1) 冒烟（必跑，作为后续所有用例的准入）
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
    -Script run-smoke.ps1 -Params "PlatformUser=admin;PlatformPassword=***"

# 2) 主链路 CRUD（含自清理）
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
    -Script run-crud.ps1 -Params "PlatformUser=admin;PlatformPassword=***;InitPassword=Test1234;NewPassword=Test5678"

# 2b) UI 验收（seed v1.2 / 63 节点，Chrome CDP）
python .\docs\04-qa\automation\_load_seed_test_data.py
cd docs\04-qa\automation
node ui-accept.mjs all              # 19 场景（G4 全量 + 维护轮菜单 63）
node ui-accept.mjs AC-F55-1         # 或单条 / ui-accept-f55-63.mjs（等同 F55）
node ui-accept-f55-63.mjs           # 快捷：仅 AC-F55-1
# 报告：automation/reports/ui-accept-*.json（需 vite :5173 + 后端 --mt.auth.captcha-enabled=false）

# 3) 越权矩阵核心场景
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
    -Script run-security.ps1 `
    -Params "PlatformUser=admin;PlatformPassword=***;TenantAUser=a_admin;TenantAPassword=***;TenantBUser=b_admin;TenantBPassword=***;DevUser=a_scope5;DevPassword=***;MinUser=a_min;MinPassword=***;IncludeTenantSuspend;IncludeUserDisable"

# 4) 性能冒烟（追加）
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
    -Script run-smoke.ps1 -Params "PlatformUser=admin;PlatformPassword=***;Perf"

# 5) 数据层断言（只读）
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 mtrbac < sql-asserts.sql
```

> 报告输出：`automation/reports/`（`run-*-<时间戳>.csv` / `.json`，UTF-8 无 BOM）。
> - **用 Excel 打开 CSV 若中文乱码**：用「数据 → 自文本/CSV」并选 **UTF-8**（勿双击用默认 ANSI 打开）。
> - **PS 5.1 响应体乱码**：`common.ps1` 已对 `Invoke-Api` 做 UTF-8 修复（P-02 同类）；旧报告若 `Actual` 含 `ç§Ÿ` 等，请重跑脚本生成新报告。

### 3.1 通用参数

| 参数 | 默认值 | 说明 |
|---|---|---|
| `-BaseUrl` | `http://127.0.0.1:8090/api` | 后端地址（含 `/api`）；健康检查会自动去掉 `/api` |
| `-ReportDir` | `./reports` | CSV + JSON 报告输出目录 |
| `-CaptchaKey` / `-CaptchaCode` | 空 | 后端开启验证码时必传 |
| `-IncludeTenantSuspend` | 关 | `run-security.ps1` 追加"租户停用后旧会话 `A0303`"（会临时停用租户 B，`finally` 自动恢复） |
| `-IncludeUserDisable` | 关 | `run-security.ps1` 追加 SEC-90"停用用户后旧会话 `A0236` + 重新启用仍 `A0236`"（D-QA-02 会话墓碑；会临时停用并恢复 `DevUser`） |
| `-NewPassword` | 空 | `run-crud.ps1` 提供则执行"重置密码"用例 |
| `-KeepData` | 关 | `run-crud.ps1` 保留造出的租户供人工检查 |

## 4. 设计约定

1. **失败不中断**：每个用例包在 `Test-Case` 内独立 `try/catch`，异常记为 `FAIL` 并继续下一条。
2. **结果三态**：`PASS` / `FAIL` / `SKIP`；`SKIP` 仅用于**前置数据缺失**（不计入失败，但必须在报告里补齐数据后重跑），**绝不用 SKIP 掩盖失败**。
3. **末尾汇总表**：打印每条用例的 `Id / Result / Title / Expected / Actual`，并输出"通过 = x ／ 失败 = y ／ 跳过 = z ／ 通过率 = p%"，失败项附明细。
4. **退出码**：`0` = 全部通过（允许有 SKIP）；`1` = 存在 FAIL；`2` = 环境/前置不满足（无法登录、验证码未提供、健康检查失败）。
5. **可重复执行**：造数一律带随机后缀（租户编码 `qa` + 6 位十六进制、用户名 `qa_u` + 6 位、角色标识 `qa_ops` + 6 位），`run-crud.ps1` 末尾自清理（失败也会兜底清理）；**CR-02** 断言开通副本 `menuCopyCount=63`、`roleCopyCount=3`、`roleMenuCopyCount=65`（`seed-data.sql` v1.2，旧文档 48/50 已废止）。
6. **只读外部依赖**：脚本不连数据库、不装模块、不访问外网；唯一外部依赖是后端 HTTP 接口。
7. **不打印敏感信息**：报告与日志只记录 `sessionId` 长度、状态码、业务码，不打印密码与完整会话 ID。

## 5. 与测试资产的对应关系

| 脚本用例 | 覆盖的 AC / 矩阵格 |
|---|---|
| SM-01~SM-07 | AC-06-1、AC-05-1、AC-07-1、AC-23-1、AC-23-4、AC-F57-1 |
| SM-08~SM-11 | AC-01-1、AC-01-4、AC-F57-2、G-02（排序白名单） |
| SM-12~SM-16 | AC-07-3、AC-27-5、AC-10-1、AC-10-2 |
| SM-17 / SM-P1 | N-09 / N-01 |
| SEC-10 | 矩阵"未登录"列 12 格 |
| SEC-11~SEC-13 | HS-01、HS-08（伪造租户头/签名） |
| SEC-14~SEC-16 | **P-21 三形态**（DTO 有字段正向对照 / 无字段 6 端点 / 嵌套+Map）→ `A0220` |
| SEC-20~SEC-23 | AC-27-1、AC-27-2、AC-08-3（跨租户 `A0302`，用户资源） |
| SEC-24~SEC-25 | **跨租户 5 资源**：角色/菜单/部门/商品详情 → `A0302`（P-20 回归）；字典列表静默过滤 |
| SEC-30~SEC-31 | AC-24-3（无权限码 `A0301`，列表 9 格 + 写操作 5 格） |
| SEC-40~SEC-44 | AC-13-3、AC-25-1~25-4（数据范围 `A0304` + 静默过滤 + P-22 回归 + `A0203` 顺序） |
| SEC-50 | permission-model §2（L1 在租户上下文按 L2 规则） |
| SEC-60 | AC-08-2、HS-05（`A0232`） |
| SEC-70 | AC-28-2、AC-28-3（`A0303`） |
| SEC-80 | **D-B2-01**：平台上下文详情 `A0302` → 切换租户 → `200`（预期行为，非缺陷） |
| SEC-90 | **D-QA-02**：停用用户后旧会话 `A0236`（会话键已删 + `tomb` 墓碑命中）；重新启用后仍 `A0236`（需重新登录） |
| CR-02~CR-04 | AC-02-1、AC-01-1、AC-F07-1 |
| CR-05~CR-06 | AC-11-1（祖先链） |
| CR-07~CR-10 | AC-18-1、AC-20-1、AC-21-1 |
| CR-11~CR-12 | AC-14-1、F-21 |
| CR-13~CR-16 | AC-05-1、AC-20-3、AC-23-1、AC-13-2 |
| CR-17~CR-19 | AC-F23-1、F-31、AC-11-4 |
| CR-20~CR-24 | AC-16-1/2、AC-15-3、AC-F27-1、AC-12-1、AC-03-1、AC-04-1、AC-28-3 |

## 6. 已知限制（与 test-plan.md §7 风险一致）

| 限制 | 影响 | 处置 |
|---|---|---|
| 无 mysql CLI | 脚本内不能做真实 DB 断言 | 用接口侧间接断言（平台管理员复查）+ `sql-asserts.sql` 人工执行留档 |
| 无前端测试框架 | 前端 DOM/交互用例无法自动化（TC-124~TC-127、TC-177~TC-184） | 手工执行 + 控制台断言片段 + 截图 |
| 单实例环境 | 读写分离/模块多库只能用"同实例不同库"模拟 | 在报告中标注"非物理主从" |
| 矩阵 115 个拦截格 | 脚本覆盖核心 **45** 格 + 全部 10 个高危场景 | 其余按 `security-matrix.md` 逐格手工执行并回填执行记录表 |

---

## 7. 执行硬约束（**违反会得到假结果或半途失败**）

| # | 约束 | 原因 | 违反后果 |
|---|---|---|---|
| H-1 | **必须用 `run-utf8.ps1` 启动脚本** | 本机只有 Windows PowerShell 5.1，会按 ANSI/GBK 读取 UTF-8 无 BOM 脚本 | 满屏 `Unexpected token` / 中文乱码，脚本根本不执行 |
| H-2 | **测试执行期间禁止运行 `mvn`（clean/package/verify）** | `mvn clean` 会删除 `target/` 下的 jar，正在运行的后端进程随之死亡；实测已发生一次（E2 期间，报 `Unable to access jarfile`，且此前进程静默消失） | 用例批量"Unable to connect"，结果不可用；需整轮重跑 |
| H-3 | **启动后端与跑用例放在同一次命令调用内**，跑完立即停进程并确认 8090 释放 | 跨调用期间 jar 可能被替换（H-2）、端口可能被占用 | 出现"启动成功但下一调用连不上"的假故障 |
| H-4 | **不要用"maven 进程数 = 0"判断构建是否结束** | IntelliJ 常驻 Maven daemon 会让 maven 类进程长期存在（实测 2 个常驻） | 误判"构建未结束"，空等 10 分钟 |
| H-5 | **凭据只走参数/环境变量**（`-Params "k=v;k=v"` 或 `MT_*`） | 安全红线 | 凭据进入文档/日志 |
| H-6 | 只用 **Redis db5**、只碰 **`mtrbac` / `mtrbac_demo`** 两个库；`SqlTool.java` 已内置库名白名单 | 环境基线 §6.1 红线 | 误删他人数据 |
| H-7 | 用例失败**不得改写为通过**；前置缺失记 `SKIP` 并写原因 | 准出证据必须可追溯 | 假绿 |
| H-8 | 报告目录固定 `automation/reports/`（UTF-8 无 BOM） | 与 `execution-report.md` §11 证据索引一致 | 证据散落无法审计 |

---

## 8. 测试资产修正记录（执行期踩坑 → 已修，避免下次复跑再踩）

> 来源：G4 执行 E1/E2 两轮。**全部为测试资产（脚本/用例）问题，非产品缺陷**；产品缺陷另见 `execution-report.md` §8。

| # | 现象 | 根因 | 修正 |
|---|---|---|---|
| T-01 | `powershell -File run-smoke.ps1` 报大量 `Unexpected token` | PS 5.1 按 GBK 读 UTF-8 无 BOM 脚本 | 新增 ASCII-only 启动器 `run-utf8.ps1`（UTF-8 解码 + pin `$PSScriptRoot` + 内存执行）；`common.ps1` 的 dot-source 也显式 UTF-8 解码 |
| T-02 | 启动器传参变成位置参数（`BaseUrl = -PlatformUser`） | 数组 splat 不解析 `-Name` 字符串 | 改为 `-Params "k=v;k=v"` → hashtable splat |
| T-03 | `run-crud`/`run-security` 报 `The property 'platform' cannot be found` | 用例脚本块内用 `$script:sess`，而 `$sess` 是局部变量（内存执行时 `$script:` 作用域不同） | 顶部把 hashtable 绑定到脚本作用域（`$script:sess = $sess`），对象引用不变 |
| T-04 | `/actuator/health` DOWN 导致 SM-00 失败 | h2 profile 未关闭 Redis health indicator（OBS-001） | E1 启动加 `--management.health.redis.enabled=false`；OBS-001 已由 dev 在 profile 固化 |
| T-05 | SM-08 在 E1 失败（`total=1`） | H2 seed 只有平台租户，AC-01-1 要求 ≥2 | 改为**前置不足即 SKIP**（打印原因），不再记 FAIL |
| T-06 | SEC-07 在 E1 失败（503） | h2 未配 demo 库（预期） | 改为 SKIP；SEC-15/16 在缺"另一个租户 ID"时同样 SKIP |
| T-07 | CR-15 动态路由命中=False | **路由节点（A5）不含 `perms` 字段**，脚本按 perms 匹配 | 改按 `menuId` 匹配（CR-08 已定位副本菜单 ID） |
| T-08 | SEC-16 嵌套 `tenantId` 返回 200 被判失败 | P-21 的目标是"不能改租户归属"，不是"任何报文形状都必须被拒" | 顶层必须 `400 A0220`；嵌套允许 `400/200`，但**必须验证不在他租户落库** |
| T-09 | `tenantBId` 被 SEC-05 冲成 null → SEC-15/16/70/80 全 SKIP | 平台上下文用户列表只回 `tenantCode`，不回 `tenantId` | SEC-05 仅在真拿到时覆盖；`tenantBId` 以 b_admin 登录响应为准 |
| T-10 | SEC-08 依赖租户切换发现租户 B 资源 ID（BUG-001 期间整段 SKIP） | 切换端点缺失时无法进入租户 B 上下文 | 改用 **b_admin 自身会话**读取本租户角色/菜单/部门/字典/商品 ID |
| T-11 | SEC-90 用平台管理员停他租户用户 → 403，用例失效 | 平台管理员在平台上下文改他租户用户按 D-B2-01 语义被拒 | 改用 **a_admin（本租户管理员）** 执行停用/恢复 |
| T-12 | SEC-42 范围外修改返回 `400 A0200` | `PUT /demo/product` 的 `price`/`stock`/`status` 必填，原脚本只传 `productName` | 先用 a_admin 取原值补全必填字段，确保测到"先查后写"而非参数校验 |
| T-13 | `java -Dfile.encoding=UTF-8` 被拆成 `.encoding=UTF-8` | PowerShell 对 `-Dxxx=yyy` 的解析 | 用引号包裹：`'-Dfile.encoding=UTF-8'` |
| T-14 | 执行期后端进程静默死亡 / `Unable to access jarfile` | dev 在 E2 期间跑 `mvn clean package` 删掉了 target 下的 jar（见 H-2） | 启动改为"重试 + 健康检查"（最多 6 次），且**启动与用例放同一次调用**；并把"执行期禁止 mvn"写成硬约束 |

---

## 9. 复跑检查单（每次执行前逐项打勾）

- [ ] 无 `mvn` 构建在跑（H-2）；`target/*.jar` 时间戳与 dev 通知的版本一致
- [ ] 8090 空闲；无残留 `mt-admin` java 进程
- [ ] Redis db5 干净（`KEYS mtrbac:*` 为空或已清理）
- [ ] 种子已执行（`mtrbac` + `mtrbac_demo`），A-4 账号矩阵可登录
- [ ] 用 `run-utf8.ps1` 启动脚本（H-1）
- [ ] 跑完停进程 + 确认 8090 释放；报告落 `automation/reports/`
- [ ] 结果回填 `docs/04-qa/execution-report.md` 对应环境节
