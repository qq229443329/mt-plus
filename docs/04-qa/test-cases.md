# 测试用例（G4）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-tc-v1.0 |
| 阶段 | G4 测试（设计部分） |
| 版本 | v1.0 |
| 日期 | 2026-12-09 |
| 主责 | qa |
| 主输入 | [`../01-product/user-stories.md`](../01-product/user-stories.md)（35 US / **196 条 AC**）、[`../01-product/prd.md`](../01-product/prd.md) §5/§12、[`../01-product/permission-model.md`](../01-product/permission-model.md) §6、[`../02-design/api-contract.md`](../02-design/api-contract.md)、[`../03-dev/dev-log.md`](../03-dev/dev-log.md) P-01~P-17 |
| 用例总数 | **196 条 AC 用例** + 17 条踩坑回归（TC-REG）+ 5 条字典补充（TC-DICT）+ 3 条性能冒烟（TC-PERF） |
| 配套 | [`./test-plan.md`](./test-plan.md)、[`./security-matrix.md`](./security-matrix.md)、[`./automation/`](./automation/) |

## 0. 使用说明

1. **路径约定**：文中 `/auth/login`、`/system/user/page` 等均为逻辑路径，实际请求为 `http://127.0.0.1:8090/api` + 该路径（`api-contract.md` §1.1）。
2. **断言三要素**：每条用例的「预期结果」都给出 **HTTP 状态 + 业务 `code` + 数据断言**（响应字段／库表行数／Redis 键／日志）。凡写"`sys_x` 行数不变"的，执行时必须真去数行（`sql-asserts.sql` 或接口侧间接断言），不得用"页面看起来没变"代替。
3. **会话传递**：`Authorization: Session <sessionId>`（优先级高于 Cookie `MT_SID`）。
4. **执行环境**：默认在 **E2（真实 MySQL 8.0.31 + Redis db5）** 判定通过；标 `[H2]` 的可在 E1 快速回归。验证码类用例需后端以 `--mt.auth.captcha-enabled=true` 启动；其余用例建议 `false`（`dev-log.md` §5），标 `[CAP]` 的必须在开启验证码时执行。
5. **优先级**：P0 = 越权／安全／核心链路；P1 = P1 功能与契约一致性；P2 = 体验与边界。
6. **裁决状态**：`test-plan.md` §9 的 D-QA-01~05 **已全部裁定（2026-12-09）**，本文件 `BLOCKED-待裁决` 标记已清零。裁决要点：①新租户模板授权 **65 行**（55+4+6；`seed-data.sql` v1.2，较 D-QA-01 时 50 行随菜单扩展至 **63**）；②停用用户 → `A0236` + **会话墓碑** `mt:sess:tomb:*`；③Redis 会话键统一 `mt:sess:*`；④`/auth/perms` 返回 C+F 共 8 码（该场景）；⑤scope 3/4 按 `dept_id`、scope 5 按 `create_by`。
7. **Redis 键约定（D-QA-03）**：会话 `mt:sess:{ownerTenantId}:{sessionId}`、定位键 `mt:sess:loc:{sessionId}`、被下线墓碑 `mt:sess:killed:{sessionId}`（300s → `A0232`）、**停用墓碑 `mt:sess:tomb:{sessionId}`（1800s → `A0236`）**、权限版本 `mt:perm:ver:{t}:{u}`。用例中的键名一律按此写。
8. **测试数据基线**：见 `test-plan.md` §5（平台租户 + 租户 A/B + 5 类数据范围账号 + `demo_product` P1~P4/PB1）；基础数据由 dev B4 的 `seed-test-data.sql` 交付，`run-crud.ps1` 的随机后缀造数逻辑保留。

---

## 1. 认证与会话（TC-001 ~ TC-026）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-001 | AC-05-1 | P0 | `[CAP]` 租户 A 启用（`status=0`）；`a_admin` 存在且 `status=0` | 1) `GET /auth/captcha` 取 `captchaKey` 与图片中的 4 位码<br>2) `POST /auth/login` 体 `{tenantCode:"tenantA",username:"a_admin",password:<正确>,captchaKey,captchaCode}` | HTTP 200；`code="00000"`；`data.sessionId` 为 UUID v4 且非空；响应头 `X-Session-Id` 与 `data.sessionId` 一致；Redis db5 存在键 `mt:sess:1:{sessionId}`（**D-QA-03 已裁定统一 `mt:sess:*`**），且定位键 `mt:sess:loc:{sessionId}` 指向 `ownerTenantId=1`；`sys_user` 中 `a_admin.login_time` 已更新为服务端当前时间；`sys_login_log` 新增 1 条 `status=0`；响应 JSON **不含** `password` 字段 |
| TC-002 | AC-05-2 | P0 | 同上；`a_admin` 已有 0 个会话 | 1) 取验证码<br>2) `POST /auth/login` 密码改为 `WrongPass9` | HTTP 400；`code="A0233"`；`msg="账号或密码错误"`；Redis 中 `mt:sess:user:1:{a_adminId}` 不存在任何新会话键；`sys_login_log` 新增 1 条 `status=1` 且 `msg` 含 `A0233` |
| TC-003 | AC-05-3 | P0 | `sys_tenant` 无 `tenant_code=notexist` | 1) `POST /auth/login` 体 `tenantCode="notexist"` + 任意账号密码 | HTTP 400；`code="A0233"`；`msg="账号或密码错误"`（与 TC-002 **同码同文案**，不得出现"租户不存在"字样）；`sys_login_log` 新增 1 条 `tenant_id=0` 且 `msg` 含"租户未识别" |
| TC-004 | AC-05-4 | P0 | `a_dev.status=1`（已停用） | 1) `POST /auth/login` 用 `a_dev` 正确密码 | HTTP 401；`code="A0236"`；`msg="账号已被停用，请联系管理员"`；Redis 无该用户新会话键 |
| TC-005 | AC-05-5 | P1 | — | 1) `POST /auth/login` 体缺 `password` 字段（其余齐全） | HTTP 400；`code="A0200"`；`msg` 含 `password`；`data=null`；无会话创建 |
| TC-006 | AC-06-1 | P0 | `[CAP]` 验证码开启 | 1) `GET /auth/captcha` 取 key 与正确 code<br>2) 用该 key+code 登录 | HTTP 200；`code="00000"`；`data.sessionId` 非空 |
| TC-007 | AC-06-2 | P0 | `[CAP]` 同一 `captchaKey` 已成功登录 1 次 | 1) 用同一 `captchaKey` + 原 `captchaCode` 再次 `POST /auth/login` | HTTP 400；`code="A0234"`；`msg="验证码错误或已过期，请重新获取"`；Redis 中 `mt:captcha:{captchaKey}` 已不存在 |
| TC-008 | AC-06-3 | P1 | `[CAP]` 已生成验证码 | 1) 等待 121 秒（或用 `TTL` 确认键已过期）<br>2) 用该 `captchaKey` 登录 | HTTP 400；`code="A0234"`；`msg` 同 TC-007 |
| TC-009 | AC-06-4 | P2 | `[CAP]` 服务端验证码值为 `AB3D`（大写） | 1) `POST /auth/login` 提交 `captchaCode="ab3d"` | HTTP 200；`code="00000"`（大小写不敏感） |
| TC-010 | AC-07-1 | P1 | `[H2]` 已登录；`session.timeout.seconds=1800` | 1) 记录 `TTL mt:sess:1:{sid}`<br>2) 等待 1700 秒后发起 `GET /auth/me`<br>3) 再次取 `TTL` | HTTP 200；第 3 步 `TTL` > 1790（滑动续期生效） |
| TC-011 | AC-07-2 | P0 | 会话键已被删除（`DEL mt:sess:1:{sid}` 模拟过期） | 1) 用该 `sessionId` 请求 `GET /system/user/page` | HTTP 401；`code="A0230"`；`msg="登录状态已失效，请重新登录"`；`data=null`；前端清空用户态与路由并跳 `/login`（手工核对） |
| TC-012 | AC-07-3 | P0 | 无任何会话标识（无 `Authorization`、无 Cookie） | 1) `GET /system/user/page` | HTTP 401；`code="A0230"`；响应体 `data=null` 且不含任何用户业务字段 |
| TC-013 | AC-08-1 | P0 | `a_dev` 已有 5 个活跃会话（同账号连续登录 5 次，记录最早 sid=S1） | 1) 第 6 次登录 `a_dev`<br>2) `GET /monitor/session/page?username=a_dev`<br>3) 用 S1 请求 `GET /auth/me` | 第 1 步 HTTP 200；第 2 步活跃会话数仍为 **5**；Redis 中 `mt:sess:1:S1` 不存在；第 3 步 HTTP 401 `code="A0232"`、`msg="您的账号已在其他位置登录，当前会话已下线"` |
| TC-014 | AC-08-2 | P0 | `a_dev` 有活跃会话 S1；`a_admin` 已登录且有 `monitor:session:forceLogout` | 1) `a_admin` 调 `DELETE /monitor/session/{S1}`<br>2) 用 S1 请求 `GET /auth/me`<br>3) 查 `sys_oper_log` | 第 1 步 HTTP 200；Redis `mt:sess:1:S1` 不存在；第 2 步 HTTP 401 `code="A0232"`；第 3 步新增 1 条 `business_type=6`、`oper_name="a_admin"` |
| TC-015 | AC-08-3 | P0 | `b_admin` 在租户 B 有会话 SB；`a_admin` 已登录 | 1) `a_admin` 调 `DELETE /monitor/session/{SB}` | HTTP 403；`code="A0302"`；`msg="无权访问其他租户的数据"`；Redis 中 SB 键**仍存在**；SB 后续请求仍 200 |
| TC-016 | AC-08-4 | P1 | `a_admin` 当前会话 SA | 1) `DELETE /monitor/session/{SA}`<br>2) 用 SA 请求 `GET /auth/me` | 第 1 步 HTTP 409；`code="A0202"`；第 2 步 HTTP 200（SA 仍可用） |
| TC-017 | AC-08-5 | P1 | 会话 `S_NOT_EXIST` 不存在 | 1) `DELETE /monitor/session/S_NOT_EXIST` | HTTP 404；`code="A0203"`；`msg="数据不存在或已被删除"` |
| TC-018 | AC-09-1 | P0 | `[H2]` `a_dev` 连续 4 次密码错误（`login.fail.max=5`） | 1) 第 5 次用**正确**密码登录<br>2) 查 `mt:loginfail:1:a_dev` | HTTP 200；`code="00000"`；失败计数键不存在（被清除） |
| TC-019 | AC-09-2 | P0 | `[H2]` `a_dev` 连续 5 次密码错误 | 1) 第 6 次用**正确**密码登录 | HTTP 423；`code="A0235"`；`msg` 匹配正则 `登录失败次数过多，账号已锁定，请 \d+ 分钟后重试`；`mt:loginlock:1:a_dev` 存在 |
| TC-020 | AC-09-3 | P1 | `[H2]` 锁定已持续 11 分钟（用 `login.lock.minutes=1` 等价验证或真实等待） | 1) 用正确密码登录 | HTTP 200；`code="00000"`；`mt:loginfail:1:a_dev` 不存在或值为 0 |
| TC-021 | AC-09-4 | P1 | `[H2]` 失败 4 次后成功登录 1 次 | 1) 再错误 1 次<br>2) 查失败计数 | 计数 = 1（未锁定，`A0233` 返回 400） |
| TC-022 | AC-09-5 | P1 | `tenant_code=notexist` 不存在 | 1) 连续 10 次用 `tenantCode=notexist` 登录 | 每次均 HTTP 400 `code="A0233"`；Redis 中不存在 `mt:loginfail:*notexist*` 类键；第 10 次仍为 `A0233`（**不是** `A0235`） |
| TC-023 | AC-10-1 | P0 | 用户已登录，会话 S1 存在 | 1) `POST /auth/logout`<br>2) 用 S1 请求 `GET /auth/me` | 第 1 步 HTTP 200 `code="00000"`；Redis `mt:sess:1:S1` 不存在；第 2 步 HTTP 401 `code="A0230"` |
| TC-024 | AC-10-2 | P1 | S1 已登出 | 1) 用 S1 再次 `POST /auth/logout` | HTTP 200；`code="00000"`（幂等，不报 `A0230`） |
| TC-025 | AC-F13-1 | P0 | `a_admin`、`a_dev` 各有活跃会话；`b_admin` 在租户 B 有会话 | 1) `a_admin` 调 `GET /monitor/session/page?pageNum=1&pageSize=10` | HTTP 200；`code="00000"`；`data.list` 含 `a_dev` 的会话；每条 `sessionId` 形如"前 8 位 + `****`"；**不含** `b_admin` 的会话；因 `a_admin` 有 `monitor:session:forceLogout`，每条 `sessionKey` 为非空完整 ID |
| TC-026 | AC-F13-2 | P0 | `a_dev` 已登录（无 `monitor:session:list`） | 1) `a_dev` 调 `GET /monitor/session/page` | HTTP 403；`code="A0301"`；`msg="您没有该操作的权限"`；`data=null` |

---

## 2. 租户模块（TC-027 ~ TC-052）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-027 | AC-01-1 | P0 | `admin` 已用 `tenantCode=platform` 登录 | 1) `GET /system/tenant/page?pageNum=1&pageSize=10` | HTTP 200；`code="00000"`；`data.total ≥ 2`；`data.list[0].tenantId=0`（平台租户置顶）；每条含 `tenantCode`／`tenantName`／`status`／`userCount` |
| TC-028 | AC-01-2 | P1 | 同上 | 1) `GET /system/tenant/page?tenantName=租户A` | HTTP 200；`data.total=1`；`data.list[0].tenantCode="tenantA"` |
| TC-029 | AC-01-3 | P0 | `a_admin`（`tenant_id=1`）已登录 | 1) `GET /system/tenant/page` | HTTP 403；`code="A0301"`；`msg="您没有该操作的权限"`；`data=null` |
| TC-030 | AC-01-4 | P1 | `admin` 已登录 | 1) `GET /system/tenant/page?pageSize=101` | HTTP 400；`code="A0210"`；`msg` 含分页提示；`data=null` |
| TC-031 | AC-02-1 | P0 | `admin` 在平台上下文；记录 `sys_tenant`／`sys_menu`／`sys_role`／`sys_role_menu` 当前行数 | 1) `POST /system/tenant` 体 `{tenantCode:"tenantC",tenantName:"租户C",status:"0"}`<br>2) 查询四张表行数差<br>3) 查新租户角色的 `role_key` 集合 | 第 1 步 HTTP 200 `code="00000"`，`data.menuCopyCount=63`、`roleCopyCount=3`、`data.roleMenuCopyCount=65`；`sys_tenant` 新增 1 行 `del_flag=0`；`sys_menu` 新增 **63** 行且 `tenant_id=新租户ID`；`sys_role` 新增 **3** 行（`tenant_admin`／`tenant_user`／`auditor`）；`sys_role_menu` 新增 **65** 行（55+4+6，与 `seed-data.sql` v1.2 / `run-crud.ps1` CR-02 一致） |
| TC-032 | AC-02-2 | P0 | 已存在 `tenant_code=tenantA`；记录 `sys_tenant` 行数 | 1) `POST /system/tenant` 体 `{tenantCode:"tenantA",tenantName:"另一个A"}` | HTTP 409；`code="A0201"`；`msg="租户编码已存在，请更换后重试"`；`sys_tenant` 行数不变 |
| TC-033 | AC-02-3 | P1 | 已存在 `tenant_name=租户A` | 1) `POST /system/tenant` 体 `{tenantCode:"tenantX",tenantName:"租户A"}` | HTTP 409；`code="A0201"`；`msg="租户名称已存在，请更换后重试"`；`sys_tenant` 行数不变 |
| TC-034 | AC-02-4 | P0 | `admin` 已登录；记录 `sys_tenant` 行数 | 1) `POST /system/tenant` 体额外携带 `"tenantId":2` | HTTP 400；`code="A0220"`；`msg="请求包含非法的租户标识"`；`sys_tenant` 无新增行 |
| TC-035 | AC-02-5 | P0 | 可注入故障的环境（菜单副本复制阶段抛 DB 异常，如临时把 `sys_role_menu` 置为只读或用 dev 提供的故障开关） | 1) `POST /system/tenant` 体 `{tenantCode:"tenantD",tenantName:"租户D"}`<br>2) 查 `sys_tenant` | HTTP 500；`code="A0101"`；`msg="数据处理失败，请稍后重试"`（**不含**堆栈／SQL／表名）；`sys_tenant` 无 `tenant_code=tenantD` 行（整体回滚）；`sys_menu`／`sys_role` 无该租户残留行 |
| TC-036 | AC-03-1 | P0 | 租户 A `status=0` | 1) `PUT /system/tenant/status` 体 `{tenantId:1,status:"1"}`<br>2) 查 `sys_tenant(1)` 与 `sys_oper_log` | HTTP 200；`code="00000"`；`sys_tenant(1).status=1`；`sys_oper_log` 新增 1 条 `business_type=5` |
| TC-037 | AC-03-2 | P1 | 租户 A `status=1` | 1) 再次 `PUT /system/tenant/status` 体 `{tenantId:1,status:"1"}` | HTTP 409；`code="A0202"`；`msg="当前状态不允许该操作：租户已是该状态"` |
| TC-038 | AC-03-3 | P0 | 平台租户 `tenant_id=0` | 1) `PUT /system/tenant/status` 体 `{tenantId:0,status:"1"}` | HTTP 403；`code="A0305"`；`msg="内置数据不允许该操作"`；`sys_tenant(0).status` 仍为 `0` |
| TC-039 | AC-03-4 | P1 | `tenant_id=999` 不存在 | 1) `PUT /system/tenant/status` 体 `{tenantId:999,status:"1"}` | HTTP 404；`code="A0203"`；`msg="数据不存在或已被删除"` |
| TC-040 | AC-04-1 | P0 | 租户 C `status=1`、`del_flag=0` 且用户数 0（用 TC-031 新建的 tenantC，先停用） | 1) `DELETE /system/tenant/{tenantC}`<br>2) 查 `sys_tenant` 与 `sys_oper_log` | HTTP 200；`code="00000"`；`sys_tenant(tenantC).del_flag=2`；`tenant_code`／`tenant_name` 已加删除后缀（D-17）；`sys_oper_log` 新增 1 条 `business_type=3` |
| TC-041 | AC-04-2 | P0 | 租户 A `status=0` | 1) `DELETE /system/tenant/1` | HTTP 409；`code="A0202"`；`msg="当前状态不允许该操作：请先停用租户"`；`sys_tenant(1).del_flag` 仍为 `0` |
| TC-042 | AC-04-3 | P0 | 租户 A `status=1` 且存在 ≥1 个 `del_flag=0` 用户 | 1) `DELETE /system/tenant/1` | HTTP 409；`code="A0204"`；`msg` 含"该租户下仍有用户"；`sys_tenant(1).del_flag` 仍为 `0`；随后恢复 `status=0` |
| TC-043 | AC-F03-1 | P1 | 租户 A 存在 | 1) `PUT /system/tenant` 体 `{tenantId:1,tenantName:"租户A2",contactPhone:"13800000001"}`<br>2) 查库与日志 | HTTP 200；`code="00000"`；`sys_tenant(1).tenant_name="租户A2"`、`contact_phone="13800000001"`；`sys_oper_log` 新增 `business_type=2`；执行后改回"租户A" |
| TC-044 | AC-F03-2 | P0 | 同上 | 1) `PUT /system/tenant` 体含 `tenantCode:"tenantZ"` | HTTP 400；`code="A0205"`；`msg` 含 `tenantCode`；`sys_tenant(1).tenant_code` 仍为 `tenantA` |
| TC-045 | AC-F06-1 | P1 | 租户 A 未配置参数；`a_admin` 已登录（默认 1800s） | 1) `PUT /system/tenant/1/config` 体 `{"values":{"session.timeout.seconds":"600"}}`<br>2) `a_admin` 发起一次请求<br>3) 取会话 `TTL` | 第 1 步 HTTP 200 `code="00000"`，`data.effective["session.timeout.seconds"]="600"`；第 2 步 HTTP 200；第 3 步 `TTL ≤ 600 且 > 590` |
| TC-046 | AC-F06-2 | P1 | 同上 | 1) `PUT /system/tenant/1/config` 体 `{"values":{"foo.bar":"1"}}` | HTTP 400；`code="A0200"`；`msg` 含白名单提示；`sys_tenant(1).ext_json` 未新增该键 |
| TC-047 | AC-F06-3 | P1 | 同上 | 1) `PUT /system/tenant/1/config` 体 `{"values":{"login.fail.max":"99"}}` | HTTP 400；`code="A0200"`；`effective["login.fail.max"]` 仍为 `5` |
| TC-048 | AC-F07-1 | P0 | `admin` 已登录且 `currentTenantId=0` | 1) `POST /auth/tenant/switch` 体 `{tenantId:1}`<br>2) `GET /auth/me`<br>3) `GET /auth/routers`<br>4) 查 `sys_oper_log` | 第 1 步 HTTP 200 `code="00000"`、`data.currentTenantId=1`、`needReloadRouter=true`；第 2 步 `currentTenantId=1`、`ownerTenantId=0`；第 3 步返回租户 A 的菜单副本（节点 `tenantId=1`）；第 4 步新增 1 条标题"租户切换"、含原／目标租户 |
| TC-049 | AC-F07-2 | P0 | `a_admin`（非平台管理员）已登录 | 1) `POST /auth/tenant/switch` 体 `{tenantId:2}`<br>2) `GET /auth/me` | 第 1 步 HTTP 403；`code="A0301"`；第 2 步 `currentTenantId` 仍为 `1` |
| TC-050 | AC-F07-3 | P1 | 租户 B `status=1`；`admin` 在平台上下文 | 1) `POST /auth/tenant/switch` 体 `{tenantId:2}` | HTTP 409；`code="A0202"`；`currentTenantId` 仍为 `0`；随后恢复租户 B `status=0` |
| TC-051 | AC-F07-4 | P1 | `admin` 已切换到租户 A | 1) `POST /auth/tenant/switch/exit`<br>2) `GET /auth/routers` | 第 1 步 HTTP 200、`currentTenantId=0`；第 2 步返回平台模板菜单（节点 `tenantId=0`） |
| TC-052 | AC-F08-1 | P1 | 租户 A 有 4 用户／3 角色／4 部门 | 1) `admin` `GET /system/tenant/1` | HTTP 200；`code="00000"`；`data.userCount=4`、`roleCount=3`、`deptCount=4` |

---

## 3. 组织模块（TC-053 ~ TC-060）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-053 | AC-11-1 | P0 | 租户 A 已有 `1001`→`1002`；`a_admin` 已登录 | 1) `POST /system/dept` 体 `{parentId:1002,deptName:"测试组",orderNum:1,status:"0"}`<br>2) 查 `sys_dept` 与 `sys_oper_log` | HTTP 200；`code="00000"`；`data.ancestors="0,1001,1002"`；新行 `parent_id=1002`；`sys_oper_log` 新增 `business_type=1` |
| TC-054 | AC-11-2 | P1 | 总部 `1001` 下已有"研发部" | 1) `POST /system/dept` 体 `{parentId:1001,deptName:"研发部"}` | HTTP 409；`code="A0201"`；`msg="同级部门名称已存在，请更换后重试"`；`sys_dept` 行数不变 |
| TC-055 | AC-11-3 | P0 | 研发部 `1002`、前端组 `1003`（`parent_id=1002`） | 1) `PUT /system/dept` 体 `{deptId:1002,parentId:1003}`<br>2) 查 `sys_dept(1002)` | HTTP 400；`code="A0200"`；`msg` 含成环提示；`sys_dept(1002).parent_id` 仍为 `1001` |
| TC-056 | AC-11-4 | P1 | 前端组 `1003` `ancestors="0,1001,1002"` | 1) `PUT /system/dept` 体 `{deptId:1003,parentId:1004}`<br>2) 查 `sys_dept(1003)` | HTTP 200；`code="00000"`；`sys_dept(1003).ancestors="0,1001,1004"`；执行后改回 `parent_id=1002` 以保持基线 |
| TC-057 | AC-11-5 | P2 | 租户 C 无任何部门 | 1) 切到租户 C 上下文后 `GET /system/dept/tree` | HTTP 200；`code="00000"`；`data=[]`；前端展示"暂无部门数据，请先新增部门"（手工核对） |
| TC-058 | AC-12-1 | P1 | 前端组 `1003` 无子部门且无用户 | 1) `DELETE /system/dept/1003`<br>2) 查 `sys_dept` 与 `sys_oper_log` | HTTP 200；`code="00000"`；`sys_dept(1003).del_flag=2`；`sys_oper_log` 新增 `business_type=3` |
| TC-059 | AC-12-2 | P0 | 研发部 `1002` 下有前端组 `1003` | 1) `DELETE /system/dept/1002` | HTTP 409；`code="A0204"`；`msg` 含"该部门下存在子部门"；`sys_dept(1002).del_flag` 仍为 `0` |
| TC-060 | AC-12-3 | P0 | 市场部 `1004` 下有 `a_mgr` | 1) `DELETE /system/dept/1004` | HTTP 409；`code="A0204"`；`msg` 含"该部门下存在用户"；`sys_dept(1004).del_flag` 仍为 `0` |

---

## 4. 用户模块（TC-061 ~ TC-095）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-061 | AC-13-1 | P0 | `a_admin`（`data_scope=1`）已登录租户 A；租户 B 有 `b_admin` | 1) `GET /system/user/page?pageNum=1&pageSize=100` | HTTP 200；`code="00000"`；`data.list` 为租户 A 全部 `del_flag=0` 用户；**不含** `b_admin`；`data.total` = 租户 A `del_flag=0` 用户数（DB 核对） |
| TC-062 | AC-13-2 | P0 | `a_mgr`（`data_scope=3`，部门 `1004`）已登录 | 1) `GET /system/user/page?pageSize=100` | HTTP 200；`code="00000"`；`data.list` 中每条 `deptId=1004`；`total` 等于 `dept_id=1004` 的启用用户数 |
| TC-063 | AC-13-3 | P0 | `a_dev`（`data_scope=5`）已登录；同部门 `a_other` 存在 | 1) `GET /system/user/page?pageSize=100` | HTTP 200；`code="00000"`；`data.list` 中每条 `userId` = `a_dev` 的 `userId`；不含 `a_other`、不含 `a_admin`；响应无任何错误提示（列表静默过滤） |
| TC-064 | AC-13-4 | P0 | `a_admin` 已登录 | 1) `GET /system/user/page?pageSize=100`（不带任何过滤） | HTTP 200；结果中不存在 `tenantId=2` 的任何记录（列表项含 `tenantId` 字段时逐条断言，否则用 `username=b_admin` 不出现来断言） |
| TC-065 | AC-14-1 | P0 | `a_admin` 已登录租户 A；已知租户 A 普通用户角色 ID | 1) `POST /system/user` 体 `{username:"alice",nickname:"Alice",password:"Passw0rd",deptId:1002,roleIds:[<tenant_user roleId>],status:"0"}`<br>2) 查 `sys_user`／`sys_user_role` | HTTP 200；`code="00000"`；`sys_user` 新增 1 行 `tenant_id=1`、`password` 以 `$2a$` 开头；`sys_user_role` 新增 1 行 `del_flag=0`；响应体不含 `password` |
| TC-066 | AC-14-2 | P0 | 租户 A 已存在 `username=alice`（`del_flag=0`） | 1) 再次 `POST /system/user` 体 `username="alice"` | HTTP 409；`code="A0201"`；`msg="该账号已存在，请更换后重试"`；`sys_user` 行数不变 |
| TC-067 | AC-14-3 | P0 | 租户 A 已有 `alice`；`b_admin` 已登录租户 B | 1) 租户 B 上下文 `POST /system/user` 体 `username="alice"` | HTTP 200；`code="00000"`；`sys_user` 新增 1 行 `tenant_id=2`；租户 A 的 `alice` 不受影响 |
| TC-068 | AC-14-4 | P1 | 租户 A 的 `alice` 已 `del_flag=2`（先停用再删除） | 1) 租户 A `POST /system/user` 体 `username="alice"`<br>2) 查 `sys_user WHERE username='alice' AND tenant_id=1` | HTTP 200；存在 2 行 `username=alice`，其中 `del_flag=0` 的**恰好 1 行**（C-02 逻辑删除后缀改写生效） |
| TC-069 | AC-14-5 | P1 | `a_admin` 已登录；记录 `sys_user` 行数 | 1) `POST /system/user` 体 `{username:"bob01",nickname:"Bob",password:"abcdefgh",status:"0"}` | HTTP 400；`code="A0400"`；`msg="密码需为 8-20 位且同时包含字母和数字"`；`sys_user` 无新增行 |
| TC-070 | AC-14-6 | P0 | `a_admin` 已登录租户 A；已知租户 B 的角色 ID | 1) `POST /system/user` 体 `roleIds:[<租户B roleId>]` | HTTP 403；`code="A0302"`；`msg="无权访问其他租户的数据"`；`sys_user` 无新增行；`sys_user_role` 无新增行 |
| TC-071 | AC-15-1 | P0 | `a_dev` 有 2 个活跃会话（记录 S1、S2） | 1) `a_admin` `PUT /system/user/status` 体 `{userId:<a_dev>,status:"1"}`<br>2) 查 `sys_user`、Redis 会话键与墓碑键、`sys_oper_log` | HTTP 200；`code="00000"`；`sys_user(a_dev).status=1`；Redis 中 `a_dev` 的 2 个会话键 `mt:sess:1:{S1}`／`{S2}` **均不存在**；**墓碑键 `mt:sess:tomb:{S1}`／`{S2}` 均存在且 `TTL ≤ 1800s`**（D-QA-02 裁决：停用删会话时写墓碑，用于后续区分 `A0236` 与 `A0230`）；`sys_oper_log` 新增 `business_type=5` |
| TC-072 | AC-15-2 | P0 | `a_dev` 已被停用；持有停用前的 `sessionId`（S1） | 1) 用旧 `sessionId` S1 请求 `GET /system/user/page`<br>2) 检查 Redis 两个键 | HTTP 401；`code="A0236"`；`msg="账号已被停用，请联系管理员"`；`data=null`；**三条同时成立**：① 会话键 `mt:sess:1:S1` 不存在；② 墓碑键 `mt:sess:tomb:S1` 存在；③ 返回码为 `A0236`（**不是** `A0230`，鉴权链顺序：会话键缺失 → 查墓碑 → 命中墓碑返回 `A0236`） |
| TC-073 | AC-15-3 | P0 | `a_dev` 已被停用 | 1) `POST /auth/login` 用 `a_dev` 正确密码 | HTTP 401；`code="A0236"`；未创建会话键 |
| TC-074 | AC-15-4 | P0 | `admin` 账号（`tenant_id=0`） | 1) `admin` 尝试 `PUT /system/user/status` 体 `{userId:1,status:"1"}` | HTTP 403；`code="A0305"`；`msg="内置数据不允许该操作"`；`sys_user(1).status` 仍为 `0` |
| TC-075 | AC-15-5 | P1 | `a_admin` 已登录（当前会话） | 1) `a_admin` `PUT /system/user/status` 体 `{userId:<自己>,status:"1"}` | HTTP 409；`code="A0202"`；`sys_user(a_admin).status` 仍为 `0` |
| TC-076 | AC-16-1 | P0 | `a_dev` 有活跃会话 | 1) `a_admin` `PUT /system/user/{a_dev}/password` 体 `{"password":"NewPass1"}`<br>2) 查 Redis 与 `sys_oper_log` | HTTP 200；`code="00000"`；`a_dev` 全部会话键不存在；`sys_oper_log` 新增 `business_type=2` 且 `oper_param` 中密码字段为 `***` |
| TC-077 | AC-16-2 | P0 | 密码已按 TC-076 重置为 `NewPass1` | 1) 用旧密码登录 `a_dev`<br>2) 用 `NewPass1` 登录 | 第 1 步 HTTP 400 `code="A0233"`；第 2 步 HTTP 200 `code="00000"` |
| TC-078 | AC-16-3 | P1 | `a_admin` 已登录；`a_dev` 旧密码可用 | 1) `PUT /system/user/{a_dev}/password` 体 `{"password":"12345678"}`<br>2) 用原密码登录 `a_dev` | 第 1 步 HTTP 400 `code="A0400"`；第 2 步 HTTP 200（密码未变） |
| TC-079 | AC-16-4 | P0 | `admin` 账号 | 1) `admin` 尝试 `PUT /system/user/1/password` 体 `{"password":"NewPass1"}` | HTTP 403；`code="A0305"`；`sys_user(1).password` 未变化 |
| TC-080 | AC-17-1 | P0 | `a_dev` 仅绑定"普通用户"角色 | 1) `a_admin` `PUT /system/user/{a_dev}/roles` 体 `{"roleIds":[<tenant_user>,<auditor>]}`<br>2) 查 `sys_user_role` 与 `sys_oper_log` | HTTP 200；`code="00000"`；`data.boundCount=2`；`sys_user_role` 中该用户 `del_flag=0` 行数为 2；`sys_oper_log` 新增 `business_type=4` |
| TC-081 | AC-17-2 | P0 | `a_admin` 已登录租户 A | 1) `PUT /system/user/{a_dev}/roles` 体 `{"roleIds":[<租户B roleId>]}` | HTTP 403；`code="A0302"`；`sys_user_role` 中 `a_dev` 的绑定未变化（行数与内容与执行前一致） |
| TC-082 | AC-17-3 | P0 | `a_dev` 已登录且有菜单权限 | 1) `PUT /system/user/{a_dev}/roles` 体 `{"roleIds":[]}`<br>2) 立即（≤5s）用 `a_dev` 会话请求原有权接口<br>3) `GET /auth/routers`（用 `a_dev` 会话） | 第 1 步 HTTP 200；`sys_user_role` 该用户有效行为 0；第 2 步 HTTP 403 `code="A0301"`；第 3 步 HTTP 200 且 `data=[]` |
| TC-083 | AC-17-4 | P0 | `a_dev` 无 `system:user:list` 且已登录 | 1) 分配含 `system:user:list` 的角色<br>2) ≤5 秒内 `GET /system/user/page`（用 `a_dev` 会话，不重新登录） | HTTP 200；`code="00000"`（权限版本号 `INCR` 即时生效） |
| TC-084 | AC-F16-1 | P0 | `a_dev` 有 2 个活跃会话（S1 当前、S2 其它） | 1) `PUT /profile/password` 体 `{oldPassword:<正确>,newPassword:"NewPass1",confirmPassword:"NewPass1"}`<br>2) 用旧密码登录<br>3) 用新密码登录<br>4) 查 Redis | 第 1 步 HTTP 200；第 2 步 400 `A0233`；第 3 步 200；第 4 步 S2 键不存在、当前会话 S1 键仍存在 |
| TC-085 | AC-F16-2 | P1 | 同上 | 1) `PUT /profile/password` 体 `oldPassword` 为错误值 | HTTP 400；`code="A0401"`；`msg="原密码不正确"`；密码未变（原密码仍可登录） |
| TC-086 | AC-F16-3 | P1 | 同上 | 1) `newPassword` 与 `oldPassword` 相同 | HTTP 400；`code="A0402"`；`msg="新密码不能与原密码相同"` |
| TC-087 | AC-F16-4 | P1 | 同上 | 1) `confirmPassword` 与 `newPassword` 不一致 | HTTP 400；`code="A0200"`；`msg` 含"两次输入的密码不一致" |
| TC-088 | AC-F17-1 | P1 | `a_dev` 已登录且有 `system:profile:edit` | 1) `PUT /profile` 体 `{nickname:"新昵称",phone:"13900000002"}`<br>2) 查 `sys_user` | HTTP 200；`code="00000"`；`sys_user(a_dev).nickname="新昵称"`、`phone="13900000002"` |
| TC-089 | AC-F17-2 | P1 | 同上 | 1) `PUT /profile` 体额外含 `username:"hacker"`（另跑一次含 `deptId:1001`） | HTTP 400；`code="A0205"`；`msg` 含 `username`（第二次含 `deptId`）；对应字段未变化 |
| TC-090 | AC-F23-1 | P0 | `a_dev` 存在；`a_admin` 已登录 | 1) `PUT /system/user` 体 `{userId:<a_dev>,nickname:"张三丰",deptId:1002}`<br>2) 查库与日志 | HTTP 200；`code="00000"`；`sys_user(a_dev).nickname="张三丰"`、`dept_id=1002`；`sys_oper_log` 新增 `business_type=2` |
| TC-091 | AC-F23-2 | P0 | 同上 | 1) `PUT /system/user` 体额外含 `username:"newname"` | HTTP 400；`code="A0205"`；`msg` 含 `username`；`sys_user(a_dev).username` 仍为 `a_dev` |
| TC-092 | AC-F27-1 | P0 | `a_dev` 已停用（`status=1`）且有 1 条 `sys_user_role`、有活跃会话 | 1) `a_admin` `DELETE /system/user/{a_dev}`<br>2) 查三处 | HTTP 200；`code="00000"`；`sys_user(a_dev).del_flag=2`；其 `sys_user_role` 关联 `del_flag=2`；其会话键不存在；`username` 已加删除后缀（C-02） |
| TC-093 | AC-F27-2 | P1 | `a_dev.status=0` | 1) `DELETE /system/user/{a_dev}` | HTTP 409；`code="A0202"`；`sys_user(a_dev).del_flag` 仍为 `0` |
| TC-094 | AC-F28-1 | P1 | `a_dev` 绑定 2 个角色 | 1) `a_admin` `GET /system/user/{a_dev}` | HTTP 200；`code="00000"`；`data.roles` 长度为 2；响应体**不含** `password` 字段 |
| TC-095 | AC-F28-2 | P0 | `a_dev`（`data_scope=5`）已登录 | 1) `a_dev` `GET /system/user/{a_other}` | HTTP 403；`code="A0304"`；`msg="该数据不在您的数据权限范围内"`；响应体不含 `a_other` 的 `nickname`／`phone` 等业务字段 |

---

## 5. 角色模块（TC-096 ~ TC-113）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-096 | AC-18-1 | P0 | `a_admin` 已登录租户 A | 1) `POST /system/role` 体 `{roleName:"运营",roleKey:"ops",roleSort:3,status:"0"}`<br>2) 查 `sys_role` | HTTP 200；`code="00000"`；`sys_role` 新增 1 行 `tenant_id=1`、`data_scope=5`（新增固定 5）、`del_flag=0`；`sys_oper_log` 新增 `business_type=1` |
| TC-097 | AC-18-2 | P0 | 租户 A 已存在 `role_key=ops` | 1) 再 `POST /system/role` 体 `roleKey:"ops"` | HTTP 409；`code="A0201"`；`msg="角色标识已存在，请更换后重试"`；`sys_role` 行数不变 |
| TC-098 | AC-18-3 | P1 | 租户 A 上下文（`tenant_id=1`） | 1) `POST /system/role` 体 `roleKey:"super_admin"` | HTTP 400；`code="A0200"`；`msg` 含角色标识提示；`sys_role` 无新增行 |
| TC-099 | AC-18-4 | P0 | 角色"运营"`status=0` 且已授权菜单，有用户绑定 | 1) `PUT /system/role/status` 体 `{roleId:<ops>,status:"1"}`<br>2) 绑定用户重新 `GET /auth/perms` | 第 1 步 HTTP 200；第 2 步权限码集合不含该角色带来的权限码（如 `system:user:list` 若仅由此角色提供则消失）；执行后恢复 `status=0` |
| TC-100 | AC-18-5 | P0 | `super_admin` 角色（`role_id=1`，`tenant_id=0`） | 1) 尝试停用 `PUT /system/role/status` 体 `{roleId:1,status:"1"}`<br>2) 尝试编辑 `PUT /system/role` 体 `{roleId:1,roleKey:"sa2"}`<br>3) 尝试 `DELETE /system/role/1` | 三次均 HTTP 403；`code="A0305"`；`msg="内置数据不允许该操作"`；`sys_role(1)` 未变化 |
| TC-101 | AC-19-1 | P0 | 角色"运营"（`role_id=501`）已分配给 `a_dev`，且是其 `system:user:list` 唯一来源 | 1) `a_admin` `DELETE /system/role/501`<br>2) 查三张表与日志 | HTTP 200；`code="00000"`；`data.affectedUserCount ≥ 1`；`sys_role(501).del_flag=2`；`sys_user_role` 中 `role_id=501` 行 `del_flag=2`；`sys_role_menu` 中 `role_id=501` 行 `del_flag=2`；`sys_oper_log` 新增 `business_type=3` |
| TC-102 | AC-19-2 | P0 | 删除完成 ≤5 秒 | 1) `a_dev`（未重新登录）`GET /system/user/page` | HTTP 403；`code="A0301"`；`msg="您没有该操作的权限"` |
| TC-103 | AC-19-3 | P0 | 同上 | 1) `a_dev` `GET /auth/routers` | HTTP 200；返回树中不含"运营"角色原授权的菜单节点（按 `menuId` 逐个比对） |
| TC-104 | AC-19-4 | P1 | 角色 501 已删除 | 1) `PUT /system/user/{a_dev}/roles` 体 `{"roleIds":[501]}` | HTTP 404；`code="A0203"`；`sys_user_role` 无新增有效行 |
| TC-105 | AC-20-1 | P0 | 角色"运营"（`role_id=501`）存在 | 1) `PUT /system/role/501/menus` 体 `{"menuIds":[1200]}`<br>2) 查 `sys_role_menu` 与日志 | HTTP 200；`code="00000"`；`sys_role_menu` 保存 `1200` **并自动补齐祖先 `1000`**（`savedMenuIds` 含 `1000`）；`sys_oper_log` 新增 `business_type=4` |
| TC-106 | AC-20-2 | P0 | `a_admin` 已登录租户 A；已知租户 B 菜单 ID | 1) `PUT /system/role/501/menus` 体 `{"menuIds":[<租户B menuId>]}` | HTTP 403；`code="A0302"`；`sys_role_menu` 未变化（行数与内容与执行前一致） |
| TC-107 | AC-20-3 | P0 | 已授权 `[1200,1201]`；`a_dev` 绑定该角色且已登录 | 1) `a_dev` `GET /auth/perms` | HTTP 200；数组包含 `system:user:list`、`system:user:query`；**不包含** `system:user:add` |
| TC-108 | AC-20-4 | P1 | 同上角色 | 1) `PUT /system/role/501/menus` 体 `{"menuIds":[]}`<br>2) `a_dev` `GET /auth/routers` | 第 1 步 HTTP 200；`sys_role_menu` 该角色有效行为 0；第 2 步 `data=[]` |
| TC-109 | AC-21-1 | P0 | 角色"运营"`data_scope` 待设；`a_mgr`（部门 `1004`）绑定该角色 | 1) `PUT /system/role/501/data-scope` 体 `{"dataScope":"4"}`<br>2) `a_mgr` `GET /demo/product/page?pageSize=100` | 第 1 步 HTTP 200；第 2 步 `data.list` 的 `deptId ∈ {1004} ∪ 1004 的子孙部门`（DB 核对 `sys_dept.ancestors`） |
| TC-110 | AC-21-2 | P1 | 同上 | 1) `PUT /system/role/501/data-scope` 体 `{"dataScope":"2","deptIds":[1002,1004]}`<br>2) 查 `sys_role_dept` | HTTP 200；`code="00000"`；`sys_role_dept` 中该角色有效行数为 2 |
| TC-111 | AC-21-3 | P1 | 同上 | 1) `PUT /system/role/501/data-scope` 体 `{"dataScope":"2","deptIds":[]}` | HTTP 400；`code="A0200"`；`msg="选择\"自定义部门\"时必须至少选择一个部门"`；`sys_role(501).data_scope` 未变化 |
| TC-112 | AC-21-4 | P1 | 同上 | 1) `PUT /system/role/501/data-scope` 体 `{"dataScope":"6"}` | HTTP 400；`code="A0200"`；`msg="数据范围取值非法，仅支持 1–5"` |
| TC-113 | AC-21-5 | P1 | 角色原 `data_scope=2` 且有 2 条 `sys_role_dept` | 1) `PUT /system/role/501/data-scope` 体 `{"dataScope":"3"}`<br>2) 查 `sys_role_dept` | HTTP 200；`sys_role_dept` 中该角色有效行为 0（切换非 2 类即清空） |

---

## 6. 菜单与按钮权限（TC-114 ~ TC-131）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-114 | AC-22-1 | P0 | `a_admin` 已登录租户 A；菜单 `1200` 存在 | 1) `POST /system/menu` 体 `{parentId:1200,menuName:"用户导出",menuType:"F",perms:"system:user:export",orderNum:9,visible:"0",status:"0"}`<br>2) 查 `sys_menu` | HTTP 200；`code="00000"`；`sys_menu` 新增 1 行 `tenant_id=1`、`menu_type="F"`、`path` 与 `component` 为空；`sys_oper_log` 新增 `business_type=1` |
| TC-115 | AC-22-2 | P0 | 已存在 `perms="system:user:add"` | 1) `POST /system/menu` 新增另一按钮使用 `perms:"system:user:add"` | HTTP 409；`code="A0201"`；`msg="权限码已存在"`；`sys_menu` 行数不变 |
| TC-116 | AC-22-3 | P1 | — | 1) `POST /system/menu` 新增按钮 `perms:"userAdd"` | HTTP 400；`code="A0200"`；`msg="权限码格式需为 模块:对象:动作"` |
| TC-117 | AC-22-4 | P0 | 菜单 `1200` 下有 7 个按钮节点 | 1) `DELETE /system/menu/1200` | HTTP 409；`code="A0204"`；`msg` 含"该菜单下存在子节点"；`sys_menu(1200).del_flag` 仍为 `0` |
| TC-118 | AC-22-5 | P0 | 按钮节点 `1208` 已被角色 `501` 引用 | 1) `DELETE /system/menu/1208`<br>2) 查 `sys_role_menu` | HTTP 200；`code="00000"`；`sys_role_menu` 中 `menu_id=1208` 的行 `del_flag=2`；`data.affectedUserCount` ≥ 1 |
| TC-119 | AC-23-1 | P0 | 用户被授权 `1000`（系统管理）+ `1200`（用户管理）+ `1201~1207` 按钮 | 1) `GET /auth/routers` | HTTP 200；`code="00000"`；树含 `1000` 且其 `children` 含 `1200`；返回结果中**不存在任何 `menuType="F"` 节点**（递归遍历断言） |
| TC-120 | AC-23-2 | P0 | 同上（已授权 `1000`+`1200`+`1201~1207`） | 1) `GET /auth/perms` | HTTP 200；`code="00000"`；数组长度 **8**；含 `system:user:list`（`1200` 这个 **C 类型**节点的 perms）及 `1201~1207` 对应的 7 个按钮码；**不包含** `system:user:add` 以外的未授权码。D-QA-04 裁决：`/auth/perms` 返回 **C+F 全部非空 perms** |
| TC-121 | AC-23-3 | P1 | 用户所有角色均未授权任何菜单 | 1) `GET /auth/routers` | HTTP 200；`data=[]`；前端展示"当前账号未分配任何菜单权限，请联系管理员"（手工核对） |
| TC-122 | AC-23-4 | P0 | `admin`（`super_admin`）已登录，当前租户菜单副本存在 | 1) `GET /auth/perms` | HTTP 200；数组**包含全部 60 个权限码**（`permission-model.md` §3.3+§3.4，差集为空）；长度 60 |
| TC-123 | AC-23-5 | P2 | 菜单 `1800`（个人中心）`visible=1` | 1) `GET /auth/routers` | HTTP 200；返回结果**包含** `1800` 节点且 `meta.hidden=true`（可路由）；前端侧边栏不渲染该项（手工核对） |
| TC-124 | AC-24-1 | P1 | `a_admin` 拥有 `system:user:add` | 1) 浏览器登录后打开用户管理页<br>2) 控制台执行 `document.querySelector('[data-perm="system:user:add"]')` | 返回非 `null`；按钮可点击并弹出新增表单 |
| TC-125 | AC-24-2 | P0 | `a_dev` 无 `system:user:add` | 1) 打开用户管理页<br>2) 控制台执行 `document.querySelector('[data-perm="system:user:add"]')` | 返回 `null`（DOM 被移除，**不是** `display:none`）；同时 `document.querySelectorAll('[data-perm="system:user:add"]').length === 0` |
| TC-126 | AC-24-3 | P0 | `a_dev` 无 `system:user:add`；记录 `sys_user` 行数 | 1) 用 `a_dev` 会话直接 `POST /system/user` 新增合法用户 | HTTP 403；`code="A0301"`；`msg="您没有该操作的权限"`；`sys_user` 行数不变；`sys_user_role` 无新增行 |
| TC-127 | AC-24-4 | P1 | `a_admin` 有 `system:user:add` | 1) `POST /system/user` 新增合法用户 | HTTP 200；`code="00000"`；`sys_user` 新增 1 行 |
| TC-128 | AC-F36-1 | P0 | 租户 A 有 **63** 个菜单节点（`seed-test-data.sql` 副本） | 1) `GET /system/menu/tree`<br>2) 递归统计节点数与根节点 | HTTP 200；`code="00000"`；节点总数 = **63**；根节点 4 个（`1000`／`1700`／`1800`／`1900`）；返回节点含 `menuType="F"` 的按钮节点；每个节点含 `tenantId=1` |
| TC-129 | AC-F36-2 | P0 | 用户无 `system:menu:list`（如 `a_dev`） | 1) `a_dev` `GET /system/menu/tree` | HTTP 403；`code="A0301"`；`data=null` |
| TC-130 | AC-F38-1 | P1 | 按钮节点 `1201`（`perms="system:user:query"`）存在，且被某用户角色引用 | 1) `PUT /system/menu` 体 `{menuId:1201,menuName:"用户查询"}`<br>2) 查库与权限缓存版本 | HTTP 200；`code="00000"`；`sys_menu(1201).menu_name="用户查询"`；引用该权限码用户的权限版本号 `INCR`（缓存键含新版本）；执行后改回原名 |
| TC-131 | AC-F38-2 | P0 | 菜单 `1200` 下有 7 个子节点 | 1) `PUT /system/menu` 体 `{menuId:1200,menuType:"F"}` | HTTP 409；`code="A0204"`；`msg` 含"存在子节点"；`sys_menu(1200).menu_type` 仍为 `C` |

---

## 7. 数据权限（TC-132 ~ TC-142）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-132 | AC-25-1 | P0 | `a_dev`（scope 5）创建商品 P1；同部门 `a_other`（scope 5）创建 P2 | 1) `a_dev` `GET /demo/product/page?pageSize=100` | HTTP 200；`code="00000"`；`data.list` 仅含 P1（`productId` 逐一比对）；`data.total=1`；响应无任何错误提示。**字段口径（D-QA-05）**：`data_scope=5` **只按 `create_by = 当前用户`** 判定，与 `dept_id` 无关（P1/P2 同部门但创建人不同） |
| TC-133 | AC-25-2 | P0 | 同上 | 1) `a_dev` `GET /demo/product/{P2}` | HTTP 403；`code="A0304"`；`msg="该数据不在您的数据权限范围内"`；响应体不含 P2 的 `productName`／`price`／`stock` 任何业务字段 |
| TC-134 | AC-25-3 | P0 | 同上 | 1) `a_dev` `PUT /demo/product` 体 `{productId:P2,productName:"改名"}`<br>2) 查 `demo_product(P2)` | HTTP 403；`code="A0304"`；`demo_product(P2).product_name` 未变化（DB 断言） |
| TC-135 | AC-25-4 | P0 | 同上 | 1) `a_dev` `DELETE /demo/product/{P2}`<br>2) 查 `demo_product(P2)` | HTTP 403；`code="A0304"`；`demo_product(P2).del_flag` 仍为 `0` |
| TC-136 | AC-25-5 | P0 | `a_mgr`（scope 3，部门 1004） | 1) `GET /demo/product/page?pageSize=100` | HTTP 200；返回数据 `deptId` 全部等于 `1004`；`total` 等于 `dept_id=1004` 且 `tenant_id=1` 的商品数。**字段口径（D-QA-05）**：`data_scope=3/4` **只按 `dept_id`** 判定（`3`=本部门，`4`=本部门及子孙，由 `sys_dept.ancestors` 展开），与 `create_by` 无关 |
| TC-137 | AC-26-1 | P0 | 用户 `multi` 有角色 R1（scope 3，部门 1004）与 R2（scope 2，自定义 `[1002]`） | 1) `multi` `GET /demo/product/page?pageSize=100` | HTTP 200；返回数据 `deptId ∈ {1002, 1004}`（并集，非交集）；不含 `dept_id=1001/1003` 的记录 |
| TC-138 | AC-26-2 | P0 | `multi` 追加角色 R3（scope 1） | 1) `multi` `GET /demo/product/page?pageSize=100` | HTTP 200；返回本租户**全部**商品（`total` = 租户 A 商品总数），不再受 1002／1004 限制 |
| TC-139 | AC-26-3 | P1 | `multi` 的 R1 被停用（`status=1`） | 1) `multi` `GET /demo/product/page?pageSize=100` | HTTP 200；返回数据**不含** `dept_id=1004` 的记录（停用角色不参与合并） |
| TC-140 | AC-26-4 | P1 | `multi` 全部角色被移除 | 1) `multi` `GET /demo/product/page?pageSize=100`<br>2) `GET /demo/product/{任一}` | 第 1 步 HTTP 200、`data.list=[]`、`total=0`（空集，**不是全部数据**）；第 2 步 HTTP 403 `code="A0304"` |
| TC-141 | AC-F43-1 | P0 | 查询方法标注 `@DataScope(deptColumn="dept_id", userColumn="create_by")`；`a_mgr`（scope 3）已登录 | 1) `a_mgr` `GET /demo/product/page`<br>2) 打开 DEBUG SQL 日志 | HTTP 200；SQL 日志中 WHERE 子句**同时**包含 `tenant_id = 1` 与 `dept_id IN (...)`（顺序为 tenant 条件在前、数据权限在后，AND 连接） |
| TC-142 | AC-F43-2 | P0 | 注解声明的字段在目标表中不存在（dev 提供临时探针方法或按 tech-spec 注入） | 1) 调用该方法 | HTTP 500；`code="A0100"`；`msg="系统繁忙，请稍后重试"`（固定文案）；服务端 ERROR 日志含缺失字段名（**不得静默忽略过滤**）；响应体不含堆栈／SQL |

---

## 8. 多租户隔离与租户生命周期（TC-143 ~ TC-154）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-143 | AC-27-1 | P0 | `a_admin` 会话（`tenantId=1`）；`b_admin` 的 `userId=201`（`tenant_id=2`） | 1) `a_admin` `GET /system/user/201` | HTTP 403；`code="A0302"`；`msg="无权访问其他租户的数据"`；响应体不含 `b_admin` 的 `username`／`nickname`／`phone` 任何字段；`data=null` |
| TC-144 | AC-27-2 | P0 | 同上 | 1) `a_admin` `PUT /system/user` 体 `{userId:201,nickname:"被改"}`<br>2) 以 `admin` 平台视角查 `sys_user(201)` | HTTP 403；`code="A0302"`；`sys_user(201).nickname` 未变化（DB 断言） |
| TC-145 | AC-27-3 | P0 | `a_admin` 会话 | 1) `POST /system/user` 体额外携带 `"tenantId":2`<br>2) 查 `sys_user` | HTTP 400；`code="A0220"`；`msg="请求包含非法的租户标识"`；`sys_user` 中不存在 `tenant_id=2` 的新增行 |
| TC-146 | AC-27-4 | P0 | `a_admin` 会话（`tenantId=1`） | 1) 请求头加 `X-Tenant-Id: 2` 调 `GET /system/user/page?pageSize=100`<br>2) 查服务端日志 | HTTP 200；返回数据全部 `tenant_id=1`（请求头被忽略，Session 为准）；服务端产生 1 条 WARN 安全日志，内容含"租户头不一致" |
| TC-147 | AC-27-5 | P0 | 无会话 | 1) 仅带 `X-Tenant-Id: 2`（无 `X-Internal-Sign`）请求 `GET /system/user/page` | HTTP 401；`code="A0230"`；`data=null`；不返回任何数据 |
| TC-148 | AC-27-6 | P1 | 已发生 TC-143 的越权尝试 | 1) 检索服务端日志（WARN/安全事件） | 存在 1 条记录，含请求路径、会话 `tenantId=1`、目标数据 ID `201`、错误码 `A0302`（D-16：写 WARN 日志，不入库） |
| TC-149 | AC-28-1 | P0 | `a_admin` 已登录（会话有效）；租户 A `status=0` | 1) `admin` `PUT /system/tenant/status` 体 `{tenantId:1,status:"1"}`<br>2) 查 Redis 会话键 | HTTP 200；`code="00000"`；`sys_tenant(1).status=1`；`a_admin` 的会话键**仍然存在**（不主动删除，D-07） |
| TC-150 | AC-28-2 | P0 | 租户 A 已停用，`a_admin` 会话仍存在 | 1) `a_admin` `GET /system/user/page` | HTTP 403；`code="A0303"`；`msg="所属租户已被停用，请联系平台管理员"`；`data=null`；前端**不跳转**登录页、停留并提示（手工核对） |
| TC-151 | AC-28-3 | P0 | 租户 A 已停用 | 1) 用 `tenantA` + 正确账号密码 `POST /auth/login` | HTTP 403；`code="A0303"`；未创建新会话键 |
| TC-152 | AC-28-4 | P1 | 租户 A 已停用 | 1) `a_admin` `POST /auth/logout`<br>2) 查 Redis | HTTP 200；`code="00000"`；会话键被删除 |
| TC-153 | AC-28-5 | P1 | 租户 A 停用后又启用（`status=0`），`a_admin` 会话未过期 | 1) `a_admin` 用原会话 `GET /system/user/page` | HTTP 200；`code="00000"`（会话恢复可用） |
| TC-154 | AC-28-6 | P1 | 租户 A 已停用 | 1) `admin`（`tenant_id=0`）`GET /system/tenant/page` | HTTP 200；`code="00000"`（平台租户不受其它租户停用影响） |

---

## 9. 多数据源（TC-155 ~ TC-167）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-155 | AC-29-1 | P0 | profile=`rw`（读写分离开启，`rw.enabled=true`） | 1) `POST /demo/product` 新增商品（记 productId）<br>2) **同一请求链路内**（或在 `lag-tolerance-ms` 窗口内）`GET /demo/product/{productId}` | 两次均 HTTP 200；第 2 步返回的 `productName` 与写入值完全一致（写后读走主库，`RwContext` 写标记生效） |
| TC-156 | AC-29-2 | P1 | 同一数据集；分别以 `shared`（关闭读写分离）与 `rw` 启动 | 1) 两次相同条件 `GET /demo/product/page?pageSize=100` | 两次 `data.total` 相同；`data.list` 的元素 `productId` 顺序一致 |
| TC-157 | AC-29-3 | P1 | profile=`rw`；从库停止服务（把 `slave` 指向不存在端口/库） | 1) `GET /demo/product/page` | HTTP 503；`code="A0110"`；`msg="服务暂不可用，请稍后重试"`（不降级到主库读、不返回 200） |
| TC-158 | AC-29-4 | P1 | 从库停止服务 | 1) `POST /demo/product` 新增商品 | HTTP 200；`code="00000"`（写走主库不受影响） |
| TC-159 | AC-30-1 | P0 | profile=`full`；`demo` 模块配置独立库并已建表 | 1) 商品管理页执行增／删／改／查 4 类操作<br>2) 查独立库 `demo_product` | 4 类操作均 HTTP 200；数据落在 `mtrbac_demo` 库的 `demo_product`（DB 断言）；菜单"接入示例"可见 |
| TC-160 | AC-30-2 | P0 | `demo` 模块独立库未配置（`demo.enabled=true` 但键不存在，`strict=true`） | 1) `GET /demo/product/page`<br>2) `GET /system/user/page` | 第 1 步 HTTP 503；`code="A0110"`；第 2 步 HTTP 200（其它模块不受影响）；服务端日志含缺失数据源键名 |
| TC-161 | AC-30-3 | P0 | `full` 形态；`a_admin` 会话 | 1) `a_admin` `GET /demo/product/{PB1}`（租户 B 的商品） | HTTP 403；`code="A0302"`；响应体不含 PB1 业务字段（换库后租户隔离依然生效） |
| TC-162 | AC-31-1 | P0 | profile=`full`（共享 + 读写分离 + 模块独立库） | 1) 启动后端<br>2) `GET /actuator/health`<br>3) 检索启动日志 | 进程存活；第 2 步 `{"status":"UP"}`；启动日志无 `ERROR` 级记录（含无 `CannotFindDataSourceException`） |
| TC-163 | AC-31-2 | P0 | 同上 | 1) 执行冒烟：登录 → 建租户 → 建用户 → 授权 → 菜单可见 → 数据范围生效（`run-crud.ps1`） | 每一步 HTTP 200 且断言通过；冒烟记录（请求/响应）留档 |
| TC-164 | AC-31-3 | P0 | 同上 | 1) 执行跨租户越权用例集（`run-security.ps1`） | 100% 返回 HTTP 403 `code="A0302"`；响应无对方业务字段 |
| TC-165 | AC-31-4 | P1 | 同上 | 1) 连续并发 100 次跨租户请求（A/B 交替，`ForEach-Object -Parallel` 或 8 线程池） | 无任何一次返回对方租户数据；服务端无线程串租户记录（`TenantAwareTaskDecorator` 清理生效）；成功 100／100 |
| TC-166 | AC-F49-1 | P1 | 异步任务显式传递租户上下文（`tenantId=1`） | 1) 触发异步写操作日志<br>2) 查 `sys_oper_log` | 落库日志 `tenant_id=1` |
| TC-167 | AC-F49-2 | P1 | 异步任务未传递租户上下文 | 1) 触发该异步任务 | 任务被拒绝执行；服务端记 ERROR（`TenantContextMissingException` 或其包装，断言**根因**，P-07）；`sys_oper_log` 中无 `tenant_id=0` 的新增业务数据 |

---

## 10. 审计（TC-168 ~ TC-176）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-168 | AC-32-1 | P1 | 发生 1 次成功登录（`a_admin`） | 1) `a_admin` 调 `GET /monitor/login-log/page?pageSize=10`<br>2) 查 `sys_login_log` | HTTP 200；新增 1 条：`status=0`、`tenant_id=1`、`username="a_admin"`、`ipaddr`／`browser`／`os` 非空、`login_time` 为服务端时间（与当前时间差 ≤ 5 分钟） |
| TC-169 | AC-32-2 | P1 | 发生 1 次密码错误（`a_admin`） | 1) 查询登录日志（`status=1`） | 新增 1 条 `status=1`，`msg` 含 `A0233` |
| TC-170 | AC-32-3 | P0 | 租户 A 与 B 均有登录记录 | 1) `a_admin` `GET /monitor/login-log/page?pageSize=100` | HTTP 200；返回记录 `tenantId` 全部为 `1`；不含 `tenant_id=2` 的记录 |
| TC-171 | AC-32-4 | P1 | 模拟日志表写入异常（dev 提供故障开关或临时改表名） | 1) 执行登录<br>2) 查服务端日志 | 登录仍返回 HTTP 200 `code="00000"`；服务端存在 1 条 ERROR 日志（审计降级不阻塞登录）；会话正常创建 |
| TC-172 | AC-32-5 | P1 | — | 1) `GET /monitor/login-log/page?beginTime=2026-01-01 00:00:00&endTime=2026-04-02 00:00:00`（跨度 91 天） | HTTP 400；`code="A0200"`；`msg` 含时间跨度提示 |
| TC-173 | AC-33-1 | P1 | `a_admin` 新增 1 个用户 | 1) `GET /monitor/oper-log/page?pageSize=10`（轮询 3 次 × 1s）<br>2) 查 `sys_oper_log` | HTTP 200；新增 1 条：`title="用户管理"`、`business_type=1`、`oper_name="a_admin"`、`status=0`、`cost_time ≥ 0`、`tenant_id=1` |
| TC-174 | AC-33-2 | P0 | 执行重置密码操作（TC-076） | 1) 查该条 `sys_oper_log.oper_param` | 不含明文新密码；密码字段值为 `***` |
| TC-175 | AC-33-3 | P2 | 新增用户时 `remark` 传入 2500 字符 | 1) 查该条 `oper_param` | 字段长度恰为 **2000**（`SensitiveMasker.MAX_LENGTH`，与 `varchar(2000)` 对齐） |
| TC-176 | AC-33-4 | P1 | 业务方法抛唯一约束冲突（重复新增同名用户） | 1) 查该条 `sys_oper_log` | `status=1`；`error_msg` 含错误码 `A0201` |

---

## 11. 前端（TC-177 ~ TC-184）

> 说明：前端无测试框架可用（`node_modules` 无 vitest/playwright，见 `test-plan.md` R-QA-01），以下为**手工用例**，执行时附浏览器控制台输出与截图。

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-177 | AC-34-1 | P0 | 会话已过期（`DEL mt:sess:1:{sid}` 或等 30 分钟） | 1) 在业务页点击任意查询按钮<br>2) 观察页面 | 接口返回 HTTP 401 `A0230`；前端清空 `localStorage`／Pinia 用户态与路由缓存；跳转 `/login`；页面提示"登录状态已失效，请重新登录" |
| TC-178 | AC-34-2 | P0 | 用户缺某权限码（`a_dev` 直接调无权限接口） | 1) 触发该请求<br>2) 观察页面 | 接口返回 HTTP 403 `A0301`；前端停留当前页并弹出"您没有该操作的权限"；**不跳转**、**不清空**登录态（`localStorage` 中 token 仍在） |
| TC-179 | AC-34-3 | P0 | 触发跨租户访问（`a_admin` 用页面 URL 直接访问租户 B 用户详情） | 1) 观察页面与控制台网络 | 接口返回 403 `A0302`；前端提示"无权访问其他租户的数据"；不跳转；控制台／埋点上报 1 条前端安全事件 |
| TC-180 | AC-34-4 | P1 | 会话有效，处于业务页 | 1) 按 F5 刷新 | 重新拉取路由成功；当前页面正常渲染；无白屏、无 404 路由（`vue-router` 无 warning）；`next({...to, replace:true})` 重放生效 |
| TC-181 | AC-F53-1 | P1 | 打开 `/login` | 1) 输入 `tenantA`／`a_admin`／正确密码／验证码并提交 | 跳转首页；首页 URL 等于该用户第一个有权限的 `C` 菜单路由（按 `order_num` 取第一个） |
| TC-182 | AC-F53-2 | P1 | 同上 | 1) 提交错误密码 | 停留 `/login`；表单下方展示"账号或密码错误"；不跳转；表单值保留、验证码已刷新 |
| TC-183 | AC-F55-1 | P1 | `a_admin`（拥有全部 `system:*` 权限）登录 | 1) 依次打开租户／用户／角色／菜单／部门／个人中心 6 个页面 | 每页均渲染列表、分页器与对应操作按钮；无 404；控制台无报错（`console.error` 计数为 0） |
| TC-184 | AC-F55-2 | P1 | 接口返回空列表（如新建租户无用户时打开用户管理页） | 1) 打开用户管理页 | 展示空数据状态（表格空态 + 文案）；不白屏、不报错；分页器显示 0 条 |

---

## 12. 工程化（TC-185 ~ TC-196）

| 编号 | 关联 AC | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-185 | AC-35-1 | P0 | 新增 `demo` 模块（1 表 + 1 Controller/Service/Mapper），未改动 `framework` | 1) 启动应用 | 启动成功；启动期表结构校验通过（`demo_product` 含 `tenant_id`；唯一索引 `uk_tenant_product_code (tenant_id, product_code, del_flag)` 以 `tenant_id` 为最左前缀）；日志无 `TableVerifyException` |
| TC-186 | AC-35-2 | P0 | 临时移除 `demo_product.tenant_id`（测试库执行 `ALTER TABLE ... DROP COLUMN`，仅 `mtrbac` 库） | 1) 启动应用 | 启动失败；错误信息列出缺失 `tenant_id` 的表名 `demo_product`；进程退出码非 0；恢复列后重启成功 |
| TC-187 | AC-35-3 | P0 | 租户 A 与 B 各有商品数据 | 1) 分别以 A、B 租户用户查询 `GET /demo/product/page` | A 用户仅见 A 数据、B 用户仅见 B 数据；`demo` 模块内**无任何手写 `tenant_id` 过滤代码**（`grep tenant_id mt-plus/mt-demo` 仅命中实体基类继承，无手写 WHERE） |
| TC-188 | AC-35-4 | P0 | 用户无 `demo:product:add` | 1) 直接 `POST /demo/product` | HTTP 403；`code="A0301"`；`demo_product` 行数不变 |
| TC-189 | AC-35-5 | P0 | 完成 TC-185 | 1) 对比 `mt-framework` 模块版本差异（`git diff`／文件清单对比） | `framework` 模块源码零改动（仅新增 `demo` 模块与 profile 配置）；diff 为空 |
| TC-190 | AC-F57-1 | P0 | 任意成功接口 | 1) 调用并解析响应 JSON | 响应体字段集合**恰为** `{code,msg,data,traceId}`（无 `success`、无 `timestamp` 等多余字段，P-04）；`code="00000"`；响应头 `X-Trace-Id` 与 `traceId` 一致 |
| TC-191 | AC-F57-2 | P0 | 分页接口（如 `/system/user/page`） | 1) 调用并检查 `data` | `data` 包含 `total`／`pageNum`／`pageSize`／`list` 四个字段；`pageNum`／`pageSize` 与请求回显一致 |
| TC-192 | AC-F58-1 | P0 | 触发未捕获运行时异常（dev 提供探针端点或注入） | 1) 调用接口 | HTTP 500；`code="A0100"`；`msg="系统繁忙，请稍后重试"`（**固定文案**，P-06）；响应体不含堆栈、SQL、表名 |
| TC-193 | AC-F58-2 | P0 | 触发唯一约束冲突（重复新增同名租户） | 1) 调用新增接口 | HTTP 409；`code="A0201"`；`msg` 为 PRD 文案；响应体不含数据库原始错误信息（无 `Duplicate entry`、无索引名） |
| TC-194 | AC-F59-1 | P1 | 应用启动完成（非 prod profile） | 1) `GET /v3/api-docs`<br>2) `GET /swagger-ui/index.html` | 第 1 步 HTTP 200，JSON 含租户／用户／角色／菜单／部门／认证分组；第 2 步 HTTP 200 |
| TC-195 | AC-F61-1 | P1 | 空库（仅 `mtrbac` 库，已确认无表） | 1) 执行 `db-schema.sql` + `seed-data.sql`（`--default-character-set=utf8mb4`）<br>2) 查表行数 | 执行成功；`sys_tenant` 含 `tenant_id=0`；`sys_user` 含 `username='admin'`；`sys_role` 4 行；`sys_menu` **63** 行（平台）；`sys_role_menu` 模板 **128** 行；中文无乱码（`个人中心`） |
| TC-196 | AC-F61-2 | P1 | 已执行过一次（TC-195 之后） | 1) 再次执行两个脚本<br>2) 查四张表行数 | 执行成功（无主键／唯一键冲突）；`sys_tenant`／`sys_user`／`sys_role`／`sys_menu` 行数与第一次一致 |

---

## 13. 踩坑回归用例（P-01 ~ P-23，每条坑至少 1 条）

> 来源：`docs/03-dev/dev-log.md` §3。这些坑在 G3/B1/B2 已修，G4 每轮回归必须重跑，防止"修好又坏"。
> **P-20/P-21/P-22 是"以为防住了其实没防住"的静默缺陷，优先级一律 P0，且必须断言具体业务码（不能只断言 403）。**

| 编号 | 关联坑 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-REG-01 | P-01 数据源主库找不到 | P0 | 分别以 `h2`／`mysql,shared`／`mysql,rw`／`mysql,full` 启动 | 1) 启动后检索日志关键字 `CannotFindDataSourceException`／`can not find primary datasource`<br>2) 检索 `spring.datasource.dynamic.primary` 配置 | 4 次启动日志均 **0 命中**；每个 profile 均使用 `dynamic.primary=master` + `datasource.master.*` 结构，**无**只写 `spring.datasource.url` 的 profile |
| TC-REG-02 | P-02 中文乱码 | P0 | 已执行 seed | 1) 查 `sys_menu` 中 `menu_id=1800` 的 `menu_name`<br>2) 查 `sys_dept` 任一中文名称<br>3) 检查各 profile 是否显式配置 `spring.sql.init.encoding: UTF-8` | 第 1 步恰为 `个人中心`（非"涓汉涓績"）；第 2 步中文正常；第 3 步全部 profile 均已显式配置；MySQL 侧执行脚本使用 `--default-character-set=utf8mb4` |
| TC-REG-03 | P-03 `*IT` 未被执行 | P0 | 已跑 `mvn -o clean verify` | 1) 打开 surefire 报告，统计 `Tests run` 总数<br>2) 确认 `AuthFlowIT`／`SessionLifecycleIT`／`TenantIsolationIT`／`DataPermissionOrderTest`／`TableStructureVerifierIT`／`DemoUnavailableIT` 均出现在报告中 | `Tests run` 总数 ≥ 129（102 已交付 + 27 补测）且与预期一致；6 个 `*IT`／`*Test` 类**全部**被收集（不是只看 BUILD SUCCESS） |
| TC-REG-04 | P-04 响应体多出 `success` | P0 | 任一成功接口与任一失败接口 | 1) 解析响应 JSON 的键集合 | 键集合恰为 `{code,msg,data,traceId}`；**不含** `success`（P-04 回归点） |
| TC-REG-05 | P-05 布尔字段名被推导 | P0 | `admin` 已登录 | 1) `GET /auth/me` 解析 `data` 键<br>2) `POST /auth/login` 解析 `data` 键 | 两次均出现 `isPlatformAdmin`；**不出现** `platformAdmin`；前端按 `isPlatformAdmin` 读取成功 |
| TC-REG-06 | P-06 5xx 泄漏内部信息 | P0 | 可触发 5xx 的环境（TC-192／TC-035／TC-142） | 1) 收集所有 5xx 响应体<br>2) 全文检索堆栈／SQL／表名关键字 | 每个 5xx 的 `msg` **恒等于** PRD 固定文案（`A0100`→"系统繁忙，请稍后重试"、`A0101`→"数据处理失败，请稍后重试"、`A0110`→"服务暂不可用，请稍后重试"）；响应体不含 `Exception`／`select`／`sys_`／`at com.` 等字样；细节仅出现在服务端日志 |
| TC-REG-07 | P-07 MyBatis 异常被包装 | P1 | 触发"无租户上下文"场景（TC-167） | 1) 检查断言写法：是否断言根因（`hasRootCauseInstanceOf`／日志根因）<br>2) 检查测试报告中该用例是否通过 | 断言针对**根因**而非最外层 `MyBatisSystemException`；相关用例（`TenantContextTest`／TC-167）通过；新增用例不得断言最外层类型 |
| TC-REG-08 | P-08 会话与缓存两套存储混淆 | P0 | 已登录 1 个会话、已生成 1 个验证码 | 1) 会话存在性用 `GET /auth/me` 断言（走 `SessionStore`）<br>2) 验证码存在性用 `GET /auth/captcha` + 登录一次性校验（走 `CacheStore`） | 两类断言各自成立：会话键在 `mt:sess:*`、验证码在 `mt:captcha:*`；用例中不出现"用 CacheStore 断言会话"的写法 |
| TC-REG-09 | P-09 构建文件被占用 | P1 | 上一轮冒烟启动的 java 进程仍在 | 1) 先 `Stop-Process` 掉 `*mt-admin*`<br>2) `mvn -o clean verify` | 第 1 步后无 `mt-admin` 进程；第 2 步 BUILD SUCCESS，无"另一个程序正在使用此文件"错误 |
| TC-REG-10 | P-10 数据权限 Handler 签名 | P1 | 依赖为 MP 3.5.12 | 1) `javap` 复核 `MultiDataPermissionHandler` 三参签名<br>2) 跑 `DataPermissionOrderTest` | 签名含 `(Table, Expression, String)`；`DataPermissionOrderTest` 8 例全绿；未回退到两参 `DataPermissionHandler` |
| TC-REG-11 | P-11 jsqlparser artifact 位置 | P1 | — | 1) `mvn -o dependency:tree` 检索 `mybatis-plus-jsqlparser` | 依赖树中存在 `mybatis-plus-jsqlparser:3.5.12`；启动无 `NoClassDefFoundError: MultiDataPermissionHandler` |
| TC-REG-12 | P-12 数据权限条件静默不注入 | P0 | `a_mgr`（scope 3）已登录；DEBUG SQL 日志开启 | 1) `a_mgr` `GET /demo/product/page`<br>2) 抓取实际 SQL | SQL 的 WHERE **同时**含 `tenant_id = ?` 与 `dept_id IN (...)`；仅断言"返回行数变少"不算通过（P-12：行数断言发现不了静默失效，必须断言 SQL 片段） |
| TC-REG-13 | P-13 `strict` 未开启静默回落 | P0 | 所有 profile 配置文件 | 1) 检索每个 profile 的 `spring.datasource.dynamic.strict`<br>2) 执行 TC-160 | 每个 profile 均显式为 `true`；TC-160 返回 503 `A0110`（若返回 200 说明静默回落主库，判 P0 缺陷） |
| TC-REG-14 | P-14 降级只覆写一条路径 | P1 | `SafeRoutingDataSource` 生效 | 1) 注入从库故障（TC-157）<br>2) 注入未配置数据源键（TC-160）<br>3) 注入非数据源类异常（如业务 NPE） | 前两步均降级为 `503 A0110`；第 3 步返回 `500 A0100`（**不被吞成 503**，即不吞其它异常） |
| TC-REG-15 | P-15 拦截器循环依赖 | P0 | 任一 profile | 1) 启动应用<br>2) 检索日志 `BeanCurrentlyInCreationException`／`sqlSessionFactory` | 启动成功；日志 0 命中；`MybatisPlusConfig` 对 `DataScopeService` 使用 `ObjectProvider`／`@Lazy`（代码复核） |
| TC-REG-16 | P-16 数据权限缓存污染 | P0 | 用例间会改角色绑定／数据范围 | 1) 改角色数据范围为 `3` 后**立即**用绑定用户查列表（不等待 300s TTL）<br>2) 改回 `5` 后立即再查 | 两次结果都**立刻**反映新范围（说明版本号 `INCR` 生效）；不出现"后续用例复用前面结果"的现象；造数脚本改角色后必须触发失效（`run-crud.ps1` 已实现） |
| TC-REG-17 | P-17 文件 BOM | P0 | 全部新增／修改文件 | 1) 运行 BOM 检查（`dev-log.md` §5 脚本）覆盖 `*.md`／`*.ps1`／`*.sql`／`*.java`／`*.yml` | 输出 `BOM:` 行数为 **0**；`javac` 无"非法字符: '\ufeff'"；本阶段 `docs/04-qa/**` 全部无 BOM |
| TC-REG-18 | P-18 `@DS` 标在 Mapper 不生效 | P0 | profile=`full`；`demo` 模块已接入 | 1) 检查 `@DS` 标注位置（应为 Service 实现方法／专用 DAO 组件，**Mapper 接口上不得有**）<br>2) 新增 1 条商品后用 SQL 捕获或库名断言确认数据落在 `mtrbac_demo`<br>3) 查 `mtrbac` 库的 `demo_product` 行数不变 | ① `@DS` 仅出现在 Service 层；② 数据确实写入独立库（**不接受"注解存在"作为证据**）；③ 主库无该商品行（若主库也有行 = 静默写错库，判 P0） |
| TC-REG-19 | P-19 `repackage` 执行两次 | P2 | `mvn -o clean verify` 已跑 | 1) 检索构建日志中 `spring-boot-maven-plugin` 的 `repackage` 次数 | `repackage` 仅出现 **1 次**（无 `repackage (repackage)` 重复绑定）；jar 时间戳只有一次替换 |
| TC-REG-20 | P-20 跨租户被判成 `A0301` | P0 | `a_admin`（有本租户全部 `system:*`）已登录；租户 B 存在角色／菜单／部门／商品 | 1) `a_admin` 依次 `GET /system/user/201`、`/system/role/{B角色}`、`/system/menu/{B菜单}`、`/system/dept/{B部门}`、`/demo/product/{B商品}`<br>2) 逐个记录业务码 | 5/5 全部 `403` + **`code="A0302"`**（**不得**是 `A0301`）；`data=null`；目标数据未变。若出现 `A0301` 说明 `internalProbe` 探测被 platformAdmin 门槛拦回（P-20 复发） |
| TC-REG-21 | P-21 请求体伪造 `tenantId` 未被拦截 | P0 | `a_admin` 已登录；租户 B 的 `tenantId=2` | ① DTO **有** `tenantId` 业务字段的接口（`POST /auth/tenant/switch`）：传合法值 → 期望 200（不得误报 `A0220`）<br>② DTO **无** `tenantId` 组件的接口（新增用户／角色／部门／菜单／字典／商品）：请求体各带 `"tenantId":2` → 期望 `400 A0220`<br>③ 请求体为 Map／嵌套结构：`{"user":{"tenantId":2,...}}`、`{"data":{"tenantId":2},...}` → 期望 `400 A0220` | ②③ 共 9 次全部 `400` + `code="A0220"` + `msg="请求包含非法的租户标识"` + `data=null`；6 张表均无 `tenant_id=2` 新增行；① 必须 200（防误伤）。**任一形态返回 200 = P0 数据篡改风险** |
| TC-REG-22 | P-22 同租户超范围被判成 `A0302` | P0 | 同租户 A 内：`a_dev`（dept 1003，scope 5）与 `a_other`（dept 1003）分属不同创建人；`a_mgr`（dept 1004，scope 3） | 1) `a_dev` `GET /demo/product/{P2}`（P2 由 `a_other` 创建，同租户不同创建人）<br>2) `a_mgr` `GET /demo/product/{P1}`（P1 属 dept 1003，同租户不同部门）<br>3) 记录业务码 | 两次均 `403` + **`code="A0304"`**（**不得**是 `A0302`）；`msg="该数据不在您的数据权限范围内"`；目标数据未变。四类判定顺序固定为：范围内 → 跨租户 `A0302` → 本租户超范围 `A0304` → 不存在 `A0203` |
| TC-REG-23 | P-23 租户开通时 `TenantContextMissingException` | P0 | 平台管理员已登录 | 1) 连续开通 3 个租户（编码唯一）<br>2) 查服务端日志与响应 | 3 次均 `200` + `code="00000"`；无 `MyBatisSystemException`／`TenantContextMissingException`（根因断言，P-07）；日志无 ERROR；模板授权查询在 `runAs(0)` 作用域内执行 |
| TC-REG-24 | DEP-1~DEP-7 部署硬约束 | P0 | 三份 profile 配置文件 | 1) 逐条核对 `strict: true`、`dynamic.primary=master`、`sql.init.encoding=UTF-8`、`cache/session.store=redis`（多实例）、Redis `database=5`、`internal.secret` 非默认值、端口 8090 | 7/7 全部符合；`strict` 缺失或为 `false` → 判 P0（会导致"以为在模块库、实际写主库"的静默数据错位） |

---

## 14. 字典模块补充用例（CR-01 复查 + D-21 授权）

> `user-stories.md` 的 196 条 AC 未覆盖 F-64（P2），但 `02-design/gate-review.md` CR-01 明确要求"G4 用例覆盖字典 CRUD"，且 D-21 要求 `tenant_admin` 获得 1600~1603。

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-DICT-01 | D-21 | P0 | 模板数据已初始化（`tenant_id=0`） | 1) 查 `sys_role_menu` 中 `tenant_admin` 角色（`role_id=2`）的 `del_flag=0` 行<br>2) 查其是否含 `1600`／`1601`／`1602`／`1603` | 授权行数为 **40**；含 `1600~1603` 四条；`sys_role_menu` 模板总行数 = **98** |
| TC-DICT-02 | CR-01 / F-64 | P1 | `a_admin` 已登录租户 A | 1) `POST /system/dict/type` 体 `{dictType:"qa_gender",dictName:"性别",status:"0"}`<br>2) `GET /system/dict/type/page?pageSize=10`<br>3) `PUT /system/dict/type` 改名<br>4) `DELETE /system/dict/type/{id}` | 4 步均 HTTP 200 `code="00000"`；第 2 步列表含该类型；第 3 步 `sys_dict_type.dict_name` 已更新；第 4 步 `del_flag=2`；`sys_oper_log` 分别记录 `business_type=1/2/3` |
| TC-DICT-03 | CR-01 / F-64 | P1 | 已存在字典类型 `qa_gender` | 1) `POST /system/dict/data` 新增 2 个字典项<br>2) `GET /system/dict/data/list?dictType=qa_gender`<br>3) `GET /system/dict/data/page?dictType=qa_gender`<br>4) 编辑、删除字典项 | 增删改查均 200；`list` 返回 2 条且按 `sort` 升序；分页 `total=2`；删除后 `del_flag=2` |
| TC-DICT-04 | 越权 | P0 | `a_dev`（无 `system:dict:*`）已登录；已知租户 B 的 `dictTypeId` | 1) `a_dev` `GET /system/dict/type/page`<br>2) `a_dev` `POST /system/dict/type`<br>3) `a_admin` `PUT /system/dict/type` 体含租户 B 的 `dictTypeId` | 1) 403 `A0301`；2) 403 `A0301` 且 `sys_dict_type` 行数不变；3) 403 `A0302` 且租户 B 数据未变 |
| TC-DICT-05 | F-62 | P1 | 字典表已建 | 1) 检查 `sys_dict_type`／`sys_dict_data` 结构<br>2) 移除其中一表的 `tenant_id` 后启动 | 1) 两表均含 `tenant_id` + 5 个审计字段；唯一索引 `(tenant_id, dict_type, del_flag)` 与 `(tenant_id, dict_type, dict_value, del_flag)` 以 `tenant_id` 为最左前缀；2) 启动失败并点名该表 |

---

## 15. 性能冒烟用例（N-01 / N-02，仅冒烟不压测）

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-PERF-01 | N-01 | P1 | E2 环境；`admin` 凭据可用 | 1) `run-smoke.ps1 -Perf`：串行 20 次登录，记录每次耗时<br>2) 取 P95 | 登录接口 P95 ≤ **500ms**；失败次数 0 |
| TC-PERF-02 | N-01 / N-03 | P1 | 造数：单租户 1 万行用户（或 10 万条操作日志） | 1) 串行 20 次 `GET /system/user/page?pageSize=100`<br>2) 取 P95 | 列表接口 P95 ≤ **800ms**；`total` 正确；分页返回条数 = `pageSize` |
| TC-PERF-03 | N-02 | P1 | E2 环境 | 1) 50 并发登录（`ForEach-Object -Parallel -ThrottleLimit 50`，不同账号或同账号不同租户）<br>2) 统计成功／失败数 | 成功 50／50，失败 0；同账号会话数不超过 `session.max.concurrent=5` |

---

## 16. 覆盖率统计表（196 条 AC 逐条对应）

### 16.1 汇总

| 项 | 数值 |
|---|---|
| AC 总数（`user-stories.md` §1~§11） | **196** |
| 已转为用例的 AC | **196** |
| 未覆盖 AC | **0** |
| AC 用例数（TC-001 ~ TC-196） | 196 |
| 补充用例（AC 之外，共 **49**） | 踩坑回归 **24**（TC-REG-01~24，覆盖 P-01~P-23 + DEP-1~7）+ 字典 **5**（TC-DICT-01~05）+ 性能冒烟 **3**（TC-PERF-01~03）+ 越权矩阵补充 **10**（TC-XT-01~05 跨租户 5 资源、TC-XR-01~05 范围外/正向对照）+ D-B2-01 链路 **1**（TC-B2-01）+ 权限时效性 **3**（TC-PERM-01~03）+ 会话墓碑三码区分 **3**（TC-SESS-01~03） |
| 用例总数 | **245** |
| 优先级分布 | 196 条 AC 用例：P0 = **120**、P1 = **72**、P2 = **4**；49 条补充用例：P0 = **32**、P1 = **16**、P2 = **1**；**合计 P0 = 152／P1 = 88／P2 = 5** |
| 待裁决阻塞 | **0 条（已清零）**：D-QA-01（授权行数；**现行 65**，见 `seed-data` v1.2）／D-QA-02（停用→`A0236`+会话墓碑）／D-QA-03（统一 `mt:sess:*`）／D-QA-04（`/auth/perms` 返回 C+F 共 8 码）／D-QA-05（scope3/4 按 `dept_id`、scope5 按 `create_by`）均已于 2026-12-09 裁定，相关用例 TC-031／TC-071／TC-072／TC-120／TC-132／TC-136 全部按现行契约改写 |

### 16.2 按模块分布

| 模块 | 用例区间 | AC 数 | P0 | P1 | P2 |
|---|---|---|---|---|---|
| 认证与会话 | TC-001 ~ TC-026 | 26 | 16 | 9 | 1 |
| 租户 | TC-027 ~ TC-052 | 26 | 14 | 12 | 0 |
| 组织 | TC-053 ~ TC-060 | 8 | 4 | 3 | 1 |
| 用户 | TC-061 ~ TC-095 | 35 | 24 | 11 | 0 |
| 角色 | TC-096 ~ TC-113 | 18 | 11 | 7 | 0 |
| 菜单与按钮权限 | TC-114 ~ TC-131 | 18 | 12 | 5 | 1 |
| 数据权限 | TC-132 ~ TC-142 | 11 | 9 | 2 | 0 |
| 多租户隔离与生命周期 | TC-143 ~ TC-154 | 12 | 9 | 3 | 0 |
| 多数据源 | TC-155 ~ TC-167 | 13 | 7 | 6 | 0 |
| 审计 | TC-168 ~ TC-176 | 9 | 2 | 6 | 1 |
| 前端 | TC-177 ~ TC-184 | 8 | 3 | 5 | 0 |
| 工程化 | TC-185 ~ TC-196 | 12 | 9 | 3 | 0 |
| **合计** | — | **196** | **120** | **72** | **4** |

### 16.3 AC → TC 逐条映射

| AC 编号 | 用例 | AC 编号 | 用例 |
|---|---|---|---|
| AC-01-1 | TC-027 | AC-01-2 | TC-028 |
| AC-01-3 | TC-029 | AC-01-4 | TC-030 |
| AC-02-1 | TC-031 | AC-02-2 | TC-032 |
| AC-02-3 | TC-033 | AC-02-4 | TC-034 |
| AC-02-5 | TC-035 | AC-03-1 | TC-036 |
| AC-03-2 | TC-037 | AC-03-3 | TC-038 |
| AC-03-4 | TC-039 | AC-04-1 | TC-040 |
| AC-04-2 | TC-041 | AC-04-3 | TC-042 |
| AC-05-1 | TC-001 | AC-05-2 | TC-002 |
| AC-05-3 | TC-003 | AC-05-4 | TC-004 |
| AC-05-5 | TC-005 | AC-06-1 | TC-006 |
| AC-06-2 | TC-007 | AC-06-3 | TC-008 |
| AC-06-4 | TC-009 | AC-07-1 | TC-010 |
| AC-07-2 | TC-011 | AC-07-3 | TC-012 |
| AC-08-1 | TC-013 | AC-08-2 | TC-014 |
| AC-08-3 | TC-015 | AC-08-4 | TC-016 |
| AC-08-5 | TC-017 | AC-09-1 | TC-018 |
| AC-09-2 | TC-019 | AC-09-3 | TC-020 |
| AC-09-4 | TC-021 | AC-09-5 | TC-022 |
| AC-10-1 | TC-023 | AC-10-2 | TC-024 |
| AC-11-1 | TC-053 | AC-11-2 | TC-054 |
| AC-11-3 | TC-055 | AC-11-4 | TC-056 |
| AC-11-5 | TC-057 | AC-12-1 | TC-058 |
| AC-12-2 | TC-059 | AC-12-3 | TC-060 |
| AC-13-1 | TC-061 | AC-13-2 | TC-062 |
| AC-13-3 | TC-063 | AC-13-4 | TC-064 |
| AC-14-1 | TC-065 | AC-14-2 | TC-066 |
| AC-14-3 | TC-067 | AC-14-4 | TC-068 |
| AC-14-5 | TC-069 | AC-14-6 | TC-070 |
| AC-15-1 | TC-071 | AC-15-2 | TC-072 |
| AC-15-3 | TC-073 | AC-15-4 | TC-074 |
| AC-15-5 | TC-075 | AC-16-1 | TC-076 |
| AC-16-2 | TC-077 | AC-16-3 | TC-078 |
| AC-16-4 | TC-079 | AC-17-1 | TC-080 |
| AC-17-2 | TC-081 | AC-17-3 | TC-082 |
| AC-17-4 | TC-083 | AC-18-1 | TC-096 |
| AC-18-2 | TC-097 | AC-18-3 | TC-098 |
| AC-18-4 | TC-099 | AC-18-5 | TC-100 |
| AC-19-1 | TC-101 | AC-19-2 | TC-102 |
| AC-19-3 | TC-103 | AC-19-4 | TC-104 |
| AC-20-1 | TC-105 | AC-20-2 | TC-106 |
| AC-20-3 | TC-107 | AC-20-4 | TC-108 |
| AC-21-1 | TC-109 | AC-21-2 | TC-110 |
| AC-21-3 | TC-111 | AC-21-4 | TC-112 |
| AC-21-5 | TC-113 | AC-22-1 | TC-114 |
| AC-22-2 | TC-115 | AC-22-3 | TC-116 |
| AC-22-4 | TC-117 | AC-22-5 | TC-118 |
| AC-23-1 | TC-119 | AC-23-2 | TC-120 |
| AC-23-3 | TC-121 | AC-23-4 | TC-122 |
| AC-23-5 | TC-123 | AC-24-1 | TC-124 |
| AC-24-2 | TC-125 | AC-24-3 | TC-126 |
| AC-24-4 | TC-127 | AC-25-1 | TC-132 |
| AC-25-2 | TC-133 | AC-25-3 | TC-134 |
| AC-25-4 | TC-135 | AC-25-5 | TC-136 |
| AC-26-1 | TC-137 | AC-26-2 | TC-138 |
| AC-26-3 | TC-139 | AC-26-4 | TC-140 |
| AC-27-1 | TC-143 | AC-27-2 | TC-144 |
| AC-27-3 | TC-145 | AC-27-4 | TC-146 |
| AC-27-5 | TC-147 | AC-27-6 | TC-148 |
| AC-28-1 | TC-149 | AC-28-2 | TC-150 |
| AC-28-3 | TC-151 | AC-28-4 | TC-152 |
| AC-28-5 | TC-153 | AC-28-6 | TC-154 |
| AC-29-1 | TC-155 | AC-29-2 | TC-156 |
| AC-29-3 | TC-157 | AC-29-4 | TC-158 |
| AC-30-1 | TC-159 | AC-30-2 | TC-160 |
| AC-30-3 | TC-161 | AC-31-1 | TC-162 |
| AC-31-2 | TC-163 | AC-31-3 | TC-164 |
| AC-31-4 | TC-165 | AC-32-1 | TC-168 |
| AC-32-2 | TC-169 | AC-32-3 | TC-170 |
| AC-32-4 | TC-171 | AC-32-5 | TC-172 |
| AC-33-1 | TC-173 | AC-33-2 | TC-174 |
| AC-33-3 | TC-175 | AC-33-4 | TC-176 |
| AC-34-1 | TC-177 | AC-34-2 | TC-178 |
| AC-34-3 | TC-179 | AC-34-4 | TC-180 |
| AC-35-1 | TC-185 | AC-35-2 | TC-186 |
| AC-35-3 | TC-187 | AC-35-4 | TC-188 |
| AC-35-5 | TC-189 | AC-F03-1 | TC-043 |
| AC-F03-2 | TC-044 | AC-F06-1 | TC-045 |
| AC-F06-2 | TC-046 | AC-F06-3 | TC-047 |
| AC-F07-1 | TC-048 | AC-F07-2 | TC-049 |
| AC-F07-3 | TC-050 | AC-F07-4 | TC-051 |
| AC-F08-1 | TC-052 | AC-F13-1 | TC-025 |
| AC-F13-2 | TC-026 | AC-F16-1 | TC-084 |
| AC-F16-2 | TC-085 | AC-F16-3 | TC-086 |
| AC-F16-4 | TC-087 | AC-F17-1 | TC-088 |
| AC-F17-2 | TC-089 | AC-F23-1 | TC-090 |
| AC-F23-2 | TC-091 | AC-F27-1 | TC-092 |
| AC-F27-2 | TC-093 | AC-F28-1 | TC-094 |
| AC-F28-2 | TC-095 | AC-F36-1 | TC-128 |
| AC-F36-2 | TC-129 | AC-F38-1 | TC-130 |
| AC-F38-2 | TC-131 | AC-F43-1 | TC-141 |
| AC-F43-2 | TC-142 | AC-F49-1 | TC-166 |
| AC-F49-2 | TC-167 | AC-F53-1 | TC-181 |
| AC-F53-2 | TC-182 | AC-F55-1 | TC-183 |
| AC-F55-2 | TC-184 | AC-F57-1 | TC-190 |
| AC-F57-2 | TC-191 | AC-F58-1 | TC-192 |
| AC-F58-2 | TC-193 | AC-F59-1 | TC-194 |
| AC-F61-1 | TC-195 | AC-F61-2 | TC-196 |

### 16.4 未覆盖项与原因

| 项 | 原因 |
|---|---|
| AC 未覆盖数 | **0 条**（196/196） |
| F-64 数据字典的 4 条 P2 功能无 AC | `user-stories.md` 未为 F-64 定义 AC；按 `02-design/gate-review.md` CR-01「G4 用例覆盖字典 CRUD」要求，由 TC-DICT-01~05 补齐 |
| N-03 容量（1000 用户／100 部门／10 万操作日志） | 仅做抽样冒烟（TC-PERF-02），不做全量容量验证（不在 G4 范围，列入 G5 观察项） |
| N-08 浏览器兼容（Chrome/Edge 两个大版本、1366×768） | 手工验收，无自动化手段；在 M4 专项阶段由执行人手测并记录 |
| N-12 文档与实现一致（抽查） | 属门禁检查项，由 Lead 在 G4 评审时抽查，不单独立用例 |

---

## 17. 越权矩阵补充用例（B2 对齐 + Lead 增量）

> 本节用例不属于 196 条 AC，用于把 `security-matrix.md` 的 180 格落到可执行粒度，并覆盖 Lead 提出的增量：
> ① P-20/P-21/P-22 静默缺陷回归（已并入 §13 的 TC-REG-20/21/22）；② D-B2-01 平台管理员跨租户详情；
> ③ 角色/菜单/部门/字典/商品 5 个资源的跨租户与"范围外"补充；④ 权限时效性 ≤5 秒硬指标；
> ⑤ **会话墓碑与"停用 `A0236` / 下线 `A0232` / 登出 `A0230`"三码区分**（D-QA-02 裁决落地）。

### 17.1 跨租户补充（5 个资源，对应矩阵 R3~R6、R9 的"跨租户"列）

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-XT-01 | 矩阵 R3 跨租户（角色） | P0 | `a_admin`（租户 A）已登录；已知租户 B 的 `roleId`（由平台管理员切到租户 B 取得） | 1) `GET /system/role/{B角色}`<br>2) `PUT /system/role` 体 `{roleId:B角色,roleName:"越权改"}`<br>3) `DELETE /system/role/{B角色}` | 三次均 `403` + `A0302`；租户 B 角色 `role_name`／`role_key`／`del_flag`／`update_time` 均不变；`sys_role_menu`／`sys_user_role` 中该角色关联行不变 |
| TC-XT-02 | 矩阵 R4 跨租户（菜单） | P0 | 已知租户 B 的 `menuId` | 1) `GET /system/menu/{B菜单}`<br>2) `PUT /system/menu` 体 `{menuId:B菜单,menuName:"越权改"}`<br>3) `DELETE /system/menu/{B菜单}` | 三次均 `403` + `A0302`；租户 B 菜单 `menu_name`／`perms`／`del_flag` 不变；其 `sys_role_menu` 未变 |
| TC-XT-03 | 矩阵 R5 跨租户（部门） | P0 | 已知租户 B 的 `deptId` | 1) `GET /system/dept/{B部门}`<br>2) `PUT /system/dept` 体 `{deptId:B部门,parentId:0}`<br>3) `DELETE /system/dept/{B部门}` | 三次均 `403` + `A0302`；租户 B 部门 `parent_id`／`ancestors`／`del_flag` 不变 |
| TC-XT-04 | 矩阵 R6 跨租户（字典） | P0 | 已知租户 B 的 `dictTypeId` | 1) `PUT /system/dict/type` 体 `{dictTypeId:B, dictName:"越权改"}`<br>2) `DELETE /system/dict/type/{B}`<br>3) `GET /system/dict/data/list?dictType={B的dictType}` | 1)2) `403 A0302`；3) `200` 但 `data=[]`（跨租户不可见）；租户 B 字典 `dict_name`／`del_flag` 不变 |
| TC-XT-05 | 矩阵 R9 跨租户（商品） | P0 | 已知租户 B 的 `productId` | 1) `GET /demo/product/{B商品}`<br>2) `PUT /demo/product` 改名称<br>3) `DELETE /demo/product/{B商品}` | 三次均 `403` + `A0302`；`product_name`／`del_flag` 不变（AC-30-3 的完整版） |

### 17.2 "范围外"补充（管理类资源：不适用 + 替代断言）

> 角色／菜单／部门／字典 4 个资源**未标注 `@DataScope`**（`api-dictionary` 与 `tech-spec §6.1` 只对用户、商品声明了 `dept_id`/`create_by` 维度），因此"数据范围外"对它们是**不适用**。
> 为避免用"不适用"逃避测试，每资源给出**替代断言**并落地为用例：

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-XR-01 | 矩阵 R3 范围外（角色） | P1 | `a_dev`（scope 5，无 `system:role:*`）已登录 | 1) `GET /system/role/page`<br>2) `GET /system/role/{本租户角色}` | 不适用（角色无部门维度，不做范围过滤）；替代断言：1) `403 A0301`（无权限码，**不是** `A0304`）；2) 同为 `403 A0301`。即"范围外"对管理类资源以权限码收敛，不会出现 `A0304` |
| TC-XR-02 | 矩阵 R4 范围外（菜单） | P1 | `a_dev` 已登录 | 1) `GET /system/menu/tree`<br>2) `GET /system/menu/{本租户菜单}` | 不适用（同上原因）；替代断言：两次均 `403 A0301`；`a_dev` 的可见菜单只能通过 `/auth/routers` 获取（已按角色授权过滤，AC-23-1） |
| TC-XR-03 | 矩阵 R5 范围外（部门） | P1 | `a_dev` 已登录 | 1) `GET /system/dept/tree`<br>2) `GET /system/dept/{本租户其它部门}` | 不适用（部门树本身是数据范围载体，不做范围过滤）；替代断言：两次均 `403 A0301`；若给 `a_dev` 授予 `system:dept:list` 后复查，应返回**整棵本租户树**（不做范围裁剪）——该行为属预期 |
| TC-XR-04 | 矩阵 R6 范围外（字典） | P1 | `a_dev` 已登录 | 1) `GET /system/dict/type/page`<br>2) `GET /system/dict/data/list?dictType=x` | 不适用（字典为全局配置，无部门维度）；替代断言：两次均 `403 A0301` |
| TC-XR-05 | 矩阵 R9 范围外（商品，正向对照） | P0 | `a_dev`（scope 5）已创建 P1；同部门 `a_other` 创建 P2 | 1) `GET /demo/product/{P1}`（范围内）<br>2) `PUT /demo/product` 改 P1 名称<br>3) `GET /demo/product/{P2}`（范围外） | 1)2) 均 `200`（**正向对照：范围内必须可访问，防 `A0304` 误伤**）；3) `403 A0304`。三者组合才能证明"过滤既不过宽也不过窄" |

### 17.3 D-B2-01：平台管理员跨租户单条详情（**预期行为，非缺陷**）

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-B2-01 | D-B2-01 / AC-27-1 | P0 | 平台管理员 `admin` 已登录，`currentTenantId=0`；租户 B 存在用户 `b_admin`（`userId=201`） | 1) `GET /system/user/201`（**未切换**，`currentTenantId=0`）<br>2) `POST /auth/tenant/switch` 体 `{tenantId:2}`<br>3) 再次 `GET /system/user/201`<br>4) `POST /auth/tenant/switch/exit` | 1) `403` + `code="A0302"` —— **这是 D-B2-01 裁决的预期行为，不得当缺陷报**（平台管理员在平台上下文查单条详情必须先切换租户）；2) `200` 且 `currentTenantId=2`；3) `200` 且 `username="b_admin"`、`tenantId=2`；4) `200` 且 `currentTenantId=0`。链路完整、可重复执行 |

### 17.4 权限时效性（准出硬指标，≤5 秒生效）

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-PERM-01 | AC-17-3 / AC-17-4 | P0 | `a_dev` 已登录且无 `system:user:add`；`a_admin` 已登录 | 1) 记录时间戳 T0<br>2) `a_admin` 给 `a_dev` 的角色授权 `system:user:add`（R9 或 U7）<br>3) 每隔 200ms 用 `a_dev` 会话请求 `POST /system/user`（新增合法用户）直到返回 200，记录 T1<br>4) 反向：撤销该授权，同样轮询到 `403 A0301`，记录 T2 | 生效耗时 `T1-T0 ≤ 5000ms`、`T2-T3 ≤ 5000ms`；期间**不需要重新登录**；权限版本键 `mt:perm:ver:1:{userId}` 已 `INCR`（若 Redis 可查）；超 5 秒判 P1 缺陷 |
| TC-PERM-02 | AC-19-1 / AC-19-2 | P0 | 角色"运营"（`roleId=501`）是 `a_dev` 获得 `system:user:list` 的唯一来源；`a_dev` 已登录 | 1) 记录 T0<br>2) `a_admin` `DELETE /system/role/501`<br>3) 轮询 `a_dev` `GET /system/user/page` 直到 `403 A0301`，记录 T1 | `T1-T0 ≤ 5000ms`；`sys_user_role`／`sys_role_menu` 中 `role_id=501` 行 `del_flag=2`；`a_dev` 的 `/auth/routers` 同步不再含该角色菜单 |
| TC-PERM-03 | AC-15-1 / AC-24-3 | P0 | `a_dev` 有 2 个活跃会话 | 1) 记录 T0<br>2) `a_admin` 停用 `a_dev`<br>3) 立即（≤1s）用 `a_dev` 会话请求任意业务接口，记录返回码与时间 T1 | `T1-T0 ≤ 1000ms` 内旧会话即失效（返回 `401 A0236` 或 `A0230`，按 D-QA-02 裁决统一）；`T1-T0 ≤ 5000ms` 为硬上限；停用后重新登录被拒（AC-15-3） |

> **准出硬指标**：TC-PERM-01/02/03 三条必须全部通过且耗时记录留档（时间戳 + 轮询日志），否则 G4 门禁不通过（见 `test-plan.md` §6.2 X-9）。

### 17.5 会话墓碑与"停用 / 下线 / 登出"三码区分（D-QA-02 裁决落地）

> **裁决要点**：停用用户时**删除会话键并写墓碑** `mt:sess:tomb:{sessionId}`（TTL = 会话最大存活 1800s）。鉴权时会话键不存在 → **查墓碑** → 命中返回 `A0236`，未命中返回 `A0230`。
> 三码分工（互不混淆）：**停用 = `A0236`（tomb 墓碑）**／**强制下线或顶下线 = `A0232`（killed 墓碑）**／**登出或过期 = `A0230`（无墓碑）**。

| 编号 | 关联 | 优先级 | 前置条件 | 步骤 | 预期结果 |
|---|---|---|---|---|---|
| TC-SESS-01 | D-QA-02 | P0 | `a_dev` 已停用（TC-071 之后），旧 `sessionId` S1 的墓碑仍在有效期内 | 1) `a_admin` 重新启用 `a_dev`（`status:"0"`）<br>2) 用旧 `sessionId` S1 请求 `GET /system/user/page`<br>3) 用正确密码重新登录 `a_dev` | 第 1 步 HTTP 200、`sys_user(a_dev).status=0`；第 2 步仍 **HTTP 401 + `code="A0236"`**（墓碑未清，**旧会话不可复活，必须重新登录**）；第 3 步 HTTP 200 且拿到新 `sessionId`（新会话键存在、无墓碑） |
| TC-SESS-02 | D-QA-02 | P1 | 某停用用户的墓碑键已过期（`TTL` 到期，模拟：`TTL` 调小或等待 1800s） | 1) 用该旧 `sessionId` 请求 `GET /auth/me`<br>2) 查 Redis | 第 1 步 HTTP 401 + **`code="A0230"`**（墓碑已过期 → 退回"未登录/过期"语义）；第 2 步 `mt:sess:tomb:{sid}` 不存在、`mt:sess:*:{sid}` 不存在 |
| TC-SESS-03 | D-QA-02 / AC-08-2 / AC-10-1 | P0 | `a_dev` 有 3 个会话：S1（用于强制下线）、S2（用于停用）、S3（用于登出） | 1) `a_admin` `DELETE /monitor/session/{S1}` → 用 S1 请求<br>2) `a_admin` 停用 `a_dev` → 用 S2 请求<br>3) `a_dev` 自身登出 S3 → 用 S3 请求<br>4) 查三类墓碑键 | 第 1 步 **`A0232`**（`mt:sess:killed:S1` 存在）；第 2 步 **`A0236`**（`mt:sess:tomb:S2` 存在）；第 3 步 **`A0230`**（无墓碑）；三者业务码**必须互不相同**，任一混淆判 P1 缺陷 |






