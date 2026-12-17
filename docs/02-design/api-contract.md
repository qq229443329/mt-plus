# 接口契约（G2）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-api-v1.0 |
| 阶段 | G2 设计 |
| 版本 | v1.0 |
| 日期 | 2026-12-09 |
| 主责 | dev |
| 上游依据 | `../01-product/prd.md`（§5 功能清单 64 条、§12 错误码）、`../01-product/permission-model.md`（§3.3 权限码 45 个、§6 鉴权链、§7 会话）、`../01-product/data-dictionary.md`（字段约束）、`../01-product/user-stories.md`（AC 断言） |
| 关联交付物 | `./tech-spec.md`（决策依据）、`./db-schema.sql`、`./seed-data.sql` |
| 覆盖度 | **PRD F-01~F-64 均有对应接口**；G3 扩展 **文件管理 / 系统设置 / 登录页品牌**，共 **84 个端点**（原 67 + 扩展 15 + 租户菜单同步 2；F-41/F-54/F-56 为纯前端能力，由 §2.3 契约支撑） |

---

## 1. 全局约定

### 1.1 基础路径与分组

| 项 | 约定 |
|---|---|
| base path | **`/api`**（所有业务接口） |
| 分组前缀 | 认证 `/api/auth`、个人中心 `/api/profile`、系统 `/api/system/*`（含 `settings`、`oss`）、监控 `/api/monitor/*`、示例 `/api/demo/*` |
| 非 `/api` 的端点 | `/actuator/health`（公开）、`/v3/api-docs`、`/swagger-ui/index.html`（公开，仅 dev/staging profile） |
| 端口 | `8090`（环境基线 §4：8080 被占用） |
| 逻辑路径映射 | `permission-model.md` §9 的 `/auth/routers` 等逻辑名，实际路径为 `/api/auth/routers`；`user-stories.md` 中 `POST /system/user` 即 `/api/system/user` |

### 1.2 统一响应体（F-57）

```json
{ "code": "00000", "msg": "success", "data": {}, "traceId": "8f1c2a3e-..." }
```

| 字段 | 类型 | 必返 | 说明 |
|---|---|---|---|
| `code` | string | 是 | 成功恒 `"00000"`；失败为 §1.6 错误码 |
| `msg` | string | 是 | 成功 `"success"`；失败为 PRD §12 **原文案**（占位符已替换） |
| `data` | object/array/null | 是 | 失败恒 `null`；成功为业务数据 |
| `traceId` | string | 是 | UUID；与响应头 `X-Trace-Id` 一致 |

### 1.3 分页约定（G-01、G-02）

**请求参数（Query）**

| 参数 | 类型 | 必填 | 默认 | 校验 | 失败码 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | ≥ 1 | `A0210` |
| `pageSize` | int | 否 | 10 | 1 ≤ x ≤ 100 | `A0210` |
| `orderBy` | string | 否 | — | **白名单**：`createTime`/`updateTime`/`orderNum`/`roleSort`/`loginTime`/`operTime`/`userCount`/`costTime`/`price`；**非白名单忽略不报错**（G-02） | — |
| `orderDirection` | string | 否 | `desc` | `asc`/`desc` | — |

> **排序白名单是防 SQL 注入的唯一手段**（v1.2 依 Lead 追加 `userCount`/`costTime`/`price`）：后端只接受上表 9 个 camelCase 逻辑名，映射为物理列名（`create_time`/`update_time`/`order_num`/`role_sort`/`login_time`/`oper_time`/`user_count`/`cost_time`/`price`）后拼入 ORDER BY，**绝不把 `orderBy` 原样拼进 SQL**，也**不放开任意列**。其中 `userCount` 要求 Mapper 的聚合子查询别名为 `user_count`。

**响应 `data`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `total` | long | 总条数（受租户 + 数据范围约束后的 COUNT） |
| `pageNum` | int | 回显 |
| `pageSize` | int | 回显 |
| `list` | array | 当前页数据 |

> 列表接口的数据范围**静默过滤**（范围外数据不返回、不报错，permission-model §6.1）；`total` 也是过滤后的数量。

### 1.4 时间、空值与命名

| 项 | 约定 |
|---|---|
| 时间格式（G-03） | `yyyy-MM-dd HH:mm:ss`，时区 `Asia/Shanghai` |
| 字符串（G-04） | 入参自动 `trim`；`trim` 后为空视为未传 |
| JSON 命名 | camelCase（与实体 snake_case 由 Jackson 自动映射，不手写 `@JsonProperty` 改名） |
| 空值 | `null` 字段默认**不省略**（`JsonInclude.Include.ALWAYS`），前端可稳定判空 |
| 枚举 | 一律用 `char(1)` 字符串值（`"0"`/`"1"`/`"2"`），**不用** boolean 或数字 |

### 1.5 鉴权头与 CORS（tech-spec §7.3）

| 项 | 约定 |
|---|---|
| 会话主传递 | 请求头 `Authorization: Session <sessionId>` |
| 会话备传递 | Cookie `MT_SID=<sessionId>`（`HttpOnly; Path=/; SameSite=Lax`） |
| 优先级 | 请求头 > Cookie |
| 租户头（仅内部调用） | `X-Tenant-Id: <tenantId>` + `X-Internal-Sign: <HMAC-SHA256(tenantId + "&#124;" + timestamp, secret)>` + `X-Timestamp: <epochSeconds>`；无会话时二者必须同时存在且校验通过 |
| 追踪头 | 请求可带 `X-Request-Id`（可选）；响应恒带 `X-Trace-Id` |
| 登录响应头 | `X-Session-Id: <sessionId>` |
| CORS `allowedHeaders` | `Authorization, Content-Type, X-Tenant-Id, X-Internal-Sign, X-Timestamp, X-Request-Id` |
| CORS `exposedHeaders` | `X-Session-Id, X-Trace-Id` |
| CORS `allowCredentials` | `true`（生产环境 `allowedOriginPatterns` 白名单，禁止 `*`） |
| 预检 | `OPTIONS /**` 直接返回 204，不进鉴权链 |

### 1.6 错误码表（与 PRD §12 **完全一致**：25 个错误码 + 成功码，0 新增、0 遗漏）

| 错误码 | HTTP | 名称 | 文案（界面直接展示） |
|---|---|---|---|
| `00000` | 200 | 成功 | `success` |
| `A0100` | 500 | 系统内部错误 | 系统繁忙，请稍后重试 |
| `A0101` | 500 | 数据处理失败 | 数据处理失败，请稍后重试 |
| `A0110` | 503 | 依赖服务不可用 | 服务暂不可用，请稍后重试 |
| `A0200` | 400 | 参数校验失败 | 请求参数校验失败：{字段提示} |
| `A0201` | 409 | 唯一约束冲突 | {对象}已存在，请更换后重试 |
| `A0202` | 409 | 状态不允许 | 当前状态不允许该操作：{原因} |
| `A0203` | 404 | 数据不存在 | 数据不存在或已被删除 |
| `A0204` | 409 | 存在关联数据 | 存在关联数据，无法删除：{原因} |
| `A0205` | 400 | 字段不可修改 | 字段「{字段名}」不允许修改 |
| `A0210` | 400 | 分页参数非法 | 分页参数非法：{提示} |
| `A0220` | 400 | 非法租户标识 | 请求包含非法的租户标识 |
| `A0230` | 401 | 未登录/会话失效 | 登录状态已失效，请重新登录 |
| `A0232` | 401 | 会话被下线 | 您的账号已在其他位置登录，当前会话已下线 |
| `A0233` | 400 | 账号或密码错误 | 账号或密码错误 |
| `A0234` | 400 | 验证码错误 | 验证码错误或已过期，请重新获取 |
| `A0235` | 423 | 账号已锁定 | 登录失败次数过多，账号已锁定，请 {N} 分钟后重试 |
| `A0236` | 401 | 账号已停用 | 账号已被停用，请联系管理员 |
| `A0301` | 403 | 无操作权限 | 您没有该操作的权限 |
| `A0302` | 403 | 租户不匹配 | 无权访问其他租户的数据 |
| `A0303` | 403 | 租户已停用 | 所属租户已被停用，请联系平台管理员 |
| `A0304` | 403 | 数据范围外 | 该数据不在您的数据权限范围内 |
| `A0305` | 403 | 内置数据保护 | 内置数据不允许该操作 |
| `A0400` | 400 | 密码复杂度不符 | 密码需为 8-20 位且同时包含字母和数字 |
| `A0401` | 400 | 原密码错误 | 原密码不正确 |
| `A0402` | 400 | 新旧密码相同 | 新密码不能与原密码相同 |

**前端处理口径**（F-56、AC-34）：`401` → 清空登录态 + 跳登录页；`403` → 停留当前页提示（`A0303` 同样不跳转）；`5xx` → 提示不跳转；`A0302` 额外上报前端安全事件。

### 1.7 权限码约定（permission-model §3.3，45 个）

- 每个写接口**必须**声明权限码并由后端独立校验（`403 A0301`），前端 `v-hasPerm` 隐藏不构成安全边界；
- 权限码集合 = 45 个，本文件引用**不新增**任何权限码；
- 无权限码的接口（需登录即可）见 §2.2 豁免清单。

### 1.8 请求体通用规则

| 规则 | 说明 |
|---|---|
| `tenantId` | **所有请求 DTO 均不声明 `tenantId`**；若客户端强行提交且值 ≠ 当前租户 → `400 A0220`；值 = 当前租户 → 忽略并强制覆盖（G-05） |
| 不可改字段 | 提交 `tenantCode`（F-03）、`username`（F-23）、`roleKey`+`dataScope`+`status`（`super_admin`，F-31）、`username`/`deptId`/角色（个人中心，F-17）→ `400 A0205` |
| 校验失败文案 | 与 PRD 字段级需求逐字一致，包在 `A0200` 的 msg 中 |
| 幂等 | 新增类接口由唯一索引兜底，重复提交 `409 A0201`（G-10） |

---

## 2. 认证类接口（豁免权限码，单独约定）

### 2.1 端点清单

| 编号 | 方法 | 路径 | 权限码 | 是否需登录 | 关联功能 |
|---|---|---|---|---|---|
| A1 | GET | `/api/auth/captcha` | **无** | 否 | F-09 |
| A9 | GET | `/api/auth/branding` | **无** | 否 | 登录页品牌（按 `tenantCode`） |
| A2 | POST | `/api/auth/login` | **无** | 否 | F-10 |
| A3 | POST | `/api/auth/logout` | **无** | 否（幂等） | F-12 |
| A4 | GET | `/api/auth/me` | **无** | 是 | F-11、F-54 |
| A5 | GET | `/api/auth/routers` | **无** | 是 | F-40、F-54 |
| A6 | GET | `/api/auth/perms` | **无** | 是 | F-40、F-41 |
| A7 | POST | `/api/auth/tenant/switch` | `system:tenant:switch` | 是 | F-07 |
| A8 | POST | `/api/auth/tenant/switch/exit` | `system:tenant:switch` | 是 | F-07 |

### 2.2 无权限码的豁免规则（定死）

| 豁免范围 | 接口 | 豁免理由 | 仍需满足 |
|---|---|---|---|
| **完全免登录** | `A1 /api/auth/captcha`、`A9 /api/auth/branding`、`A2 /api/auth/login`、`A3 /api/auth/logout` | 登录前无会话；登出必须幂等可调用（F-12 异常态） | 仍受 IP/账号级锁定（F-15）与登录日志（F-50）约束 |
| **需登录但免权限码** | `A4 /api/auth/me`、`A5 /api/auth/routers`、`A6 /api/auth/perms`、`P3 /api/profile/password`、`SS1 GET /api/system/settings` | 属于"任何有效会话都可访问"的自助能力（permission-model §3.3 约定）；系统设置读接口供布局展示品牌 | 鉴权链步骤 1~4（会话/租户状态/账号状态）**全部生效**；租户停用仍返回 `A0303` |
| **公开运维端点** | `GET /actuator/health` | 探活（AC-31-1） | 仅返回 `{"status":"UP"}`；其它 actuator 端点不暴露 |
| **公开文档端点** | `/v3/api-docs/**`、`/swagger-ui/**` | F-59 | 生产 profile 关闭（`springdoc.api-docs.enabled=false`） |

> 除上表外的所有接口**必须**同时满足：有效会话 + 租户状态正常 + 账号状态正常 + 声明权限码命中。

### 2.3 F-41/F-54/F-56 的契约支撑（纯前端功能）

| 功能 | 后端支撑 | 契约 |
|---|---|---|
| F-41 按钮级权限 | `A6 /api/auth/perms` 返回权限码数组 | 前端 `v-hasPerm` 按数组判定，不在数组则移除 DOM |
| F-54 动态菜单路由 | `A5 /api/auth/routers` 返回 M/C 树；`A4 /api/auth/me` 用于刷新时会话校验 | 页面刷新先调 `A4`，成功则重新调 `A5`/`A6` |
| F-56 统一请求封装 | 全部接口统一响应体 + 统一错误码 | §1.2、§1.6 |

---

### A1 GET `/api/auth/captcha` — 获取图形验证码（F-09）

**请求**：无参数。

**响应 `data`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `enabled` | boolean | 是否启用验证码（`captcha.enabled` 参数）；`false` 时下列字段为 `null` |
| `captchaKey` | string | UUID，登录时回传 |
| `captchaImage` | string | **`data:image/png;base64,...` 的 data URL**，前端直接用 `<img :src="captchaImage">` 渲染（不是图片 URL、不是文本算式） |
| `expireSeconds` | int | 恒 120 |

> 前端契约确认（v1.3）：`captchaImage` 是 **base64 data URL**，`enabled` 为 boolean，`captchaKey` 为 UUID，`expireSeconds` 恒 `120`。已实测响应形如
> `{"enabled":true,"captchaKey":"c5527c37-...","captchaImage":"data:image/png;base64,iVBORw0KGgo...","expireSeconds":120}`。

**错误码**：`A0110`（Redis 不可用）。

**规则**：4 位，字符集排除 `0O1IL`；大小写不敏感；**一次性**（校验成功或失败都立即失效）。

---

### A9 GET `/api/auth/branding` — 登录页品牌（G3 扩展）

**Query**：`tenantCode`（必填，4–20，与登录一致）。

**响应 `data`**：`tenantName`、`logoUrl`、`lockScreenEnabled` 等（见 `TenantDtos.BrandingResp`；不含敏感配置）。

**错误码**：`A0200`（租户编码非法）、`A0233`（租户不存在）。

**规则**：免登录；仅返回展示用字段，不写会话。

---

### A2 POST `/api/auth/login` — 账号密码登录（F-10、F-15）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `tenantCode` | string | 是 | 4–20，`^[A-Za-z0-9_]{4,20}$`（平台管理员填 `platform`） | `A0200` |
| `username` | string | 是 | 3–30 | `A0200` |
| `password` | string | 是 | 8–20 | `A0200` |
| `captchaKey` | string | 条件必填 | `captcha.enabled=true` 时必填（UUID） | `A0200` |
| `captchaCode` | string | 条件必填 | 4 位 | `A0200` |

**响应 `data`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `sessionId` | string | UUID v4；同时写入响应头 `X-Session-Id` |
| `userId` | long | — |
| `username` | string | — |
| `nickname` | string | — |
| `tenantId` | long | 用户归属租户（= `ownerTenantId`） |
| `tenantCode` | string | — |
| `tenantName` | string | — |
| `currentTenantId` | long | 当前操作租户（初始 = `tenantId`） |
| `isPlatformAdmin` | boolean | 是否平台管理员 |
| `expireSeconds` | int | 会话 TTL（取自租户参数） |

> **不返回**：密码、菜单、权限码（F-10 规则 7）。

**响应头（tech-spec §7.3，v1.5 补充 —— BUG-BE-01 后明确）**：

```
Set-Cookie: MT_SID=<sessionId>; HttpOnly; Path=/; SameSite=Lax[; Secure]
X-Session-Id: <sessionId>
```

- 必须用 Spring `ResponseCookie` 构造（手工拼字符串容易漏 `SameSite`）；`Domain` 不设（同源部署）；
- HTTPS 部署时追加 `Secure`（`mt.auth.cookie-secure` / `MT_COOKIE_SECURE`，默认 `false`）；
- **Cookie 只是兜底**：`Authorization: Session <id>` 仍优先；Cookie 用于整页刷新 / F5 / 新标签页 / 直接输 URL 保活（AC-34-4）；
- 登出（A3）响应回 `Set-Cookie: MT_SID=; Max-Age=0; Path=/` 清除。

**错误码**：`A0233`（租户不存在/账号不存在/密码错误，三者同一码同一文案）、`A0234`（验证码）、`A0235`（锁定，msg 含剩余分钟）、`A0236`（账号停用）、`A0303`（租户停用）、`A0200`、`A0110`。

**校验顺序（严格，PRD §7.1）**：验证码 → 锁定检查 → 用户查询 → 密码 → 租户状态 → 账号状态。

---

### A3 POST `/api/auth/logout` — 登出（F-12）

**请求**：无体。会话从 `Authorization`/Cookie 取。

**响应 `data`**：`null`。

**规则**：删除会话键 + 移出索引；**不写墓碑**；重复登出/未登录调用均返回成功（幂等）；不写操作日志。

**错误码**：`A0110`（Redis 不可用）。

---

### A4 GET `/api/auth/me` — 当前用户与租户信息（F-11、F-54）

**响应 `data`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `userId` / `username` / `nickname` | long/string/string | — |
| `ownerTenantId` / `currentTenantId` | long | 用户归属租户 / 当前操作租户 |
| `tenantCode` / `tenantName` | string | 当前租户信息 |
| `deptId` / `deptName` | long/string | 可空 |
| `isPlatformAdmin` | boolean | — |
| `loginIp` / `loginTime` / `lastAccessTime` | string | 会话信息 |
| `expireSeconds` | int | 当前会话剩余 TTL |
| `roleNames` | string[] | **v1.3 补**：当前用户全部**启用**角色的名称（去重、按 `role_sort` 排序）；无角色为 `[]` |
| `dataScope` | string\|null | **v1.3 补**：合并后的数据可见范围码 `1`–`5`；无任何启用角色为 `null` |

> **`dataScope` 口径**（与 `@DataScope` 的并集规则一致，permission-model §5.2）：任一启用角色为 `1` → 返回 `"1"`（全部数据，短路）；否则按"最宽"取 `4` > `3` > `2` > `5`。多角色并存时真实可见范围是**并集**（例如 2∪3），单个码无法完整表达，故该字段**仅用于前端展示**；实际过滤条件始终由数据权限拦截器按并集规则生成。

**错误码**：`A0230`、`A0232`、`A0236`、`A0303`、`A0110`。

---

### A5 GET `/api/auth/routers` — 动态路由树（F-40、F-54）

**响应 `data`**：`RouterNode[]`（**仅 `M`/`C`，绝不含 `F`**）

| 字段 | 类型 | 说明 |
|---|---|---|
| `menuId` | long | 菜单 ID |
| `parentId` | long | 上级 ID |
| `name` | string | 路由 name（由 `path` 派生，驼峰化） |
| `path` | string | **见下方「path 规范」**：正常嵌套时 `M` 为绝对（`/system`）、`C` 为相对段（`user`）；**孤儿节点一律绝对路径** |
| `component` | string | `C` 为组件路径（如 `system/user/index`）；`M` 为 `null` |
| `meta.title` | string | `menuName` |
| `meta.icon` | string | `icon` |
| `meta.hidden` | boolean | `visible='1'` → `true`（**仍下发**，AC-23-5） |
| `meta.orderNum` | int | 排序 |
| `children` | array | 子节点；叶子为 `[]` |

**path 规范（v1.5 定稿，BUG-UI-01 后补充 —— 前后端以此为准，不得靠猜）**：

| 场景 | 下发值 | 示例 |
|---|---|---|
| 父节点已授权（正常嵌套） | `M` → **绝对**（以 `/` 开头）；`C` → **相对段**（不以 `/` 开头，由前端嵌套路由拼接） | `M: /system` + `C: user` |
| **父节点 M 未授权、子节点 C 授权** | 该 `C` 作为**孤儿根节点**下发，`path` 为**绝对路径**（拼上未授权祖先的 `path`） | `C: /system/user`（**不是** `user`） |

> **为什么**：若孤儿节点下发相对段，前端会把它当根路径解析成 `/user`，导致低权账号点菜单直接 404/403（BUG-UI-01 的现场）。
> **后端已按此实现并有回归测试**（`RouterPathSpecIT`）；前端只需按 `path` 是否以 `/` 开头决定"作为根路由还是子路由"。

**规则**：按 `currentTenantId` 计算；无授权 → `data=[]`（AC-23-3，前端展示"当前账号未分配任何菜单权限，请联系管理员"）；租户切换后必须重新拉取。

**错误码**：`A0230`、`A0232`、`A0236`、`A0303`。

---

### A6 GET `/api/auth/perms` — 权限码集合（F-40、F-41）

**响应 `data`**：`string[]`（如 `["system:user:list","system:user:add"]`）

**规则**：= 用户所有启用角色的 `sys_role_menu → sys_menu.perms`（非空、`status=0`、`del_flag=0`）去重集合；`super_admin` 返回当前租户菜单副本的**全部 45 个**权限码（AC-23-4）；无角色 → `[]`。

**错误码**：`A0230`、`A0232`、`A0236`、`A0303`。

---

### A7 POST `/api/auth/tenant/switch` — 跨租户切换（F-07）

**权限码**：`system:tenant:switch`（仅平台管理员可用，租户管理员调用 `A0301`）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `tenantId` | long | 是 | 目标租户存在、`status='0'`、`del_flag='0'` | `A0203` / `A0202` |

**响应 `data`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `ownerTenantId` | long | 不变（=0） |
| `currentTenantId` | long | 目标租户 |
| `tenantCode` / `tenantName` | string | 目标租户信息 |
| `needReloadRouter` | boolean | 恒 `true`（前端必须重拉 `/api/auth/routers`、`/api/auth/perms`） |

**规则**：会话存储键不变（仍按 `ownerTenantId=0`）；写操作日志（`business_type=2`，标题"租户切换"，含原/目标租户）。

**错误码**：`A0301`、`A0202`、`A0203`、`A0302`、`A0200`。

---

### A8 POST `/api/auth/tenant/switch/exit` — 退出切换回平台上下文（F-07）

**权限码**：`system:tenant:switch`

**请求**：无体。

**响应 `data`**：同 A7，`currentTenantId=0`、`needReloadRouter=true`。

**错误码**：`A0301`、`A0202`（已在平台上下文时）。

---

## 3. 个人中心（F-16、F-17）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| P1 | GET | `/api/profile` | `system:profile:query` | F-17 |
| P2 | PUT | `/api/profile` | `system:profile:edit` | F-17 |
| P3 | PUT | `/api/profile/password` | **无**（需登录） | F-16 |

### P1 GET `/api/profile` — 查看本人资料

**响应 `data`**：`userId`、`username`、`nickname`、`tenantCode`、`tenantName`、`deptName`、`roleNames`(string[])、`phone`、`email`、`gender`、`avatar`、`loginIp`、`loginTime`。

**错误码**：`A0301`、`A0230`。

### P2 PUT `/api/profile` — 修改本人资料

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `nickname` | string | 是 | 2–30 | `A0200` |
| `phone` | string | 否 | `^1[3-9]\d{9}$` | `A0200` |
| `email` | string | 否 | 邮箱，≤50 | `A0200` |
| `gender` | string | 否 | `0`/`1`/`2` | `A0200` |
| `avatar` | string | 否 | ≤255 | `A0200` |
| `username` / `deptId` / `roleIds` | — | — | **不可自改** | `A0205` |

**更新语义（Lead 裁决，v1.4 补充）**：`null` = 不修改，空串 = 清空。

| 字段 | `null` / 字段缺失 | 空串 `""` |
|---|---|---|
| `nickname` | 不允许（必填） | `A0200`（长度不合法） |
| `phone` / `email` / `avatar` | **保持原值不变** | **清空为 NULL** |
| `gender` | 保持原值不变 | **`A0200`**（性别不允许清空） |

> **为什么这样定**：前端不支持头像上传，**不会携带 `avatar` 键**。若实现为"全量覆盖"，
> 未传 `avatar` 会把用户已有头像**清空**——属数据破坏性缺陷。
> 现在"只提交用户改过的字段"是安全的，同时保留"用户想清除手机号"的能力。
> **实现注意**：不能用"构造实体 + `updateById`"（`null` 会被跳过、空串无法落成 NULL），
> 必须用 `LambdaUpdateWrapper.set(column, null)` 才能显式写 NULL。

**响应 `data`**：`null`。**错误码**：`A0301`、`A0205`、`A0200`。

### P3 PUT `/api/profile/password` — 修改本人密码（F-16，无权限码）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `oldPassword` | string | 是 | 与库中 BCrypt 匹配 | `A0401` |
| `newPassword` | string | 是 | 8–20 且含字母+数字 | `A0400` |
| `confirmPassword` | string | 是 | 必须等于 `newPassword` | `A0200`（msg 含"两次输入的密码不一致"） |

**规则**：新旧密码相同 → `A0402`；成功后**删除该用户除当前会话外的全部会话**（F-16 规则 3）；写操作日志（`business_type=2`，入参脱敏）。

**响应 `data`**：`null`。**错误码**：`A0400`、`A0401`、`A0402`、`A0200`、`A0230`。

---

## 4. 租户管理（F-01~F-08，仅平台管理员）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| T1 | GET | `/api/system/tenant/page` | `system:tenant:list` | F-01 |
| T2 | GET | `/api/system/tenant/options` | `system:tenant:list` | F-07 辅助 |
| T3 | GET | `/api/system/tenant/{tenantId}` | `system:tenant:query` | F-08 |
| T4 | POST | `/api/system/tenant` | `system:tenant:add` | F-02 |
| T5 | PUT | `/api/system/tenant` | `system:tenant:edit` | F-03 |
| T6 | PUT | `/api/system/tenant/status` | `system:tenant:status` | F-04 |
| T7 | DELETE | `/api/system/tenant/{tenantId}` | `system:tenant:remove` | F-05 |
| T8 | GET | `/api/system/tenant/{tenantId}/config` | `system:tenant:config` | F-06 |
| T9 | PUT | `/api/system/tenant/{tenantId}/config` | `system:tenant:config` | F-06 |
| T10 | GET | `/api/system/tenant/{tenantId}/menu-sync/preview` | `system:tenant:edit` | 租户菜单同步预览 |
| T11 | POST | `/api/system/tenant/{tenantId}/menu-sync` | `system:tenant:edit` | 按勾选同步模板菜单到租户 |

### T1 GET `/api/system/tenant/page` — 租户分页查询（F-01）

**Query**：`tenantCode`(模糊,≤20)、`tenantName`(模糊,≤60)、`status`(`0`/`1` 精确) + 分页参数。

**响应 `list[]`**：`tenantId`、`tenantCode`、`tenantName`、`contactPerson`、`contactPhone`、`status`、`userCount`(该租户 `del_flag=0` 用户数)、`createTime`。

**规则**：结果**包含平台租户**（`tenantId=0`）并**置顶**；平台租户行前端不显示停用/删除按钮；默认只查 `del_flag=0`；租户管理员调用 → `A0301`。

**错误码**：`A0301`、`A0210`、`A0230`。

### T2 GET `/api/system/tenant/options` — 可切换租户下拉（F-07 辅助）

**响应 `data`**：`[{tenantId, tenantCode, tenantName, status}]`（`status='0'` 且 `del_flag='0'`，不含平台租户）。

**错误码**：`A0301`、`A0230`。

### T3 GET `/api/system/tenant/{tenantId}` — 租户详情（F-08，P1）

**响应 `data`**：`tenantId`、`tenantCode`、`tenantName`、`contactPerson`、`contactPhone`、`contactEmail`、`status`、`remark`、`extJson`、`userCount`、`roleCount`、`deptCount`、`createTime`、`updateTime`。

**错误码**：`A0203`、`A0301`、`A0230`。

> **平台上下文的单条详情（D-B2-01 定稿）**：平台管理员在 `currentTenantId=0`（平台上下文）查询
> **非当前租户**的单条记录（如 `GET /api/system/tenant/{id}`、`GET /api/system/user/{id}`）→
> **`403 A0302`**，需先 `POST /api/auth/tenant/switch` 切换到目标租户再查。
> 理由：平台视角的跨租户能力只体现在**聚合列表**（如 F-01/F-21 的 `tenantCode` 列）；
> 单条详情若可任意穿透，等于给平台账号开全库读权限，违反 R-05 最小权限原则，
> 且会让"当前操作租户"不再唯一（写操作可能落错租户）。
> 该行为在详情类端点（T3、U2、R3、M2）**一致适用**。

### T4 POST `/api/system/tenant` — 新增租户（F-02）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 / 文案 |
|---|---|---|---|---|
| `tenantCode` | string | 是 | 4–20，`^[A-Za-z0-9_]{4,20}$`，**全局唯一** | `A0200` / `A0201`（租户编码已存在，请更换后重试） |
| `tenantName` | string | 是 | 2–60，**全局唯一** | `A0201`（租户名称已存在，请更换后重试） |
| `contactPerson` | string | 否 | ≤30 | `A0200` |
| `contactPhone` | string | 否 | `^1[3-9]\d{9}$` | `A0200` |
| `contactEmail` | string | 否 | 邮箱，≤100 | `A0200` |
| `status` | string | 是 | `0`/`1`，默认 `0` | `A0200` |
| `remark` | string | 否 | ≤500 | `A0200` |

**响应 `data`**：`{ "tenantId": 3, "menuCopyCount": 63, "roleCopyCount": 3, "roleMenuCopyCount": 65 }`

**同事务副作用**：① 复制 `tenant_id=0` 的 **63** 条菜单为副本（`menu_id` 自增新 ID ≥10000，`perms` 不变）；② 复制 `tenant_admin`/`tenant_user`/`auditor` 三个模板角色；③ 按模板授权范围写新租户 `sys_role_menu`（**55+4+6 = 65 行**）。**不创建部门、不创建管理员账号**（D-08）。

**错误码**：`A0200`、`A0201`、`A0220`、`A0101`（复制失败整体回滚）、`A0301`。

### T5 PUT `/api/system/tenant` — 编辑租户（F-03）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `tenantId` | long | 是 | 存在且 `del_flag='0'` | `A0203` |
| `tenantName` | string | 是 | 2–60，全局唯一；**平台租户不可改** | `A0201` / `A0305` |
| `contactPerson` / `contactPhone` / `contactEmail` / `remark` | — | 否 | 同 T4 | `A0200` |
| `tenantCode` | — | — | **出现即拒绝** | `A0205`（msg 含 `tenantCode`） |

**响应 `data`**：`null`。**错误码**：`A0203`、`A0201`、`A0205`、`A0305`、`A0220`、`A0301`。

### T6 PUT `/api/system/tenant/status` — 启用/停用租户（F-04）

**请求体**：`{ "tenantId": 1, "status": "1" }`

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `tenantId` | long | 是 | 存在 | `A0203` |
| `status` | string | 是 | `0`/`1`；不能与当前状态相同；平台租户不可停用 | `A0200` / `A0202` / `A0305` |

**响应 `data`**：`null`。

**规则**：停用**不删除**已登录会话（D-07），下次请求在鉴权链第 3 步返回 `403 A0303`；启用后原会话若未过期自动恢复。写操作日志 `business_type=5`。

**错误码**：`A0305`、`A0203`、`A0202`、`A0301`。

### T7 DELETE `/api/system/tenant/{tenantId}` — 逻辑删除租户（F-05）

**前置条件**：`status='1'`（已停用）且该租户 `del_flag=0` 用户数为 0；平台租户不可删除。

**响应 `data`**：`null`。逻辑删除（`del_flag='2'`），`tenant_code`/`tenant_name` 按 tech-spec §12.2 规则 2 改写后缀；不级联删除历史日志。

**错误码**：`A0202`（当前状态不允许该操作：请先停用租户）、`A0204`（存在关联数据，无法删除：该租户下仍有用户）、`A0305`、`A0203`、`A0301`。

**前端二次确认**：「删除后该租户无法恢复，其用户将无法登录，确认删除租户「{tenantName}」？」

### T8 GET `/api/system/tenant/{tenantId}/config` — 读取租户参数（F-06）

**响应 `data`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `tenantId` | long | — |
| `defaults` | object | 平台默认值（只读，来自配置文件） |
| `values` | object | 该租户已配置值（未配置的键不出现） |
| `effective` | object | 生效值（`values` 覆盖 `defaults`） |

**参数白名单（5 个，未知键 → `A0200`）**

| 参数键 | 默认值 | 取值范围 |
|---|---|---|
| `session.timeout.seconds` | `1800` | 300–86400 |
| `login.fail.max` | `5` | 3–10 |
| `login.lock.minutes` | `10` | 1–1440 |
| `session.max.concurrent` | `5` | 1–20 |
| `captcha.enabled` | `true` | `true`/`false` |

**错误码**：`A0203`、`A0301`。

### T9 PUT `/api/system/tenant/{tenantId}/config` — 保存租户参数（F-06）

**请求体**：`{ "values": { "session.timeout.seconds": "600", "login.fail.max": "3" } }`（值一律字符串）

**校验**：键必须在白名单内（否则 `A0200`）；值必须在取值范围内（否则 `A0200`）。

**响应 `data`**：`effective`（保存后的生效值）。

**规则**：保存后**立即 DEL** `mt:tenant:cfg:{tenantId}`，下次请求按新值刷新 TTL（AC-F06-1）；平台租户**允许**配置（F-06 异常态注明）。写操作日志 `business_type=2`。

**存储载体**：`sys_tenant.ext_json` 的 `config` 子键（tech-spec §15 D-G2-02，待 Lead 裁决）。

**错误码**：`A0200`、`A0203`、`A0301`。

---

## 5. 部门管理（F-18~F-20）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| D1 | GET | `/api/system/dept/tree` | `system:dept:list` | F-18 |
| D2 | GET | `/api/system/dept/{deptId}` | `system:dept:list` | F-19 回显 |
| D3 | POST | `/api/system/dept` | `system:dept:add` | F-19 |
| D4 | PUT | `/api/system/dept` | `system:dept:edit` | F-19 |
| D5 | DELETE | `/api/system/dept/{deptId}` | `system:dept:remove` | F-20 |

### D1 GET `/api/system/dept/tree` — 部门树查询（F-18）

**Query**：`deptName`(模糊，可选)、`status`(`0`/`1`，可选)

**响应 `data`**：`DeptNode[]`

| 字段 | 类型 | 说明 |
|---|---|---|
| `deptId` / `parentId` | long | — |
| `deptName` | string | — |
| `orderNum` | int | — |
| `leader` / `phone` | string | 可空 |
| `status` | string | `0`/`1` |
| `disabled` | boolean | `status='1'` → `true`（前端灰显，仍返回） |
| `children` | array | 子节点 |

**规则**：返回本租户完整树（含停用节点）；空树 `data=[]`（前端文案"暂无部门数据，请先新增部门"）；按 `deptName` 过滤时返回命中节点**及其祖先链**。

**错误码**：`A0301`、`A0230`。

### D2 GET `/api/system/dept/{deptId}` — 部门详情（F-19 回显）

**响应 `data`**：`deptId`、`parentId`、`ancestors`、`deptName`、`orderNum`、`leader`、`phone`、`email`、`status`、`createTime`。

**错误码**：`A0203`、`A0302`、`A0301`。

### D3 POST `/api/system/dept` — 新增部门（F-19）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `parentId` | long | 是 | `0` 或本租户存在且 `status='0'` 的部门 | `A0203` / `A0202` |
| `deptName` | string | 是 | 2–30，同父级唯一（`del_flag=0`） | `A0200` / `A0201` |
| `orderNum` | int | 是 | ≥0，默认 0 | `A0200` |
| `leader` | string | 否 | ≤30 | `A0200` |
| `phone` | string | 否 | ≤20 | `A0200` |
| `email` | string | 否 | 邮箱，≤50 | `A0200` |
| `status` | string | 是 | `0`/`1`，默认 `0` | `A0200` |

**响应 `data`**：`{ "deptId": 1005, "ancestors": "0,1001,1004" }`

**规则**：服务端计算 `ancestors` = 父的 `ancestors` + 父 `dept_id`（根为 `"0"`）。写操作日志 `business_type=1`。

**错误码**：`A0201`、`A0200`、`A0202`、`A0203`、`A0302`、`A0301`。

### D4 PUT `/api/system/dept` — 编辑部门（F-19）

**请求体**：`deptId`(必填) + 同 D3 的可改字段。

**规则**：`parentId` 变更时校验**不能为自身或自身子孙**（防环，`A0200`）；重算该节点及**全部子孙**的 `ancestors`；`parentId` 跨租户 → `A0302`。写操作日志 `business_type=2`。

**响应 `data`**：`null`。**错误码**：`A0200`（成环）、`A0201`、`A0202`、`A0203`、`A0302`、`A0301`。

### D5 DELETE `/api/system/dept/{deptId}` — 删除部门（F-20）

**规则**：有子部门 → `A0204`（该部门下存在子部门）；有 `del_flag=0` 用户 → `A0204`（该部门下存在用户）；被角色 `data_scope=2` 引用时**允许删除**，同步清理 `sys_role_dept` 并失效相关权限缓存；逻辑删除 + 写操作日志 `business_type=3`。

**响应 `data`**：`null`。**错误码**：`A0204`、`A0203`、`A0301`。

---

## 6. 用户管理（F-21~F-28）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| U1 | GET | `/api/system/user/page` | `system:user:list` | F-21 |
| U2 | GET | `/api/system/user/{userId}` | `system:user:query` | F-28 |
| U3 | POST | `/api/system/user` | `system:user:add` | F-22 |
| U4 | PUT | `/api/system/user` | `system:user:edit` | F-23 |
| U5 | PUT | `/api/system/user/status` | `system:user:status` | F-24 |
| U6 | PUT | `/api/system/user/{userId}/password` | `system:user:resetPwd` | F-25 |
| U7 | PUT | `/api/system/user/{userId}/roles` | `system:user:assignRole` | F-26 |
| U8 | DELETE | `/api/system/user/{userId}` | `system:user:remove` | F-27 |

### U1 GET `/api/system/user/page` — 用户分页查询（F-21）

**Query**：`username`(模糊)、`nickname`(模糊)、`deptId`(+`includeChild` boolean，默认 false)、`status`、`phone`(模糊) + 分页参数。

**响应 `list[]`**：`userId`、`username`、`nickname`、`deptName`、`roleNames`(string[])、`phone`、`status`、`tenantCode`（仅平台上下文返回）、`createTime`。**不含 `password`**。

**规则**：强制 `tenant_id = currentTenantId` + 数据范围过滤（F-42）；平台管理员在 `currentTenantId=0` 时返回全部租户用户并展示 `tenantCode`；列表**静默过滤**，范围外数据不报错。

**错误码**：`A0301`、`A0210`、`A0230`。

### U2 GET `/api/system/user/{userId}` — 用户详情（F-28，P1）

**响应 `data`**：`userId`、`username`、`nickname`、`deptId`、`deptName`、`phone`、`email`、`gender`、`avatar`、`status`、`remark`、`loginIp`、`loginTime`、`createTime`、`roles[{roleId, roleName, roleKey}]`。**不含 `password`**。

**错误码**：`A0203`、`A0302`（跨租户 / 平台上下文查非当前租户的单条详情，需先租户切换）、`A0304`（数据范围外）、`A0301`。

### U3 POST `/api/system/user` — 新增用户（F-22）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 / 文案 |
|---|---|---|---|---|
| `username` | string | 是 | 3–30，`^[A-Za-z0-9_]{3,30}$`，租户内唯一（`del_flag=0`） | `A0200` / `A0201`（该账号已存在，请更换后重试） |
| `nickname` | string | 是 | 2–30 | `A0200` |
| `password` | string | 是 | 8–20，含字母+数字 | `A0400` |
| `deptId` | long | 否 | 本租户且 `status='0'` | `A0203` / `A0202` / `A0302` |
| `roleIds` | long[] | 否 | 全部属于本租户 | `A0302` |
| `phone` | string | 否 | `^1[3-9]\d{9}$` | `A0200` |
| `email` | string | 否 | 邮箱，≤50 | `A0200` |
| `gender` | string | 否 | `0`/`1`/`2`，默认 `0` | `A0200` |
| `status` | string | 是 | `0`/`1`，默认 `0` | `A0200` |
| `remark` | string | 否 | ≤500 | `A0200` |

**响应 `data`**：`{ "userId": 12 }`。`tenant_id` 从会话取（不接受请求体传入）。

**错误码**：`A0201`、`A0302`、`A0400`、`A0200`、`A0220`、`A0301`。

### U4 PUT `/api/system/user` — 编辑用户（F-23）

**请求体**：`userId`(必填) + `nickname`、`deptId`、`phone`、`email`、`gender`、`remark`。

| 规则 | 失败码 |
|---|---|
| `username`、`tenant_id` 不可修改（出现即拒绝） | `A0205`（msg 含 `username`） |
| `status` 走 U5；`roleIds` 走 U7（出现即忽略或 `A0205`，**定死为忽略**） | — |
| 不允许把 `admin`（`userId=1`）改到其它部门/租户 | `A0305` |

**响应 `data`**：`null`。**错误码**：`A0205`、`A0305`、`A0203`、`A0302`、`A0304`、`A0200`、`A0301`。

### U5 PUT `/api/system/user/status` — 启用/停用用户（F-24）

**请求体**：`{ "userId": 12, "status": "1" }`

| 规则 | 失败码 |
|---|---|
| 不允许停用 `admin` | `A0305` |
| 不允许停用自己 | `A0202` |
| 目标不存在 | `A0203` |

**规则**：停用后**立即删除该用户全部会话**（不是下次拦截）；停用后其权限缓存立即失效（版本号 `INCR`）；写操作日志 `business_type=5`。

**响应 `data`**：`null`。**错误码**：`A0305`、`A0202`、`A0203`、`A0302`、`A0304`、`A0301`。

### U6 PUT `/api/system/user/{userId}/password` — 重置密码（F-25）

**请求体**：`{ "password": "NewPass1" }`（8–20，含字母+数字）

**规则**：重置后**删除该用户全部会话**；不允许重置 `admin`（`A0305`）；写操作日志 `business_type=2`（`oper_param` 中密码字段为 `***`）。

**响应 `data`**：`null`。**错误码**：`A0400`、`A0305`、`A0203`、`A0302`、`A0304`、`A0301`。

### U7 PUT `/api/system/user/{userId}/roles` — 分配角色（F-26）

**请求体**：`{ "roleIds": [5, 6] }`（**全量覆盖**，可为空数组）

**规则**：`roleIds` 必须全部属于本租户（跨租户 `A0302`）；"复活式写入"（tech-spec §12.2 规则 3）；变更后立即 `INCR` 该用户权限版本 + 数据范围版本（**无需重新登录，≤5 秒生效**，AC-17-3/17-4）；不允许移除 `admin` 的 `super_admin`（`A0305`）；写操作日志 `business_type=4`。

**响应 `data`**：`{ "userId": 12, "roleIds": [5,6], "boundCount": 2 }`。**错误码**：`A0302`、`A0305`、`A0203`、`A0304`、`A0301`。

### U8 DELETE `/api/system/user/{userId}` — 逻辑删除用户（F-27）

**前置条件**：用户 `status='1'`（已停用）；非 `admin`；非自己。

**规则**：同步逻辑删除 `sys_user_role` 关联、删除该用户全部会话、`username` 改写后缀（C-02）；写操作日志 `business_type=3`。

**响应 `data`**：`null`。**错误码**：`A0202`（未停用/删除自己）、`A0305`、`A0203`、`A0302`、`A0304`、`A0301`。

**前端二次确认**：「删除后该用户无法登录，确认删除用户「{username}」？」

---

## 7. 角色管理（F-29~F-35）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| R1 | GET | `/api/system/role/page` | `system:role:list` | F-29 |
| R2 | GET | `/api/system/role/options` | `system:role:list` | F-22/F-26 辅助 |
| R3 | GET | `/api/system/role/{roleId}` | `system:role:list` | F-31 回显 |
| R4 | POST | `/api/system/role` | `system:role:add` | F-30 |
| R5 | PUT | `/api/system/role` | `system:role:edit` | F-31 |
| R6 | PUT | `/api/system/role/status` | `system:role:status` | F-35 |
| R7 | DELETE | `/api/system/role/{roleId}` | `system:role:remove` | F-32 |
| R8 | GET | `/api/system/role/{roleId}/menus` | `system:role:assignMenu` | F-33 回显 |
| R9 | PUT | `/api/system/role/{roleId}/menus` | `system:role:assignMenu` | F-33 |
| R10 | GET | `/api/system/role/{roleId}/data-scope` | `system:role:dataScope` | F-34 回显 |
| R11 | PUT | `/api/system/role/{roleId}/data-scope` | `system:role:dataScope` | F-34 |

### R1 GET `/api/system/role/page` — 角色分页查询（F-29）

**Query**：`roleName`(模糊)、`roleKey`(模糊)、`status` + 分页参数。

**响应 `list[]`**：`roleId`、`roleName`、`roleKey`、`roleSort`、`dataScope`、`status`、`userCount`、`isTemplate`(boolean，`tenant_id=0` 时为 true)、`createTime`。

**规则**：强制 `tenant_id=currentTenantId`；平台管理员在平台上下文可看到模板角色（`tenant_id=0`）并标注"模板"。

**错误码**：`A0301`、`A0210`。

### R2 GET `/api/system/role/options` — 角色下拉

**响应 `data`**：`[{roleId, roleName, roleKey, status, dataScope}]`（本租户 `status='0'` 且 `del_flag='0'`）。

**错误码**：`A0301`。

### R3 GET `/api/system/role/{roleId}` — 角色详情

**响应 `data`**：`roleId`、`roleName`、`roleKey`、`roleSort`、`dataScope`、`status`、`remark`、`isTemplate`、`createTime`、`updateTime`。

**错误码**：`A0203`、`A0302`、`A0301`。

### R4 POST `/api/system/role` — 新增角色（F-30）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 / 文案 |
|---|---|---|---|---|
| `roleName` | string | 是 | 2–30，租户内唯一 | `A0201`（角色名称已存在，请更换后重试） |
| `roleKey` | string | 是 | 2–100，`^[a-z][a-z0-9_]{1,99}$`，租户内唯一；`super_admin` 仅限 `tenant_id=0` | `A0201` / `A0200`（角色标识需为小写字母开头的字母、数字或下划线） |
| `roleSort` | int | 是 | ≥0，默认 0 | `A0200` |
| `status` | string | 是 | `0`/`1`，默认 `0` | `A0200` |
| `remark` | string | 否 | ≤500 | `A0200` |

**规则**：`dataScope` 新增时**固定为 `5`**（仅本人），需通过 R11 单独设置；新增后无任何菜单授权；写操作日志 `business_type=1`。

**响应 `data`**：`{ "roleId": 505 }`。**错误码**：`A0201`、`A0200`、`A0301`。

### R5 PUT `/api/system/role` — 编辑角色（F-31）

**请求体**：`roleId`(必填) + `roleName`、`roleKey`、`roleSort`、`remark`。

**规则**：`super_admin` 不可编辑 `roleKey`/`dataScope`/`status`（`A0305`）；修改 `roleKey` 后失效该角色下所有用户权限缓存；写操作日志 `business_type=2`。

**响应 `data`**：`null`。**错误码**：`A0305`、`A0201`、`A0203`、`A0200`、`A0301`。

### R6 PUT `/api/system/role/status` — 启用/停用角色（F-35，P1）

**请求体**：`{ "roleId": 505, "status": "1" }`

**规则**：停用后该角色的菜单权限与数据范围**立即失效**（版本号 `INCR`），绑定用户下次请求按剩余角色计算；`super_admin` 不可停用（`A0305`）；写操作日志 `business_type=5`。

**响应 `data`**：`null`。**错误码**：`A0305`、`A0203`、`A0202`、`A0301`。

### R7 DELETE `/api/system/role/{roleId}` — 删除角色（F-32）

**规则**：`super_admin` 不可删除（`A0305`）；**允许**删除有绑定用户的角色 → 同事务逻辑删除 `sys_user_role`/`sys_role_menu`/`sys_role_dept`，并立即 `INCR` 所有受影响用户的权限版本（**≤5 秒生效**，AC-19-2）；`role_key`/`role_name` 改写后缀（C-02）；写操作日志 `business_type=3`。

**响应 `data`**：`{ "roleId": 505, "affectedUserCount": 3 }`。

**错误码**：`A0305`、`A0203`、`A0302`、`A0301`。

**前端二次确认**：「该角色已分配给 {N} 个用户，删除后这些用户将立即失去该角色的菜单与数据权限，确认删除？」

### R8 GET `/api/system/role/{roleId}/menus` — 角色已授权菜单（F-33 回显）

**响应 `data`**：`{ "roleId": 505, "menuIds": [1000, 1200, 1201] }`（仅 `del_flag=0` 的授权）

**错误码**：`A0203`、`A0301`。

### R9 PUT `/api/system/role/{roleId}/menus` — 角色菜单与按钮授权（F-33）

**请求体**：`{ "menuIds": [1200, 1201, 1202] }`（**全量覆盖**，含 `M`/`C`/`F`，可为空数组）

**规则**：
1. 所有 `menuId` 必须属于当前租户（跨租户 `A0302`）；
2. **自动补齐祖先链**（AC-20-1：提交 `[1200]` → 实际保存 `1200` + `1000`）；
3. "复活式写入"（tech-spec §12.2 规则 3）；
4. 保存后立即 `INCR` 该角色下所有用户的权限版本（≤5 秒生效）；
5. `super_admin` 不可改授权（`A0305`）；写操作日志 `business_type=4`。

**响应 `data`**：`{ "roleId": 505, "savedMenuIds": [1000,1200,1201,1202], "affectedUserCount": 3 }`。

**错误码**：`A0302`、`A0305`、`A0203`、`A0301`。

### R10 GET `/api/system/role/{roleId}/data-scope` — 读取数据范围（F-34 回显）

**响应 `data`**：`{ "roleId": 505, "dataScope": "2", "deptIds": [1002, 1004] }`

**错误码**：`A0203`、`A0301`。

### R11 PUT `/api/system/role/{roleId}/data-scope` — 设置数据范围（F-34）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 / 文案 |
|---|---|---|---|---|
| `dataScope` | string | 是 | `1`/`2`/`3`/`4`/`5` | `A0200`（数据范围取值非法，仅支持 1–5） |
| `deptIds` | long[] | 条件必填 | `dataScope='2'` 时必填且 ≥1 个，且全部属于本租户 | `A0200`（选择"自定义部门"时必须至少选择一个部门）/ `A0302` |

**规则**：`dataScope≠'2'` 时服务端**清空**该角色 `sys_role_dept`（AC-21-5）；保存后立即 `INCR` 该角色下所有用户的数据范围版本；`super_admin` 不可改（`A0305`）；写操作日志 `business_type=4`。

**响应 `data`**：`{ "roleId": 505, "dataScope": "2", "deptIds": [1002,1004], "affectedUserCount": 3 }`。

**错误码**：`A0200`、`A0302`、`A0305`、`A0203`、`A0301`。

---

## 8. 菜单管理（F-36~F-39）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| M1 | GET | `/api/system/menu/tree` | `system:menu:list` | F-36 |
| M2 | GET | `/api/system/menu/{menuId}` | `system:menu:list` | F-37/F-38 回显 |
| M3 | POST | `/api/system/menu` | `system:menu:add` | F-37 |
| M4 | PUT | `/api/system/menu` | `system:menu:edit` | F-38 |
| M5 | DELETE | `/api/system/menu/{menuId}` | `system:menu:remove` | F-39 |

### M1 GET `/api/system/menu/tree` — 菜单树查询（F-36）

**Query**：`menuName`(模糊)、`status`(可选)

**响应 `data`**：`MenuNode[]` — `tenantId`、`menuId`、`parentId`、`menuName`、`menuType`(`M`/`C`/`F`)、`path`、`component`、`perms`、`icon`、`orderNum`、`visible`、`status`、`children`。

> **`tenantId`（v1.2 依 Lead 追加）**：每个节点都返回其所属 `tenantId`。平台上下文（`currentTenantId=0`）下查到的节点 `tenantId=0` 表示**平台模板节点**，前端据此隐藏"删除/编辑"按钮（模板节点受 `A0305` 保护）；租户上下文下节点 `tenantId` 恒等于当前租户。前端**不得**仅靠 `A0305` 兜底来决定按钮可见性。

**规则**：返回本租户完整树（**含 `F` 按钮节点**，AC-F36-1：**63** 个节点、4 个根节点 1000/1700/1800/1900）；过滤时返回命中节点及祖先链；平台管理员在平台上下文查看 `tenant_id=0` 模板树。

**错误码**：`A0301`。

### M2 GET `/api/system/menu/{menuId}` — 菜单详情

**响应 `data`**：同 M1 单节点（无 `children`）。

**错误码**：`A0203`、`A0302`、`A0301`。

### M3 POST `/api/system/menu` — 新增菜单（F-37）

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 / 文案 |
|---|---|---|---|---|
| `parentId` | long | 是 | `0` 或本租户 `M`/`C` 类型菜单（`F` 不能有子节点） | `A0203` / `A0200` |
| `menuName` | string | 是 | 1–50，同父级唯一 | `A0201`（同级菜单名称已存在，请更换后重试） |
| `menuType` | string | 是 | `M`/`C`/`F` | `A0200` |
| `path` | string | 条件必填 | `M`/`C` 必填，≤200；`M` 以 `/` 开头；`F` 禁止 | `A0200`（目录/菜单必须填写路由地址） |
| `component` | string | 条件必填 | `C` 必填，≤255；`M`/`F` 禁止 | `A0200`（菜单必须填写组件路径） |
| `perms` | string | 条件必填 | `C`/`F` 必填，≤100，`^[a-z][a-z0-9]*:[a-z][a-z0-9]*:[a-zA-Z][a-zA-Z0-9]*$`，**租户内唯一** | `A0200`（权限码格式需为 模块:对象:动作）/ `A0201`（权限码已存在） |
| `icon` | string | 否 | ≤100 | `A0200` |
| `orderNum` | int | 是 | ≥0 | `A0200` |
| `visible` | string | 是 | `0`/`1`，默认 `0` | `A0200` |
| `status` | string | 是 | `0`/`1`，默认 `0` | `A0200` |

**响应 `data`**：`{ "menuId": 1208 }`。**错误码**：`A0201`、`A0200`、`A0203`、`A0302`、`A0301`。

### M4 PUT `/api/system/menu` — 编辑菜单（F-38）

**请求体**：`menuId`(必填) + 同 M3 可改字段。

**规则**：`menuType` 变更时若存在子节点 → `A0204`（`msg` 含"存在子节点"）；`parentId` 不能为自身或子孙（`A0200`）；`perms` 变更后立即 `INCR` 所有引用该权限码用户的权限版本（≤5 秒生效）；`tenant_id=0` 模板菜单在平台上下文可编辑（影响未来新租户，见 tech-spec §12.1）；写操作日志 `business_type=2`。

**响应 `data`**：`null`。**错误码**：`A0204`、`A0201`、`A0200`、`A0203`、`A0301`。

### M5 DELETE `/api/system/menu/{menuId}` — 删除菜单（F-39）

**规则**：有子节点 → `A0204`（该菜单下存在子节点）；被角色引用时**允许删除**，同步逻辑删除 `sys_role_menu` 并失效相关用户权限缓存；`tenant_id=0` 模板菜单在平台上下文不可删除（`A0305`）；`menu_name` 改写后缀（C-02）；写操作日志 `business_type=3`。

**响应 `data`**：`{ "menuId": 1208, "affectedUserCount": 2 }`。**错误码**：`A0204`、`A0305`、`A0203`、`A0301`。

---

## 9. 监控（在线会话与审计日志，F-13、F-14、F-52）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| O1 | GET | `/api/monitor/session/page` | `monitor:session:list` | F-13 |
| O2 | DELETE | `/api/monitor/session/{sessionKey}` | `monitor:session:forceLogout` | F-14 |
| O3 | GET | `/api/monitor/login-log/page` | `monitor:loginlog:list` | F-52（登录日志） |
| O4 | GET | `/api/monitor/oper-log/page` | `monitor:operlog:list` | F-52（操作日志） |

### O1 GET `/api/monitor/session/page` — 在线会话查询（F-13）

**Query**：`username`(模糊)、分页参数。

**响应 `data`**（分页结构）

| 字段 | 类型 | 说明 |
|---|---|---|
| `sessionId` | string | **脱敏**：前 8 位 + `****`（展示用） |
| `sessionKey` | string | **完整 sessionId**，仅当当前用户拥有 `monitor:session:forceLogout` 时非空，否则 `null`（tech-spec §15 D-G2-05） |
| `username` / `nickname` | string | — |
| `tenantCode` | string | 平台上下文返回 |
| `loginIp` | string | — |
| `loginTime` / `lastAccessTime` | string | — |
| `expireSeconds` | int | 剩余 TTL |
| `current` | boolean | 是否为当前请求的会话 |
| `truncated` | boolean | 平台上下文扫描超 1000 键时为 `true`（tech-spec R-G2-05） |

**规则**：租户管理员/审计员只看本租户；平台管理员在平台上下文可看全部（含 `tenantCode`）；惰性清理已过期索引项。

**错误码**：`A0301`、`A0210`、`A0110`。

### O2 DELETE `/api/monitor/session/{sessionKey}` — 强制下线（F-14）

**Path**：`sessionKey` = 完整 `sessionId`

**规则**：
1. 只能下线**当前租户内**的会话，跨租户 → `A0302`；
2. 不允许下线自己的当前会话 → `A0202`；
3. 会话不存在/已过期 → `A0203`；
4. 删除会话键 + 移出索引 + 写墓碑（被下线者下次请求 `401 A0232`）+ 写操作日志 `business_type=6`。

**响应 `data`**：`{ "sessionKey": "550e8400-...", "username": "a_dev" }`。

**错误码**：`A0302`、`A0202`、`A0203`、`A0301`、`A0110`。

**前端二次确认**：「确认强制下线用户「{username}」的会话？该用户需重新登录。」

### O3 GET `/api/monitor/login-log/page` — 登录日志查询（F-52）

**Query**

| 参数 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `username` | string | 否 | 模糊 | — |
| `status` | string | 否 | `0`/`1` | `A0200` |
| `ipaddr` | string | 否 | 精确/前缀 | — |
| `beginTime` | string | 否 | `yyyy-MM-dd HH:mm:ss`；默认最近 7 天 | `A0200` |
| `endTime` | string | 否 | 同上；**跨度 ≤ 90 天** | `A0200`（msg 含时间跨度提示） |
| 分页 | — | — | — | `A0210` |

**响应 `list[]`**：`infoId`、`tenantId`、`tenantCode`(平台上下文)、`username`、`ipaddr`、`loginLocation`、`browser`、`os`、`status`、`msg`、`loginTime`。

**规则**：强制 `tenant_id=currentTenantId`；平台上下文可看全部；只读，无修改/删除入口。

**错误码**：`A0301`、`A0200`、`A0210`。

### O4 GET `/api/monitor/oper-log/page` — 操作日志查询（F-52）

**Query**：`title`(模糊)、`operName`(模糊)、`businessType`(`0`–`6`)、`status`(`0`/`1`)、`beginTime`/`endTime`（同 O3 约束）+ 分页。

**响应 `list[]`**：`operId`、`tenantId`、`tenantCode`(平台上下文)、`title`、`businessType`、`method`、`requestMethod`、`operName`、`deptName`、`operUrl`、`operIp`、`operParam`、`jsonResult`、`status`、`errorMsg`、`costTime`、`operTime`。

**错误码**：`A0301`、`A0200`、`A0210`。

---

## 10. 数据字典（F-64，P2）

> **表结构待 Lead 裁决**（tech-spec §15 D-G2-04）：`data-dictionary.md` 未定义字典表，本次 DDL 约束为 10 张 `sys_` 表。本节先定接口契约，G3 按裁决结果补表（建议 `sys_dict_type` + `sys_dict_data` 两张，含 `tenant_id` 与 5 个审计字段）。

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| C1 | GET | `/api/system/dict/type/page` | `system:dict:list` | F-64 |
| C2 | POST | `/api/system/dict/type` | `system:dict:add` | F-64 |
| C3 | PUT | `/api/system/dict/type` | `system:dict:edit` | F-64 |
| C4 | DELETE | `/api/system/dict/type/{dictTypeId}` | `system:dict:remove` | F-64 |
| C5 | GET | `/api/system/dict/data/list` | `system:dict:list` | F-64（前端下拉） |
| C6 | POST | `/api/system/dict/data` | `system:dict:add` | F-64 |
| C7 | PUT | `/api/system/dict/data` | `system:dict:edit` | F-64 |
| C8 | DELETE | `/api/system/dict/data/{dictDataId}` | `system:dict:remove` | F-64 |
| C9 | GET | `/api/system/dict/data/page` | `system:dict:list` | F-64（**v1.3 新增**：字典项分页） |

### C1 GET `/api/system/dict/type/page` — 字典类型分页

**Query**：`dictType`(模糊)、`dictName`(模糊)、`status` + 分页。

**响应 `list[]`**：`dictTypeId`、`dictType`、`dictName`、`status`、`remark`、`createTime`。

**错误码**：`A0301`、`A0210`、`A0110`（表未建时）。

### C2/C3/C4 字典类型增改删

**请求体（C2）**：`dictType`(必填，≤100，租户内唯一，`^[a-z][a-z0-9_]*$`)、`dictName`(必填，2–100)、`status`(`0`/`1`，默认 `0`)、`remark`(≤500)。
**请求体（C3）**：`dictTypeId`(必填) + 同上可改字段（`dictType` 不可改 → `A0205`）。
**C4**：删除时若存在字典项 → `A0204`（存在关联数据，无法删除：该字典下仍有字典项）。

**错误码**：`A0201`、`A0200`、`A0205`、`A0204`、`A0203`、`A0301`。

### C5 GET `/api/system/dict/data/list` — 字典项列表（前端下拉）

**Query**：`dictType`(必填)

**响应 `data`**：`[{dictDataId, dictType, dictLabel, dictValue, sort, status}]`（仅 `status='0'`，按 `sort` 升序）

**错误码**：`A0200`、`A0301`。

### C6/C7/C8 字典项增改删

**请求体（C6）**：`dictType`(必填，须存在)、`dictLabel`(必填，≤100)、`dictValue`(必填，≤100，同类型内唯一)、`sort`(int ≥0，默认 0)、`status`(`0`/`1`，默认 `0`)。
**请求体（C7）**：`dictDataId`(必填) + 同上可改字段。
**C8**：逻辑删除。

**错误码**：`A0201`、`A0200`、`A0203`、`A0301`。

### C9 GET `/api/system/dict/data/page` — 字典项分页查询（F-64，**v1.3 新增**）

> 新增原因：C5 只返回 `status='0'` 且不分页，前端无法编辑/启用**已停用**的字典项。C9 补齐"管理视角"的分页查询，C5 继续作为"下拉视角"的轻量接口保留。

**Query**

| 参数 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `dictType` | string | **是** | 字典类型编码，≤100 | `A0200`（字典类型不能为空） |
| `dictLabel` | string | 否 | 模糊匹配，≤100 | — |
| `status` | string | 否 | `0`/`1`（精确） | `A0200` |
| `pageNum` / `pageSize` / `orderBy` / `orderDirection` | — | 否 | 见 §1.3（白名单不含字典字段，排序回落 `create_time desc`） | `A0210` |

**响应 `data`**（分页结构）：`list[]` 含 `dictDataId`、`tenantId`、`dictType`、`dictLabel`、`dictValue`、`sort`、`status`、`remark`、`createTime`、`updateTime`。

**规则**：强制 `tenant_id = currentTenantId`；`status` 不传时**返回全部状态**（含停用），供管理页编辑与启停；按 `sort` 升序、`dict_data_id` 升序。

**错误码**：`A0200`、`A0210`、`A0301`、`A0110`（字典表未建时）。

---

## 10A. 系统设置（G3 扩展）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| SS1 | GET | `/api/system/settings` | **无**（需登录） | 租户品牌 / 锁屏策略读 |
| SS2 | PUT | `/api/system/settings` | `system:settings:edit` | 租户品牌 / 锁屏策略写 |

**SS1**：按当前操作租户读取 `ext_json.config` 中的 `systemSettings`（Logo、名称、锁屏等）。  
**SS2**：保存并回显最新配置；`@OperLog` 记录变更。

**错误码**：`A0230`、`A0303`、`A0301`、`A0200`。

---

## 10B. 文件管理与对象存储配置（G3 扩展）

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| OS1 | GET | `/api/system/oss/page` | `system:oss:list` | 文件分页 |
| OS2 | POST | `/api/system/oss/upload` | `system:oss:upload` | 上传（`multipart`，`kind=file\|image`） |
| OS3 | GET | `/api/system/oss/{ossId}/download` | `system:oss:download` | 下载（`Content-Disposition` 附件） |
| OS4 | DELETE | `/api/system/oss/{ossId}` | `system:oss:remove` | 删除单条 |
| OS5 | POST | `/api/system/oss/batch-remove` | `system:oss:remove` | 批量删除 |
| OK1 | GET | `/api/system/oss/config/page` | `system:oss:config:list` | 存储配置分页 |
| OK2 | GET | `/api/system/oss/config/{configId}` | `system:oss:config:query` | 配置详情（密钥脱敏） |
| OK3 | POST | `/api/system/oss/config` | `system:oss:config:add` | 新增配置 |
| OK4 | PUT | `/api/system/oss/config` | `system:oss:config:edit` | 修改配置 |
| OK5 | DELETE | `/api/system/oss/config/{configId}` | `system:oss:config:remove` | 删除配置 |
| OK6 | POST | `/api/system/oss/config/{configId}/test` | `system:oss:config:test` | 连通性测试 |
| OK7 | POST | `/api/system/oss/config/{configId}/create-bucket` | `system:oss:config:createBucket` | 创建存储桶（S3 兼容） |

**约定**：租户级隔离；上传走当前租户默认 `sys_oss_config`；表结构见 `db-schema.sql` 的 `sys_oss` / `sys_oss_config`。

**错误码**：`A0301`、`A0200`、`A0203`、`A0204`、`A0110`（存储不可用）。

---

## 11. 接入示例：商品（F-63）

> 该模块**零改动权限内核**，仅依赖 framework；用于证明"新增 1 模块 + 1 张表即获得租户隔离、按钮权限、数据范围、读写分离"（AC-35-1~35-5）。

| 编号 | 方法 | 路径 | 权限码 | 关联功能 |
|---|---|---|---|---|
| X1 | GET | `/api/demo/product/page` | `demo:product:list` | F-63 |
| X2 | GET | `/api/demo/product/{productId}` | `demo:product:list` | F-63 |
| X3 | POST | `/api/demo/product` | `demo:product:add` | F-63 |
| X4 | PUT | `/api/demo/product` | `demo:product:edit` | F-63 |
| X5 | DELETE | `/api/demo/product/{productId}` | `demo:product:remove` | F-63 |

### X1 GET `/api/demo/product/page` — 商品分页（F-63，数据范围演示）

**Query**：`productCode`(模糊)、`productName`(模糊)、`status` + 分页。

**响应 `list[]`**：`productId`、`productCode`、`productName`、`deptId`、`deptName`、`price`、`stock`、`status`、`createBy`、`createTime`。

**规则**：自动获得租户隔离（`tenant_id` 注入）+ 数据范围过滤（`@DataScope(deptColumn="dept_id", userColumn="create_by")`）→ `data_scope=5` 用户只看到自己创建的（AC-25-1）；列表静默过滤。

> **数据权限字段口径（D-QA-05 定稿）**：`demo_product` 上
> **`dept_id` 只用于 `data_scope` 2/3/4**（部门维度），**`create_by` 只用于 `data_scope=5`**（仅本人维度），
> 两者**不互推**——有 `dept_id` 不等于能按"本人"过滤，有 `create_by` 也不等于能按部门过滤。
> 若某业务表缺少其中一列，则该表不支持对应维度（`@DataScope` 的 `deptColumn=""` 表示不支持部门维度，
> 此时含部门维度的角色会退化为 `1=2` 空集，并记 WARN）。

**错误码**：`A0301`、`A0210`、`A0110`（独立库未配置）。

### X2 GET `/api/demo/product/{productId}` — 商品详情

**规则**：数据范围外 → `403 A0304`（AC-25-2）；跨租户 → `403 A0302`。

**响应 `data`**：同 X1 单条。**错误码**：`A0203`、`A0302`、`A0304`、`A0301`。

### X3 POST `/api/demo/product` — 新增商品

**请求体**

| 字段 | 类型 | 必填 | 校验 | 失败码 |
|---|---|---|---|---|
| `productCode` | string | 是 | 3–30，租户内唯一 | `A0200` / `A0201` |
| `productName` | string | 是 | 2–100 | `A0200` |
| `deptId` | long | 否 | 本租户部门 | `A0302` / `A0203` |
| `price` | decimal | 是 | ≥0，两位小数 | `A0200` |
| `stock` | int | 是 | ≥0 | `A0200` |
| `status` | string | 是 | `0`/`1`，默认 `0` | `A0200` |
| `remark` | string | 否 | ≤500 | `A0200` |

**响应 `data`**：`{ "productId": 1001 }`。**错误码**：`A0201`、`A0200`、`A0302`、`A0301`、`A0110`。

### X4 PUT `/api/demo/product` — 编辑商品

**规则**：先查后写（数据范围外 → `A0304`，AC-25-3）；`productCode` 不可改（`A0205`）。

**错误码**：`A0205`、`A0203`、`A0302`、`A0304`、`A0201`、`A0301`。

### X5 DELETE `/api/demo/product/{productId}` — 删除商品

**规则**：数据范围外 → `A0304`（AC-25-4）；逻辑删除 + `product_code` 改写后缀。

**错误码**：`A0203`、`A0302`、`A0304`、`A0301`。

---

## 12. 功能 → 接口覆盖矩阵（64 个功能逐条核对）

| 功能 | 接口 | 功能 | 接口 |
|---|---|---|---|
| F-01 租户分页 | T1 | F-33 角色菜单授权 | R8/R9 |
| F-02 新增租户 | T4 | F-34 角色数据范围 | R10/R11 |
| F-03 编辑租户 | T5 | F-35 角色启停 | R6 |
| F-04 租户启停 | T6 | F-36 菜单树查询 | M1 |
| F-05 租户删除 | T7 | F-37 新增菜单 | M3 |
| F-06 租户参数配置 | T8/T9 | F-38 编辑菜单 | M4 |
| F-07 跨租户切换 | A7/A8/T2 | F-39 删除菜单 | M5 |
| F-08 租户详情 | T3 | F-40 动态路由下发 | A5/A6 |
| F-09 图形验证码 | A1 | F-41 按钮级权限控制 | A6 + 前端（§2.3） |
| F-10 账号密码登录 | A2 | F-42 数据范围自动注入 | 全列表/详情接口（框架层） |
| F-11 会话续期与过期 | A4 + 拦截器（框架层） | F-43 声明式数据范围注解 | 框架层（`@DataScope`） |
| F-12 登出 | A3 | F-44 多角色数据范围合并 | 框架层（`DataScopeService`） |
| F-13 在线会话查询 | O1 | F-45 共享库租户行级隔离 | 框架层（租户拦截器） |
| F-14 强制下线 | O2 | F-46 主从读写分离 | 框架层（`RwRoutingDataSource`） |
| F-15 登录失败锁定 | A2（内置） | F-47 模块独立库 | 框架层（`@DS`） |
| F-16 修改本人密码 | P3 | F-48 三形态组合 | 框架层（profile） |
| F-17 个人资料维护 | P1/P2 | F-49 租户上下文传递 | 框架层（`TenantContext`） |
| F-18 部门树查询 | D1 | F-50 登录日志记录 | 框架层（异步） |
| F-19 部门新增与编辑 | D3/D4/D2 | F-51 操作日志记录 | 框架层（`@OperLog`） |
| F-20 部门删除 | D5 | F-52 审计日志查询 | O3/O4 |
| F-21 用户分页 | U1 | F-53 登录页 | A1/A2 + 前端 |
| F-22 新增用户 | U3 | F-54 动态菜单与路由 | A4/A5/A6 + 前端 |
| F-23 编辑用户 | U4 | F-55 核心管理页 | 前端（依赖 T/D/U/R/M 接口） |
| F-24 用户启停 | U5 | F-56 统一请求封装与 401/403 | §1.2/§1.6 + 前端 |
| F-25 重置密码 | U6 | F-57 统一响应体/错误码/分页 | §1.2/§1.3/§1.6 |
| F-26 用户角色分配 | U7 | F-58 全局异常与参数校验 | §1.6 + tech-spec §9.3 |
| F-27 用户删除 | U8 | F-59 OpenAPI 文档 | `/v3/api-docs`、`/swagger-ui/index.html` |
| F-28 用户详情 | U2 | F-60 多环境 profile | 部署配置（tech-spec §14） |
| F-29 角色分页 | R1 | F-61 数据库初始化脚本 | `db-schema.sql` + `seed-data.sql` |
| F-30 新增角色 | R4 | F-62 启动期租户字段校验 | tech-spec §10（无接口） |
| F-31 编辑角色 | R5/R3 | F-63 接入示例模块 | X1~X5 |
| F-32 角色删除 | R7 | F-64 数据字典 | C1~C8 |

**覆盖统计**：64 / 64 = 100%（0 遗漏）；权限码引用 45 个中的 45 个（0 新增、0 遗漏）。

---

## 13. 完整 JSON 示例（6 组）

### 13.1 登录请求 / 响应（A2）

**请求**

```http
POST /api/auth/login
Content-Type: application/json
```

```json
{
  "tenantCode": "tenantA",
  "username": "a_admin",
  "password": "Admin@123",
  "captchaKey": "3f2504e0-4f89-11d3-9a0c-0305e82c3301",
  "captchaCode": "K7M2"
}
```

**响应（成功）**

```http
HTTP/1.1 200 OK
Content-Type: application/json;charset=UTF-8
X-Session-Id: 550e8400-e29b-41d4-a716-446655440000
X-Trace-Id: 8f1c2a3e-7b41-4c8d-9f00-1a2b3c4d5e6f
```

```json
{
  "code": "00000",
  "msg": "success",
  "data": {
    "sessionId": "550e8400-e29b-41d4-a716-446655440000",
    "userId": 10,
    "username": "a_admin",
    "nickname": "租户A管理员",
    "tenantId": 1,
    "tenantCode": "tenantA",
    "tenantName": "租户A",
    "currentTenantId": 1,
    "isPlatformAdmin": false,
    "expireSeconds": 1800
  },
  "traceId": "8f1c2a3e-7b41-4c8d-9f00-1a2b3c4d5e6f"
}
```

**响应（密码错误）**

```http
HTTP/1.1 400 Bad Request
```

```json
{
  "code": "A0233",
  "msg": "账号或密码错误",
  "data": null,
  "traceId": "b2d4f6a8-1c3e-4a5b-8c7d-9e0f1a2b3c4d"
}
```

### 13.2 分页响应（U1 用户列表）

```http
GET /api/system/user/page?pageNum=1&pageSize=10&username=a_&status=0
Authorization: Session 550e8400-e29b-41d4-a716-446655440000
```

```json
{
  "code": "00000",
  "msg": "success",
  "data": {
    "total": 3,
    "pageNum": 1,
    "pageSize": 10,
    "list": [
      {
        "userId": 10,
        "username": "a_admin",
        "nickname": "租户A管理员",
        "deptName": "总部",
        "roleNames": ["租户管理员"],
        "phone": "13800000001",
        "status": "0",
        "tenantCode": null,
        "createTime": "2026-12-09 10:00:00"
      },
      {
        "userId": 11,
        "username": "a_mgr",
        "nickname": "市场部经理",
        "deptName": "市场部",
        "roleNames": ["运营"],
        "phone": "13800000002",
        "status": "0",
        "tenantCode": null,
        "createTime": "2026-12-09 10:05:00"
      },
      {
        "userId": 12,
        "username": "a_dev",
        "nickname": "前端开发",
        "deptName": "前端组",
        "roleNames": ["普通用户"],
        "phone": null,
        "status": "0",
        "tenantCode": null,
        "createTime": "2026-12-09 10:06:00"
      }
    ]
  },
  "traceId": "c3e5a7b9-2d4f-4b6c-9d8e-0f1a2b3c4d5e"
}
```

### 13.3 新增租户（T4）

**请求**

```http
POST /api/system/tenant
Authorization: Session 9a8b7c6d-5e4f-3a2b-1c0d-9e8f7a6b5c4d
Content-Type: application/json
```

```json
{
  "tenantCode": "tenantC",
  "tenantName": "租户C",
  "contactPerson": "张三",
  "contactPhone": "13800000003",
  "contactEmail": "zhangsan@example.com",
  "status": "0",
  "remark": "华东区试点租户"
}
```

**响应**

```json
{
  "code": "00000",
  "msg": "success",
  "data": {
    "tenantId": 3,
    "menuCopyCount": 63,
    "roleCopyCount": 3,
    "roleMenuCopyCount": 65
  },
  "traceId": "d4f6b8a0-3e5a-4c7d-8e9f-1a2b3c4d5e6f"
}
```

### 13.4 角色授权（R9）与数据范围（R11）

**请求 R9（角色菜单与按钮授权）**

```http
PUT /api/system/role/505/menus
Authorization: Session 550e8400-e29b-41d4-a716-446655440000
Content-Type: application/json
```

```json
{
  "menuIds": [1200, 1201, 1202, 1203, 1204, 1205, 1206, 1207]
}
```

**响应 R9**

```json
{
  "code": "00000",
  "msg": "success",
  "data": {
    "roleId": 505,
    "savedMenuIds": [1000, 1200, 1201, 1202, 1203, 1204, 1205, 1206, 1207],
    "affectedUserCount": 3
  },
  "traceId": "e5a7c9b1-4f6b-4d8e-9f0a-2b3c4d5e6f70"
}
```

> 注意 `savedMenuIds` 自动补齐了祖先 `1000`（F-33 规则 3、AC-20-1）。

**请求 R11（角色数据范围）**

```http
PUT /api/system/role/505/data-scope
Authorization: Session 550e8400-e29b-41d4-a716-446655440000
Content-Type: application/json
```

```json
{
  "dataScope": "2",
  "deptIds": [1002, 1004]
}
```

**响应 R11**

```json
{
  "code": "00000",
  "msg": "success",
  "data": {
    "roleId": 505,
    "dataScope": "2",
    "deptIds": [1002, 1004],
    "affectedUserCount": 3
  },
  "traceId": "f6b8d0c2-5a7c-4e9f-8a1b-3c4d5e6f7081"
}
```

### 13.5 动态路由树（A5）

```http
GET /api/auth/routers
Authorization: Session 550e8400-e29b-41d4-a716-446655440000
```

```json
{
  "code": "00000",
  "msg": "success",
  "data": [
    {
      "menuId": 1000,
      "parentId": 0,
      "name": "System",
      "path": "/system",
      "component": null,
      "meta": { "title": "系统管理", "icon": "Setting", "hidden": false, "orderNum": 1 },
      "children": [
        {
          "menuId": 1200,
          "parentId": 1000,
          "name": "User",
          "path": "user",
          "component": "system/user/index",
          "meta": { "title": "用户管理", "icon": "User", "hidden": false, "orderNum": 2 },
          "children": []
        },
        {
          "menuId": 1300,
          "parentId": 1000,
          "name": "Role",
          "path": "role",
          "component": "system/role/index",
          "meta": { "title": "角色管理", "icon": "UserFilled", "hidden": false, "orderNum": 3 },
          "children": []
        }
      ]
    },
    {
      "menuId": 1700,
      "parentId": 0,
      "name": "Monitor",
      "path": "/monitor",
      "component": null,
      "meta": { "title": "系统监控", "icon": "Monitor", "hidden": false, "orderNum": 2 },
      "children": [
        {
          "menuId": 1710,
          "parentId": 1700,
          "name": "Session",
          "path": "session",
          "component": "monitor/session/index",
          "meta": { "title": "在线会话", "icon": "Connection", "hidden": false, "orderNum": 1 },
          "children": []
        }
      ]
    },
    {
      "menuId": 1800,
      "parentId": 0,
      "name": "Profile",
      "path": "profile",
      "component": "system/profile/index",
      "meta": { "title": "个人中心", "icon": "User", "hidden": true, "orderNum": 9 },
      "children": []
    }
  ],
  "traceId": "a7c9e1d3-6b8d-4f0a-9b2c-4d5e6f708192"
}
```

> 返回结果**不含任何 `menuType="F"` 节点**（AC-23-1）；`1800`（`visible=1`）**仍在**结果中（AC-23-5），由前端按 `meta.hidden` 决定是否渲染侧边栏。

### 13.6 错误响应（跨租户越权 A0302 + 参数校验 A0200）

**跨租户越权**

```http
GET /api/system/user/201
Authorization: Session 550e8400-e29b-41d4-a716-446655440000   （会话 tenantId=1，目标 userId=201 属 tenantId=2）
```

```http
HTTP/1.1 403 Forbidden
X-Trace-Id: b8d0f2e4-7c9e-4a1b-8c3d-5e6f708192a3
```

```json
{
  "code": "A0302",
  "msg": "无权访问其他租户的数据",
  "data": null,
  "traceId": "b8d0f2e4-7c9e-4a1b-8c3d-5e6f708192a3"
}
```

> 响应体**不含** `username`/`nickname`/`phone` 等任何对方租户业务字段（AC-27-1）；服务端同时产生 1 条 WARN 安全事件日志（AC-27-6）。

**参数校验失败**

```http
POST /api/system/user
```

```json
{ "username": "ab", "nickname": "张三", "password": "12345678" }
```

```http
HTTP/1.1 400 Bad Request
```

```json
{
  "code": "A0200",
  "msg": "请求参数校验失败：账号需为 3–30 位字母、数字或下划线",
  "data": null,
  "traceId": "c9e1a3f5-8d0b-4b2c-9d4e-6f708192a3b4"
}
```

> `msg` 只拼接**首个**字段错误（F-58 规则 1）；文案与 PRD 字段级需求逐字一致（G-09）。

**内置数据保护（A0305）**

```json
{
  "code": "A0305",
  "msg": "内置数据不允许该操作",
  "data": null,
  "traceId": "d0f2b4a6-9e1c-4c3d-8e5f-708192a3b4c5"
}
```

**租户停用（A0303）**

```json
{
  "code": "A0303",
  "msg": "所属租户已被停用，请联系平台管理员",
  "data": null,
  "traceId": "e1a3c5b7-0f2d-4d4e-9f6a-8192a3b4c5d6"
}
```

> 前端**不跳转登录页**，停留并提示（D-07、AC-28-2）。

---

## 14. OpenAPI 分组与文档（F-59）

| 分组 | `@Tag` | 覆盖 |
|---|---|---|
| 认证 | `01-认证` | A1~A8 |
| 个人中心 | `02-个人中心` | P1~P3 |
| 租户管理 | `03-租户管理` | T1~T9 |
| 部门管理 | `04-部门管理` | D1~D5 |
| 用户管理 | `05-用户管理` | U1~U8 |
| 角色管理 | `06-角色管理` | R1~R11 |
| 菜单管理 | `07-菜单管理` | M1~M5 |
| 数据字典 | `08-数据字典` | C1~C8 |
| 系统监控 | `09-系统监控` | O1~O4 |
| 接入示例 | `10-接入示例` | X1~X5 |

- `/v3/api-docs` 与 `/swagger-ui/index.html` 必须可访问（AC-F59-1）；
- 每个接口必须有 `summary` + 参数说明 + 权限码说明（`@Operation(description="权限码：system:user:add")`）；
- 鉴权相关接口标注会话要求（`@SecurityRequirement` 或描述中说明）；
- 生产 profile：`springdoc.api-docs.enabled=false`。

---

## 15. 变更记录

| 版本 | 日期 | 变更 | 变更人 |
|---|---|---|---|
| v1.0 | 2026-12-09 | G2 首次产出：全局约定、66 个端点、64 功能覆盖矩阵、错误码 25 个对齐、6 组完整 JSON 示例、OpenAPI 分组 | dev |
| v1.1 | 2026-12-09 | G3 回写（CR-01 / D-21）：`tenant_admin` 模板授权 36→40（增 1600~1603） | dev |
| v1.2 | 2026-12-09 | 依 Lead 前端联调反馈：① 排序白名单扩容至 9 列（`userCount`/`costTime`/`price`）；② `GET /system/menu/tree` 响应补 `tenantId` | dev |
| v1.3 | 2026-12-09 | 依 Lead 前端联调反馈：① 新增 `GET /system/dict/data/page`（C9，字典项分页，共 67 端点）；② `GET /auth/me` 补 `roleNames`、`dataScope`；③ 明确 `captchaImage` 为 base64 data URL | dev |
| v1.4 | 2026-12-16 | 工程归拢 `mt-server` + 扩展能力：① `A9 branding`；② `SS1~SS2` 系统设置；③ `OS1~OS5` / `OK1~OK7` 文件与 OSS 配置（共 **82** 端点） | dev |
