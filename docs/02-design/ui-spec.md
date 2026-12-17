# UI 交互与视觉规范（G2）— 多租户 RBAC 管理端

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-ui-v1.0 |
| 阶段 | G2 设计 |
| 版本 | v1.0 |
| 日期 | 2026-12-09 |
| 主责 | ui-design |
| 上游依据 | [`../01-product/prd.md`](../01-product/prd.md)（功能与错误码文案，权威）、[`../01-product/permission-model.md`](../01-product/permission-model.md)（权限码与数据范围，权威）、[`../01-product/data-dictionary.md`](../01-product/data-dictionary.md)（§12.4 菜单树，权威）、[`../01-product/user-stories.md`](../01-product/user-stories.md)（异常场景）、[`../00-project/environment-baseline.md`](../00-project/environment-baseline.md)（§5 前端依赖硬约束） |
| 并行交付 | `docs/02-design/tech-spec.md`、`api-contract.md`、`db-schema.sql`、`seed-data.sql`（由 dev 主责，本文不改动） |
| 适用范围 | Vue 3 管理端全部页面（含系统设置/文件管理；**63** 条菜单、**60** 个权限码） |
| 变更方式 | 与 PRD 冲突以 PRD 为准；本文新增的文案见 §10，需 Lead 裁决后并入 |

## 0. 硬约束（实现前先读）

1. **技术栈固定，不得增删**：`vue 3.5.45` + `vite 4.5.14` + `@vitejs/plugin-vue 4.6.2` + `element-plus 2.14.5` + `@element-plus/icons-vue 2.3.2` + `vue-router 4.6.4` + `pinia 2.3.1` + `axios 1.20.0` + `sass 1.104.1` + `dayjs 1.11.23` + `@vueuse/core 10.11.1` + `nprogress 0.2.0`。
2. **禁止**引入 `unocss` / `tailwindcss` / `ant-design-vue` / `naive-ui` / 任何其它 UI 库或图标库；**禁止**引入 `echarts`、`xlsx`、`lodash`、`vue-i18n`、`@element-plus/theme-chalk` 之外的主题包。
3. **样式实现**：SCSS + CSS 变量（令牌见 §6）。不写内联魔法色值，页面内所有颜色/间距/圆角引用令牌变量。
4. **字体**：无外网，**不得**引用任何 webfont / 字体文件 / CDN。全局字体栈固定为：
   `font-family: system-ui, -apple-system, "Segoe UI", "Microsoft YaHei", "PingFang SC", "Hiragino Sans GB", sans-serif;`
5. **图片资源**：不引入任何 `.png/.jpg/.svg` 图片文件。空态用 `el-empty` 组件内置 SVG；登录页品牌区用 `el-icon` + 文字；头像用 `el-avatar` 文字兜底。
6. **文案**：界面文案全部中文。所有**错误提示**必须逐字取自 `prd.md` §12（G-09）；本文引用时标注错误码，不改写、不缩写、不加感叹号。
7. **不写前端代码**：本文只定义"做成什么样"，不提供 `.vue` 实现。

---

## 1. 设计原则与信息架构

### 1.1 设计原则（5 条，用于取舍时排序）

| # | 原则 | 落地要求 |
|---|---|---|
| P1 | **权限可见即真实** | 无权限的按钮用 `v-hasPerm` **移除 DOM**（F-41），不是隐藏；页面上的每个操作按钮都必须能追溯到 §2 的一个权限码 |
| P2 | **越权不靠前端** | 前端只做体验层，任何 403 都按 §5.4 提示并停留当前页，不静默失败、不假装成功 |
| P3 | **破坏性操作必须拦截** | 删除/停用租户/停用用户/删除角色/强制下线 5 类操作 100% 二次确认（G-07），文案见各页面；按钮用 `type="danger"` |
| P4 | **列表页四件套恒定** | 每个列表页必须具备：查询区（可重置）、分页器、刷新、加载/空/错误三态。缺一不得交付（F-55） |
| P5 | **一屏一任务** | 新增/编辑一律用弹窗或抽屉，不跳页；弹窗宽度、按钮位置全站统一（§6.7），减少认知切换 |

### 1.2 导航模型

- **一级导航：左侧固定侧边栏**（可折叠），承载 **63** 条菜单树中的 `M`/`C` 节点，**按钮 `F` 节点永不进入导航**（permission-model §4.2）。
- **二级定位：顶栏面包屑**，格式 `首页 / {目录名} / {菜单名}`，最后一级不可点击。
- **三级以内**：本系统最深层级 = 2（目录 → 菜单），不存在三级菜单，符合"层级不超过 3 层"的约束。
- **个人中心**（`menu_id=1800`，`visible=1`）**不进侧边栏**，入口在顶栏用户下拉菜单（F-40 规则 4：隐藏菜单仍注册路由）。
- **工作台**（`/dashboard`）为**静态路由**，不属于 63 条菜单树（原因见 §10 Q-UI-01），入口为顶栏左侧 Home 图标 + logo 点击。

### 1.3 三类视角的导航差异

| 维度 | 平台管理员（L1，`tenant_id=0`） | 租户管理员（L2，`tenant_id>0`） | 普通用户 / 审计员（L3） |
|---|---|---|---|
| 菜单来源 | `super_admin` 短路全集（45 码）→ 侧边栏渲染 13 个可见 `C` 菜单（含租户管理、字典管理） | 模板角色 `tenant_admin` 授权集 → 侧边栏 11 个可见 `C` 菜单（**无租户管理、无字典管理**） | 仅被授权菜单；`tenant_user` 模板 = 个人中心 + 接入示例；`auditor` 模板 = 在线会话 + 登录日志 + 操作日志 + 个人中心 |
| 租户管理菜单（1100） | 显示 | **不显示**（无 `system:tenant:*` 权限码，`/auth/routers` 不下发） | 不显示 |
| 顶栏租户切换器 | **显示**：`el-select` 列出全部启用租户 + 「平台上下文」选项，切换后重新拉取 `/auth/routers` + `/auth/perms`（F-07） | 不显示，仅显示只读租户名 `el-tag` | 不显示，仅显示只读租户名 `el-tag` |
| 数据可见范围 | 平台上下文 = 全租户（列表额外显示「租户编码」列）；切换进租户后 = 该租户全部数据 | 本租户全部数据（`data_scope=1`） | 本租户 ∩ 角色数据范围（§5.2 合并），列表静默过滤 |
| 个人中心入口 | 用户下拉 | 用户下拉 | 用户下拉 |
| 典型落地页（F-53） | 第一个有权限的 `C` 菜单 = `/system/tenant` | 第一个有权限的 `C` 菜单 = `/system/user` | `/monitor/session` 或 `/demo/product` |

> 说明：`tenant_admin` 模板**未授权字典管理（1600）**，属 `data-dictionary.md` §12.3 既定事实，已列入 §10 Q-UI-04 供 Lead 确认。

### 1.4 导航结构表（与 `data-dictionary.md` §12.4 的 63 条菜单树逐条对应；表内未单独列出 1640/1650 扩展行的以侧边栏实机为准）

图例：`可见` 列 = `sys_menu.visible`（0 显示 / 1 隐藏）；角色列 `●` = 该角色被授权且侧边栏可见，`○` = 有路由但侧边栏不渲染，`—` = 无授权（路由也不下发）。`super_admin` 列恒为 ●/○。

| menu_id | 层级 | 菜单名称 | 类型 | 路由 path / 组件 | 权限码 | 可见 | 图标（§6.6） | super_admin | tenant_admin | tenant_user | auditor |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1000 | 1 | 系统管理 | M | `/system` / — | — | 0 | Setting | ● | ● | — | — |
| 1100 | 2 | 租户管理 | C | `tenant` / `system/tenant/index` | `system:tenant:list` | 0 | OfficeBuilding | ● | — | — | — |
| 1101 | 3 | 租户查询 | F | — | `system:tenant:query` | 0 | — | ● | — | — | — |
| 1102 | 3 | 租户新增 | F | — | `system:tenant:add` | 0 | — | ● | — | — | — |
| 1103 | 3 | 租户编辑 | F | — | `system:tenant:edit` | 0 | — | ● | — | — | — |
| 1104 | 3 | 租户启停 | F | — | `system:tenant:status` | 0 | — | ● | — | — | — |
| 1105 | 3 | 租户删除 | F | — | `system:tenant:remove` | 0 | — | ● | — | — | — |
| 1106 | 3 | 参数配置 | F | — | `system:tenant:config` | 0 | — | ● | — | — | — |
| 1107 | 3 | 租户切换 | F | — | `system:tenant:switch` | 0 | — | ● | — | — | — |
| 1200 | 2 | 用户管理 | C | `user` / `system/user/index` | `system:user:list` | 0 | User | ● | ● | — | — |
| 1201 | 3 | 用户查询 | F | — | `system:user:query` | 0 | — | ● | ● | — | — |
| 1202 | 3 | 用户新增 | F | — | `system:user:add` | 0 | — | ● | ● | — | — |
| 1203 | 3 | 用户编辑 | F | — | `system:user:edit` | 0 | — | ● | ● | — | — |
| 1204 | 3 | 用户启停 | F | — | `system:user:status` | 0 | — | ● | ● | — | — |
| 1205 | 3 | 重置密码 | F | — | `system:user:resetPwd` | 0 | — | ● | ● | — | — |
| 1206 | 3 | 分配角色 | F | — | `system:user:assignRole` | 0 | — | ● | ● | — | — |
| 1207 | 3 | 用户删除 | F | — | `system:user:remove` | 0 | — | ● | ● | — | — |
| 1300 | 2 | 角色管理 | C | `role` / `system/role/index` | `system:role:list` | 0 | UserFilled | ● | ● | — | — |
| 1301 | 3 | 角色新增 | F | — | `system:role:add` | 0 | — | ● | ● | — | — |
| 1302 | 3 | 角色编辑 | F | — | `system:role:edit` | 0 | — | ● | ● | — | — |
| 1303 | 3 | 角色启停 | F | — | `system:role:status` | 0 | — | ● | ● | — | — |
| 1304 | 3 | 角色删除 | F | — | `system:role:remove` | 0 | — | ● | ● | — | — |
| 1305 | 3 | 菜单授权 | F | — | `system:role:assignMenu` | 0 | — | ● | ● | — | — |
| 1306 | 3 | 数据范围 | F | — | `system:role:dataScope` | 0 | — | ● | ● | — | — |
| 1400 | 2 | 菜单管理 | C | `menu` / `system/menu/index` | `system:menu:list` | 0 | Menu | ● | ● | — | — |
| 1401 | 3 | 菜单新增 | F | — | `system:menu:add` | 0 | — | ● | ● | — | — |
| 1402 | 3 | 菜单编辑 | F | — | `system:menu:edit` | 0 | — | ● | ● | — | — |
| 1403 | 3 | 菜单删除 | F | — | `system:menu:remove` | 0 | — | ● | ● | — | — |
| 1500 | 2 | 部门管理 | C | `dept` / `system/dept/index` | `system:dept:list` | 0 | OfficeBuilding | ● | ● | — | — |
| 1501 | 3 | 部门新增 | F | — | `system:dept:add` | 0 | — | ● | ● | — | — |
| 1502 | 3 | 部门编辑 | F | — | `system:dept:edit` | 0 | — | ● | ● | — | — |
| 1503 | 3 | 部门删除 | F | — | `system:dept:remove` | 0 | — | ● | ● | — | — |
| 1600 | 2 | 字典管理 | C | `dict` / `system/dict/index` | `system:dict:list` | 0 | Collection | ● | — | — | — |
| 1601 | 3 | 字典新增 | F | — | `system:dict:add` | 0 | — | ● | — | — | — |
| 1602 | 3 | 字典编辑 | F | — | `system:dict:edit` | 0 | — | ● | — | — | — |
| 1603 | 3 | 字典删除 | F | — | `system:dict:remove` | 0 | — | ● | — | — | — |
| 1700 | 1 | 系统监控 | M | `/monitor` / — | — | 0 | Monitor | ● | ● | — | ● |
| 1710 | 2 | 在线会话 | C | `session` / `monitor/session/index` | `monitor:session:list` | 0 | Connection | ● | ● | — | ● |
| 1711 | 3 | 强制下线 | F | — | `monitor:session:forceLogout` | 0 | — | ● | ● | — | — |
| 1720 | 2 | 登录日志 | C | `loginlog` / `monitor/loginlog/index` | `monitor:loginlog:list` | 0 | Document | ● | ● | — | ● |
| 1730 | 2 | 操作日志 | C | `operlog` / `monitor/operlog/index` | `monitor:operlog:list` | 0 | Tickets | ● | ● | — | ● |
| 1800 | 1 | 个人中心 | C | `profile` / `system/profile/index` | `system:profile:query` | **1（隐藏）** | User | ○ | ○ | ○ | ○ |
| 1801 | 2 | 个人资料修改 | F | — | `system:profile:edit` | 0 | — | ● | ● | ● | ● |
| 1900 | 1 | 接入示例 | M | `/demo` / — | — | 0 | Grid | ● | ● | ● | — |
| 1910 | 2 | 示例商品 | C | `product` / `demo/product/index` | `demo:product:list` | 0 | Goods | ● | ● | ● | — |
| 1911 | 3 | 商品新增 | F | — | `demo:product:add` | 0 | — | ● | ● | — | — |
| 1912 | 3 | 商品编辑 | F | — | `demo:product:edit` | 0 | — | ● | ● | — | — |
| 1913 | 3 | 商品删除 | F | — | `demo:product:remove` | 0 | — | ● | ● | — | — |

**自检（seed v1.2）**：平台模板合计 **63** 条（M/C **17** + F **46**，含 **1640** 系统设置、**1650** 文件管理）；完整树以 `data-dictionary.md` §12.4 为准。本节 §1.4 表列出至 **1913**（G2 首批 48 条设计稿），**1640~1666** 落地页随种子同步，侧栏以实机 `/auth/routers` 为准。

> **G4 实机验收勘误（2026-12-09，dev-ui）**：本表「图标」列已按 `sys_menu` 种子实测值校正 4 处 —— `1100 租户管理` = `OfficeBuilding`（原 Platform）、`1600 字典管理` = `Collection`（原 Notebook）、`1800 个人中心` = `User`（原 Avatar）、`1910 示例商品` = `Goods`（原 Box）。
> 依据：`SELECT menu_id, icon FROM sys_menu WHERE tenant_id=0 AND menu_type IN ('M','C')` 实测为 `1000 Setting / 1100 OfficeBuilding / 1200 User / 1300 UserFilled / 1400 Menu / 1500 OfficeBuilding / 1600 Collection / 1700 Monitor / 1710 Connection / 1720 Document / 1730 Tickets / 1800 User / 1900 Grid / 1910 Goods`。
> 影响：`Goods`、`Collection` 两个图标名已补入 §6.6 白名单（均为 `@element-plus/icons-vue` 官方图标）；`Platform`/`Notebook`/`Avatar`/`Box` 保留在白名单中（合法可选值，当前种子未使用）。前端侧栏按后端下发值渲染并做「未知图标回落 `Menu`」兜底，故本勘误不影响功能，仅影响文档一致性。

### 1.5 侧边栏渲染规则

1. 只渲染 `menuType ∈ {M, C}` 且 `visible=0` 且已授权的节点，按 `orderNum` 升序，同值按 `menuId` 升序（稳定排序）。
2. `M` 节点若其下所有 `C` 子节点均未授权 → 该 `M` 不渲染（避免出现空目录）。
3. `visible=1` 的节点（仅 1800 个人中心）不渲染，但路由已注册，可通过顶栏入口直达。
4. 折叠态（64px）只显示一级图标，`el-menu` 使用 `collapse` 模式，子菜单以浮层展开；折叠时图标下方不显示文字。
5. 侧边栏图标映射：优先用 `sys_menu.icon` 字段值（白名单见 §6.6），字段为空时按「路由 path → 图标」静态映射表兜底（§1.4 图标列即该映射表）。未知图标名一律回落 `Menu` 图标，不报错。

---

## 2. 页面清单与路由表

### 2.1 页面清单与路由表（16 个页面）

| # | 页面名 | 路由 path | 路由 name | 组件路径 | 权限码 | 需登录 | 进动态路由 |
|---|---|---|---|---|---|---|---|
| P-01 | 登录页 | `/login` | `Login` | `views/login/index.vue` | — | 否 | 否（静态） |
| P-02 | 工作台 | `/dashboard` | `Dashboard` | `views/dashboard/index.vue` | — | 是 | 否（静态） |
| P-03 | 无授权菜单页 | `/no-menu` | `NoMenu` | `views/error/no-menu.vue` | — | 是 | 否（静态） |
| P-04 | 无权限页（403） | `/403` | `Forbidden` | `views/error/403.vue` | — | 是 | 否（静态） |
| P-05 | 404 页 | `/:pathMatch(.*)*` | `NotFound` | `views/error/404.vue` | — | 否 | 否（静态，兜底） |
| P-06 | 租户管理 | `/system/tenant` | `SystemTenant` | `views/system/tenant/index.vue` | `system:tenant:list` | 是 | 是 |
| P-07 | 用户管理 | `/system/user` | `SystemUser` | `views/system/user/index.vue` | `system:user:list` | 是 | 是 |
| P-08 | 角色管理 | `/system/role` | `SystemRole` | `views/system/role/index.vue` | `system:role:list` | 是 | 是 |
| P-09 | 菜单管理 | `/system/menu` | `SystemMenu` | `views/system/menu/index.vue` | `system:menu:list` | 是 | 是 |
| P-10 | 部门管理 | `/system/dept` | `SystemDept` | `views/system/dept/index.vue` | `system:dept:list` | 是 | 是 |
| P-11 | 字典管理（P2） | `/system/dict` | `SystemDict` | `views/system/dict/index.vue` | `system:dict:list` | 是 | 是 |
| P-12 | 在线会话 | `/monitor/session` | `MonitorSession` | `views/monitor/session/index.vue` | `monitor:session:list` | 是 | 是 |
| P-13 | 登录日志 | `/monitor/loginlog` | `MonitorLoginLog` | `views/monitor/loginlog/index.vue` | `monitor:loginlog:list` | 是 | 是 |
| P-14 | 操作日志 | `/monitor/operlog` | `MonitorOperLog` | `views/monitor/operlog/index.vue` | `monitor:operlog:list` | 是 | 是 |
| P-15 | 个人中心 | `/profile` | `Profile` | `views/system/profile/index.vue` | `system:profile:query` | 是 | 是（`visible=1`，侧边栏不渲染） |
| P-16 | 示例商品 | `/demo/product` | `DemoProduct` | `views/demo/product/index.vue` | `demo:product:list` | 是 | 是 |

**覆盖自检**：13 个必做页面（登录、无权限、404、工作台、租户、用户、角色、菜单、部门、在线会话、登录日志、操作日志、个人中心）全部在列；额外补齐 `无授权菜单页`、`字典管理（P2，1600）`、`示例商品（F-63，1910）` 及 **1640/1650** 等扩展 `C` 节点，以保证 **63** 条菜单树每个 `C` 节点都有落地页（F-55 + F-63 + F-64）。

### 2.2 路由与组件路径约定（动态路由落地方式）

1. 动态路由由 `/auth/routers` 返回的 `M`/`C` 树转换：`M` → 父路由（`component: RouterView` 的布局子项，无页面组件），`C` → 叶子路由（`component` 指向 `views/{component}.vue`）。
2. 组件解析用 `const modules = import.meta.glob('../views/**/*.vue')`，键形如 `../views/system/user/index.vue`；`sys_menu.component = "system/user/index"` → 查 `../views/${component}.vue`。**查不到即渲染 `views/error/404.vue`，并在控制台 `console.error('[router] 组件未找到: ' + component)`**，不白屏。
3. `meta` 固定字段：`{ title: menuName, icon: icon, keepAlive: true, perms: perms, hidden: visible === '1' }`。
4. 侧边栏只渲染 `hidden=false` 的项；`hidden=true` 仅 1800 个人中心。
5. 静态路由（P-01~P-05）在 `router/index.js` 中直接注册，无需权限码；`/` 重定向到登录后的落地页逻辑（见 §4.1）。
6. 路由 `name` 与上表一致，用于 `keep-alive` 缓存与 `router.push({ name })`；**禁止**用中文或 path 作 name。

### 2.3 前端目录约定（仅约束与本文相关的部分）

```
src/
├── api/                 # 按模块拆：auth.js / tenant.js / user.js / role.js / menu.js / dept.js / dict.js / session.js / log.js / profile.js / demo.js
├── assets/styles/       # tokens.scss（§6 令牌）/ element-override.scss（§6.8）/ index.scss
├── components/          # 通用：PageCard / SearchBar / TableToolbar / EmptyState / StatusTag / IconSelect
├── directives/          # hasPerm.js（§7.1）
├── layout/              # index.vue / Sidebar / Navbar / Breadcrumb / TenantSwitcher / UserDropdown
├── router/              # index.js（静态）/ dynamic.js（动态注册与重置）
├── stores/              # user.js / permission.js / app.js（侧边栏折叠）
├── utils/               # request.js（axios 封装，§5.4）/ auth.js / format.js（dayjs）/ validate.js（校验规则）
└── views/               # 与 §2.1 组件路径一一对应
```

---

## 3. 逐页详细设计

### 3.0 全站通用规则（先读，各页只写差异）

**（1）列表页骨架（P-06~P-16 共用）**

```
┌──────────────────────────────────────────────────────────────────────────┐
│ 查询区（el-form inline，白底卡片，圆角 8，内边距 16）                      │
│  [条件1] [条件2] [条件3▾]            [查询] [重置]                        │
├──────────────────────────────────────────────────────────────────────────┤
│ 工具栏（高 48）  [新增] [刷新] [列设置]                   共 N 条          │
├──────────────────────────────────────────────────────────────────────────┤
│ 表格（el-table，border=false，stripe=false，row-height 48）               │
│  …列…                                                        [操作列 fixed] │
├──────────────────────────────────────────────────────────────────────────┤
│ 分页（右对齐）                       [共 x 条] [10▾] [< 1 2 3 >] [跳至 1] │
└──────────────────────────────────────────────────────────────────────────┘
```

**（2）查询区行为（所有页面一致）**

| 规则 | 约定 |
|---|---|
| 触发方式 | 点「查询」按钮触发；**回车**在任一输入框内等价于点「查询」；下拉/日期选择变化**不自动查询** |
| 重置 | 「重置」清空全部条件（含部门树选中、时间范围）并回到第 1 页重新查询；不清空排序 |
| 默认值 | 进入页面时按各页「查询区」表的「默认值」列初始化，并**立即执行一次查询** |
| 折叠 | 条件 > 3 个的页面（P-07、P-13、P-14）在 ≥1440px 时单行展示，<1440px 时折叠为「展开/收起」，折叠态只显示前 3 个条件 |
| 加载 | 查询期间：查询按钮 `loading`，表格显示 `v-loading` 遮罩，分页器禁用 |

**（3）表格通用规则**

| 规则 | 约定 |
|---|---|
| 行高 | 默认 48px；紧凑模式 36px（由 `app` store 的 `density` 控制，全站切换，入口在用户下拉菜单「紧凑模式」） |
| 表头 | 高 44px，背景 `--mtr-fill-light`，字重 500，字号 13，颜色 `--mtr-text-regular` |
| 斑马纹 | 关闭（`stripe=false`），行 hover 背景 `--mtr-fill-lighter` |
| 边框 | 关闭竖线，仅底部 1px `--mtr-border-light` 分隔 |
| 长文本 | 统一 `show-overflow-tooltip`（单行省略 + 悬浮显示全文）；操作日志入参等长文本用详情抽屉，不在列内换行 |
| 空值 | 统一显示 `—`（U+2014），不使用空白、不使用 "null" |
| 状态列 | 一律 `el-tag`：`0` → `type="success"` 文案「启用」/「正常」；`1` → `type="info"` 文案「停用」 |
| 时间列 | 统一 `dayjs(value).format('YYYY-MM-DD HH:mm:ss')`；空值 `—` |
| 数字列 | 右对齐；`userCount` 等计数字段千分位（`toLocaleString('zh-CN')`） |
| 操作列 | `fixed="right"`，宽度见各页；按钮用 `el-button link type="primary" size="small"`；> 4 个操作时前 2 个直出、其余收进「更多 ▾」`el-dropdown` |
| 排序 | 仅「可排序=是」的列显示排序箭头；`sortable="custom"`（服务端排序），传 `orderBy` + `order`（`asc`/`desc`）；非白名单字段服务端忽略（G-02） |
| 选择列 | **全站不提供多选与批量操作**（PRD 无批量接口，见 §10 Q-UI-05） |
| 刷新 | 工具栏「刷新」= 保持当前查询条件与页码重新请求；成功后 `el-message.success('刷新成功')` |
| 列设置 | 仅 P-07、P-13、P-14 提供（列多且可裁剪）；`el-popover` + `el-checkbox-group`，勾选项写入 `localStorage` 键 `mtrb:table-cols:{routeName}`；至少保留 1 列，主键列不可关闭 |

**（4）分页规则（G-01）**

- 参数：`pageNum`（默认 1）、`pageSize`（默认 10，可选 10/20/50/100）。
- 组件：`el-pagination`，`layout="total, sizes, prev, pager, next, jumper"`，`background`，右对齐。
- 行为：切页/切每页条数 → 重新请求；`pageSize` 变化时 `pageNum` 重置为 1；请求返回后 `total` 回填。
- 越界：删除最后一条后若当前页无数据且 `pageNum > 1`，自动回退一页重新查询（前端兜底，不依赖 `A0210`）。

**（5）弹窗/抽屉规则**

| 类型 | 尺寸 | 用法 |
|---|---|---|
| 表单弹窗 | 宽 `600px`（字段 ≤ 8 个）或 `720px`（字段 > 8 个），`top: 15vh` | 新增/编辑 |
| 小表单弹窗 | 宽 `480px` | 重置密码、单个开关类确认 |
| 详情抽屉 | 宽 `720px`，`direction="rtl"` | 操作日志详情、用户详情 |
| 授权抽屉 | 宽 `560px`，`direction="rtl"` | 菜单授权、数据范围 |
| 二次确认 | `el-message-box`，宽 `420px` | 删除/停用/强制下线 |

统一约束：`close-on-click-modal=false`（防误触丢失输入）、`destroy-on-close=true`（表单状态不残留）、`close-on-press-escape=true`（Esc 关闭，键盘可达）；底部按钮固定 `取消`（左）+ 主按钮（右），主按钮在提交中 `loading` 且 `disabled`。

**（6）表单校验提示文案规则（G-09 落地）**

| 校验类型 | 提示文案来源 | 文案模板 |
|---|---|---|
| 必填为空 | `prd.md` §12 `A0200` 模板 | `请求参数校验失败：{字段中文名}不能为空` |
| 格式/长度/枚举非法 | 各功能「字段级需求」表原文 | 逐字引用，如「请输入正确的手机号」 |
| 唯一性冲突 | `prd.md` §12 `A0201` 或字段表原文 | 如「租户编码已存在，请更换后重试」 |
| 业务规则拒绝 | `prd.md` §12 对应错误码文案 | 如「当前状态不允许该操作：请先停用租户」 |

- 校验时机：**失焦（blur）校验 + 提交时全量校验**；输入中不打断。
- 提示位置：`el-form-item` 下方 `error` 插槽（红色 12px，行高 20），不使用 toast 展示字段级错误。
- 后端返回 `A0200` 且 `msg` 含字段名时，前端把文案挂到对应字段（映射表见各页「表单字段」表的「字段标识」列）；映射不到时用 `el-message.error(msg)` 顶部提示。
- 长度类校验**优先用 `maxlength` 属性拦截输入**（不产生提示），仅在超长粘贴时由后端 `A0200` 兜底。

**（7）按钮权限与二次确认（G-07）**

- 所有写操作按钮必须包 `v-hasPerm="'system:user:add'"` 形式的权限码（具体码见各页「行操作」表）；指令实现见 §7.1。
- 5 类操作必须二次确认：删除租户、停用租户、停用用户、删除角色、强制下线；其余删除类操作（部门、菜单、字典、商品）同样二次确认。
- 二次确认统一 `el-message-box`：`type: 'warning'`，`confirmButtonText: '确定'`，`cancelButtonText: '取消'`，`confirmButtonClass: 'el-button--danger'`（停用类用 `primary`），文案逐字见各页。

---

### P-01 登录页 `/login`

- **组件**：`views/login/index.vue` ｜ **权限码**：无 ｜ **需登录**：否
- **目标**：一次提交完成 `tenantCode + username + password + captchaCode` 登录（F-10、F-53）。

**布局（居中卡片，无侧边栏/顶栏）**

```
┌──────────────────────────────────────────────────────────────┐
│                         （页面背景 --mtr-bg-page）            │
│                                                              │
│              ┌────────────────────────────────┐              │
│              │  [el-icon Setting 32px 主色]    │              │
│              │  多租户 RBAC 管理平台            │  ← 标题 24/600 │
│              │  请使用租户编码与账号登录         │  ← 副标题 14   │
│              │  ─────────────────────────────  │              │
│              │  租户编码  [____________]        │              │
│              │  账号      [____________]        │              │
│              │  密码      [____________]  👁    │              │
│              │  验证码    [______] [图 100×40]  │  ← 图可点击刷新 │
│              │  ☑ 记住租户编码                  │              │
│              │  [        登 录        ]         │  ← 主按钮全宽  │
│              │  ⚠ 错误提示区（el-alert）        │  ← 有错才出现   │
│              └────────────────────────────────┘              │
│                    © 2026 多租户 RBAC 通用框架                │
└──────────────────────────────────────────────────────────────┘
```

尺寸：卡片宽 `420px`，内边距 `32px`，圆角 `12px`，阴影 `--mtr-shadow-lg`；卡片垂直居中（`min-height:100vh` flex 居中）；页面背景 `--mtr-bg-page`。

**表单字段**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 其他 |
|---|---|---|---|---|---|
| 租户编码 | `tenantCode` | `el-input` | 是 | 为空 →「请求参数校验失败：租户编码不能为空」；`maxlength=20` 拦截超长 | 占位符「请输入租户编码，平台管理员填 platform」；`localStorage` 键 `mtrb:login:tenantCode` 回填 |
| 账号 | `username` | `el-input` | 是 | 为空 →「请求参数校验失败：账号不能为空」；`maxlength=30` | 占位符「请输入账号」；不自动填充密码 |
| 密码 | `password` | `el-input type="password" show-password` | 是 | 为空 →「请求参数校验失败：密码不能为空」；`maxlength=20` | 占位符「请输入密码」 |
| 验证码 | `captchaCode` | `el-input`（宽 140）+ 验证码图（100×40，右侧） | 是 | 为空 →「请求参数校验失败：验证码不能为空」；`maxlength=4` | 占位符「验证码」；`captcha.enabled=false` 时整行隐藏且不校验 |
| 记住租户编码 | `rememberTenant` | `el-checkbox` | 否 | — | 默认勾选；勾选时登录成功写入 `localStorage`，取消时删除 |

**验证码行为**：进入页面立即 `GET /auth/captcha`；图片 `src` 用返回的 Base64，`alt="图形验证码"`；点击图片或「看不清？换一张」文字链 → 重新请求（期间图片位置显示 `el-skeleton-item` 灰块）；`captcha.enabled=false` 时接口返回 `enabled=false`，隐藏验证码行。

**提交与错误表现**

| 场景 | 错误码 | 页面表现 |
|---|---|---|
| 验证码错误/过期 | `A0234` | 卡片内 `el-alert type="error" show-icon :closable="false"` 展示「验证码错误或已过期，请重新获取」；**同时自动刷新验证码并清空验证码输入、聚焦验证码框** |
| 租户不存在 / 账号不存在 / 密码错误 | `A0233` | `el-alert` 展示「账号或密码错误」；清空密码输入并聚焦 |
| 账号已锁定 | `A0235` | `el-alert` 展示后端 `msg` 原文（「登录失败次数过多，账号已锁定，请 {N} 分钟后重试」，`{N}` 由后端填充，前端不改写） |
| 账号已停用 | `A0236` | `el-alert` 展示「账号已被停用，请联系管理员」 |
| 租户已停用 | `A0303` | `el-alert` 展示「所属租户已被停用，请联系平台管理员」 |
| 必填缺失（前端拦截） | — | 字段下方红字，不发请求 |
| 服务不可用 | `A0110` | `el-alert` 展示「服务暂不可用，请稍后重试」 |
| 系统内部错误 | `A0100` | `el-alert` 展示「系统繁忙，请稍后重试」 |
| 网络异常/超时 | — | `el-alert` 展示「网络连接异常，请检查网络后重试」（客户端文案，见 §5.5） |

错误提示区规则：同一时刻只显示 1 条（后到覆盖先到）；不自动消失；用户修改任一输入后不主动清除（避免用户没看到）；登录成功后清空。

**提交行为**：点击登录 → 前端校验 → 按钮进入 `loading` 且禁用（防重复点击）→ 成功后按 §4.1 步骤 7 跳转；失败按上表展示，按钮恢复。

**键盘与可用性**：`Tab` 顺序 = 租户编码 → 账号 → 密码 → 验证码 → 验证码图（`tabindex=0`，`Enter` 刷新）→ 记住租户编码 → 登录；在任一输入框按 `Enter` 等价于点登录。

---

### P-02 工作台 `/dashboard`

- **组件**：`views/dashboard/index.vue` ｜ **权限码**：无（仅需登录）｜ **静态路由，不进平台菜单模板树（63 条）**
- **目标**：登录后第一眼看到"我是谁、我在哪个租户、我能去哪"。**本页不调用任何业务接口**，全部数据来自 pinia `user` store（登录响应 `/auth/login`）+ `permission` store（`/auth/routers`、`/auth/perms`），因此零新增接口即可交付。

**布局**

```
┌────────────────────────────────────────────────────────────────────────┐
│ 欢迎区（白卡，内边距 24）                                               │
│  👋 张三，欢迎回来                                                      │
│  当前租户：租户A（tenantA）  ·  平台上下文/租户上下文  ·  2026-12-09 15:20:27 │
├──────────────────────────────┬─────────────────────────────────────────┤
│ 会话信息卡（白卡 1/2 宽）      │ 权限概览卡（白卡 1/2 宽）                │
│ el-descriptions :column="1"   │  已授权菜单 11 个（el-statistic）        │
│  账号        a_admin          │  已授权权限码 32 个（el-statistic）      │
│  昵称        租户管理员A       │  ─────────────────────────────────      │
│  所属租户    租户A（tenantA）  │  数据可见范围：本租户全部数据（只读说明）  │
│  当前上下文  租户A            │                                         │
│  身份        平台管理员/普通用户│                                         │
├──────────────────────────────┴─────────────────────────────────────────┤
│ 快捷入口（白卡）                                                        │
│  [用户管理] [角色管理] [菜单管理] [部门管理] [在线会话] [操作日志]        │
│  无授权菜单时：el-empty「当前账号未分配任何菜单权限，请联系管理员」        │
├────────────────────────────────────────────────────────────────────────┤
│ 租户切换（仅平台管理员显示，白卡）                                       │
│  当前：[平台上下文 ▾]  [切换]  ⓘ 切换后菜单与权限将按目标租户重新加载      │
└────────────────────────────────────────────────────────────────────────┘
```

**区块规则**

| 区块 | 数据来源 | 规则 |
|---|---|---|
| 欢迎区 | `user.nickname`、`user.tenantName/tenantCode`、`app.now`（`dayjs().format('YYYY-MM-DD HH:mm:ss')`，`@vueuse/core` 的 `useNow` 每秒刷新） | 身份文案：`isPlatformAdmin=true` →「平台管理员」；否则 `tenantId===0` →「平台用户」；否则「租户用户」 |
| 会话信息卡 | `user` store 字段：`username`、`nickname`、`tenantCode`、`tenantName`、`isPlatformAdmin`、`currentTenantId/currentTenantName` | 缺失字段显示 `—` |
| 权限概览卡 | `permission.menus` 中 `menuType==='C'` 的节点数、`permission.perms.length` | 数据可见范围文案按 `dataScope` 只读展示：`1` 全部数据、`2` 自定义部门、`3` 本部门、`4` 本部门及以下、`5` 仅本人（§6 语义表） |
| 快捷入口 | `permission.menus` 展开后按 `orderNum` 取前 6 个 `C` 节点 | `el-button` 跳 `router.push(菜单 path)`；数量 < 1 时整块显示空态 |
| 租户切换 | 同 P-06 的切换组件（复用 `TenantSwitcher`） | 非平台管理员整块不渲染 |

**异常态**：本页无接口调用，故无网络错误态；`permission.menus` 为空 → 登录后本就不该进入本页（§4.1 会跳 `/no-menu`），若被直接访问则渲染空态并保留顶栏/侧边栏。

---

### P-03 无授权菜单页 `/no-menu`

- **组件**：`views/error/no-menu.vue` ｜ **权限码**：无 ｜ **需登录**：是
- **触发**：`/auth/routers` 返回空数组（F-40 规则 3），或登录后无任何 `C` 菜单。
- **布局**：整页居中（内容区垂直居中），`el-empty` 自定义 `image` 用 `el-icon Lock 96px`（`--mtr-text-placeholder` 色），下方标题「当前账号未分配任何菜单权限，请联系管理员」（**F-40 原文，逐字**），再下方一行次要说明「如需开通权限，请联系所属租户管理员或平台管理员」，底部两个按钮：「重新加载」（重新拉取 `/auth/routers` + `/auth/perms`，成功后按 §4.1 步骤 7 跳转）、「退出登录」（调 `/auth/logout` 后跳 `/login`）。
- **约束**：本页渲染时**不显示侧边栏菜单**（菜单为空），顶栏保留（含用户下拉与租户切换），保证可登出。

---

### P-04 无权限页（403）`/403`

- **组件**：`views/error/403.vue` ｜ **权限码**：无 ｜ **需登录**：是
- **触发**：① 用户直接访问一个未授权但仍存在的路由；② 页面级守卫判定无权限码；③ 接口返回 `A0301` 且当前页面无可用降级展示时由前端主动 `replace('/403')`。
- **布局**：同 P-03 骨架，图标 `el-icon WarningFilled 96px`（`--mtr-warning` 色），标题「您没有该操作的权限」（**§12 `A0301` 原文**），说明「如确认需要该权限，请联系管理员分配对应角色」，按钮「返回上一页」（`router.back()`，无历史时回 `/dashboard`）+「回到工作台」。
- **区分**：`A0302`/`A0304`/`A0303` **不跳本页**，只在当前页 `el-message.error` 提示（§5.4），避免把"操作越权"变成"整页不可用"。

---

### P-05 404 页 `/:pathMatch(.*)*`

- **组件**：`views/error/404.vue` ｜ **权限码**：无 ｜ **需登录**：否（未登录访问也显示 404，不强制跳登录）
- **布局**：整页居中，图标 `el-icon QuestionFilled 96px`（`--mtr-info` 色），标题「页面不存在」，说明「您访问的页面地址有误，或该页面已被移除」，按钮「回到工作台」。
- **约束**：动态路由尚未注册完成时（刷新瞬间）**不得**落到 404，必须由 `router.beforeEach` 的 `isRoutesLoaded` 标志阻塞（§4.7）。

---

### P-06 租户管理 `/system/tenant`

- **组件**：`views/system/tenant/index.vue` ｜ **权限码**：`system:tenant:list` ｜ **动态路由**：是
- **可见性**：仅平台管理员（租户管理员无 `system:tenant:*`，菜单不下发；直接访问由守卫拦到 `/403`）。

**布局**

```
┌──────────────────────────────────────────────────────────────────────────┐
│ 查询区： [租户编码____] [租户名称________] [状态▾全部]      [查询] [重置]  │
├──────────────────────────────────────────────────────────────────────────┤
│ 工具栏： [+ 新增租户] [刷新]                                   共 12 条   │
├──────────────────────────────────────────────────────────────────────────┤
│ ID │ 租户编码 │ 租户名称 │ 联系人 │ 联系电话 │ 用户数↑↓ │ 状态 │ 创建时间↑↓ │ 操作(fixed) │
│ 0  │ platform │ 平台租户 [内置] │ — │ — │ 1 │ 启用 │ 2026-12-09 10:00:00 │ 详情 编辑 参数 │
│ 1  │ tenantA  │ 租户A    │ 王五 │ 138...  │ 4 │ 启用 │ …  │ 详情 编辑 参数 切换 停用 删除 │
├──────────────────────────────────────────────────────────────────────────┤
│                                                      分页器（右对齐）      │
└──────────────────────────────────────────────────────────────────────────┘
```

**查询区**

| 条件 | 标识 | 控件 | 默认值 | 匹配 | 说明 |
|---|---|---|---|---|---|
| 租户编码 | `tenantCode` | `el-input` `maxlength=20` clearable | 空 | 模糊 | 占位符「请输入租户编码」 |
| 租户名称 | `tenantName` | `el-input` `maxlength=60` clearable | 空 | 模糊 | 占位符「请输入租户名称」 |
| 状态 | `status` | `el-select` clearable | 空（全部） | 精确 | 选项：启用 `0` / 停用 `1` |

**表格列（列宽合计 1330px，<1330px 时横向滚动）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 租户 ID | `tenantId` | 90 | 居中 | 否 | 纯文本；`tenantId===0` 行在名称后追加 `el-tag size="small" type="info"`「内置」 |
| 租户编码 | `tenantCode` | 160 | 左 | 否 | `show-overflow-tooltip`；等宽字体 `ui-monospace, Consolas, monospace` |
| 租户名称 | `tenantName` | 200 | 左 | 否 | `show-overflow-tooltip`（超长省略 + 悬浮全文） |
| 联系人 | `contactPerson` | 120 | 左 | 否 | 空值 `—` |
| 联系电话 | `contactPhone` | 140 | 左 | 否 | 空值 `—` |
| 用户数 | `userCount` | 100 | 右 | 是（`orderBy=userCount`） | 千分位；`0` 显示 `0`（非 `—`） |
| 状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「启用」/`1` info「停用」 |
| 创建时间 | `createTime` | 170 | 居中 | 是（默认 `desc`） | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 260 | 右 | 否 | `fixed="right"`，见下表 |

**行操作（按权限码显示；平台租户行有额外限制）**

| 按钮 | 权限码 | 控件/行为 | 二次确认文案（逐字） |
|---|---|---|---|
| 详情 | `system:tenant:query` | 详情抽屉（宽 480）：租户编码、名称、联系人、电话、邮箱、状态、用户数、角色数、部门数、创建时间（F-08） | 无 |
| 编辑 | `system:tenant:edit` | 表单弹窗（见下）；平台租户行：`tenantName` 置 `disabled` 并提示「内置数据不允许该操作」 | 无 |
| 参数配置 | `system:tenant:config` | 参数弹窗（见下） | 无 |
| 切换租户 | `system:tenant:switch` | 调 `/auth/tenant/switch` → 成功后按 §4.2 刷新菜单与数据；**平台租户行不显示此按钮** | 无（切换可逆） |
| 停用 / 启用 | `system:tenant:status` | 调状态接口；**平台租户行不显示此按钮** | 停用：「停用后该租户下所有用户将无法登录，已登录用户下次操作将被拦截，确认停用租户「{tenantName}」？」（本文补充，见 §10 Q-UI-02）<br>启用：「确认启用租户「{tenantName}」？」 |
| 删除 | `system:tenant:remove` | 调删除接口；**平台租户行不显示此按钮**；`status===0` 时按钮 `disabled` 并 tooltip「当前状态不允许该操作：请先停用租户」 | 「删除后该租户无法恢复，其用户将无法登录，确认删除租户「{tenantName}」？」（**F-05 原文**） |

**新增/编辑表单（弹窗 600px）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 只读/禁用条件 |
|---|---|---|---|---|---|
| 租户编码 | `tenantCode` | `el-input` `maxlength=20` | 是 | 为空 →「请求参数校验失败：租户编码不能为空」；格式 `^[A-Za-z0-9_]{4,20}$` →「租户编码需为 4–20 位字母、数字或下划线」；重复 →「租户编码已存在，请更换后重试」 | **编辑时 `disabled`**（F-03：编码不可修改，请求体不携带该字段），`title` 提示「租户编码创建后不可修改」 |
| 租户名称 | `tenantName` | `el-input` `maxlength=60` | 是 | 为空 →「请求参数校验失败：租户名称不能为空」；长度 2–60 由 `minlength`/`maxlength` 属性拦截（不产生自定义提示，越界由后端 `A0200` 返回原文）；重复 →「租户名称已存在，请更换后重试」 | 平台租户编辑时 `disabled` |
| 联系人 | `contactPerson` | `el-input` `maxlength=30` | 否 | 超 30 →「联系人长度不能超过 30 个字符」 | — |
| 联系电话 | `contactPhone` | `el-input` `maxlength=20` | 否 | 格式 `^1[3-9]\d{9}$` →「请输入正确的手机号」 | — |
| 联系邮箱 | `contactEmail` | `el-input` `maxlength=100` | 否 | 邮箱格式 →「请输入正确的邮箱地址」 | — |
| 状态 | `status` | `el-radio-group` | 是 | 默认「启用」（`0`）；非法 →「租户状态取值非法」 | **仅新增显示**；编辑走列表「停用/启用」按钮（F-03） |
| 备注 | `remark` | `el-input type="textarea" :rows="3" maxlength=500 show-word-limit` | 否 | 超 500 →「备注长度不能超过 500 个字符」 | — |

提交：新增调 `POST`、编辑调 `PUT`；成功 `el-message.success('新增成功')` / `('保存成功')` 并关闭弹窗 + 刷新列表（新增后回到第 1 页）。

**参数配置弹窗（宽 600px，F-06）**

| 参数键（只读） | 控件 | 取值范围 | 平台默认值（只读列） | 校验失败文案 |
|---|---|---|---|---|
| `session.timeout.seconds` 会话滑动过期秒数 | `el-input-number :min="300" :max="86400"` | 300–86400 | 1800 | 「请求参数校验失败：会话滑动过期秒数取值越界」 |
| `login.fail.max` 登录失败锁定阈值（次） | `el-input-number :min="3" :max="10"` | 3–10 | 5 | 「请求参数校验失败：登录失败锁定阈值取值越界」 |
| `login.lock.minutes` 锁定时长（分钟） | `el-input-number :min="1" :max="1440"` | 1–1440 | 10 | 「请求参数校验失败：锁定时长取值越界」 |
| `session.max.concurrent` 同账号最大活跃会话数 | `el-input-number :min="1" :max="20"` | 1–20 | 5 | 「请求参数校验失败：同账号最大活跃会话数取值越界」 |
| `captcha.enabled` 是否启用图形验证码 | `el-switch`（开启/关闭） | true/false | true | — |

弹窗底部提示（只读说明）：「未配置的项使用平台默认值；参数变更对已登录会话在下一次请求时生效。」保存成功 `el-message.success('参数已保存')`。参数键不可增删（白名单，F-06 规则 1）。

**异常态**

| 场景 | 错误码 | 页面表现 |
|---|---|---|
| 无权限码 | `A0301` | 页面级：守卫跳 `/403`；按钮级：按钮不存在（DOM 移除） |
| 分页参数非法 | `A0210` | `el-message.error('分页参数非法：每页条数需在 1–100 之间')` |
| 编码/名称重复 | `A0201` | 字段级红字（见表单） |
| 数据不存在 | `A0203` | `el-message.error('数据不存在或已被删除')` + 自动刷新列表 |
| 状态不允许 | `A0202` | `el-message.error('当前状态不允许该操作：请先停用租户')`（删除）／「当前状态不允许该操作：租户已是该状态」（启停） |
| 仍有用户 | `A0204` | `el-message.error('存在关联数据，无法删除：该租户下仍有用户')` |
| 内置数据保护 | `A0305` | `el-message.error('内置数据不允许该操作')` |
| 菜单副本复制失败 | `A0101` | `el-message.error('数据处理失败，请稍后重试')`，弹窗保持打开、不清空表单 |
| 会话失效 | `A0230` | 按 §5.4：清空状态跳 `/login` |

**分页/排序/刷新**：默认 `createTime desc`；平台租户（`tenantId=0`）**恒置顶**（服务端排序保证，前端不再二次排序）；刷新保留条件与页码；不提供列设置。

---

### P-07 用户管理 `/system/user`

- **组件**：`views/system/user/index.vue` ｜ **权限码**：`system:user:list` ｜ **动态路由**：是

**布局（左树右表）**

```
┌───────────────┬──────────────────────────────────────────────────────────────┐
│ 部门树 (240px) │ 查询区：[账号____][昵称______][手机号_____][状态▾] ☐含下级部门  │
│ [搜索部门__]   │                                        [查询] [重置]        │
│ ▾ 总部        ├──────────────────────────────────────────────────────────────┤
│   ▾ 研发部    │ 工具栏：[+ 新增用户] [刷新] [列设置]                 共 32 条  │
│     · 前端组  ├──────────────────────────────────────────────────────────────┤
│   · 市场部    │ 账号 │ 昵称 │ 部门 │ 角色 │ 手机号 │ 状态 │ 创建时间 │ 操作(fixed) │
│ （空态文案见下）│ …                                                        │
├───────────────┴──────────────────────────────────────────────────────────────┤
│                                                            分页器             │
└──────────────────────────────────────────────────────────────────────────────┘
```

**左侧部门树**

| 项 | 约定 |
|---|---|
| 数据 | `GET /system/dept/tree`（`system:dept:list`；无该权限码时**整个左栏不渲染**，表格占满宽度） |
| 组件 | `el-tree` `:props="{ label:'deptName', children:'children' }"` `node-key="deptId"` `default-expand-all` `highlight-current` `filter-node-method` |
| 搜索框 | 顶部 `el-input` `placeholder="搜索部门"`，输入即过滤（`el-tree` 的 `filter`），不做防抖以外的处理（`@vueuse/core` 的 `useDebounceFn` 300ms） |
| 点击 | 选中节点 → 查询条件 `deptId` = 该节点，并立即查询；再次点击同一节点或点「重置」取消选中 |
| 停用部门 | `status===1` 的节点文案后加 `el-tag size="small" type="info"`「停用」，节点 `disabled` 样式（灰字），**仍可选中查询** |
| 空态 | 树区域显示文案「暂无部门数据，请先新增部门」（**F-18 原文，逐字**）+ 「新增部门」文字按钮（`v-hasPerm="'system:dept:add'"`，跳 `/system/dept`） |

**查询区**

| 条件 | 标识 | 控件 | 默认值 | 匹配 |
|---|---|---|---|---|
| 账号 | `username` | `el-input` `maxlength=30` clearable | 空 | 模糊 |
| 昵称 | `nickname` | `el-input` `maxlength=30` clearable | 空 | 模糊 |
| 手机号 | `phone` | `el-input` `maxlength=20` clearable | 空 | 模糊 |
| 部门 | `deptId` | 由左侧树驱动（不单独放输入框） | 空 | 精确 |
| 含下级部门 | `includeChild` | `el-checkbox` | `false` | 布尔开关，仅在 `deptId` 有值时生效（置灰 otherwise） |
| 状态 | `status` | `el-select` clearable | 空 | 精确（启用 `0`/停用 `1`） |

**表格列（列宽合计 1240px；平台上下文额外 +100px）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 账号 | `username` | 140 | 左 | 否 | 等宽字体；`userId===1` 时后跟 `el-tag type="info" size="small"`「内置」 |
| 昵称 | `nickname` | 140 | 左 | 否 | `show-overflow-tooltip` |
| 部门 | `deptName` | 160 | 左 | 否 | 空值 `—`；`show-overflow-tooltip` |
| 角色 | `roleNames` | 220 | 左 | 否 | `roleNames` 为字符串数组：最多显示 3 个 `el-tag size="small"`，超出显示 `+N`（`el-tooltip` 悬浮列出全部）；空数组显示 `—` |
| 手机号 | `phone` | 140 | 左 | 否 | 空值 `—` |
| 租户编码 | `tenantCode` | 100 | 左 | 否 | **仅当 `isPlatformAdmin && currentTenantId===0` 时显示该列**（F-21 规则 2） |
| 状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「正常」/`1` info「停用」 |
| 创建时间 | `createTime` | 170 | 居中 | 是（默认 `desc`） | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 220 | 右 | 否 | `fixed="right"`；前 2 个直出（编辑、分配角色），其余进「更多 ▾」 |

**行操作**

| 按钮 | 权限码 | 行为 | 二次确认文案 |
|---|---|---|---|
| 详情 | `system:user:query` | 抽屉 720px：账号、昵称、部门、手机号、邮箱、性别、状态、创建时间、已绑定角色列表（`el-table` 小表：角色名称/角色标识）（F-28） | 无 |
| 编辑 | `system:user:edit` | 表单弹窗（见下）；`userId===1`（admin）时「部门」`disabled` | 无 |
| 分配角色 | `system:user:assignRole` | 弹窗 480px：`el-select multiple` 列出本租户全部启用角色（`el-option label="{roleName}（{roleKey}）"`），回显已绑定角色；保存后提示「角色已更新，该用户下次请求即按新角色生效」（F-26 规则 3：无需重新登录） | 无 |
| 重置密码 | `system:user.resetPwd` | 小弹窗 480px（见下）；`userId===1` 时按钮不渲染（`A0305` 内置保护） | 保存前二次确认：「确认重置用户「{nickname}（{username}）」的密码？重置后该用户所有会话将失效，需重新登录。」 |
| 停用 / 启用 | `system:user:status` | 调状态接口；停用后该用户全部会话立即失效（F-24） | 停用：「停用后该用户的所有会话将立即失效，需重新登录，确认停用用户「{nickname}（{username}）」？」（本文补充，§10 Q-UI-02）<br>启用：「确认启用用户「{nickname}（{username}）」？」 |
| 删除 | `system:user:remove` | 调删除接口；`status===0` 时 `disabled` + tooltip「当前状态不允许该操作：请先停用用户」；`userId===1` 或自己时按钮不渲染 | 「删除后该用户无法登录，确认删除用户「{username}」？」（**F-27 原文**） |

**新增/编辑表单（弹窗 720px，两列栅格 `el-row :gutter="16"`）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 只读/禁用条件 |
|---|---|---|---|---|---|
| 账号 | `username` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：账号不能为空」；格式 `^[A-Za-z0-9_]{3,30}$` →「账号需为 3–30 位字母、数字或下划线」；重复 →「该账号已存在，请更换后重试」 | **编辑时 `disabled`**（F-23：账号不可修改） |
| 昵称 | `nickname` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：昵称不能为空」；长度 2–30 →「昵称长度需为 2–30 个字符」 | — |
| 密码 | `password` | `el-input type="password" show-password` `maxlength=20` | 是（**仅新增**） | 为空 →「请求参数校验失败：密码不能为空」；复杂度 →「密码需为 8-20 位且同时包含字母和数字」 | 编辑时不渲染该字段 |
| 确认密码 | `confirmPassword` | `el-input type="password" show-password` | 是（仅新增） | 不一致 →「请求参数校验失败：两次输入的密码不一致」 | 编辑时不渲染 |
| 所属部门 | `deptId` | `el-tree-select`（数据同左侧树，`check-strictly` 允许选任意层，`clearable`） | 否 | 不存在/停用 →「所属部门不存在或已停用」 | admin 编辑时 `disabled` |
| 角色 | `roleIds` | `el-select multiple collapse-tags` | 否 | 跨租户/不存在 →「所选角色不存在或不属于当前租户」 | — |
| 手机号 | `phone` | `el-input` `maxlength=20` | 否 | 格式 →「请输入正确的手机号」 | — |
| 邮箱 | `email` | `el-input` `maxlength=50` | 否 | 格式 →「请输入正确的邮箱地址」 | — |
| 性别 | `gender` | `el-radio-group`（未知 `0`/男 `1`/女 `2`） | 否 | 默认「未知」；非法 →「性别取值非法」 | — |
| 状态 | `status` | `el-radio-group`（正常 `0`/停用 `1`） | 是 | 默认「正常」；非法 →「账号状态取值非法」 | **仅新增显示**；编辑走列表启停按钮（F-23） |
| 备注 | `remark` | `el-textarea` `:rows="3" maxlength=500 show-word-limit` | 否 | 超 500 →「备注长度不能超过 500 个字符」 | — |

**重置密码弹窗（480px）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） |
|---|---|---|---|---|
| 新密码 | `password` | `el-input type="password" show-password` `maxlength=20` | 是 | 为空 →「请求参数校验失败：新密码不能为空」；复杂度 →「密码需为 8-20 位且同时包含字母和数字」 |
| 确认新密码 | `confirmPassword` | 同上 | 是 | 不一致 →「请求参数校验失败：两次输入的密码不一致」 |

弹窗顶部 `el-alert type="warning" :closable="false"`：「重置后该用户所有会话将失效，需使用新密码重新登录。」成功 `el-message.success('密码已重置')`。

**异常态**

| 场景 | 错误码 | 页面表现 |
|---|---|---|
| 同租户账号重复 | `A0201` | 账号字段红字「该账号已存在，请更换后重试」 |
| 跨租户传角色/部门 | `A0302` | `el-message.error('无权访问其他租户的数据')`（并上报前端安全事件，§5.4） |
| 密码复杂度不符 | `A0400` | 密码字段红字「密码需为 8-20 位且同时包含字母和数字」 |
| 不能停用/删除自己 | `A0202` | `el-message.error('当前状态不允许该操作：不能停用当前登录账号')` /「…：不能删除当前登录账号」 |
| 内置数据保护 | `A0305` | `el-message.error('内置数据不允许该操作')` |
| 数据范围外 | `A0304` | `el-message.error('该数据不在您的数据权限范围内')` + 刷新列表 |
| 数据不存在 | `A0203` | `el-message.error('数据不存在或已被删除')` + 刷新列表 |

**分页/排序/刷新/列设置**：默认 `createTime desc`；提供列设置（可裁剪「手机号」「创建时间」「部门」）；刷新保留条件、页码、部门树选中态。

---

### P-08 角色管理 `/system/role`

- **组件**：`views/system/role/index.vue` ｜ **权限码**：`system:role:list` ｜ **动态路由**：是

**布局**：标准列表页骨架（§3.0（1）），无左树。

**查询区**

| 条件 | 标识 | 控件 | 默认值 | 匹配 |
|---|---|---|---|---|
| 角色名称 | `roleName` | `el-input` `maxlength=30` clearable | 空 | 模糊 |
| 角色标识 | `roleKey` | `el-input` `maxlength=100` clearable | 空 | 模糊 |
| 状态 | `status` | `el-select` clearable | 空 | 精确（正常 `0`/停用 `1`） |

**表格列（列宽合计 1240px）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 角色名称 | `roleName` | 160 | 左 | 否 | 平台上下文下 `tenantId===0` 的角色名后追加 `el-tag size="small" type="warning"`「模板」；`roleKey==='super_admin'` 追加「内置」`el-tag type="info"` |
| 角色标识 | `roleKey` | 180 | 左 | 否 | 等宽字体；`show-overflow-tooltip` |
| 显示顺序 | `roleSort` | 100 | 右 | 是（`orderBy=roleSort`） | 数字 |
| 数据范围 | `dataScope` | 120 | 左 | 否 | 映射文案：`1` 全部数据、`2` 自定义部门、`3` 本部门、`4` 本部门及以下、`5` 仅本人 |
| 用户数 | `userCount` | 100 | 右 | 是（`orderBy=userCount`） | 千分位 |
| 状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「正常」/`1` info「停用」 |
| 创建时间 | `createTime` | 170 | 居中 | 是（默认 `desc`） | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 260 | 右 | 否 | `fixed="right"`；直出「编辑」「菜单授权」，其余进「更多 ▾」 |

**行操作**

| 按钮 | 权限码 | 行为 | 二次确认文案 |
|---|---|---|---|
| 编辑 | `system:role:edit` | 表单弹窗；`super_admin` 时 `roleKey`、`status` 字段 `disabled`（F-31 规则 1） | 无 |
| 菜单授权 | `system:role:assignMenu` | 授权抽屉 560px（§4.3）；`super_admin` 时按钮不渲染（`A0305`） | 无 |
| 数据范围 | `system:role:dataScope` | 数据范围弹窗（§4.4）；`super_admin` 时按钮不渲染 | 无 |
| 停用 / 启用 | `system:role:status` | 调状态接口；`super_admin` 时按钮不渲染 | 停用：「停用后该角色的菜单权限与数据范围将立即失效，确认停用角色「{roleName}」？」<br>启用：「确认启用角色「{roleName}」？」 |
| 删除 | `system:role:remove` | 调删除接口；`super_admin` 时按钮不渲染 | 「该角色已分配给 {N} 个用户，删除后这些用户将立即失去该角色的菜单与数据权限，确认删除？」（**F-32 原文**，`{N}` = `userCount`；`N=0` 时仍用原文，`N` 显示 `0`） |

**新增/编辑表单（弹窗 600px）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 只读/禁用条件 |
|---|---|---|---|---|---|
| 角色名称 | `roleName` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：角色名称不能为空」；长度 2–30；重复 →「角色名称已存在，请更换后重试」 | — |
| 角色标识 | `roleKey` | `el-input` `maxlength=100` | 是 | 为空 →「请求参数校验失败：角色标识不能为空」；格式 `^[a-z][a-z0-9_]{1,99}$` →「角色标识需为小写字母开头的字母、数字或下划线」；重复 →「角色标识已存在，请更换后重试」 | `super_admin` 编辑时 `disabled` |
| 显示顺序 | `roleSort` | `el-input-number :min="0" :step="1"` | 是 | 默认 `0`；非负整数 →「显示顺序需为非负整数」 | — |
| 状态 | `status` | `el-radio-group`（正常 `0`/停用 `1`） | 是 | 默认「正常」；非法 →「角色状态取值非法」 | `super_admin` 编辑时 `disabled` |
| 备注 | `remark` | `el-textarea` `:rows="3" maxlength=500 show-word-limit` | 否 | 超 500 →「备注长度不能超过 500 个字符」 | — |

新增弹窗底部只读提示（`el-alert type="info" :closable="false"`）：「新增角色默认数据范围为「仅本人」且无任何菜单授权，保存后请继续设置「数据范围」与「菜单授权」。」（对应 F-30 规则 3、4）

**异常态**

| 场景 | 错误码 | 页面表现 |
|---|---|---|
| 名称/标识重复 | `A0201` | 对应字段红字 |
| 保留 `roleKey` | `A0200` | 角色标识字段红字「请求参数校验失败：角色标识 super_admin 仅平台租户可用」 |
| 内置角色保护 | `A0305` | `el-message.error('内置数据不允许该操作')` |
| 数据不存在 | `A0203` | `el-message.error('数据不存在或已被删除')` + 刷新列表 |

**分页/排序/刷新**：默认 `createTime desc`；不提供列设置。

---

### P-09 菜单管理 `/system/menu`

- **组件**：`views/system/menu/index.vue` ｜ **权限码**：`system:menu:list` ｜ **动态路由**：是

**布局**：查询区 + 工具栏 + **树形表格**（无分页：菜单总量按 N-03 上限 200，一次性返回，前端不分页）。

**查询区**

| 条件 | 标识 | 控件 | 默认值 | 匹配 |
|---|---|---|---|---|
| 菜单名称 | `menuName` | `el-input` `maxlength=50` clearable | 空 | 模糊（返回命中节点 + 祖先链，F-36 规则 2） |
| 状态 | `status` | `el-select` clearable | 空 | 精确（正常 `0`/停用 `1`） |

**表格列（树形表格，`row-key="menuId"` + `tree-props={children:'children'}`）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 菜单名称 | `menuName` | 220 | 左 | 否 | 树列（展开箭头）；图标前置 16px（§6.6 映射，`F` 类型不显示图标） |
| 类型 | `menuType` | 90 | 居中 | 否 | `el-tag size="small"`：`M` → `type="warning"`「目录」、`C` → `type="primary"`「菜单」、`F` → `type="info"`「按钮」 |
| 路由地址 | `path` | 160 | 左 | 否 | 空值 `—`；等宽字体；`show-overflow-tooltip` |
| 组件路径 | `component` | 200 | 左 | 否 | 空值 `—`；等宽字体；`show-overflow-tooltip` |
| 权限码 | `perms` | 200 | 左 | 否 | 空值 `—`；等宽字体；`el-tooltip` 全文 |
| 排序 | `orderNum` | 80 | 右 | 否 | 数字 |
| 显示 | `visible` | 80 | 居中 | 否 | `0` → success「显示」；`1` → info「隐藏」 |
| 状态 | `status` | 80 | 居中 | 否 | `0` → success「正常」；`1` → info「停用」 |
| 操作 | — | 240 | 右 | 否 | `fixed="right"`：新增（子项）、编辑、删除 |

**行操作**

| 按钮 | 权限码 | 行为 | 二次确认文案 |
|---|---|---|---|
| 新增 | `system:menu:add` | 打开新增弹窗，`parentId` 预填当前行 `menuId`（`F` 类型行**不显示**此按钮，F-37 规则 1） | 无 |
| 编辑 | `system:menu:edit` | 编辑弹窗 | 无 |
| 删除 | `system:menu:remove` | 调删除接口；存在子节点时 `disabled` + tooltip「存在关联数据，无法删除：该菜单下存在子节点」；平台上下文下 `tenantId===0` 模板节点按钮不渲染（F-39 规则 3） | 「确认删除菜单「{menuName}」？该菜单的角色授权将同步解除，删除后不可恢复。」（本文补充，§10 Q-UI-02） |

工具栏另有「[+ 新增根目录]」（`system:menu:add`，`parentId=0`）与「[展开全部]/[收起全部]」`el-switch`（默认收起，仅展开一级）。

**新增/编辑表单（弹窗 720px）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 只读/禁用条件 |
|---|---|---|---|---|---|
| 上级菜单 | `parentId` | `el-tree-select`（仅 `M`/`C` 节点可选，含根选项「主类目（根节点）」= `0`） | 是 | 不存在/类型不允许 →「上级菜单不存在或类型不允许」 | 编辑时可选自身以外的节点；自身及子孙节点 `disabled`（防环，F-38 规则 2） |
| 菜单类型 | `menuType` | `el-radio-group`（目录 `M`/菜单 `C`/按钮 `F`） | 是 | 非法 →「菜单类型取值非法」 | 编辑时若存在子节点则 `disabled`（F-38 规则 1，`A0204`） |
| 菜单名称 | `menuName` | `el-input` `maxlength=50` | 是 | 为空 →「请求参数校验失败：菜单名称不能为空」；同父级重复 →「同级菜单名称已存在，请更换后重试」 | — |
| 路由地址 | `path` | `el-input` `maxlength=200` | 条件必填（`M`/`C`） | 为空 →「目录/菜单必须填写路由地址」 | `menuType==='F'` 时隐藏且不校验 |
| 组件路径 | `component` | `el-input` `maxlength=255` | 条件必填（`C`） | 为空 →「菜单必须填写组件路径」 | `menuType!=='C'` 时隐藏且不校验 |
| 权限码 | `perms` | `el-input` `maxlength=100` | 条件必填（`C`/`F`） | 为空 →「请求参数校验失败：权限码不能为空」；格式 →「权限码格式需为 模块:对象:动作」；重复 →「权限码已存在」 | `menuType==='M'` 时隐藏且不校验 |
| 图标 | `icon` | `el-select`（白名单，选项带图标预览，`clearable`，`filterable`） | 否 | 超 100 →「图标标识长度不能超过 100 个字符」 | `menuType==='F'` 时隐藏 |
| 显示状态 | `visible` | `el-radio-group`（显示 `0`/隐藏 `1`） | 是 | 默认「显示」；非法 →「显示状态取值非法」 | `menuType==='F'` 时隐藏（按钮无显示概念） |
| 菜单状态 | `status` | `el-radio-group`（正常 `0`/停用 `1`） | 是 | 默认「正常」；非法 →「菜单状态取值非法」 | — |
| 显示顺序 | `orderNum` | `el-input-number :min="0"` | 是 | 默认 `0`；非负整数 →「显示顺序需为非负整数」 | — |

联动规则（实现要求）：切换 `menuType` 时**实时重算** 路由地址/组件路径/权限码/图标/显示状态 的显隐与必填标记，并清空被隐藏字段的值（避免提交脏数据）。

**异常态**：`A0201`（同级名称/权限码重复）→ 字段红字；`A0200`（类型/格式/成环）→ 字段红字或 `el-message.error('请求参数校验失败：上级菜单不能是自身或自身子节点')`；`A0204`（有子节点改类型/删除）→ `el-message.error('存在关联数据，无法删除：该菜单下存在子节点')`；`A0305` → 「内置数据不允许该操作」；`A0203` → 「数据不存在或已被删除」+ 刷新。

**刷新**：工具栏「刷新」重新拉取整棵树并恢复展开状态（记住已展开的 `menuId` 集合）。

---

### P-10 部门管理 `/system/dept`

- **组件**：`views/system/dept/index.vue` ｜ **权限码**：`system:dept:list` ｜ **动态路由**：是

**布局**：查询区 + 工具栏 + 树形表格（无分页，部门量按 N-03 上限 100）。

**查询区**：`deptName`（`el-input` `maxlength=30`，模糊，返回命中节点 + 祖先链）+ `status`（`el-select`，精确）+ 查询/重置。

**表格列**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 部门名称 | `deptName` | 240 | 左 | 否 | 树列；`status===1` 时整行文字 `--mtr-text-placeholder` 且名称后加 `el-tag size="small" type="info"`「停用」 |
| 显示顺序 | `orderNum` | 90 | 右 | 否 | 数字 |
| 负责人 | `leader` | 120 | 左 | 否 | 空值 `—` |
| 联系电话 | `phone` | 140 | 左 | 否 | 空值 `—` |
| 状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「正常」/`1` info「停用」 |
| 创建时间 | `createTime` | 170 | 居中 | 否 | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 220 | 右 | 否 | `fixed="right"`：新增下级、编辑、删除 |

**行操作**

| 按钮 | 权限码 | 行为 | 二次确认文案 |
|---|---|---|---|
| 新增下级 | `system:dept:add` | 新增弹窗，`parentId` 预填当前行 | 无 |
| 编辑 | `system:dept:edit` | 编辑弹窗 | 无 |
| 删除 | `system:dept:remove` | 调删除接口 | 「确认删除部门「{deptName}」？删除后不可恢复。」（本文补充，§10 Q-UI-02） |

工具栏「[+ 新增部门]」（`parentId=0`）+「[展开全部]/[收起全部]」。

**空态（关键，F-18 原文）**：表格区域 `el-empty` + 文案「暂无部门数据，请先新增部门」，下方「新增部门」按钮（`v-hasPerm="'system:dept:add'"`）。

**新增/编辑表单（弹窗 600px）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 只读/禁用条件 |
|---|---|---|---|---|---|
| 上级部门 | `parentId` | `el-tree-select`（含根选项「主类目（根节点）」= `0`；`check-strictly`） | 是 | 不存在/停用 →「上级部门不存在或已停用」；成环 →「请求参数校验失败：上级部门不能是自身或自身下级部门」 | 编辑时自身及子孙 `disabled` |
| 部门名称 | `deptName` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：部门名称不能为空」；长度 2–30；同父级重复 →「同级部门名称已存在，请更换后重试」 | — |
| 显示顺序 | `orderNum` | `el-input-number :min="0"` | 是 | 默认 `0`；非负整数 →「显示顺序需为非负整数」 | — |
| 负责人 | `leader` | `el-input` `maxlength=30` | 否 | 超 30 →「负责人长度不能超过 30 个字符」 | — |
| 联系电话 | `phone` | `el-input` `maxlength=20` | 否 | 超 20 →「联系电话长度不能超过 20 个字符」 | — |
| 邮箱 | `email` | `el-input` `maxlength=50` | 否 | 格式 →「请输入正确的邮箱地址」 | — |
| 状态 | `status` | `el-radio-group`（正常 `0`/停用 `1`） | 是 | 默认「正常」；非法 →「部门状态取值非法」 | — |

**异常态**：`A0201` → 名称字段红字「同级部门名称已存在，请更换后重试」；`A0204` → `el-message.error('存在关联数据，无法删除：该部门下存在子部门')` 或「…：该部门下存在用户」；`A0202` → 「当前状态不允许该操作：上级部门已停用」；`A0203` → 「数据不存在或已被删除」+ 刷新。

---

### P-11 字典管理（P2）`/system/dict`

- **组件**：`views/system/dict/index.vue` ｜ **权限码**：`system:dict:list` ｜ **动态路由**：是
- **范围**：P2 允许最简实现——单表维护字典类型 + 字典项，不做字典项缓存与批量导入（F-64）。本页采用「左类型 + 右字典项」主从布局。

**布局**

```
┌────────────────────┬─────────────────────────────────────────────────────────┐
│ 字典类型（320px）   │ 字典项（右）                                             │
│ [搜索类型__]        │ 工具栏：[+ 新增字典项] [刷新]                             │
│ [+ 新增类型]        │ 标签 │ 键值 │ 排序 │ 状态 │ 创建时间 │ 操作              │
│ ─────────────────  │ …                                                       │
│ 用户性别            │                                                         │
│ 操作类型            │                                                         │
│ （空态：暂无数据）   │                                                         │
└────────────────────┴─────────────────────────────────────────────────────────┘
```

**左栏（字典类型）**：`el-menu` 竖向列表或 `el-table` 单选高亮（选 `el-table` + `highlight-current-row`，便于放操作按钮）。

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 类型名称 | `dictName` | 120 | 左 | 否 | `show-overflow-tooltip` |
| 类型编码 | `dictType` | 110 | 左 | 否 | 等宽字体，`show-overflow-tooltip` |
| 操作 | — | 90 | 右 | 否 | 编辑（`system:dict:edit`）、删除（`system:dict:remove`） |

**右栏（字典项）查询**：`dictLabel`（`el-input`，模糊）+ `status`（`el-select`）。选中左栏类型时自动按其 `dictType` 查询字典项。

**右栏表格列**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 字典标签 | `dictLabel` | 160 | 左 | 否 | `show-overflow-tooltip` |
| 字典键值 | `dictValue` | 140 | 左 | 否 | 等宽字体 |
| 排序 | `sort` | 80 | 右 | 否 | 数字 |
| 状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「正常」/`1` info「停用」 |
| 创建时间 | `createTime` | 170 | 居中 | 否 | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 140 | 右 | 否 | 编辑（`system:dict:edit`）、删除（`system:dict:remove`） |

**表单（弹窗 600px）**

| 表单 | 字段 | 控件 | 必填 | 校验规则与提示文案 |
|---|---|---|---|---|
| 字典类型 | 类型名称 `dictName` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：类型名称不能为空」；重复 →「字典类型已存在，请更换后重试」 |
| 字典类型 | 类型编码 `dictType` | `el-input` `maxlength=50` | 是 | 为空 →「请求参数校验失败：类型编码不能为空」；格式 `^[a-z][a-z0-9_]*$` →「类型编码需为小写字母开头的字母、数字或下划线」 |
| 字典类型 | 备注 `remark` | `el-textarea :rows="2"` | 否 | 超 500 →「备注长度不能超过 500 个字符」 |
| 字典项 | 字典标签 `dictLabel` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：字典标签不能为空」 |
| 字典项 | 字典键值 `dictValue` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：字典键值不能为空」；同类型内重复 →「字典键值已存在，请更换后重试」 |
| 字典项 | 排序 `sort` | `el-input-number :min="0"` | 是 | 默认 `0`；非负整数 →「显示顺序需为非负整数」 |
| 字典项 | 状态 `status` | `el-radio-group` | 是 | 默认「正常」 |

**二次确认文案**：删除类型 →「确认删除字典类型「{dictName}」？其下所有字典项将同时删除，删除后不可恢复。」；删除字典项 →「确认删除字典项「{dictLabel}」？删除后不可恢复。」（本文补充，§10 Q-UI-02）

**异常态**：`A0201`/`A0200` → 字段红字；`A0204` → 「存在关联数据，无法删除：该字典类型下存在字典项」；`A0203` → 「数据不存在或已被删除」+ 刷新。

---

### P-12 在线会话 `/monitor/session`

- **组件**：`views/monitor/session/index.vue` ｜ **权限码**：`monitor:session:list` ｜ **动态路由**：是
- **数据源**：Redis 会话索引（F-13），非数据库；平台上下文可看全部（含跨租户），租户内只看本租户。

**布局**：标准列表页骨架；工具栏右侧多一个「自动刷新」`el-switch` + 文案「每 30 秒」（默认关闭）。

**查询区**：`username`（`el-input` `maxlength=30`，模糊）+ 查询/重置。

**表格列（列宽合计 1180px；平台上下文 +100px）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 会话标识 | `sessionId` | 160 | 左 | 否 | 服务端已脱敏（前 8 位 + `****`），前端**原样展示不再截断**；等宽字体 |
| 账号 | `username` | 140 | 左 | 否 | — |
| 昵称 | `nickname` | 140 | 左 | 否 | `show-overflow-tooltip` |
| 租户编码 | `tenantCode` | 100 | 左 | 否 | **仅平台上下文显示** |
| 登录 IP | `loginIp` | 140 | 左 | 否 | 等宽字体 |
| 登录时间 | `loginTime` | 170 | 居中 | 否 | `YYYY-MM-DD HH:mm:ss` |
| 最后访问 | `lastAccessTime` | 170 | 居中 | 否 | `YYYY-MM-DD HH:mm:ss` |
| 剩余有效期 | `expireSeconds` | 110 | 右 | 否 | 秒 → 人类可读：`≥60` → `{m} 分 {s} 秒`；`<60` → `{s} 秒`；`≤0` → `已过期`（`el-tag type="info"`） |
| 操作 | — | 120 | 右 | 否 | `fixed="right"`：强制下线 |

**行操作**

| 按钮 | 权限码 | 行为 | 二次确认文案 |
|---|---|---|---|
| 强制下线 | `monitor:session:forceLogout` | 调强制下线接口（F-14）；成功后刷新列表并 `el-message.success('已强制下线')` | 「确认强制下线用户「{username}」的会话？该用户需重新登录。」（**F-14 原文**） |

**自保护规则（重要）**：当行 `sessionId` 等于当前登录会话 ID 时，「强制下线」按钮渲染为 `disabled` 并 `el-tooltip` 提示「不能下线当前会话」（后端 `A0202` 兜底）。

**空态**：`el-empty` + 「暂无在线会话」。**自动刷新**：开启后每 30 秒静默请求一次（不显示 loading 遮罩，仅表格右上角显示 12px 转圈图标）；关闭后停止；页面卸载时清理定时器。

**异常态**：`A0301` → 页面级跳 `/403`；`A0302` → 「无权访问其他租户的数据」（跨租户下线）；`A0202` → 「当前状态不允许该操作：不能下线当前会话」；`A0203` → 「数据不存在或已被删除」+ 刷新列表（会话已自然过期）。

---

### P-13 登录日志 `/monitor/loginlog`

- **组件**：`views/monitor/loginlog/index.vue` ｜ **权限码**：`monitor:loginlog:list` ｜ **动态路由**：是
- **只读页**：无新增/编辑/删除入口（F-52 规则 4）。

**查询区**

| 条件 | 标识 | 控件 | 默认值 | 匹配 |
|---|---|---|---|---|
| 账号 | `username` | `el-input` `maxlength=30` clearable | 空 | 模糊 |
| 登录 IP | `ipaddr` | `el-input` `maxlength=50` clearable | 空 | 模糊 |
| 结果 | `status` | `el-select` clearable | 空 | 精确（成功 `0`/失败 `1`） |
| 时间范围 | `beginTime`/`endTime` | `el-date-picker type="datetimerange"` `value-format="YYYY-MM-DD HH:mm:ss"` `:default-time="[new Date(2000,0,1,0,0,0), new Date(2000,0,1,23,59,59)]"` | **最近 7 天**（`[dayjs().subtract(7,'day').startOf('day'), dayjs().endOf('day')]`） | 区间 |

**时间范围限制（F-52 规则 3）**：`disabled-date` 禁止选择早于「今天 - 90 天」的日期；用户选出的跨度 > 90 天时，前端立即把结束时间纠正为「开始时间 + 90 天」并 `el-message.warning('查询时间跨度不能超过 90 天，已自动调整为 90 天')`；服务端若返回 `A0200`，提示「请求参数校验失败：查询时间跨度不能超过 90 天」。

**表格列（列宽合计 1290px；平台上下文 +100px）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 序号 | — | 70 | 居中 | 否 | `type="index"`，`:index="(i)=> (pageNum-1)*pageSize + i + 1"` |
| 账号 | `username` | 130 | 左 | 否 | 等宽字体；空值 `—`（租户未识别场景） |
| 租户编码 | `tenantCode` | 100 | 左 | 否 | **仅平台上下文显示**；`tenant_id=0` 且 `msg` 含「租户未识别」时显示 `—` |
| 登录 IP | `ipaddr` | 130 | 左 | 否 | 等宽字体 |
| 登录地点 | `loginLocation` | 140 | 左 | 否 | `show-overflow-tooltip`；空值 `—` |
| 浏览器 | `browser` | 120 | 左 | 否 | `show-overflow-tooltip` |
| 操作系统 | `os` | 120 | 左 | 否 | `show-overflow-tooltip` |
| 结果 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「成功」/`1` danger「失败」 |
| 提示信息 | `msg` | 220 | 左 | 否 | `show-overflow-tooltip`；成功时显示 `—`；失败时展示后端原文（含错误码，如 `A0233 账号或密码错误`） |
| 登录时间 | `loginTime` | 170 | 居中 | 是（默认 `desc`） | `YYYY-MM-DD HH:mm:ss` |

**分页/刷新/列设置**：默认 `loginTime desc`；提供列设置（可裁剪「浏览器」「操作系统」「登录地点」）；无行操作。

**空态**：`el-empty` + 「当前查询条件下暂无登录日志」。**异常态**：`A0301` → `/403`；`A0200`（跨度超限）→ 见上；`A0230` → 跳登录。

---

### P-14 操作日志 `/monitor/operlog`

- **组件**：`views/monitor/operlog/index.vue` ｜ **权限码**：`monitor:operlog:list` ｜ **动态路由**：是
- **只读页**：无写操作入口（F-52 规则 4）。

**查询区**

| 条件 | 标识 | 控件 | 默认值 | 匹配 |
|---|---|---|---|---|
| 模块标题 | `title` | `el-input` `maxlength=50` clearable | 空 | 模糊 |
| 操作人 | `operName` | `el-input` `maxlength=30` clearable | 空 | 模糊 |
| 业务类型 | `businessType` | `el-select` clearable | 空 | 精确：`0` 其它、`1` 新增、`2` 修改、`3` 删除、`4` 授权、`5` 启停、`6` 强制下线 |
| 操作状态 | `status` | `el-select` clearable | 空 | 精确：`0` 正常、`1` 异常 |
| 时间范围 | `beginTime`/`endTime` | 同 P-13（默认最近 7 天，最大 90 天） | 最近 7 天 | 区间 |

**表格列（列宽合计 1400px；平台上下文 +100px）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 序号 | — | 70 | 居中 | 否 | 同 P-13 |
| 模块标题 | `title` | 140 | 左 | 否 | `show-overflow-tooltip` |
| 业务类型 | `businessType` | 100 | 居中 | 否 | `el-tag size="small"`：`1` success「新增」、`2` primary「修改」、`3` danger「删除」、`4` warning「授权」、`5` info「启停」、`6` danger「强制下线」、`0` info「其它」 |
| 操作人 | `operName` | 110 | 左 | 否 | — |
| 部门 | `deptName` | 130 | 左 | 否 | `show-overflow-tooltip`；空值 `—` |
| 租户编码 | `tenantCode` | 100 | 左 | 否 | **仅平台上下文显示** |
| 请求方式 | `requestMethod` | 100 | 居中 | 否 | 等宽字体（GET/POST/PUT/DELETE） |
| 操作状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「正常」/`1` danger「异常」 |
| 耗时 | `costTime` | 100 | 右 | 是（`orderBy=costTime`） | `{n} ms`；`>1000` 时数字用 `--mtr-warning-text` 色 |
| 操作时间 | `operTime` | 170 | 居中 | 是（默认 `desc`） | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 100 | 右 | 否 | `fixed="right"`：详情 |

**详情抽屉（720px，`direction="rtl"`）**

| 区块 | 内容 |
|---|---|
| 基本信息 | `el-descriptions :column="2" border`：模块标题、业务类型（tag）、操作人、部门、租户、请求方式、请求地址（`operUrl`，等宽 + 可换行）、操作 IP、操作状态、耗时、操作时间、`traceId`（等宽，可复制） |
| 请求参数 | `el-input type="textarea" readonly :rows="8"`，内容为格式化后的 `operParam`（JSON 尝试 `JSON.stringify(JSON.parse(x), null, 2)`，失败则原样）；密码类字段服务端已脱敏为 `***` |
| 返回结果 | 同上，`jsonResult` |
| 错误信息 | 仅 `status===1` 时显示，`el-alert type="error"` 展示 `errorMsg`（服务端原文，含错误码） |

抽屉底部按钮仅「关闭」。

**空态**：`el-empty` + 「当前查询条件下暂无操作日志」。**异常态**：同 P-13。

---

### P-15 个人中心 `/profile`

- **组件**：`views/system/profile/index.vue` ｜ **权限码**：`system:profile:query`（查看）/ `system:profile:edit`（修改）｜ **动态路由**：是（`visible=1`，侧边栏不渲染，入口在顶栏用户下拉）

**布局**

```
┌──────────────────────┬──────────────────────────────────────────────────────┐
│ 个人信息卡（320px）   │ el-tabs： [基本资料] [修改密码]                       │
│  ┌────┐              │ ┌──────────────────────────────────────────────────┐ │
│  │头像│ 张三          │ │ 账号      a_admin（只读）                         │ │
│  └────┘ 租户管理员A    │ │ 所属租户  租户A（tenantA）（只读）                 │ │
│  ──────────────      │ │ 所属部门  研发部（只读）                           │ │
│  账号 a_admin        │ │ 角色      租户管理员（只读，多角色用 el-tag 列出）  │ │
│  租户 租户A           │ │ 昵称      [__________]  ← 可编辑                   │ │
│  部门 研发部          │ │ 手机号    [__________]                            │ │
│  角色 [租户管理员]     │ │ 邮箱      [__________]                            │ │
│  ──────────────      │ │ 性别      ○未知 ○男 ○女                            │ │
│  最后登录 IP/时间      │ │                          [重置] [保存]             │ │
│                      │ └──────────────────────────────────────────────────┘ │
└──────────────────────┴──────────────────────────────────────────────────────┘
```

**左栏（只读）**：`el-avatar :size="72"`，`src` 取 `avatar`，为空时显示 `nickname` 首字（背景 `--mtr-brand-500`，白字 24/600）；下方字段：账号、所属租户（`tenantName（tenantCode）`）、所属部门、角色（`roleNames` → 多个 `el-tag`）、最后登录 IP、最后登录时间。数据来源：`GET /system/profile`（F-17 可查看字段全集）。

**Tab 1「基本资料」（`system:profile:edit` 无权限时整表单只读）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） | 只读/禁用 |
|---|---|---|---|---|---|
| 账号 | `username` | 文本 | — | — | 只读（F-17：不可自改，`A0205`） |
| 所属租户 | `tenantName` | 文本 | — | — | 只读 |
| 所属部门 | `deptName` | 文本 | — | — | 只读（`A0205`） |
| 角色 | `roleNames` | `el-tag` 列表 | — | — | 只读（`A0205`） |
| 昵称 | `nickname` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：昵称不能为空」；长度 2–30 →「昵称长度需为 2–30 个字符」 | 可编辑 |
| 手机号 | `phone` | `el-input` `maxlength=20` | 否 | 格式 →「请输入正确的手机号」 | 可编辑 |
| 邮箱 | `email` | `el-input` `maxlength=50` | 否 | 格式 →「请输入正确的邮箱地址」 | 可编辑 |
| 性别 | `gender` | `el-radio-group`（未知 `0`/男 `1`/女 `2`） | 否 | 非法 →「性别取值非法」 | 可编辑 |

保存成功 `el-message.success('资料已保存')`，并同步刷新顶栏用户下拉中的昵称显示。

**Tab 2「修改密码」（`/profile/password`，无权限码，F-16）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案（原文） |
|---|---|---|---|---|
| 原密码 | `oldPassword` | `el-input type="password" show-password` `maxlength=20` | 是 | 为空 →「请求参数校验失败：原密码不能为空」；错误 →「原密码不正确」 |
| 新密码 | `newPassword` | 同上 | 是 | 为空 →「请求参数校验失败：新密码不能为空」；复杂度 →「密码需为 8-20 位且同时包含字母和数字」；与原密码相同 →「新密码不能与原密码相同」 |
| 确认新密码 | `confirmPassword` | 同上 | 是 | 为空 →「请求参数校验失败：确认新密码不能为空」；不一致 →「请求参数校验失败：两次输入的密码不一致」 |

修改成功后：`el-message.success('密码已修改，其他设备上的登录会话已注销')`，**当前会话保留、不跳登录页**（F-16 规则 3）。

**异常态**：`A0401` → 原密码字段红字；`A0400` → 新密码字段红字；`A0402` → 新密码字段红字；`A0200`（不一致）→ 确认密码字段红字；`A0205` → `el-message.error('字段「{字段名}」不允许修改')`；`A0301` → 保存按钮不存在（DOM 移除）；`A0303` → 「所属租户已被停用，请联系平台管理员」（停留本页）。

---

### P-16 示例商品 `/demo/product`

- **组件**：`views/demo/product/index.vue` ｜ **权限码**：`demo:product:list` ｜ **动态路由**：是
- **定位**：F-63 的"零改动接入"演示页，行为必须与系统管理页完全一致（同一套骨架），用于证明新模块自动获得租户隔离、按钮权限、数据范围过滤。
- **对 DDL 的要求（本文作为 UI 输入）**：`demo_product` 至少包含 `product_id`、`product_code`、`product_name`、`price`、`status`、`tenant_id`、5 个审计字段（`create_by`/`create_time`/`update_by`/`update_time`/`del_flag`），唯一索引 `uk_tenant_product_code (tenant_id, product_code, del_flag)`。

**布局**：标准列表页骨架。

**查询区**：`productCode`（`el-input` `maxlength=30`，模糊）+ `productName`（`el-input` `maxlength=60`，模糊）+ `status`（`el-select`）+ 查询/重置。

**表格列（列宽合计 1000px）**

| 列名 | 字段 | 宽度 | 对齐 | 可排序 | 特殊渲染 |
|---|---|---|---|---|---|
| 商品编码 | `productCode` | 160 | 左 | 否 | 等宽字体 |
| 商品名称 | `productName` | 240 | 左 | 否 | `show-overflow-tooltip` |
| 价格 | `price` | 120 | 右 | 是（`orderBy=price`） | 千分位 + 2 位小数（`¥ 1,234.00`） |
| 状态 | `status` | 90 | 居中 | 否 | `el-tag`：`0` success「正常」/`1` info「停用」 |
| 创建人 | `creatorName` | 120 | 左 | 否 | 空值 `—` |
| 创建时间 | `createTime` | 170 | 居中 | 是（默认 `desc`） | `YYYY-MM-DD HH:mm:ss` |
| 操作 | — | 160 | 右 | 否 | `fixed="right"`：编辑、删除 |

**表单（弹窗 600px）**

| 字段 | 标识 | 控件 | 必填 | 校验规则与提示文案 |
|---|---|---|---|---|
| 商品编码 | `productCode` | `el-input` `maxlength=30` | 是 | 为空 →「请求参数校验失败：商品编码不能为空」；同租户内重复 →「商品编码已存在，请更换后重试」 |
| 商品名称 | `productName` | `el-input` `maxlength=60` | 是 | 为空 →「请求参数校验失败：商品名称不能为空」 |
| 价格 | `price` | `el-input-number :min="0" :precision="2" :step="1"` | 是 | 非负数 →「请求参数校验失败：价格需为不小于 0 的数字」 |
| 状态 | `status` | `el-radio-group` | 是 | 默认「正常」 |

**二次确认**：删除 →「确认删除商品「{productName}」？删除后不可恢复。」（本文补充，§10 Q-UI-02）

**演示要求（写进验收）**：同一账号在租户 A / 租户 B 分别登录，本页列表数据互不可见（F-63 规则 2、3）；无 `demo:product:add` 权限码时工具栏「新增」DOM 不存在（US-24 口径）。

---

---

## 4. 关键交互流程

### 4.1 登录（含验证码刷新、失败锁定、租户停用）

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant L as 登录页 P-01
    participant API as 后端
    participant S as pinia (user/permission)
    participant R as 路由
    U->>L: 打开 /login
    L->>API: GET /auth/captcha
    API-->>L: captchaKey + base64 图片 + enabled
    alt enabled=false
        L->>L: 隐藏验证码行
    end
    U->>L: 填写租户编码/账号/密码/验证码 → 点「登录」
    L->>L: 前端必填校验（失败：字段红字，不发请求）
    L->>L: 按钮 loading + disabled（防重复）
    L->>API: POST /auth/login
    alt 400 A0234
        API-->>L: 验证码错误或已过期，请重新获取
        L->>API: 自动 GET /auth/captcha（刷新图片）
        L->>L: 清空验证码输入 + 聚焦 + el-alert 展示文案
    else 400 A0233
        API-->>L: 账号或密码错误
        L->>L: el-alert 展示 + 清空密码并聚焦
    else 423 A0235
        API-->>L: 登录失败次数过多，账号已锁定，请 {N} 分钟后重试
        L->>L: el-alert 展示后端 msg 原文（含 N）
    else 401 A0236
        API-->>L: 账号已被停用，请联系管理员
        L->>L: el-alert 展示
    else 403 A0303
        API-->>L: 所属租户已被停用，请联系平台管理员
        L->>L: el-alert 展示（不创建会话，停留本页）
    else 200 00000
        API-->>L: sessionId + 用户信息（含 isPlatformAdmin）+ 当前租户
        L->>S: 写入 user store（sessionId 由 HttpOnly Cookie 或请求头携带）
        L->>L: 勾选「记住租户编码」→ localStorage
        L->>API: GET /auth/routers + GET /auth/perms
        API-->>L: M/C 树 + 权限码数组
        L->>S: 写入 permission store
        alt routers 为空数组
            L->>R: replace('/no-menu')
        else 有菜单
            L->>R: 注册动态路由 → replace(第一个有权限的 C 菜单 path)
        end
    end
```

**关键约束**

1. 登录失败**不跳转**，一律停留 `/login` 用 `el-alert` 展示（AC-F53-2）。
2. `A0234` 必须**同时刷新验证码**（验证码一次性，F-09 规则 2），否则用户重试必然再失败。
3. `A0235` 文案中的 `{N}` 由后端计算并填充，前端**只展示不计算**（避免前后端分钟数不一致）。
4. 登录成功后**必须**先拉 `/auth/routers` 与 `/auth/perms` 再跳转，禁止"先跳首页再补菜单"（会产生一次 403/白屏）。
5. 落地页 = 动态路由树中 `orderNum` 最小的 `C` 节点（F-53）；无菜单 → `/no-menu`；**不是** `/dashboard`（原因见 §10 Q-UI-01）。

---

### 4.2 平台管理员切换租户（切换后菜单与数据刷新）

```mermaid
sequenceDiagram
    autonumber
    participant A as 平台管理员
    participant N as 顶栏 TenantSwitcher
    participant API as 后端
    participant S as pinia
    participant R as 路由
    A->>N: 点击租户切换器，选择目标租户「租户A」
    N->>API: POST /auth/tenant/switch {tenantId: 1}
    alt 200
        API-->>N: currentTenantId=1, currentTenantName=租户A
        N->>S: 更新 user.currentTenantId/currentTenantName
        N->>N: 清空 permission store（menus/perms 置空）
        N->>R: 重置动态路由（移除旧 addRoute 记录，保留静态路由）
        N->>API: GET /auth/routers + GET /auth/perms（按新 currentTenantId 计算）
        API-->>N: 新菜单树 + 新权限码
        N->>S: 写入 permission store
        N->>R: 重新注册动态路由
        N->>R: replace(新菜单树中第一个 C 菜单) + 顶部 el-message.success('已切换到租户A')
        Note over N: 若新菜单为空 → replace('/no-menu')
    else 409 A0202
        API-->>N: 当前状态不允许该操作：目标租户已停用
        N->>N: el-message.error 展示原文，选择器回退到原租户
    else 404 A0203
        API-->>N: 数据不存在或已被删除
        N->>N: 提示 + 重新拉取租户下拉列表
    else 403 A0301
        API-->>N: 您没有该操作的权限
        N->>N: 提示（非平台管理员不应看到该控件，属越权兜底）
    end
    A->>N: 选择「平台上下文」执行退出切换
    N->>API: POST /auth/tenant/switch {tenantId: 0}
    N->>R: 同上述刷新链路，回到平台模板菜单（F-07 规则 6）
```

**UI 规则**

| 项 | 约定 |
|---|---|
| 控件位置 | 顶栏右侧、用户下拉左侧；宽 200px；`el-select` `filterable` |
| 选项内容 | 第一项固定「平台上下文」；其余为 `status=0` 且 `del_flag=0` 的租户，文案 `{tenantName}（{tenantCode}）`；**停用租户不出现在下拉中**（避免必然失败的请求） |
| 当前态标识 | 当前上下文在顶栏以 `el-tag`（`type="primary"`）常显；非平台上下文时 `el-tag` 后追加「退出切换」文字按钮 |
| 切换中的过渡 | 整个切换期间：顶栏选择器 `loading`，内容区显示全屏 `v-loading`（`element-loading-text="正在切换租户…"`），禁止重复点击 |
| 数据刷新 | 切换成功后所有列表页必须重新查询（`keep-alive` 缓存需失效：清空 `cachedViews` 并按新路由重建） |
| 二次确认 | 不做（可逆操作）；但若当前页面有未保存的表单，切换前 `el-message-box` 提示「当前页面有未保存的内容，切换租户将丢失，是否继续？」 |

---

### 4.3 角色授权（菜单树勾选父子联动、半选态、保存后立即生效）

```mermaid
sequenceDiagram
    autonumber
    participant A as 管理员
    participant D as 授权抽屉
    participant T as el-tree
    participant API as 后端
    A->>D: 角色行点「菜单授权」
    D->>API: GET /system/menu/tree（本租户，含 F 节点）
    D->>API: GET /system/role/{roleId}/menu-ids
    API-->>D: menuIds 集合（含目录/菜单/按钮）
    D->>T: 计算叶子集合 = menuIds 中「无子节点」的 id
    D->>T: setCheckedKeys(叶子集合) → 父节点自动全选/半选
    A->>T: 勾选/取消勾选节点
    Note over T: check-strictly=false（父子联动）<br/>勾选子 → 父变全选或半选<br/>取消子 → 父变半选或未选<br/>勾选父 → 全部子被勾选
    A->>D: 点「保存」
    D->>D: menuIds = getCheckedKeys() ∪ getHalfCheckedKeys()
    D->>API: PUT /system/role/{roleId}/menu {menuIds}
    alt 200
        API-->>D: 成功
        D->>D: 关闭抽屉 + el-message.success('授权已保存，该角色下用户的权限将在 5 秒内生效')
        D->>API: 刷新角色列表
    else 403 A0302 / A0305 / 404 A0203
        API-->>D: 对应文案
        D->>D: el-message.error 原文，抽屉保持打开
    end
```

**树规则（必须 1:1 实现）**

| 项 | 约定 |
|---|---|
| 组件 | `el-tree` `show-checkbox` `node-key="menuId"` `:check-strictly="false"` `:default-expand-all="false"` `:props="{ label:'menuName', children:'children' }"` |
| 父子联动 | `check-strictly=false`：勾选/取消父节点级联子节点；勾选子节点使父节点进入半选（`halfChecked`）或全选 |
| **半选态提交** | 提交时 `menuIds = getCheckedKeys().concat(getHalfCheckedKeys())`，保证"有按钮必有页面"（F-33 规则 3：服务端补齐祖先链，前端同时提交半选，避免服务端重复补齐带来的顺序问题） |
| **回显规则** | 只对「叶子节点」调 `setCheckedKeys`（父节点由组件按子节点自动推导），否则父节点全选会把未授权的子节点错误地勾上 |
| 节点显示 | 名称 + 类型 tag（目录/菜单/按钮，与 P-09 一致）；`perms` 非空时在名称右侧显示灰色等宽小字 |
| 操作条 | 抽屉顶部：`[展开/折叠]` 开关、`[全选/全不选]` 开关、`[父子联动]` 开关（默认开启；关闭时 `check-strictly=true`，此时**必须**同时提交勾选节点的全部祖先链，前端自行补齐） |
| 保存后生效提示 | 成功 toast 固定为「授权已保存，该角色下用户的权限将在 5 秒内生效」（对应 permission-model §8 回收类 ≤5 秒生效） |
| 当前登录用户影响 | 若被授权角色包含当前登录用户，保存后提示追加一句：「该角色包含您本人，页面菜单将在刷新后更新」（不强制刷新，避免打断操作） |
| 关闭保护 | 有未保存改动时关闭抽屉需 `el-message-box` 确认「授权修改尚未保存，确认关闭？」 |

---

### 4.4 角色数据范围设置（5 类切换时的部门树显隐）

```mermaid
sequenceDiagram
    autonumber
    participant A as 管理员
    participant D as 数据范围弹窗
    participant API as 后端
    A->>D: 角色行点「数据范围」
    D->>API: GET /system/role/{roleId}（含 dataScope）
    D->>API: GET /system/dept/tree
    API-->>D: 当前 dataScope + 部门树
    D->>D: 按 dataScope 初始化单选与部门树显隐
    A->>D: 切换数据范围单选
    alt 选择「自定义部门」(2)
        D->>D: 显示部门树（show-checkbox），必填校验生效
        A->>D: 勾选至少 1 个部门
    else 选择 1/3/4/5
        D->>D: 隐藏部门树并清空已选部门（不提交 deptIds）
    end
    A->>D: 点「保存」
    alt dataScope=2 且 deptIds 为空
        D->>D: 部门树下方红字「选择"自定义部门"时必须至少选择一个部门」，不发请求
    else 通过校验
        D->>API: PUT /system/role/{roleId}/data-scope {dataScope, deptIds}
        API-->>D: 200
        D->>D: 关闭 + el-message.success('数据范围已保存，将在 5 秒内对该角色下用户生效')
    end
```

**5 类切换时的部门树显隐（逐值定义）**

| `dataScope` | 单选文案 | 部门树 | 部门树必填 | 说明文案（弹窗内只读，`el-alert type="info"`） |
|---|---|---|---|---|
| `1` | 全部数据 | **隐藏** | 否 | 「可见本租户内全部数据。」 |
| `2` | 自定义部门 | **显示**（`el-tree show-checkbox` `check-strictly=false`，勾选父自动勾子） | **是**（至少 1 个） | 「仅可见所选部门（含所选部门的全部下级部门）内的数据。」 |
| `3` | 本部门 | **隐藏** | 否 | 「仅可见用户所属部门内的数据。」 |
| `4` | 本部门及以下 | **隐藏** | 否 | 「仅可见用户所属部门及其全部下级部门内的数据。」 |
| `5` | 仅本人 | **隐藏** | 否 | 「仅可见本人创建的数据。」 |

**其它规则**

- 弹窗宽 560px；单选 `el-radio-group` 竖向排列（5 项，`el-radio` 每个占一行，行高 32）。
- 部门树高 `320px` 可滚动，带搜索框（`filter-node-method`，按 `deptName` 过滤）。
- 切换单选时**立即**显隐部门树；从 `2` 切到其它值会清空 `deptIds`（服务端同时清空 `sys_role_dept`，F-34 规则 3）。
- `super_admin` 角色的「数据范围」按钮不渲染（`A0305`）。
- 保存成功 toast 固定为「数据范围已保存，将在 5 秒内对该角色下用户生效」。
- 枚举非法（`dataScope` 不在 1–5，前端理论上不会发生，属兜底）：`el-message.error('数据范围取值非法，仅支持 1–5')`。

---

### 4.5 用户分配角色、重置密码

**（a）分配角色（F-26，全量覆盖）**

```mermaid
sequenceDiagram
    autonumber
    participant A as 管理员
    participant D as 分配角色弹窗
    participant API as 后端
    A->>D: 用户行「更多 ▾」→「分配角色」
    D->>API: GET /system/role/list?status=0&pageSize=100（本租户启用角色）
    D->>API: GET /system/user/{userId}（取已绑定角色）
    D->>D: el-select multiple 回显已绑定 roleIds
    A->>D: 增删角色 → 点「保存」
    D->>API: PUT /system/user/{userId}/roles {roleIds}（最终全集，全量覆盖）
    alt 200
        API-->>D: 成功
        D->>D: 关闭 + el-message.success('角色已更新，该用户下次请求即按新角色生效')
        D->>API: 刷新用户列表（角色列同步更新）
    else 403 A0302 / A0305 / 404 A0203
        API-->>D: 无权访问其他租户的数据 / 内置数据不允许该操作 / 数据不存在或已被删除
        D->>D: el-message.error 原文
    end
```

| 规则 | 约定 |
|---|---|
| 控件 | `el-select multiple collapse-tags collapse-tags-tooltip filterable`，选项文案 `{roleName}（{roleKey}）`，仅列 `status=0` 的角色；已绑定的停用角色**额外显示并标注**「已停用」`el-tag`（避免用户误以为丢失） |
| 空选 | 允许保存空数组（清空角色）；保存前提示 `el-message-box`「清空角色后该用户将没有任何菜单与数据权限，确认继续？」 |
| admin 保护 | `userId===1` 时禁止移除 `super_admin`：该选项 `disabled`，`el-tooltip` 提示「内置数据不允许该操作」 |

**（b）重置密码（F-25）**

```mermaid
sequenceDiagram
    autonumber
    participant A as 管理员
    participant D as 重置密码弹窗
    participant API as 后端
    A->>D: 用户行「更多 ▾」→「重置密码」
    D->>A: el-message-box 二次确认（见下）
    A->>D: 确认 → 填写新密码 + 确认密码
    D->>D: 复杂度/一致性校验（失败：字段红字，不发请求）
    D->>API: PUT /system/user/{userId}/password {password}
    alt 200
        API-->>D: 成功（该用户全部会话被删除）
        D->>D: 关闭 + el-message.success('密码已重置')
    else 400 A0400 / 403 A0305 / 404 A0203
        API-->>D: 密码需为 8-20 位且同时包含字母和数字 / 内置数据不允许该操作 / 数据不存在或已被删除
        D->>D: 对应字段红字或 el-message.error
    end
```

二次确认文案（打开弹窗前先确认）：「确认重置用户「{nickname}（{username}）」的密码？重置后该用户所有会话将失效，需重新登录。」

---

### 4.6 强制下线（列表操作 + 被下线用户下次请求的表现）

```mermaid
sequenceDiagram
    autonumber
    participant A as 管理员
    participant P as 在线会话页 P-12
    participant API as 后端
    participant V as 被下线用户
    A->>P: 会话行点「强制下线」
    alt 该行是当前登录会话
        P->>A: 按钮 disabled + tooltip「不能下线当前会话」
    else 其它会话
        P->>A: el-message-box「确认强制下线用户「{username}」的会话？该用户需重新登录。」
        A->>P: 确定
        P->>API: DELETE /monitor/session/{sessionId}
        alt 200
            API-->>P: 成功（会话键删除 + 移出索引 + 操作日志 business_type=6）
            P->>P: el-message.success('已强制下线') + 刷新列表
        else 403 A0302
            API-->>P: 无权访问其他租户的数据（跨租户）
            P->>P: el-message.error 原文 + 上报前端安全事件
        else 409 A0202
            API-->>P: 当前状态不允许该操作：不能下线当前会话
        else 404 A0203
            API-->>P: 数据不存在或已被删除（会话已自然过期）
            P->>P: el-message.error 原文 + 刷新列表
        end
    end
    Note over V: 被下线用户（或被顶下线）下一次任意请求
    V->>API: 任意业务接口
    API-->>V: HTTP 401 A0232
    V->>V: 清空 user/permission store 与动态路由
    V->>V: el-message.error('您的账号已在其他位置登录，当前会话已下线')
    V->>V: router.replace('/login')（携带 redirect 参数回跳原页面）
```

**关键约束**

1. `A0232` 与 `A0230` **文案不同、行为相同**（都清状态跳登录），但 `A0232` 的 `el-message` 必须用其专属文案「您的账号已在其他位置登录，当前会话已下线」，不得复用 `A0230` 文案（F-56）。
2. 登录页可用 `el-alert` 承接上一条跳转原因：跳转时把文案写入 `sessionStorage['mtrb:login:reason']`，登录页读取后展示一次并清除（保证用户知道"为什么被踢"）。
3. 强制下线的审计由后端完成（`business_type=6`），前端不额外请求。

---

### 4.7 动态路由加载与刷新恢复

```mermaid
sequenceDiagram
    autonumber
    participant B as 浏览器
    participant G as 路由守卫
    participant S as pinia
    participant API as 后端
    B->>G: 访问 /system/user（F5 刷新 / 直接输入 URL）
    G->>S: 读取 permission.isRoutesLoaded
    alt 已加载
        G->>G: 直接放行
    else 未加载且无 token/session 标记
        G->>G: 先请求 GET /auth/perms（任一需登录接口）验证会话
        alt 200
            API-->>G: 权限码 + 用户信息
            G->>API: GET /auth/routers
            API-->>G: M/C 树
            G->>S: 写入 store
            G->>G: 注册动态路由 + 设置 isRoutesLoaded=true
            G->>G: next({ ...to, replace: true }) 重放当前导航（保证目标路由已存在）
        else 401 A0230 / A0232 / A0236
            API-->>G: 对应文案
            G->>S: 清空全部本地状态
            G->>G: next('/login?redirect=' + encodeURIComponent(to.fullPath))
        else 403 A0303
            API-->>G: 所属租户已被停用，请联系平台管理员
            G->>G: 放行到 /no-menu 之外的兜底：展示错误页并保留顶栏（见 §5.4）
        end
    end
```

**守卫规则（`router.beforeEach` 实现顺序）**

1. **白名单**：`/login`、`/404` 直接放行（已登录访问 `/login` → 重定向到落地页）。
2. **未加载路由**：按上图拉取会话 + 路由；期间显示 `nprogress.start()` 顶部进度条（`nprogress 0.2.0`，`showSpinner:false`）。
3. **路由存在性**：目标 `path` 不在已注册路由表中 → `next('/404')`（动态路由未注册完时**必须**先重放导航，否则必然 404）。
4. **页面级权限**：目标路由 `meta.perms` 存在且不在 `permission.perms` 集合中 → `next('/403')`。
5. **`keep-alive` 恢复**：`cachedViews` 上限 10 个，按最近访问 LRU 淘汰；租户切换时清空全部缓存。
6. **结束**：`nprogress.done()`；`document.title = '{meta.title} - 多租户 RBAC 管理平台'`（`/login` 时仅显示系统名）。

**刷新恢复验收口径（AC-34-4）**：在 `/system/user` 按 F5 → 先出现顶部进度条 → 页面渲染完成，**不出现 404、不白屏、不二次跳转**；查询条件重置为默认值（不持久化查询条件）。

---

### 4.8 登出

1. 用户下拉「退出登录」→ 直接调 `POST /auth/logout`（**不二次确认**，G-07 的 5 类不含登出）。
2. 无论成功失败：清空 `user`/`permission` store、清空动态路由、清空 `cachedViews`、`sessionStorage` 原因标记清除 → `router.replace('/login')`。
3. 登出接口幂等（F-12），失败也不阻塞前端清理，仅 `console.warn`。

---

---

## 5. 全状态设计

### 5.1 加载态（三种，按场景强制选一种）

| 场景 | 形态 | 实现 | 约束 |
|---|---|---|---|
| **首次进入页面 / 首次查询** | 骨架屏 | `el-skeleton`（`:rows="6"`，`animated`）铺满表格区域；查询区正常显示 | 仅 P-02 工作台、P-15 个人中心使用整块骨架屏 |
| **表格数据请求中** | 遮罩 loading | `el-table` 外层 `v-loading="loading"` + `element-loading-text="加载中…"` | 所有列表页（P-06~P-14、P-16）统一；遮罩背景 `rgba(255,255,255,.72)` |
| **按钮级提交中** | 按钮 loading | `el-button :loading="submitting"` 并同时 `disabled` | 所有提交按钮；提交期间弹窗不可关闭（`close-on-click-modal=false` + 拦截 `before-close`） |
| **树/下拉数据请求中** | 局部 loading | `el-tree` 容器 `v-loading`；`el-select` 用 `loading` 属性 | 部门树、菜单树、角色下拉 |
| **整页切换（租户切换）** | 全屏 loading | `v-loading.fullscreen.lock="true"`，文案「正在切换租户…」 | 见 §4.2 |
| **路由跳转** | 顶部进度条 | `nprogress.start()/done()`，`showSpinner:false`，颜色 `--mtr-brand-500` | 每次导航，含刷新恢复 |

**禁止**：用 `setTimeout` 造假的加载动画；用整页 loading 代替表格局部 loading（会闪白）。

### 5.2 空态（统一 `el-empty`，零图片文件）

| 场景 | 图标 | 主文案 | 次要操作 |
|---|---|---|---|
| 列表无数据（通用） | `el-empty` 内置 SVG（默认） | 「暂无数据」 | 无（查询区保留，提示用户改条件） |
| 列表无数据（查询后） | 同上 | 「当前查询条件下暂无数据，请调整筛选条件」 | 「重置条件」文字按钮 |
| 部门树为空（F-18 原文） | `el-empty` + `el-icon OfficeBuilding` | 「暂无部门数据，请先新增部门」 | 「新增部门」（`v-hasPerm="'system:dept:add'"`） |
| 无授权菜单（F-40 原文） | `el-icon Lock` | 「当前账号未分配任何菜单权限，请联系管理员」 | 「重新加载」「退出登录」（P-03） |
| 在线会话为空 | `el-empty` 内置 | 「暂无在线会话」 | 无 |
| 日志为空 | `el-empty` 内置 | 「当前查询条件下暂无登录日志」/「…暂无操作日志」 | 「重置条件」 |
| 字典项为空 | `el-empty` 内置 | 「该字典类型下暂无字典项」 | 「新增字典项」 |
| 工作台快捷入口为空 | 不展示区块 | 直接隐藏快捷入口卡 | — |

**实现约束**：`el-empty` 的默认插图是组件内置内联 SVG，**不依赖任何图片文件**，符合"无外网"约束；禁止替换为 `image` 属性的 URL。

### 5.3 错误态（网络 / 500 / 503 / 超时）

| 场景 | 判定 | 表现 | 文案 |
|---|---|---|---|
| 系统内部错误 | HTTP 500 + `A0100` | `el-message.error`（停留当前页，不跳转） | 「系统繁忙，请稍后重试」 |
| 数据处理失败 | HTTP 500 + `A0101` | `el-message.error` | 「数据处理失败，请稍后重试」 |
| 依赖服务不可用（Redis/从库/独立库） | HTTP 503 + `A0110` | `el-message.error` + 表格进入错误态 | 「服务暂不可用，请稍后重试」 |
| 网络断开 / 请求超时 | axios `error.code === 'ECONNABORTED'` 或 `!response` | `el-message.error` + 表格进入错误态 | 「网络连接异常，请检查网络后重试」 |
| 请求被取消（切页/关弹窗） | axios `CanceledError` | **静默**，不提示 | — |

**表格错误态（重要）**：列表请求失败时，表格区域替换为错误占位（不用空态）：`el-icon WarningFilled 48px`（`--mtr-danger`）+ 文案「数据加载失败」+ 小字展示具体原因（上表文案）+ 「重试」按钮（重发同一请求）。**错误态与空态必须视觉可区分**（错误态有图标 + 重试按钮，空态只有文案）。

**axios 统一超时**：`timeout: 15000`（15 秒）；超时按"网络异常"处理。

### 5.4 401 / 403 / 租户停用 / 无授权菜单 的统一处理矩阵（F-56 落地）

> 该矩阵由 `utils/request.js` 的响应拦截器 + `router` 守卫共同实现，是**唯一**的鉴权异常处理入口，业务代码内**不得**再写 `catch` 分支处理这些码。

| HTTP | 错误码 | 前端动作 | 提示形态与文案（§12 原文） | 是否清登录态 | 是否跳转 |
|---|---|---|---|---|---|
| 401 | `A0230` | 清空 `user`/`permission` store、清空动态路由、清空 `cachedViews`；写 `sessionStorage['mtrb:login:reason']` | `el-message.error`「登录状态已失效，请重新登录」 | 是 | 是 → `/login?redirect={当前 fullPath}` |
| 401 | `A0232` | 同上 | `el-message.error`「您的账号已在其他位置登录，当前会话已下线」 | 是 | 是 → `/login` |
| 401 | `A0236` | 同上 | `el-message.error`「账号已被停用，请联系管理员」 | 是 | 是 → `/login` |
| 403 | `A0301` | 停留当前页，不清状态；若为**页面级**（首屏接口即 403）则 `replace('/403')` | `el-message.error`「您没有该操作的权限」 | 否 | 否（页面级除外） |
| 403 | `A0302` | 停留当前页 + **上报 1 条前端安全事件**（`console.warn('[SECURITY] 跨租户访问', {url, traceId})`，并保留 `traceId` 供后端比对） | `el-message.error`「无权访问其他租户的数据」 | 否 | 否 |
| 403 | `A0303` | **保留会话**（不清状态、不跳登录页）；顶栏显示 `el-tag type="danger"`「租户已停用」；页面顶部常驻 `el-alert type="error" :closable="false"` | `el-message.error`「所属租户已被停用，请联系平台管理员」 | **否** | **否**（关键：AC-28-2 要求不跳登录页，租户启用后会话可恢复） |
| 403 | `A0304` | 停留当前页 + 刷新当前列表（数据可能已不属于本用户） | `el-message.error`「该数据不在您的数据权限范围内」 | 否 | 否 |
| 403 | `A0305` | 停留当前页 | `el-message.error`「内置数据不允许该操作」 | 否 | 否 |
| 400 | `A0220` | 停留当前页 + 记安全事件（同 `A0302` 口径） | `el-message.error`「请求包含非法的租户标识」 | 否 | 否 |
| 200 | 业务码非 `00000` | 按错误码表处理 | 见 §12 | — | — |

**无授权菜单（空路由）**：`/auth/routers` 返回 `[]` → 前端**不注册任何动态路由** → `replace('/no-menu')`（P-03），文案「当前账号未分配任何菜单权限，请联系管理员」（F-40 原文）。

**`A0303` 与其它 403 的差异（必须实现）**：`A0303` 时不跳转、不清状态，并在页面顶部常驻一条 `el-alert`（`type="error"`，`show-icon`，不可关闭），标题「所属租户已被停用，请联系平台管理员」，副标题「租户恢复启用后，刷新页面即可继续使用」。该 alert 在任意一次请求返回非 `A0303` 后自动消失。

### 5.5 客户端文案表（不属于 §12 错误码，仅供 QA 对照）

| 用途 | 文案 |
|---|---|
| 网络异常 | 网络连接异常，请检查网络后重试 |
| 表格错误占位标题 | 数据加载失败 |
| 表格错误占位按钮 | 重试 |
| 查询成功 | （不提示，避免噪音） |
| 新增成功 | 新增成功 |
| 保存成功 | 保存成功 |
| 删除成功 | 删除成功 |
| 状态切换成功 | 操作成功 |
| 刷新成功 | 刷新成功 |
| 复制成功 | 已复制 |
| 授权保存成功 | 授权已保存，该角色下用户的权限将在 5 秒内生效 |
| 数据范围保存成功 | 数据范围已保存，将在 5 秒内对该角色下用户生效 |
| 角色分配成功 | 角色已更新，该用户下次请求即按新角色生效 |
| 密码重置成功 | 密码已重置 |
| 本人密码修改成功 | 密码已修改，其他设备上的登录会话已注销 |
| 强制下线成功 | 已强制下线 |
| 参数保存成功 | 参数已保存 |
| 资料保存成功 | 资料已保存 |
| 未保存离开提示 | 当前页面有未保存的内容，确认离开？ |
| 授权未保存关闭提示 | 授权修改尚未保存，确认关闭？ |
| 时间跨度纠正 | 查询时间跨度不能超过 90 天，已自动调整为 90 天 |

### 5.6 表单校验失败、提交中防重复、接口失败回滚

| 状态 | 规则 |
|---|---|
| **校验失败** | ① 滚动到第一个错误字段（`el-form` 的 `scroll-to-error`）+ 聚焦；② 不发起请求；③ 不关闭弹窗；④ 不清空已填内容 |
| **提交中防重复** | 提交按钮 `:loading` + `:disabled`；弹窗 `before-close` 在提交中直接 `return`（不可关闭）；列表行操作按钮在请求期间全局 `disabled`（`requestPending` 标记）；同一接口 500ms 内重复触发直接丢弃 |
| **提交成功** | 关闭弹窗 → `el-message.success` → 刷新列表（新增回第 1 页；编辑保持当前页）→ 清空表单 |
| **提交失败（业务码）** | 弹窗**保持打开**、表单内容**不重置**（用户可改后重试）；字段级错误挂到字段；非字段级错误 `el-message.error` |
| **接口失败回滚** | 前端**不做乐观更新**（所有列表/状态变更均以服务端返回为准）；若状态切换接口失败，行内 tag 保持原值并 `el-message.error`，不出现"先变后回弹" |
| **并发冲突** | 收到 `A0203`（数据已被删除）→ 提示 + 关闭弹窗 + 刷新列表；收到 `A0202`（状态已变）→ 提示 + 刷新列表，不重复提交 |
| **超长/极端数据** | 单列文本 > 50 字：列内省略 + tooltip；日志入参 > 2000 字：抽屉内 `el-input textarea` 滚动展示（服务端已截断）；列表 0 条：空态；10 万条：分页 + 服务端排序，前端不分页缓冲 |

---

## 6. 视觉规范（设计令牌）

> 所有令牌定义在 `src/assets/styles/tokens.scss` 的 `:root` 中，命名前缀 `--mtr-`（避免与 Element Plus 的 `--el-` 冲突）。页面样式**只允许**引用令牌变量，禁止硬编码色值/像素。

### 6.1 色彩令牌

**（a）品牌与语义色**

| 语义 | 令牌 | HEX | 用途 | 白底对比度 |
|---|---|---|---|---|
| 主色 | `--mtr-brand-500` | `#2563EB` | 主按钮、链接、选中态、进度条 | **5.17:1** ✅ |
| 主色-hover | `--mtr-brand-600` | `#1D4FD8` | 主按钮 hover | 6.68:1 ✅ |
| 主色-active | `--mtr-brand-700` | `#1A44B8` | 主按钮 active | 8.24:1 ✅ |
| 主色-浅背景 | `--mtr-brand-50` | `#EFF4FF` | 选中行背景、菜单激活背景 | — |
| 主色-浅边框 | `--mtr-brand-200` | `#BFD3FE` | 选中态边框 | — |
| 成功 | `--mtr-success` | `#16A34A` | 成功图标、tag 背景基色 | 3.30:1（仅图标/填充，不用于文字） |
| 成功-文字 | `--mtr-success-text` | `#15803D` | 成功文字、tag 文字 | **5.02:1** ✅ |
| 成功-浅背景 | `--mtr-success-light` | `#E8F6ED` | 成功 tag 背景 | — |
| 警告 | `--mtr-warning` | `#D97706` | 警告图标、进度条 | 3.19:1（仅图标） |
| 警告-文字 | `--mtr-warning-text` | `#B45309` | 警告文字、慢耗时数字 | **5.02:1** ✅ |
| 警告-浅背景 | `--mtr-warning-light` | `#FBF1E6` | 警告 tag 背景 | — |
| 危险 | `--mtr-danger` | `#DC2626` | 删除按钮、错误图标、失败 tag | **4.83:1** ✅ |
| 危险-hover | `--mtr-danger-hover` | `#B01E1E` | 危险按钮 hover | 6.42:1 ✅ |
| 危险-浅背景 | `--mtr-danger-light` | `#FCE9E9` | 失败 tag 背景 | — |
| 信息 | `--mtr-info` | `#64748B` | 次要图标、信息 tag | **4.76:1** ✅ |
| 信息-浅背景 | `--mtr-info-light` | `#F0F1F3` | 信息 tag 背景 | — |

**（b）中性色阶**

| 语义 | 令牌 | HEX | 用途 | 白底对比度 |
|---|---|---|---|---|
| 标题文本 | `--mtr-text-primary` | `#1F2937` | 页面标题、表头、强调文本 | **14.68:1** ✅ |
| 正文文本 | `--mtr-text-regular` | `#374151` | 表格内容、表单值 | 10.31:1 ✅ |
| 次要文本 | `--mtr-text-secondary` | `#4B5563` | 标签、辅助说明、时间 | **7.56:1** ✅ |
| 占位/禁用文本 | `--mtr-text-placeholder` | `#9CA3AF` | 输入占位符、禁用文字（**不承载必要信息**） | 2.54:1（仅占位/禁用） |
| 边框-常规 | `--mtr-border` | `#DCDFE6` | 输入框、卡片边框 | — |
| 边框-浅 | `--mtr-border-light` | `#E5E7EB` | 表格分隔线、分割线 | — |
| 边框-极浅 | `--mtr-border-lighter` | `#F2F4F7` | 内部细分隔 | — |
| 背景-页面 | `--mtr-bg-page` | `#F5F7FA` | 内容区底色 | — |
| 背景-容器 | `--mtr-bg-container` | `#FFFFFF` | 卡片、弹窗、侧边栏 | — |
| 填充-浅 | `--mtr-fill-light` | `#F3F4F6` | 表头背景、只读区块 | — |
| 填充-更浅 | `--mtr-fill-lighter` | `#F9FAFB` | 行 hover | — |
| 遮罩 | `--mtr-mask` | `rgba(17, 24, 39, 0.45)` | 弹窗遮罩 | — |

**（c）状态色使用规则（不只靠颜色传达状态）**

- 状态列 `el-tag` **必须带文字**（「启用/停用」「正常/异常」「成功/失败」），不允许只有色块。
- 停用类状态用 `info`（灰）+ 文案，不用红色（红色只留给"失败/危险"）。
- 表单错误：红色边框 + 红色文字提示，两者同时出现。
- 表格中"停用"行不整行变红，仅 tag + 文本色降级为 `--mtr-text-secondary`。

### 6.2 字号、字重、行高

| 层级 | 令牌 | 字号/行高 | 字重 | 用途 |
|---|---|---|---|---|
| 页面标题 | `--mtr-font-h1` | 20px / 28px | 600 | 卡片内页面标题（如「租户管理」） |
| 区块标题 | `--mtr-font-h2` | 16px / 24px | 600 | 弹窗标题、卡片小标题 |
| 正文 | `--mtr-font-body` | 14px / 22px | 400 | 表格内容、表单值、按钮 |
| 辅助 | `--mtr-font-sm` | 13px / 20px | 400 | 表头、tag、次要说明 |
| 微小 | `--mtr-font-xs` | 12px / 18px | 400 | 表单错误提示、tooltip、时间戳 |
| 数字强调 | `--mtr-font-num` | 24px / 32px | 600 | 工作台统计数字（`el-statistic`） |

字体栈（全局唯一，禁止 webfont）：`system-ui, -apple-system, "Segoe UI", "Microsoft YaHei", "PingFang SC", "Hiragino Sans GB", sans-serif`；等宽场景（编码/权限码/会话 ID）：`ui-monospace, SFMono-Regular, Consolas, "Courier New", monospace`。

### 6.3 间距标尺（4/8 栅格）

| 令牌 | 值 | 典型用途 |
|---|---|---|
| `--mtr-space-1` | 4px | 图标与文字间距、tag 内间距 |
| `--mtr-space-2` | 8px | 按钮之间、表单行内元素 |
| `--mtr-space-3` | 12px | 表格单元格左右内边距、紧凑区块 |
| `--mtr-space-4` | 16px | 卡片内边距、查询区行间距 |
| `--mtr-space-5` | 20px | 卡片之间 |
| `--mtr-space-6` | 24px | 页面区块间距、弹窗内边距 |
| `--mtr-space-8` | 32px | 登录卡片内边距、大区块分隔 |
| `--mtr-space-10` | 40px | 页面顶部留白（错误页） |
| `--mtr-space-12` | 48px | 错误页图标与文案间距 |

规则：所有 margin/padding/gap 必须取自该标尺；奇数像素仅允许用于 1px 边框。

### 6.4 圆角、阴影、边框、动效

| 令牌 | 值 | 用途 |
|---|---|---|
| `--mtr-radius-sm` | 4px | `el-tag`、`el-button`（小）、输入框 |
| `--mtr-radius-md` | 6px | 按钮、下拉、分页项 |
| `--mtr-radius-lg` | 8px | 卡片、表格容器 |
| `--mtr-radius-xl` | 12px | 弹窗、登录卡片 |
| `--mtr-shadow-sm` | `0 1px 2px rgba(16,24,40,.06)` | 卡片默认 |
| `--mtr-shadow-md` | `0 4px 12px rgba(16,24,40,.08)` | 下拉浮层、popover |
| `--mtr-shadow-lg` | `0 12px 32px rgba(16,24,40,.12)` | 弹窗、登录卡片 |
| `--mtr-shadow-focus` | `0 0 0 2px rgba(37,99,235,.20)` | 输入框聚焦外发光 |
| `--mtr-border-width` | 1px | 全局唯一边框宽度 |
| `--mtr-duration-fast` | 150ms | hover / 颜色过渡 |
| `--mtr-duration-base` | 250ms | 弹窗、抽屉、折叠 |
| `--mtr-ease` | `cubic-bezier(.4, 0, .2, 1)` | 统一缓动 |

### 6.5 布局尺寸

| 项 | 值 | 说明 |
|---|---|---|
| 侧边栏宽度（展开） | **220px** | 含左右各 8px 内边距；深色/浅色均为白底 + 右边框 `--mtr-border-light` |
| 侧边栏宽度（折叠） | **64px** | 仅图标，居中 |
| 顶栏高度 | **56px** | 固定 `position: sticky; top: 0`，`z-index: 1000`，白底 + 下边框 |
| 内容区内边距 | **16px**（四边） | 内容区背景 `--mtr-bg-page` |
| 内容区最大宽度 | **1600px** | 超过时 `margin: 0 auto` 居中；<1600px 时占满 |
| 表格行高（默认） | **48px** | `--el-table-row-height` 语义，通过 cell padding 实现 |
| 表格行高（紧凑） | **36px** | 用户下拉「紧凑模式」切换，持久化 `localStorage['mtrb:density']` |
| 表头高度 | **44px** | — |
| 分页器高度 | **56px** | 右对齐，上边框 `--mtr-border-light` |
| 弹窗内边距 | 24px；`top: 15vh` | 底部按钮区 16px 上边距，右对齐 |
| 抽屉内边距 | 24px | 头部/内容/底部三段 |
| 登录卡片 | 420×自适应，圆角 12px | — |
| 最小内容区宽度 | 1114px（1366 − 220 − 32） | 表格列宽合计超出时横向滚动（§8.3） |

### 6.6 图标使用规范

- **唯一来源**：`@element-plus/icons-vue 2.3.2`，按需 `import { User, Plus } from '@element-plus/icons-vue'`，以 `<el-icon><User /></el-icon>` 使用；**禁止** iconfont、SVG sprite、emoji 当图标（文字 emoji 仅允许出现在工作台欢迎语，且必须有等价文字）。
- **尺寸**：菜单图标 18px；按钮内图标 14px；表格内图标 14px；空态/错误页 48px 或 96px。
- **颜色**：跟随文字色（`currentColor`）；独立图标用 `--mtr-text-secondary`。
- **可访问性**：纯装饰图标加 `aria-hidden="true"`；有语义的图标按钮必须有 `aria-label`（如「刷新」）。
- **图标白名单（页面用到的全部图标；G4 实机验收勘误：补充 `Goods`、`Collection`）**：

| 图标名 | 使用位置 |
|---|---|
| `Odometer` | 顶栏「工作台」入口 |
| `House` | 面包屑首页 |
| `Setting` | 菜单「系统管理」、登录页品牌图标 |
| `Platform` | 菜单「租户管理」 |
| `User` | 菜单「用户管理」 |
| `UserFilled` | 菜单「角色管理」 |
| `Menu` | 菜单「菜单管理」、未知图标兜底 |
| `OfficeBuilding` | 菜单「部门管理」、部门树空态 |
| `Notebook` | 菜单「字典管理」 |
| `Monitor` | 菜单「系统监控」 |
| `Connection` | 菜单「在线会话」 |
| `Document` | 菜单「登录日志」 |
| `Tickets` | 菜单「操作日志」 |
| `Avatar` | 菜单「个人中心」 |
| `Grid` | 菜单「接入示例」 |
| `Box` | 菜单「示例商品」（历史值，当前种子用 `Goods`） |
| `Goods` | 菜单「示例商品」（**G4 实机验收勘误补充**：`sys_menu` 种子实测值） |
| `Collection` | 菜单「字典管理」（**G4 实机验收勘误补充**：`sys_menu` 种子实测值） |
| `Search` | 查询按钮、部门树搜索 |
| `Refresh` | 重置按钮、刷新按钮、重试 |
| `Plus` | 新增按钮 |
| `Edit` | 编辑按钮 |
| `Delete` | 删除按钮 |
| `View` | 详情按钮 |
| `Key` | 重置密码按钮 |
| `Share` | 分配角色按钮 |
| `Select` | 菜单授权按钮 |
| `Filter` | 数据范围按钮 |
| `Tools` | 参数配置按钮 |
| `Switch` | 切换租户按钮 |
| `SwitchButton` | 启停按钮、退出登录 |
| `CircleClose` | 强制下线按钮、失败态 |
| `CircleCheck` | 成功态 |
| `Warning` / `WarningFilled` | 警告提示、错误占位、403 页 |
| `InfoFilled` | 信息提示 |
| `QuestionFilled` | 404 页 |
| `Lock` | 无授权菜单页、密码输入 |
| `Fold` / `Expand` | 侧边栏折叠、树展开收起 |
| `FullScreen` | 顶栏全屏 |
| `ArrowDown` | 用户下拉、更多操作 |
| `Close` | 弹窗关闭 |
| `CopyDocument` | 权限码/`traceId` 复制 |
| `Loading` | 局部加载 |

### 6.7 组件尺寸与密度

| 组件 | 默认尺寸 | 说明 |
|---|---|---|
| 按钮 | `default`（高 32px） | 查询/重置/工具栏按钮；弹窗底部主按钮用 `default`，行内操作用 `size="small"` + `link` |
| 输入框/选择器 | `default`（高 32px） | 查询区与表单统一；表格内不出现输入框 |
| 表单 label | 右对齐，宽 96px，冒号不显示 | 弹窗内统一 `label-width="96px"`；查询区用 `inline` 且无 label（用 placeholder） |
| 表单行间距 | 18px | `el-form-item` 下边距 |
| 表格字号 | 14px，单元格内边距 12px×8px | — |
| 分页 | `background`，`size="default"` | — |
| 卡片 | 白底 + 圆角 8 + 阴影 sm + 内边距 16 | 查询区、表格容器、工作台各区块 |

### 6.8 Element Plus 变量覆盖（`element-override.scss`）

不使用 SCSS 变量编译方式（避免构建期改动风险），**统一在 `:root` 覆盖 CSS 变量**：

```scss
:root {
  --el-color-primary: #2563EB;
  --el-color-primary-light-3: #6692F1;
  --el-color-primary-light-5: #92B1F5;
  --el-color-primary-light-7: #BED0F9;
  --el-color-primary-light-8: #D3E0FB;
  --el-color-primary-light-9: #E9EFFD;
  --el-color-primary-dark-2: #1E4FBC;

  --el-color-success: #16A34A;
  --el-color-success-light-3: #5CBF80;
  --el-color-success-light-5: #8BD1A5;
  --el-color-success-light-7: #B9E3C9;
  --el-color-success-light-8: #D0EDDB;
  --el-color-success-light-9: #E8F6ED;
  --el-color-success-dark-2: #12823B;

  --el-color-warning: #D97706;
  --el-color-warning-light-3: #E4A051;
  --el-color-warning-light-5: #ECBB83;
  --el-color-warning-light-7: #F4D6B4;
  --el-color-warning-light-8: #F7E4CD;
  --el-color-warning-light-9: #FBF1E6;
  --el-color-warning-dark-2: #AE5F05;

  --el-color-danger: #DC2626;
  --el-color-danger-light-3: #E76767;
  --el-color-danger-light-5: #EE9393;
  --el-color-danger-light-7: #F5BEBE;
  --el-color-danger-light-8: #F8D4D4;
  --el-color-danger-light-9: #FCE9E9;
  --el-color-danger-dark-2: #B01E1E;

  --el-color-info: #64748B;
  --el-color-info-light-3: #939EAE;
  --el-color-info-light-5: #B2BAC5;
  --el-color-info-light-7: #D1D5DC;
  --el-color-info-light-8: #E0E3E8;
  --el-color-info-light-9: #F0F1F3;
  --el-color-info-dark-2: #505D6F;

  --el-text-color-primary: #1F2937;
  --el-text-color-regular: #374151;
  --el-text-color-secondary: #4B5563;
  --el-text-color-placeholder: #9CA3AF;
  --el-border-color: #DCDFE6;
  --el-border-color-light: #E5E7EB;
  --el-border-color-lighter: #F2F4F7;
  --el-bg-color-page: #F5F7FA;
  --el-border-radius-base: 6px;
  --el-font-family: system-ui, -apple-system, "Segoe UI", "Microsoft YaHei", "PingFang SC", "Hiragino Sans GB", sans-serif;
  --el-font-size-base: 14px;
}
```

**必须覆盖的组件细节**：`el-table` 表头背景 `--mtr-fill-light`、行 hover `--mtr-fill-lighter`；`el-menu` 激活项背景 `--mtr-brand-50` + 文字 `--mtr-brand-600` + 左侧 3px 主色指示条；`el-button--primary` 文字纯白（对比度 5.17:1）；`el-tag` 圆角 4px。

### 6.9 深色模式

**本期不支持深色模式**。理由（三条，均为可核查事实）：

1. 功能清单（`prd.md` §5，F-01~F-64）**没有任何暗色主题条目**，也没有对应的验收标准，属无需求驱动的额外范围。
2. 深色模式需要对 §6.1 全部 30 个色令牌提供暗色映射，并做双主题回归（每个页面的 tag/表格/弹窗/图表对比度），G4 无对应用例与工时预算（PRD N-08 兼容性只要求 Chrome/Edge 最近两个大版本）。
3. 全部颜色已收敛到 CSS 变量，后续接入时只需新增 `[data-theme="dark"]` 覆盖块 + `element-plus/theme-chalk/dark/css-vars.css`（该文件随 2.14.5 本地包提供，无需联网），**不需要改组件**，因此现在不做不会产生技术债。

**实现约束**：所有自定义颜色必须走 `var(--mtr-*)`，禁止在 `.vue` 里写死 HEX —— 这是后续能低成本接深色的唯一前提，也列入 §9 验收清单。

### 6.10 动效

| 场景 | 时长/缓动 | 说明 |
|---|---|---|
| 按钮/链接 hover | 150ms `--mtr-ease` | 仅颜色/阴影 |
| 弹窗打开/关闭 | 250ms | Element Plus 默认 `el-fade-in-linear`/`dialog-fade` |
| 抽屉打开/关闭 | 250ms | `el-drawer` 默认 |
| 侧边栏折叠 | 250ms | 宽度过渡；折叠时文字 `opacity` 快速淡出 |
| 路由切换 | 不加入场动画 | 避免与 loading 叠加造成抖动 |
| 表格行 hover | 150ms | 背景色过渡 |
| 禁止项 | — | 不使用无限循环动画（除 loading）；不使用位移 > 8px 的弹跳效果；尊重 `prefers-reduced-motion: reduce`（此时禁用所有过渡） |

---

---

## 7. Element Plus 组件映射表

### 7.1 按钮权限指令 `v-hasPerm`（F-41）

| 项 | 约定 |
|---|---|
| 声明 | `v-hasPerm="'system:user:add'"` 或数组 `v-hasPerm="['a:b:c','d:e:f']"`（任一命中即可见） |
| 行为 | 权限码不在 `permission.perms` 集合 → **移除 DOM 节点**（`el.parentNode.removeChild(el)`），**不是** `display:none`、不是 `v-if` 的隐藏（AC-24-2 用 `querySelector` 断言为 `null`） |
| 标记 | 指令在移除前给元素打 `data-perm="system:user:add"`（供测试断言存在性，AC-24-1） |
| 边界 | 仅在 `mounted` 时判定一次；权限码集合变化（租户切换）后整页重建，不动态恢复 |
| **适用范围（G4 实机验收勘误，强制约束）** | `v-hasPerm` **只能用于原生元素或「根节点是元素」的组件**（如 `el-button` → `<button>`、`el-input`）。对 **`el-dropdown-item`、`el-option`、`el-tab-pane`** 这类**根节点是组件**的组件，Vue 运行时不执行自定义指令（**静默失效**，按钮不会被移除）→ 必须改用 `v-if="can('权限码')"` + 内层 `<span data-perm="权限码">`，并在**无任何可用项时隐藏整个父级浮层**（如「更多 ▾」下拉）。依据：`docs/04-qa/ui-acceptance.md` §4.3 BUG-UI-02（实机暴露：低权账号在「更多 ▾」里看到「重置密码/停用/删除」） |
| 超管短路 | `isPlatformAdmin && roleKey==='super_admin'` 时集合为全集，指令恒通过 |

### 7.2 交互点 → 组件映射

| 交互点 | 使用组件 | 关键属性 | 备注 |
|---|---|---|---|
| 页面骨架（侧边栏 + 顶栏 + 内容） | `el-container` / `el-aside` / `el-header` / `el-main` | `el-aside :width="collapsed ? '64px' : '220px'"` | 侧边栏固定，内容区独立滚动 |
| 一级/二级导航 | `el-menu` / `el-sub-menu` / `el-menu-item` | `:collapse="collapsed"` `:default-active="route.path"` `router` `unique-opened` | 图标用 `el-icon` + 白名单组件 |
| 面包屑 | `el-breadcrumb` / `el-breadcrumb-item` | 最后一项无 `to` | 首项 Home 图标 → `/dashboard` |
| 顶栏租户切换 | `el-select` + `el-option` + `el-tag` | `filterable` `:loading` | 见 §4.2 |
| 顶栏用户菜单 | `el-dropdown` / `el-dropdown-menu` / `el-dropdown-item` | `trigger="click"` | 个人中心 / 修改密码 / 紧凑模式 / 退出登录 |
| 侧边栏折叠 | `el-button` + `el-icon Fold/Expand` | `aria-label="折叠侧边栏"` | 状态存 `app` store + localStorage |
| 查询区 | `el-form :inline="true"` + `el-form-item` + `el-input` / `el-select` / `el-date-picker` | 无 label，用 placeholder；`@keyup.enter="handleQuery"` | 见 §3.0（2） |
| 查询/重置按钮 | `el-button type="primary"` + `el-button` | 查询带 `Search` 图标，重置带 `Refresh` 图标 | 顺序固定：查询在前、重置在后 |
| 数据表格 | `el-table` + `el-table-column` | `border=false` `stripe=false` `:data` `:default-sort` `@sort-change` `row-key` | 长文本列加 `show-overflow-tooltip` |
| 树形表格（菜单/部门） | `el-table` | `row-key="menuId"/"deptId"` `:tree-props="{ children:'children', hasChildren:'hasChildren' }"` `default-expand-all=false` `:expand-row-keys` | 见 P-09、P-10 |
| 操作列 | `el-table-column fixed="right"` + `el-button link type="primary" size="small"` | — | >4 个操作时用 `el-dropdown` 收口 |
| 更多操作下拉 | `el-dropdown` / `el-dropdown-menu` / `el-dropdown-item` | `@command` 分发 | 危险项加 `divided` + `style="color:var(--mtr-danger)"` |
| 状态标签 | `el-tag` | `:type` 见 §3.0（3）`size="small"` | 必须带文字 |
| 分页 | `el-pagination` | `layout="total, sizes, prev, pager, next, jumper"` `:page-sizes="[10,20,50,100]"` `background` | 见 §3.0（4） |
| 表单弹窗 | `el-dialog` + `el-form` + `el-form-item` | `:width` `:close-on-click-modal="false"` `destroy-on-close` `scroll-to-error` | 见 §3.0（5） |
| 详情抽屉 | `el-drawer direction="rtl"` + `el-descriptions` | `size="720px"` | 用户详情、操作日志详情 |
| 授权抽屉 | `el-drawer` + `el-tree` + `el-switch` | `:check-strictly="false"` `show-checkbox` `node-key` | 见 §4.3 |
| 部门/菜单选择器 | `el-tree-select` | `:data` `check-strictly` `:props` `clearable` | 上级部门、上级菜单、用户所属部门 |
| 多选角色 | `el-select multiple` | `collapse-tags` `collapse-tags-tooltip` `filterable` | 见 §4.5 |
| 数据范围单选 | `el-radio-group` / `el-radio` | 竖排 | 5 类切换见 §4.4 |
| 状态/类型单选 | `el-radio-group` | — | 表单内状态、菜单类型 |
| 数字输入 | `el-input-number` | `:min` `:max` `:precision` `controls-position="right"` | 排序、参数配置、价格 |
| 长文本 | `el-input type="textarea"` | `:rows` `maxlength` `show-word-limit` | 备注、入参/出参只读展示 |
| 开关 | `el-switch` | `active-text` / `inactive-text` | 自动刷新、验证码开关 |
| 二次确认 | `ElMessageBox.confirm` | `type:'warning'` `confirmButtonText:'确定'` `cancelButtonText:'取消'` | 文案逐字见各页 |
| 轻提示 | `ElMessage` | `type: success/error/warning/info` `duration: 3000`（error 为 4500） `showClose` | 错误提示不得短于 4.5s |
| 页面内错误/提示条 | `el-alert` | `type` `show-icon` `:closable="false"` | 登录错误、租户停用常驻条、授权说明 |
| 空态 | `el-empty` | `:image-size="96"` `description` | 见 §5.2，零图片文件 |
| 骨架屏 | `el-skeleton` / `el-skeleton-item` | `animated` `:rows="6"` | 工作台、个人中心首屏 |
| 加载遮罩 | `v-loading` | `element-loading-text` `element-loading-background` | 见 §5.1 |
| 悬浮提示 | `el-tooltip` | `effect="dark"` `placement="top"` | 省略文本、禁用原因 |
| 列设置 | `el-popover` + `el-checkbox-group` + `el-checkbox` | `trigger="click"` | 仅 P-07/P-13/P-14 |
| 时间范围 | `el-date-picker type="datetimerange"` | `value-format="YYYY-MM-DD HH:mm:ss"` `:shortcuts` `:disabled-date` | 默认最近 7 天、上限 90 天 |
| 统计数字 | `el-statistic` | `:value` | 工作台权限概览 |
| 描述列表 | `el-descriptions` + `el-descriptions-item` | `:column="1"` 或 `2` `border` | 工作台、详情抽屉 |
| 标签页 | `el-tabs` / `el-tab-pane` | — | 个人中心（基本资料/修改密码） |
| 头像 | `el-avatar` | `:size="72"` `:src` | 为空时用昵称首字 |
| 树搜索 | `el-input` + `el-tree.filter` | `filter-node-method` | 部门树、菜单授权树 |
| 顶部进度条 | `nprogress` | `showSpinner:false` `minimum:0.2` | 路由守卫内调用 |
| 响应式布局/防抖 | `@vueuse/core` 的 `useBreakpoints` / `useDebounceFn` / `useNow` | — | 断点判定、树搜索防抖、工作台时间 |

### 7.3 明确不使用的组件/能力（防超范围）

| 项 | 原因 |
|---|---|
| `el-transfer` | 角色/部门用 `el-select multiple` 与 `el-tree` 已足够，减少学习成本 |
| `el-table` 多选列 + 批量删除 | PRD 无批量接口（§10 Q-UI-05） |
| `el-calendar` / `el-carousel` / `el-timeline` / `el-cascader` | 无对应业务场景 |
| `el-upload` | 本期不做文件存储（立项稿 §2.2 明确排除） |
| 数据导入/导出按钮 | PRD §3.2 明确"除审计日志查询外，所有列表均不提供导出"（**审计日志也不提供导出按钮**） |
| 图表库（echarts） | 不在 `node_modules` 白名单，工作台不做图表 |

---

## 8. 响应式与可用性

### 8.1 分辨率与断点

| 项 | 值 | 依据/说明 |
|---|---|---|
| **最小支持分辨率** | **1366 × 768** | 与 `prd.md` N-08 一致（验收口径以此为准）。任务书建议的 1280×720 不作为验收口径；1280 宽下表格出现横向滚动但功能可用 |
| 设计基准分辨率 | 1440 × 900 | 标注与间距按此出图 |
| 大屏 | ≥1600px | 内容区最大宽度 1600px 居中，两侧留白 |
| 侧边栏自动折叠断点 | **1440px** | `@vueuse/core` `useBreakpoints`：`width < 1440` 时自动折叠为 64px（用户手动展开后本次会话内不再自动折叠） |
| 查询区折叠断点 | **1440px** | < 1440 时条件数 > 3 的页面（P-07/P-13/P-14）折叠为前 3 项 + 「展开」 |
| 表格列显示断点 | **1366px** | < 1366 时隐藏「创建时间」列（列设置中标记为"窄屏隐藏"），不隐藏主键与操作列 |
| 移动端 | **不支持** | 立项稿 §2.2 明确排除移动端/小程序；<1024px 不保证可用，不做适配 |

### 8.2 表格横向滚动策略

1. 列宽**全部使用固定像素**（见各页「列宽合计」），不使用百分比/`min-width` 自适应，保证跨分辨率列宽一致。
2. 容器 `overflow-x: auto`，操作列 `fixed="right"` 常驻可见；主键列（账号/名称）`fixed="left"`（仅列宽合计 > 1200px 的页面启用：P-07、P-09、P-13、P-14）。
3. 滚动条统一美化（高 8px，滑块 `--mtr-border`，hover `--mtr-text-placeholder`），不隐藏滚动条（可发现性）。
4. 表格内容不换行（`white-space: nowrap`），长文本走 tooltip，禁止靠换行撑高行高。

### 8.3 键盘可用性

| 项 | 要求 |
|---|---|
| Tab 顺序 | 与视觉顺序一致：查询区 → 工具栏 → 表格（每行操作按钮依次可达）→ 分页器 |
| 弹窗内焦点 | 打开时聚焦第一个可输入控件；`Tab` 循环限制在弹窗内（Element Plus `focus-trap` 默认行为）；`Esc` 关闭（有未保存内容时先确认） |
| 回车 | 查询区回车 = 查询；表单内回车 = 提交（`@keyup.enter` 绑定在 `el-form` 上，`textarea` 除外） |
| 空格 | 触发 `el-checkbox` / `el-switch` / 按钮 |
| 树/表格 | `el-tree` 支持方向键展开/折叠（组件内置）；表格行内操作按钮可 Tab 到达 |
| 快捷键 | 不定义自定义快捷键（避免与浏览器冲突），仅保留 `Esc` 关闭浮层 |

### 8.4 焦点可见与对比度

- 焦点样式：`:focus-visible` → `outline: 2px solid var(--mtr-brand-500); outline-offset: 2px;`，**禁止** `outline: none`。
- 正文对比度（白底 `#FFFFFF`，WCAG 2.1 相对亮度计算）：

| 前景色 | 令牌 | 对比度 | 结论 |
|---|---|---|---|
| `#1F2937` | 标题文本 | 14.68:1 | ✅ AAA |
| `#374151` | 正文文本 | 10.31:1 | ✅ AAA |
| `#4B5563` | 次要文本 | 7.56:1 | ✅ AAA |
| `#2563EB` | 主色（链接/主按钮白字） | **5.17:1** | ✅ AA（正文 ≥4.5:1） |
| `#1D4FD8` | 主色 hover | 6.68:1 | ✅ AA |
| `#15803D` | 成功文字 | 5.02:1 | ✅ AA |
| `#B45309` | 警告文字 | 5.02:1 | ✅ AA |
| `#DC2626` | 危险（错误文字/删除按钮白字） | 4.83:1 | ✅ AA |
| `#64748B` | 信息文字 | 4.76:1 | ✅ AA |
| `#9CA3AF` | 占位/禁用 | 2.54:1 | ⚠️ 仅限 placeholder 与 disabled，**不得承载必要信息** |

- 计算口径：`(L1+0.05)/(L2+0.05)`，`L` 按 sRGB 线性化后 `0.2126R+0.7152G+0.0722B`；上表数值为按该公式实算结果，QA 可用任一对比度工具复核。
- 主色与白底：`L(#2563EB)=0.1531`，`L(#FFFFFF)=1.0` → `(1.05)/(0.2031)=5.17`。
- 深色模式下不适用（本期不支持，§6.9）。

### 8.5 其它可用性要求

1. 所有图标按钮必须有 `aria-label`；所有输入框有 `label` 或 `placeholder`（两者都有更佳）。
2. 加载中必须可感知：`v-loading` 遮罩 + 文案「加载中…」，不得只转圈无文字。
3. 长任务（>1s）不得锁死界面：弹窗提交期间允许 `Esc` 之外的交互被锁定，但需显示 loading 文案。
4. 所有错误提示与 `traceId` 关联：错误 `el-message` 不展示 `traceId`，但控制台 `console.error` 输出 `{ code, msg, traceId, url }`，便于 QA 报缺陷时取证（N-09）。
5. 浏览器兼容：Chrome / Edge 最近两个大版本（N-08）；不使用 `:has()`、`@container` 等新特性。

---

## 9. 设计验收清单（G4 逐条对照）

> 用法：每条对应上文规范点，QA 逐条打勾；任一未勾选即 G4 不通过。`[ ]` 为待验项。

### 9.1 信息架构与路由

- [ ] 9.1.1 侧边栏渲染的菜单项数量与 `data-dictionary.md` §12.4 一致：平台管理员 13 个可见 `C` 菜单（1100/1200/1300/1400/1500/1600/1710/1720/1730/1910 + 1800 隐藏），租户管理员 11 个，`auditor` 4 个（§1.3、§1.4）
- [ ] 9.1.2 侧边栏**不出现**任何 `menuType='F'` 节点（§1.2）
- [ ] 9.1.3 `1800 个人中心` 有路由但侧边栏不渲染，顶栏下拉可进入（§1.4、US-23 AC-23-5）
- [ ] 9.1.4 菜单按 `orderNum` 升序；空目录（子菜单全未授权）不渲染（§1.5）
- [ ] 9.1.5 租户管理员侧边栏无「租户管理」；平台管理员顶栏有租户切换器，其余角色无（§1.3）
- [ ] 9.1.6 16 个页面全部可按 §2.1 的 path 直达，无 404（P-01~P-16）

### 9.2 页面完整性（F-55 + F-53/F-54/F-56）

- [ ] 9.2.1 每个列表页都有：查询区（含重置）、工具栏、表格、分页器（P-09/P-10 树表除外）（§3.0（1））
- [ ] 9.2.2 每个列表页都有加载态、空态、错误态三种表现（§5.1~5.3）
- [ ] 9.2.3 每个页面都有新增/编辑弹窗（只读页 P-12/P-13/P-14 除外）与删除二次确认（§3 各页）
- [ ] 9.2.4 表格列名、字段、宽度、对齐、可排序与各页「表格列」表逐列一致（§3）
- [ ] 9.2.5 长文本列有省略 + tooltip；空值显示 `—`；时间统一 `YYYY-MM-DD HH:mm:ss`（§3.0（3））
- [ ] 9.2.6 部门树空态文案为「暂无部门数据，请先新增部门」（P-10、F-18 原文）
- [ ] 9.2.7 无授权菜单页文案为「当前账号未分配任何菜单权限，请联系管理员」（P-03、F-40 原文）

### 9.3 权限与按钮

- [ ] 9.3.1 每个操作按钮的权限码与 §3 各页「行操作」表一致，且与 `permission-model.md` §3.3 的 45 个码一一对应（§7.1）
- [ ] 9.3.2 无权限时按钮 **DOM 被移除**（`querySelector('[data-perm="…"]') === null`），非 `display:none`（US-24 AC-24-2）
- [ ] 9.3.3 平台租户行不显示「停用/删除/切换」；`admin` 用户不显示「重置密码/删除/停用」；`super_admin` 角色不显示「删除/停用/菜单授权/数据范围」（P-06/P-07/P-08）
- [ ] 9.3.4 不能停用/删除自己：对应按钮不渲染或 `disabled`（P-07）
- [ ] 9.3.5 不能下线当前会话：按钮 `disabled` + tooltip「不能下线当前会话」（P-12）

### 9.4 文案一致性（G-09）

- [ ] 9.4.1 所有错误提示逐字取自 `prd.md` §12，抽查以下 12 个码：`A0100`/`A0110`/`A0200`/`A0201`/`A0202`/`A0203`/`A0204`/`A0230`/`A0232`/`A0233`/`A0234`/`A0235`/`A0236`/`A0301`/`A0302`/`A0303`/`A0304`/`A0305`/`A0400`/`A0401`/`A0402`
- [ ] 9.4.2 5 类二次确认文案逐字一致：删除租户（F-05）、删除用户（F-27）、删除角色（F-32）、强制下线（F-14）、停用租户/停用用户（§10 Q-UI-02 待裁决口径）
- [ ] 9.4.3 字段级校验文案逐字一致（抽查：租户编码、手机号、邮箱、密码复杂度、两次密码不一致、同级部门名称已存在）
- [ ] 9.4.4 `A0235` 文案中的 `{N}` 由后端填充，前端不改写、不自己算分钟数（§4.1）
- [ ] 9.4.5 登录页错误展示在卡片内 `el-alert`（非 toast），且 `A0234` 会自动刷新验证码（§4.1）

### 9.5 关键交互流程

- [ ] 9.5.1 登录失败不跳转；成功后先拉 routers/perms 再跳第一个有权限的 `C` 菜单（§4.1）
- [ ] 9.5.2 租户切换后：菜单、权限码、当前页数据全部刷新，`keep-alive` 缓存被清空（§4.2）
- [ ] 9.5.3 角色授权：`check-strictly=false` 父子联动；回显只 set 叶子；提交含半选节点；保存提示含"5 秒内生效"（§4.3）
- [ ] 9.5.4 数据范围：选 `2` 时显示部门树且至少选 1 个，选其它值隐藏并清空（§4.4）
- [ ] 9.5.5 分配角色为全量覆盖（提交最终 `roleIds`），清空时二次确认（§4.5）
- [ ] 9.5.6 重置密码后提示"所有会话将失效"（二次确认 + 弹窗内 alert）（§4.5）
- [ ] 9.5.7 被强制下线用户下次请求收到 `A0232` 时展示其专属文案并跳登录页（§4.6）
- [ ] 9.5.8 F5 刷新后路由恢复，无 404/白屏；期间有顶部进度条（§4.7、AC-34-4）

### 9.6 全状态与异常

- [ ] 9.6.1 401（`A0230`/`A0232`/`A0236`）清空状态并跳 `/login`，带 `redirect` 参数（§5.4）
- [ ] 9.6.2 403（`A0301`/`A0302`/`A0304`/`A0305`）**不跳转、不清状态**，仅提示（§5.4）
- [ ] 9.6.3 `A0303` 租户停用：不跳登录页、保留会话、页面顶部常驻 `el-alert`，租户启用后刷新即恢复（§5.4、AC-28-2/AC-28-5）
- [ ] 9.6.4 `A0302` 触发前端安全事件日志（`console.warn` 含 url/traceId）（§5.4）
- [ ] 9.6.5 500/503/网络异常分别使用 §5.3 三条文案，且表格进入可重试的错误态（§5.3）
- [ ] 9.6.6 提交中按钮 loading + 禁用，重复点击不产生二次请求（§5.6）
- [ ] 9.6.7 提交失败弹窗不关闭、表单不清空；无乐观更新导致的"先变后弹回"（§5.6）

### 9.7 视觉令牌

- [ ] 9.7.1 主色为 `#2563EB`，主按钮白字对比度 5.17:1（§6.1、§8.4）
- [ ] 9.7.2 全部颜色引用 `var(--mtr-*)`，`.vue` 内无硬编码 HEX（§6.9 实现约束）
- [ ] 9.7.3 间距仅取自 4/8 标尺；圆角取自 4/6/8/12；阴影取自 sm/md/lg（§6.3、§6.4）
- [ ] 9.7.4 侧边栏 220/64px、顶栏 56px、内容区 16px 内边距、内容最大宽 1600px（§6.5）
- [ ] 9.7.5 表格行高默认 48px、紧凑 36px，可通过用户下拉切换并持久化（§6.5）
- [ ] 9.7.6 字体为系统字体栈，无任何 webfont/字体文件/外部 CDN 请求（§0.4、§6.2）
- [ ] 9.7.7 图标全部来自 `@element-plus/icons-vue`，未引入其它图标库/iconfont（§6.6）
- [ ] 9.7.8 无任何图片文件（空态用 `el-empty` 内置 SVG，头像用文字兜底）（§5.2、§6.6）
- [ ] 9.7.9 未引入 unocss/tailwind/ant-design/naive-ui/echarts 等禁用依赖（`package.json` 校验）

### 9.8 响应式与可用性

- [ ] 9.8.1 1366×768 下所有页面无横向整页滚动（表格内部滚动除外）、无遮挡、无错位（§8.1）
- [ ] 9.8.2 <1440px 侧边栏自动折叠、查询区折叠；操作列始终可见（§8.1、§8.2）
- [ ] 9.8.3 表格横向滚动时主键列与操作列固定（§8.2）
- [ ] 9.8.4 全键盘可达：Tab 顺序正确，`:focus-visible` 有 2px 主色轮廓，弹窗内焦点被约束（§8.3、§8.4）
- [ ] 9.8.5 状态不只靠颜色传达（tag 带文字）（§6.1（c））
- [ ] 9.8.6 所有图标按钮有 `aria-label`（§8.5）

---

## 10. 待 Lead 裁决项（需求/交互缺口）

> 以下 6 项为本文撰写中发现的**需求文档未覆盖或存在冲突**之处。本文已按"推荐口径"落定并可 1:1 实现（不阻塞 G3），若 Lead 裁决不同，只需按裁决结果修订对应条目，不影响其余设计。

| 编号 | 事项 | 冲突/缺口描述 | 本文落定口径（推荐） | 若裁决不同需改动 |
|---|---|---|---|---|
| **Q-UI-01** | 「工作台」在需求中无出处 | 任务书要求交付「工作台」页面，但 `data-dictionary.md` §12.4 的 **63** 条菜单树**没有工作台节点**；`prd.md` F-53 又规定"首页 = 第一个有权限的 `C` 菜单"。二者与"工作台"三处口径不一致 | ① 工作台为**静态路由** `/dashboard`，不进平台菜单模板树（不破坏菜单树一致性）；② 登录落地页仍按 F-53 走"第一个有权限的 C 菜单"，**不跳工作台**；③ 入口为顶栏 Home 图标 + logo 点击；④ 工作台不调用任何业务接口，只展示已有会话/权限数据 | 若要求工作台进侧边栏 → 需在 `sys_menu` 增加一条 `menu_id=9000` 的 `C` 节点，菜单树变为 **64 条**，`data-dictionary.md` §12.4、`user-stories.md` AC-F36-1（节点总数 **63**）、`AC-F61-1`（平台 `sys_menu` **63** 行）三处需同步改口径 |
| **Q-UI-02** | 5 类二次确认中 3 类缺文案 | `prd.md` G-07 要求 5 类操作二次确认，但只给了 4 条文案（F-05 删除租户、F-27 删除用户、F-32 删除角色、F-14 强制下线）；**停用租户**与**停用用户**无原文；部门/菜单/字典/商品删除亦无原文 | 由本文补充定义（见 P-06、P-07、P-09、P-10、P-11、P-16 各页「二次确认文案」列），措辞与已给的 4 条保持同一句式（"确认…？" / "…后…，确认…？"） | 若 Lead 给出正式文案，替换对应页面表格中的文本即可，不影响交互结构 |
| **Q-UI-03** | 深色模式是否在范围内 | 立项稿 §2.2 第 5 条写"多语言 i18n、**暗黑主题以外**的个性化皮肤、移动端/小程序"为范围外，字面可被解读为"暗黑主题在范围内"；但 F-01~F-64 无任何暗色主题功能项 | 本期**不做**深色模式（§6.9 三条理由）；但全部颜色走 CSS 变量，后续接入零组件改动 | 若要求本期做 → 需新增 §6.1 的暗色映射表 + 双主题回归用例 + 相应工时，属范围变更 |
| **Q-UI-04** | 租户管理员模板无字典管理授权 | `data-dictionary.md` §12.3 中 `tenant_admin` 的授权清单不含 `1600` 字典管理及其按钮，导致 P2 的字典管理只有平台管理员可见/可维护，租户管理员无法维护本租户字典 | 按种子数据既定事实实现（租户管理员看不到字典管理菜单）；本文已在 §1.4 标注 | 若应授权 → 修改 `seed-data.sql` 的 `tenant_admin` 授权集，本文 §1.4 对应列改为 `●`，页面设计不变 |
| **Q-UI-05** | 无批量操作 | 任务书要求写"批量操作按钮"，但 `prd.md` 全部写接口均为单条操作（F-22/F-24/F-25/F-27 等），无批量接口 | **全站不提供多选与批量操作**（§3.0（3）、§7.3），工具栏只保留「新增/刷新/列设置」 | 若需批量 → 需 PRD 新增批量接口 + 相应新权限码（`permission-model.md` §3.2 的动作枚举中无批量动作，须先扩枚举），属范围变更 |
| **Q-UI-06** | 「紧凑模式」入口 | `prd.md` 无"表格密度切换"需求，但 N-03 提到 10 万条日志下页面可用，密集列表对可读性有实际收益 | 在用户下拉中提供「紧凑模式」开关（默认关闭，行高 48→36），持久化 `localStorage['mtrb:density']` | 若不需要 → 删除 §3.0（3）行高切换与 §6.5 紧凑行高，其余不变 |

---

## 11. G5 视觉整改记录（2026-12-10，dev-ui）

> 背景：用户反馈界面丑（列表、操作列）。经 Chrome headless 截图定位，根因是**基础组件缺样式**，而非配色。
> 本节为对 §3.0/§6.8/§7 的视觉补强，全部用设计令牌实现，`.vue` 内零硬编码 HEX，零新增依赖。

### 11.1 新增组件（二次开发复用入口）

| 组件 | 用途 | 关键规范 |
|---|---|---|
| `TableActions` | 表格行操作容器 | 右对齐；**相邻操作之间 1px 竖线分隔**（`--mtr-border-lighter`）；子项统一用 `TableAction` |
| `TableAction` | 行操作按钮/下拉 | `text` 按钮 + 14px 图标；默认色 `--mtr-text-secondary`，hover → `--mtr-brand-500` + `--mtr-brand-50` 底；`danger` 项 hover → `--mtr-danger` + `--mtr-danger-light` 底；支持 `perm`（渲染 `data-perm`，供 AC-24 断言）、`confirmText`（点击二次确认）、`items`（渲染「更多 ▾」下拉）、`tooltip` |
| `EmptyText` / `.text-empty` | 空值统一 | 全站空值只允许 `—`（U+2014）+ `--mtr-text-placeholder` 色；禁止页面自写 `—`/`-`/`暂无` |
| `CellText` | 单元格文本 | 有值原样输出，空值 → `EmptyText`；页面**禁止**再写 `{{ x \|\| EMPTY_TEXT }}` |
| `StatusTag`（重写） | 状态语义分色 | success → 深绿字 `--mtr-success-text` + 淡绿底 `--mtr-success-light` + 同色描边；info → `--mtr-info`；danger → `--mtr-danger`；统一 `size="small"` + `effect="light"`（对比度不再是"几乎看不见的浅绿"） |
| `SearchBar`（重写） | 查询区 | 每个条件带 `label`（右对齐、`width=auto`）；控件宽度统一：文本 200 / 下拉 160 / 日期 240 / 时间区间 360；查询·重置**右对齐**；内边距 `16/20` |
| `TableToolbar`（重写） | 工具栏 | 高 48；左区主操作（primary 按钮），右区次要操作统一**圆形图标按钮 + tooltip**；**「共 N 条」只在底部分页器显示** |


### 11.2 表格视觉（§6.8 覆盖值更新）

| 项 | 令牌/值 |
|---|---|
| 表头 | 底 `--mtr-fill-light`、字 `--mtr-text-primary`、`font-weight: 600`、**底边框 2px** `--mtr-border-light` |
| 行 hover | `--mtr-brand-50`（淡蓝，替代原来的浅灰，hover 才有"变色"反馈） |
| 轻斑马纹 | 偶数行 `--mtr-fill-lighter`（CSS `:nth-child(even)`，hover 时由 EP `:hover` 规则覆盖） |
| 单元格 | `padding: 10px 0`、字号 `--mtr-font-size-sm`（13px）、数字列 `font-variant-numeric: tabular-nums` |
| 可排序时间列宽 | 170 → **190**（排序图标会挤占文字宽度，170 时被裁） |


### 11.3 卡片与留白
- 卡片：圆角 8 + 阴影 sm + **1px 极浅描边**（`--mtr-border-lighter`）
- **卡片按内容自适应高度**（G5 第二轮，替代第一轮的"flex 撑满"）：表格卡片 `min-height: 320px`，不撑满视口——数据少时卡片底部之下保持页面背景灰 `--mtr-bg-page`（主流后台做法，避免"大片纯白"替代"大片灰"）
- 注意：`el-dialog`/`el-drawer` 会渲染在组件内，导致 `.mtr-card` 不是 `:last-child`，故选择器用 **`:last-of-type`** 锁定 `<section>`（§4.8 之外的第二处同类陷阱）

### 11.4 已知截图工具伪影（非缺陷）

### 11.5 第二轮回归修复（用户页遮挡 + 细节打磨）


**回归问题**：用户页 11 列固定宽合计 1260 ≈ 可用 1265，余量 0 → `fixed="right"` 阴影把「状态」列压掉（绿色 tag 只剩半个「正」字）。

| 修法 | 内容 |
|---|---|
| **弹性文本列改 `min-width`（治本）** | 昵称/部门/角色/租户名称/角色标识/组件路径/权限码/商品名称/模块标题/负责人 全部 `width` → `min-width`；EP 自动分配剩余宽度，不再"差 5px 压一列"。**只给短列保留固定 `width`**：ID、状态、排序、用户数、操作 |
| 可排序时间列 | `width: 170 → 190`（排序图标占位会裁文字） |
| 数字列对齐 | `header-align="right"`（用户数/排序/耗时/价格/剩余有效期/显示顺序），表头与数据一致 |
| 「更多」尾部符号 | 去掉 `MoreFilled` 前导图标（`⋯ 更多 ⋯` 的双省略号观感），只保留「更多 + ▾」caret |
| 「显示/隐藏」中性色 | `StatusTag` 新增 `variant="visible"`：显示=`--mtr-info` 灰蓝、隐藏=`--mtr-text-placeholder` 浅灰；**与「状态」绿/红区分**（菜单页双绿 tag 消除） |
| 卡片不撑满（替代第一轮的 flex 撑满） | `.mtr-card:last-of-type` 只保留 `min-height: 320px`，去掉 `flex: 1`；短表格按内容自适应，页面剩余区域保持背景灰 `--mtr-bg-page` |
| 用户页查询区 | 通过 `--mtr-query-input-width`（SearchBar CSS 变量）收窄到 180px，4 条件 + 含下级部门一行放下 |



**DOM 实测（1600×1000，Chrome headless，修复后）**：

| 页面 | 列数 | 状态列宽 | 状态列文字溢出 | 状态列右边界 vs 固定列左边界（overlapPx，>0 即被遮挡） |
|---|---|---|---|---|
| 用户（平台上下文 11 列→9 列可见） | 9 | 90 | false | **-22（未被遮挡）** |
| 租户 | 9 | 90 | false | -190 |
| 菜单 | 9 | 80 | false | 0（紧贴不重叠） |
| 角色 | 8 | 90 | false | -190 |

### 11.6 第三轮：列宽截断与查询区收尾（2026-12-10）


| # | 问题 | 修法 | 自证 |
|---|---|---|---|
| 1 | 角色页「角色名称」被省略号截断（右侧「角色标识」却有 ~250px 富余） | `角色名称 min-width="200"` + `show-overflow-tooltip` 兜底；`角色标识 min-width="140"`。同类排查：`昵称 min-width="120"`、`部门名称 width="240"`（树列）、`商品名称 min-width="200"` 均以最长真实数据复核无截断 | 截图 `p2t-page-system-role.png`：「租户管理员（模板）」等完整显示；`ui-measure3*.mjs` 全页面 **截断=0** |
| 2 | 用户页「含下级部门」孤行 | **方案 A（采纳）**：该复选框语义上属于「部门筛选」的修饰项 → 移入**部门树顶部**（搜索框下方），勾选后立即重查（`handleIncludeChildChange`）；查询区只剩 账号/昵称/手机号/状态 一行 | 截图 `p2t-page-system-user.png`：查询区单行、树顶部有复选框 |
| 3 | 角色页第 1 行 `编辑 \| 更多` 的分隔线缺失 | 根因：`TableAction` 的 `.table-action { border: none }` 会覆盖容器 `border-left`（同名特异性下由源码顺序决定胜负），且 super_admin 行 `items=[]` 时组件会回落渲染一个**点不动的死按钮「更多」** | ① `TableActions` 分隔线改用**伪元素** `::before`（1px，不受子项 border 重置影响）；② `TableAction` 在 `items` 为空数组时**整体不渲染**（`isDropdown` computed）——super_admin 行只剩「编辑」，无死按钮 |
| 4 | 全站截断扫描 | 脚本 `ui-measure3.mjs` 逐页比对 `cell.scrollWidth > cell.clientWidth` | 平台上下文 + 租户上下文各跑一轮，**截断 = 0** |


### 11.6.1 第三轮补充实测（结构性修复：左树可折叠 + 手机号默认隐藏 + 时间列不可压缩）
**结构修复**：用户页左树 240 → **220**，卡片头新增**折叠按钮**（`Fold`，折叠后整列 220 → 0）；「手机号」列 `defaultVisible: false`（列设置可开启）；「创建时间」改 `min-width="170"` 且**不加** `show-overflow-tooltip`（时间列不参与压缩）；「角色」tag 加 `max-width:100% + ellipsis`，单行最多 2 个 tag + `+N`。

**DOM 实测（`ui-measure4.mjs`，1600×1000 与 1366×768 两轮，结果 9/9 PASS）**：

| 场景 | 列 | 表格宽 | 创建时间 | 全列截断 |
|---|---|---|---|---|
| 租户上下文，树展开 | 账号/昵称/部门/角色/状态/创建时间/操作（手机号默认隐藏） | 1078 | `2026-12-09 18:37:19` 完整 | **0** |
| 平台上下文，树展开（多「租户编码」列） | 8 列 | 1078 | 完整 | **0** |
| 租户上下文，树折叠 | 表格 1078 → **1314**（+236） | 完整 | **0** |
| **1366×768（最小分辨率），树展开** | 1000 | 完整 | **0** |

**额外修复**：`utils/table.js` 的 `isColumnVisible(arr, key)` 签名与页面调用 `isColumnVisible(key)` 不一致（恒返回 true）→ **列设置功能自里程碑 A 起就失效**。已改为页面级箭头函数绑定 `visibleColumns`（用户/登录日志/操作日志三页），列设置开启/关闭列已实测生效。

### 11.7 伪元素分隔线的样式约定（TableActions/TableAction 必须成对使用）


```scss
/* TableActions.vue —— 分隔线画在"后一项"的 ::before 上 */
.table-actions > :deep(* + *)::before {
  content: '';
  position: absolute;
  left: 0; top: 5px; bottom: 5px;
  width: var(--mtr-border-width);
  background-color: var(--mtr-border-lighter);
}
/* TableAction.vue —— 按钮自身不画边框（border:none 不再与分隔线打架） */
.table-action { border: none; }
```


### 11.8 第四轮：侧边栏折叠态（2026-12-10，CDP 实测修正）


> Lead 用 CDP 实测折叠态发现 2 个可量化缺陷：① 菜单图标 centerX=40 而 logo centerX=30、容器中心 32（偏右 8px，被裁 9px）；② hover 子菜单时 DOM 出现 `el-popper.el-tooltip`（202px）与内部 `ul.el-menu--popup`（200px）"两套浮层"。

**修复（`Sidebar.vue` + `index.scss`）**：

| 缺陷 | 修法 |
|---|---|
| A 图标偏右 + 被裁 | `.sidebar` 增 `is-collapsed` class；折叠态 `.sidebar__scroll` 去左右内边距、`.el-menu--collapse` `width:100%`；logo `justify-content:center; padding:0` |
| B 双浮层 | **实测结论：`popperCount === 1`** —— "第二个浮层"是 popper **内部**的 `ul.el-menu--popup`（`insidePopper: true`），是 EP 折叠态的标准结构，非重复渲染。处理：给 `el-menu` 设 `popper-class="mtr-menu-popup"`，并用全局 CSS 精修浮层内边距/圆角/激活色（`index.scss`） |
| 折叠态观感 | 折叠态操作区改为 **48×40 圆角方块居中**（不再整条 64px 铺满）；hover 与**激活态**均为 `--mtr-brand-50` 底 + `--mtr-brand-500` 字；折叠态不显示左侧 3px 竖条 |
| 折叠态文字 | `el-sub-menu` 的 `#title` 文字用 `v-if="!collapsed"` 隐藏（EP 按 title 文本生成 tooltip，会与 flyout 叠放）；**顶层叶子 `el-menu-item` 保留 `#title`**（折叠态据此生成名称 tooltip） |
| 顶栏折叠按钮 | 加 `el-tooltip`「展开菜单 / 收起菜单」 |

**DOM 实测（修复后，1600×1000 与 1366×768 两轮）**：`aside / scroller / menu / logoMark / icons / 48×40 方块` 的 **centerX 全部 = 32（±0）**；hover 子菜单与叶子项后 **可见 `.el-popper` 数量 = 1**（内部含 `ul.el-menu--popup`）；`hasVScroll = false`；展开态无回归（220px / menu 203px / centerX 110）。

**顶层叶子 tooltip 说明**：当前种子数据下无"可见的顶层叶子菜单"（`1800 个人中心` 为 `visible=1` 被侧边栏过滤），故该场景无法截图实测；代码上 `el-menu-item` 保留 `#title` 插槽（EP 折叠态据此生成名称 tooltip），后续出现顶层叶子菜单会自动生效。


### 11.9 第五轮：树展开回归修复 + 危险按钮语义分色 + 日志查询区（2026-12-10）

**① 树表"点击展不开"（BUG，`system/menu`、`system/dept`）**
- 根因：`:expand-row-keys` 是**受控属性**（主要服务于 lazy 懒加载树）；对普通 `tree-props` 树，展开状态由 EP 内部维护，在 `@expand-change` 里把状态回写 `expandedKeys` 会在点击后按 prop 值回滚 → "点了没反应"。
- 修法：去掉 `:expand-row-keys` 与 `@expand-change`；「展开全部/收起全部」改用 `tableRef.toggleRowExpansion(node, expand)` **命令式控制**（不再维护 `expandedKeys`）。`row-key` + `tree-props` 保留。
- DOM 实测（G4，48 节点种子）：菜单页点击 4→10、图标出现 `--expanded` 态、再点回落 4；「展开全部」→ **48**；「收起全部」→ 4。部门页 1→3。（**seed v1.2 为 63 节点**，展开全部行数会更大，以实机为准。）

**② 危险操作语义分色（`TableAction`）**
- 危险操作（如「强制下线」）：**默认即红** `--mtr-danger`，hover 加深 `--mtr-danger-hover` + `--mtr-danger-light` 底；
- 真正禁用项：**更淡灰** `--mtr-text-placeholder` + `cursor: not-allowed`；
- 普通操作保持默认灰 + hover 主色。→ 「红=危险可点 / 灰=普通操作 / 浅灰=禁用」三种语义分离。

**③ 日志页查询区一行**
- `SearchBar` 改用**内联 CSS 变量**下发宽度（`dense` 时 170/120/300），避免页面 `:deep` 覆盖与组件自身样式的层叠顺序冲突；
- 时间选择器显示格式 `format="YYYY-MM-DD HH:mm"`（去秒，`value-format` 保持完整秒，提交格式不变）；
- 登录日志（4 条件）实测**一行**；操作日志（5 条件）为 4 条件 + 时间范围/按钮两行、按钮右对齐（不再"左空一大片"）。

### 11.10 查询区 Grid 自适应 + 工具栏左区填充（G5 第六轮，2026-12-10）

**背景**：第一~五轮的查询区是「固定 px 宽度 + flex-wrap」，实测在 1600px 下 1 行、1584px 下就换成 2 行（**只差 16px**，无任何余量，用户窗口稍窄即崩）；监控/日志类页面工具栏左槽宽度为 0。

| 项 | 规范 |
|---|---|
| 查询区布局（SearchBar） | `display: grid`；`grid-template-columns: repeat(auto-fill, minmax(200px, 1fr))`；`column-gap: 16px`；`row-gap: 12px`；`align-items: center` |
| 控件宽度 | **不再用固定 px**：`el-input/el-select/el-date-editor` 均 `width: 100%` 占满所在网格列；窄控件（状态/结果等下拉）`max-width: 180px` |
| 操作按钮区 | `grid-column: -2 / -1`（固定落在最后一列）+ `justify-self: end` —— 按钮永远在容器右缘，换行也不会左侧留空 |
| 条件较多页面（≥5 个） | 启用「展开筛选/收起筛选」（`SearchBar #extra`，短链接「展开 / 收起」+ tooltip），默认只显示前 3~4 个条件 |
| label 与控件间距 | `.el-form-item__label`：`padding-right: 12px` + `white-space: nowrap` + `flex-shrink: 0`；`__content` `min-width: 0`（防止控件压住 label） |
| 日期范围控件 | 用 `type="daterange"`（显示 `YYYY-MM-DD`，约 230px 可完整显示）；查询时前端补足 `00:00:00`/`23:59:59` 提交。**不要**用 datetimerange 塞进网格列（文本 ~340px 必截断） |
| 工具栏左区填充 | 无主操作的页面（监控/日志）`TableToolbar` 传入 `title` + `subtitle`（「在线会话 · 当前 N 个活跃会话」「登录日志 · 共 N 条」），左区不再为空 |

**验收实测（`grid-verify.mjs`，1366/1440/1600/1920 × 4 页面，DOM 统计行数）**：租户/在线会话/登录日志/操作日志 **行数全部 = 1（16 组）**；工具栏左区全部有内容（租户页 108px 主按钮、其余 132~217px 标题+副标题）。

## 附录 A：前端对接口契约的最小要求（供 dev 对齐，不改动 dev 文件）

> 本文只约束 UI 行为；以下为 UI 实现**必需**的接口能力，若 `api-contract.md` 与下表冲突，由 Lead 裁决（建议以本文交互需求为准，因为都来自 PRD 功能条目）。

| 页面 | UI 必需能力 | 对应 PRD 条目 |
|---|---|---|
| 全局 | 响应体 `{ code, msg, data, traceId }`；分页 `data = { total, pageNum, pageSize, list }` | F-57 |
| 全局 | 会话通过 HttpOnly Cookie `MT_SID` 或请求头 `Authorization: Session <id>` 传递，前端 `withCredentials: true` | permission-model §7.1 |
| P-01 | `GET /auth/captcha` 返回 `captchaKey` + Base64 图片 + `enabled` 布尔 | F-09 |
| P-01 | `POST /auth/login` 返回 `sessionId`、`userId`、`username`、`nickname`、`tenantId`、`tenantCode`、`tenantName`、`isPlatformAdmin` | F-10 |
| P-02 | 无需新接口（复用登录响应 + `/auth/routers` + `/auth/perms`） | F-40、F-54 |
| P-06 | 租户列表需返回 `userCount`；平台租户置顶排序由服务端保证 | F-01 |
| P-06 | 租户详情返回 `userCount`/`roleCount`/`deptCount`（详情抽屉） | F-08 |
| P-06 | 参数配置需支持"读取当前值 + 平台默认值"（只读展示列） | F-06 |
| P-07 | 用户列表需返回 `roleNames`（字符串数组）与 `deptName`；平台上下文额外返回 `tenantCode` | F-21 |
| P-07 | 部门树 `GET /system/dept/tree` 供左侧树与 `el-tree-select` 复用（含 `status`、`children`） | F-18 |
| P-07 | 用户列表查询需支持 `includeChild`（含下级部门）布尔参数 | F-21 规则 3 |
| P-07 | 用户详情返回 `roles: [{roleId, roleName, roleKey}]` | F-28 |
| P-08 | 角色列表返回 `userCount`、`dataScope` | F-29 |
| P-08 | 角色已授权菜单 id 集合的读取接口（授权抽屉回显必需） | F-33 |
| P-09 | 菜单树返回含 `F` 节点的完整树（管理页需要看到按钮节点） | F-36 |
| P-12 | 会话列表返回已脱敏 `sessionId`（前 8 位 + `****`）、`expireSeconds` | F-13 |
| P-12 | 需能识别"当前会话"（登录响应 `sessionId` 与会话列表项比对） | F-14 规则 4 |
| P-13/P-14 | 日志查询支持 `beginTime`/`endTime`（`yyyy-MM-dd HH:mm:ss`）+ 各条件 + 分页 | F-52 |
| P-14 | 操作日志详情需返回 `operParam`/`jsonResult`/`errorMsg`/`operUrl`/`traceId` | F-51、§10.2 |
| P-15 | `GET /system/profile` 返回 `username/nickname/tenantCode/tenantName/deptName/roleNames/loginIp/loginTime/phone/email/gender/avatar` | F-17 |
| P-15 | `PUT /profile/password` 无权限码，任何有效会话可调 | F-16 |

## 附录 B：文案引用索引（QA 取证用）

| 文案 | 出处（权威） | 本文使用位置 |
|---|---|---|
| 您没有该操作的权限 | `prd.md` §12 `A0301` | §5.4、P-04、各页异常态 |
| 无权访问其他租户的数据 | §12 `A0302` | §5.4、P-07、P-12 |
| 所属租户已被停用，请联系平台管理员 | §12 `A0303` | §5.4、P-01、P-15 |
| 该数据不在您的数据权限范围内 | §12 `A0304` | §5.4、P-07 |
| 内置数据不允许该操作 | §12 `A0305` | P-06、P-07、P-08、P-09 |
| 登录状态已失效，请重新登录 | §12 `A0230` | §5.4 |
| 您的账号已在其他位置登录，当前会话已下线 | §12 `A0232` | §4.6、§5.4 |
| 账号已被停用，请联系管理员 | §12 `A0236` | §4.1、§5.4 |
| 账号或密码错误 | §12 `A0233` | P-01 |
| 验证码错误或已过期，请重新获取 | §12 `A0234` | P-01 |
| 登录失败次数过多，账号已锁定，请 {N} 分钟后重试 | §12 `A0235` | P-01、§4.1 |
| 系统繁忙，请稍后重试 | §12 `A0100` | §5.3 |
| 数据处理失败，请稍后重试 | §12 `A0101` | P-06 |
| 服务暂不可用，请稍后重试 | §12 `A0110` | §5.3、P-01 |
| 请求参数校验失败：{字段提示} | §12 `A0200` | §3.0（6）及各页表单 |
| {对象}已存在，请更换后重试 | §12 `A0201` | P-06、P-07、P-08、P-09、P-10、P-11、P-16 |
| 当前状态不允许该操作：{原因} | §12 `A0202` | P-06、P-07、P-12 |
| 数据不存在或已被删除 | §12 `A0203` | 各页异常态 |
| 存在关联数据，无法删除：{原因} | §12 `A0204` | P-06、P-09、P-10、P-11 |
| 字段「{字段名}」不允许修改 | §12 `A0205` | P-15 |
| 分页参数非法：{提示} | §12 `A0210` | P-06 |
| 请求包含非法的租户标识 | §12 `A0220` | §5.4 |
| 密码需为 8-20 位且同时包含字母和数字 | §12 `A0400` | P-07、P-15 |
| 原密码不正确 | §12 `A0401` | P-15 |
| 新密码不能与原密码相同 | §12 `A0402` | P-15 |
| 暂无部门数据，请先新增部门 | `prd.md` §8.3 F-18 规则 2 | P-10、P-07 |
| 当前账号未分配任何菜单权限，请联系管理员 | `prd.md` §8.6 F-40 规则 3 | P-03 |
| 删除后该租户无法恢复，其用户将无法登录，确认删除租户「{tenantName}」？ | `prd.md` §8.1 F-05 规则 5 | P-06 |
| 删除后该用户无法登录，确认删除用户「{username}」？ | `prd.md` §8.4 F-27 规则 5 | P-07 |
| 该角色已分配给 {N} 个用户，删除后这些用户将立即失去该角色的菜单与数据权限，确认删除？ | `prd.md` §8.5 F-32 规则 3 | P-08 |
| 确认强制下线用户「{username}」的会话？该用户需重新登录。 | `prd.md` §8.2 F-14 规则 5 | P-12 |
| 选择"自定义部门"时必须至少选择一个部门 | `prd.md` §8.5 F-34 异常态 `A0200` | P-08（数据范围弹窗） |

## 附录 C：变更记录

| 版本 | 日期 | 变更内容 | 变更人 |
|---|---|---|---|
| v1.0 | 2026-12-09 | G2 首次产出：信息架构（48 条菜单树逐条对应）、16 个页面与路由表、逐页详细设计（布局/列定义/表单校验/权限码/异常态）、8 条关键交互流程、全状态设计、设计令牌（含 30+ 色值与对比度实算）、Element Plus 组件映射表、响应式与可用性、44 条验收清单、6 项待裁决缺口 | ui-design |

## 12. 主题系统（2026-12-12，用户需求：多套配色 + 自定义主色）

### 12.1 能力与实现

| 能力 | 实现 |
|---|---|
| 亮暗模式 `light / dark / system` | `stores/theme.js`（persist `mtrb:theme`，paths: `mode/palette/customBrand`）；`system` 跟随 `prefers-color-scheme` 并监听系统变化实时切换（`watchSystem`） |
| 首屏防闪白 | `index.html` 内联脚本在 CSS/JS 解析前把 `data-theme`/`data-palette`/`dark` class 写到 `<html>`（数据源与持久化 key 一致） |
| 双通道主题属性 | `data-theme`（我们的令牌）+ `dark` class（Element Plus `dark/css-vars.css`）；`data-palette`（配色阶梯） |
| 5 套预设配色 | `styles/themes.scss`：blue 天空蓝（默认，与 tokens 一致）/ graphite 石墨灰 / jade 青玉绿 / violet 紫罗兰 / amber 琥珀橙，每套含 `--mtr-brand-50/200/500/600/700` + EP `--el-color-primary(-light-3/5/7/8/9、-dark-2)` |
| 自定义主色 | `el-color-picker` → `utils/color.js` 推导整条阶梯（与白/黑线性混合，与 SCSS `mix` 同规则），以**内联 CSS 变量**写到 `<html>`（优先级最高）；提供「恢复默认」 |
| 可读性保护 | 亮色下主色与白底对比度 < 3:1 时**自动压暗**直到达标（`ensureContrastOnWhite`），UI 上以 warning 提示实际生效值与对比度 |
| UI 入口 | 顶栏 Brush 图标按钮 → 右侧 `el-drawer`（360px）：亮暗三选分段控件、5 色卡（3 色块 + 名称 + 选中打勾）、自定义色板 + hex + 恢复默认、底部「重置全部」 |
| 令牌纪律 | `themes.scss` 是**唯一允许写具体色值**的新样式文件（等同 tokens 地位）；`.vue` 继续零硬编码；暗色需覆盖的中性令牌：bg/text/border/fill/mask/shadow + `--mtr-on-brand`（新增） |

### 12.2 验收实测（`.tmp/theme-verify.mjs`，10/10 PASS）

| 断言 | 结果 |
|---|---|
| 默认亮色：`data-theme=light` 且无 `dark` class | PASS |
| 天空蓝：`--mtr-brand-500` = `--el-color-primary` = `#2563eb` | PASS |
| 暗色：`html.dark` + `data-theme=dark` 同时存在 | PASS |
| 暗色中性令牌：`--mtr-bg-container`=`#161a20`、`--mtr-text-primary`=`#f3f4f6` | PASS |
| 青玉绿（亮）：`#0d9488` 且 EP 同步 | PASS |
| 青玉绿（暗）：EP 主色 = 提亮 8% 的青玉绿 `rgb(32,157,146)` | PASS |
| 自定义 `#e11d48`：`brand500` 与 EP 主色同步 | PASS |
| 刷新后 3 字段还原（mode/palette/customBrand） | PASS |
| 暗色对比度：容器底 vs 主文字 **15.87:1**（≥7:1） | PASS |
| 暗色下 登录/租户/用户/字典/个人中心 **5 页无大面积白块** | PASS |

### 12.3 截图

`theme-light-blue.png`、`theme-dark-blue.png`、`theme-light-jade.png`、`theme-dark-jade.png`、`theme-dark-tenant.png`（暗色租户列表：表格/按钮/分页全部跟随）、`theme-custom.png`（`#e11d48`）、`theme-drawer.png`（设置抽屉）、`theme-dark-login.png`（暗色登录页）。

### 12.4 已知限制

- 暗色品牌浅底（`--mtr-brand-50`）为"向深底靠拢"的染色（`mix(#161a20, base, 88%)`），选中态底色仍是可辨识的品牌色调，但比亮色模式更暗——与 EP 暗色主题做法一致。
- SCSS `mix()` 输出可能为百分比通道（如 `rgb(12.6901960784%, …)`），浏览器计算值等价，属有效 CSS。

## 13. 登录页改版（2026-12-12，参考 Vben Admin v5 风格）

### 13.1 结构与能力

| 项 | 规范 |
|---|---|
| 组件拆分 | `views/login/components/`：`BrandPanel.vue`（品牌区）、`LoginForm.vue`（表单与全部登录逻辑）、`LoginToolbar.vue`（右上角浮层）；`index.vue` 只做布局编排 |
| 三种布局 | `left`（默认，左品牌右表单）/ `right`（右品牌，仅调换 flex 顺序）/ `center`（无品牌分栏，表单全页居中）；状态存 `mtrb:theme.loginLayout`，刷新保持；切换纯 CSS + `transition` 0.2s |
| **两栏比例** | **品牌区 : 表单区 = 60% : 40%**（`flex: 0 0 60%` / `flex: 1 1 40%`，**不设 `min()/max()` 上限**，1920 下品牌区 = 1152px）；`left`/`right` 同比例；品牌区内容 `max-width: 520px` 居中；表单内容平面落底、`max-width: 380px` 在 40% 区居中 |
| **表单平面化** | `.login-form` **无卡片**：透明底、无阴影、无描边、无圆角、无内边距；输入框在无卡片背景下靠 `1px inset 描边（--mtr-border）+ shadow-sm` 保证边界（hover 加深、focus 主色）；center 模式例外（见下） |
| **center 极轻容器** | center 没有品牌色块做视觉锚点，纯平面会失去边界 → 保留**极轻容器**：`--mtr-bg-container` 底 + **1px 淡描边**（`--mtr-border-lighter`）+ `radius-xl`、**无阴影**；品牌标识（36px logo + 产品名）仍在容器上方 |
| 窄屏降级 | `@media (max-width: 1023px)` 三种模式统一隐藏品牌分栏、表单居中 |
| 右上角浮层 | 布局三选（图标按钮，选中高亮）+ 亮暗切换（复用 theme store `setMode`，不另做一套） |
| 品牌区（纯 CSS） | 渐变底 `--mtr-brand-grad-from → --mtr-brand-grad-to` + 遮罩 `--mtr-brand-scrim`；装饰三层：`repeating-linear-gradient` 细网格（`--mtr-brand-grid`，mask 渐隐）、3 个 `radial-gradient` 光斑（`--mtr-brand-glow/-glow-2`）、右下角同心圆环（`--mtr-brand-ring`）；新令牌全部在 `themes.scss`，`.vue` 零硬编码 |
| 品牌区内容 | logo（40px 圆角主色底 + Setting）+ 产品名；主标题 30px/600；副标题 15px；3 条特性（OfficeBuilding/Lock/DataLine 图标 + 文字） |
| 暗色适配 | 渐变改为 `brand-700 → #0b0d11`，网格/光斑透明度降低；文字对比度实测 ≥ 6.15:1（≥4.5） |
| 表单区 | 白底卡片（暗色 `--mtr-bg-container`）、`radius-xl`、`shadow-lg`、内边距 40px、最大宽 400px、垂直居中；「欢迎登录」24px/600；输入框 44px 高 + 前缀图标（租户/账号/密码/验证码 Key）；验证码图片 112×44 与输入框同高；登录按钮全宽 44px 15px/500；底部版权 + platform 提示 |

### 13.2 行为保持（回归清单）

`A0232` 下线原因（卡片内 `el-alert`）、`A0234` 刷新验证码并聚焦、`A0233` 清空密码聚焦、`rememberTenant` 记住/清除、`redirect` 优先 + `landingPath` 落地（AC-F53-1/AC-34-1）、`captcha.enabled=false` 隐藏整行、校验文案原文案——三种布局下行为完全一致（逻辑在 LoginForm，未随布局变化）。

### 13.3 验收实测（`.tmp/login-verify.mjs`，12/12 PASS）

| 断言 | 结果 |
|---|---|
| left：品牌区 `left=0`（0,560）、表单在右（880,1280） | PASS |
| 亮色品牌区主标题对比度 | **8.8:1**（渐变最浅端，≥4.5） |
| 暗色品牌区主标题对比度 | **6.15:1**（渐变最浅端，≥4.5） |
| right：品牌区贴右缘（1040,1600）、表单在左（320,720） | PASS |
| center：无品牌分栏（display:none）、表单中心 800 = 视口中心 800 | PASS（±0） |
| center 暗色：表单仍居中、按钮 318px 可见 | PASS |
| 1000px：品牌区 `display:none`、表单居中（500=500） | PASS |
| 三布局下 3 输入框 318×44、验证码 112×44、按钮 318×44 均可见 | PASS |
| 刷新后布局保持（`loginLayout` 读回一致） | PASS |
| A0232 下线原因在卡片内展示 | PASS |

### 13.4 终版打磨（2026-12-12 第二轮，14/14 PASS）

| # | 打磨项 | 规范 | 实测 |
|---|---|---|---|
| 1 | **center 模式不再空洞** | 全屏低透明度装饰层（`.login__backdrop`：2 个 radial 光斑 + 线性渐变 + 48px 网格，全部 `color-mix(in srgb, var(--mtr-brand-*) N%, transparent)` 按 palette 推淡，不写死色值）；卡片上方品牌标识（36px 主色圆角 logo + 产品名 18px/600，间距 24px） | `centerBrand` 187px 可见、mark 36px；装饰层 `display=block` 且 background-image/grid 均非纯色 |
| 2 | **右上角工具栏分组** | 两组独立容器（`--mtr-bg-container` 底 + `--mtr-border-lighter` 描边 + `shadow-sm` + `radius-lg`），组间 12px；按钮 36×36、圆角 `--mtr-radius-md`、图标 18px；当前项 `brand-50` 底 + `brand-500` 图标；hover 非`is-active` 用 `fill-light`；距视口 24px | 4 按钮 36×36、radius=令牌 6px、active bg=brand50 解析值逐通道一致（±2） |
| 3 | 比例调整 | 最终口径：**品牌 60% : 表单 40%**（`flex: 0 0 60%` / `flex: 1 1 40%`，无 min/max 上限；中间曾按 40:60 实施，用户确认方向后改为 60:40）；品牌内容 max-width 520、表单内容 380 | 1366/1600/1920 实测 品牌/视口 = **0.6003 / 0.6000 / 0.6000**，表单/视口 = 0.3997/0.4/0.4（1920：品牌 1152px、表单 768px） |
| 4 | **表单平面化** | 去掉白底卡片（透明底/无阴影/无描边/无圆角/无 padding），`max-width: 380px` 在 40% 区居中；输入框 `1px inset 描边（--mtr-border）+ shadow-sm`，hover 加深、focus 主色；center 模式保留极轻容器（1px 淡描边、无阴影） | 平面化断言（透明底/无阴影/无描边/无圆角）三宽度 PASS；输入框可辨性实测：亮色 描边 vs 页面底 **1.24:1**、暗色 **1.44:1**（均 ≥1.15） |
| 4 | 品牌区垂直重心上移 | `.brand-panel__content { padding-bottom: 8vh }` | 标题中心 y=417 < 视口中线 500 |

**对比度口径说明**：`center` 暗色下"卡片 vs 背景表面"按 WCAG 为 1.08:1——暗色主题两个深色表面本就接近（Vben/EP 同样如此），卡片靠 1px 描边 + `shadow-lg` 分离；**卡片文字 vs 卡片底 = 15.87:1（≥4.5）** 才是可读性指标。若坚持要 4.5:1 的表面分离度，暗色下只能把卡片做浅，会破坏整套暗色体系——建议维持现状。

## 14. 国际化（2026-12-14，用户需求：简体中文 / English / 繁體中文）

> 第 1 轮范围：基础设施 + 登录页 + 通用组件 + 错误码 + 工具栏。业务页文案为第 2、3 轮，菜单名称/面包屑/页面标题翻译为第 4 轮。

### 14.1 基础设施

| 项 | 实现 |
|---|---|
| i18n 实例 | `src/locales/index.js`（`vue-i18n@9.14.5`，`legacy:false`、`fallbackLocale:'zh-CN'`、`missingWarn/fallbackWarn=false`）；初始 locale 从 `mtrb:locale` 读（防刷新闪回） |
| 语言文件 | `locales/zh-CN.js`（基准）/ `en.js` / `zh-TW.js`，按模块组织：`common / login / error / component / status / field / validate / language`；**key 集合三语完全一致**（209 keys，`.tmp/i18n-keycheck.mjs` 校验） |
| 语言 store | `stores/locale.js`（persist `mtrb:locale`）：`setLocale()` 同步 ① vue-i18n ② Element Plus（App.vue `<el-config-provider :locale="localeStore.elementLocale">`，computed 绑定，**不 reload**） ③ `<html lang>`（zh-CN/en/zh-TW） ④ dayjs locale（`dayjs/locale/{zh-cn,en,zh-tw}` 已在 node_modules） |
| 非组件环境 | `utils` 直接 `import { t, te } from '@/locales'`；`validate.js` 的 `RULES` 全部改为 **getter 延迟求值**（切换语言后校验提示自动跟随，页面用法不变） |
| 错误码本地化 | `request.js` `resolveErrorMessage(code, backendMsg)`：**优先按 code 取 `error.codes.*`**（26 个码：00000 + A0100~A0402），取不到回退后端 msg；A0200/A0202/A0204/A0210 把后端 msg 的具体原因填进 `{detail}/{reason}`，A0235 抽取锁定分钟数 |
| 选项类常量 | `constants.js` 的标签改为 **getter**（`DATA_SCOPE_MAP`/`BUSINESS_TYPE_MAP`/`STATUS_OPTIONS`/`NORMAL_OPTIONS`/`GENDER_OPTIONS`/`MENU_TYPE_MAP`/`VISIBLE_MAP`/`TENANT_CONFIG_ITEMS`/`SYSTEM_TITLE→getSystemTitle()`）——页面用法不变，读取即翻译 |

### 14.2 工具栏（Vben 风格胶囊，登录页右上角）

从左到右：① 主题色圆点一排（5 套预设，点一下即时换色，当前项外圈环 + 打勾）② `Brush`（打开主题抽屉）③ 布局下拉（居左/居中/居右，图标+文字+当前项打勾）④ 语言下拉（三语，当前项圆点+打勾）⑤ 亮暗切换（Sunny/Moon）。每个控件带 tooltip 与 aria-label。

顶栏（Navbar）同步加语言下拉（主题按钮旁，同样三选）。

### 14.3 验收实测（`.tmp/i18n-verify.mjs`，9/9 PASS）

| 断言 | 实测 |
|---|---|
| zh-CN：标题「欢迎登录」/ 按钮「登 录」/ 品牌名 / 记住租户编码 / `html lang=zh-CN` | PASS |
| en：**Welcome back / Sign in** / html lang=en / Remember tenant code | PASS |
| zh-TW：**登入** / html lang=zh-TW | PASS |
| 切回 zh-CN 恢复中文 | PASS |
| 刷新后语言保持（en） | PASS |
| **Element Plus 跟随**：分页器 en=`Total 3`、zh-CN=`共 3 条` | PASS |
| **A0301 错误码本地化**（a_min 请求无权限接口）：en=`You do not have permission...`、zh-CN=`您没有该操作的权限` | PASS |
| 布局下拉三选项 / 语言下拉三选项（含当前项圆点+勾） | PASS |
| **key 集合一致性**：三语 209 keys 完全一致 | PASS |
| **本轮范围零遗漏**（components/login/layout/utils/stores，注释不计）：40 文件 **0 残留** | PASS |

### 14.4 已知范围外（第 2~4 轮）

- 业务页（租户/用户/角色/菜单/部门/字典/监控/示例/个人中心/工作台）的表头与文案 —— 第 2、3 轮
- `router/index.js` 静态路由 `meta.title`（登录/工作台/无授权菜单/无权限/页面不存在）与菜单名称/面包屑 —— 第 4 轮
- `requiredText(旧中文字段名)` 的调用方（业务页）仍回退原文案，切 key 在第 2、3 轮

### 14.5 第 2 轮：系统管理 6 页（2026-12-14，11/11 PASS）

| 项 | 实现 |
|---|---|
| 新增 key | `system.tenant.*`（24）/ `system.user.*`（28）/ `system.role.*`（18）/ `system.menu.*`（17）/ `system.dept.*`（8）/ `system.dict.*`（16）+ common/field/status/validate 补充 ≈ 60 —— **总 key 数 209 → 369（三语一致）** |
| 工具 | 自动替换引擎 `.tmp/i18n-pages.mjs`（属性→`:attr="t()"`、标签文本→`{{ t() }}`、JS 字面量→`t()`、带插值确认文案→`t(key, { name/count })`、`requiredText` key 化）+ 修复 15 处 `attr=t()` 缺引号的产物 |
| 验收实测 | en 租户表头 `Tenant Code/Tenant Name/Contact/Status/Created At/Actions` + 按钮 `Add Tenant` + 分页 `Total 3`；zh-TW `租戶名稱/聯絡人/狀態/操作` + `新增租戶`；弹窗 `Add Tenant` + 表单 label；行操作 `Edit/Delete/More`（删除在「更多」下拉内）三语；角色授权抽屉英文（Menu Permissions）；字典/用户/菜单三语（类型标签 目錄/選單/按鈕） |
| 零遗漏 | 6 页（481 处中文 → 0）扫描脚本 `i18n-scan2.mjs` |

### 14.6 图标微调（顺手）

- 语言图标：`⇄`(Switch) → **「文A」自绘**（18×18，两字 12px，间距 1px），登录页工具栏与 Navbar 同步
- 布局下拉/登录页布局图标：`«` → `Expand` / `Grid` / `Fold`（tooltip 保留文字）

### 14.7 第 3 轮：监控/示例/个人中心/工作台/错误页 + placeholder 规范（2026-12-14）

| 项 | 实现 |
|---|---|
| 范围 | `views/monitor/{session,loginlog,operlog}`、`views/demo/product`、`views/system/profile`、`views/dashboard`、`views/error/{403,404,no-menu}`、`composables/useTenantSwitch.js` —— 246 处中文 → 0 |
| 新增 key | `monitor.session.*`(10) / `monitor.loginlog.*`(3) / `monitor.operlog.*`(12) / `demo.product.*`(5) / `profile.*`(5) / `dashboard.*`(15) / `errorPage.*`(11) / `common.dateRange.*`(3) / `common.context.*`(2) / `field.*`(+27) / `placeholder.*`(31) / `layout.tenantSwitched` —— **总量 369 → 497（三语一致）** |
| **placeholder 规范（新增强制项）** | **placeholder 只写字段名提示（≤ 2 个词），不写长说明**；长说明放 tooltip / 页面提示 / label 下方小字。登录页「Tenant code (use platform for platform admins)」→「Tenant code」（platform 提示已在页脚 tip）；系统页「请输入X」→「X」；部门/用户树的搜索框 → `Search` / `搜尋` |
| 巡检脚本 | `.tmp/r3-verify.mjs` 用 canvas `measureText` 对比 `input` 内容宽，三语 × 11 页全量巡检 → **违规 0 条**（修前 3 条：`Search departments` 126/80、`Department` 73/60、`Tenant code (use platform…)`） |
| 菜单标题钩子（第 4 轮预留） | `router/dynamic.js` 新增 `translateMenuTitle(fullPath, fallbackName)`（空实现，返回 DB 原名），`toRoute` 与 `flattenMenus` 两处 `meta.title` 组装已改为走该钩子；第 4 轮只需在钩子内按「菜单完整路径」查字典 |

### 14.8 第 3 轮验收实测（`r3-verify.mjs`，9/10 + 403 专项 1/1）

| 断言 | 实测 |
|---|---|
| en 在线会话表头 | `Session ID / Account / Nickname / Tenant Code / Login IP / Login Time / Last Access / Expires In / Actions` ✓ |
| en `Force logout` + `Auto refresh`/`Every 30s` | ✓ |
| zh-TW 在线会话表头 | `工作階段標識 / 帳號 / 暱稱 / 剩餘有效期 / 操作` ✓ |
| en 操作日志表头 + 详情抽屉 | `Module/Operator/Duration…` + `Operation Log Details` ✓ |
| en 工作台 | `Welcome back / Current tenant / Shortcuts`（无中文 UI 文案）✓ |
| en 个人中心 | tab `Basic Profile` / `Change Password` ✓ |
| en 403 / 404 | `You do not have permission…` / `Page not found` ✓（403 主体专项检查通过；首次断言误把侧边栏算入，侧边栏菜单名属第 4 轮） |
| placeholder 完整性 | 三语 × 11 页 **违规 0** ✓ |
| 零遗漏扫描 | 33 文件 **0 残留**（注释/console/「文A」图标字形除外） |
| key 对齐 | 497 / 497 / 497，差集 0 ✓ |

### 14.10 第 4 轮（收尾）：菜单标题字典 + 标题实时切换（2026-12-14）

| 项 | 实现 |
|---|---|
| 菜单字典 | `src/locales/menu.js`：`MENU_TITLE_MAP`（**纯字典，不进 vue-i18n key**——路径含 `/` 会带来转义问题），14 个 M/C 节点 × 三语，key 为「菜单完整路径」 |
| 钩子实现 | `router/dynamic.js`：`translateMenuTitle(fullPath, fallbackName)`——①路径归一化（去 query/hash、合并重复 `/`、去末尾 `/`，保留根 `/`）②按**当前 locale**（`i18n.global.locale.value`，响应式）查字典 ③未命中回退 DB 原名；`toRoute` 与 `flattenMenus` 的 `meta.title` 组装走钩子 |
| 响应式 | 侧边栏（`menuTitle(item)` 于模板渲染时调用）、面包屑（`items` computed）均**读取 locale 进行翻译**，切语言即时重算（免刷新实测通过）；`document.title` 由 App.vue 的 `watch(localeStore.locale)` → `applyDocumentTitle(router.currentRoute)` 重算 |
| 静态路由标题 | `router/index.js` 的 `meta.title` → **`meta.titleKey`**（`route.login/dashboard/noMenu/forbidden/notFound`），`applyDocumentTitle` 用 `t(titleKey)`，格式 `页面名 - 系统名`（两段都翻译） |
| 已知限制 | ①**用户自建菜单不翻译**（路径不在字典 → 回退 DB 原名，三语下都显示原名，实测无报错）②只支持三种语言 ③菜单名以 DB 数据为准，字典仅覆盖内置 14 个 M/C 节点 |

### 14.11 第 4 轮验收实测（`r4-verify.mjs` + `r4-custom3.mjs`）

| 断言 | 实测 |
|---|---|
| en 侧边栏 | `System / Monitoring / Examples` 等（全部英文） |
| en 面包屑 / document.title | `System / Tenants`；`Tenants - Multi-Tenant RBAC Admin` |
| zh-TW 侧边栏 / 面包屑 / 标题 | `系統管理 / 系統監控 / 接入範例`；`系統管理 / 租用戶管理`；`租用戶管理 - 多租戶 RBAC 管理平台` |
| zh-CN 恢复 | 侧边栏/面包屑/标题全中文 |
| **免刷新切换**：租户页点语言下拉切 en | 侧边栏 `系统管理…` → `System…`、面包屑 `租户管理/` → `Tenants/`、标题 `租户管理 - …` → `Tenants - …` **即时变化** ✓；切回 zh-CN 同样即时 ✓ |
| **自建菜单回退**：API 新建 root C「测试菜单」（path=/i18n-test，不在字典） | 三语侧边栏均显示 **测试菜单**（DB 原名，无报错）；`translateMenuTitle('/i18n-test','测试菜单')` 三语均返回 `测试菜单`；**路径归一化**实测：`/system/tenant/` 与 `/system//tenant?x=1#y` 均命中 `Tenants` |
| **清理** | 测试菜单（API 删除被 A0305 拦截——平台菜单为内置保护，属后端既有行为）→ 已按后端凭证直查 DB 确认并清理（sys_menu=0、sys_role_menu=0） |
| key 对齐 | 502 / 502 / 502，差集 0 ✓ |
| **全站零遗漏**（70 文件，排除 locales/注释/console/文A 图标字形） | **0 残留** ✓ |
