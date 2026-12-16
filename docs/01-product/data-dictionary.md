# 业务数据字典（G1）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-dd-v1.0 |
| 阶段 | G1 需求 |
| 版本 | v1.0（待冻结） |
| 日期 | 2026-12-09 |
| 主责 | product |
| 上游依据 | [`../00-project/project-charter.md`](../00-project/project-charter.md)（R-03）、[`../00-project/environment-baseline.md`](../00-project/environment-baseline.md)（flyway 不可用 → 用 `schema.sql`/`data.sql`） |
| 关联文档 | [`./prd.md`](./prd.md)、[`./permission-model.md`](./permission-model.md)、[`./user-stories.md`](./user-stories.md) |

> **本文件是逻辑数据字典，不是 DDL。** 只定义字段语义、必填性、约束与索引建议；物理建表语句、字符集、分区、字段类型最终长度属 G2 设计阶段产出（G1 不写 SQL）。
> 字段类型使用逻辑类型（`bigint` / `varchar(n)` / `char(1)` / `int` / `datetime` / `text`），G2 落地时按 MySQL 8 习惯映射。

---

## 1. 通用约定

### 1.1 主键与命名

| 项 | 约定 |
|---|---|
| 表名前缀 | `sys_` = 权限内核表；`demo_` = 接入示例表（F-63）；业务系统接入时自定义前缀 |
| 主键 | 单列自增 `bigint`，字段名 `<对象>_id`（如 `user_id`、`role_id`）；关联表使用复合唯一索引，不设自增主键 |
| 字段命名 | 全小写 + 下划线（snake_case）；布尔语义一律用 `char(1)` 枚举，不用 `boolean` |
| 时间字段 | 一律 `datetime`，服务端时区统一 `Asia/Shanghai`；不使用时间戳整数 |

### 1.2 租户字段统一约定（强制）

| 项 | 约定 |
|---|---|
| 字段 | `tenant_id bigint NOT NULL`，语义为"数据所属租户"，取值 = `sys_tenant.tenant_id`；`0` 保留给平台租户 |
| 例外 | 仅 `sys_tenant` 表**不含** `tenant_id`（它本身是租户主表） |
| 不可变 | `tenant_id` 在新增时写入后**不允许任何接口修改**（无编辑入口、编辑接口忽略该字段） |
| 自动填充 | 新增时由租户上下文自动填充，禁止从请求体接收；越权提交不同 `tenant_id` 必须被忽略（不是报错，而是强制覆盖为会话租户） |
| 查询注入 | 所有查询由租户拦截器自动追加 `tenant_id = 当前租户` 条件；手写 SQL 必须经拦截器（PRD F-45、F-62） |
| 唯一索引 | **必须以 `tenant_id` 为最左前缀**，例如 `uk_tenant_username (tenant_id, username)`；禁止出现不带 `tenant_id` 的业务唯一索引 |
| 普通索引 | 高频查询的复合索引同样以 `tenant_id` 为最左前缀，避免跨租户扫描 |

### 1.3 审计字段统一约定（强制）

所有业务表（含关联表，关联表可省略 `update_*`）必须包含以下 5 个字段：

| 字段 | 类型 | 必填 | 含义 | 规则 |
|---|---|---|---|---|
| `create_by` | bigint | 是 | 创建人用户 ID | 新增时自动填充为当前登录用户 `user_id`；系统初始化数据填 `0` |
| `create_time` | datetime | 是 | 创建时间 | 新增时自动填充服务端当前时间；不允许客户端传入 |
| `update_by` | bigint | 否 | 最后修改人用户 ID | 每次更新自动覆盖；新增时可为空或等于 `create_by` |
| `update_time` | datetime | 否 | 最后修改时间 | 每次更新自动覆盖 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`=正常，`2`=已删除（**不使用 `1`**，避免与"停用"混淆）；默认 `0` |

补充规则：

- **逻辑删除**：全部业务删除均为逻辑删除（置 `del_flag=2`），不做物理删除；查询默认附加 `del_flag=0`。
- **唯一索引与逻辑删除的冲突**：唯一索引包含 `del_flag` 会导致"删除后无法再建同名"，因此约定 **删除时把 `del_flag` 置为 `2`，并把 `del_flag` 列参与唯一索引**：`uk_tenant_username (tenant_id, username, del_flag)`。同一 `(tenant_id, username)` 最多存在 1 条 `del_flag=0` 与 1 条 `del_flag=2`；若同一用户名被删除两次，由 G2 决定采用「删除时把 `username` 追加后缀」或「`del_flag` 存删除序号」的方案（**待 G2 确认项 C-02**，见 §14）。需求侧只约束：**同一租户内 `del_flag=0` 的 `username` 必须唯一**。
- **审计日志表例外**：`sys_login_log` / `sys_oper_log` 为只增不改的流水表，不含 `update_by`/`update_time`/`del_flag`。

### 1.4 表清单与租户/索引总览

| # | 表名 | 中文名 | 含 `tenant_id` | 唯一索引（带 tenant_id 前缀） | 说明 |
|---|---|---|---|---|---|
| 1 | `sys_tenant` | 租户 | 否（例外） | `uk_tenant_code (tenant_code)` | 租户主表 |
| 2 | `sys_user` | 用户 | 是 | `uk_tenant_username (tenant_id, username, del_flag)` | 登录主体 |
| 3 | `sys_role` | 角色 | 是 | `uk_tenant_role_key (tenant_id, role_key, del_flag)`、`uk_tenant_role_name (tenant_id, role_name, del_flag)` | 权限集合载体 |
| 4 | `sys_menu` | 菜单/按钮 | 是 | `uk_tenant_parent_name (tenant_id, parent_id, menu_name)` | 目录/菜单/按钮树 |
| 5 | `sys_dept` | 部门 | 是 | `uk_tenant_parent_name (tenant_id, parent_id, dept_name, del_flag)` | 数据权限载体 |
| 6 | `sys_user_role` | 用户-角色 | 是 | `uk_tenant_user_role (tenant_id, user_id, role_id)` | 多对多关联 |
| 7 | `sys_role_menu` | 角色-菜单 | 是 | `uk_tenant_role_menu (tenant_id, role_id, menu_id)` | 多对多关联 |
| 8 | `sys_role_dept` | 角色-部门 | 是 | `uk_tenant_role_dept (tenant_id, role_id, dept_id)` | 仅 `data_scope=2` 使用 |
| 9 | `sys_login_log` | 登录日志 | 是 | 无（流水表） | 审计 |
| 10 | `sys_oper_log` | 操作日志 | 是 | 无（流水表） | 审计 |
| 11 | `demo_product` | 示例商品（接入示例） | 是 | `uk_tenant_product_code (tenant_id, product_code, del_flag)` | 证明"零改动权限内核"（F-63） |

---

## 2. `sys_tenant` 租户表

**用途**：租户主数据；平台租户 `tenant_id=0` 为内置行，不可删除、不可停用。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `tenant_id` | bigint | 是 | 租户 ID（主键） | 主键；`0` 保留为平台租户，业务新增从 1 开始 |
| `tenant_code` | varchar(20) | 是 | 租户编码，全局唯一 | 全局唯一 `uk_tenant_code`；格式 `^[A-Za-z0-9_]{4,20}$`；创建后不可修改 |
| `tenant_name` | varchar(60) | 是 | 租户名称 | 全局唯一建议（同名易混淆）`uk_tenant_name`；长度 2–60 |
| `contact_person` | varchar(30) | 否 | 联系人姓名 | 长度 ≤30 |
| `contact_phone` | varchar(20) | 否 | 联系人手机号 | 格式 `^1[3-9]\d{9}$` |
| `contact_email` | varchar(100) | 否 | 联系人邮箱 | 邮箱格式校验 |
| `status` | char(1) | 是 | 租户状态 | `0`=启用、`1`=停用；默认 `0`；`tenant_id=0` 恒为 `0` |
| `remark` | varchar(500) | 否 | 备注 | 长度 ≤500 |
| `ext_json` | text | 否 | 扩展字段（JSON） | 本期仅存储，不参与任何业务判定；**计费/套餐/配额不做**（立项稿 §2.2） |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`，默认 `0`；平台租户恒为 `0` |

---

## 3. `sys_user` 用户表

**用途**：登录主体；属于唯一租户，可属唯一部门，可绑定多角色。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `user_id` | bigint | 是 | 用户 ID | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | `0`=平台；**不可修改**；`idx_tenant_status (tenant_id, status)` |
| `dept_id` | bigint | 否 | 所属部门 | 可空（未分配部门）；`idx_tenant_dept (tenant_id, dept_id)`；必须属于同一 `tenant_id` 的部门 |
| `username` | varchar(30) | 是 | 登录账号 | 租户内唯一 `uk_tenant_username (tenant_id, username, del_flag)`；格式 `^[A-Za-z0-9_]{3,30}$`；创建后不可修改 |
| `nickname` | varchar(30) | 是 | 用户昵称/姓名 | 长度 2–30 |
| `password` | varchar(100) | 是 | 密码摘要 | BCrypt（`$2a$` 前缀）；**接口出参永不返回**；长度 8–20 的明文规则见 PRD F-25 |
| `email` | varchar(50) | 否 | 邮箱 | 邮箱格式 |
| `phone` | varchar(20) | 否 | 手机号 | `^1[3-9]\d{9}$` |
| `gender` | char(1) | 否 | 性别 | `0`=未知、`1`=男、`2`=女；默认 `0` |
| `avatar` | varchar(255) | 否 | 头像地址 | URL 或相对路径 |
| `status` | char(1) | 是 | 账号状态 | `0`=正常、`1`=停用；默认 `0` |
| `login_ip` | varchar(50) | 否 | 最后登录 IP | 登录成功后回写 |
| `login_time` | datetime | 否 | 最后登录时间 | 登录成功后回写 |
| `remark` | varchar(500) | 否 | 备注 | 长度 ≤500 |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`；默认 `0` |

约束：

- `user_id=1` 为内置超级管理员（`tenant_id=0`、`username=admin`），**不可停用、不可删除、不可改 `tenant_id`**。
- 用户与角色的 `tenant_id` 必须一致；删除用户时同时逻辑删除其 `sys_user_role` 关联（PRD F-27）。

---

## 4. `sys_role` 角色表

**用途**：权限集合载体，绑定菜单/按钮与数据范围；`tenant_id=0` 的行为角色模板。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `role_id` | bigint | 是 | 角色 ID | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | `0`=平台模板角色；不可修改 |
| `role_name` | varchar(30) | 是 | 角色名称 | 租户内唯一 `uk_tenant_role_name`；长度 2–30 |
| `role_key` | varchar(100) | 是 | 角色标识（权限字符） | 租户内唯一 `uk_tenant_role_key`；格式 `^[a-z][a-z0-9_]{1,99}$`；`super_admin` 为保留值，仅允许 `tenant_id=0` 使用 |
| `role_sort` | int | 是 | 显示顺序 | 升序；同值允许；默认 `0` |
| `data_scope` | char(1) | 是 | 数据范围 | 枚举 `1`/`2`/`3`/`4`/`5`，定义见 [`./permission-model.md`](./permission-model.md) §5.1；默认 `5` |
| `status` | char(1) | 是 | 角色状态 | `0`=正常、`1`=停用；默认 `0`；停用后该角色的菜单权限与数据范围立即失效 |
| `remark` | varchar(500) | 否 | 备注 | 长度 ≤500 |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`；默认 `0` |

约束：

- `role_key='super_admin'` 的角色仅允许 `tenant_id=0`，且不可删除、不可停用。
- `data_scope=2`（自定义部门）时，`sys_role_dept` 至少要有 1 条记录，否则保存失败（PRD F-34）。

---

## 5. `sys_menu` 菜单/按钮表

**用途**：目录(M)/菜单(C)/按钮(F) 资源树；`tenant_id=0` 为平台内置模板，租户创建时复制副本。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `menu_id` | bigint | 是 | 菜单 ID | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | `0`=平台模板；租户副本为租户 ID |
| `parent_id` | bigint | 是 | 上级菜单 ID | `0`=根节点；必须同 `tenant_id` |
| `menu_name` | varchar(50) | 是 | 菜单名称 | 同父级下唯一 `uk_tenant_parent_name (tenant_id, parent_id, menu_name)`；长度 1–50 |
| `menu_type` | char(1) | 是 | 菜单类型 | `M`=目录、`C`=菜单、`F`=按钮，定义见 [`./permission-model.md`](./permission-model.md) §4.1 |
| `path` | varchar(200) | 否 | 路由地址 | `M`/`C` 必填；以 `/` 开头的绝对路径（`M`）或相对路径（`C`） |
| `component` | varchar(255) | 否 | 前端组件路径 | `C` 必填；`M`/`F` 为空 |
| `perms` | varchar(100) | 否 | 权限码 | `C` 填 `list`/`query` 码，`F` 填按钮码；格式 `模块:对象:动作`；`idx_tenant_perms (tenant_id, perms)` 供反查 |
| `icon` | varchar(100) | 否 | 图标标识 | 前端图标名 |
| `order_num` | int | 是 | 显示顺序 | 升序；默认 `0` |
| `visible` | char(1) | 是 | 是否显示 | `0`=显示、`1`=隐藏（隐藏仍参与路由注册，如个人中心）；默认 `0` |
| `status` | char(1) | 是 | 菜单状态 | `0`=正常、`1`=停用；停用后不下发路由、不参与权限集合 |
| `remark` | varchar(500) | 否 | 备注 | 长度 ≤500 |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`；默认 `0` |

约束：

- 父节点必须是 `M` 或 `C`；`F`（按钮）不能有子节点。
- 同一 `perms` 在**同一租户内**不允许重复（`C` 的 `list` 码与 `F` 的按钮码各自唯一），重复时保存返回 `A0201`。
- 菜单删除为逻辑删除，若存在子节点或已被角色引用，按 PRD F-39 的规则拒绝。

---

## 6. `sys_dept` 部门表

**用途**：租户内部门树，是数据范围（`3`/`4`/`2`）的判定载体。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `dept_id` | bigint | 是 | 部门 ID | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | 不可修改 |
| `parent_id` | bigint | 是 | 上级部门 ID | `0`=根部门；必须同 `tenant_id` |
| `ancestors` | varchar(500) | 是 | 祖先链 | 逗号分隔的 `dept_id` 链（根为 `0`，如 `0,100,101`）；用于"本部门及以下"（`data_scope=4`）快速匹配；`idx_tenant_ancestors (tenant_id, ancestors)` |
| `dept_name` | varchar(30) | 是 | 部门名称 | 同父级下唯一 `uk_tenant_parent_name (tenant_id, parent_id, dept_name, del_flag)`；长度 2–30 |
| `order_num` | int | 是 | 显示顺序 | 升序；默认 `0` |
| `leader` | varchar(30) | 否 | 负责人 | 文本（不强制关联用户） |
| `phone` | varchar(20) | 否 | 联系电话 | 长度 ≤20 |
| `email` | varchar(50) | 否 | 邮箱 | 邮箱格式 |
| `status` | char(1) | 是 | 部门状态 | `0`=正常、`1`=停用；默认 `0`；停用部门不可被新用户选择 |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`；默认 `0` |

约束：

- `parent_id` 不能等于自身或自身子孙（防环）；`ancestors` 必须与 `parent_id` 链一致（新增/移动时由服务端重算并级联更新子孙的 `ancestors`）。

---

## 7. `sys_user_role` 用户-角色关联表

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `tenant_id` | bigint | 是 | 所属租户 | 必须 = 用户 `tenant_id` = 角色 `tenant_id` |
| `user_id` | bigint | 是 | 用户 ID | 复合唯一索引成员；`idx_tenant_user (tenant_id, user_id)` |
| `role_id` | bigint | 是 | 角色 ID | 复合唯一索引成员；`idx_tenant_role (tenant_id, role_id)` |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |

唯一索引：`uk_tenant_user_role (tenant_id, user_id, role_id)`。

说明：用户-角色关系为"全量覆盖式"维护（PRD F-26），不保留 `update_*` 字段。

---

## 8. `sys_role_menu` 角色-菜单关联表

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `tenant_id` | bigint | 是 | 所属租户 | 必须 = 角色 `tenant_id` = 菜单 `tenant_id` |
| `role_id` | bigint | 是 | 角色 ID | `idx_tenant_role (tenant_id, role_id)` |
| `menu_id` | bigint | 是 | 菜单 ID | `idx_tenant_menu (tenant_id, menu_id)` |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |

唯一索引：`uk_tenant_role_menu (tenant_id, role_id, menu_id)`。

---

## 9. `sys_role_dept` 角色-部门关联表

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `tenant_id` | bigint | 是 | 所属租户 | 必须 = 角色 `tenant_id` = 部门 `tenant_id` |
| `role_id` | bigint | 是 | 角色 ID | `idx_tenant_role (tenant_id, role_id)` |
| `dept_id` | bigint | 是 | 部门 ID | `idx_tenant_dept (tenant_id, dept_id)` |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |

唯一索引：`uk_tenant_role_dept (tenant_id, role_id, dept_id)`。

说明：仅当角色 `data_scope=2` 时有数据；切换为其它 `data_scope` 时，服务端清空该角色的关联记录（PRD F-34）。

---

## 10. `sys_login_log` 登录日志表

**用途**：记录每次登录尝试（成功与失败都记），满足审计需求（PRD F-50）。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `info_id` | bigint | 是 | 日志 ID | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | 登录成功时取用户租户；登录失败且无法识别租户时填 `0` 并在 `msg` 标注"租户未识别"；`idx_tenant_time (tenant_id, login_time)` |
| `username` | varchar(30) | 是 | 登录账号（原文） | `idx_tenant_username (tenant_id, username)` |
| `ipaddr` | varchar(50) | 是 | 登录 IP | 支持 IPv4/IPv6 |
| `login_location` | varchar(100) | 否 | 登录地点 | 无外网时填 `未知`（R-01） |
| `browser` | varchar(50) | 否 | 浏览器 | 取 User-Agent 解析，无法解析填 `未知` |
| `os` | varchar(50) | 否 | 操作系统 | 同上 |
| `status` | char(1) | 是 | 登录结果 | `0`=成功、`1`=失败 |
| `msg` | varchar(255) | 是 | 提示信息 | 成功填"登录成功"；失败填错误码 + 文案（如 `A0233 账号或密码错误`） |
| `login_time` | datetime | 是 | 登录时间 | 服务端时间 |

说明：流水表，只增不改，无 `update_*` / `del_flag`。

---

## 11. `sys_oper_log` 操作日志表

**用途**：AOP 注解采集的关键写操作审计（PRD F-51）。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `oper_id` | bigint | 是 | 日志 ID | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | 取当前 `currentTenantId`；`idx_tenant_time (tenant_id, oper_time)` |
| `title` | varchar(50) | 是 | 模块标题 | 如"用户管理" |
| `business_type` | char(1) | 是 | 业务类型 | `0`=其它、`1`=新增、`2`=修改、`3`=删除、`4`=授权、`5`=启停、`6`=强制下线 |
| `method` | varchar(200) | 是 | 方法全名 | `类名#方法名` |
| `request_method` | varchar(10) | 是 | 请求方式 | `GET`/`POST`/`PUT`/`DELETE` |
| `oper_name` | varchar(30) | 是 | 操作人账号 | 取会话用户名 |
| `dept_name` | varchar(30) | 否 | 操作人部门 | 取用户部门名称快照 |
| `oper_url` | varchar(255) | 是 | 请求 URL | 不含 query 的敏感值 |
| `oper_ip` | varchar(50) | 是 | 操作 IP | 支持 IPv4/IPv6 |
| `oper_param` | varchar(2000) | 否 | 入参摘要 | 截断至 2000 字符；`password`/`oldPassword`/`newPassword` 等字段一律脱敏为 `***` |
| `json_result` | varchar(2000) | 否 | 出参摘要 | 截断至 2000 字符 |
| `status` | char(1) | 是 | 操作结果 | `0`=正常、`1`=异常 |
| `error_msg` | varchar(2000) | 否 | 异常信息 | `status=1` 时填写错误码 + 摘要 |
| `cost_time` | bigint | 是 | 耗时（毫秒） | 服务端计时 |
| `oper_time` | datetime | 是 | 操作时间 | 服务端时间；`idx_tenant_oper_name (tenant_id, oper_name)` |

说明：流水表，只增不改，无 `update_*` / `del_flag`。

---

## 12. 初始化数据要求（F-61）

`data.sql` 必须包含以下初始化内容，且脚本**可重复执行**（幂等：已存在则跳过或更新）。

> **G3 扩展后口径（2026-12-16，与 `docs/02-design/seed-data.sql` v1.2 / `db/init.sql` 一致）**  
> 平台模板：**63** 条菜单（M/C **17** + F **46**）、去重权限码 **60** 个（基线 45 + 系统设置 2 + 文件/OSS 13）、模板 `sys_role_menu` **128** 行（`super_admin` **63** + `tenant_admin` **55** + `tenant_user` **4** + `auditor` **6**）。新开租户复制菜单副本时节点数与模板一致（`menu_id` 重新生成，`perms` 不变）；三模板角色的授权行数为 **55+4+6=65**（不含平台专属的租户管理菜单授权）。

### 12.1 平台租户

| 字段 | 值 |
|---|---|
| `tenant_id` | `0` |
| `tenant_code` | `platform` |
| `tenant_name` | 平台租户 |
| `status` | `0`（启用） |
| `remark` | 系统内置平台租户，不可停用/删除 |
| `create_by` | `0` |

### 12.2 超级管理员

| 字段 | 值 |
|---|---|
| `user_id` | `1` |
| `tenant_id` | `0` |
| `dept_id` | 空 |
| `username` | `admin` |
| `nickname` | 超级管理员 |
| `password` | BCrypt 摘要（明文初始密码在交付说明中给出，部署后必须修改） |
| `status` | `0` |
| `create_by` | `0` |

### 12.3 默认角色

| `role_id` | `tenant_id` | `role_name` | `role_key` | `data_scope` | `status` | 用途 |
|---|---|---|---|---|---|---|
| `1` | `0` | 平台超级管理员 | `super_admin` | `1` | `0` | 内置，不可删改；权限集合短路为全集 |
| `2` | `0` | 租户管理员（模板） | `tenant_admin` | `1` | `0` | 新建租户时复制为 `tenant_id=<新租户>` |
| `3` | `0` | 普通用户（模板） | `tenant_user` | `5` | `0` | 新建租户时复制为 `tenant_id=<新租户>` |
| `4` | `0` | 审计员（模板） | `auditor` | `5` | `0` | 新建租户时复制为 `tenant_id=<新租户>`；只读审计角色（审计能力 P1） |

模板角色授权范围（写入 `sys_role_menu`，`tenant_id=0`）：

| 角色 | 授权菜单 |
|---|---|
| `super_admin` | 全部菜单（`menu_id` 1000–1913，含 1640 系统设置、1650–1666 文件管理） |
| `tenant_admin` | `1000`、`1200`（含 1201–1207）、`1300`（含 1301–1306）、`1400`（含 1401–1403）、`1500`（含 1501–1503）、`1600`（含 1601–1603，D-21）、`1640`（含 1641）、`1650`（含 1651–1655、1660–1666）、`1700`、`1710`（含 1711）、`1720`、`1730`、`1800`（含 1801）、`1900`、`1910`（含 1911–1913）；**不含 `1100` 租户管理及其按钮** |
| `tenant_user` | `1800`（含 1801）、`1900`、`1910`（仅查看，不含 1911–1913） |
| `auditor` | `1700`、`1710`（仅查看，不含 1711 强制下线）、`1720`、`1730`、`1800`（含 1801） |

### 12.4 默认菜单树（63 条：目录/菜单 17 条 + 按钮 46 条）

`tenant_id=0` 为平台模板；新建租户时按同一结构复制一份 `tenant_id=<新租户>` 的副本（`menu_id` 由服务端重新生成，`perms` 保持不变）。

| `menu_id` | `parent_id` | `menu_name` | `menu_type` | `path` / `component` | `perms` | `visible` |
|---|---|---|---|---|---|---|
| 1000 | 0 | 系统管理 | M | `/system` / — | — | 0 |
| 1100 | 1000 | 租户管理 | C | `tenant` / `system/tenant/index` | `system:tenant:list` | 0 |
| 1101 | 1100 | 租户查询 | F | — | `system:tenant:query` | 0 |
| 1102 | 1100 | 租户新增 | F | — | `system:tenant:add` | 0 |
| 1103 | 1100 | 租户编辑 | F | — | `system:tenant:edit` | 0 |
| 1104 | 1100 | 租户启停 | F | — | `system:tenant:status` | 0 |
| 1105 | 1100 | 租户删除 | F | — | `system:tenant:remove` | 0 |
| 1106 | 1100 | 参数配置 | F | — | `system:tenant:config` | 0 |
| 1107 | 1100 | 租户切换 | F | — | `system:tenant:switch` | 0 |
| 1200 | 1000 | 用户管理 | C | `user` / `system/user/index` | `system:user:list` | 0 |
| 1201 | 1200 | 用户查询 | F | — | `system:user:query` | 0 |
| 1202 | 1200 | 用户新增 | F | — | `system:user:add` | 0 |
| 1203 | 1200 | 用户编辑 | F | — | `system:user:edit` | 0 |
| 1204 | 1200 | 用户启停 | F | — | `system:user:status` | 0 |
| 1205 | 1200 | 重置密码 | F | — | `system:user:resetPwd` | 0 |
| 1206 | 1200 | 分配角色 | F | — | `system:user:assignRole` | 0 |
| 1207 | 1200 | 用户删除 | F | — | `system:user:remove` | 0 |
| 1300 | 1000 | 角色管理 | C | `role` / `system/role/index` | `system:role:list` | 0 |
| 1301 | 1300 | 角色新增 | F | — | `system:role:add` | 0 |
| 1302 | 1300 | 角色编辑 | F | — | `system:role:edit` | 0 |
| 1303 | 1300 | 角色启停 | F | — | `system:role:status` | 0 |
| 1304 | 1300 | 角色删除 | F | — | `system:role:remove` | 0 |
| 1305 | 1300 | 菜单授权 | F | — | `system:role:assignMenu` | 0 |
| 1306 | 1300 | 数据范围 | F | — | `system:role:dataScope` | 0 |
| 1400 | 1000 | 菜单管理 | C | `menu` / `system/menu/index` | `system:menu:list` | 0 |
| 1401 | 1400 | 菜单新增 | F | — | `system:menu:add` | 0 |
| 1402 | 1400 | 菜单编辑 | F | — | `system:menu:edit` | 0 |
| 1403 | 1400 | 菜单删除 | F | — | `system:menu:remove` | 0 |
| 1500 | 1000 | 部门管理 | C | `dept` / `system/dept/index` | `system:dept:list` | 0 |
| 1501 | 1500 | 部门新增 | F | — | `system:dept:add` | 0 |
| 1502 | 1500 | 部门编辑 | F | — | `system:dept:edit` | 0 |
| 1503 | 1500 | 部门删除 | F | — | `system:dept:remove` | 0 |
| 1600 | 1000 | 字典管理 | C | `dict` / `system/dict/index` | `system:dict:list` | 0 |
| 1601 | 1600 | 字典新增 | F | — | `system:dict:add` | 0 |
| 1602 | 1600 | 字典编辑 | F | — | `system:dict:edit` | 0 |
| 1603 | 1600 | 字典删除 | F | — | `system:dict:remove` | 0 |
| 1640 | 1000 | 系统设置 | C | `settings` / `system/settings/index` | `system:settings:list` | 0 |
| 1641 | 1640 | 系统设置保存 | F | — | `system:settings:edit` | 0 |
| 1650 | 1000 | 文件管理 | C | `oss` / `system/oss/index` | `system:oss:list` | 0 |
| 1651 | 1650 | 文件查询 | F | — | `system:oss:query` | 0 |
| 1652 | 1650 | 文件上传 | F | — | `system:oss:upload` | 0 |
| 1653 | 1650 | 文件下载 | F | — | `system:oss:download` | 0 |
| 1654 | 1650 | 文件删除 | F | — | `system:oss:remove` | 0 |
| 1655 | 1650 | 配置管理入口 | F | — | `system:oss:config` | 0 |
| 1660 | 1650 | 存储配置 | C | `config` / `system/oss/config/index` | `system:oss:config:list` | 1（隐藏） |
| 1661 | 1660 | 配置查询 | F | — | `system:oss:config:query` | 0 |
| 1662 | 1660 | 配置新增 | F | — | `system:oss:config:add` | 0 |
| 1663 | 1660 | 配置编辑 | F | — | `system:oss:config:edit` | 0 |
| 1664 | 1660 | 配置删除 | F | — | `system:oss:config:remove` | 0 |
| 1665 | 1660 | 配置测试 | F | — | `system:oss:config:test` | 0 |
| 1666 | 1660 | 创建桶 | F | — | `system:oss:config:createBucket` | 0 |
| 1700 | 0 | 系统监控 | M | `/monitor` / — | — | 0 |
| 1710 | 1700 | 在线会话 | C | `session` / `monitor/session/index` | `monitor:session:list` | 0 |
| 1711 | 1710 | 强制下线 | F | — | `monitor:session:forceLogout` | 0 |
| 1720 | 1700 | 登录日志 | C | `loginlog` / `monitor/loginlog/index` | `monitor:loginlog:list` | 0 |
| 1730 | 1700 | 操作日志 | C | `operlog` / `monitor/operlog/index` | `monitor:operlog:list` | 0 |
| 1800 | 0 | 个人中心 | C | `profile` / `system/profile/index` | `system:profile:query` | 1（隐藏） |
| 1801 | 1800 | 个人资料修改 | F | — | `system:profile:edit` | 0 |
| 1900 | 0 | 接入示例 | M | `/demo` / — | — | 0 |
| 1910 | 1900 | 示例商品 | C | `product` / `demo/product/index` | `demo:product:list` | 0 |
| 1911 | 1910 | 商品新增 | F | — | `demo:product:add` | 0 |
| 1912 | 1910 | 商品编辑 | F | — | `demo:product:edit` | 0 |
| 1913 | 1910 | 商品删除 | F | — | `demo:product:remove` | 0 |

### 12.5 平台预置字典（G3 扩展）

除 §15 字典表结构外，种子脚本在 **平台租户**（`tenant_id=0`）预置：

| `dict_type` | `dict_name` | 用途 |
|---|---|---|
| `oss_service_provider` | OSS 服务商 | 文件存储配置页「服务商」下拉（`aliyun` / `tencent` / `huawei` / `qiniu` / `minio` / `other`） |

新开租户开通时由业务逻辑复制到该租户（与菜单副本策略一致）。

### 12.6 初始化明确不做的事

- **不自动创建业务部门**：新建租户后部门树为空，由租户管理员自行创建（部门空态文案见 [`./prd.md`](./prd.md) §8.3）。
- **不初始化业务数据**：`demo_product` 只建表，不预置数据（由 F-63 冒烟时创建）。
- **不预置租户级参数**：租户参数（F-06）使用平台默认值，租户未配置时回落到默认值。
- **`demo_product` 的完整字段字典由 G3 的 `demo` 模块定义**：本文件仅约束它必须含 `tenant_id`、5 个审计字段，且唯一索引为 `uk_tenant_product_code (tenant_id, product_code, del_flag)`（作为"新模块接入零改动权限内核"的样例）。

---

## 13. 枚举字典汇总

| 枚举组 | 取值 | 说明 | 使用字段 |
|---|---|---|---|
| 启用状态 | `0`=启用/正常、`1`=停用 | 租户/用户/角色/菜单/部门共用 | `sys_tenant.status`、`sys_user.status`、`sys_role.status`、`sys_menu.status`、`sys_dept.status` |
| 删除标记 | `0`=正常、`2`=已删除 | 不使用 `1` | 全部业务表 `del_flag` |
| 菜单类型 | `M`=目录、`C`=菜单、`F`=按钮 | — | `sys_menu.menu_type` |
| 显示状态 | `0`=显示、`1`=隐藏 | 隐藏仍注册路由 | `sys_menu.visible` |
| 数据范围 | `1`=全部数据、`2`=自定义部门、`3`=本部门、`4`=本部门及以下、`5`=仅本人 | 多角色取并集 | `sys_role.data_scope` |
| 性别 | `0`=未知、`1`=男、`2`=女 | — | `sys_user.gender` |
| 登录结果 | `0`=成功、`1`=失败 | — | `sys_login_log.status` |
| 操作结果 | `0`=正常、`1`=异常 | — | `sys_oper_log.status` |
| 业务类型 | `0`=其它、`1`=新增、`2`=修改、`3`=删除、`4`=授权、`5`=启停、`6`=强制下线 | — | `sys_oper_log.business_type` |

---

## 14. 待 G2 确认项（不阻塞 G1 冻结）

| 编号 | 事项 | 需求侧已定的部分 | 需 G2 决策的部分 |
|---|---|---|---|
| C-01 | `tenant_id=0` 菜单模板与租户副本的 `menu_id` 映射 | 租户创建时必须复制一份完整菜单副本，`perms` 不变 | 副本 `menu_id` 生成策略（自增/雪花）及模板升级后如何同步存量租户 |
| C-02 | 逻辑删除与唯一索引的冲突处理 | 同一租户内 `del_flag=0` 的 `username` 必须唯一 | 采用 `del_flag` 存删除序号，还是删除时给 `username` 追加后缀 |
| C-03 | 业务表缺 `create_by` 时 `data_scope=5`（仅本人）的判定字段 | 默认以 `create_by` 判定 | 是否需要 `@DataScope` 支持自定义字段名 |
| C-04 | 权限缓存 TTL 300 秒与"回收类变更 ≤5 秒生效" | 变更时主动失效，不依赖 TTL | 失效实现方式（本地事件 / Redis pub-sub / 版本号） |


---

## 15. 字典表（G3 回写，依据 CR-01）

> **G3 回写，依据 CR-01**（Lead 裁决 D-14）。G1 阶段本字典未定义字典表，而 PRD F-64 要求维护"字典类型 + 字典项"；G3 按裁决新增 2 张表，`sys_` 表由 **10 张增至 12 张**，DDL 已同步至 [`../02-design/db-schema.sql`](../02-design/db-schema.sql)（v1.1）。
> 本章节为**追加**，不修改 §1~§14 的任何既有定义；§1.4 表清单以本章节为准新增 2 行。

### 15.1 `sys_dict_type` 字典类型表

**用途**：维护字典类型，供前端下拉选项的"类型"维度使用（P2 下限：单表维护 + 前端下拉，不做缓存与批量导入）。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `dict_type_id` | bigint | 是 | 字典类型 ID（主键） | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | 不可修改 |
| `dict_type` | varchar(100) | 是 | 字典类型编码 | 租户内唯一 `uk_tenant_dict_type (tenant_id, dict_type, del_flag)`；格式 `^[a-z][a-z0-9_]*$`；**创建后不可修改**（编辑时出现返回 `A0205`） |
| `dict_name` | varchar(100) | 是 | 字典类型名称 | 长度 2–100 |
| `status` | char(1) | 是 | 状态 | `0`=启用、`1`=停用；默认 `0`；停用后前端下拉不再返回其字典项 |
| `remark` | varchar(500) | 否 | 备注 | 长度 ≤500 |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`，默认 `0` |

### 15.2 `sys_dict_data` 字典项表

**用途**：维护某个字典类型下的字典项（label/value），前端下拉直接消费。

| 字段名 | 类型 | 必填 | 含义 | 约束/索引建议 |
|---|---|---|---|---|
| `dict_data_id` | bigint | 是 | 字典项 ID（主键） | 主键 |
| `tenant_id` | bigint | 是 | 所属租户 | 不可修改 |
| `dict_type` | varchar(100) | 是 | 所属字典类型编码 | 必须已存在于 `sys_dict_type`（同租户、`del_flag=0`）；`idx_tenant_type (tenant_id, dict_type, sort)` |
| `dict_label` | varchar(100) | 是 | 字典项标签（前端展示文案） | 长度 1–100 |
| `dict_value` | varchar(100) | 是 | 字典项值 | 同类型内唯一 `uk_tenant_dict_value (tenant_id, dict_type, dict_value, del_flag)` |
| `sort` | int | 是 | 显示顺序 | 升序；默认 `0` |
| `status` | char(1) | 是 | 状态 | `0`=启用、`1`=停用；默认 `0`；停用项不出现在下拉（但仍可在管理页 C9 分页接口中查到并启用） |
| `remark` | varchar(500) | 否 | 备注 | 长度 ≤500 |
| `create_by` | bigint | 是 | 创建人 | 见 §1.3 |
| `create_time` | datetime | 是 | 创建时间 | 见 §1.3 |
| `update_by` | bigint | 否 | 修改人 | 见 §1.3 |
| `update_time` | datetime | 否 | 修改时间 | 见 §1.3 |
| `del_flag` | char(1) | 是 | 删除标记 | `0`/`2`，默认 `0` |

**约束**：

- 删除字典类型时若其下仍有 `del_flag=0` 的字典项 → 拒绝（`A0204`，提示"该字典下仍有字典项"）。
- 逻辑删除遵循 §1.3 与 tech-spec §12.2：`del_flag` 参与唯一索引，删除时把唯一业务列改写为 `LEFT(原值,N)+'_d'+LPAD(主键,7,'0')`。

### 15.3 与其它章节的关系

1. §1.4 表清单新增 2 行，本表为第 11、12 张 `sys_` 表；`demo_product` 仍为业务示例表。
2. 启动期表结构校验（F-62）同样覆盖这 2 张表：必须有 `tenant_id`，唯一索引必须以 `tenant_id` 为最左前缀。
3. 接口契约见 [`../02-design/api-contract.md`](../02-design/api-contract.md) §10（C1~C9，含 v1.3 新增的字典项分页 C9）。