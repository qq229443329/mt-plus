# 用户故事与验收标准（G1）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-us-v1.0 |
| 阶段 | G1 需求 |
| 版本 | v1.0（待冻结） |
| 日期 | 2026-12-09 |
| 主责 | product |
| 关联文档 | [`./prd.md`](./prd.md)（功能编号 F-xx 与错误码）、[`./permission-model.md`](./permission-model.md)（权限与数据范围口径）、[`./data-dictionary.md`](./data-dictionary.md)（字段与初始化数据） |

> 每条验收标准都写成可直接落自动化用例的形式：给出前置数据、动作、可断言的响应（HTTP 状态 + 业务 `code` + 数据断言）。
> 禁止使用无法验证的主观措辞；界面文案一律引用 [`./prd.md`](./prd.md) §12 错误码表。

---

## 0. 测试数据基线（所有验收标准默认引用此基线）

| 对象 | 取值 |
|---|---|
| 平台租户 | `tenant_id=0`、`tenant_code=platform`、`status=0` |
| 超级管理员 | `user_id=1`、`username=admin`、`tenant_id=0`、角色 `super_admin` |
| 租户 A | `tenant_id=1`、`tenant_code=tenantA`、`tenant_name=租户A`、`status=0` |
| 租户 B | `tenant_id=2`、`tenant_code=tenantB`、`tenant_name=租户B`、`status=0` |
| 租户 A 部门 | 总部 `1001`（`parent_id=0`）→ 研发部 `1002` → 前端组 `1003`；市场部 `1004`（`parent_id=1001`） |
| 租户 A 用户 | `a_admin`（租户管理员，`dept_id=1001`，角色 `tenant_admin`，`data_scope=1`）<br>`a_mgr`（`dept_id=1004`，角色数据范围 `3` 本部门）<br>`a_dev`（`dept_id=1003`，角色数据范围 `5` 仅本人）<br>`a_other`（`dept_id=1003`，角色数据范围 `5` 仅本人） |
| 租户 B 用户 | `b_admin`（租户管理员，`user_id=201`） |
| 业务示例 | `demo_product` 商品表（F-63），`data_scope` 生效对象 |
| 会话参数 | `session.timeout.seconds=1800`、`login.fail.max=5`、`login.lock.minutes=10`、`session.max.concurrent=5` |

---

## 1. 租户模块

### US-01 平台管理员查看租户列表

**作为** 平台管理员，**我要** 按编码/名称/状态分页查看所有租户，**以便** 掌握平台内租户全貌并进入指定租户运维。

- 关联功能：F-01 ｜ 权限码：`system:tenant:list`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-01-1 | 正常流 | `admin` 已用 `tenantCode=platform` 登录 | GET 租户列表（`pageNum=1&pageSize=10`） | HTTP 200，`code="00000"`，`data.total≥2`，首行为平台租户（`tenantId=0`），每条含 `tenantCode`/`tenantName`/`status`/`userCount` |
| AC-01-2 | 正常流 | 同上 | GET 租户列表（`tenantName=租户A`） | 返回 1 条，`tenantCode="tenantA"` |
| AC-01-3 | 异常流 | `a_admin`（`tenant_id=1`）已登录 | GET 租户列表 | HTTP 403，`code="A0301"`，`msg="您没有该操作的权限"`，`data=null` |
| AC-01-4 | 异常流 | `admin` 已登录 | GET 租户列表（`pageSize=101`） | HTTP 400，`code="A0210"`，`data=null` |

### US-02 新增租户并自动生成菜单副本与默认角色（含租户编码冲突）

**作为** 平台管理员，**我要** 创建一个新租户并自动获得可用的菜单与默认角色，**以便** 新租户开箱即可配置用户与权限。

- 关联功能：F-02、F-61 ｜ 权限码：`system:tenant:add`
- **覆盖异常**：重复租户编码冲突、请求体伪造 `tenantId`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-02-1 | 正常流 | `admin` 在平台上下文 | 新增租户 `{tenantCode:"tenantC", tenantName:"租户C", status:"0"}` | HTTP 200，`code="00000"`；`sys_tenant` 新增 1 行（`del_flag=0`）；`sys_menu` 新增 **63** 行且 `tenant_id=新租户ID`；`sys_role` 新增 3 行（`role_key` 分别为 `tenant_admin`/`tenant_user`/`auditor`）；新租户 `sys_role_menu` 行数 = **65**（55+4+6） |
| AC-02-2 | 异常流（编码冲突） | 已存在 `tenant_code=tenantA` | 新增租户 `{tenantCode:"tenantA", tenantName:"另一个A"}` | HTTP 409，`code="A0201"`，`msg="租户编码已存在，请更换后重试"`；`sys_tenant` 行数不变 |
| AC-02-3 | 异常流（名称冲突） | 已存在 `tenant_name=租户A` | 新增租户 `{tenantCode:"tenantX", tenantName:"租户A"}` | HTTP 409，`code="A0201"`，`msg="租户名称已存在，请更换后重试"` |
| AC-02-4 | 异常流（伪造租户） | `admin` 已登录 | 新增租户请求体额外携带 `"tenantId":2` | HTTP 400，`code="A0220"`，`msg="请求包含非法的租户标识"`；`sys_tenant` 无新增行 |
| AC-02-5 | 异常流（事务回滚） | 模拟菜单副本复制阶段抛数据库异常 | 新增租户 `{tenantCode:"tenantD", tenantName:"租户D"}` | HTTP 500，`code="A0101"`；`sys_tenant` 无 `tenant_code=tenantD` 的行（整体回滚） |

### US-03 停用租户

**作为** 平台管理员，**我要** 停用某个租户，**以便** 立即阻断该租户全部访问而保留数据。

- 关联功能：F-04 ｜ 权限码：`system:tenant:status`
- **覆盖异常**：平台租户保护

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-03-1 | 正常流 | 租户 A `status=0` | `admin` 停用租户 A | HTTP 200，`code="00000"`；`sys_tenant(tenant_id=1).status=1`；`sys_oper_log` 新增 1 条 `business_type=5` |
| AC-03-2 | 正常流（幂等边界） | 租户 A `status=1` | 再次停用租户 A | HTTP 409，`code="A0202"`，`msg="当前状态不允许该操作：租户已是该状态"` |
| AC-03-3 | 异常流 | 平台租户 `tenant_id=0` | `admin` 停用平台租户 | HTTP 403，`code="A0305"`，`msg="内置数据不允许该操作"`；平台租户 `status` 仍为 `0` |
| AC-03-4 | 异常流 | 租户 A 不存在（`tenant_id=999`） | 停用该租户 | HTTP 404，`code="A0203"`，`msg="数据不存在或已被删除"` |

### US-04 删除租户前必须停用且无用户

**作为** 平台管理员，**我要** 在删除租户时被强约束（必须先停用且无用户），**以便** 避免误删造成业务中断。

- 关联功能：F-05 ｜ 权限码：`system:tenant:remove`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-04-1 | 正常流 | 租户 C `status=1` 且 `del_flag=0` 用户数为 0 | 删除租户 C | HTTP 200；`sys_tenant(tenant_id=C).del_flag=2`；`sys_oper_log` 新增 `business_type=3` |
| AC-04-2 | 异常流 | 租户 A `status=0` | 删除租户 A | HTTP 409，`code="A0202"`，`msg="当前状态不允许该操作：请先停用租户"`；`del_flag` 仍为 `0` |
| AC-04-3 | 异常流 | 租户 A `status=1` 且存在 1 个 `del_flag=0` 用户 | 删除租户 A | HTTP 409，`code="A0204"`，`msg` 含"该租户下仍有用户"；`del_flag` 仍为 `0` |

---

## 2. 认证与会话

### US-05 使用租户编码+账号+密码+验证码登录

**作为** 任意用户，**我要** 通过租户编码、账号、密码与图形验证码登录，**以便** 在共享库形态下安全地进入自己所属的租户。

- 关联功能：F-09、F-10 ｜ 权限码：无（任何访客可访问）
- **覆盖异常**：密码错误、租户不存在、账号停用

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-05-1 | 正常流 | `a_admin` 存在、`status=0`，租户 A 启用 | 用 `tenantCode=tenantA` + 正确账号密码 + 有效验证码登录 | HTTP 200，`code="00000"`；`data.sessionId` 非空；Redis 存在键 `mt:session:1:{sessionId}`；`sys_user(a_admin).login_time` 已更新；`sys_login_log` 新增 1 条 `status=0`；响应体不含 `password` 字段 |
| AC-05-2 | 异常流（密码错误） | 同上 | 密码改为错误值登录 | HTTP 400，`code="A0233"`，`msg="账号或密码错误"`；未创建任何 Redis 会话键；`sys_login_log` 新增 1 条 `status=1` 且 `msg` 含 `A0233` |
| AC-05-3 | 异常流（租户不存在） | `tenant_code=notexist` 不存在 | 用 `tenantCode=notexist` 登录 | HTTP 400，`code="A0233"`，`msg="账号或密码错误"`（与密码错误同码同文案，不暴露租户是否存在）；`sys_login_log` 新增 `tenant_id=0` 且 `msg` 含"租户未识别" |
| AC-05-4 | 异常流（账号停用） | `a_dev.status=1` | 用 `a_dev` 正确密码登录 | HTTP 401，`code="A0236"`，`msg="账号已被停用，请联系管理员"`；未创建会话 |
| AC-05-5 | 异常流（必填缺失） | — | 登录请求缺少 `password` | HTTP 400，`code="A0200"`，`msg` 含"password" |

### US-06 图形验证码一次性校验

**作为** 任意用户，**我要** 通过一次性图形验证码登录，**以便** 降低暴力破解风险。

- 关联功能：F-09 ｜ **覆盖异常**：验证码重复使用、过期

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-06-1 | 正常流 | 调用 `/auth/captcha` 获得 `captchaKey` 与正确 `captchaCode` | 用该 key+code 登录 | HTTP 200，登录成功 |
| AC-06-2 | 异常流（重复使用） | 同一 `captchaKey` 已成功登录一次 | 用同一 `captchaKey`+原 `captchaCode` 再次登录 | HTTP 400，`code="A0234"`，`msg="验证码错误或已过期，请重新获取"` |
| AC-06-3 | 异常流（过期） | 验证码生成后等待 121 秒 | 用该 `captchaKey` 登录 | HTTP 400，`code="A0234"` |
| AC-06-4 | 正常流（大小写） | 验证码服务端值为 `AB3D` | 提交 `captchaCode="ab3d"` | HTTP 200，登录成功 |

### US-07 会话过期后必须重新登录

**作为** 系统，**我要** 让会话在 30 分钟无操作后失效，**以便** 降低会话被长期盗用的风险。

- 关联功能：F-11 ｜ **覆盖异常**：会话过期、未登录

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-07-1 | 正常流 | 用户已登录，会话 TTL 为 1800s | 间隔 1700s 后发起一次业务请求 | HTTP 200；该会话 TTL 被重置为 1800s（`TTL` 返回值 > 1790） |
| AC-07-2 | 异常流（过期） | 会话键已被 Redis 过期删除 | 用该 `sessionId` 请求用户列表 | HTTP 401，`code="A0230"`，`msg="登录状态已失效，请重新登录"`；前端清空本地用户态与路由并跳转 `/login` |
| AC-07-3 | 异常流（未登录） | 无任何会话标识 | 直接请求用户列表 | HTTP 401，`code="A0230"`；响应体不含业务数据 |

### US-08 并发登录与强制下线

**作为** 平台/租户管理员，**我要** 限制同账号活跃会话数并强制下线指定会话，**以便** 控制账号被多人同时使用的风险。

- 关联功能：F-13、F-14 ｜ 权限码：`monitor:session:list`、`monitor:session:forceLogout`
- **覆盖异常**：并发登录顶下线、跨租户强制下线、下线自己

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-08-1 | 正常流（并发登录） | `a_dev` 已有 5 个活跃会话（`session.max.concurrent=5`） | 第 6 次登录成功 | HTTP 200；`a_dev` 活跃会话数仍为 5；最早的会话键已不存在；用最早会话请求返回 HTTP 401，`code="A0232"`，`msg="您的账号已在其他位置登录，当前会话已下线"` |
| AC-08-2 | 正常流（强制下线） | `a_dev` 有活跃会话 `S1`，`a_admin` 已登录 | `a_admin` 调用强制下线 `S1` | HTTP 200；Redis 中 `S1` 键不存在；`S1` 下次请求返回 HTTP 401，`code="A0232"`；`sys_oper_log` 新增 `business_type=6` |
| AC-08-3 | 异常流（跨租户） | `b_admin` 在租户 B 有活跃会话 `SB` | `a_admin`（`tenant_id=1`）强制下线 `SB` | HTTP 403，`code="A0302"`，`msg="无权访问其他租户的数据"`；`SB` 仍存在 |
| AC-08-4 | 异常流（下线自己） | `a_admin` 使用会话 `SA` | 强制下线 `SA` | HTTP 409，`code="A0202"`；`SA` 仍可用（后续请求 200） |
| AC-08-5 | 异常流（会话不存在） | 会话 `S_NOT_EXIST` 不存在 | 强制下线该会话 | HTTP 404，`code="A0203"`，`msg="数据不存在或已被删除"` |

### US-09 登录失败锁定

**作为** 系统，**我要** 在连续登录失败后锁定账号，**以便** 抵御密码暴力破解。

- 关联功能：F-15 ｜ **覆盖异常**：达到阈值锁定、锁定期间正确密码也被拒

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-09-1 | 正常流 | `a_dev` 连续 4 次密码错误 | 第 5 次使用正确密码登录 | HTTP 200，登录成功；失败计数键被清除 |
| AC-09-2 | 异常流（锁定） | `a_dev` 连续 5 次密码错误 | 第 6 次使用正确密码登录 | HTTP 423，`code="A0235"`，`msg` 匹配正则 `登录失败次数过多，账号已锁定，请 \d+ 分钟后重试` |
| AC-09-3 | 正常流（自动解锁） | 锁定已持续 11 分钟 | 使用正确密码登录 | HTTP 200；失败计数为 0 |
| AC-09-4 | 正常流（成功清零） | 失败 4 次后成功登录一次 | 再次密码错误 1 次 | 失败计数为 1（未直接锁定） |
| AC-09-5 | 异常流（不计数） | `tenant_code=notexist` 不存在 | 连续 10 次用该租户编码登录 | 每次均返回 HTTP 400 `A0233`；不存在登录失败计数键（不会被刷成锁定） |

### US-10 登出

**作为** 已登录用户，**我要** 主动登出，**以便** 在公用设备上结束会话。

- 关联功能：F-12

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-10-1 | 正常流 | 用户已登录，会话 `S1` 存在 | 调用登出 | HTTP 200；Redis 中 `S1` 键不存在；用 `S1` 再请求返回 HTTP 401 `A0230` |
| AC-10-2 | 异常流（幂等） | `S1` 已登出 | 用 `S1` 再次调用登出 | HTTP 200，`code="00000"`（不报错） |

---

## 3. 组织模块

### US-11 维护部门树

**作为** 租户管理员，**我要** 维护本租户的部门树，**以便** 用部门承载数据权限范围。

- 关联功能：F-18、F-19 ｜ 权限码：`system:dept:list`、`system:dept:add`、`system:dept:edit`
- **覆盖异常**：同级重名、父子成环

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-11-1 | 正常流 | 租户 A 已有总部 `1001`→研发部 `1002` | 在研发部下新增"测试组" | HTTP 200；新部门 `parent_id=1002`，`ancestors="0,1001,1002"`；`sys_oper_log` 新增 `business_type=1` |
| AC-11-2 | 异常流（同级重名） | 总部下已有"研发部" | 在总部下新增"研发部" | HTTP 409，`code="A0201"`，`msg="同级部门名称已存在，请更换后重试"` |
| AC-11-3 | 异常流（成环） | 研发部 `1002`、前端组 `1003`（`parent_id=1002`） | 编辑研发部，`parentId=1003` | HTTP 400，`code="A0200"`；研发部 `parent_id` 仍为 `1001` |
| AC-11-4 | 正常流（祖先链重算） | 前端组 `1003`（`ancestors="0,1001,1002"`） | 把前端组移到市场部 `1004` 下 | HTTP 200；前端组 `ancestors="0,1001,1004"` |
| AC-11-5 | 正常流（空态） | 新租户 C 无任何部门 | GET 部门树 | HTTP 200，`data=[]`；前端展示文案"暂无部门数据，请先新增部门" |

### US-12 删除部门前校验占用

**作为** 租户管理员，**我要** 在删除部门时被校验子部门与用户占用，**以便** 避免产生孤儿数据。

- 关联功能：F-20 ｜ 权限码：`system:dept:remove`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-12-1 | 正常流 | 前端组 `1003` 无子部门且无用户 | 删除前端组 | HTTP 200；`sys_dept(1003).del_flag=2`；`sys_oper_log` 新增 `business_type=3` |
| AC-12-2 | 异常流（有子部门） | 研发部 `1002` 下有前端组 `1003` | 删除研发部 | HTTP 409，`code="A0204"`，`msg` 含"该部门下存在子部门"；`del_flag` 仍为 `0` |
| AC-12-3 | 异常流（有用户） | 市场部 `1004` 下有 `a_mgr` | 删除市场部 | HTTP 409，`code="A0204"`，`msg` 含"该部门下存在用户"；`del_flag` 仍为 `0` |

---

## 4. 用户模块

### US-13 按数据范围查看用户列表

**作为** 拥有数据范围的角色用户，**我要** 只看到权限范围内的用户，**以便** 不越界查看同事数据。

- 关联功能：F-21、F-42、F-44 ｜ 权限码：`system:user:list`
- **覆盖异常**：数据范围外数据不可见

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-13-1 | 正常流 | `a_admin`（`data_scope=1`）登录租户 A | GET 用户列表 | HTTP 200；返回租户 A 全部 `del_flag=0` 用户；**不含** `b_admin`；`total` 等于租户 A 用户数 |
| AC-13-2 | 正常流 | `a_mgr`（`data_scope=3` 本部门=市场部 `1004`）登录 | GET 用户列表 | HTTP 200；返回结果的 `deptId` 全部等于 `1004` |
| AC-13-3 | 异常流（范围外不可见） | `a_dev`（`data_scope=5` 仅本人）登录 | GET 用户列表 | HTTP 200；返回结果中每条 `userId` 均等于 `a_dev` 的 `userId`（不含 `a_other`、不含 `a_admin`）；响应无任何提示性错误 |
| AC-13-4 | 异常流（跨租户不可见） | `a_admin` 登录 | GET 用户列表（不带任何过滤） | 返回结果中不存在 `tenantId=2` 的任何记录 |

### US-14 新增用户（含重复用户名冲突）

**作为** 租户管理员，**我要** 在租户内新增用户并设置初始密码、部门与角色，**以便** 让新同事能登录并按权限工作。

- 关联功能：F-22 ｜ 权限码：`system:user:add`
- **覆盖异常**：重复用户名冲突、跨租户同名允许、密码复杂度

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-14-1 | 正常流 | `a_admin` 登录租户 A | 新增 `{username:"alice", nickname:"Alice", password:"Passw0rd", deptId:1002, roleIds:[<租户A普通用户角色>]}` | HTTP 200；`sys_user` 新增 1 行且 `tenant_id=1`；`password` 为 BCrypt（以 `$2a$` 开头）；`sys_user_role` 新增 1 行；响应体不含 `password` |
| AC-14-2 | 异常流（同租户重复） | 租户 A 已存在 `username=alice`（`del_flag=0`） | 再次新增 `alice` | HTTP 409，`code="A0201"`，`msg="该账号已存在，请更换后重试"`；`sys_user` 行数不变 |
| AC-14-3 | 正常流（跨租户同名） | 租户 A 已有 `alice` | 在租户 B 新增 `alice` | HTTP 200；`sys_user` 新增 1 行且 `tenant_id=2` |
| AC-14-4 | 正常流（逻辑删除后可重建） | 租户 A 的 `alice` 已 `del_flag=2` | 在租户 A 新增 `alice` | HTTP 200；存在 2 行 `username=alice`，其中 `del_flag=0` 的恰好 1 行 |
| AC-14-5 | 异常流（密码复杂度） | `a_admin` 登录 | 新增用户 `{password:"abcdefgh"}`（无数字） | HTTP 400，`code="A0400"`，`msg="密码需为 8-20 位且同时包含字母和数字"`；`sys_user` 无新增行 |
| AC-14-6 | 异常流（跨租户角色） | `a_admin` 登录租户 A | 新增用户 `roleIds=[<租户B的角色ID>]` | HTTP 403，`code="A0302"`，`msg="无权访问其他租户的数据"`；`sys_user` 无新增行 |

### US-15 停用用户后其会话立即失效

**作为** 租户管理员，**我要** 停用用户后立即让其所有会话失效，**以便** 在离职或异常时快速止损。

- 关联功能：F-24 ｜ 权限码：`system:user:status`
- **覆盖异常**：停用后旧会话、停用后登录、内置账号保护、停用自己

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-15-1 | 正常流 | `a_dev` 有 2 个活跃会话 | `a_admin` 停用 `a_dev` | HTTP 200；`sys_user(a_dev).status=1`；Redis 中 `a_dev` 的 2 个会话键均不存在；`sys_oper_log` 新增 `business_type=5` |
| AC-15-2 | 异常流（旧会话） | `a_dev` 已被停用 | 用其旧 `sessionId` 请求用户列表 | HTTP 401，`code="A0236"`，`msg="账号已被停用，请联系管理员"` |
| AC-15-3 | 异常流（重新登录） | `a_dev` 已被停用 | 用正确密码登录 | HTTP 401，`code="A0236"`；未创建会话 |
| AC-15-4 | 异常流（内置账号） | `admin` 账号 | 停用 `admin` | HTTP 403，`code="A0305"`，`msg="内置数据不允许该操作"`；`admin.status` 仍为 `0` |
| AC-15-5 | 异常流（停用自己） | `a_admin` 已登录 | 停用自己 | HTTP 409，`code="A0202"`；`a_admin.status` 仍为 `0` |

### US-16 重置用户密码

**作为** 租户管理员，**我要** 为用户重置密码并强制其重新登录，**以便** 在用户忘记密码时恢复访问且不保留旧会话。

- 关联功能：F-25 ｜ 权限码：`system:user:resetPwd`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-16-1 | 正常流 | `a_dev` 有活跃会话 | `a_admin` 重置 `a_dev` 密码为 `NewPass1` | HTTP 200；`a_dev` 全部会话键不存在；`sys_oper_log` 新增 `business_type=2` 且 `oper_param` 中密码字段为 `***` |
| AC-16-2 | 正常流（生效） | 密码已重置 | `a_dev` 用旧密码登录 | HTTP 400，`code="A0233"`；用 `NewPass1` 登录 | HTTP 200 |
| AC-16-3 | 异常流（复杂度） | `a_admin` 已登录 | 重置为 `12345678` | HTTP 400，`code="A0400"`；`a_dev` 密码未变（旧密码仍可登录） |
| AC-16-4 | 异常流（内置账号） | `admin` 账号 | 重置 `admin` 密码 | HTTP 403，`code="A0305"` |

### US-17 为用户分配多角色

**作为** 租户管理员，**我要** 给用户绑定多个角色，**以便** 一个用户可同时承担多种职责。

- 关联功能：F-26 ｜ 权限码：`system:user:assignRole`
- **覆盖异常**：跨租户角色、清空角色后无权限

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-17-1 | 正常流 | `a_dev` 当前仅绑定"普通用户"角色 | 提交 `roleIds=[普通用户, 审计员]` | HTTP 200；`sys_user_role` 中 `a_dev` 的 `del_flag=0` 行数为 2；`sys_oper_log` 新增 `business_type=4` |
| AC-17-2 | 异常流（跨租户） | `a_admin` 登录租户 A | 提交 `roleIds` 含租户 B 的角色 ID | HTTP 403，`code="A0302"`；`sys_user_role` 中 `a_dev` 绑定未变化 |
| AC-17-3 | 异常流（清空角色） | `a_dev` 已登录且有菜单权限 | 提交 `roleIds=[]` | HTTP 200；`a_dev` 的 `sys_user_role` 有效行为 0；`a_dev` 立即（≤5 秒）请求原有权接口返回 HTTP 403 `A0301`；`/auth/routers` 返回 `data=[]` |
| AC-17-4 | 正常流（即时生效） | `a_dev` 无 `system:user:list` 权限且已登录 | 分配含该权限的角色后立即请求用户列表 | HTTP 200（无需重新登录，≤5 秒内生效） |

### US-18 角色 CRUD 与标识唯一

**作为** 租户管理员，**我要** 维护本租户角色，**以便** 按岗位划分权限集合。

- 关联功能：F-29、F-30、F-31、F-35 ｜ 权限码：`system:role:*`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-18-1 | 正常流 | `a_admin` 登录租户 A | 新增角色 `{roleName:"运营", roleKey:"ops", roleSort:3, status:"0"}` | HTTP 200；`sys_role` 新增 1 行 `tenant_id=1`、`data_scope=5`、`del_flag=0` |
| AC-18-2 | 异常流（标识重复） | 租户 A 已存在 `role_key=ops` | 再新增 `roleKey=ops` | HTTP 409，`code="A0201"`，`msg="角色标识已存在，请更换后重试"` |
| AC-18-3 | 异常流（保留标识） | 租户 A 上下文 | 新增 `roleKey=super_admin` | HTTP 400，`code="A0200"`；`sys_role` 无新增行 |
| AC-18-4 | 正常流（停用） | 角色"运营"`status=0` 且已授权菜单 | 停用该角色 | HTTP 200；绑定该角色的用户下次请求时 `/auth/perms` 不含该角色带来的权限码 |
| AC-18-5 | 异常流（内置角色） | `super_admin` 角色 | 停用 / 编辑 `roleKey` / 删除 | HTTP 403，`code="A0305"`；角色数据未变化 |

### US-19 角色被删除后用户权限立即回收

**作为** 租户管理员，**我要** 删除角色时立即回收绑定用户的权限，**以便** 权限不会因角色删除而残留。

- 关联功能：F-32 ｜ 权限码：`system:role:remove`
- **覆盖异常**：角色被删除后用户权限回收

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-19-1 | 正常流 | 角色"运营"（`role_id=501`）已分配给 `a_dev`，且"运营"是 `a_dev` 获得 `system:user:list` 的唯一来源 | `a_admin` 删除"运营" | HTTP 200；`sys_role(501).del_flag=2`；`sys_user_role` 中 `role_id=501` 的行 `del_flag=2`；`sys_role_menu` 中 `role_id=501` 的行 `del_flag=2`；`sys_oper_log` 新增 `business_type=3` |
| AC-19-2 | 异常流（权限回收） | 删除完成 ≤5 秒 | `a_dev`（未重新登录）请求用户列表 | HTTP 403，`code="A0301"`，`msg="您没有该操作的权限"` |
| AC-19-3 | 异常流（菜单回收） | 同上 | `a_dev` 请求 `/auth/routers` | HTTP 200；返回树中不含"运营"角色原授权的菜单节点 |
| AC-19-4 | 异常流（关联失效） | 角色已删除 | 尝试给 `a_dev` 再次分配 `roleId=501` | HTTP 404，`code="A0203"`；`sys_user_role` 无新增有效行 |

### US-20 为角色分配菜单与按钮

**作为** 租户管理员，**我要** 给角色勾选菜单与按钮，**以便** 控制该角色可见的页面与可点的操作。

- 关联功能：F-33 ｜ 权限码：`system:role:assignMenu`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-20-1 | 正常流 | 角色"运营"（`role_id=501`） | 提交 `menuIds=[1200]`（用户管理菜单，不含按钮） | HTTP 200；`sys_role_menu` 保存 `1200` **并自动补齐祖先 `1000`**；`sys_oper_log` 新增 `business_type=4` |
| AC-20-2 | 异常流（跨租户菜单） | `a_admin` 登录租户 A | 提交 `menuIds` 含租户 B 的菜单 ID | HTTP 403，`code="A0302"`；`sys_role_menu` 未变化 |
| AC-20-3 | 正常流（权限码生效） | 已授权 `[1200, 1201]`，绑定用户 `a_dev` 已登录 | `a_dev` 请求 `/auth/perms` | 数组包含 `system:user:list`、`system:user:query`；**不包含** `system:user:add` |
| AC-20-4 | 正常流（清空） | 同上角色 | 提交 `menuIds=[]` | HTTP 200；`sys_role_menu` 该角色有效行为 0；`a_dev` 的 `/auth/routers` 返回 `data=[]` |

### US-21 设置角色数据范围

**作为** 租户管理员，**我要** 为角色设置 5 类数据范围，**以便** 按岗位控制可见数据粒度。

- 关联功能：F-34 ｜ 权限码：`system:role:dataScope`
- **覆盖异常**：自定义部门为空、枚举非法、切换范围后清理

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-21-1 | 正常流（本部门及以下） | 角色"运营"`data_scope` 待设 | 设置 `dataScope=4`，用户 `a_mgr`（部门 `1004`）绑定该角色 | HTTP 200；`a_mgr` 查询商品列表时仅返回 `dept_id ∈ {1004, 1004 的子孙}` 的数据 |
| AC-21-2 | 正常流（自定义部门） | 同上 | 设置 `dataScope=2, deptIds=[1002,1004]` | HTTP 200；`sys_role_dept` 中该角色有 2 行 |
| AC-21-3 | 异常流（自定义部门为空） | 同上 | 设置 `dataScope=2, deptIds=[]` | HTTP 400，`code="A0200"`，`msg="选择\"自定义部门\"时必须至少选择一个部门"`；`data_scope` 未变化 |
| AC-21-4 | 异常流（枚举非法） | 同上 | 设置 `dataScope=6` | HTTP 400，`code="A0200"`，`msg="数据范围取值非法，仅支持 1–5"` |
| AC-21-5 | 正常流（切换后清理） | 角色原 `data_scope=2` 且有 2 条 `sys_role_dept` | 改为 `dataScope=3` | HTTP 200；`sys_role_dept` 中该角色有效行为 0 |

---

## 5. 菜单与按钮权限

### US-22 维护菜单树与权限码

**作为** 租户管理员，**我要** 维护本租户的菜单与按钮并定义权限码，**以便** 新增业务功能时能纳入权限体系。

- 关联功能：F-36、F-37、F-38、F-39 ｜ 权限码：`system:menu:*`
- **覆盖异常**：权限码重复、格式非法、有子节点删除

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-22-1 | 正常流 | `a_admin` 登录租户 A，已存在菜单 `1200` | 新增按钮节点 `{parentId:1200, menuName:"用户导出", menuType:"F", perms:"system:user:export"}` | HTTP 200；`sys_menu` 新增 1 行 `tenant_id=1`、`menu_type="F"`、`path`/`component` 为空 |
| AC-22-2 | 异常流（权限码重复） | 已存在 `perms="system:user:add"` | 新增另一按钮使用相同 `perms` | HTTP 409，`code="A0201"`，`msg="权限码已存在"` |
| AC-22-3 | 异常流（格式非法） | — | 新增按钮 `perms="userAdd"` | HTTP 400，`code="A0200"`，`msg="权限码格式需为 模块:对象:动作"` |
| AC-22-4 | 异常流（有子节点） | 菜单 `1200` 下有 7 个按钮节点 | 删除 `1200` | HTTP 409，`code="A0204"`，`msg` 含"该菜单下存在子节点"；`del_flag` 仍为 `0` |
| AC-22-5 | 正常流（同步清理授权） | 按钮节点 `1208` 已被角色 `501` 引用 | 删除 `1208` | HTTP 200；`sys_role_menu` 中 `menu_id=1208` 的行 `del_flag=2` |

### US-23 登录后按授权菜单生成动态路由

**作为** 已登录用户，**我要** 只看到被授权的菜单并能正常进入页面，**以便** 界面与权限一致。

- 关联功能：F-40、F-54

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-23-1 | 正常流 | 用户被授权 `1000`（系统管理）+ `1200`（用户管理）+ `1201~1207` 按钮 | GET `/auth/routers` | HTTP 200；返回树含 `1000` 且其 children 含 `1200`；**返回结果中不存在任何 `menuType="F"` 节点** |
| AC-23-2 | 正常流（权限码集合） | 同上 | GET `/auth/perms` | HTTP 200；数组长度为 8，包含 `system:user:list` 及 `1201~1207` 对应的 7 个按钮码 |
| AC-23-3 | 异常流（无授权） | 用户所有角色均未授权任何菜单 | GET `/auth/routers` | HTTP 200，`data=[]`；前端展示文案"当前账号未分配任何菜单权限，请联系管理员" |
| AC-23-4 | 正常流（超管全集） | `admin`（`super_admin`）登录 | GET `/auth/perms` | HTTP 200；数组包含全部 **60** 个权限码（[`./permission-model.md`](./permission-model.md) §3.3+§3.4） |
| AC-23-5 | 正常流（隐藏菜单） | 菜单 `1800`（个人中心）`visible=1` | GET `/auth/routers` | 返回结果**包含** `1800`（可路由），前端侧边栏不渲染该项 |

### US-24 越权按钮不可见且接口必须拒绝

**作为** 系统，**我要** 让无权限的按钮既不可见也无法通过接口调用，**以便** 前端隐藏不等于安全边界。

- 关联功能：F-41、F-56 ｜ 权限码：`system:user:add`
- **覆盖异常**：越权按钮不可见且接口拒绝

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-24-1 | 正常流 | `a_admin` 拥有 `system:user:add` | 打开用户管理页 | 页面中存在"新增"按钮节点（`querySelector('[data-perm="system:user:add"]')` 非空），可点击 |
| AC-24-2 | 异常流（不可见） | `a_dev` 无 `system:user:add` | 打开用户管理页 | `document.querySelector('[data-perm="system:user:add"]')` 返回 `null`（DOM 被移除，不是 `display:none`） |
| AC-24-3 | 异常流（接口拒绝） | `a_dev` 无 `system:user:add` | 绕过前端直接 POST `/system/user` 新增用户 | HTTP 403，`code="A0301"`，`msg="您没有该操作的权限"`；`sys_user` 行数不变 |
| AC-24-4 | 正常流（有权限通过） | `a_admin` 有 `system:user:add` | 直接 POST 新增合法用户 | HTTP 200；`sys_user` 新增 1 行 |

---

## 6. 数据权限

### US-25 数据范围外的数据不可见

**作为** 拥有数据范围的角色用户，**我要** 只看到范围内业务数据，**以便** 避免越界查看他人数据。

- 关联功能：F-42、F-43 ｜ 覆盖异常：数据范围外数据不可见

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-25-1 | 正常流（列表静默过滤） | `a_dev`（`data_scope=5`）创建商品 `P1`；`a_other`（同部门，`data_scope=5`）创建 `P2` | `a_dev` GET 商品列表 | HTTP 200；`data.list` 仅含 `P1`，`total=1`；**不返回任何错误提示** |
| AC-25-2 | 异常流（详情越权） | 同上 | `a_dev` GET 商品详情 `P2` | HTTP 403，`code="A0304"`，`msg="该数据不在您的数据权限范围内"`；响应体不含 `P2` 的业务字段 |
| AC-25-3 | 异常流（写越权） | 同上 | `a_dev` PUT 修改 `P2` 名称 | HTTP 403，`code="A0304"`；`P2` 数据未变化（DB 断言） |
| AC-25-4 | 异常流（删除越权） | 同上 | `a_dev` DELETE `P2` | HTTP 403，`code="A0304"`；`P2` 的 `del_flag` 仍为 `0` |
| AC-25-5 | 正常流（本部门） | `a_mgr`（`data_scope=3`，部门 `1004`） | GET 商品列表 | HTTP 200；返回数据 `dept_id` 全部等于 `1004` |

### US-26 多角色数据范围取并集

**作为** 多角色用户，**我要** 看到所有角色数据范围的并集，**以便** 一份账号能覆盖多项职责。

- 关联功能：F-44 ｜ 覆盖异常：全部数据短路、角色停用后范围收缩、无角色为空

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-26-1 | 正常流（并集） | 用户 `U` 有角色 `R1`（`data_scope=3`，部门 `1004`）与 `R2`（`data_scope=2`，自定义部门 `[1002]`） | `U` GET 商品列表 | HTTP 200；返回数据 `dept_id ∈ {1002, 1004}`（并集，非交集） |
| AC-26-2 | 正常流（全部数据短路） | `U` 追加角色 `R3`（`data_scope=1`） | `U` GET 商品列表 | HTTP 200；返回本租户全部商品（不再受 `1002/1004` 限制） |
| AC-26-3 | 异常流（角色停用） | `U` 的 `R1` 被停用（`status=1`） | `U` GET 商品列表 | HTTP 200；返回数据不再包含 `dept_id=1004` 的记录 |
| AC-26-4 | 异常流（无角色） | `U` 全部角色被移除 | `U` GET 商品列表 | HTTP 200，`data.list=[]`、`total=0`（空集，**不是全部数据**） |

---

## 7. 多租户隔离与租户生命周期

### US-27 跨租户越权访问必须被拒绝（核心安全故事）

**作为** 平台方，**我要** 保证 A 租户的任何请求都无法读写 B 租户数据，**以便** 满足"越权拦截率 100%"的成功度量。

- 关联功能：F-45、F-42、G-05 ｜ 覆盖异常：跨租户越权访问
- 关联口径：[`./permission-model.md`](./permission-model.md) §6.1 步骤 6、§7.2

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-27-1 | 异常流（跨租户读） | `a_admin` 会话（`tenantId=1`），`b_admin` 的 `userId=201`（`tenant_id=2`） | `a_admin` GET 用户详情 `userId=201` | HTTP 403，`code="A0302"`，`msg="无权访问其他租户的数据"`；响应体不含 `b_admin` 的 `username`/`nickname`/`phone` 任何字段 |
| AC-27-2 | 异常流（跨租户写） | 同上 | `a_admin` PUT 修改 `userId=201` 的昵称 | HTTP 403，`code="A0302"`；`sys_user(201).nickname` 未变化（DB 断言） |
| AC-27-3 | 异常流（伪造租户字段） | `a_admin` 会话 | POST 新增用户，请求体携带 `"tenantId":2` | HTTP 400，`code="A0220"`；`sys_user` 中不存在 `tenant_id=2` 的新增行 |
| AC-27-4 | 异常流（伪造租户头） | `a_admin` 会话（`tenantId=1`） | 请求头携带 `X-Tenant-Id: 2` 调用用户列表 | HTTP 200，但返回数据全部为 `tenant_id=1`（请求头被忽略，Session 为准）；服务端产生 1 条 WARN 安全日志（内容含"租户头不一致"） |
| AC-27-5 | 异常流（内部调用伪造） | 无会话 | 仅带 `X-Tenant-Id: 2`（无 `X-Internal-Sign`）请求用户列表 | HTTP 401，`code="A0230"`；不返回任何数据 |
| AC-27-6 | 异常流（审计留痕） | 已发生 AC-27-1 的越权尝试 | 查询安全事件日志 | 存在 1 条记录，含请求路径、会话 `tenantId=1`、目标数据 ID `201`、错误码 `A0302` |

### US-28 租户被停用后已登录用户的行为

**作为** 平台管理员，**我要** 停用租户后其已登录用户立即无法使用系统，**以便** 应对欠费、违规等需要紧急关停的场景。

- 关联功能：F-04、F-11 ｜ 覆盖异常：租户被停用后已登录用户的行为
- 关联口径：[`./permission-model.md`](./permission-model.md) §6.1 步骤 3、§7.2

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-28-1 | 正常流 | `a_admin` 已登录（会话有效），租户 A `status=0` | 平台管理员停用租户 A | HTTP 200；`sys_tenant(1).status=1`；`a_admin` 的会话键**仍然存在**（不主动删除） |
| AC-28-2 | 异常流（业务接口被拦） | 租户 A 已停用，`a_admin` 会话仍存在 | `a_admin` 请求任意业务接口（如用户列表） | HTTP 403，`code="A0303"`，`msg="所属租户已被停用，请联系平台管理员"`；前端**不跳转登录页**，停留并提示 |
| AC-28-3 | 异常流（无法重新登录） | 租户 A 已停用 | 用 `tenantA` + 正确账号密码登录 | HTTP 403，`code="A0303"`；未创建新会话 |
| AC-28-4 | 正常流（允许登出） | 租户 A 已停用 | `a_admin` 调用登出 | HTTP 200；会话键被删除 |
| AC-28-5 | 正常流（恢复） | 租户 A 停用后又启用，`a_admin` 会话未过期 | `a_admin` 用原会话请求用户列表 | HTTP 200（会话恢复可用） |
| AC-28-6 | 正常流（平台管理员不受影响） | 租户 A 已停用 | `admin`（`tenant_id=0`）请求租户列表 | HTTP 200（平台租户不受其它租户停用影响） |

---

## 8. 多数据源

### US-29 读写分离对用户透明

**作为** 使用者，**我要** 在读写分离开启后感觉不到任何差异，**以便** 框架可在三种形态间切换而业务不改。

- 关联功能：F-46、F-48

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-29-1 | 正常流（写后读一致） | profile 开启读写分离 | 新增商品后**立即**在同一次请求链路内查询该商品详情 | HTTP 200 且返回刚写入的数据（`productName` 与写入值一致） |
| AC-29-2 | 正常流（结果一致） | 同一数据集，分别以"关闭读写分离"与"开启读写分离"启动 | 用相同查询条件 GET 商品列表 | 两次响应的 `total` 相同且 `list` 的元素 ID 顺序一致 |
| AC-29-3 | 异常流（从库故障） | 从库停止服务 | GET 商品列表 | HTTP 503，`code="A0110"`，`msg="服务暂不可用，请稍后重试"` |
| AC-29-4 | 正常流（写不受影响） | 从库停止服务 | POST 新增商品 | HTTP 200（写走主库） |

### US-30 模块多库对业务透明

**作为** 业务开发者/使用者，**我要** 让 demo 模块的数据存放在独立库且行为一致，**以便** 验证"模块多库"形态可用。

- 关联功能：F-47

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-30-1 | 正常流 | `demo` 模块配置独立库并已建表 | 访问商品管理页并执行增/删/改/查 | 4 类操作均 HTTP 200；数据落在独立库（DB 断言）；菜单可见 |
| AC-30-2 | 异常流（库未配置） | `demo` 模块独立库未配置 | GET 商品列表 | HTTP 503，`code="A0110"`；同时 GET 用户列表仍 HTTP 200（其它模块不受影响） |
| AC-30-3 | 异常流（隔离不退化） | 独立库形态，`a_admin` 会话 | 访问租户 B 的商品详情 | HTTP 403，`code="A0302"`（换库后租户隔离依然生效） |

### US-31 三种数据源形态可组合

**作为** 平台方，**我要** 三种形态可同时开启并跑通核心链路，**以便** 满足立项稿"3 种形态各自启动成功"的度量。

- 关联功能：F-48、F-49、F-60

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-31-1 | 正常流（启动） | 使用"共享+读写分离+模块独立库"profile | 启动后端 | 启动成功（进程存活、`/actuator/health` 为 `UP`）；启动日志无 `ERROR` |
| AC-31-2 | 正常流（全链路） | 同上 | 执行冒烟：登录 → 建租户 → 建用户 → 授权 → 菜单可见 → 数据范围生效 | 每一步 HTTP 200 且断言通过（冒烟记录留档） |
| AC-31-3 | 异常流（越权仍拦截） | 同上 | 执行跨租户越权用例集 | 100% 返回 HTTP 403 `A0302`，且响应无对方业务字段 |
| AC-31-4 | 异常流（上下文清理） | 同上 | 连续并发 100 次跨租户请求（A/B 交替） | 无任何一次返回对方租户数据；无线程串租户记录 |

---

## 9. 审计

### US-32 登录日志可追溯

**作为** 审计员，**我要** 查询登录日志，**以便** 追溯异常登录行为。

- 关联功能：F-50、F-52 ｜ 权限码：`monitor:loginlog:list`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-32-1 | 正常流 | 发生 1 次成功登录 | 查询登录日志 | 新增 1 条：`status=0`、`tenant_id=1`、`username` 正确、`ipaddr`/`browser`/`os` 非空、`login_time` 为服务端时间 |
| AC-32-2 | 正常流（失败记录） | 发生 1 次密码错误 | 查询登录日志 | 新增 1 条 `status=1`，`msg` 含 `A0233` |
| AC-32-3 | 异常流（租户隔离） | 租户 A 与 B 均有登录记录 | `a_admin` 查询登录日志 | 返回记录 `tenant_id` 全部为 `1`，不含 `tenant_id=2` |
| AC-32-4 | 异常流（降级） | 模拟日志表写入异常 | 执行登录 | 登录仍返回 HTTP 200；服务端存在 1 条 ERROR 日志（不阻塞登录） |
| AC-32-5 | 异常流（时间跨度） | — | 查询时间跨度 91 天 | HTTP 400，`code="A0200"`，`msg` 含时间跨度提示 |

### US-33 操作日志可追溯

**作为** 审计员，**我要** 查询操作日志，**以便** 追溯谁在何时改了什么。

- 关联功能：F-51、F-52 ｜ 权限码：`monitor:operlog:list`

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-33-1 | 正常流 | `a_admin` 新增 1 个用户 | 查询操作日志 | 新增 1 条：`title="用户管理"`、`business_type=1`、`oper_name="a_admin"`、`status=0`、`cost_time≥0`、`tenant_id=1` |
| AC-33-2 | 异常流（脱敏） | 执行重置密码操作 | 查看该条日志 `oper_param` | 不含明文新密码，密码字段值为 `***` |
| AC-33-3 | 正常流（截断） | 新增用户时 `remark` 传入 2500 字符 | 查看该条日志 `oper_param` | 字段长度等于 2000 |
| AC-33-4 | 异常流（失败留痕） | 业务方法抛异常（如唯一约束冲突） | 查看该条日志 | `status=1`，`error_msg` 含错误码 `A0201` |

---

## 10. 前端与工程化

### US-34 前端统一处理 401/403

**作为** 使用者，**我要** 在会话失效或无权限时得到明确一致的反馈，**以便** 不会误以为系统故障。

- 关联功能：F-56、F-11

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-34-1 | 异常流（401） | 会话已过期 | 任意接口返回 HTTP 401 `A0230` | 前端清空用户态与路由缓存，跳转 `/login`，展示文案"登录状态已失效，请重新登录" |
| AC-34-2 | 异常流（403 无权限） | 用户缺权限码 | 接口返回 HTTP 403 `A0301` | 前端停留当前页，弹出文案"您没有该操作的权限"，不跳转、不清空登录态 |
| AC-34-3 | 异常流（403 跨租户） | 触发跨租户访问 | 接口返回 HTTP 403 `A0302` | 前端提示"无权访问其他租户的数据"，不跳转，并上报 1 条前端安全事件 |
| AC-34-4 | 正常流（刷新恢复） | 会话有效 | 在业务页按 F5 刷新 | 重新拉取路由成功，当前页面正常渲染，无白屏、无 404 路由 |

### US-35 新模块零改动接入权限内核

**作为** 业务开发者，**我要** 新增一个业务模块即自动获得租户隔离与权限控制，**以便** 满足"零改动权限内核"的成功度量。

- 关联功能：F-63、F-62、F-45

| 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|
| AC-35-1 | 正常流（启动校验） | 新增 `demo` 模块（1 张表 + 1 Controller/Service/Mapper），未改动 `framework` | 启动应用 | 启动成功；启动期表结构校验通过（`demo_product` 含 `tenant_id`，唯一索引以 `tenant_id` 为最左前缀） |
| AC-35-2 | 异常流（漏加租户字段） | 临时移除 `demo_product.tenant_id` | 启动应用 | 启动失败，错误信息列出缺失 `tenant_id` 的表名 `demo_product` |
| AC-35-3 | 正常流（隔离自动生效） | 租户 A 与 B 各有商品数据 | 分别以 A、B 租户用户查询商品列表 | A 用户仅见 A 数据，B 用户仅见 B 数据（无任何 `demo` 模块内的手写过滤代码） |
| AC-35-4 | 异常流（权限自动生效） | 用户无 `demo:product:add` | 直接调用新增商品接口 | HTTP 403，`code="A0301"` |
| AC-35-5 | 正常流（零改动证明） | 完成 AC-35-1 | 对比 `framework` 模块的版本差异 | `framework` 模块源码零改动（仅新增 `demo` 模块与 profile 配置） |

---

## 11. 补充验收标准（按功能编号，覆盖未单独成故事的 P0/P1 功能）

> 本节与 §1~§10 是同一份验收标准体系：§1~§10 按"用户故事"组织，本节按"功能编号"补齐剩余 P0 功能（以及 3 个 P1 功能），确保**每个 P0 功能都至少有一条可自动化执行的验收标准**。
> 编号规则：`AC-F{功能号}-{序号}`，便于与 [`./prd.md`](./prd.md) §5 功能清单逐条对照。

| 功能 | AC 编号 | 类型 | Given | When | Then |
|---|---|---|---|---|---|
| F-03 编辑租户 | AC-F03-1 | 正常流 | 租户 A 存在 | `admin` 编辑 `tenantName="租户A2"`、`contactPhone="13800000001"` | HTTP 200；`sys_tenant(1).tenant_name="租户A2"`；`sys_oper_log` 新增 `business_type=2` |
| F-03 编辑租户 | AC-F03-2 | 异常流 | 同上 | 请求体含 `tenantCode="tenantZ"` | HTTP 400，`code="A0205"`，`msg` 含 `tenantCode`；`tenant_code` 仍为 `tenantA` |
| F-06 租户参数 | AC-F06-1 | 正常流 | 租户 A 未配置参数，默认 `session.timeout.seconds=1800` | 配置 `session.timeout.seconds=600` 后 `a_admin` 发起一次请求 | HTTP 200；该会话 TTL ≤ 600 且 > 590 |
| F-06 租户参数 | AC-F06-2 | 异常流 | 同上 | 配置未知参数键 `foo.bar=1` | HTTP 400，`code="A0200"`；参数未写入 |
| F-06 租户参数 | AC-F06-3 | 异常流 | 同上 | 配置 `login.fail.max=99`（越界） | HTTP 400，`code="A0200"`；参数值仍为 `5` |
| F-07 跨租户切换 | AC-F07-1 | 正常流 | `admin` 在平台上下文（`currentTenantId=0`） | 切换到租户 A | HTTP 200；会话 `currentTenantId=1`；`/auth/routers` 返回租户 A 的菜单副本；`sys_oper_log` 新增 1 条（标题"租户切换"，含原/目标租户） |
| F-07 跨租户切换 | AC-F07-2 | 异常流 | `a_admin`（非平台管理员）已登录 | 调用切换接口 | HTTP 403，`code="A0301"`；`currentTenantId` 未变 |
| F-07 跨租户切换 | AC-F07-3 | 异常流 | 租户 B 已停用 | `admin` 切换到租户 B | HTTP 409，`code="A0202"`；`currentTenantId` 仍为 `0` |
| F-07 跨租户切换 | AC-F07-4 | 正常流 | 已切换到租户 A | 执行"退出切换" | HTTP 200；`currentTenantId=0`；`/auth/routers` 回到平台模板菜单 |
| F-13 在线会话 | AC-F13-1 | 正常流 | `a_admin`、`a_dev` 各有活跃会话，`b_admin` 在租户 B 有会话 | `a_admin` GET 在线会话列表 | HTTP 200；列表含 `a_dev` 的会话；`sessionId` 为脱敏格式（前 8 位 + `****`）；**不含** `b_admin` 的会话 |
| F-13 在线会话 | AC-F13-2 | 异常流 | 用户无 `monitor:session:list` | 调用在线会话接口 | HTTP 403，`code="A0301"` |
| F-16 改本人密码 | AC-F16-1 | 正常流 | `a_dev` 有 2 个活跃会话 | 提交 `{oldPassword:正确, newPassword:"NewPass1", confirmPassword:"NewPass1"}` | HTTP 200；旧密码登录返回 `A0233`；新密码登录返回 200；除当前会话外其它会话键已被删除 |
| F-16 改本人密码 | AC-F16-2 | 异常流 | 同上 | `oldPassword` 传错误值 | HTTP 400，`code="A0401"`，`msg="原密码不正确"`；密码未变 |
| F-16 改本人密码 | AC-F16-3 | 异常流 | 同上 | `newPassword` 与 `oldPassword` 相同 | HTTP 400，`code="A0402"` |
| F-16 改本人密码 | AC-F16-4 | 异常流 | 同上 | `confirmPassword` 与 `newPassword` 不一致 | HTTP 400，`code="A0200"`，`msg` 含"两次输入的密码不一致" |
| F-23 编辑用户 | AC-F23-1 | 正常流 | `a_dev` 存在 | 编辑 `nickname="张三丰"`、`deptId=1002` | HTTP 200；DB 断言 `nickname`/`dept_id` 已更新；`sys_oper_log` 新增 `business_type=2` |
| F-23 编辑用户 | AC-F23-2 | 异常流 | 同上 | 请求体含 `username="newname"` | HTTP 400，`code="A0205"`，`msg` 含 `username`；`username` 仍为 `a_dev` |
| F-27 删除用户 | AC-F27-1 | 正常流 | `a_dev` 已停用（`status=1`）且有 1 条 `sys_user_role` | `a_admin` 删除 `a_dev` | HTTP 200；`sys_user(del_flag)=2`；该用户 `sys_user_role` 关联 `del_flag=2`；该用户会话键不存在 |
| F-27 删除用户 | AC-F27-2 | 异常流 | `a_dev.status=0` | 删除 `a_dev` | HTTP 409，`code="A0202"`；`del_flag` 仍为 `0` |
| F-36 菜单树查询 | AC-F36-1 | 正常流 | 租户 A 有 **63** 个菜单节点 | GET 菜单树（`tenant_id=1`） | HTTP 200；树含 4 个根节点（`1000`/`1700`/`1800`/`1900`）；返回节点包含 `menuType="F"` 的按钮节点；节点总数 = **63** |
| F-36 菜单树查询 | AC-F36-2 | 异常流 | 用户无 `system:menu:list` | 调用菜单树接口 | HTTP 403，`code="A0301"` |
| F-38 编辑菜单 | AC-F38-1 | 正常流 | 按钮节点 `1201`（`perms="system:user:query"`） | 修改 `menuName="用户查询"` | HTTP 200；DB 已更新；引用该权限码的用户的权限缓存被清除 |
| F-38 编辑菜单 | AC-F38-2 | 异常流 | 菜单 `1200` 下有 7 个子节点 | 修改 `menuType` 为 `F` | HTTP 409，`code="A0204"`，`msg` 含"存在子节点"；`menu_type` 仍为 `C` |
| F-43 声明式数据范围 | AC-F43-1 | 正常流 | 某查询方法标注数据范围注解（部门字段 `dept_id`、用户字段 `create_by`） | 以 `a_mgr`（`data_scope=3`）调用 | HTTP 200；SQL 日志中的 WHERE 子句同时包含 `tenant_id = 1` 与 `dept_id IN (...)` |
| F-43 声明式数据范围 | AC-F43-2 | 异常流 | 注解声明的字段在目标表中不存在 | 调用该方法 | HTTP 500，`code="A0100"`；服务端 ERROR 日志含缺失字段名（**不得静默忽略过滤**） |
| F-49 租户上下文传递 | AC-F49-1 | 正常流 | 异步任务显式传递租户上下文（`tenantId=1`） | 执行异步写操作日志 | 落库日志 `tenant_id=1` |
| F-49 租户上下文传递 | AC-F49-2 | 异常流 | 异步任务未传递租户上下文 | 执行异步任务 | 任务被拒绝执行，服务端记 ERROR；不产生 `tenant_id=0` 的业务数据 |
| F-53 登录页 | AC-F53-1 | 正常流 | 打开 `/login` | 输入 `tenantA`/`a_admin`/正确密码/验证码并提交 | 跳转首页；首页 URL 等于该用户第一个有权限的 `C` 菜单路由 |
| F-53 登录页 | AC-F53-2 | 异常流 | 同上 | 提交错误密码 | 停留 `/login`，表单下方展示文案"账号或密码错误"；不跳转 |
| F-55 核心管理页 | AC-F55-1 | 正常流 | `a_admin`（拥有全部 `system:*` 权限）登录 | 依次打开租户/用户/角色/菜单/部门/个人中心 6 个页面 | 每页均渲染列表、分页器与对应操作按钮；无 404、无控制台报错 |
| F-55 核心管理页 | AC-F55-2 | 异常流 | 接口返回空列表 | 打开用户管理页 | 展示空数据状态（表格空态 + 文案），不白屏、不报错 |
| F-57 统一响应体 | AC-F57-1 | 正常流 | 任意成功接口 | 调用 | 响应体包含 `code`/`msg`/`data`/`traceId` 四个字段，`code="00000"` |
| F-57 统一响应体 | AC-F57-2 | 正常流 | 分页接口 | 调用 | `data` 包含 `total`/`pageNum`/`pageSize`/`list` 四个字段 |
| F-58 全局异常 | AC-F58-1 | 异常流 | 触发未捕获运行时异常 | 调用接口 | HTTP 500，`code="A0100"`，`msg="系统繁忙，请稍后重试"`；响应体不含堆栈或 SQL |
| F-58 全局异常 | AC-F58-2 | 异常流 | 触发唯一约束冲突 | 调用新增接口 | HTTP 409，`code="A0201"`；响应体不含数据库原始错误信息 |
| F-59 OpenAPI | AC-F59-1 | 正常流 | 应用启动完成 | GET `/v3/api-docs` | HTTP 200；JSON 包含租户/用户/角色/菜单/部门/认证分组；GET `/swagger-ui/index.html` 返回 200 |
| F-61 初始化脚本 | AC-F61-1 | 正常流 | 空库 | 执行建表脚本 + 初始化脚本 | 执行成功；`sys_tenant` 含 `tenant_id=0`；`sys_user` 含 `username='admin'`；`sys_role` 4 行；`sys_menu` **63** 行（平台模板） |
| F-61 初始化脚本 | AC-F61-2 | 正常流（幂等） | 已执行过一次 | 再次执行两个脚本 | 执行成功；上述四张表行数不变 |
| F-08 租户详情（P1） | AC-F08-1 | 正常流 | 租户 A 有 4 个用户、3 个角色、4 个部门 | `admin` GET 租户 A 详情 | HTTP 200；`data.userCount=4`、`roleCount=3`、`deptCount=4` |
| F-17 个人资料（P1） | AC-F17-1 | 正常流 | `a_dev` 已登录 | 修改 `nickname="新昵称"`、`phone="13900000002"` | HTTP 200；DB 已更新 |
| F-17 个人资料（P1） | AC-F17-2 | 异常流 | 同上 | 请求体含 `username` 或 `deptId` | HTTP 400，`code="A0205"`；对应用户数据未变 |
| F-28 用户详情（P1） | AC-F28-1 | 正常流 | `a_dev` 绑定 2 个角色 | `a_admin` GET 用户详情 | HTTP 200；`data.roles` 长度为 2；响应体**不含** `password` 字段 |
| F-28 用户详情（P1） | AC-F28-2 | 异常流 | `a_dev`（`data_scope=5`）已登录 | 查询 `a_other` 的用户详情 | HTTP 403，`code="A0304"` |

---

## 12. 覆盖率矩阵（必覆盖异常场景自检）

| 必覆盖异常场景 | 覆盖用户故事 | 覆盖验收标准 |
|---|---|---|
| 跨租户越权访问 | US-27（主）、US-30、US-31 | AC-27-1 ~ AC-27-6、AC-30-3、AC-31-3 |
| 租户被停用后已登录用户的行为 | US-28（主）、US-03 | AC-28-1 ~ AC-28-6、AC-03-1 |
| 会话过期 | US-07（主）、US-34 | AC-07-2、AC-34-1 |
| 并发登录与强制下线 | US-08（主）、US-09 | AC-08-1 ~ AC-08-5 |
| 越权按钮不可见且接口拒绝 | US-24（主）、US-17 | AC-24-1 ~ AC-24-4、AC-17-3 |
| 数据范围外数据不可见 | US-25（主）、US-13、US-26 | AC-25-1 ~ AC-25-5、AC-13-3、AC-26-4 |
| 角色被删除后用户权限回收 | US-19（主）、US-17 | AC-19-1 ~ AC-19-4 |
| 重复用户名/租户编码冲突 | US-14（用户名）、US-02（租户编码） | AC-14-2、AC-14-3、AC-02-2 |
| 验证码错误/过期/重放 | US-06 | AC-06-2 ~ AC-06-4 |
| 登录失败锁定 | US-09 | AC-09-1 ~ AC-09-5 |
| 部门/菜单删除守卫 | US-12、US-22 | AC-12-2、AC-12-3、AC-22-4 |
| 内置数据保护（平台租户/admin/超管角色） | US-03、US-04、US-15、US-16、US-18 | AC-03-3、AC-15-4、AC-16-4、AC-18-5 |
| 数据源故障降级 | US-29、US-30 | AC-29-3、AC-29-4、AC-30-2 |
| 审计降级不阻塞业务 | US-32、US-33 | AC-32-4、AC-33-4 |

---

## 13. 与其它文档的一致性约定

1. 本文所有错误码（`A0230`/`A0301`/`A0302`/`A0303`/`A0304`/`A0201`/`A0202`/`A0204`/`A0305`/`A0400` 等）的文案与 HTTP 状态，以 [`./prd.md`](./prd.md) §12 为准。
2. 本文所有权限码以 [`./permission-model.md`](./permission-model.md) §3.3（基线 45）+ §3.4（扩展 15）为准（运行时全集 **60** 个）。
3. 本文所有数据范围语义与合并规则以 [`./permission-model.md`](./permission-model.md) §5 为准。
4. 本文所有字段约束与初始化数据（**63** 条菜单、4 个默认角色）以 [`./data-dictionary.md`](./data-dictionary.md) §12 为准。
5. 若 G2 设计阶段调整了错误码或权限码，必须同步回改本文对应验收标准，并升版本号。
