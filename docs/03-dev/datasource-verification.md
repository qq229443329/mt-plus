# 多数据源能力验证方法（连接级取证）

> 文档编号：`mtrbac-ds-verify-v1.0` ｜ 阶段：G3 → G5 ｜ 日期：2026-12-09
> 回答一个问题：**如何证明「读写分离 / 模块独立库 / 租户隔离」三条能力在真实运行中确实生效，而不是"配置看起来对"？**

---

## 0. 为什么需要这份文档

本项目已出现**四次同类缺陷**，共同点是：**静态配置和注解完全正确，组件级单测全绿，但真实装配下不生效**。

| 缺陷 | 表面现象 | 真实原因 | 单测为何没抓到 |
|---|---|---|---|
| **P-27** | `@DS("demo")` 以为切了库 | 作用域内框架读 `sys_*` 落到 demo 库 → 表不存在 | H2 单库里 `demo_product` 与 `sys_*` 同库，永远不冲突 |
| **BUG-005** | `rw`/`full` profile 以为能启动 | `spring.profiles.include` 在 profile-specific 文件里非法 | 单测全部 `@ActiveProfiles("h2")`，从不加载 rw/full |
| **BUG-006** | 读写分离以为读了从库 | `RwRoutingDataSource` **从未装配**进运行时链路；`rw.enabled` 又被 `application-mysql.yml` 后加载覆盖回 `false` | `RwRoutingDataSourceTest` 直接 `new` 组件，测的是**类**不是**装配** |
| **BUG-008** | 从库故障时**写操作也 503** | 写请求的**预读**（权限/数据范围/归属/唯一性校验）在置 WRITE 之前发生 → 走从库；且 `AuthInterceptor.preHandle` 的 `RwContext.clear()` 把入口置的写意图抹掉 | 只验了"读走从库"，没验"写走主库"；**修好一个方向就弄坏另一个** |

**结论（必须记住）**：
> **"配置/注解看起来对" ≠ "生效"。组件级单测通过 ≠ 真实链路生效。**
> 唯一可信的证据是**连接级断言**：让数据库自己告诉你"这条 SQL 在哪个库/哪个连接上执行"。

---

## 1. 核心方法：连接级断言

### 1.1 正面断言（读到了预期的库）

在**被测链路内部**执行一条返回"当前连接身份"的 SQL：

| 数据库 | SQL | 返回 |
|---|---|---|
| MySQL | `SELECT DATABASE()` | 当前连接所在的库名 |
| H2 | `SELECT CURRENT_CATALOG` | 当前连接的 catalog 名 |

**关键点**：这条 SQL 必须**走业务同一条链路**（同一个 DataSource / 同一套拦截器），
不能另开连接去查 —— 另开连接只能证明"那个库存在"，不能证明"业务 SQL 去了那个库"。

### 1.2 反面断言（把目标库指向"必然失败"的地址）

比正面断言更硬、且**不需要准备 marker 库**：

```
把从库（或模块库）指向一个不存在的库/死端口
→ 若请求仍然成功，说明它根本没走那个库（BUG-006 就是这样被 QA 抓到的）
→ 若请求返回 503 A0110，说明确实走了，且按 F-46 规则 3 不降级
```

---

## 2. 三条能力各自的验证步骤

### 2.1 读写分离（F-46）

**能力**：读走从库、写走主库、事务内/写后读强制主库、从库故障不降级。

| # | 步骤 | 期望 | 判据 |
|---|---|---|---|
| 1 | 启动日志确认装配 | 出现 `读写分离已装配：逻辑库 master → RwRoutingDataSource(master + slave)` | **没有这行 = 没装配**（BUG-006 的现场） |
| 2 | 从库指向**真实库**，登录后 `GET /api/auth/routers` | `200` | 基线可用 |
| 3 | 重启，`MT_SLAVE_URL` 指向**不存在的库**（如 `mtrbac_absent_db`），同 session 再读 | **`503 A0110`** | **读真的走了从库**（若 200 = 仍走主库，缺陷复现） |
| 4 | 同一次启动里执行写操作（如 `POST /api/auth/logout`） | `200` | 写仍走主库，未整体降级 |
| 5 | 事务内读 / 写后读 | 落在主库 | 见自动化测试 `RwReadFromSlaveIT` |

**命令（可复跑）**：

```bash
# ③ 反面断言：从库指向不存在的库
MT_PROFILE=rw MT_SLAVE_URL='jdbc:mysql://127.0.0.1:3306/mtrbac_absent_db?...' \
  java -jar mt-admin-1.0.0.jar
# 用上一步登录得到的 SID
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Session $SID" \
  http://127.0.0.1:8090/api/auth/routers      # 期望 503
curl -s -H "Authorization: Session $SID" http://127.0.0.1:8090/api/auth/routers
# 期望 {"code":"A0110", ...}
```

**本机实测输出（2026-12-09）**：
```
① 从库=真实库     : GET /auth/routers → HTTP 200
② 从库=不存在的库 : GET /auth/routers → HTTP 503  {"code":"A0110","msg":"服务暂不可用，请稍后重试"}
                   POST /auth/logout  → HTTP 200   （写仍走主库）
```

### 2.2 模块独立库（F-47 / F-48）

| # | 步骤 | 期望 |
|---|---|---|
| 1 | `mtrbac_demo.demo_product` 放 **1 行标记数据**，`mtrbac.demo_product` 保持 **0 行** | 两库数据可区分 |
| 2 | `GET /api/demo/product/page` | 返回**那 1 行**（= 读的是 demo 库） |
| 3 | `GET /api/demo/product/db-name` | 返回 `mtrbac_demo` |
| 4 | 把 `MT_DEMO_URL` 指向**死端口** | 应用**仍能启动**；`/api/demo/product/page` → `503 A0110`；其它接口 200 |

**本机实测输出（B4 冒烟）**：
```
mtrbac_demo.demo_product 行数 = 2     ← API 读到的就是这 2 行
mtrbac(master).demo_product 行数 = 0
GET /api/demo/product/db-name → {"database":"mtrbac_demo"}
```

### 2.3 租户隔离（F-01 / R-03）

| # | 步骤 | 期望 |
|---|---|---|
| 1 | A 租户账号请求 B 租户单条资源（用户/角色/菜单/部门/商品详情） | `403 A0302`，**响应体不含对方任何业务字段** |
| 2 | A 租户账号访问同租户但超数据范围的记录 | `403 A0304` |
| 3 | 请求体伪造 `tenantId` | `400 A0220`（防篡改） |
| 4 | 抓 SQL（`DataPermissionOrderTest` 的 `SqlCapture`） | SQL 含 `tenant_id = ?`，且顺序为 租户条件 → 数据范围 → 分页 |

---

## 3. CI 里的固化（不靠人工记忆）

| 能力 | 自动化测试 | 覆盖方式 |
|---|---|---|
| 读写分离 | `RwReadFromSlaveIT`（3 用例） | 两个独立 H2 库，`SELECT CURRENT_CATALOG` **连接级断言**：纯读=slave、事务内=master、写后读=master |
| 读写分离降级 | `RwSlaveUnavailableIT`（3 用例） | 从库指向死端口 → 读 `503 A0110`、主库仍 200、应用照常启动 |
| 模块库 | `DemoUnavailableIT` / `ModuleDatasourceUnavailableIT` | 未配置 / 配置了但不可达 → `503 A0110`，主库不受影响 |
| 模块库真实路由 | `ModuleDatasourceUnavailableIT` + B4 冒烟 | 行数对比（demo 库有、master 无） |
| 全形态可启动 | `AllProfilesStartupIT`（4 用例） | 真实启动 h2/mysql/rw/full，断言 health UP + 业务调用 200 + 横幅 profile |
| 租户隔离 | `CrossTenantAccessIT` / `DetailCrossTenantIT` / `TenantIsolationIT` | 越权矩阵 + SQL 捕获 |
| 装配正确性 | 启动日志断言 | `读写分离已装配` 这行必须出现，否则等于没开 |

> **单测覆盖的是"类"，上面这些覆盖的是"装配"。两者缺一不可。**

---

## 4. 生产启用前的必跑清单（同时写入 `deployment-notes.md`）

启用**主从**或**模块独立库**之前，逐条执行并留存输出：

- [ ] 启动日志含 `读写分离已装配：逻辑库 master → RwRoutingDataSource(...)`（启用主从时必检）
- [ ] 从库指向**不存在的库** → 读接口 `503 A0110`、写接口 `200`（**证明读真走从库且不降级**）
- [ ] 从库恢复真实地址 → 读接口 `200`
- [ ] 模块库放标记数据、主库清空同表 → 模块接口读到的是**模块库那行**
- [ ] 模块库指向死端口 → 应用**仍启动**、模块接口 `503 A0110`、其它接口 `200`
- [ ] `mvn -o clean verify` 全绿（含 `AllProfilesStartupIT` 4 形态真实启动）

**任何一条不通过，不得在生产启用该能力。**

---

## 5. 一句话总结

> **不要问"配置写对了吗"，要问"数据库告诉我们在哪个库执行"。**
> 配置可以被覆盖、注解可以被绕过、组件可以不被装配 —— 只有连接级断言不会撒谎。

---

## 6. 第四层：能力矩阵必须**双向**验证（P-41）

前四层（连接级断言 / 启动日志断言 / 全 profile 真启动 / 装配正确性）都只回答"**某个方向**是否生效"。
BUG-008 证明这还不够：**修好一个方向，很容易弄坏另一个方向**。

### 6.1 能力矩阵（每个能力至少两格，每格至少两态）

| 能力 | 方向/状态 | 健康态期望 | **故障态期望** |
|---|---|---|---|
| 读写分离 | **读** → 从库 | `200`（读走从库） | 从库故障 → **`503 A0110`** |
| 读写分离 | **写** → 主库 | `200`（写走主库，含预读） | 从库故障 → **仍 `200`**（写不受从库影响） |
| 模块库 | 模块读/写 → 模块库 | `200`，读到模块库数据 | 模块库故障 → 该模块 `503`，**其它数据源 `200`** |
| 模块库 | 主库读/写 | `200` | 模块库故障 → **主库接口仍 `200`** |
| 租户隔离 | 本租户 | `200` | —— |
| 租户隔离 | 跨租户 | **`403 A0302`** | —— |

**判定要点**：
- **健康态**只证明"能通"，**不能**证明"走对了库" → 必须配连接级断言或反面断言；
- **故障态**才是最强证据：把目标库指向**必然失败**的地址，
  **失败 = 确实走了那个库；成功 = 根本没走**（BUG-006/BUG-008 都是这样被抓出来的）。

### 6.2 必须"一次跑完"，不能拆成两次手工验证

拆成两次独立验证的后果：验证读 → 修读 → 忘记回头验写 → 写坏了没人发现（BUG-008 的真实经过）。

**固化方式**：`RwWriteGoesToMasterIT` 在**同一个上下文、同一次运行**里断言：

```
从库指向死端口（不可达）：
  GET  /api/system/user/page   → 503 A0110   （读确实走从库）
  POST /api/system/user        → 200         （写走主库，含唯一性预读）
  PUT  /api/system/user/status → 200         （写走主库，含存在性预读）
  DELETE /api/system/user/{id} → 200         （写走主库，含"先查后删"预读）
```

任一行失败 → 整条能力矩阵判定不通过，不允许只勾"读通过"就上线。

### 6.3 本机实测输出（`rw` + `MT_SLAVE_URL → mtrbac_absent_db`）

```
POST /auth/login（写方法 → 主库）      : 成功，返回 sessionId
GET  /auth/routers（读 → 从库）        : HTTP 503  {"code":"A0110","msg":"服务暂不可用，请稍后重试"}
POST   /system/user                    : {"code":"00000","data":{"userId":2127}}   ← 写成功
PUT    /system/user/status             : {"code":"00000"}                          ← 写成功
DELETE /system/user/{id}               : {"code":"00000"}                          ← 写成功
```

> **读全挂、写全通** —— 这才是读写分离在从库故障时应有的样子。

### 6.4 写意图必须在"进入业务之前"确定（实现要点）

BUG-008 的根因有两层，两层都必须处理：

1. **入口置位**：`TraceIdFilter` 与 `AuthInterceptor` 按 HTTP 方法（POST/PUT/DELETE/PATCH）**入口即置 WRITE**，
   不能等业务代码里第一条 UPDATE 才置位 —— 写前预读（权限/数据范围/归属/唯一性校验）会先打到从库；
2. **清理后要重建**：`AuthInterceptor.preHandle` 的防御性 `RwContext.clear()` **必须紧跟一次按方法重置**，
   否则会把 `TraceIdFilter` 刚置好的写意图抹掉（这正是 BUG-008 第一次修复后仍失败的原因）。

> 并发安全：`RwContext` 是 **ThreadLocal**，且由 `TraceIdFilter` 每请求 `clear()`（入口 + finally），
> 因此同一页面并发多请求（如 `TenantSwitcher` 与列表同时发起）**互不污染**。
