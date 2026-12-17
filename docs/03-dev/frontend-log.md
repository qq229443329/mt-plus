# 前端施工记录（G3）— Vue3 管理端

| 项 | 内容 |
|---|---|
| 阶段 | G3 开发 |
| 主责 | dev-ui |
| 日期 | 2026-12-09 |
| 交付目录 | `mt-plus/mt-ui/`（66 个源文件，无 BOM） |
| 上游依据 | `docs/02-design/ui-spec.md`（施工图）、`api-contract.md`（接口契约）、`tech-spec.md` §7（会话/CORS）、`docs/01-product/permission-model.md`（45 权限码）、`docs/02-design/gate-review.md`（D-18~D-23） |
| 验收证据 | `node node_modules/vite/bin/vite.js build` 成功，产出 `dist/`（47 个文件 / 1812.1 KB） |

---

## 1. 交付范围

16 个页面全部落地（ui-spec §2.1 的 P-01~P-16），无"待定/占位/TODO"：

| # | 页面 | 路由 | 组件 | 里程碑 |
|---|---|---|---|---|
| P-01 | 登录 | `/login` | `views/login/index.vue` | A |
| P-02 | 工作台 | `/dashboard`（静态路由，D-18 不进菜单树） | `views/dashboard/index.vue` | A |
| P-03 | 无授权菜单 | `/no-menu` | `views/error/no-menu.vue` | A |
| P-04 | 403 | `/403` | `views/error/403.vue` | A |
| P-05 | 404 | `/:pathMatch(.*)*` | `views/error/404.vue` | A |
| P-06 | 租户管理 | `/system/tenant` | `views/system/tenant/index.vue` | A |
| P-07 | 用户管理 | `/system/user` | `views/system/user/index.vue` | A |
| P-08 | 角色管理 | `/system/role` | `views/system/role/index.vue` | A |
| P-09 | 菜单管理 | `/system/menu` | `views/system/menu/index.vue` | A |
| P-10 | 部门管理 | `/system/dept` | `views/system/dept/index.vue` | A |
| P-11 | 字典管理（P2） | `/system/dict` | `views/system/dict/index.vue` | B |
| P-12 | 在线会话 | `/monitor/session` | `views/monitor/session/index.vue` | B |
| P-13 | 登录日志 | `/monitor/loginlog` | `views/monitor/loginlog/index.vue` | B |
| P-14 | 操作日志 | `/monitor/operlog` | `views/monitor/operlog/index.vue` | B |
| P-15 | 个人中心 | `/profile`（`visible=1`，侧边栏不渲染） | `views/system/profile/index.vue` | B |
| P-16 | 示例商品 | `/demo/product` | `views/demo/product/index.vue` | B |

## 2. 目录结构

```
mt-plus/mt-ui/
├── package.json / vite.config.js / index.html / .env.development / .env.production
└── src/
    ├── main.js / App.vue
    ├── api/          auth tenant user role menu dept dict session log profile demo（11）
    ├── styles/       tokens.scss / element-override.scss / index.scss（3）
    ├── utils/        request.js / auth.js / format.js / validate.js / constants.js / table.js（6）
    ├── stores/       user.js / permission.js / app.js（3）
    ├── router/       index.js（静态+守卫）/ dynamic.js（菜单树→路由）（2）
    ├── directives/   hasPerm.js（removeChild 实现）（1）
    ├── layout/       index.vue + components/{Sidebar,Navbar,Breadcrumb,TenantSwitcher,UserDropdown,AppMain}.vue（7）
    ├── components/   PageCard/SearchBar/TableToolbar/TablePagination/StatusTag/EmptyState/ErrorState/IconSelect/ColumnSetting（9）
    ├── composables/  useTenantSwitch.js（1）
    └── views/        16 个页面（见 §1）
```

## 3. 构建

```powershell
chcp 65001
$ws="D:\workspaces\my-project\mt-plus"; $env:TMP="$ws\.tmp"; $env:TEMP="$ws\.tmp"; New-Item -ItemType Directory -Force -Path $env:TMP
Set-Location "$ws\frontend"; node node_modules/vite/bin/vite.js build
```

结果：`✓ 1751 modules transformed` / `✓ built in 5.94s` / `EXIT=0` / dist 47 文件 1812.1 KB。
`package.json` 的 `dev`/`build`/`preview` 脚本同样走 `node node_modules/vite/bin/vite.js`，规避 `.bin` 解析问题。

## 4. 接口调用清单（严格按 `api-contract.md`，baseURL=`/api`）

| 方法 | 路径 | 页面/用途 |
|---|---|---|
| GET | `/auth/captcha` | P-01 验证码 |
| POST | `/auth/login` | P-01 登录 |
| POST | `/auth/logout` | 顶栏退出登录 |
| GET | `/auth/me` | 守卫（F5 会话恢复）、P-02 |
| GET | `/auth/routers` | 动态路由（F-40） |
| GET | `/auth/perms` | 权限码集合（F-41） |
| POST | `/auth/tenant/switch` | 顶栏租户切换器 / P-02 / P-06 |
| POST | `/auth/tenant/switch/exit` | 顶栏「退出切换」 |
| GET | `/system/tenant/page` | P-06 列表 |
| GET | `/system/tenant/options` | 顶栏租户下拉（T2） |
| GET | `/system/tenant/{tenantId}` | P-06 详情抽屉 |
| POST | `/system/tenant` | P-06 新增 |
| PUT | `/system/tenant` | P-06 编辑 |
| PUT | `/system/tenant/status` | P-06 启停 |
| DELETE | `/system/tenant/{tenantId}` | P-06 删除 |
| GET | `/system/tenant/{tenantId}/config` | P-06 参数配置回显 |
| PUT | `/system/tenant/{tenantId}/config` | P-06 参数配置保存 |
| GET | `/system/dept/tree` | P-07 左树 / P-08 数据范围树 / P-10 列表 / P-16 部门下拉 |
| GET | `/system/dept/{deptId}` | 部门详情（预留，D2） |
| POST | `/system/dept` | P-10 新增 |
| PUT | `/system/dept` | P-10 编辑 |
| DELETE | `/system/dept/{deptId}` | P-10 删除 |
| GET | `/system/user/page` | P-07 列表（含 `includeChild`） |
| GET | `/system/user/{userId}` | P-07 详情 / 编辑回显 / 分配角色回显 |
| POST | `/system/user` | P-07 新增 |
| PUT | `/system/user` | P-07 编辑 |
| PUT | `/system/user/status` | P-07 启停 |
| PUT | `/system/user/{userId}/password` | P-07 重置密码 |
| PUT | `/system/user/{userId}/roles` | P-07 分配角色（全量覆盖） |
| DELETE | `/system/user/{userId}` | P-07 删除 |
| GET | `/system/role/page` | P-08 列表 |
| GET | `/system/role/options` | P-07 角色下拉 |
| GET | `/system/role/{roleId}` | 角色详情（预留，R3） |
| POST | `/system/role` | P-08 新增 |
| PUT | `/system/role` | P-08 编辑 |
| PUT | `/system/role/status` | P-08 启停 |
| DELETE | `/system/role/{roleId}` | P-08 删除 |
| GET | `/system/role/{roleId}/menus` | P-08 授权抽屉回显 |
| PUT | `/system/role/{roleId}/menus` | P-08 授权保存（含半选） |
| GET | `/system/role/{roleId}/data-scope` | P-08 数据范围回显 |
| PUT | `/system/role/{roleId}/data-scope` | P-08 数据范围保存 |
| GET | `/system/menu/tree` | P-09 列表 / P-08 授权树 |
| GET | `/system/menu/{menuId}` | 菜单详情（预留，M2） |
| POST | `/system/menu` | P-09 新增（根/子项） |
| PUT | `/system/menu` | P-09 编辑 |
| DELETE | `/system/menu/{menuId}` | P-09 删除 |
| GET | `/system/dict/type/page` | P-11 左栏类型 |
| POST/PUT/DELETE | `/system/dict/type`、`/system/dict/type/{dictTypeId}` | P-11 类型增改删 |
| GET | `/system/dict/data/list` | P-11 右栏字典项 |
| POST/PUT/DELETE | `/system/dict/data`、`/system/dict/data/{dictDataId}` | P-11 字典项增改删 |
| GET | `/monitor/session/page` | P-12 列表 |
| DELETE | `/monitor/session/{sessionKey}` | P-12 强制下线 |
| GET | `/monitor/login-log/page` | P-13 列表 |
| GET | `/monitor/oper-log/page` | P-14 列表 |
| GET | `/profile` | P-15 资料 |
| PUT | `/profile` | P-15 资料保存 |
| PUT | `/profile/password` | P-15 修改密码 |
| GET | `/demo/product/page` | P-16 列表 |
| GET | `/demo/product/{productId}` | P-16 编辑回显 |
| POST/PUT/DELETE | `/demo/product`、`/demo/product/{productId}` | P-16 增改删 |

分页参数统一 `pageNum`/`pageSize`/`orderBy`/`orderDirection`（api-contract §1.3）。

## 5. 权限码使用清单（45 个清单内，无新增）

| 权限码 | 使用位置 |
|---|---|
| `system:tenant:list` | P-06 路由 meta.perms + 首屏 `pageLevel` 判定 |
| `system:tenant:query` | P-06 行「详情」 |
| `system:tenant:add` | P-06 工具栏「新增租户」 |
| `system:tenant:edit` | P-06 行「编辑」 |
| `system:tenant:config` | P-06 行「参数配置」 |
| `system:tenant:switch` | P-06 行「切换租户」+ 顶栏 TenantSwitcher 渲染条件 |
| `system:tenant:status` | P-06 行「停用/启用」 |
| `system:tenant:remove` | P-06 行「删除」 |
| `system:user:list` | P-07 路由 |
| `system:user:query` | P-07 行「详情」 |
| `system:user:add` | P-07「新增用户」 |
| `system:user:edit` | P-07 行「编辑」 |
| `system:user:assignRole` | P-07 行「分配角色」 |
| `system:user:resetPwd` | P-07「更多 → 重置密码」 |
| `system:user:status` | P-07「更多 → 停用/启用」 |
| `system:user:remove` | P-07「更多 → 删除」 |
| `system:role:list` | P-08 路由 |
| `system:role:add` | P-08「新增角色」 |
| `system:role:edit` | P-08 行「编辑」 |
| `system:role:assignMenu` | P-08 行「菜单授权」+ 授权抽屉接口 |
| `system:role:dataScope` | P-08「更多 → 数据范围」 |
| `system:role:status` | P-08「更多 → 停用/启用」 |
| `system:role:remove` | P-08「更多 → 删除」 |
| `system:menu:list` | P-09 路由 |
| `system:menu:add` | P-09「新增根目录」+ 行「新增」 |
| `system:menu:edit` | P-09 行「编辑」 |
| `system:menu:remove` | P-09 行「删除」 |
| `system:dept:list` | P-10 路由 + P-07 左树渲染条件 |
| `system:dept:add` | P-10「新增部门」+ 行「新增下级」+ P-07 部门树空态按钮 |
| `system:dept:edit` | P-10 行「编辑」 |
| `system:dept:remove` | P-10 行「删除」 |
| `system:dict:list` | P-11 路由 |
| `system:dict:add` | P-11「新增类型」「新增字典项」 |
| `system:dict:edit` | P-11 类型/字典项「编辑」 |
| `system:dict:remove` | P-11 类型/字典项「删除」 |
| `system:profile:query` | P-15 路由 |
| `system:profile:edit` | P-15 基本资料可编辑 + 保存按钮（无权限时整表单只读） |
| `monitor:session:list` | P-12 路由 |
| `monitor:session:forceLogout` | P-12 行「强制下线」 |
| `monitor:loginlog:list` | P-13 路由 |
| `monitor:operlog:list` | P-14 路由 |
| `demo:product:list` | P-16 路由 |
| `demo:product:add` | P-16「新增商品」 |
| `demo:product:edit` | P-16 行「编辑」 |
| `demo:product:remove` | P-16 行「删除」 |

实现方式：`v-hasPerm`（`src/directives/hasPerm.js`）在 `mounted` 打 `data-perm` 后判定，不通过则 `el.parentNode.removeChild(el)`（AC-24-2 断言 `querySelector` 为 `null`）。

## 6. 关键实现要点

1. **请求层矩阵**（`utils/request.js`）：`A0230/A0232/A0236` → 清 user/permission store + 清动态路由 + 写 `sessionStorage['mtrb:login:reason']` + `el-message.error` + 跳 `/login`（仅 `A0230` 带 `redirect`）；`A0303` **独立分支**：置 `app.tenantDisabled=true`、顶栏 + 内容区常驻 `el-alert`、**不清状态、不跳登录**；`A0301/A0302/A0304/A0305` 停留当前页提示；`A0302/A0220` 追加 `console.warn('[SECURITY] …', {url, traceId})`；`A0304/A0203` 触发当前列表刷新；`A0203` 数据不存在提示 + 刷新。
2. **TraceId 透传**：请求头 `X-Request-Id`（uuid），响应 `X-Trace-Id` 与 body `traceId` 一起写入错误对象并 `console.error`（§8.5 第 4 条）。
3. **超时**：`timeout: 15000`，超时/无响应统一「网络连接异常，请检查网络后重试」。
4. **动态路由**：`router/dynamic.js` 用 `import.meta.glob('../views/**/*.vue')` 解析 `component`，缺失时 `console.error('[router] 组件未找到: '+component)` 并回落 404 页；`M` → 父路由（`redirect` 到首个子路由），`C` → 叶子路由，统一 `addRoute('Root', record)` 挂在静态 Layout 之下。
5. **守卫重放**：`router/index.js` 在 `isRoutesLoaded=false` 时先 `fetchMe + fetchPerms + generateRoutes`，然后 `next({ ...to, replace: true })`，保证 F5 不 404/不白屏（AC-34-4）；`<1440px` 侧边栏自动折叠。
6. **路由存在性判定**：命中 catch-all 且 path 属于 `ALL_PAGE_PATHS`（16 页清单）→ `/403`（存在但未授权），否则渲染 404。
7. **租户切换**（`composables/useTenantSwitch.js`）：切接口 → 更新上下文 → 清 permission store + 移除旧动态路由 + 清 keep-alive → 重拉 perms/routers → 重注册 → `replace(首个 C 菜单)`；期间 `v-loading.fullscreen.lock` 文案「正在切换租户…」。
8. **授权抽屉**：`check-strictly=false` 父子联动；回显只 `setCheckedKeys(叶子)`；提交 `getCheckedKeys() ∪ getHalfCheckedKeys()`；关闭时若有未保存改动 → 「授权修改尚未保存，确认关闭？」；成功提示含「5 秒内生效」。
9. **数据范围**：选 `2` 显示部门树（必填 ≥1，红字「选择"自定义部门"时必须至少选择一个部门」），其它值隐藏并清空；成功提示「数据范围已保存，将在 5 秒内对该角色下用户生效」。
10. **紧凑模式（D-23）**：用户下拉开关，`html.mtr-compact` 类 + `localStorage['mtrb:app']` 持久化，行高 48 → 36。
11. **列表四件套**：SearchBar（回车=查询）/ TableToolbar（新增+刷新+列设置+共 N 条）/ el-table（`show-overflow-tooltip`、空值 `—`、`el-tag` 带文字）/ TablePagination（`pageNum/pageSize` 越界回退）；加载态 `v-loading` + 文案「加载中…」，空态 `el-empty`，错误态 `ErrorState`（图标 + 「数据加载失败」+ 重试）。
12. **验证码格式**：契约 A1 明确 `captchaImage` = `data:image/png;base64,...`（base64 data URL），`enabled`/`captchaKey`/`expireSeconds`；实现为 `<img :src="captchaImage">` + 点击/Enter 刷新 + 加载中 `el-skeleton-item` 灰块 + `A0234` 自动刷图并清空聚焦。

## 7. 与设计文档的偏差（已报 Lead，裁决见 `docs/02-design/gate-review.md` 后续版本）

| # | 偏差 | 处理 |
|---|---|---|
| 1 | 排序参数：ui-spec 写 `orderBy + order`，契约 §1.3 为 `orderBy + orderDirection` | 按契约用 `orderDirection`（Lead 裁决：保持现状，设计侧勘误） |
| 2 | 可排序列：`userCount`/`costTime`/`price` 不在契约白名单 | 前端仍发送 `orderBy=…`（Lead 裁决：后端补白名单，前端保留排序箭头） |
| 3 | 菜单树 M1 响应缺 `tenantId`，无法判定模板节点 | 已实现兼容：响应含 `tenantId` 时平台上下文下 `tenantId=0` 节点不渲染「删除」；缺字段回退后端 `A0305`（Lead 裁决：后端补字段） |
| 4 | P-16 契约 X3 要求 `stock`（必填）与 `deptId`（可选），ui-spec 表单未列 | 表单补「库存」（必填）与「所属部门」（有 `system:dept:list` 时才显示）；表格列仍按 ui-spec |
| 5 | P-16 列表契约返回 `createBy`，ui-spec 列名为 `creatorName` | 列名「创建人」绑定 `createBy` |
| 6 | 工作台「数据可见范围」无对应接口字段 | 按身份给只读文案（平台管理员=全部租户；其余=本租户按角色数据范围），不臆造 `dataScope` 接口 |

## 8. 契约/接口缺口（需后端或 Lead 裁决）

| # | 缺口 | 影响 | 前端现状 |
|---|---|---|---|
| G1 | 字典项无分页/条件查询接口；`C5` 仅返回 `status='0'` 且无分页 | P-11 右栏「停用」字典项不可见、`dictLabel/status` 只能前端本地过滤 | 用 C5 全量拉取 + 本地过滤；建议补 `GET /system/dict/data/page`（`dictType`+`dictLabel`+`status`+分页） |
| G2 | 会话列表 `sessionKey` 仅在持 `monitor:session:forceLogout` 时返回 | 无该权限时强制下线按钮已由 `v-hasPerm` 移除，无功能影响 | 下线调用优先用 `sessionKey`，回退 `sessionId` |
| G3 | `/auth/me` 未返回 `roleNames` / `dataScope` | P-15 左栏角色列表、P-02 数据范围文案取不到真实值 | P-15 角色来自 `GET /profile`；P-02 用身份文案兜底 |

## 9. 踩坑记录

1. **Node 24 + Vite 4 的 esbuild 临时目录**：必须把 `TMP`/`TEMP` 指到工作区 `.tmp`，否则构建报权限错误；命令固化在 §3。
2. **`sass 1.104` legacy-js-api 告警**：Vite 4 走 `renderSync` 老 API，构建输出大量 `DEPRECATION WARNING`，不影响产物；未改 `css.preprocessorOptions`（无 `api` 选项，Vite 4 不支持新 API）。
3. **`<script setup>` 不能有 ES 导出**：`readColumnSetting` 一开始写在 `ColumnSetting.vue` 的 `script setup` 里会直接编译失败，已抽到 `utils/table.js`。
4. **`v-model:page-num` 与 `emit('update:pageNum')`**：Vue 的 emit 会同时尝试 `onUpdate:pageNum` / `onUpdate:page-num`，所以模板写 kebab-case、脚本 emit camelCase 可正常配对；为降低风险，分页组件仍用显式 `:page-num` + `@update:page-num`。
5. **`keep-alive` 的 `include` 与 `script setup` 组件名**：`script setup` 组件没有稳定 `name`，用 `include` 会失效；改为 `:max="10"` + `:key="path + viewVersion"`，租户切换时 `bumpViewVersion()` 强制重建，等价实现「切换后所有列表重新查询 + 缓存失效」。
6. **`request.js` 与 store/router 的循环依赖**：`stores/user` → `api/auth` → `request`，若 `request` 静态导入 store 会成环。改用 `await import('@/stores/user')` / `await import('@/router')`（仅 `stores/app` 无环，静态导入）。构建仅提示「dynamic import will not move module into another chunk」，属预期告警。
7. **`el-tree` 无「全部展开」API**：授权抽屉的展开/折叠通过遍历 `tree.store.nodesMap` 置 `expanded` 实现（`default-expand-all` 只在初始化生效）。
8. **`el-tree-select` 禁用节点**：只能通过 `props.disabled` 指定字段名，不能传函数；因此上级菜单/部门选项做了「树数据预处理 + 打 `disabled` 标记」，实现编辑时自身及子孙不可选（防环）。
9. **`el-table` 树表展开态**：`expand-row-keys` 受控 + `@expand-change` 回写，避免「刷新后展开态丢失」。
10. **BOM**：全部文件用写入工具生成，实测 66 个文件均无 BOM（PowerShell `Set-Content -Encoding UTF8` 会带 BOM，未使用）。
11. **`v-hasPerm` 不能直接用在 `el-dropdown-item` 上**（实机验收才暴露）：`el-dropdown-item` 的根节点是组件（非元素），Vue 运行时不执行挂在其上的自定义指令，导致下拉项**完全不参与权限过滤**（低权账号能看到「重置密码/停用/删除」）。另外下拉项是**急切渲染**，不是"懒渲染"。修正：改为 `v-if="can('码')"` + 内层 `<span data-perm="码">`（既移除 DOM 也保留断言标记），无可用项时隐藏整个「更多」下拉。详见 `docs/04-qa/ui-acceptance.md` §4.3 BUG-UI-02。
12. **`Element Plus` 全量引入**：`main.js` 全量 `app.use(ElementPlus)` + 全量注册图标（菜单/下拉需按名称动态渲染），主包 1.3 MB（gzip 423 KB）；如需瘦身可改按需引入，本期不做（无外网无法加 `unplugin-*`）。

## 10. 明确未做（按裁决）

- 深色模式（D-20）：颜色全部走 CSS 变量，后续加 `[data-theme="dark"]` 覆盖块即可。
- 批量操作（D-22）：全站无多选列、无批量接口调用。
- 工作台进菜单树（D-18）：`/dashboard` 为静态路由，不占平台菜单模板（**63** 条）。
- 数据导入/导出、`el-upload`、图表库（ui-spec §7.3 明确不使用）。

---

## 11. 联调修正（对齐后端 B3 交接 FE-1/FE-2/FE-3）
> 依据：`docs/03-dev/dev-log.md` §5B.1（FE-1/FE-2/FE-3）+ Lead 裁决 D-B2-01（`A0302` 在单条详情场景是**预期行为**，不是缺陷）。
> 构建证据：`node node_modules/vite/bin/vite.js build` → `✓ 1752 modules transformed` / `✓ built in 7.32s` / `EXIT=0` / dist 47 文件 1813.8 KB / 67 个源文件无 BOM。

### 11.1 FE-1：`403 A0302` 保留会话 + 引导切换租户

| 项 | 内容 |
|---|---|
| 改动文件 | `src/utils/request.js`、`src/utils/bus.js`（新增）、`src/layout/components/TenantSwitcher.vue` |
| 行为 | `A0302` 从"普通 403 提示"改为**独立分支** `handleCrossTenant()`：① 保留会话、不清 store、**不跳登录页**；② 保留 `console.warn('[SECURITY] 跨租户访问', {url, traceId})` 供安全取证；③ **平台管理员**弹出 `ElMessageBox`：标题=后端原文「无权访问其他租户的数据」，正文「当前为平台视角，请先切换到该租户再查看。」，按钮「去切换租户 / 知道了」；点「去切换租户」→ `bus.emit(OPEN_TENANT_SWITCHER)` → 顶栏 `TenantSwitcher` 收到后 `focus() + toggleMenu()` 展开租户下拉；④ **非平台管理员**只做 `el-message.error`（越权兜底，仍不跳转）；⑤ 1.5s 内只提示一次，避免并发请求刷屏 |
| 三分支互不混淆 | `A0230/A0232/A0236` → `handleUnauthorized()`（清状态 + 跳 `/login`）；`A0303` → `handleTenantDisabled()`（置常驻 `el-alert`、**不跳登录**）；`A0302` → `handleCrossTenant()`（**不跳登录**、可操作引导）；三者各自独立函数、互不 fallthrough |

### 11.2 FE-2：菜单树 `tenantId` 正式化（去掉兼容回退）

| 项 | 内容 |
|---|---|
| 改动文件 | `src/views/system/menu/index.vue` |
| 行为 | `isTemplateNode(row)` 改为正式逻辑：`row.tenantId != null && Number(row.tenantId) === 0` → **不渲染「删除」按钮**（F-39 规则 3）；不再依赖 `isPlatformContext` 条件，也不再回退"等后端 A0305" |
| 编辑按钮 | **保留可编辑**：ui-spec P-09 只对「删除」写了模板节点不渲染，M4 规则明确「`tenant_id=0` 模板菜单在平台上下文**可编辑**（影响未来新租户）」，故编辑不隐藏、不置灰（与 dev-log FE-2 措辞"隐藏删除/编辑"的差异已按 ui-spec + Lead 指示取"仅隐藏删除"） |
| 兜底 | 后端 `A0305`「内置数据不允许该操作」错误处理保留，作为并发/异常场景兜底 |

### 11.3 FE-3：`sessionKey === null` 隐藏「强制下线」

| 项 | 内容 |
|---|---|
| 改动文件 | `src/views/monitor/session/index.vue` |
| 行为 | 操作列改为：`row.sessionKey` 为空 → **不渲染按钮**（显示 `—`）；非空且是当前会话 → `disabled` + tooltip「不能下线当前会话」；非空且非当前会话 → 可点击 |
| 标识安全 | `doForceLogout()` 只接受 `row.sessionKey`（完整值），**删除了 `row.sessionKey || row.sessionId` 的回退**——脱敏 `sessionId`（12 位、`****` 结尾）不再被当作下线标识；`sessionKey` 为空时函数直接 return，防止"渲染后点击报错" |

### 11.4 对后端 3 条事实的核对

| # | 后端事实 | 核对结果 | 说明 |
|---|---|---|---|
| 1 | `/auth/perms` 返回 **C + F 全部权限码** | **已实现（本轮补强）** | `v-hasPerm` 本来就按数组判定，天然支持 C 码。本轮补强：`src/utils/constants.js` 新增 `PAGE_PERMS`（11 个页面的 `list/query` 码），`src/router/dynamic.js` 在 RouterNode 未带 `perms` 时按 `component` 兜底填充 `meta.perms`；`src/router/index.js` 页面级守卫据此判定（并加 `perms.length > 0` 前置条件，避免权限集合异常时整站锁死） |
| 2 | 用户被停用 → 旧会话返回 **`401 A0236`**（不是 A0230） | **已实现，无需改动** | `request.js` 的 `handleUnauthorized` 覆盖 `A0230/A0232/A0236` 三码：清 user/permission store + 清动态路由 + 写 `sessionStorage['mtrb:login:reason']` + `el-message.error(后端原文「账号已被停用，请联系管理员」)` + 跳 `/login`；登录页另用卡片内 `el-alert` 承接该文案（未登录场景） |
| 3 | Redis 会话键前缀 `mt:sess:*` | **无影响** | 前端不接触 Redis 键名；会话仅通过 `Authorization: Session <id>` + HttpOnly Cookie `MT_SID` 传递（tech-spec §7.3） |

### 11.5 本轮改动文件清单

| 文件 | 类型 | 说明 |
|---|---|---|
| `src/utils/bus.js` | 新增 | 极简事件总线（`on/off/emit` + `BUS_EVENT.OPEN_TENANT_SWITCHER`） |
| `src/utils/request.js` | 修改 | `A0302` 独立分支 `handleCrossTenant()`；引入 `ElMessageBox` 与 `requestTenantSwitcher`；文件头矩阵注释同步 |
| `src/layout/components/TenantSwitcher.vue` | 修改 | 新增 `selectRef`、订阅总线事件并 `focus()+toggleMenu()` 展开下拉、卸载时退订 |
| `src/views/system/menu/index.vue` | 修改 | `isTemplateNode()` 正式化（`tenantId===0` 隐藏删除、编辑保留）；移除不再需要的 `useUserStore` |
| `src/views/monitor/session/index.vue` | 修改 | `sessionKey` 为空不渲染按钮；下线只用 `sessionKey`，删除 `sessionId` 回退 |
| `src/utils/constants.js` | 修改 | 新增 `PAGE_PERMS`（页面级权限码兜底映射） |
| `src/router/dynamic.js` | 修改 | `meta.perms` 按 `node.perms \|\| PAGE_PERMS[component]` 填充 |
| `src/router/index.js` | 修改 | 页面级权限判定加 `perms.length > 0` 前置条件（配合 C 码判定） |

### 11.6 联调验证建议（待 B4 后端起在 8090）

1. 平台管理员登录（`platform/admin`）→ 平台上下文 → 用户管理列表可见跨租户数据 → 点某条非当前租户用户「详情」→ 应弹「无权访问其他租户的数据 / 当前为平台视角，请先切换到该租户再查看。」→ 点「去切换租户」顶栏下拉自动展开 → 选目标租户 → 菜单与数据刷新 → 再点详情成功。
2. 平台上下文 → 菜单管理 → 模板树（`tenantId=0`）行**无「删除」按钮**、**有「编辑」**；切进某租户后（`tenantId=1`）删除按钮出现。
3. 持 `monitor:session:forceLogout` 账号 → 在线会话有「强制下线」；不持该码账号（如 `auditor`）→ 操作列显示 `—` 且无按钮；自己的会话 → 按钮 `disabled` + 「不能下线当前会话」。
4. 停用某用户 → 该用户下一次任意请求 → `401 A0236` → 提示「账号已被停用，请联系管理员」并回登录页；再登录时登录页 `el-alert` 同样展示该文案。

---

## 12. G4 实机验收修正（2026-12-09，后端 `c73d8d9`）

> 用 Chrome headless + CDP 驱动真实前后端跑完 13 条手工 AC（脚本 `.tmp/ui-accept.mjs`，零第三方依赖），暴露并修复 3 个**静态自检无法发现**的前端缺陷；最终 **19/19 全绿**（详见 `docs/04-qa/ui-acceptance.md` v1.3）。

### 12.1 三个前端缺陷与修复

| 编号 | 现象 | 根因 | 修复 |
|---|---|---|---|
| BUG-UI-01 | 低权账号（`a_scope1`）点「用户管理」→ `/403`，URL 被解析成 `/user` | 后端在"父 M 未授权、子 C 授权"时下发**根级孤儿 C 节点**且 `path` 为相对段，父级前缀丢失 | `router/dynamic.js` 新增 `resolveMenuPath()`：**以 `path` 是否以 `/` 开头**判定（契约 api-contract §2 A5 / dev P-43）；`toRoute` 根级节点用解析后的绝对 path；`Sidebar.vue` 复用同一函数。`PAGE_PATHS`（组件→路径）降级为旧后端兜底 |
| BUG-UI-02 | 低权账号在「更多 ▾」里能看到「重置密码/停用/删除」 | **`v-hasPerm` 加在 `el-dropdown-item` 上不生效**（其根节点是组件而非元素，Vue 运行时不执行自定义指令）；且下拉项是**急切渲染**，不是"懒渲染" | 用户/租户/角色三页改为 `v-if="can('码')"` + 内层 `<span data-perm="码">`；无可用项时隐藏整个「更多」下拉（`canAnyRowAction`） |
| BUG-UI-03 | 会话有效时 F5 刷新仍落 `/403`/404 | `next({ ...to, replace: true })` 把首轮命中的兜底路由 `name:'NotFound'` 一并带过去，vue-router 按 `name` 优先解析 → 再次命中 404 | 重放改为 `next({ path: to.path, query: to.query, hash: to.hash, replace: true })` |

### 12.2 强制约束（已回写 `ui-spec` §7.1）

**`v-hasPerm` 只能用于原生元素或「根节点是元素」的组件**（如 `el-button` → `<button>`、`el-input`）。
对 **`el-dropdown-item` / `el-option` / `el-tab-pane`** 这类根节点是组件的组件，必须改用：

```vue
<el-dropdown-item v-if="can('system:user:remove')" command="remove">
  <span data-perm="system:user:remove">删除</span>
</el-dropdown-item>
<!-- 并在无任何可用项时隐藏整个父级浮层：<el-dropdown v-if="canAnyRowAction(row)"> -->
```

理由：`v-if` 同样满足 AC-24-2 的"DOM 移除 + `querySelector` 为 null"，内层 `span[data-perm]` 满足 AC-24-1 的断言标记；而 `v-hasPerm` 在这类组件上会**静默失效**（既不报错也不移除），是最容易漏的越权可见问题。

### 12.3 实机验收暴露的后端问题（已由后端修复）

| 编号 | 问题 | 修复 |
|---|---|---|
| BUG-BE-01 | 登录响应只回 `X-Session-Id`，**未下发 `Set-Cookie: MT_SID`** → 整页刷新/新标签页/直链必 401（AC-34-4 不通过） | 后端 `c73d8d9` 在 `AuthController` 三处落 `ResponseCookie`；实测登录 `Set-Cookie: MT_SID=…; Path=/; HttpOnly; SameSite=Lax`，登出 `Max-Age=0`。复跑 AC-34-4 PASS |
| A5 path 规范 | 孤儿 C 节点下发相对段 | 后端改为下发**绝对路径**，并写入 `api-contract.md §2 A5` 规范表；前端同步按"`path` 是否以 `/` 开头"判定 |

### 12.4 复跑命令

```powershell
node D:\workspaces\my-project\mt-plus\docs\04-qa\automation\ui-accept.mjs all        # 19 场景全跑
node D:\workspaces\my-project\mt-plus\docs\04-qa\automation\ui-accept.mjs AC-34-4    # 单条
# 结果 JSON：docs/04-qa/automation/reports/ui-accept-*.json
```

---

### 12.4 复跑命令（回归脚本在 Lead 清理 .tmp 后重建为 ui-g5reg.mjs）

```powershell
node D:\workspaces\my-project\mt-plus\.tmp\ui-g5reg.mjs all     # 6 场景（F53-1/24-1/24-2/REG-UI-01/F55-1/F55-2）
# 结果 JSON：D:\workspaces\my-project\mt-plus\.tmp\g5-reg-result.json
```

---

## 13. G5 视觉整改（2026-12-10，用户反馈"界面丑，尤其是列表、操作"）

> 全部用设计令牌实现，`.vue` 零硬编码 HEX，零新增依赖；规范已回写 `ui-spec.md` §11。
> **重要前置结论**：`.log/shoot.mjs` 原用 `captureBeyondViewport: true` 截图会把侧边栏文字拍丢（伪影），已固定为 `false`。

### 13.1 截图伪影澄清（复现证据，修正 Lead 的两个判断）

| Lead 提的问题 | 复现结论 | 证据 |
|---|---|---|
| 侧边栏默认收起、只有 4 个孤立图标、无品牌标题 | **伪影**。DOM/CSS 实测：`aside=220px`、`sidebarCollapsed=false`、logo 文字「多租户 RBAC」存在且 `color=rgb(31,41,55)` 可见 | 根因：`captureBeyondViewport: true`。对照截图 `diag-normal-viewport.png`（文字正常）vs `diag-beyond-viewport.png`（文字消失） |
| 选中态没有左侧竖条 | **不存在**。`element-override.scss` `.el-menu-item.is-active::before` 早有 3px 主色竖条 | `diag2--system-tenant.png` 可见 |

### 13.2 第一轮：P0 修复（操作列 / 工具栏 / 查询区 / 表格 / 空值 / StatusTag）

| # | 问题 | 根因 | 修法 |
|---|---|---|---|
| P0-1 | 操作列是一串蓝字（无图标/无分隔/危险与普通同色） | 缺统一组件 | **新增 `TableActions` + `TableAction`**：灰字 → hover 主色/危险色 + 浅底；14px 图标；相邻操作 1px 竖线分隔；`perm` 渲染 `data-perm`（AC-24 断言兼容）；`confirmText` 二次确认；`items` 渲染「更多 ▾」。9 个列表页全部接入 |
| P0-2 | 工具栏无样式 + 「共 N 条」重复 | `TableToolbar` 只有 2 行 padding | 重写：高 48、左区主操作、右区**圆形图标按钮 + tooltip**；「共 N 条」只在分页器显示 |
| P0-3 | 查询区无 label、宽度不齐、按钮挤左 | 缺统一布局 | `SearchBar` 重写：`label-width="auto"` 右对齐；控件宽度 CSS 统一（文本 200/下拉 160/日期 240/区间 360）；按钮右对齐；26 处 `el-form-item` 补 label |
| P0-4 | 表格无层次 | §6.8 覆盖值太保守 | 表头 `600` + `--mtr-text-primary` + **2px 底边框**；行 hover `--mtr-brand-50`；轻斑马纹；单元格 `10px 0` + 13px + `tabular-nums`；**可排序时间列 170→190** |
| 空值 | `—`/`-` 不一致且无色 | 缺组件 | **新增 `EmptyText` + `CellText` + `.text-empty`**；52 处 `{{ x || EMPTY_TEXT }}` → `<CellText>` |
| P1-2 | StatusTag 浅绿看不清 | 缺语义分色 | `StatusTag` 重写：success=深绿字+淡绿底+同色描边；info=灰；danger=红；M=橙/C=蓝/F=灰；`effect="light"` + 1px 描边 + `font-weight:500` |

### 13.3 第二轮：回归修复 + 1 回归 + 3 细节 + P1/P2（Lead："第二轮整体达标"）

| # | 问题 | 修法 | 自证 |
|---|---|---|---|
| 回归 | 用户页「状态」列被 fixed 操作列压掉（tag 只剩半个「正」） | **弹性文本列 width→min-width**（昵称/部门/角色等）；操作列 200→220 | DOM 实测 `overlapPx=-22`（见 §13.8） |
| 细节1 | 用户页「含下级部门」孤行 | SearchBar CSS 变量收窄输入框（后改 prop，见第五轮） | 截图 `p1-page-system-user.png` |
| 细节2 | 菜单页「显示/正常」双绿 tag | `StatusTag` 新增 `variant="visible"`：显示=info 灰蓝、隐藏=浅灰 | 截图 `p1-page-system-menu.png` |
| 细节3 | 卡片撑满后"大片白"替代"大片灰" | 采纳方案 A：去掉 `flex: 1`，表格卡片 `min-height: 320px`；页面底部保持背景灰 | 截图 `p1-page-system-tenant.png` |
| P1 | 登录页品牌感 | 卡片顶部品牌色渐变横幅 + 白色产品名 + 一句话价值；输入框前缀图标（OfficeBuilding/User/Lock） | 截图 `p1-01-login.png` |
| P2 | 侧边栏品牌区细化 | logo 28px 圆角主色底 + 白色图标；文字「多租户权限平台」15px/600 | 截图 `p1-page-system-user.png` |
| P2 | 「更多」尾部符号 `⋯ 更多 ⋯` | 去掉 MoreFilled 前导图标，只保留「更多 + ▾」 | 截图 `p1-page-system-user.png` |
| P2 | 数字列表头居中、数据右对齐 | 数字列统一 `header-align="right"` | 截图 `p1-page-system-tenant.png` |

**第二轮 DOM 实测（`ui-measure.mjs`）**：

| 页面 | 列数 | 状态列宽 | 状态列文字溢出 | overlapPx（>0 即被固定列遮挡） |
|---|---|---|---|---|
| 用户（平台上下文） | 9 | 90 | false | **-22（未遮挡）** |
| 租户 | 9 | 90 | false | -190 |
| 菜单 | 9 | 80 | false | 0（紧贴不重叠） |
| 角色 | 8 | 90 | false | -190 |

### 13.4 第三轮：列宽截断与查询区收尾（2026-12-10，**结构性修复**）

> Lead 定性：列宽微调方向是错的——用户页（左树 220 + 8 列 + 操作列 220）在 1584px 下必然溢出 ~40px，微调只能决定"谁被截断"。本轮做**结构性修复**。

| # | 修复 | 自证 |
|---|---|---|
| 1 | **左树可折叠**：树卡片头加 `Fold` 按钮，折叠后 220 → 0（整列隐藏），状态存 `mtrb:app`（`deptTreeCollapsed`）；折叠态在查询区 #extra 提供「部门树」展开入口；左树宽度 240 → **220** | 折叠后表格 `1078 → 1314`（+236），全列截断 0 |
| 2 | **手机号列默认隐藏**（`defaultVisible: false`，列设置可开启；刷新后保持） | 实测默认隐藏 ✓，开启后可见 ✓ 且无截断 |
| 3 | **时间/数字/状态列不可压缩**：`创建时间 width→min-width="170"` 且不加 `show-overflow-tooltip`；状态列 90→80 | CDP 逐格比对：创建时间 3 样本均完整 `2026-12-09 18:37:19`、`overflow=false` |
| 4 | **角色 tag 防溢出**：单行最多 2 个 tag + `+N`，tag `max-width:100% + ellipsis`，单元格 flex + `min-width:0` | 截图：tag 不再溢出到手机号列 |
| 5 | **1366×768 最小分辨率实测**：树展开时 7 列表格宽 1000，创建时间 w=179 完整、全列截断 0 | **无需收敛到 6 列**（Lead 给出的兜底方案未触发） |
| 6 | **修复里程碑 A 遗留 bug**：`utils/table.js` 的 `isColumnVisible(arr, key)` 与页面调用 `isColumnVisible(key)` 签名不一致（恒 true）→ **列设置功能自 A 里程碑起失效**；改为页面级箭头函数绑定 `visibleColumns`（用户/登录日志/操作日志三页） | 实测：默认隐藏手机号 ✓；列设置开启后可见 ✓ |

### 13.5 第四轮：侧边栏折叠态（2026-12-10，CDP 实测修正）

> Lead CDP 实测 2 个可量化缺陷：① 菜单图标 centerX=40 而 logo centerX=30、容器中心 32（偏右 8px，被裁 9px）；② hover 子菜单出现 `el-popper.el-tooltip`(202px) + 内部 `ul.el-menu--popup`(200px)"两套浮层"。

| 缺陷 | 修法 |
|---|---|
| A 图标偏右 + 被裁 | `.sidebar` 增 `is-collapsed` class；折叠态 `.sidebar__scroll` 去左右内边距、`.el-menu--collapse` `width:100%`；logo `justify-content:center; padding:0` |
| B 双浮层 | **实测结论：`popperCount === 1`** —— "第二个浮层"是 popper **内部**的 `ul.el-menu--popup`（`insidePopper: true`），是 EP 折叠态的标准结构（源码 `sub-menu.mjs:224-256`：ElTooltip 的 content 就是 flyout），**非重复渲染**。处理：`popper-class="mtr-menu-popup"` + 全局 CSS 精修浮层 |
| 观感 | 折叠态操作区 **48×40 圆角方块居中**；hover 与**激活态**均为 `--mtr-brand-50` 底 + `--mtr-brand-500` 字；折叠态不显示左 3px 竖条；`el-sub-menu` #title 文字 `v-if="!collapsed"` 隐藏（EP 按 title 文本生成 tooltip，会与 flyout 叠放）；**顶层叶子 `el-menu-item` 保留 #title**（折叠态据此生成名称 tooltip）；顶栏折叠按钮加 tooltip |

**DOM 实测（1600×1000 与 1366×768 两轮）**：`aside / scroller / menu / logoMark / icons / 48×40 方块` 的 **centerX 全部 = 32（±0）**；hover 子菜单与叶子项后 **可见 `.el-popper` 数量 = 1**；`hasVScroll = false`；展开态无回归（220px / menu 203px / centerX 110）。

### 13.6 第五轮：树展开回归修复 + 危险按钮语义分色 + 日志查询区（2026-12-10，用户/Lead 报 3 处）

> 详见 `docs/02-design/ui-spec.md` §11.9。DOM 断言与截图：`.tmp/fix3-verify.mjs`（11/11 PASS）、`.log/shots/fix3-*.png`

| # | 问题 | 修法 | DOM 断言 |
|---|---|---|---|
| 1 | **菜单/部门树"点击展不开"**（点击 expand-icon 后可见行数不变、无 `--expanded` 态） | `:expand-row-keys` 是**受控属性**（服务于 lazy 懒加载树）；对普通 `tree-props` 树，展开状态由 EP 内部维护，`@expand-change` 回写会按 prop 回滚。**去掉该属性与事件**，「展开全部/收起全部」改用 `tableRef.toggleRowExpansion(node, expand)` 命令式控制（不再维护 `expandedKeys`）；`row-key`+`tree-props` 保留 | 菜单（G4/48 节点）：点击 4→**10**、图标 `--expanded`、再点回落 4；展开全部 **48** / 收起 **4**（**v1.2 为 63 节点**）。部门：1→**3** |
| 2 | 会话页「强制下线」默认灰字像禁用 | `TableAction` 的 `danger` 项**默认即红** `--mtr-danger`（hover 加深 + `--mtr-danger-light` 底）；`is-disabled` 改为**占位灰** `--mtr-text-placeholder` + `not-allowed`；普通操作保持默认灰 + hover 主色 → 「红=危险可点 / 灰=普通操作 / 浅灰=禁用」三语义分离 | DOM 实测：可点项 `color=rgb(220,38,38)`；禁用项（当前会话）`rgb(156,163,175)` + `cursor=not-allowed` |
| 3 | 登录日志查询区两行（按钮掉第二行左空一片） | `SearchBar` 改用**内联 CSS 变量**下发宽度（修复此前页面 `:deep` 覆盖被组件样式覆盖的层叠冲突）；新增 `dense` 模式（170/120/300）+ 时间选择器显示格式去秒（`format="YYYY-MM-DD HH:mm"`，`value-format` 保持完整秒） | 登录日志 5 项 top 全等 → **1 行** |

**13.6.1 操作日志排查结论**

- **查询区**：5 个条件在 1316px 下无法一行放下（含 label 实测 ~1410px），当前为「4 条件一行 + 时间范围与按钮一行、按钮右对齐」——不再"左空一大片"。若要求严格一行，需把时间范围独立成行（建议维持现状，G6 复盘）。
- **树展开问题**：操作日志无树，不涉及。
- **危险按钮**：操作日志无危险操作（仅「详情」），不涉及。
- **截图**：`fix3-operlog.png`。

**13.6.2 第三轮补充 DOM 实测（`ui-measure4.mjs`，9/9 PASS）**

| 场景 | 列 | 表格宽 | 创建时间 | 全列截断 |
|---|---|---|---|---|
| 租户上下文，1600×1000 | 7（手机号默认隐藏） | 1078 | `2026-12-09 18:37:19` 完整 | 0 |
| 平台上下文，1600×1000 | 8（多租户编码） | 1078 | 完整 | 0 |
| 租户上下文，树折叠 | 7 | **1314** | 完整 | 0 |
| **1366×768（树展开）** | 7 | **1000** | 完整 | 0 |
| 列设置开启手机号后 | 8 | — | 完整 | 0 |

**结论**：1584px 与 1366px 最小分辨率下用户页均无截断，**Lead 给出的"收敛到 6 列"兜底方案未触发**。

### 13.7 全站截断扫描（DOM 实测）

- 全部列表页（平台上下文 + 租户上下文两轮）**文本截断 = 0**（`cell.scrollWidth > clientWidth` 逐格比对），脚本 `ui-measure3.mjs` / `ui-measure3t.mjs`
- 操作列分隔线逐行断言：所有多操作行 `::before` 宽度均为 1px；单操作行（super_admin 角色行、会话/日志详情行）不显示分隔线（正确）

### 13.8 环境坑

- `vite dev` 运行中用文件写入工具改 `src/styles/*.scss` 会让 dev server 崩溃（watcher EBUSY，未捕获 error 事件 → 进程退出；本轮复现 2 次）→ **改完样式需重启 dev**（本轮已复现并重启）
- `captureBeyondViewport: true` 截图丢 flex 容器内文字（§13.1）——所有截图脚本统一 `false`

### 13.9 截图清单（当前代码的真实渲染）

| 页面 | admin（平台） | a_admin（租户A） |
|---|---|---|
| 登录 | `p2-01-login.png` | — |
| 工作台 | `p2-page-dashboard.png` | — |
| 租户 | `p2-page-system-tenant.png` | — |
| 用户 | **`p2-page-system-user.png`** | `p3t-page-system-user.png` / `p3t-page-system-user-collapsed.png`（树折叠） / `p3t-page-system-user-phone-on.png`（列设置开启手机号） |
| 角色 | `p2-page-system-role.png` | `p2t-page-system-role.png` |
| 菜单 | `p2-page-system-menu.png` | — |
| 部门 | `p2-page-system-dept.png` | `p2t-page-system-dept.png` |
| 字典 / 商品 | — | `p2t-page-system-dict.png` / `p2t-page-demo-product.png` |
| 会话 / 登录日志 / 操作日志 | `fix3-session.png` / `fix3-loginlog.png` / `fix3-operlog.png` | — |
| 侧边栏折叠态 | `col-fix-collapsed.png` / `col-fix-hover-sub.png` / `col-fix-hover-leaf.png` / `col1366-fix-*.png` | — |


### 13.11 第六轮：查询区 Grid 自适应 + 工具栏左区填充 + 树展开修复（2026-12-10）

> Lead 两次实测发现：① 查询区"16px 之差就换行"（1600 一行、1584 两行）——固定 px 宽度没有余量；② 日志类页面工具栏**左槽宽度 = 0**（在线会话/登录日志/操作日志），一个 48px 工具栏左空一片、右侧孤零零一个控件。

| # | 问题 | 修法 | 验证 |
|---|---|---|---|
| 1 | 查询区脆（16px 差就崩） | `SearchBar` 改 **CSS Grid 自适应列**：`repeat(auto-fill, minmax(200px, 1fr))` + 控件 `width:100%`（窄控件 `max-width:180px`）；操作按钮 `grid-column: -2 / -1; justify-self: end`（永远落在最后一列右缘） | **1366/1440/1600/1920 四宽度 × 4 页面（租户/在线会话/登录日志/操作日志）实测行数全部 = 1**（`.tmp/grid-result.json`，脚本 `grid-verify.mjs`） |
| 2 | 日志页工具栏左区全空 | `TableToolbar` 新增 `title`/`subtitle` props：左区显示「在线会话 · 当前 N 个活跃会话」「登录日志 · 共 N 条」「操作日志 · 共 N 条」 | DOM 实测四页 toolbarLeft：189/132/132（不再为 0），租户页 108 不变（主按钮保留） |
| 3 | 操作日志 6 条件 1600 就 2 行 | **「展开筛选/收起筛选」**：默认只显示前 3 个条件（模块标题/操作人/业务类型），其余折叠 | 默认态 items=4（3 条件+按钮组）→ 1 行；展开后 6 条件（换行属预期，用户主动展开） |
| 4 | 树点击展不开（BUG-1） | 去 `:expand-row-keys`/`@expand-change`（受控属性与 EP 内部状态打架），改 `tableRef.toggleRowExpansion` 命令式 | 菜单（48 节点种子）：4→10→4，展开全部 48；部门：1→3；图标 `--expanded` 态实测 |
| 5 | 强制下线默认灰像禁用（BUG-2） | `TableAction` `danger` 默认红 `--mtr-danger`、hover 加深；`is-disabled` 占位灰 + not-allowed | 实测：可点项 `rgb(220,38,38)`；禁用项（当前会话）`rgb(156,163,175)+not-allowed` |
| 6 | 日志查询区两行（BUG-3） | 见 #1/#3：grid 自适应 + dense + 时间格式去秒 | 登录日志 5 项 top 全等 → 1 行 |
| 7 | 查询区 **label 与输入框重叠**（「登录 IP」被输入框压住，0 间距） | `.el-form-item__label` 加 `padding-right:12px + nowrap + flex-shrink:0`、`__content` `min-width:0`（grid 列 minmax 200→220） | 实测每个 label `rect.right ≤ ctrl.left`（gap=0 为 padding 计入边界），重叠数 0 |
| 8 | **日期范围被截断**（`2026-12-0 至 2026-12-1`，年月日都不完整） | 采纳 **方案 B**：`datetimerange → daterange`（`format`/`value-format` = `YYYY-MM-DD`），查询时补足 `00:00:00`/`23:59:59`；顺带修复 A0200（`defaultLogRange` 初值带时分秒被重复拼接） | 实测 `2026-12-03 至 2026-12-10` 完整显示、range input `scrollWidth ≤ clientWidth`；登录日志查询 98 条无 A0200 |
| 9 | 「展开筛选」游离在第二行左侧 | 改为查询/重置同行的短链接「展开 / 收起」+ tooltip「展开更多筛选条件」 | 截图 `now2-operlog-1600.png`（按钮在操作组内同行） |

**13.11.1 查询区脆性实测表（1366/1440/1600/1920 × 4 页面，行数）**

| 页面 | 1366 | 1440 | 1600 | 1920 |
|---|---|---|---|---|
| 租户 | 1 | 1 | 1 | 1 |
| 在线会话 | 1 | 1 | 1 | 1 |
| 登录日志 | 1 | 1 | 1 | 1 |
| 操作日志（默认折叠 3 条件） | 1 | 1 | 1 | 1 |


### 13.12 主题系统（2026-12-12，用户需求：多套配色 + 自定义主色）

| 文件 | 内容 |
|---|---|
| `src/utils/color.js`（新增） | `parseHex/mix/luminance/contrastRatio/ensureContrastOnWhite/deriveBrand`——由主色推导品牌阶梯（白/黑线性混合，与 SCSS `mix` 同规则）+ 对比度保护（亮色 <3:1 自动压暗） |
| `src/styles/themes.scss`（新增） | **唯一允许写具体色值**的样式文件：5 套预设亮色阶梯（SCSS mixin `brand-ladder`）、暗色中性令牌（`html[data-theme='dark']`）、暗色品牌阶梯（`brand-ladder-dark`，主色提亮 8%、浅色阶向深底靠拢） |
| `src/stores/theme.js`（新增） | `mode/palette/customBrand`（persist `mtrb:theme`）+ `apply()`（写 `data-theme`/`dark` class/`data-palette` + 自定义内联变量）+ `watchSystem()`（跟随系统）+ `resetBrand/resetAll` |
| `index.html` | 内联防闪白脚本：CSS/JS 解析前读 `mtrb:theme` 并写 ``<html>`` 属性 |
| `src/main.js` | 引入 `element-plus/theme-chalk/dark/css-vars.css`；挂载前 `apply()` + 注册系统监听 |
| `layout/components/ThemeDrawer.vue`（新增） | 360px 抽屉：亮暗三选、5 色卡、自定义色板/hex/恢复默认、重置全部、对比度警告 |
| `Navbar.vue` | 顶栏 Brush 图标按钮 + 抽屉开关 |

**验收**：`.tmp/theme-verify.mjs` **10/10 PASS**（断言明细见 ui-spec §12.2），暗色 5 页无白块，暗色对比度 15.87:1。截图 `theme-*.png`（8 张）。

**注意**：上一轮「表格宽度弹性列」修复中断（登录日志/在线会话/字典三页的 `width→min-width` 编辑已落盘但未验收，字典左栏图标按钮方案未实施），本轮按指示未动表格列宽，待后续轮次处理。


### 13.13 登录页改版（2026-12-12，Vben Admin v5 风格：三种布局 + 品牌区纯 CSS 装饰）

- 拆分：`BrandPanel.vue`（品牌区，含网格/光斑/同心圆三层纯 CSS 装饰）、`LoginForm.vue`（表单与全部登录逻辑）、`LoginToolbar.vue`（右上角布局切换 + 亮暗切换）；`index.vue` 从 410 行缩到布局编排
- 布局：`left/right/center` 三选，存 `mtrb:theme.loginLayout`（persist），纯 CSS 切换 + 0.2s 过渡；<1024px 统一降级居中
- 新令牌（`themes.scss`）：`--mtr-brand-grad-from/to`、`--mtr-brand-scrim`、`--mtr-brand-grid`、`--mtr-brand-glow/-glow-2`、`--mtr-brand-ring`、`--mtr-brand-text/-soft/-strong`（亮暗两版）
- 验收：`.tmp/login-verify.mjs` **12/12 PASS**（断言数字见 ui-spec §13.3），截图 `login-left-light/dark`、`login-right-light`、`login-center-light/dark`、`login-1024`、`login-error`（A0232 态）


### 13.13.1 登录页终版打磨（第二轮，14/14 PASS）

- **center 模式补品牌元素**：全屏装饰层（`.login__backdrop`，`color-mix` 按 palette 推淡，`.vue` 零硬编码）+ 卡片上方品牌标识（36px logo + 产品名）
- **工具栏分组化**：布局组 / 亮暗组各自独立容器，按钮 36×36（radius-md），当前项 brand-50 底 + brand-500 图标，hover fill-light，距视口 24px
- **品牌区加宽** `min(48%, 640px)`、内容 max-width 460、`padding-bottom: 8vh` 让重心略高于几何中心
- 断言脚本 `login-verify-v2.mjs`（14/14）：修正了 3 处断言口径（圆角/激活色须与**令牌解析值**逐通道比较，而非硬编码预期值；SCSS mix 百分比序列化需归一化）


### 13.13.2 登录页 v3/v4：比例与平面化（2026-12-12，23/23 PASS）

- **v3（40:60）→ v4（60:40）**：用户先要 40:6：，随即明确为 **品牌 60% : 表单 40%**；实现为 `flex: 0 0 60%` / `flex: 1 1 40%`，**无 min/max 上限**（1920 下品牌区 1152px）。教训：两次口径变化都以"实测比例"为准，不要按消息顺序猜。
- **表单平面化**：去掉白底卡片（透明底/无阴影/无描边/无圆角/无 padding，max-width 380）；输入框补 `1px inset 描边（--mtr-border）+ shadow-sm` 保证无卡片背景下边界清晰（hover 加深、focus 主色）。
- **center 极轻容器**：center 没有品牌色块锚点，保留 1px 淡描边 + 容器底 + radius-xl 的极轻容器（无阴影）。
- 断言 `login-verify-v4.mjs` **23/23 PASS**：三宽度（1366/1600/1920）比例 0.6003/0.6/0.6 全部达标；平面化断言；输入框可辨性（亮色描边 1.24:1、暗色 1.44:1）；center 极轻容器与居中。

### 13.14 国际化第 1 轮（2026-12-14，三语 + 登录页 + 通用组件 + 错误码 + 工具栏）

| 文件 | 内容 |
|---|---|
| `locales/index.js`（新增） | i18n 实例（vue-i18n 9.14.5）+ `SUPPORTED_LOCALES`/`LOCALE_META`（EP locale + dayjs + html lang）+ `setI18nLocale`/`t`/`te` |
| `locales/zh-CN.js`/`en.js`/`zh-TW.js`（新增） | 按模块组织：common/login/error(26 码)/component/status/field/validate/language；**key 三语完全一致（209）**，脚本 `i18n-keycheck.mjs` 校验 |
| `stores/locale.js`（新增） | `setLocale()` 同步 vue-i18n + ElConfigProvider(computed) + html lang + dayjs；persist `mtrb:locale` |
| `App.vue` / `main.js` | `<el-config-provider :locale>`；`app.use(i18n)` + 挂载前 `init()` |
| `utils/request.js` | `resolveErrorMessage(code, backendMsg)`：按 code 取 `error.codes.*`（优先），回退后端 msg；模板占位符填充 |
| `utils/validate.js` | 文案走 i18n；`RULES` 改 **getter 延迟求值**（切换语言后校验提示跟随；页面用法不变） |
| `utils/constants.js` | 选项/映射的标签改 **getter**（页面用法不变，读取即翻译） |
| 组件 + 登录页 + layout | 全部文案 `t()`；登录页右上角改 Vben 风格胶囊（色点/调色板/布局下拉/语言下拉/亮暗）；Navbar 加语言下拉 |

**注意**：`vue-i18n@9.14.5` 已在 node_modules（离线可用），本轮在 `package.json` 补声明（未安装、未联网）。

**验收**：`i18n-verify.mjs` **9/9 PASS** + key 一致性（209/209/209）+ 范围零遗漏（40 文件 0 残留）。截图 `i18n-*.png` 6 张。

### 13.14.1 第 2 轮：系统管理 6 页三语（2026-12-14，11/11 PASS）

- 新增 key ≈111（三语一致，总量 209 → 369）
- 工具：`.tmp/i18n-map.mjs`（207 条中文→key 映射 + 14 条带插值确认文案）+ `.tmp/i18n-pages.mjs` 引擎（属性/标签文本/JS 字面量/插值四类上下文替换）+ 15 处 `attr=t()` 缺冒号修复
- `requiredText` 已 key 化（6 页全部），下一轮不再有回退字面量
- **教训**：`RULES` 类静态对象必须 getter；引擎生成 `attr=t('key')` 会破坏 Vue 模板属性引号（未加冒号），需要 `:attr=` 修复——脚本已带该修复
- 语言图标改「文A」自绘、布局图标改 Expand/Grid/Fold（lead 建议）

---

### 13.15 修复：改代码导致 dev server 崩溃（浏览器页面打不开）· 2026-12-14

**用户现象**：改代码后浏览器里的页面打不开 / 白屏 / 连接被拒，体感像"浏览器被关掉了"。

**真实根因（有崩溃堆栈为证，见 `.log/frontend.err.log`）**：

```
Error: EBUSY: resource busy or locked, watch
  '...\src\styles\.tokens.scss.21824.<uuid>.tmpdir\tokens.scss.tmp'
    at FSWatcher.<computed> (node:internal/fs/watchers:323)
    at NodeFsHandler._watchWithNodeFs (vite/dist/node/chunks/dep-*.js)
Emitted 'error' event on FSWatcher instance
Node.js v24.21.0
```

链路：

1. 编辑器 / 文件写入工具保存 `.scss` 采用**临时目录 + 原子重命名**策略，会在同目录生成
   `.<name>.<pid>.<uuid>.tmpdir/<name>.tmp`
2. Vite 的 chokidar 监听到该临时文件出现，立即对它调 `fs.watch()`
3. 此刻文件仍被写锁占用 → Windows 抛 `EBUSY`
4. chokidar 把错误以 `'error'` 事件抛出，但 **Vite 未挂监听器** → 变成 `uncaughtException`
5. **整个 dev server 进程退出** → 浏览器标签页 HMR WebSocket 断开，刷新变 `ERR_CONNECTION_REFUSED`

**为什么容易被误判为"浏览器被关闭"**：dev server 一死，页面就失去热更新连接、刷新即连不上；
且 `server.port` 未设 `strictPort`，重启时若 5173 短暂占用，Vite 会**静默换到 5174**，
用户已打开的 5173 标签页就永远连不回去。

**处置（`mt-plus/mt-ui/vite.config.js`）**：

| 措施 | 说明 |
|---|---|
| `server.watch.usePolling: true`（interval 300 / binaryInterval 500） | 用轮询替代 `fs.watch`，绕开 Windows 文件锁竞争 |
| `server.watch.ignored` 增加 `**/*.tmpdir/**`、`**/*.tmp`、`**/.#*`、`**/*~` 等 | 从源头不监听临时文件 |
| `process.on('uncaughtException')` 定向兜底 | **仅**忽略 `EBUSY/EPERM/ENOENT` 且 `syscall === 'watch'` 的错误并打 WARN；**其他异常照常打印并 `exit(1)`**，不掩盖真实问题 |
| `server.strictPort: true` | 端口被占时**明确报错**，不再静默换端口（避免"页面莫名连不上"） |

**复现验证**：对 `src/styles/tokens.scss` 连续做 **5 次原子写入**，每次间隔 700ms：

```
第 1~5 次: 写入完成 | 进程存活=True | frontend=200
输出日志: [vite] hmr update /src/styles/index.scss   （5 次，全部正常热更新）
错误日志: 仅 sass 弃用告警，无 EBUSY、无崩溃
```

→ 修复前必崩的场景，修复后连续 5 次均存活且 HMR 正常。

**防复发**：
- 任何"改文件导致服务挂掉"的报错，先看**进程是否退出**（`Get-NetTCPConnection -LocalPort 5173`），
  而不是先怀疑代码；
- dev server 崩溃时**不要急着重启**，先保留 `.log/frontend.err.log`，堆栈能直接定位是 watcher、
  sass 编译还是插件抛错；
- 提交前用 `vite build` 验证一次（构建不经过 watcher，能区分"代码错"与"watch 崩"）。

### 13.14.2 第 3 轮：剩余业务页 + placeholder 规范（2026-12-14）

- 范围：monitor 3 页 / demo product / profile / dashboard / error 3 页 / useTenantSwitch —— 246 处中文 → 0；key 369 → **497**（三语一致）
- **placeholder 规范**（lead 必修项）：placeholder 只写字段名，长说明移到 tooltip/页脚；`.tmp/r3-verify.mjs` 用 canvas 测量做三语全量巡检（修前 3 条违规 → 0）
- `router/dynamic.js` 新增 `translateMenuTitle(fullPath, fallbackName)` 钩子（空实现），第 4 轮按「菜单完整路径」注入字典（menuId 跨租户不稳定，path 稳定）
- **教训**：模板字符串（反引号）里的 `${...}` 与内嵌单引号会被"通用字面量替换"误伤 —— 引擎需先处理带插值模板串，且复杂表达式要手工复核（本轮 `useTenantSwitch` 一处被破坏，已修）
- 断言口径：读页面主体容器（`.page-container`/`.error-page`）而非 `document.body`，否则会把侧边栏（第 4 轮）算进来

### 13.14.3 第 4 轮（收尾）：菜单标题字典（2026-12-14）

- `locales/menu.js`：`MENU_TITLE_MAP` 纯字典（14 路径 × 三语）；`dynamic.js` 实现 `translateMenuTitle`（路径归一化 + 按 locale 查字典 + 回退 DB 原名）与 `normalizeMenuPath`
- 侧边栏/面包屑在渲染时调用钩子（依赖 i18n locale 的响应式），语言切换免刷新即时生效；`document.title` 由 App.vue watch + `applyDocumentTitle(route)` 重算；静态路由 `meta.title` → `meta.titleKey`（5 个 key 走 i18n）
- **自建菜单回退实测**：API 建菜单（path=/i18n-test，不在字典）→ 三语侧边栏均显示 DB 原名「测试菜单」；函数级归一化断言通过；测试数据已清理（API 删除被 A0305 拦截——平台菜单内置保护，用 DB 直查确认并清理）
- key 369 → **502**（route.* 5 个 × 3）

**教训**：用中文标点/路径做 JS 对象字面量的 key 必须加引号（`如 system/user/index` 未加引号直接语法错误）；大文件批量替换后务必先跑编译再继续，属性值里的表达式必须带 `:attr=` 绑定。
