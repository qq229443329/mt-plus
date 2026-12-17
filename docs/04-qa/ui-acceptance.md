# 前端 UI 手工验收（G4）— 13 条无法自动化的 AC

| 项 | 内容 |
|---|---|
| 阶段 | G4 测试（前端手工验收） |
| 主责 | dev-ui（前端自检 + 人工执行） |
| 日期 | 2026-12-09 |
| 依据 | `docs/04-qa/test-cases.md`（TC-057/121/123/124/125/177~184）、`docs/01-product/user-stories.md`（AC 原文）、`docs/02-design/ui-spec.md`（交互与令牌） |
| 范围 | AC-11-5、AC-23-3、AC-23-5、AC-24-1、AC-24-2、AC-34-1~4、AC-F53-1、AC-F53-2、AC-F55-1、AC-F55-2（共 13 条） |
| 代码基线 | `mt-plus/mt-ui/` @ 本轮（`vite build` EXIT=0，1752 modules，dist 47 文件） |
| 状态 | **静态自检完成**（13/13 已实现，0 项待修）；实机执行待后端以 `mysql` profile 起在 8090 后由本文件 §4 表格回填 |

---

## 1. 自检总表

| # | AC | 用例 | 验收点 | 实现位置（文件:行） | 自检结论 |
|---|---|---|---|---|---|
| 1 | AC-24-1 | TC-124 | 有权限 → `data-perm` 节点存在可点击 | `src/directives/hasPerm.js:18`、`src/views/system/user/index.vue:72` | **已实现** |
| 2 | AC-24-2 | TC-125 | 无权限 → `querySelector` 返回 `null`（DOM 移除） | `src/directives/hasPerm.js:23` | **已实现** |
| 3 | AC-34-1 | TC-177 | 401 `A0230` → 清状态 + 跳登录 + 文案 | `src/utils/request.js:75-105`、`:187-191` | **已实现** |
| 4 | AC-34-2 | TC-178 | 403 `A0301` → 停留 + 提示 + 不清态 | `src/utils/request.js:195-198` | **已实现** |
| 5 | AC-34-3 | TC-179 | 403 `A0302` → 提示 + 不跳转 + 安全事件 | `src/utils/request.js:199-203`、`:126-157` | **已实现**（含 FE-1 引导） |
| 6 | AC-34-4 | TC-180 | F5 刷新 → 路由恢复、无白屏/404 | `src/router/index.js:95-105` | **已实现** |
| 7 | AC-F53-1 | TC-181 | 登录成功 → 跳第一个有权限的 `C` 菜单 | `src/views/login/index.vue:203-212`、`src/router/dynamic.js:109` | **已实现** |
| 8 | AC-F53-2 | TC-182 | 密码错误 → 停留 `/login` + 文案 | `src/views/login/index.vue:218-243`、`:91-98` | **已实现** |
| 9 | AC-F55-1 | TC-183 | 6 个核心页渲染列表/分页/操作，无 404 无报错 | 见 §2.9 逐页清单 | **已实现** |
| 10 | AC-F55-2 | TC-184 | 空列表 → 空态 + 不白屏 + 分页 0 条 | `src/views/system/user/index.vue:210`、`:216`、`src/components/EmptyState.vue:3` | **已实现** |
| 11 | AC-23-3 | TC-121 | 无授权菜单 → 文案「当前账号未分配任何菜单权限，请联系管理员」 | `src/views/error/no-menu.vue:4`、`src/router/index.js:112`、`src/views/login/index.vue:206-209` | **已实现**（本轮补强守卫） |
| 12 | AC-23-5 | TC-123 | `1800` `visible=1` 仍下发、`meta.hidden=true`、侧边栏不渲染 | `src/router/dynamic.js:50`、`src/layout/components/Sidebar.vue:62` | **已实现** |
| 13 | AC-11-5 | TC-057 | 部门树为空 → 「暂无部门数据，请先新增部门」 | `src/views/system/dept/index.vue:77`、`src/views/system/user/index.vue:37` | **已实现** |

**结论：13/13 已实现，0 项"需修"。** 本轮静态自检额外发现并修复 1 处健壮性缺口（AC-23-3 的 F5/直链兜底，见 §3）。

---

## 2. 逐条自检明细

### 2.1 AC-24-1：有权限时按钮节点存在（可断言）

- **验收标准原文**：`a_admin` 拥有 `system:user:add`；打开用户管理页 → 页面中存在"新增"按钮节点（`querySelector('[data-perm="system:user:add"]')` 非空），可点击。
- **实现位置**：
  - `src/directives/hasPerm.js:27`（`mounted` 只判定一次）
  - `src/directives/hasPerm.js:18`：`el.setAttribute('data-perm', codes.join(','))` —— **移除前/通过时都会打标记**
  - `src/directives/hasPerm.js:21`：`const allowed = codes.some((code) => userStore.hasPerm(code))`
  - 使用点：`src/views/system/user/index.vue:72` `<el-button v-hasPerm="'system:user:add'" ...>`
- **选择器（可直接断言）**：`[data-perm="system:user:add"]`（指令挂在 `el-button` 的根 `<button>` 上）
- **人工验收步骤**：
  1. 用 `a_admin`（`tenantA`）登录 → 侧边栏「系统管理 / 用户管理」→ 打开 `/system/user`
  2. DevTools Console 执行：`document.querySelector('[data-perm="system:user:add"]')`
  3. 点击该按钮
- **预期可见结果**：Console 返回 `<button class="el-button el-button--primary" data-perm="system:user:add">…</button>`（非 `null`）；点击弹出「新增用户」弹窗（720px，两列栅格）。

### 2.2 AC-24-2：无权限时 DOM 被移除（不是 display:none）

- **验收标准原文**：`a_dev` 无 `system:user:add`；打开用户管理页 → `document.querySelector('[data-perm="system:user:add"]')` 返回 `null`（DOM 被移除，不是 `display:none`）。
- **实现位置**：`src/directives/hasPerm.js:23` `if (el.parentNode) el.parentNode.removeChild(el)`（**无** `style.display` 赋值；全文件无 `display:none`）
- **⚠ 账号口径修正（Lead 已批准）**：种子里**没有 `a_dev`**；`a_min` 只有 `system:profile:query`（角色 `minimal`，仅授权菜单 11800 个人中心），因此 `a_min` 打开 `/system/user` 会被页面级守卫判为 `/403`，**无法用来证明"页面内按钮被移除"**（"按钮不存在"与"页面不可达"是两回事，用 `a_min` 会得出**假阳性**）。
  → **AC-24-1/2 统一用 `a_scope1`**（`tenantA`）：种子授予它 `11200`（用户管理 C，`system:user:list`）+ `11201`（用户查询 `system:user:query`）+ 示例商品 `11910~11913`，**未授予 `11202`（`system:user:add`）**（`seed-test-data.sql:159-195`）。**不得**用 `a_admin` 临时改授权取证（会在测试库留变更、影响 QA 复跑）。
- **主证明（同一页面 / 同一时刻 / 一有一无，Lead 要求）**：
  1. 用 `a_scope1` 登录 → 打开 `/system/user`（页面可正常打开：有列表、分页、查询区）
  2. 点击任意一行的「更多 ▾」把下拉展开（**实测：`el-dropdown-item` 是急切渲染**，未展开时节点也已在 DOM 中；展开只为更接近真实操作）
  3. **保持下拉打开**，Console 一次性执行：
     ```js
     const q = (p) => document.querySelector(`[data-perm="${p}"]`);
     console.log('有权限·详情(期望非null):', q('system:user:query'));
     console.log('无权限·新增(期望null):', q('system:user:add'));
     console.log('无权限·重置密码(期望null):', q('system:user:resetPwd'));
     console.log('无权限·删除(期望null):', q('system:user:remove'));
     console.log('页面内 data-perm 节点总数(期望>0):', document.querySelectorAll('[data-perm]').length);
     ```
     → **同一账号、同一页面、同一时刻**：`system:user:query` 存在、`system:user:add` 为 `null`，直接排除"指令整体失效/页面没渲染"这类假阳性。
  4. **跨页对照（第二重证明：指令按码逐条判定，不是"整页清空"）**：同一 `a_scope1` 会话切到 `/demo/product`（它**有** `demo:product:add`）：
     ```js
     document.querySelector('[data-perm="demo:product:add"]')   // 期望非 null
     ```
- **辅助断言（证明是"移除"而不是"隐藏"）**：
  ```js
  // 在 a_admin 会话（有 add 码）执行：display:none 的节点仍在 DOM 中
  const el = document.querySelector('[data-perm="system:user:add"]');
  el.style.display = 'none';
  console.log('display:none 后 isConnected =', el.isConnected);   // 期望 true
  console.log('offsetParent =', el.offsetParent);                 // 期望 null（不可见但仍在 DOM）
  // 对照 a_scope1：querySelector 直接返回 null → 节点不在 DOM 树中
  ```
- **预期可见结果**：用户页工具栏只剩「刷新」（无「新增用户」）；行内无「编辑」「分配角色」；「更多」下拉中只有「详情」；上述断言输出与期望一致。

### 2.3 AC-34-1：401 `A0230` → 清状态 + 跳登录

- **验收标准原文**：会话已过期 → 任意接口返回 HTTP 401 `A0230` → 前端清空用户态与路由缓存，跳转 `/login`，展示文案「登录状态已失效，请重新登录」。
- **实现位置**：`src/utils/request.js:187-191`（`A0230/A0232/A0236` → `handleUnauthorized`）、`src/utils/request.js:75-105`：
  - `userStore.resetState()`（`src/stores/user.js:129`，清 info/perms/内存 sessionId）
  - `permissionStore.resetState()` + `resetRoutes(router)`（`src/stores/permission.js:66/76`，移除已注册动态路由）
  - `setLoginReason(msg)`（`src/utils/request.js:93`）→ 登录页读一次并展示
  - `el-message.error(msg)`（后端原文）+ `router.replace('/login?redirect=' + encodeURIComponent(当前 fullPath))`
- **人工验收步骤**：
  1. 用 `a_admin` 登录后在 `/system/user`，DevTools → Application → Cookies 删除 `MT_SID`（或让后端 `DEL mt:sess:1:{sid}`）
  2. 点「查询」
- **预期可见结果**：顶部红色提示「登录状态已失效，请重新登录」；URL 变为 `/login?redirect=%2Fsystem%2Fuser`；登录页卡片内 `el-alert` 展示同文案；侧边栏/菜单消失（动态路由已移除）。
- **口径说明**：`localStorage` 仅存 UI 偏好（`mtrb:app` 折叠/密度、`mtrb:login:tenantCode`、`mtrb:table-cols:*`），**不存会话**（tech-spec §7.3 禁止）；会话只在内存 + HttpOnly Cookie。故"清空 localStorage"应理解为"清空用户态与路由缓存"，UI 偏好不清（属预期）。

### 2.4 AC-34-2：403 `A0301` → 停留 + 提示 + 不清态

- **验收标准原文**：用户缺权限码 → 接口返回 403 `A0301` → 前端停留当前页，弹出「您没有该操作的权限」，不跳转、不清空登录态。
- **实现位置**：`src/utils/request.js:195-198`：
  ```js
  case 'A0301':
    notifyError(msg)                                  // 仅提示（error 提示 4.5s + showClose）
    if (config && config.pageLevel) await goto403()   // 仅"首屏接口"才整页跳 403
    break
  ```
  该分支**不调用** `handleUnauthorized`，因此不清 store、不跳登录。
- **人工验收步骤**：
  1. `a_scope1` 登录 → 用户管理页 → 打开某用户「更多 → 重置密码」（无 `system:user:resetPwd`，按钮已被移除，故改用网络层触发）
  2. 更稳的做法：Console 执行
     ```js
     fetch('/api/system/user/1111/password', {method:'PUT',headers:{'Content-Type':'application/json','Authorization':'Session '+''},body:'{"password":"Test1234"}'})
     ```
     —— 或直接让 QA 用 curl 以 `a_scope1` 会话调一个无权限接口，前端另开页面触发同码
  3. 也可用 UI 触发：`a_scope1` 在用户管理页点「更多」下拉中不可见按钮之外的任意越权动作（如用地址栏访问 `/system/tenant`，属页面级 → 跳 `/403`，这是 `pageLevel` 分支，与 AC-34-2 的"按钮级不跳转"区分）
- **预期可见结果**：顶部红条「您没有该操作的权限」，**URL 不变、侧边栏仍在、仍可继续操作**（登录态未清）。

### 2.5 AC-34-3：403 `A0302` → 提示 + 不跳转 + 安全事件

- **验收标准原文**：触发跨租户访问 → 接口返回 403 `A0302` → 前端提示「无权访问其他租户的数据」，不跳转，并上报 1 条前端安全事件。
- **实现位置**：`src/utils/request.js:199-203`（`console.warn('[SECURITY] 跨租户访问', { url, traceId })` 在 `:201`，随后 `handleCrossTenant(msg)`）、`src/utils/request.js:126-157`
- **FE-1 行为**：平台管理员在平台上下文查看其它租户单条详情 → 弹 `ElMessageBox`（标题=后端原文「无权访问其他租户的数据」，正文「当前为平台视角，请先切换到该租户再查看。」），点「去切换租户」→ 顶栏 `TenantSwitcher` 自动展开（`src/utils/bus.js` + `src/layout/components/TenantSwitcher.vue` 订阅）
- **人工验收步骤**：
  1. 用 `admin`（`platform`）登录，保持「平台上下文」（顶栏显示 `平台上下文`）
  2. 打开 `/system/user`（平台上下文可见全部租户用户）→ 找一行 `tenantCode=tenantA` 的用户 → 点「更多 → 详情」
  3. Console 观察 `[SECURITY] 跨租户访问 {url, traceId}`
- **预期可见结果**：弹窗「无权访问其他租户的数据 / 当前为平台视角，请先切换到该租户再查看。」+ 按钮「去切换租户 / 知道了」；点「去切换租户」顶栏租户下拉自动展开；**URL 不变、不跳登录页**；Console 有 1 条 `[SECURITY]` warn（含 traceId）。

### 2.6 AC-34-4：F5 刷新恢复（无白屏、无 404）

- **验收标准原文**：会话有效，在业务页按 F5 → 重新拉取路由成功，当前页面正常渲染，无白屏、无 404 路由。
- **实现位置**：`src/router/index.js:95-105`：`isRoutesLoaded=false` → `await userStore.fetchMe()` + `fetchPerms()` → `permissionStore.generateRoutes(router)`（:97）→ **`next({ ...to, replace: true })` 重放**（:104）
- **人工验收步骤**：
  1. `a_admin` 登录 → 进入 `/system/user` → 选一个部门节点 + 输入账号条件
  2. 按 **F5**
  3. 观察顶部 nprogress 进度条、页面渲染、Console
- **预期可见结果**：顶部出现蓝色进度条后消失；页面正常渲染（不白屏、不 404）；URL 不变；查询条件回到默认值（不持久化，符合 AC 口径）；Console 无 `vue-router` warning、无 `[router] 组件未找到` 报错。

### 2.7 AC-F53-1：登录成功 → 落地第一个有权限的 `C` 菜单

- **验收标准原文**：输入 `tenantA`/`a_admin`/正确密码/验证码并提交 → 跳转首页；首页 URL 等于该用户第一个有权限的 `C` 菜单路由（按 `order_num` 取第一个）。
- **实现位置**：`src/views/login/index.vue:203-212`（先 `fetchPerms()` → `generateRoutes()` → `landingPath` → `replace(redirect || landing)`；`landing` 为空则 `replace('/no-menu')`）；落地页算法 `src/router/dynamic.js:109` `firstLeafPath()`（`flattenMenus` 后取 `orderNum` 升序第一个 `isLeaf && !hidden`）
- **人工验收步骤**：
  1. 打开 `/login`，输入租户 `tenantA` + `a_admin` + 密码 + 验证码 → 登录
  2. 记录落地 URL；再登录 `b_admin`（`tenantB`）对照
- **预期可见结果**：`a_admin` 落到 `/system/user`（`tenant_admin` 模板第一个可见 C 菜单，`orderNum=2`，租户管理未授权）；`admin`（platform）落到 `/system/tenant`（`orderNum=1`）。**不是** `/dashboard`（D-18 口径）。

### 2.8 AC-F53-2：密码错误 → 停留 `/login` + 文案

- **验收标准原文**：提交错误密码 → 停留 `/login`，表单下方展示「账号或密码错误」；不跳转。
- **实现位置**：`src/views/login/index.vue:218-243`（`handleLoginError`：`A0233` → `errorText = msg || '账号或密码错误'` + 清空密码并聚焦）；展示位 `src/views/login/index.vue:91-98`（卡片内 `el-alert type="error" show-icon :closable="false" :title="errorText"`）
- **人工验收步骤**：`/login` 输入 `tenantA` + `a_admin` + 错误密码 + 正确验证码 → 提交
- **预期可见结果**：URL 仍为 `/login`；卡片内出现红色 `el-alert`「账号或密码错误」；密码框被清空并聚焦；租户编码与账号保留；按钮恢复可点。补充：故意输错验证码 → 展示「验证码错误或已过期，请重新获取」**且验证码图自动刷新、输入被清空**（F-09 一次性）。

### 2.9 AC-F55-1：6 个核心页完整渲染

- **验收标准原文**：`a_admin` 登录 → 依次打开租户/用户/角色/菜单/部门/个人中心 6 个页面 → 每页均渲染列表、分页器与对应操作按钮；无 404、无控制台报错。
- **实现位置（逐页）**：

| 页面 | 列表 | 分页器 | 工具栏/操作按钮 |
|---|---|---|---|
| 租户管理 | `views/system/tenant/index.vue`（el-table） | `:134` `<TablePagination>` | `:19` 新增租户 + 行内详情/编辑/更多 |
| 用户管理 | `views/system/user/index.vue` | `:216` | `:72` 新增用户 + 行内编辑/分配角色/更多 |
| 角色管理 | `views/system/role/index.vue` | `:118` | `:21` 新增角色 + 菜单授权/数据范围/更多 |
| 菜单管理 | `views/system/menu/index.vue` | 树表（无分页，ui-spec P-09 明确） | `:18` 新增根目录 + 行内新增/编辑/删除 |
| 部门管理 | `views/system/dept/index.vue` | 树表（无分页，ui-spec P-10 明确） | 新增部门 + 行内新增下级/编辑/删除 |
| 个人中心 | `views/system/profile/index.vue` | 无列表（表单页） | `:43` `<el-tabs>` 基本资料/修改密码；`:148` `canEdit` 控制保存 |

- **人工验收步骤**：`a_admin` 登录后依次访问 6 个 URL：`/system/tenant`、`/system/user`、`/system/role`、`/system/menu`、`/system/dept`、`/profile`（个人中心从顶栏用户下拉进入，侧边栏不渲染）
- **预期可见结果**：6 页均正常渲染；4 个列表页有分页器、2 个树表页无分页器（符合 ui-spec）；Console 无 `error` 级别输出（`[request]` 只在业务错误时打印，正常查询无输出）。
- **注意**：`a_admin` 无 `system:tenant:list`（租户管理仅平台管理员），**打开 `/system/tenant` 会走 `/403`**，属正确行为。**AC-F55-1 的"租户管理"页请用 `admin` 验证**，其余 5 页用 `a_admin`。

### 2.10 AC-F55-2：空列表 → 空态

- **验收标准原文**：接口返回空列表 → 打开用户管理页 → 展示空数据状态（表格空态 + 文案），不白屏、不报错。
- **实现位置**：`src/views/system/user/index.vue:210` `<EmptyState :description="hasCondition ? '当前查询条件下暂无数据，请调整筛选条件' : '暂无数据'">`（含「重置条件」文字按钮）；`src/components/EmptyState.vue:3` 用 `el-empty` 内置 SVG（零图片文件）；`:216` 分页器 `:total="0"` → 显示「共 0 条」
- **人工验收步骤**：用 `a_scope5`（仅本人数据范围）或任一无数据租户账号打开 `/system/user`，或在查询区输入不存在的账号 `zzz_not_exist` → 查询
- **预期可见结果**：表格区显示 `el-empty` 插图 + 「当前查询条件下暂无数据，请调整筛选条件」+「重置条件」；分页器显示「共 0 条」；页面不白屏、无红色错误态（错误态只在请求失败时出现，有「数据加载失败」+「重试」）。

### 2.11 AC-23-3：无授权菜单 → 提示文案

- **验收标准原文**：用户所有角色均未授权任何菜单 → `GET /auth/routers` 返回 `data=[]` → 前端展示「当前账号未分配任何菜单权限，请联系管理员」。
- **实现位置**：
  - 文案（逐字）：`src/views/error/no-menu.vue:4`
  - 登录链路：`src/views/login/index.vue:206-209`（`landing` 为空 → `replace('/no-menu')`）
  - 空树处理：`src/router/dynamic.js:75` `buildRoutes([])` → `[]`，不注册任何动态路由
  - **本轮补强**：`src/router/index.js:112` —— `menus.length === 0` 时除 `/no-menu`、`/dashboard`、`/403` 外一律 `next('/no-menu')`，保证 F5 或直接输入 `/system/user` 也落到该页（原先会误判成 `/403`）
- **人工验收步骤**：
  1. 用 `a_min`（`tenantA`，角色 `minimal`，仅授权菜单 11800 个人中心）登录
  2. 观察落地页；再手动访问 `/system/user`；再按 F5
- **预期可见结果**：落地 `/no-menu`，页面居中显示 `Lock` 图标 + 「当前账号未分配任何菜单权限，请联系管理员」+「如需开通权限，请联系所属租户管理员或平台管理员」+「重新加载」「退出登录」；侧边栏无任何菜单项、顶栏保留（可登出）；手动访问 `/system/user` 仍回到 `/no-menu`。
- **口径说明（Lead 已裁决：按 UI 结果断言，不要求严格 `data=[]`）**：`a_min` 的 `/auth/routers` 实际返回 **1 个隐藏节点**（`11800` 个人中心，`visible=1`），**不是**空数组；前端 `firstLeafPath()` 过滤 `hidden` 后落地路径为空 → 同样落到 `/no-menu`，**UI 行为与 AC-23-3 的需求本意一致**。
- **📌 文档表述与真实数据不一致（待勘误，不算缺陷）**：`user-stories.md` AC-23-3 与 `test-cases.md` TC-121 的前置条件写的是"`GET /auth/routers` 返回 `data=[]`"，但真实数据下"仅有 `visible=1` 隐藏菜单"的账号（如 `a_min`）返回的是**长度 1 的数组**。二者触发的是**同一条前端分支**（落地路径为空 → `/no-menu`），因此：
  - **验收断言应以 UI 结果为准**：落地 `/no-menu` + 文案逐字命中；
  - 建议 G4/G5 门禁把 AC-23-3 的前置条件勘误为"无任何**可见** `C` 菜单（`data=[]` 或仅含 `meta.hidden=true` 节点）"，与 `ui-spec` §4.1「落地页 = 第一个有权限的可见 `C` 菜单」口径对齐；
  - 记录人：dev-ui，2026-12-09，供 Lead 在门禁中作为"文档表述待勘误"处理。

### 2.12 AC-23-5：`visible=1` 仍下发但侧边栏不渲染

- **验收标准原文**：菜单 `1800`（个人中心）`visible=1` → `GET /auth/routers` 返回结果**包含** `1800`（可路由），前端侧边栏不渲染该项。
- **实现位置**：
  - 路由**照常创建**：`src/router/dynamic.js:50` `hidden: node.meta?.hidden === true || node.visible === '1'`；`:56-70` 无论 `hidden` 与否都 `route.component = resolveViewComponent(...)`（`:65`）并 `addRoute`
  - 侧边栏**过滤渲染**：`src/layout/components/Sidebar.vue:62` `.filter((node) => !(node.meta?.hidden === true || node.visible === '1'))`
  - 顶栏入口：`src/layout/components/UserDropdown.vue:12` 「个人中心」→ `:53` `router.push('/profile')`
  - **确认不是"直接过滤掉"**：`buildRoutes()`（`src/router/dynamic.js:75`）不做 hidden 过滤（只有 Sidebar 的 `normalize()` 才过滤）
- **人工验收步骤**：
  1. `a_admin` 登录 → Network 面板查看 `GET /api/auth/routers` 响应：`data` 中应含 `menuId=11800`（租户副本）且 `meta.hidden=true`
  2. 观察侧边栏：**没有**「个人中心」项
  3. 顶栏右上角头像 → 下拉「个人中心」→ 进入 `/profile`；再直接输入 `/profile` + F5
- **预期可见结果**：接口返回含该节点；侧边栏不显示；顶栏入口可正常进入 `/profile` 且 F5 后仍可直达（说明路由已注册，不是被丢弃）。

### 2.13 AC-11-5：空部门树文案

- **验收标准原文**：新租户 C 无任何部门 → `GET /system/dept/tree` 返回 `data=[]` → 前端展示「暂无部门数据，请先新增部门」。
- **实现位置**：
  - 部门管理页表格空态：`src/views/system/dept/index.vue:77` `<EmptyState description="暂无部门数据，请先新增部门">` + 内部「新增部门」按钮（`v-hasPerm="'system:dept:add'"`）
  - 用户管理页左树空态：`src/views/system/user/index.vue:37` `description="暂无部门数据，请先新增部门"` + 「新增部门」文字按钮
- **人工验收步骤**：
  1. 用 `admin` 新建一个租户（`/system/tenant` → 新增租户，例如 `tenantC`），该租户无部门
  2. 用该租户的管理员登录（或平台上下文切到该租户）→ 打开 `/system/dept`，再打开 `/system/user`
- **预期可见结果**：两页均展示「暂无部门数据，请先新增部门」；`/system/dept` 空态下方有「新增部门」主按钮（有 `system:dept:add` 时）；`/system/user` 左树区域显示该文案 + 「新增部门」文字链（点击跳 `/system/dept`），右侧表格仍正常显示（不因树空而白屏）。

---

## 3. 本轮静态自检发现与修复

| # | 发现 | 影响 AC | 处理 | 证据 |
|---|---|---|---|---|
| 1 | `menus` 为空（无任何授权菜单）时，若用户在**非登录入口**（F5 / 直接输入 `/system/user`）进入，守卫会因"已知页面但未注册"判到 `/403`，而不是 `/no-menu` | AC-23-3 | 已在 `src/router/index.js:112` 增加分支：`menus.length === 0` 且目标不在 `/no-menu`/`/dashboard`/`/403` → `next('/no-menu')`；常量 `NO_MENU_PASSTHROUGH` 见 `:12` | `vite build` EXIT=0（1752 modules，dist 47 文件 / 1813.8 KB） |

其余 12 条**无需修改**：`v-hasPerm` 为 `removeChild` 实现（无 `display:none`）、401/403/`A0303`/`A0302` 四类分支互不混淆、F5 重放已在、落地页算法与空态文案均逐字对齐 ui-spec / prd。

### 3.1 零菜单用户访问 `/dashboard` 的回归确认（Lead 要求）

`NO_MENU_PASSTHROUGH` 放行 `/dashboard`，需确认零权限账号进工作台**不会引发 403 轰炸**：

| 检查点 | 结论 | 依据 |
|---|---|---|
| 工作台是否调用业务接口 | **不调用**：`views/dashboard/index.vue` 仅从 `user`/`permission` store 取数（`:82-88` 的 import 列表无任何 `@/api/*`），无 `await`、无 fetch | `views/dashboard/index.vue:82-88` |
| 快捷入口 | 由 `permission.quickEntries` 派生（纯前端过滤 `hidden` + 按 `orderNum` 取前 6），无接口 | `stores/permission.js` getters |
| 租户切换器（唯一可能发请求的子组件） | `TenantSwitcher` 仅在 `v-if="userStore.isPlatformAdmin"` 时渲染；且本轮已加门控：`loadOptions()` 先判 `hasPerm('system:tenant:list')`，无该码直接跳过请求 | `layout/components/Navbar.vue`（v-if）、`layout/components/TenantSwitcher.vue`（`loadOptions` 前置判断） |
| 零菜单账号实测路径 | `a_min` 访问 `/dashboard`：白名单放行 → 工作台渲染 → 「快捷入口」区块走 `el-empty`「当前账号未分配任何菜单权限，请联系管理员」→ **零接口请求、零报错弹窗** | `views/dashboard/index.vue`（快捷入口空态） |

**结论**：无需为工作台增加降级分支；零权限用户进入工作台是纯静态渲染，不会触发任何 `403`。

### 3.2 复跑口径速查（Lead 已批准的 4 条，执行时必须遵守）

| # | 事项 | 批准口径 |
|---|---|---|
| 1 | AC-24-1 / AC-24-2 账号 | **用 `a_scope1`**（有 `system:user:list`/`query`、无 `system:user:add`）；**禁止**用 `a_min`（整页不可达 → 假阳性）、**禁止**用 `a_admin` 临时改授权取证（会污染测试库） |
| 2 | AC-23-3 断言方式 | **按 UI 结果断言**（落地 `/no-menu` + 文案逐字）；不要求 `data=[]`；`data=[]` 的表述差异已在 §2.11 记录为"文档待勘误"，不算缺陷 |
| 3 | AC-F55-1 账号分配 | **租户管理页用 `admin`（platform）**，其余 5 页（用户/角色/菜单/部门/个人中心）用 `a_admin`；`a_admin` 打不开 `/system/tenant`（无 `system:tenant:list`）属正确行为 |
| 4 | AC-34-1 断言口径 | "清 **Pinia 用户态 + 动态路由 + 内存 sessionId**"；`localStorage` 仅存 UI 偏好（`mtrb:app`/`mtrb:login:tenantCode`/`mtrb:table-cols:*`），**不清属预期**（会话按 tech-spec §7.3 不落 localStorage） |

---

## 4. 实机执行记录

### 4.M 维护轮复跑（2026-12-17，seed v1.2 / **63** 节点）

> 环境：后端 `--mt.auth.captcha-enabled=false` + `seed-test-data` 重载；`vite` **5173**；脚本 `automation/ui-accept.mjs`。
> **结果：19/19 PASS**（报告 `automation/reports/ui-accept-2026-12-17T0151.json`）。`AC-F55-1` 菜单树 **63** 行 / API **63** 节点；新开租户 `menuCopyCount=63`。

---

### 4.0 G4 终版记录（2026-12-09：后端 `c73d8d9` + `mysql` profile）

> 环境：后端 `.tmp/ui-accept.jar`（jar 快照）`-Dmt.auth.captcha-enabled=false`（yml 里该键是字面量 `true`，需用 JVM 系统属性覆盖）+ MySQL `mtrbac` + Redis db5；前端 `vite dev` 5173（`/api` → 8090）。
> 驱动方式：Chrome headless + CDP（Node 内置 `WebSocket`，**零第三方依赖**），脚本 `docs/04-qa/automation/ui-accept.mjs`；页面内导航用 `$router.push`（模拟点菜单），F5 专项用整页刷新。
> **结果：19 / 19 通过 —— 13 条手工 AC 全部 PASS，额外 3 条 PASS，回归项 3 条 PASS。**

| # | AC | 账号 | 结果 | 关键证据（DOM / Console 断言） |
|---|---|---|---|---|
| 1 | AC-24-1 | `a_admin` | **PASS** | `querySelector('[data-perm="system:user:add"]')` 非 `null`；点击后弹窗标题 = 「新增用户」 |
| 2 | AC-24-2 | `a_scope1` | **PASS** | 同页同时刻：`query=true`、`add=false`、`resetPwd=false`、`remove=false`，`data-perm` 节点 10 个（均为 `system:user:query`）；跨页 `/demo/product` 的 `demo:product:add` 存在；`display:none` 对照 `isConnected=true` |
| 3 | AC-34-1 | `a_admin` | **PASS** | 服务端注销后触发请求 → `code=A0230`；URL `?redirect=/system/user`；提示「登录状态已失效，请重新登录」；store 断言 `user=false, perms=0, routes=false, menus=0`；登录页 `el-alert` 同文案 |
| 4 | AC-34-2 | `a_scope1` | **PASS** | 越权请求 `PUT /system/user/1111/password` → `A0301`；提示「您没有该操作的权限」；`path=/system/user` 未变；会话保留（后续查询 `ok total=14`） |
| 5 | AC-34-3 | `admin`（平台上下文） | **PASS** | 打开 tenantA 用户详情 → `403 A0302`；弹窗标题「无权访问其他租户的数据」、正文「当前为平台视角，请先切换到该租户再查看。」、按钮「去切换租户」；点击后顶栏切换器 `dropdownVisible=true`；路径前后均 `/system/user` |
| 6 | AC-34-4 | `a_admin` | **PASS（修复后复跑）** | F5 → 页面正常渲染（`渲染=true`）、`path=/system/user` 不变、`is404=false`、`is403=false`、**新增 console.error = 0**。前置条件：后端 `c73d8d9` 已在登录响应下发 `Set-Cookie: MT_SID=…; Path=/; HttpOnly; SameSite=Lax`（实测响应头已确认） |
| 7 | AC-F53-1 | `a_admin`/`admin`/`b_admin` | **PASS** | `a_admin→/system/user`、`admin→/system/tenant`、`b_admin→/system/user`（均 = 首个有权限可见 `C` 菜单，非 `/dashboard`） |
| 8 | AC-F53-2 | `a_admin` | **PASS** | 停留 `/login`；`el-alert` = 「账号或密码错误」；密码框已清空 |
| 9 | AC-F55-1 | `admin`（租户页）+ `a_admin`（其余 5 页） | **PASS** | 租户 rows=3/pager/addBtn=true；用户 rows=10/pager；角色 rows=9/pager；菜单 rows=**48**（2026-12-09 G4 实机，树表无分页）；部门 rows=2（树表无分页）；个人中心 `.el-tabs` 渲染；6 页均 `is403=false, is404=false` |
| 9b | AC-F55-1（**维护轮 seed v1.2**） | 同上 | **PASS** | **2026-12-17**：`seed-test-data` 重载后 **63/63/63**（`_verify_menu_counts.py`）；API TC-128 **nodes=63**；CDP `ui-accept-f55-63.mjs`：菜单树表 **63** 行、`/api/system/menu/tree` **63** 节点；用户 7 行/角色 9/部门 2；报告 `automation/reports/ui-f55-63-2026-12-17T0142.json` |
| 10 | AC-F55-2 | `a_admin`（不存在的账号条件） | **PASS** | 空态「当前查询条件下暂无数据，请调整筛选条件」+「重置条件」；分页「共 0 条」；未进入错误态 |
| 11 | AC-23-3 | `a_min` | **PASS** | 落地 `/no-menu`；文案逐字「当前账号未分配任何菜单权限，请联系管理员」；侧边栏 0 项（`routers` 实为 1 个 hidden 节点，见 §2.11 文档差异） |
| 12 | AC-23-5 | `a_admin` | **PASS** | `routers` 含 `11800` 且 `meta.hidden=true`；侧边栏 `sidebarHasProfile=false`（12 项中无个人中心）；`/profile` 路由已注册且可直达 |
| 13 | AC-11-5 | `admin` + 新建租户 | **PASS** | 部门页空态「暂无部门数据，请先新增部门」+ 空态内「新增部门」按钮；用户页左树同文案；切换后 `currentTenantId=14` |
| 14 | REG-UI-01 | `a_scope1` | **PASS** | 路由表含 `/system/user`、`/demo/product`，**不含** `/user`；侧边栏 = `["示例商品","用户管理"]`；`menus[].path` 均为绝对路径（`/demo/product`、`/system/user`）→ 孤儿 C 节点修复确认 |
| 15 | AC-34-4b | `a_admin`（注入 Cookie） | **PASS** | 手动注入 `MT_SID` 后 F5 同样正常 → 佐证前端刷新恢复链路正确（该用例在 BUG-BE-01 修复后已与 #6 互为印证） |

### 4.0 额外 3 条（Lead 指定）+ 1 条补充

| # | 项 | 结果 | 证据 |
|---|---|---|---|
| E1 | P-15 个人中心：改昵称 + 改密不踢出 | **PASS** | 保存提示「资料已保存」；接口回读昵称 = `租户A管理员UI`；顶栏同步；改密提示「密码已修改，其他设备上的登录会话已注销」；改密后仍在 `/profile` 且会话可用（`ok total=14`）；**收尾已还原**昵称与密码（`Test@1234` 探测返回 `00000`） |
| E2 | `A0302` 引导链路 | **PASS** | 同 #5；引导后切换器下拉项 = `["平台上下文","租户A（tenantA）","tenantB（tenantB）"]` |
| E3 | 切换租户后菜单变副本 | **PASS** | 切换前 `tenantId=0, top=[1000,1700,1800,1900]` → 切换后 `tenantId=1, tenantName=租户A, top=[11000,11700,11800,11900]`，侧边栏 13 项、页面正常（`is403=false, is404=false`）；**不依赖 ID 区间判断** |
| E4 | 强制下线按钮可见性 | **PASS** | `a_admin`（有 `monitor:session:forceLogout`）`forceBtns=10`；`a_scope1` 无 `monitor:session:list` → 页面级 `/403`、`forceBtns=0` |

### 4.1 需在实机阶段额外留意的 5 个点（Lead 提醒项）

| 项 | 实测结果 | 前端依据 |
|---|---|---|
| `a_min` 登录后 | **符合**：落地 `/no-menu`、侧边栏 0 项、文案逐字 | `no-menu.vue:4`、`router/index.js:112` |
| `A0303` 租户停用 | **未构造该场景**（需停用租户，会中断其他用例）。前端分支已静态自检：`request.js:107-116` + `AppMain.vue:3-9`，不清状态、不跳登录、常驻 `el-alert`；建议 QA 在独立环境验证一次 | `src/utils/request.js:107-116`、`src/layout/components/AppMain.vue:3-9`、`src/layout/components/Navbar.vue` |
| `A0302` 跨租户 | **符合**（#5）：不跳登录 + 「去切换租户」引导 | `src/utils/request.js:126-157` |
| 平台管理员切租户后菜单变副本 | **符合**（E3）：`11000+` 根节点正常渲染，侧边栏 13 项 | `composables/useTenantSwitch.js`、`router/dynamic.js` |
| 强制下线按钮 | **符合**（E4） | `src/views/monitor/session/index.vue:67-75`、`:189` |

### 4.2 实机暴露的数据事实（供 QA/G4 复跑参考）

| # | 事实 | 影响 |
|---|---|---|
| 1 | `admin` 明文口令是 **`admin123`**（`seed-data.sql` 平台种子），**不是** `Test@1234` | 用 `Test@1234` 登录 `admin` 会得到 `A0233`，不是缺陷 |
| 2 | `a_admin` 实际 **37** 个权限码（含字典 4 个），**无** `system:tenant:*` | 打开 `/system/tenant` 会正确跳 `/403`（AC-F55-1 租户页须用 `admin`） |
| 3 | `a_scope1~5` 各 **6** 个码：`system:user:list`、`system:user:query`、`demo:product:*`；**无** `system:user:add`、**无** `monitor:*` | AC-24-2 与强制下线按钮不可见的理想账号 |
| 4 | `a_scope1` 的 `/auth/routers` 返回 **根级孤儿 C 节点**（`11200 path=user`、`11910 path=product`，父级 M 未下发） | 暴露并已修复 BUG-UI-01（见 §4.3） |
| 5 | `a_min` 的 `/auth/routers` 返回 **1 个 `visible=1` 节点**（`11800`），非 `data=[]` | AC-23-3 文档表述待勘误（§2.11） |
| 6 | 菜单 `icon` 后端下发 `Goods`/`Collection`（不在 ui-spec §6.6 白名单） | 前端全局注册图标，渲染正常；**建议 ui-spec 白名单勘误**（不影响功能） |

### 4.3 实机暴露的缺陷（3 个前端已修 + 1 个后端待修）

| 编号 | 归属 | 严重度 | 现象 | 根因 | 处理 |
|---|---|---|---|---|---|
| **BUG-UI-01** | 前端 | 高（低权账号首屏不可用） | `a_scope1` 登录后点「用户管理」→ `/403`（URL 被解析成 `/user`） | 后端在父级 M 未授权时只下发子级 C 节点，`path` 为相对值（`user`）且父级前缀丢失；原实现直接 `addRoute` 相对路径 → 落到 `/user` | **已修**：`utils/constants.js` 新增 `PAGE_PATHS`（组件→ui-spec 规范路径）；`router/dynamic.js` 新增 `resolveMenuPath()`，根级相对 path 按 `component` 还原为 `/system/user`；`toRoute` 根级节点用解析后的绝对 path；`Sidebar.vue` 同步使用 |
| **BUG-UI-02** | 前端 | 高（越权可见） | `a_scope1` 在用户页「更多 ▾」里能看到「重置密码/停用/删除」（应只看到「详情」） | `v-hasPerm` 加在 `el-dropdown-item` 上**不生效**——其根节点是组件（非元素），Vue 运行时不执行该指令（此前"懒渲染才执行"的判断是错的：下拉项其实已渲染进 DOM） | **已修**：用户/租户/角色三页改为 `v-if="can('码')"` + 内层 `<span data-perm="码">`，并在无任何可用项时隐藏整个「更多」下拉；新增 `can()` / `canAnyRowAction()` |
| **BUG-UI-03** | 前端 | 高（F5 必错） | F5 刷新后即使会话有效，也会落到 `/403` 或 404 | `next({ ...to, replace: true })` 把首轮命中的兜底路由 `name:'NotFound'` 一起带过去，vue-router 按 name 优先解析 → 再次命中 404 | **已修**：`router/index.js` 重放改为 `next({ path: to.path, query: to.query, hash: to.hash, replace: true })`；修复后 AC-34-4b（注入 Cookie 后 F5）**PASS** |
| **BUG-BE-01** | **后端** | **P0（已修复验证）** | 登录后**整页刷新 / 新标签页 / 直接输入 URL** 必掉登录（`/auth/me` 401 → `/login`）→ AC-34-4 不通过 | 登录响应**只回 `X-Session-Id` 响应头，未下发 `Set-Cookie: MT_SID`**（tech-spec §7.3 / api-contract §1.5 要求 HttpOnly Cookie 备传递）；后端只实现了"读取 Cookie"未实现"写入 Cookie" | **后端 `c73d8d9` 已修复**（`AuthController` 三处 `ResponseCookie`）。实测登录响应头：`Set-Cookie: MT_SID=744a600f-…; Path=/; HttpOnly; SameSite=Lax`；登出回 `Max-Age=0`。**复跑 AC-34-4 已 PASS**（F5 后渲染正常、URL 不变、0 console.error） |

**回归提示**：BUG-BE-01 修复后，AC-34-4 可直接复跑（脚本 `.tmp/ui-accept.mjs AC-34-4`），预期 18/18。

### 4.5 与后端契约对齐：菜单 `path` 规范（dev P-43，api-contract §2 A5）

后端已把 A5 的 `path` 语义写死进契约表，前端**以「`path` 是否以 `/` 开头」为唯一判定依据**（不再靠 `component` 反推）：

| 场景 | 后端下发 | 前端处理 |
|---|---|---|
| 父节点已授权（正常嵌套） | `M` → 绝对（`/system`）；`C` → **相对段**（`user`） | 相对段与父路径拼接 → `/system/user` |
| **父 M 未授权、子 C 授权** | 该 `C` 作为孤儿根节点，`path` = **绝对路径**（`/system/user`） | 直接使用，不再拼接 |

实现：`src/router/dynamic.js` `resolveMenuPath()` —— `raw.startsWith('/')` → 原样返回；否则与父路径 `joinPath`。`PAGE_PATHS`（组件→路径映射）**降级为"旧后端仍下发相对段"的兜底**，新契约下不会命中；新增菜单不再依赖该表（REQ：反推表会随菜单增加而失效）。
**回归证据（REG-UI-01）**：`a_scope1` 的 `menus[].path` = `["/demo/product","/system/user"]`（均为绝对），路由表含 `/system/user`、`/demo/product` 且**不含** `/user`，侧边栏 = `["示例商品","用户管理"]`。

### 4.6 文档勘误（本轮落笔）

| # | 文档 | 勘误内容 | 状态 |
|---|---|---|---|
| 1 | `docs/02-design/ui-spec.md` §1.4 + §6.6 | 图标列按 `sys_menu` 实测校正 4 处（`1100 OfficeBuilding`、`1600 Collection`、`1800 User`、`1910 Goods`）；白名单补 `Goods`、`Collection` 两行 | **已改**（标注「G4 实机验收勘误」） |
| 2 | `docs/02-design/ui-spec.md` §7.1 | 新增「适用范围」强制约束：`v-hasPerm` 只能用于原生元素/根为元素的组件；`el-dropdown-item`、`el-option`、`el-tab-pane` 必须用 `v-if` + 内层 `data-perm` span | **已改** |
| 3 | `docs/03-dev/frontend-log.md` §9 / §12 | 记录 BUG-UI-02 教训与 3 个实机修复 | **已改** |
| 4 | AC-23-3 的 `data=[]` 表述 | 与真实数据不符（实为"仅含 `meta.hidden=true` 节点"） | **未改 `docs/01-product`**，由 Lead 在 G5 门禁记为"文档表述待勘误" |

### 4.7 复跑方法（可交给 QA）

**维护轮（63 节点，推荐）**：先 `python docs/04-qa/automation/_load_seed_test_data.py`；后端 `--mt.auth.captcha-enabled=false`；`vite dev` 在 5173；再执行：

```powershell
python docs/04-qa/automation/_api_menu_tree_count.py    # UI-01：TC-128 → 63
node docs/04-qa/automation/ui-accept-f55-63.mjs         # AC-F55-1 六页 + 菜单 63 行
```

**全量 19 场景**（维护轮，菜单 **63** 节点）：

```powershell
python docs/04-qa/automation/_load_seed_test_data.py
cd D:\workspaces\my-project\mt-plus\docs\04-qa\automation
node ui-accept.mjs all                    # 19 场景
node ui-accept.mjs AC-34-4              # 单条
# 报告：automation/reports/ui-accept-*.json
```

```powershell
# 1) 后端（jar 快照，避免 mvn 构建删 jar）
Copy-Item "D:\workspaces\my-project\mt-plus\mt-server\mt-admin\target\mt-admin-1.0.0.jar" "$ws\.tmp\ui-accept.jar" -Force
$env:MT_PROFILE="mysql"; $env:MT_DB_URL='jdbc:mysql://127.0.0.1:3306/mtrbac?...'; $env:MT_DB_USER="root"; $env:MT_DB_PASSWORD='***'
$env:MT_REDIS_HOST="127.0.0.1"; $env:MT_REDIS_PASSWORD='***'; $env:MT_REDIS_DATABASE="5"
Start-Process java -ArgumentList '-Dfile.encoding=UTF-8','-Dmt.auth.captcha-enabled=false','-jar',"$ws\.tmp\ui-accept.jar" -RedirectStandardOutput "$ws\.tmp\ui-be.log" -RedirectStandardError "$ws\.tmp\ui-be.err.log" -WindowStyle Hidden
# 2) 前端
cd D:\workspaces\my-project\mt-plus\mt-ui; node node_modules/vite/bin/vite.js
# 3) 自动化（Chrome headless + CDP，无需 npm 包）
node D:\workspaces\my-project\mt-plus\docs\04-qa\automation\ui-accept.mjs all
```
**副作用与清理**：用例会新建租户 `tenantui`（供 AC-11-5，可重复执行）；`a_admin` 的昵称/密码在用例内改后**自动还原**（收尾探测 `Test@1234` → `00000`）。

### 4.8 P-15 个人中心专项自查（BUG-007 修复前的代码级对照；实机结果见 §4.0 E1）

> BUG-007 修好前无法实测，此处保留当时的**代码级对照自查**（契约 `api-contract.md` §3 P1/P2/P3）作为留痕；BUG-007 修复后的**实机结果**见 §4.0 E1（PASS）。

| # | 检查项 | 结论 | 实现位置 / 依据 |
|---|---|---|---|
| 1 | 3 个接口路径与契约一致 | **一致**：`GET /api/profile`、`PUT /api/profile`、`PUT /api/profile/password`（`request.js` 的 `baseURL='/api'`，故代码里写 `/profile`、`/profile/password`） | `src/api/profile.js:5/10/15` |
| 2 | P1 响应字段全部使用（不多取、不臆造） | **一致**：使用 `username / nickname / tenantCode / tenantName / deptName / roleNames[] / phone / email / gender / avatar / loginIp / loginTime`；`userId` 未展示（非必需） | `src/views/system/profile/index.vue:196-210`（loadProfile）、模板左栏/表单 |
| 3 | P2 请求体字段与契约一致 | **一致**：只提交 `nickname`(必填 2–30)、`phone`、`email`、`gender`；**不提交** `username`/`deptId`/`roleIds`（契约：出现即 `A0205`） | `src/views/system/profile/index.vue:225-230` |
| 4 | `username`/`deptId`/`roleIds` 是否只读 | **只读**：三者均以纯文本渲染（`form-static-text` / `el-tag`），无输入控件，用户无法构造提交 | 模板「账号 / 所属租户 / 所属部门 / 角色」四项 |
| 5 | 改密「两次不一致」前端即时校验 | **已实现**：`confirmPassword` 规则比对 `newPassword`，不一致 → 「请求参数校验失败：两次输入的密码不一致」（blur 触发 + 提交全量校验），不必等后端 `A0200` | `src/views/system/profile/index.vue:184-193` |
| 6 | 改密后是否强制重新登录 | **不登出（正确）**：成功后仅 `notifySuccess('密码已修改，其他设备上的登录会话已注销')` + 清空表单，**无 `logout()`、无 `router.replace('/login')`**，当前会话保持（F-16 规则 3：后端只删"除当前会话外"的会话） | `src/views/system/profile/index.vue:249-267`（`:259-261`） |
| 7 | 改密其他校验 | **已实现**：`oldPassword` 必填；`newPassword` 8–20 位含字母+数字（`PATTERN.password`）+ 与旧密码相同 → 「新密码不能与原密码相同」（对应 `A0402`） | `:171-183` |
| 8 | P3 无权限码（任何有效会话可调） | **一致**：修改密码 Tab 不受 `system:profile:edit` 限制；仅「基本资料」的编辑与保存按钮受该码控制 | `:148` `canEdit`（只用于基本资料 Tab） |
| 9 | 资料保存后同步顶栏昵称 | **已实现**：`userStore.patchInfo({ nickname })` | `:234` |

**需后端确认的 1 个细节（低风险）**：P2 契约中 `avatar` 为可选字段，前端页面不支持上传头像，因此 `PUT /profile` **不携带 `avatar` 键**。若后端把该接口实现为"全量覆盖"，未传 `avatar` 会把已有头像清空 → 请后端确认是"部分更新（忽略未传字段）"还是"全量覆盖"。前端暂按"部分更新"实现（不传即不改）。

---

## 5. 附录：可直接粘贴到 Console 的断言脚本

```js
// A. 按钮权限（AC-24-1 / AC-24-2）
const PERM = 'system:user:add';
console.log('存在:', document.querySelector(`[data-perm="${PERM}"]`));
console.log('数量:', document.querySelectorAll(`[data-perm="${PERM}"]`).length);
console.log('指令生效标记总数:', document.querySelectorAll('[data-perm]').length);
console.log('当前页面所有权限码:', [...new Set([...document.querySelectorAll('[data-perm]')].map(e => e.dataset.perm))]);
// display:none 对照（在有权限账号下执行）：节点仍在 DOM
const el = document.querySelector(`[data-perm="${PERM}"]`);
if (el) { el.style.display = 'none'; console.log('display:none 后 isConnected =', el.isConnected); }

// A2. 【AC-24-2 主证明】同一账号(a_scope1)/同一页面/同一时刻：一有一无
//     实测：el-dropdown-item 为急切渲染，未展开时节点也已在 DOM 中（展开只为更接近真实操作）
const q = (p) => document.querySelector(`[data-perm="${p}"]`);
console.table([
  { code: 'system:user:query',    expect: '非 null', actual: q('system:user:query')    ? 'EXISTS' : 'NULL' },
  { code: 'system:user:add',      expect: 'null',   actual: q('system:user:add')      ? 'EXISTS' : 'NULL' },
  { code: 'system:user:resetPwd', expect: 'null',   actual: q('system:user:resetPwd') ? 'EXISTS' : 'NULL' },
  { code: 'system:user:remove',   expect: 'null',   actual: q('system:user:remove')   ? 'EXISTS' : 'NULL' }
]);
console.log('页面内 data-perm 节点数(>0 证明指令在跑):', document.querySelectorAll('[data-perm]').length);

// A3. 【跨页对照】同一 a_scope1 会话在 /demo/product（有 demo:product:add）应看到新增按钮
console.log('demo:product:add:', q('demo:product:add') ? 'EXISTS' : 'NULL');

// B. 隐藏菜单仍下发（AC-23-5）：在任意页执行，读 store 里的菜单树
const app = document.querySelector('#app').__vue_app__;
const pinia = app.config.globalProperties.$pinia;
const perm = pinia._s.get('permission');
const flat = [];
(function walk(ns){ (ns||[]).forEach(n => { flat.push({ id:n.menuId, title:n.meta?.title, hidden:n.meta?.hidden }); walk(n.children); }); })(perm.menus);
console.table(flat);
console.log('侧边栏渲染项数:', document.querySelectorAll('.el-menu-item, .el-sub-menu').length);

// C. 落地页与权限码（AC-F53-1 / 34-2）
console.log('当前路由:', location.pathname);
console.log('权限码集合:', pinia._s.get('user').perms);
```

---

## 6. 变更记录

| 版本 | 日期 | 变更 | 变更人 |
|---|---|---|---|
| v1.0 | 2026-12-09 | 首次产出：13 条 AC 逐条自检（实现位置 file:line / 结论 / 验收步骤 / 预期结果）+ 账号口径修正（`a_scope1` 替代 `a_dev`）+ AC-23-3 守卫补强 + 实机执行记录表（待回填） | dev-ui |
| v1.1 | 2026-12-09 | 按 Lead 批准补强：① AC-24-2 增加"同一账号/同一页面/同一时刻 一有一无"主证明（`query` 存在 vs `add` 为 null）+ 跨页对照；② AC-23-3 明确记录"AC 文本 `data=[]` 与真实数据不符"（待勘误，不算缺陷）；③ 新增 §3.1 零菜单用户访问 `/dashboard` 回归确认（工作台零接口调用，`TenantSwitcher` 增加 `system:tenant:list` 门控）；④ 新增 §3.2 复跑口径速查（4 条）；⑤ 新增 §4.2 P-15 个人中心 9 项代码级自查（配合 BUG-007） | dev-ui |
| v1.2 | 2026-12-09 | **实机验收执行完成**（后端 `1255d61` + mysql profile）：13 条 AC **12 通过 / 1 失败**（AC-34-4 根因为后端未下发 `MT_SID` Cookie），额外 3 条全部通过，合计 17/18。实机暴露并修复 3 个前端缺陷（BUG-UI-01 孤儿 C 节点路径、BUG-UI-02 `v-hasPerm` 在 `el-dropdown-item` 上失效、BUG-UI-03 F5 重放携带 `name:'NotFound'`），登记 1 个后端 P0（BUG-BE-01）。新增 §4 实机记录、§4.0 额外项、§4.2 数据事实、§4.3 缺陷表、§4.4 复跑方法 | dev-ui |
| **v1.3（终版）** | 2026-12-09 | **全绿收口**（后端 `c73d8d9`）：**19/19 通过** —— 13 条手工 AC **全部 PASS**（含 AC-34-4 复跑通过）、额外 3 条 PASS、回归 3 条 PASS（新增 REG-UI-01 孤儿路径、AC-34-4b 对照）。BUG-BE-01 已由后端修复并实测验证（登录下发 `Set-Cookie: MT_SID`）。前端按 dev P-43 契约把 `resolveMenuPath()` 改为「以 `path` 是否以 `/` 开头」判定，`PAGE_PATHS` 降级为旧后端兜底。文档勘误落笔：`ui-spec` §1.4/§6.6 图标（补 `Goods`/`Collection` + 校正 4 处）、§7.1 新增 `v-hasPerm` 适用范围强制约束。新增 §4.5 path 规范对齐、§4.6 勘误清单、§4.7 复跑方法、§4.8 P-15 留痕 | dev-ui |
