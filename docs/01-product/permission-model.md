# 权限模型（G1）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-perm-v1.0 |
| 阶段 | G1 需求 |
| 版本 | v1.0（待冻结） |
| 日期 | 2026-12-09 |
| 主责 | product |
| 上游依据 | [`../00-project/project-charter.md`](../00-project/project-charter.md)（D-01/D-03/A-04/A-05）、[`../00-project/environment-baseline.md`](../00-project/environment-baseline.md) |
| 关联文档 | [`./prd.md`](./prd.md)、[`./user-stories.md`](./user-stories.md)、[`./data-dictionary.md`](./data-dictionary.md) |

> 本文件是权限口径的唯一权威来源。`prd.md` 的功能编号、`user-stories.md` 的验收标准、`data-dictionary.md` 的字段约束都必须与本文件一致；出现冲突以本文件为准并提交 Lead 裁决。

---

## 1. 模型总览

### 1.1 实体关系

```
租户(Tenant) 1 ── n 用户(User) n ── n 角色(Role) n ── n 菜单/按钮(Menu)
                      │                        │
                      └── n 部门(Dept，树)      └── n 部门(Dept)  ← 数据权限载体
```

| 关系 | 基数 | 承载表 | 说明 |
|---|---|---|---|
| 租户—用户 | 1:n | `sys_user.tenant_id` | 用户必须且只能属于一个租户；`tenant_id=0` 为平台租户 |
| 用户—角色 | n:n | `sys_user_role` | 一个用户可绑定多个角色（PRD F-26） |
| 角色—菜单/按钮 | n:n | `sys_role_menu` | 一个角色可授权多个菜单与按钮（PRD F-33） |
| 角色—部门 | n:n | `sys_role_dept` | 仅 `data_scope=2`（自定义部门）时使用（PRD F-34） |
| 部门—部门 | 自关联树 | `sys_dept.parent_id` / `ancestors` | 部门树是数据权限的载体（PRD F-18~F-20） |

### 1.2 建模硬约束

1. **所有业务表必带 `tenant_id`**（`sys_tenant` 自身除外），且唯一索引必须以 `tenant_id` 为最左前缀，见 [`./data-dictionary.md`](./data-dictionary.md) §1.4。
2. **用户不可跨租户绑定角色**：`sys_user_role` 的 `tenant_id` 必须等于用户的 `tenant_id`，也等于角色的 `tenant_id`。
3. **菜单采用「平台模板 + 租户副本」**：内置菜单以 `tenant_id=0` 存在；租户创建时复制一份 `tenant_id=<新租户ID>` 的菜单副本（PRD F-02、F-61）。租户管理员只能改自己租户的菜单副本。
4. **角色互斥本期不做**（立项稿 §2.1 已排除），不得在需求中引入。

---

## 2. 三级隔离

| 层级 | 角色 | `tenant_id` | 数据可见范围 | 可执行操作 | 判定依据 |
|---|---|---|---|---|---|
| L1 平台级 | 平台管理员（超级管理员） | `0` | 全部租户数据；可通过租户切换按租户维度查看 | 租户 CRUD/启停、跨租户查看与运维；可进入任意租户上下文 | 用户 `tenant_id=0` 且拥有 `system:tenant:*` 权限码 |
| L2 租户级 | 租户管理员 | `>0` | 仅本租户数据（`tenant_id = 本租户`） | 本租户内部门/用户/角色/菜单副本/数据权限的 CRUD | 用户 `tenant_id>0` 且拥有对应 `system:*` 权限码 |
| L3 用户级 | 普通用户 | `>0` | 本租户数据 ∩ 角色数据范围（§5） | 仅被授权菜单与按钮 | 用户 `tenant_id>0`，仅拥有被授予的权限码 |

补充规则：

- **L1 不受租户停用限制**：平台租户（`tenant_id=0`）不可停用、不可删除；其它租户停用时，L1 仍可登录并查看该租户数据（只读查看用于运维），但不可在该租户上下文内新增业务数据。
- **L2/L3 不能"提升"到 L1**：不存在把 `tenant_id` 改为 `0` 的业务入口；`tenant_id` 不允许通过任何接口修改（新增后不可变）。
- **L1 在租户上下文中操作时按 L2 规则执行**：一旦通过租户切换选定 `tenant_id=X`，本次请求的租户归属即为 X，数据权限按 X 内角色合并计算；平台管理员在 X 内默认拥有 X 的全部菜单权限（实现方式：平台管理员默认角色 `data_scope=1` 且授权全部菜单）。

---

## 3. 权限码规范

### 3.1 命名规则

```
模块:对象:动作
```

| 段 | 取值规则 | 示例 |
|---|---|---|
| 模块 | 小写英文，功能域缩写；`system`=系统管理，`monitor`=系统监控，`demo`=接入示例 | `system`、`monitor`、`demo` |
| 对象 | 小写英文，业务对象名（单数） | `tenant`、`user`、`role`、`menu`、`dept`、`session`、`loginlog`、`operlog`、`dict`、`profile`、`product` |
| 动作 | 小写英文，动词；固定枚举见 §3.2 | `list`、`add`、`edit`、`remove`、`status`、`query`、`resetPwd`、`assignRole`、`assignMenu`、`dataScope`、`config`、`switch`、`forceLogout` |

### 3.2 动作枚举（固定，不得自造）

| 动作 | 语义 | 对应接口类型 |
|---|---|---|
| `list` | 分页/列表查询 | GET 列表 |
| `query` | 单条详情查询 | GET 详情 |
| `add` | 新增 | POST |
| `edit` | 编辑 | PUT |
| `remove` | 删除（逻辑删除） | DELETE |
| `status` | 启用/停用 | PUT |
| `resetPwd` | 重置密码 | PUT |
| `assignRole` | 分配角色 | PUT |
| `assignMenu` | 分配菜单与按钮 | PUT |
| `dataScope` | 设置数据范围 | PUT |
| `config` | 租户级参数配置 | PUT |
| `switch` | 跨租户切换 | POST |
| `forceLogout` | 强制下线 | DELETE |

### 3.3 完整权限码清单（基线 45 个，G2/G3 PRD 核心）

| # | 权限码 | 绑定菜单类型 | 说明 | 关联功能 |
|---|---|---|---|---|
| 1 | `system:tenant:list` | C | 租户分页查询 | F-01 |
| 2 | `system:tenant:query` | F | 租户详情查看 | F-08 |
| 3 | `system:tenant:add` | F | 新增租户 | F-02 |
| 4 | `system:tenant:edit` | F | 编辑租户 | F-03 |
| 5 | `system:tenant:status` | F | 租户启用/停用 | F-04 |
| 6 | `system:tenant:remove` | F | 租户逻辑删除 | F-05 |
| 7 | `system:tenant:config` | F | 租户级参数配置 | F-06 |
| 8 | `system:tenant:switch` | F | 平台管理员跨租户切换 | F-07 |
| 9 | `system:user:list` | C | 用户分页查询 | F-21 |
| 10 | `system:user:query` | F | 用户详情查看 | F-28 |
| 11 | `system:user:add` | F | 新增用户 | F-22 |
| 12 | `system:user:edit` | F | 编辑用户 | F-23 |
| 13 | `system:user:status` | F | 用户启用/停用 | F-24 |
| 14 | `system:user:resetPwd` | F | 重置用户密码 | F-25 |
| 15 | `system:user:assignRole` | F | 给用户分配角色 | F-26 |
| 16 | `system:user:remove` | F | 用户逻辑删除 | F-27 |
| 17 | `system:role:list` | C | 角色分页查询 | F-29 |
| 18 | `system:role:add` | F | 新增角色 | F-30 |
| 19 | `system:role:edit` | F | 编辑角色 | F-31 |
| 20 | `system:role:status` | F | 角色启用/停用 | F-35 |
| 21 | `system:role:remove` | F | 角色删除 | F-32 |
| 22 | `system:role:assignMenu` | F | 角色菜单与按钮授权 | F-33 |
| 23 | `system:role:dataScope` | F | 角色数据范围设置 | F-34 |
| 24 | `system:menu:list` | C | 菜单树查询 | F-36 |
| 25 | `system:menu:add` | F | 新增菜单 | F-37 |
| 26 | `system:menu:edit` | F | 编辑菜单 | F-38 |
| 27 | `system:menu:remove` | F | 删除菜单 | F-39 |
| 28 | `system:dept:list` | C | 部门树查询 | F-18 |
| 29 | `system:dept:add` | F | 新增部门 | F-19 |
| 30 | `system:dept:edit` | F | 编辑部门 | F-19 |
| 31 | `system:dept:remove` | F | 删除部门 | F-20 |
| 32 | `system:profile:query` | C | 个人中心信息查看 | F-17 |
| 33 | `system:profile:edit` | F | 个人资料修改 | F-17 |
| 34 | `system:dict:list` | C | 数据字典查询（P2） | F-64 |
| 35 | `system:dict:add` | F | 新增字典（P2） | F-64 |
| 36 | `system:dict:edit` | F | 编辑字典（P2） | F-64 |
| 37 | `system:dict:remove` | F | 删除字典（P2） | F-64 |
| 38 | `monitor:session:list` | C | 在线会话查询 | F-13 |
| 39 | `monitor:session:forceLogout` | F | 强制下线 | F-14 |
| 40 | `monitor:loginlog:list` | C | 登录日志查询 | F-52 |
| 41 | `monitor:operlog:list` | C | 操作日志查询 | F-52 |
| 42 | `demo:product:list` | C | 示例商品查询 | F-63 |
| 43 | `demo:product:add` | F | 示例商品新增 | F-63 |
| 44 | `demo:product:edit` | F | 示例商品编辑 | F-63 |
| 45 | `demo:product:remove` | F | 示例商品删除 | F-63 |

### 3.4 G3 扩展权限码（+15，与 §3.3 合计 **60**）

> 系统设置、文件/OSS 能力在交付后并入主分支；初始化菜单见 [`./data-dictionary.md`](./data-dictionary.md) §12.4（`1640`~`1666`）。**超级管理员** `/auth/perms` 返回 **60** 个去重码（`MtApplicationTests` / `AuthFlowIT` 断言以此为准）。

| # | 权限码 | 绑定菜单类型 | 说明 | 关联功能 |
|---|---|---|---|---|
| 46 | `system:settings:list` | C | 系统设置页（布局可读品牌等，GET 设置接口免码） | G3 系统设置 |
| 47 | `system:settings:edit` | F | 保存租户品牌 / 锁屏策略 | G3 系统设置 |
| 48 | `system:oss:list` | C | 已上传文件分页 | G3 文件管理 |
| 49 | `system:oss:query` | F | 文件元数据查询 | G3 文件管理 |
| 50 | `system:oss:upload` | F | 上传文件 | G3 文件管理 |
| 51 | `system:oss:download` | F | 下载文件 | G3 文件管理 |
| 52 | `system:oss:remove` | F | 删除文件 | G3 文件管理 |
| 53 | `system:oss:config` | F | 进入存储配置（路由/抽屉） | G3 文件管理 |
| 54 | `system:oss:config:list` | C | 存储配置分页（隐藏菜单） | G3 OSS 配置 |
| 55 | `system:oss:config:query` | F | 配置详情 | G3 OSS 配置 |
| 56 | `system:oss:config:add` | F | 新增存储配置 | G3 OSS 配置 |
| 57 | `system:oss:config:edit` | F | 修改存储配置 | G3 OSS 配置 |
| 58 | `system:oss:config:remove` | F | 删除存储配置 | G3 OSS 配置 |
| 59 | `system:oss:config:test` | F | 连通性测试 | G3 OSS 配置 |
| 60 | `system:oss:config:createBucket` | F | 创建存储桶（S3 兼容） | G3 OSS 配置 |

约定：

- **无权限码的操作**：登录、登出、验证码、修改本人密码（`/auth/*`、`/profile/password`）不设权限码，任何有效会话均可访问；但仍受 §6 认证与租户判定约束。
- **超级管理员通配**：`tenant_id=0` 且角色 `role_key=super_admin` 的用户在权限判定中视为拥有全部权限码（实现为权限集合短路，不落库展开）。
- 权限码变更必须同步更新：§3.3 / §3.4 → 初始化菜单脚本（F-61，见 [`./data-dictionary.md`](./data-dictionary.md) §12.4）→ 前端 `v-hasPerm` 使用点 → `user-stories.md` 用例。

---

## 4. 菜单模型

### 4.1 菜单类型

| 类型码 | 名称 | 前端表现 | 是否出现在动态路由 | `perms` 字段 | `component` 字段 |
|---|---|---|---|---|---|
| `M` | 目录 | 一级/多级可展开分组 | 是（作为父路由，无组件） | 空 | 空 |
| `C` | 菜单 | 可点击页面 | 是（叶子路由，指向组件） | 该页面的 `list`/`query` 权限码 | 前端组件路径，如 `system/user/index` |
| `F` | 按钮 | 不占路由，仅控制按钮显隐 | 否 | 按钮权限码 | 空 |

### 4.2 动态路由生成规则（F-40）

1. 登录成功后前端调用"获取路由"接口，服务端按 **当前用户 → 启用角色 → 角色授权菜单 → 菜单状态正常 → 类型为 M/C** 求集合，按 `parent_id` + `order_num` 组装成树返回。
2. 前端把 `C` 类型节点映射为路由记录（`path`/`name`/`component`/`meta.title`/`meta.icon`），`M` 类型映射为父级路由；按钮 `F` 不进入路由表。
3. **不返回任何按钮节点**给路由接口；按钮权限码通过独立的"权限码集合"接口返回（仅 `F` 类型 + 当前用户拥有的码），供前端指令使用。
4. 菜单树为空（用户无任何授权菜单）时，接口返回空数组，前端跳转到「无权限提示页」（文案见 `prd.md` §12 `A0301`）。

### 4.3 按钮级控制（F-41）

- 前端使用 `v-hasPerm="'system:user:add'"` 指令：权限码不在当前用户权限集合时，**移除该 DOM 节点**（不是 `display:none`，避免通过 DOM 检查绕过）。
- 后端必须对同一动作接口做独立校验（§6），前端隐藏只是体验层，**不作为安全边界**。

---

## 5. 数据范围

### 5.1 五类枚举

| 枚举值 | 名称 | 语义 | 数据来源 | 生效过滤条件（语义描述） |
|---|---|---|---|---|
| `1` | 全部数据 | 本租户内全部数据 | 无 | 仅 `tenant_id = 当前租户` |
| `2` | 自定义部门 | 指定部门集合 | `sys_role_dept` | `dept_id` 属于该角色配置的部门集合 |
| `3` | 本部门 | 用户所属部门 | `sys_user.dept_id` | `dept_id = 当前用户部门` |
| `4` | 本部门及以下 | 用户所属部门 + 全部子孙部门 | `sys_dept.ancestors` | `dept_id` 属于 `{本部门} ∪ 子孙部门` |
| `5` | 仅本人 | 仅自己创建的数据 | `sys_user.user_id` | 创建人 = 当前用户 |

补充：

- 数据范围的**判定字段约定**：业务表需提供 `dept_id`（或通过关联用户可取到部门）与 `create_by`。`5=仅本人` 统一以 `create_by` 判定；若某业务表无 `create_by`，则视为不支持 `5` 类，须在 G2 的 `@DataScope` 声明中显式标注为不支持并给出替代字段（列为 G2 待确认项，见 `prd.md` §14）。
- 数据范围**始终先叠加租户条件**：`tenant_id` 过滤由租户拦截器注入，`dept/user` 过滤由数据权限拦截器注入，两者是"与"关系，不可互相替代。
- `tenant_id=0` 的平台管理员默认 `data_scope=1`，且在平台视角查询时不受"当前租户"限制（可看全租户）。

### 5.2 多角色合并规则（F-44）

1. **取并集**：用户所有**启用状态**角色（`sys_role.status=0`）的数据范围取并集。
2. **短路规则**：任一角色为 `1`（全部数据）→ 合并结果为 `1`，不再计算其它角色。
3. **否则按维度合并**：
   - 部门维度 = 各角色贡献的部门集合的并集（`2` 类贡献配置部门，`3` 类贡献本人部门，`4` 类贡献本人部门及子孙部门）；
   - 本人维度 = 若存在 `5` 类角色，则追加"创建人=本人"条件。
4. **最终过滤语义**：`(dept_id IN 部门并集) OR (create_by = 当前用户)`；若只有部门维度则去掉 OR 分支；若只有本人维度则只保留 `create_by` 条件。
5. **停用角色不参与合并**：角色被停用（`status=1`）或删除后，其数据范围立即失效，下次请求即按剩余角色计算（无需用户重新登录，因为权限集合按请求实时计算或缓存失效，见 §7）。
6. **无任何角色**：数据范围为空集 → 列表返回空数组、详情返回 403 `A0304`。

---

## 6. 鉴权判定顺序与失败返回

### 6.1 判定顺序（严格串行，前一环失败即返回，不进入下一环）

| 步骤 | 校验内容 | 失败 HTTP | 失败错误码 | 说明 |
|---|---|---|---|---|
| 1 | 会话存在且未过期 | `401` | `A0230`（过期/已登出）、`A0232`（被强制下线/被顶下线） | 无 Session / Session 已过期 → `A0230`；会话被管理员强制下线或并发登录被淘汰 → `A0232` |
| 2 | 租户识别 | — | — | 取 Session 内 `currentTenantId` 作为权威值（§7） |
| 3 | 租户状态 | `403` | `A0303` | `sys_tenant.status=1`（停用）或 `del_flag=2`；`tenant_id=0` 跳过此步 |
| 4 | 账号状态 | `401` | `A0236` | 用户 `status=1`（停用）或 `del_flag=2`（已删除） |
| 5 | 权限码 | `403` | `A0301` | 接口声明的权限码不在当前用户权限集合内 |
| 6 | 数据归属 | `403` | `A0302` | 目标数据 `tenant_id` ≠ 当前租户（跨租户访问） |
| 7 | 数据范围 | 列表：静默过滤；单条：`403` | `A0304` | 目标数据不在合并后的数据范围内 |

补充规则：

- **步骤 5 先于步骤 6**：先判"有没有这个功能权限"，再判"这条数据是不是你的"，避免通过错误码探测他租户数据是否存在。
- **步骤 6 与步骤 7 都必须做**：`A0302` 是租户越权（严重安全事件，必须写审计）；`A0304` 是租户内数据范围越权（普通越权）。
- **列表接口不做 `A0304`**：数据范围以过滤条件形式静默生效，返回结果集为空，不报错（避免通过错误提示反推数据存在）。
- **写操作必须先查后写**：新增/编辑/删除/启停等写接口，必须先按 `tenant_id` + 数据范围读取目标记录，读不到直接返回 `A0302`/`A0304`，不允许"直接按主键 update"。

### 6.2 失败返回契约

- 统一响应体（`prd.md` F-57）：`{ "code": "A0302", "msg": "…", "data": null, "traceId": "…" }`。
- HTTP 状态码与业务错误码一一对应（上表）。前端处理口径（与 `prd.md` F-56 一致）：`401` → 清空登录态并跳登录页；`403` → **停留当前页并提示文案，不跳转、不清空登录态**（`A0303` 租户停用同样不跳登录页）。
- 所有 401/403 响应**不得**包含任何被访问对象的业务字段（不得回显对方租户名称、数据 ID 之外的业务内容）。

### 6.3 错误码（权限与租户相关部分，全量见 `prd.md` §12）

| 错误码 | HTTP | 文案（中文，界面直接展示） |
|---|---|---|
| `A0230` | 401 | 登录状态已失效，请重新登录 |
| `A0232` | 401 | 您的账号已在其他位置登录，当前会话已下线 |
| `A0236` | 401 | 账号已被停用，请联系管理员 |
| `A0301` | 403 | 您没有该操作的权限 |
| `A0302` | 403 | 无权访问其他租户的数据 |
| `A0303` | 403 | 所属租户已被停用，请联系平台管理员 |
| `A0304` | 403 | 该数据不在您的数据权限范围内 |

---

## 7. 会话与租户识别

### 7.1 会话设计（Redis Session 为主，D-03）

| 项 | 规则 |
|---|---|
| 会话标识 | 登录成功后生成 `sessionId`（UUID，不可预测），通过 Cookie `MT_SID`（HttpOnly）或请求头 `Authorization: Session <sessionId>` 传递；两种方式同时支持，优先级：请求头 > Cookie |
| 存储键 | `mt:session:{tenantId}:{sessionId}` → 会话对象（含 `userId`、`tenantId`、`username`、`loginIp`、`loginTime`、`lastAccessTime`） |
| 用户会话索引 | `mt:session:user:{tenantId}:{userId}` → Set&lt;sessionId&gt;，用于在线会话查询与强制下线 |
| 过期策略 | 滑动过期，默认 1800 秒；每次通过鉴权的请求刷新 TTL |
| 并发登录上限 | 同一 `(tenantId, userId)` 最多 5 个活跃会话；超出时按登录时间淘汰最早会话，被淘汰会话下次请求返回 `401 A0232` |
| 强制下线 | 删除指定 `sessionId` 键并移出索引；被下线会话下次请求返回 `401 A0232` |
| 登出 | 删除当前 `sessionId` 键并移出索引 |

### 7.2 租户识别优先级（权威来源）

```
① Session 内 tenantId（存在有效会话时，唯一权威来源，任何请求头都不得覆盖）
② X-Tenant-Id 请求头（仅在无会话的内部调用场景生效，且必须通过签名校验）
③ 无来源 → 判定失败，返回 401 A0230
```

| 场景 | 是否生效 | 处理规则 |
|---|---|---|
| 有有效 Session，请求头无 `X-Tenant-Id` | Session 生效 | 正常按 Session 判定 |
| 有有效 Session，请求头 `X-Tenant-Id` = Session 值 | Session 生效 | 正常处理 |
| 有有效 Session，请求头 `X-Tenant-Id` ≠ Session 值 | **Session 生效，请求头被忽略** | 以 Session 为准继续执行；同时记 WARN 日志 + 一条安全审计记录（类型：租户头不一致）；不得因请求头改变数据范围 |
| 无 Session（内部服务调用），带 `X-Tenant-Id` + `X-Internal-Sign` | 请求头生效 | 校验签名：`X-Internal-Sign = HMAC-SHA256(tenantId + "\|" + timestamp, 服务间密钥)`，`timestamp` 与服务端时差 ≤ 300 秒；校验失败返回 `401 A0230` |
| 无 Session，仅带 `X-Tenant-Id` 无签名 | 不生效 | 返回 `401 A0230`（防伪造，R-05） |
| 平台管理员"租户切换"后 | Session 内写入 `currentTenantId` | 会话对象区分 `tenantId`（用户所属租户，=0）与 `currentTenantId`（当前操作租户）；鉴权与数据过滤一律用 `currentTenantId`；存储键仍按用户所属 `tenantId` 组织 |

### 7.3 会话内租户与业务租户的一致性

- 会话对象同时保留 `tenantId`（用户归属）与 `currentTenantId`（当前操作租户）。对 L2/L3 用户两者恒等；仅 L1 可不等。
- 任何"切换租户"操作（F-07）必须写审计日志（操作人、原租户、目标租户、时间、IP）。
- 权限集合与菜单树按 `currentTenantId` 计算并随切换刷新；切换成功后前端必须重新拉取路由与权限码。

---

## 8. 权限计算与缓存

| 项 | 规则 |
|---|---|
| 权限集合 | 当前用户所有**启用角色**的 `sys_role_menu` → `sys_menu.perms`（非空且 `status=0`）去重集合；`super_admin` 短路为全集 |
| 缓存键 | `mt:perm:{tenantId}:{userId}`，默认 TTL 300 秒 |
| 失效时机 | 角色授权变更（F-33/F-34）、角色删除（F-32）、角色停用（F-35）、用户角色变更（F-26）、菜单权限码变更（F-38）、用户停用/删除（F-24/F-27）→ 立即删除相关用户缓存 |
| 强一致要求 | 权限回收类变更（删除角色、移除授权、停用用户）必须在**同一事务提交后**删除缓存；最迟 300 秒内全量生效，回收类操作要求 ≤ 5 秒内生效（实现方式：变更时主动失效，不依赖 TTL） |
| 租户停用 | 停用租户时不主动清理该租户会话，由 §6.1 步骤 3 在下次请求时拦截（保证"已登录用户立即失去访问能力"，见 `user-stories.md` US-28） |

---

## 9. 与前端/后端的接口级约定

| 接口（逻辑名） | 方法 | 权限码 | 说明 |
|---|---|---|---|
| `/auth/captcha` | GET | 无 | 获取图形验证码 |
| `/auth/login` | POST | 无 | 登录 |
| `/auth/logout` | POST | 无 | 登出 |
| `/auth/routers` | GET | 无（需登录） | 返回当前用户动态路由树（M/C） |
| `/auth/perms` | GET | 无（需登录） | 返回当前用户权限码集合（F 类型） |
| `/auth/tenant/switch` | POST | `system:tenant:switch` | 平台管理员切换当前租户 |
| `/profile/password` | PUT | 无（需登录） | 修改本人密码 |

> 上表为**权限口径约定**（谁需要什么码），完整接口契约（路径、入参、出参、分页结构）属 G2 交付物，不在本文件定义。

---

## 10. 一致性自检清单（G1 冻结前必查）

- [x] 权限码基线 45 个（§3.3）全部出现在 `prd.md` 功能清单的某个功能上；G3 扩展 15 个（§3.4）与初始化菜单 §12.4 逐条对应；**运行时全集 60 个**。
- [x] 数据范围 5 类枚举值 1/2/3/4/5 与 `data-dictionary.md` 中 `sys_role.data_scope` 定义一致。
- [x] 错误码 `A0230/A0232/A0236/A0301/A0302/A0303/A0304` 在 `prd.md` §12 有全量定义与文案。
- [x] 三级隔离（L1/L2/L3）与 `prd.md` §3 用户角色描述一致。
- [x] 会话与租户识别规则与 `user-stories.md` US-27/US-28/US-07/US-08 的验收标准一致。
