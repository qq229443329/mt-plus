# 开发日志（G3）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-devlog-v1.0 |
| 阶段 | G3 开发 |
| 日期 | 2026-12-09 |
| 主责 | dev |
| 依据 | `../02-design/tech-spec.md`（已冻结）、`../02-design/api-contract.md`（v1.3）、Lead 裁决 D-11~D-17、D-21 |
| 里程碑 | **A：骨架 + 认证闭环（已完成）** ／ B：系统模块（进行中） |

---

## 1. 第 0 步：三项前置验证（全部通过）

| # | 验证项 | 方法 | 结果 |
|---|---|---|---|
| 1 | 离线依赖可解析 | `mvn -o -B -pl mt-framework dependency:resolve` | ✅ **BUILD SUCCESS**（2.07s）；关键链：`mybatis-plus-jsqlparser:3.5.12 → jsqlparser:5.1`、`dynamic-datasource:4.3.1`、`springdoc:2.8.9`、`spring-security-crypto:6.4.4`、`junit-jupiter:5.12.2 + junit-platform:1.12.2` |
| 2 | `DynamicRoutingDataSource.addDataSource` 在 4.3.1 存在 | `javap -classpath dynamic-datasource-spring-4.3.1.jar` | ✅ 存在且为 `public synchronized void addDataSource(String, DataSource)`；另有 `determineDataSource()` / `setPrimary(String)` / `removeDataSource(String)`。**结论：tech-spec §4.3 主路线（手工 addDataSource）可用，无需回退到 `DynamicDataSourceProvider`** |
| 3 | BCrypt 密文与明文匹配 | `PasswordEncoderTest`（2 用例） | ✅ `$2a$10$7JB720...` 与 `admin123` 匹配；`encode` 输出 `$2a$` 前缀且每次加盐不同 |

---

## 2. 里程碑 A 施工内容

### 2.1 模块与文件

```
mt-plus/
├── mt-server/
│   ├── pom.xml                  父 POM（groupId=com.mt，dependencyManagement + surefire）
│   ├── mt-framework/            权限内核
│   ├── mt-system/               系统模块（含 OSS / 系统设置）
│   ├── mt-demo/                 接入示例 demo_product
│   └── mt-admin/                MtApplication + application*.yml + IT
├── mt-ui/                       Vue3 管理端
└── docs/                        门禁文档
```

### 2.2 已实现能力（对应 tech-spec 章节）

| 能力 | 实现类 | 对应设计 |
|---|---|---|
| 统一响应/错误码 | `R`、`PageResult`、`PageQuery`、`ErrorCode`(26)、`BizException`、`AuthException`、`TraceIdHolder` | §9 |
| 租户上下文 | `TenantContext`、`TenantInfo`、`TenantContextMissingException`、`TenantAwareTaskDecorator`、`TenantIdGuardAdvice` | §3 |
| 租户拦截器 | `MtTenantLineHandler`、`MybatisPlusConfig`、`TenantBaseEntity`、`MtMetaObjectHandler` | §5 |
| 缓存抽象 | `CacheStore` / `RedisCacheStore` / `InMemoryCacheStore` | §7.1、§7.10 |
| 会话 | `SessionStore` / `RedisSessionStore` / `InMemorySessionStore` / `SessionService` | §7 |
| 认证 | `CaptchaService`、`LoginFailGuard`、`AuthInterceptor`、`TenantRuntimeConfig` | §3.2、§7.3~§7.6 |
| 权限 | `PermissionService`、`PermissionCache`（版本号方案）、`RequiresPerm`、`DataScopeMerger` | §8、§6 |
| SPI 解耦 | `UserAccountProvider`、`PermissionDataProvider`、`TenantMetaProvider` + 3 个 system 实现 | §2.1 |
| Web | `TraceIdFilter`、`GlobalExceptionHandler`、`WebMvcConfig`（CORS + 鉴权链注册）、`JacksonConfig` | §7.3、§9 |
| 异步 | `AsyncConfig`（`mtExecutor` / `mtLogExecutor`，均挂 `TenantAwareTaskDecorator`） | §3.4、§11.4 |

### 2.3 接口（里程碑 A）

`GET /api/auth/captcha`、`POST /api/auth/login`、`POST /api/auth/logout`、`GET /api/auth/me`、`GET /api/auth/routers`、`GET /api/auth/perms` —— 6 个端点，均按 `api-contract.md` §2 实现。

---

## 3. 踩坑记录（G4 直接作为回归检查项：现象 → 根因 → 修复 → 防复发）

| # | 现象 | 根因 | 修复 | 防复发措施（G4 回归项） |
|---|---|---|---|---|
| P-01 | 启动即失败：`CannotFindDataSourceException: dynamic-datasource can not find primary datasource` | `dynamic-datasource` 的自动装配**无条件**把 `DataSource` 包成 `DynamicRoutingDataSource`；只配 `spring.datasource.url` 时它找不到主数据源 | 改用 `spring.datasource.dynamic.primary=master` + `datasource.master.*` 结构（`application.yml` 与 `application-h2.yml` 均已改） | ① G4 冒烟第一步必须看启动日志有无 `CannotFindDataSourceException`；② 新增 profile 时按 `application.yml` 的 dynamic 结构复制，禁止只写 `spring.datasource.url` |
| P-02 | seed 后中文全部乱码（"个人中心"→"涓汉涓績"） | Spring SQL 初始化默认按**平台默认字符集**读脚本，本机为 GBK | `spring.sql.init.encoding: UTF-8` | ① G4 造数后必须断言一条中文数据（如 `sys_menu.menu_name='个人中心'`）；② MySQL 侧执行 `seed-data.sql` 时用 `mysql --default-character-set=utf8mb4`；③ 任何新 profile 都必须显式写 `spring.sql.init.encoding` |
| P-03 | `mvn verify` 显示 BUILD SUCCESS，但 3 个集成测试类**一个都没跑** | surefire 默认只匹配 `*Test`/`*Tests`/`*TestCase`，**不含 `*IT`** | 父 POM 显式配置 surefire `<includes>` 加入 `**/*IT.java` | ① G4/G5 每次构建必须核对 surefire 的 `Tests run` 总数与预期一致（不是只看 BUILD SUCCESS）；② 新增测试类命名若为 `*IT` 必须确认已被收集；③ 汇报构建结果时必须给用例数 |
| P-04 | 响应体多出 `success` 字段，违反"固定 4 字段"契约 | Lombok 为 `isSuccess()` 生成 getter，Jackson 序列化为 `success` | `@JsonIgnore` 标注该方法 | G4 用 `ResponseContractIT` 断言响应体字段集合恰为 `{code,msg,data,traceId}` |
| P-05 | `isPlatformAdmin` 在 JSON 里变成 `platformAdmin` | Lombok 布尔 getter `isPlatformAdmin()` 的属性名推导 | `@JsonProperty("isPlatformAdmin")` 显式锁定契约字段名 | 前端联调前用契约字段清单做一次 diff；新增布尔字段必须显式 `@JsonProperty` |
| P-06 | `A0100` 响应把内部诊断信息带出去；同时 `TenantContextMissingException` 细节丢失 | `BizException` 把诊断文本当 `String.format` 参数传给**无占位符**的错误码，`String.format` 直接丢弃 | `TenantContextMissingException` 自带 `detail` 并覆写 `getMessage()`；`GlobalExceptionHandler` 对 **5xx 统一返回 `ErrorCode.message()` 固定文案**，细节只进日志 | G4 断言所有 5xx 响应 `msg` 恒等于 PRD 固定文案、且不含堆栈/SQL/表名 |
| P-07 | 断言"无租户上下文抛 BizException"失败 | MyBatis 插件异常被包装成 `MyBatisSystemException` | 测试改为断言**根因**（`hasRootCauseInstanceOf`） | 凡断言 MyBatis 插件异常，一律断言根因，不要断言最外层类型 |
| P-08 | 断言"会话仍存在"失败 | 会话在 `SessionStore`（生产 Redis / 测试内存），**不在** `CacheStore` | 测试改用 `SessionService.find()` | 测试里区分两套存储：`CacheStore`（验证码/版本号/租户参数）vs `SessionStore`（会话） |
| P-09 | `mvn clean` 报 `另一个程序正在使用此文件` | 上一轮冒烟启动的 java 进程占着 jar | 构建前先停应用进程 | 构建脚本第一步先 `Stop-Process` 掉 `*mt-admin*` 进程 |
| P-10 | 设计文档写的 `DataPermissionHandler` 是"三参含 `Table`"，实际两参 | MP 3.5.12 的两参接口拿不到 `Table`；`MultiDataPermissionHandler` 才是三参 | 改用 `MultiDataPermissionHandler`（tech-spec §6.4 已标注"G3 实测修正"） | G4 跑 `DataPermissionOrderTest`；升级 MP 前先用 `javap` 复核 handler 签名 |
| P-11 | `MultiDataPermissionHandler`/四个 InnerInterceptor 疑似在 extension 里 | 实际全部在 `mybatis-plus-jsqlparser`（`jar tf` 逐个核对） | framework POM 显式引入 `mybatis-plus-jsqlparser:3.5.12` | 任何 MP 升级后先跑 `mvn -o dependency:tree` 确认该 artifact 仍在 |
| P-12 | **数据权限条件完全不注入**：SQL 只有 `tenant_id`，没有 `dept_id`/`create_by` | `ClassPathScanningCandidateComponentProvider` 的 `isCandidateComponent` 要求 concrete/abstract class，**默认跳过接口**；而 MyBatis Mapper 全是接口 → `@DataScope` 从未注册 | 匿名子类覆写 `isCandidateComponent` 返回 `true`（接受接口） | G4 必须有"数据权限 SQL 断言"用例（`DataPermissionOrderTest`），只断言"接口返回行数"发现不了这类静默失效 |
| P-13 | **`@DS("demo")` 未配置时返回 200 而不是 503**，且可能写错库 | `dynamic-datasource` 的 `strict` **默认 false**，未配置的键会**静默回落主库** | `spring.datasource.dynamic.strict: true`（所有 profile 必须配） | ① 每个 profile 必须显式写 `strict: true`；② G4 回归项：断言"模块库未配置 → 503"；③ 部署检查单里加"strict 必须为 true" |
| P-14 | 包装 `determineDataSource()` 后降级仍不生效 | `AbstractRoutingDataSource.getConnection()` 在 Seata 与非 Seata 场景走两条不同路径 | `SafeRoutingDataSource` 同时覆写 `determineDataSource()` 与 `getConnection()`（含双参重载） | 任何"包装第三方 DataSource"的改动都要同时覆盖两条路径 |
| P-15 | 启动失败 `BeanCurrentlyInCreationException: sqlSessionFactory` | 循环依赖：`MybatisPlusInterceptor → DataScopeService → PermissionDataProvider → Mapper → sqlSessionFactory → MybatisPlusInterceptor` | `MybatisPlusConfig` 用 `ObjectProvider<DataScopeService>` 延迟解析 | 拦截器 Bean 不得直接依赖任何"会查库"的 Service；必须 `ObjectProvider`/`@Lazy` |
| P-16 | 数据权限用例互相污染：先跑的用例结果被后续用例复用 | `DataScopeService` 按 `(tenantId,userId)` 缓存，测试内改角色绑定后未失效 | 测试里 `bindRole()` 后调 `dataScopeService.invalidate(tenant,user)` | 生产上由"角色变更 → INCR 版本"负责；G4 若造数改角色，同样必须失效缓存 |
| P-17 | 编译报 `非法字符: '\ufeff'` | PowerShell `Set-Content -Encoding utf8`（5.1）写入 BOM —— 违反环境基线 §3.2 的既定规则 | 源码一律用文件写入工具产出 | G3/G4 每次提交前跑一次 BOM 检查脚本（见 §5） |
| P-18 | **`@DS` 标在 Mapper 接口上不生效且不报错**（"以为切了库其实没切"） | MyBatis Mapper 是 MyBatis 生成的代理 Bean，`@DS` 依赖 Spring AOP 织入 | 裁决 Q-G3-04：`@DS` **统一标在 Service 实现方法/专用 DAO 组件**，Mapper 一律不标（tech-spec §4.5 DS-1~DS-3） | B4 验证 demo 模块时**必须用 SQL 捕获/库名断言**证明真连到 demo 库，不接受"只看注解存在" |
| P-19 | `repackage` 执行两次（`repackage (repackage)` + `repackage (default)`），jar 被重复替换 | 父 POM 显式声明了 `<executions><execution><goal>repackage</goal>`，同时继承了 `spring-boot-starter-parent` 的 default execution | 删除显式 `<executions>`，只保留 `<configuration>` | 构建日志核对：`spring-boot-maven-plugin` 的 `repackage` 只应出现 **1 次** |
| P-20 | **跨租户访问被判成 `A0301` 而不是 `A0302`** | `A0302` 需要"跨租户存在性探测"，而该探测走了 `@IgnoreTenant`；切面要求 `platformAdmin`，普通租户管理员因此被拦成 `A0301`（权限码是够的） | `@IgnoreTenant` 增加 `internalProbe` 属性：内部探测跳过 platformAdmin 门槛，**返回值只用于抛 A0302、绝不回给客户端** | G4 越权用例必须断言 `A0302`（不是 `A0301`）；`internalProbe` 只允许出现在 `PlatformQuerySupport` |
| P-21 | **请求体伪造 `tenantId` 未被拦截**（返回 200） | 请求 DTO 是 record，**没有 `tenantId` 组件**；Jackson 按"忽略未知属性"静默丢弃该字段，`afterBodyRead` 反射扫描永远看不到 | 防篡改校验前移到 `beforeBodyRead`，**扫原始 JSON 字节**（并缓存 body 供下游转换器读取） | 新增 DTO 时不必再声明 `tenantId` 占位字段；G4 用 `A0220` 用例守住 |
| P-22 | 数据范围外访问被判成 `A0302` 而不是 `A0304` | `OwnershipChecker` 步骤② 用"存在"当"跨租户"，同租户内超范围的数据也被判成跨租户 | 步骤② 语义改为 **`existsInOtherTenant`**（必须 `tenantId != currentTenantId`） | 归属判定顺序固定为：范围内 → 跨租户(A0302) → 本租户超范围(A0304) → 不存在(A0203)，四类用例都要有 |
| P-23 | 租户开通时 `MyBatisSystemException`（根因 `TenantContextMissingException`） | 模板授权查询 `selectTemplateGrants()` 在 `runAs(0)` 作用域**外**执行，租户拦截器无上下文 | 把该查询也包进 `TenantContext.runAs(0L, operatorId, ...)` | 任何跨租户/跨库的"模板读取"都必须显式 `runAs`，不能依赖调用方上下文 |
| P-24 | **停用用户后旧会话返回 `A0230` 而不是 `A0236`**（AC-15-2 会失败） | F-24 要求"停用即删会话"，但删了会话后请求根本没会话 → 只能得到 `A0230`；墓碑此前只记录"被下线"，无法区分原因 | 墓碑增加 **`reason`**：`kicked`→`A0232`、`disabled`→`A0236`、`credentials`→`A0230`。既"立即失效"又返回准确错误码 | G4 断言"停用用户 → 旧会话 `A0236`"；重置密码场景用 `credentials`（`A0230`）不要混用 |
| P-25 | 权限相关 IT 的**初始断言**偶发失败（`/auth/perms` 返回 `[]`） | 权限缓存按 `(tenantId,userId)` 命中，同一测试类内重建角色后未失效 → 上个用例的缓存污染（P-16 的同类问题在 B3 复现） | 含权限/数据范围断言的 IT，在 `@BeforeEach` 末尾对测试用户 `invalidate` | 新写 IT 时的固定套路：造完夹具就 `permissionService.invalidate(...)` + `dataScopeService.invalidate(...)` |
| P-26 | "强制下线自己"用例返回 200（应为 `A0202`） | 内存会话存储在同一 Spring 上下文内跨用例累积，`u_forcer` 有多个会话，测试拿到的是**旧** sessionKey | `@BeforeEach` 先 `kickAllOfUser` 清掉遗留会话再建新会话 | 会话相关 IT 必须"先清会话再造夹具"，不要依赖用例间隔离 |
| P-27 | **模块独立库下 demo 接口 500**：`Table 'mtrbac_demo.sys_user_role' doesn't exist` | **tech-spec §4.5 DS-2 的真实翻车**：`@DS("demo")` 是 ThreadLocal，作用域内**所有** SQL 都路由到 demo 库；而框架的数据权限拦截器在 SQL 执行期间要读 `sys_user_role` 算角色范围 → 去 demo 库找表 | 新增 `SystemDs.call(...)`：框架内部所有 `sys_*` 读取显式 `push("master")`（DS-3），已应用于 `DataScopeService`、`PermissionService` | **真实 MySQL 冒烟必须覆盖"模块库 + 数据权限同时生效"**；H2 单库跑不出来（H2 里 demo_product 与 sys_* 同库）。新加任何"执行期读 sys_*"的框架逻辑，都必须包 `SystemDs` |
| **P-28** | **`POST /api/auth/tenant/switch` 返回 500**：`NoResourceFoundException: No static resource api/auth/tenant/switch`（**G4 报的 BUG-001，P0**） | **B3 只做了"角色/菜单/监控"三个模块，漏了 auth 模块的 A7/A8 两个端点**；交付时按"模块回忆"而不是按"契约编号逐条核对"，导致 F-07 完全断链（D-08 的开通流程：建租户后无人能登录） | 补齐 A7/A8：`TenantSwitchService` + `AuthController` 两个映射（`@RequiresPerm("system:tenant:switch")` + `@OperLog`）；只改会话 `currentTenantId`，存储键与 `ownerTenantId` 不变 | **交付前必须用契约编号清单逐条核对端点**（`api-contract.md` 的 A1~A8 / T1~T9 / … 打勾），不再按模块回忆；`/v3/api-docs` 的 path 数量与契约端点总数对齐检查 |
| **P-29** | **`PUT /system/role/{id}/menus` 提交 3 个 menuId 却"只保存 1 条且未补祖先"**（**G4 报的 BUG-002**） | 不是授权逻辑错，而是**响应字段名与契约不符**：实现返回 `menuIds`，契约 R9 要求 `savedMenuIds` + `affectedUserCount`；QA 读 `data.savedMenuIds` 得到 `undefined` → 误判"只保存 1 条" | 新增 `RoleDtos.MenuAssignResult(roleId, savedMenuIds, affectedUserCount)`，R9 改用它；R8 回显仍用 `MenuAssignResp(roleId, menuIds)` | **响应 DTO 必须与 `api-contract.md` 的字段名逐字一致**；集成测试断言"提交子节点 → savedMenuIds 含祖先 + DB 行数"，而不是只看 HTTP 200 |
| **P-30** | 补完 A7 后所有切换请求返回 **400 `A0220`** | 切换请求体的 `tenantId` 是**目标租户**，与"当前租户"天然不同 → 被自己的 `TenantIdGuardAdvice` 当成伪造租户拦掉（这是 Lead 提示"坑 2"的镜像） | 新增 `@AllowTenantIdInBody` 注解，`TenantIdGuardAdvice` 见到即跳过校验；**仅**标在 A7 上 | 任何"请求体合法携带 tenantId"的接口（目前只有切换）必须显式标注；新增此类接口时若忘标，症状是 400 A0220 |
| **P-31** | 切换进租户后 `/auth/routers` 返回**空树**、所有接口 `A0301` | 平台管理员在目标租户**没有角色绑定**，按"用户角色授权"算必然为空；permission-model §2 要求 L1 进入租户上下文后默认拥有该租户全部菜单权限 | `PermissionService.codes` / `DataScopeService.resolveCurrent` / `AuthController.routers` 三处对 `platformAdmin` 短路（全量权限码 / `data_scope=1` / 该租户全部 M/C 节点，新增 SPI `loadAllMenus`） | 任何"按角色授权计算"的逻辑都要先判断 `platformAdmin`，否则切换后一律空集 |
| **OBS-001** | h2 profile 下 `/actuator/health` 返回 **503 DOWN**（Redis `NOAUTH`），探活误判 | h2 profile 用 `memory` 存储、不连 Redis，但 Spring Boot 仍注册了 Redis health indicator | `application-h2.yml` 固化 `management.health.redis.enabled: false`（生产 profile 不受影响） | 任何"不连某中间件"的 profile 都要显式关掉对应 health indicator |
| **P-32** | **`PUT /system/tenant/status`、`PUT /system/tenant` 全部 400 `A0220`** → F-03/F-04/F-05 不可用，连带 14 条 AC 失败（**G4 报的 BUG-004，P0**） | P-30 的 `@AllowTenantIdInBody` **加得太窄**：只标了 A7，漏了 T5/T6；而这两处的 `tenantId` 是**被操作租户的主键**，不是"数据归属声明" | 给 T5/T6 补标注；并在 `tech-spec §5.4.1` 把判定规则与**完整端点清单**固化：**"操作目标"放行 / "数据归属"必须拒** | 新增任何带 `tenantId` 的请求体接口，先查 `tech-spec §5.4.1` 清单再决定是否标注；回归测试必须同时覆盖"放行"与"仍拒绝"两侧（防止整体放开） |
| **P-33** | **角色/菜单/部门详情跨租户返回 `A0203` 而非 `A0302`**（**G4 报的 BUG-003，P1**） | 三处 `requireXxx()` 只做了"当前租户 selectById → null → A0203"，**没有跨租户存在性探测**；而用户/商品详情走了 `OwnershipChecker`，因此口径不一致 | 三处 `requireRole/requireMenu/requireDept` 补 `@IgnoreTenant(internalProbe=true)` 探测：命中它租户 → `A0302`，否则 `A0203`。写操作同样受益（口径统一） | **详情端点的越权码必须全库统一**：跨租户 `A0302` / 本租户超范围 `A0304` / 不存在 `A0203`；注意 `sys_role`/`sys_menu`/`sys_dept` **无数据范围**，故不产生 `A0304`（P-22 语义保持） |
| **P-34** | `MonitorSessionIT` 单跑通过、全量失败（"找不到当前会话"） | 在线会话列表按 `loginTime` **升序**，跨测试类累积的旧会话把新会话挤出第一页（`pageSize` 截断） | 会话列表改为**倒序**（最新在前）—— 管理页也更合理 | 列表类接口默认按"最新在前"排序，避免分页把新数据挤出 |
| **OBS-002** | `seed-test-data-demo.sql` 重复执行后 demo 库 8 行而非 6 行 | 只删 `tenant_id IN (1,2)`，遗留早期 P-27 验证的 `tenant_id=0` 两行 | 改为 `DELETE FROM demo_product;`（该库为测试专用库，整表清空才能保证恒为 6 行）；并已实际清理线上测试库（8→6） | 测试数据脚本必须"重复执行后行数恒定"，用整表清空而不是按租户删 |
| **P-35** | 未知路径返回 **500 `A0100`**（G5 准备期发现：`MT_SWAGGER_ENABLED=false` 后探测 `/v3/api-docs` 得到 500） | Spring Boot 3.2+ 对"找不到静态资源"抛 `NoResourceFoundException`，未单独拦截 → 落到 `Throwable` 兜底分支变 500。**这也是 BUG-001 当时表现为 500 的原因**，会掩盖"端点漏实现" | `GlobalExceptionHandler` 增加 `NoResourceFoundException` / `NoHandlerFoundException` → **404 `A0203`** | 任何"框架层兜底 500"都要检查是否吞掉了 4xx 语义；新增端点后若访问得 500，先怀疑路径没注册而不是服务故障 |
| **P-36** | `application.yml` 里残留 `mt.auth.killed-tombstone-seconds: 300` | D-QA-02 把属性改名为 `tombstone-seconds` 后旧键未清；虽被宽松绑定忽略，但**误导运维**（以为墓碑 300s） | 改为 `tombstone-seconds: ${MT_TOMBSTONE_SECONDS:1800}` | 重命名 `@ConfigurationProperties` 字段时，必须同步清理 YAML 旧键（否则配置"看起来生效其实没生效"） |
| **P-37** | **`spring.profiles.active` 默认 `h2`** → 运维直接 `java -jar` 会静默跑在内存库上，"看起来完全正常"但重启即丢数据（**发布级隐患**） | 早期为了让本地"零配置可跑"给了默认值；这与 `strict: false` 静默回落主库**属同一类错误**：把配置缺失伪装成正常运行 | ① `active: ${MT_PROFILE:}`（**不提供默认值**）；② `StartupBannerListener`（环境准备阶段）**无 profile 直接抛 `IllegalStateException`**，在 Tomcat 绑定端口前终止；③ 启动固定横幅打印 `Active profiles` + **脱敏后的数据源 URL**；④ `h2` 激活时打印多行 ⚠️ WARN | **任何"为了能跑起来"的默认值都要审一遍**：默认值只能指向"安全的失败"，绝不能指向"看起来成功的降级"。守卫必须放在**上下文刷新之前**（放 runner 里会先被数据源连接错误掩盖根因） |
| **P-38** | **`rw` / `full` 两个 profile 根本起不来**：`InvalidConfigDataPropertyException: Property 'spring.profiles.include' ... is invalid in a profile specific resource`（**G4/E3 报的 BUG-005，P1，阻断 M3**） | `application-rw.yml` 写了 `spring.profiles.include: mysql`、`application-full.yml` 写了 `include: rw`。**Spring Boot 2.4+ 禁止在 profile-specific 文件里用 `spring.profiles.include`**（必须改用 `spring.profiles.group`，且 group 只能定义在非 profile-specific 文件里）。3 种形态只有 1/3 能起 | ① 删除两个文件里的 `include`；② 在 `application.yml` 定义 `spring.profiles.group: { rw: mysql, full: mysql,rw }`（**不写自引用**，`--active=full` 展开为 `full+mysql+rw`）；③ 从库/模块库配 `hikari.initialization-fail-timeout: -1`（见 OBS-004）；④ 新增 **`AllProfilesStartupIT`：逐个真实启动 h2/mysql/rw/full**，断言上下文/health UP/业务调用 200/横幅 profile 一致 | **这是本轮最重要的教训**：166 个单测全绿却完全没覆盖"用 rw/full 真启动"——**YAML 结构、profile 组合、属性名拼写类缺陷，`@ActiveProfiles("h2")` 的单测永远测不出来**。**防复发：任何新增 profile 或改动 YAML 结构，必须跑 `AllProfilesStartupIT`（CI 必过）**，不允许"我以为能起来" |
| **OBS-004** | 模块库"**配置了但不可达**"（如 `MT_DEMO_URL` 指向 3307）→ **整个应用启动失败**，一个可选模块库配错就拖垮主库 | Hikari 默认在**池初始化时**校验连接（`initialization-fail-timeout` 默认 1ms），dynamic-datasource 启动期就会为每个逻辑库建池 → 不可达即启动失败，违反 F-47/D-25「模块库不可用只影响该模块」 | ① 模块库/从库配 `hikari.initialization-fail-timeout: -1`（懒初始化，启动期不校验）；② `GlobalExceptionHandler.handleMyBatisSystem` 识别异常链里的 `DataAccessResourceFailureException`/`SQLException` → 走 **503 `A0110`**（此前被包成 `MyBatisSystemException` 误报 500） | 可选/外部依赖的"池初始化校验"必须关掉，否则可用性语义从"局部降级"退化成"整体不可用"；异常映射要**穿透 MyBatis 包装**看根因 |
| **P-39** | **`rw` 形态下读请求全部走主库**（`MT_SLAVE_URL` 指向不存在的库，读仍 200）（**G4/E3 报的 BUG-006，P1**） | **四个原因叠加**：① `RwRoutingDataSource` **从未装配**进运行时链路（只有单测 `new` 过它），`slave` 被注册但没人选；② `application-mysql.yml` 里的 `mt.datasource.rw.enabled: false` 因 profile 顺序 `[rw, mysql]` **后加载覆盖**了 rw 的 `true`；③ `RwContext` 的 `written` 标记只在 `AuthInterceptor` 里清，`/actuator`、`/test`、启动期 SQL 不过鉴权链 → 线程复用把写意图泄漏给后续读；④ 启动期表结构校验走**裸 JDBC**（无 MyBatis 拦截器打标）→ 被判成 READ 打到从库 | ① `SafeRoutingDataSourcePostProcessor` 把逻辑库 `master` 的底层替换为 `RwRoutingDataSource(master+slave)`（**用 `getDataSources().put(...)` 而非 `addDataSource`/`removeDataSource`**，后者会 close 掉被替换/被移除的池）；② 删掉 mysql.yml 的 `rw.enabled: false`；③ `TraceIdFilter` **每请求** `RwContext.clear()`（入口+finally）；④ `RwContext.hasIntent()` + 未打标时**保守走主库** | **这是第三次同类缺陷**（P-27/BUG-005/BUG-006 都是"配置看起来对、组件单测全绿、真实装配不生效"）。防复发：**多数据源/读写分离/模块库的验收一律用"连接级断言"**（`SELECT DATABASE()`/`CURRENT_CATALOG`，或把目标库指向不存在的库看是否 503），方法固化为 `docs/03-dev/datasource-verification.md`；**"注解/配置存在"和"组件单测通过"都不算证据** |
| **P-40** | **个人中心 P1/P2/P3 三个端点完全未实现**（前端点「个人中心」「修改密码」→ 404）（**G4 报的 BUG-007，P0**） | ① B3/B4 只做了租户/用户/角色/菜单/部门/字典/监控/demo 八个模块，**auth 与 profile 是分两批补的，profile 两批都漏了**；② **P-28 的防复发措施失效**——"交付前按契约编号逐条核对端点"只写进了日志，**没有变成机械动作**，靠人记必然再漏 | ① 补齐 `ProfileController` + `ProfileService` + `ProfileDtos`（P1 查询 / P2 改资料 / P3 改密，P3 成功后 `kickOthers(credentials)` 只删其它会话）；② **新增 `ContractEndpointCoverageTest`：解析 `api-contract.md` 的端点清单，与 `RequestMappingHandlerMapping` 实际注册映射双向比对**，缺一个即失败并列出清单；③ P2 采用"`null`=不改、空串=清空"语义（`LambdaUpdateWrapper.set(col, null)` 才能显式写 NULL） | **防复发必须机械化，不能只写进日志**：P-28 写了"逐条核对"仍然漏，直到做成 `ContractEndpointCoverageTest` 才真正闭环。**该测试已验证有效性——补齐前跑它会失败并精确列出 `GET /api/profile`、`PUT /api/profile`、`PUT /api/profile/password` 三个缺失端点**。任何"人工检查项"都应追问：能不能变成 CI 必过的断言？ |
| **P-41** | **从库不可用时写请求也被打到从库 → 所有写操作 503**（**G4 报的 BUG-008，P1**） | 两层原因：① 写操作的**预读**（权限校验/数据范围解析/归属校验/唯一性校验）发生在 `RwRouteInterceptor` 置 WRITE **之前** → 走从库；② 首次修复只在 `TraceIdFilter` 入口置 WRITE，却被 `AuthInterceptor.preHandle` 的防御性 `RwContext.clear()` **抹掉** | ① `TraceIdFilter` 与 `AuthInterceptor` **入口按 HTTP 方法（POST/PUT/DELETE/PATCH）置 WRITE**；② `AuthInterceptor` 的 `clear()` **之后立即按方法重建**写意图；③ 新增 `RwWriteGoesToMasterIT`：**故障态下一次运行内**同时断言"读 503 + POST/PUT/DELETE 各 200" | **能力矩阵必须双向验证（第四层方法论）**：只验"读走从库"就会把"写走主库"弄坏——BUG-008 正是在修完 BUG-006 之后发生的。**故障态才是最强证据**：把目标库指向必然失败的地址，失败=真走了那个库、成功=根本没走。**双向必须一次跑完**，不允许拆成两次手工验证。已补进 `datasource-verification.md §6` |
| **P-42** | **登录成功但从未下发 Cookie** → 整页刷新/F5/新标签页必掉登录（`AC-34-4` 失败）（**前端实机验收报的 BUG-BE-01，P0**） | **配置常量、配置项、读取逻辑全都写了，唯独没有人写入**：`MtConstants.COOKIE_SESSION_ID` 与 `AuthProperties.cookieName` 定义了，`SessionService.resolveSessionId` 也实现了 Cookie 兜底读取，但 `AuthController` 的 login/logout **从未调用 `addHeader(SET_COOKIE)`**（全仓 `ResponseCookie`/`addCookie` 0 处）。又一个"看着实现了其实没实现" | ① login 用 **Spring `ResponseCookie`** 下发 `MT_SID=<sid>; HttpOnly; Path=/; SameSite=Lax`（HTTPS 时按 `mt.auth.cookie-secure` 追加 `Secure`，`Domain` 不设）；② logout 回 `Max-Age=0` 清除；③ 新增 `cookieSecure`/`cookieSameSite` 配置项；④ **Header 仍优先**，Cookie 仅兜底（`resolveSessionId` 未改） | **契约里写明的传递机制，必须有测试断言"响应头里真出现了"**——只断言"代码调用了"不算。新增 `SessionCookieIT` 5 条（Set-Cookie 属性/仅 Cookie 可访问/登出 Max-Age=0/Header 优先/Secure 默认关）+ `SessionCookieSecureIT` 1 条（`cookie-secure=true` 含 Secure）。**任何"定义了常量/配置"的地方都要追问：谁真正写入/读取？有没有测试盯着响应头/请求头？** |
| **P-43** | 低权账号点「用户管理」→ 落到 `/user` 而非 `/system/user`（前端 BUG-UI-01 的后端半边） | `RouterAssembler` 直接下发 `menu.getPath()`：父级 M 未授权时子级 C 成为**孤儿根节点**，但仍下发**相对段** `user` → 前端按根路径解析成 `/user` | `PermissionDataProviderImpl.loadUserMenus` 增加 `resolvePath()`：**父已授权 → 相对段；父未授权（孤儿）→ 绝对路径**（拼上未授权祖先的 path）。契约 `api-contract.md §2 A5` 新增「path 规范」表定稿 | **契约必须写死前后端边界的数据形态**（相对/绝对、null/空串），否则双方各自猜。新增 `RouterPathSpecIT` 断言孤儿节点 `path == "/system/user"` |

---

## 5B. 跨角色交接事项（Lead 已确认，需转达前端 / QA）

### 5B.1 转前端（`dev-ui`）

| # | 事项 | 说明 |
|---|---|---|
| FE-1 | **`403 A0302` 在详情场景是预期行为，需引导租户切换** | 平台管理员在平台上下文（`currentTenantId=0`）点开"其它租户"的单条详情会收到 `403 A0302`。前端应在该码下提示"请先切换到该租户后查看"，并提供 `POST /api/auth/tenant/switch` 的快捷入口；**不要**当作错误弹窗一笔带过，也不要跳登录页 |
| FE-2 | 菜单树节点带 `tenantId` | `GET /api/system/menu/tree` 的每个节点都返回 `tenantId`；`tenantId=0` 表示**平台模板节点**，前端据此**隐藏**"删除/编辑"按钮（不要只靠后端 `A0305` 兜底） |
| FE-3 | 会话列表 `sessionKey` 可能为 `null` | 仅当当前用户持有 `monitor:session:forceLogout` 时返回完整 `sessionId`；否则 `sessionKey=null`，此时"强制下线"按钮应隐藏 |

### 5B.2 转 QA（G4 用例口径）

| # | 口径 | 说明 |
|---|---|---|
| QA-1 | **`A0302` 在单条详情场景是预期行为，不是缺陷** | 平台管理员在平台上下文查非当前租户的单条记录 → `403 A0302`（D-B2-01 定稿）。用例应断言"**必须**返回 A0302"，而不是"应该能查到" |
| QA-2 | 停用用户的错误码是 `A0236`（不是 `A0231`） | `A0236` = 账号已被停用，`401`；停用后旧会话请求即返回此码 |
| QA-3 | 列表 vs 单条的越权语义不同 | 列表：**静默过滤**（200 + 空/少数据，**不报错**）；单条：`403 A0304`。两者不能互相套用断言 |

---

## 5C. 部署硬约束（G5 发布检查单必检项，Lead 已批准）
> 这些是**运行期正确性**约束，配错不会报错、只会静默出错，因此必须进发布检查单逐条打勾。

| # | 约束 | 值 | 配错的后果 |
|---|---|---|---|
| DEP-1 | `spring.datasource.dynamic.strict` | **必须 `true`** | `false`（默认值）时未配置的逻辑库键会**静默回落主库**：① F-47 的"模块库未配置→503"失效（返回 200）；② 更危险——**以为在模块库、实际写进主库**的静默数据错位 |
| DEP-2 | `spring.datasource.dynamic.primary` | `master` | 未指定主库 → 启动期 `CannotFindDataSourceException` |
| DEP-3 | `spring.sql.init.encoding`（若启用 SQL 初始化） | `UTF-8` | 按平台默认字符集读脚本 → 中文数据乱码入库（P-02） |
| DEP-4 | `mt.cache.store` / `mt.session.store` | 多实例部署**必须** `redis` | 用 `memory` 时多实例会话/权限版本号不一致（N-07） |
| DEP-5 | Redis `spring.data.redis.database` | 独立索引（本项目冒烟用 **db5**），**禁止 db0** | 与既有业务 key 混用，可能误删他人数据 |
| DEP-6 | `mt.internal.secret` / `MT_INTERNAL_SECRET` | 生产必须覆盖为强随机值 | 内部调用签名可被伪造（R-05） |
| DEP-7 | 后端端口 | `8090`（8080 被占用） | 端口冲突启动失败 |

Profile（运行环境）：`application.yml` + `application-dev.yml` / `application-test.yml` / `application-prod.yml`；读写分离与模块库由各环境 yml 或环境变量中的 `dynamic.datasource.*` 决定。
**都必须显式写 `strict: true`**，不得依赖默认值。

---

## 4. 与设计的偏差

| # | 偏差 | 原因 | 是否影响契约 |
|---|---|---|---|
| D-A-01 | `SessionStore` 增加"会话定位键" `mt:sess:loc:{sessionId}` → ownerTenantId | tech-spec §7.1 的键结构是 `sess:{ownerTenantId}:{sessionId}`，但请求只带 `sessionId`，无法拼出键 | 否（纯内部实现；键结构仍保留租户维度） |
| D-A-02 | 新增 `TenantRuntimeConfig`（租户参数逐键缓存，TTL 300s；租户状态 60s） | tech-spec §14 只给了配置项，未定"谁读、怎么缓存"；F-06 要求参数变更对已登录会话立即生效 | 否 |
| D-A-03 | `DataPermissionHandler.getSqlSegment` 在 MP 3.5.12 的签名是 **`(Expression where, String msId)`，无 `Table` 参数**（与 tech-spec §6.4 写的三参签名不同） | 实测 javap 结果 | **是（影响 B）**：B 阶段的数据权限需改用 `MultiDataPermissionHandler`（`(Table, Expression, String)`）或在 SQL 里固定表别名约定。已在 §7 列为待决项 |
| D-A-04 | `/auth/me` 增加 `roleNames`、`dataScope`（Lead 前端联调追加） | 前端工作台展示需求 | 是，已回写 `api-contract.md` v1.3 |

---

## 5. 标准命令（离线）

```powershell
chcp 65001
$env:MAVEN_OPTS="-Dfile.encoding=UTF-8"
cd D:\workspaces\my-project\mt-plus\mt-server

# 构建 + 全量测试（含 *IT；需本机 MySQL mtrbac + Redis db5，见 test-plan §4）
mvn -o -B clean verify

# 启动（mysql profile；生产须设 MT_PROFILE，见 deployment-notes.md）
$env:MT_PROFILE="mysql"
java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -jar mt-admin\target\mt-admin-1.0.0.jar `
     --mt.auth.captcha-enabled=false

# 脚本化冒烟：同上 jar + automation/README.md
```

> **构建前务必先停应用进程**，否则 `clean` 无法删除被占用的 jar（P-09）。

**BOM 检查（每次提交前必跑，防 P-17）**：

```powershell
Get-ChildItem -Recurse -Include *.java,*.yml,*.sql,*.xml,*.md -File |
  Where-Object { $_.FullName -notlike '*\target\*' } | ForEach-Object {
    $b = [System.IO.File]::ReadAllBytes($_.FullName)
    if ($b.Length -ge 3 -and $b[0] -eq 0xEF -and $b[1] -eq 0xBB -and $b[2] -eq 0xBF) {
      "BOM: $($_.FullName)"
    }
  }
```

---

## 6. 测试清单

### 6.1 里程碑 A（61 个用例）

| 模块 | 测试类 | 用例数 | 关键断言 |
|---|---|---|---|
| framework | `ErrorCodeTest` | 6 | 26 个码与 PRD §12 逐条一致、HTTP 状态、文案、占位符渲染 |
| framework | `PageQueryTest` | 6 | 分页默认/越界 `A0210`、排序白名单 9 列、注入串被挡 |
| framework | `TenantContextTest` | 6 | set/get/clear、runAs 嵌套与异常恢复、缺失上下文抛异常 |
| framework | `TenantAwareTaskDecoratorTest` | 4 | 跨线程传递、执行后清理、100 次 A/B 交替不串租户 |
| framework | `TenantIdGuardAdviceTest` | 6 | `A0220` 三分支、Map 入参同样拦截 |
| framework | `InMemoryCacheStoreTest` | 5 | TTL/`-1`/`-2` 语义、SETNX、INCR |
| framework | `PasswordEncoderTest` | 2 | seed 密文与 `admin123` 匹配 |
| admin | `MtApplicationTests` | 8 | 上下文加载、**63** 菜单/**60** 权限码/**128** 模板授权、设置+OSS |
| admin | `AuthFlowIT` | 8 | 验证码契约、一次性、`A0234`、`A0233` 不可区分、全链路、Cookie 兜底、`A0200` |
| admin | `SessionLifecycleIT` | 5 | 登出→`A0230`、强制下线→`A0232`、并发 5 上限淘汰、滑动续期 |
| admin | `TenantIsolationIT` | 5 | 租户隔离、无上下文拒绝、`A0303` 且会话保留、空菜单 |

### 6.2 里程碑 B1（新增 41 个用例，累计 102）

| 模块 | 测试类 | 用例数 | 关键断言 |
|---|---|---|---|
| framework | `DataScopeServiceTest` | 9 | 5 类范围合并、`1` 短路、并集、无角色空集、停用角色排除、encode/decode、缓存命中 |
| framework | `RwRoutingDataSourceTest` | 8 | 未启用恒主库、读写按意图、写后读走主库、**事务内强制主库**、`@ForceMaster`、无从库、从库宕机 `A0110` 不降级、写不受影响 |
| framework | `SafeRoutingDataSourceTest` | 5 | 键不存在 → `DependencyUnavailableException`(A0110)、消息带键名、正常委托、**不吞其它异常**、保持 `instanceof DynamicRoutingDataSource` |
| framework | `LogicalDeleteHelperTest` | 5 | 后缀在列宽内、超长截断、不同主键不冲突、窄列安全、null 原值 |
| admin | `DataPermissionOrderTest` | 8 | **顺序** tenant→dataPermission 且 AND、scope1/2/3/5、并集、无角色 `1=2`、停用角色（均含行数断言） |
| admin | `TableStructureVerifierIT` | 4 | 正向通过（12 sys_ + 1 demo）、缺 `tenant_id` 失败并点名表、唯一索引首列错失败并点名索引、`sys_tenant` 豁免 |
| admin | `DemoUnavailableIT` | 2 | `@DS("demo")` 未配置 → **503 A0110**、且 master 上接口仍 200 |

### 6.3 里程碑 B2（新增 12 个用例，累计 114）

| 模块 | 测试类 | 用例数 | 关键断言 |
|---|---|---|---|
| admin | `CrossTenantAccessIT` | **9** | **越权矩阵（硬门禁）**：跨租户读/写 → `403 A0302` + 数据未变；范围外详情/编辑/删除 → `403 A0304` + 数据未变；无权限码 → `403 A0301` + 无新增行；伪造 `tenantId` → `400 A0220` + 无新增行；另有"范围内可访问"正向对照与"列表静默过滤" |
| framework | `TenantIdGuardAdviceTest` | 9（+3） | 前移到原始 JSON 扫描：数字/字符串 `tenantId`、null、非 JSON、空 body、Map 兜底 |

> 夹具使用**真实开通逻辑** `TenantProvisioner.provision()` 生成菜单副本与模板角色，
> 因此 `CrossTenantAccessIT` 同时验证了 C-01（B2 时 **48** 菜单 + 3 角色 + **50** 行授权；**现行 seed v1.2：63 / 3 / 65**）。

### 6.4 里程碑 B3（新增 13 个用例，累计 127）

| 模块 | 测试类 | 用例数 | 关键断言 |
|---|---|---|---|
| admin | `RolePermissionInvalidationIT` | **8** | 改授权/清空授权/删角色/停用角色/停用用户/改数据范围（1 类 + 自定义部门）**全部实测耗时**；菜单树 `tenantId`（平台=0、租户副本=1） |
| admin | `MonitorSessionIT` | **5** | **持 `forceLogout` → `sessionKey` 非空；不持 → `null`；两者 `sessionId` 均脱敏（12 位、`****` 结尾）**；强制下线他人 → 被下线者 `A0232`；下线自己 → `A0202`；跨租户 → `A0302` |

**权限/数据范围失效实测耗时（本机 H2 + 内存存储，含 HTTP 往返）**：

| 场景 | 实测 | 要求 |
|---|---|---|
| US-17 改角色授权 → `/auth/perms` 生效 | **28 ms** | ≤ 5000 ms |
| AC-17-3 清空授权 → 权限码清空 + 路由为空 | **18 ms** | ≤ 5000 ms |
| AC-19-2 删除角色 → 权限回收 | **29 ms** | ≤ 5000 ms |
| AC-18-4 停用角色 → 权限失效 | **26 ms** | ≤ 5000 ms |
| AC-15-2 停用用户 → 旧会话 `A0236` | **17 ms** | ≤ 5000 ms |
| AC-21 改数据范围（3→1）→ 列表立即多出 `u_admin` | **20 ms** | ≤ 5000 ms |
| AC-21-2 改自定义部门 → 列表立即只剩 `u_admin` | **50 ms** | ≤ 5000 ms |

> 结论：全部 **≤ 50 ms**，比 5 秒要求快两个数量级；机制是"事务提交后 `INCR` 权限/数据范围版本号，
> 读路径每次先取版本号"，因此**无需重新登录**、无需等待 TTL。

### 6.5 里程碑 B4（新增 4 个用例，累计 132）

| 模块 | 测试类 | 用例数 | 关键断言 |
|---|---|---|---|
| admin | `DictAndAuditIT` | **4** | 字典类型/项 CRUD、C5 下拉仅启用项、**C9 分页含停用项**、删除类型有字典项 → `A0204`；**操作日志异步落库**（`title=用户管理`、`business_type=1`、密码脱敏 `***` 且不含明文）；**登录日志成功/失败都落库**（失败 `msg` 含 `A0233`） |

---

## 7B. 里程碑 B4 交付内容（已完成）

| 能力 | 实现 | 说明 |
|---|---|---|
| 字典 9 端点（含 C9） | `DictController`、`DictService`、`DictDtos`、`SysDictType`/`SysDictData` + Mapper | P2 下限：单表维护 + 前端下拉 |
| demo 5 端点 | `DemoProductController`、`DemoProductService`（`@DS("demo")` 标在 **Service 方法**）、`DemoProductProbeService`、`DemoProductMapper`（`@DataScope(deptColumn="dept_id", userColumn="create_by")`） | 零改动权限内核即获得租户隔离/按钮权限/数据范围/多数据源 |
| 审计日志 | `@OperLog`+`BusinessType`+`OperLogAspect`+`SensitiveMasker`（framework）、`AuditSink`/`OperLogRecord`/`LoginLogRecord`（SPI）、`AuditSinkImpl`（system，`@Async("mtLogExecutor")` 吞异常） | 写端点已标注 `@OperLog`（GET 不记）；密码/手机号/邮箱脱敏 + `SensitiveMasker.MAX_LENGTH=2000` |
| 登录日志（F-50） | `AuthService.login` 包一层：成功/失败都异步落库，失败 msg 含错误码；租户未识别时 `tenant_id=0` 并标注 | 不影响登录主流程 |
| OpenAPI 分组（F-59） | `OpenApiConfig`：10 个 `GroupedOpenApi` | `/v3/api-docs`、`/swagger-ui/index.html` |
| 三份 profile（F-60） | `application-mysql.yml`（共享库+Redis db5+demo 库）、`application-rw.yml`（+slave）、`application-full.yml`（+slave+demo） | 密码统一加引号（`"Yxl06@@Mysql"`），避免 `@` 解析失败 |
| 测试数据脚本 | `docs/02-design/seed-test-data.sql` | 平台租户+admin、tenantA/tenantB（各 **63** 菜单副本 + 3 模板角色 + **65** 模板授权）、每租户 2 部门（父子）、5 类数据范围各 1 账号 + `a_admin`/`b_admin`/`a_min`；**统一明文 `Test@1234`**；文件头标注"禁止用于生产" |

### 7B.1 真实 MySQL + Redis 冒烟结果（B4 证据）

| # | 证据 | 结果 |
|---|---|---|
| 1 | `CREATE DATABASE mtrbac / mtrbac_demo` + `db-schema.sql` + `seed-data.sql` | ✅ 29 + 13 条语句全部执行成功 |
| 2 | `SHOW TABLES` | ✅ **13 张**（12 张 `sys_*` + `demo_product`） |
| 3 | 初始化断言 | ✅ G3 实测 `sys_menu(tenant 0)=48`、`distinct perms=45`、`sys_role_menu=98`；**维护线 seed v1.2：63 / 60 perms / 128 模板授权**（见 `release-checklist` §3.2） |
| 4 | `mysql` profile 启动（Redis db5） | ✅ `Started MtApplication in 8.6s`；F-62 通过（12 表）；`SafeRoutingDataSource` 已包装 |
| 5 | 验证码存 Redis | ✅ `mt:captcha:{key}` type=string ttl=119s，从 Redis 读到明文后登录成功 |
| 6 | 登录 → me → routers → perms → 登出 → 401 | ✅ 全链路通过；`/auth/perms` 返回 **45** 个码；`/auth/routers` 4 个根节点 |
| 7 | Redis 会话键规范 | ✅ `mt:sess:0:{sid}`、`mt:sess:loc:{sid}`、`mt:sess:user:0:1`(zset)，ttl≈1799s |
| 8 | **重启后会话仍有效** | ✅ 停进程 → Redis 键仍在 → **新 JVM** 用旧 `sessionId` 请求 `/auth/me` → **HTTP 200** |
| 9 | **`@DS("demo")` 真生效** | ✅ 诊断接口返回库名 `mtrbac_demo`；`mtrbac_demo.demo_product=2 行` 而 `mtrbac.demo_product=0 行`，`GET /api/demo/product/page` 返回该 2 行 |
| 10 | 冒烟后处置 | ✅ 应用进程已停、8090 释放；**`mtrbac` / `mtrbac_demo` 库保留**（G4 使用），未触碰任何既有业务库 |

> Redis 用 **db5**（启动前 `DBSIZE=0`）；`db0` 有用户既有 2 个 key，未使用。

> **R-13（Lead 裁决，已记入 `docs/03-dev/gate-review.md`）**：本机无第二个 MySQL 实例，
> `application-rw.yml` 的 slave 指向同一实例。**真实主从链路为 G5 环境前置条件**；
> 读写分离的**路由决策**已由 `RwRoutingDataSourceTest` 8 用例覆盖（含**事务内强制主库**、
> **从库宕机不降级**、写后读走主库、`@ForceMaster`）。

---

## 7. 里程碑 B 待办与已知技术待决项

### 7.1 待办（系统模块）

1. **数据权限**：`DataScope` 注解 + `DataScopeRegistry` + `DataPermissionInterceptor` 注册（**需先解决 D-A-03 的签名差异**）+ `OwnershipChecker`（先查后写、`A0302`/`A0304`/`A0203` 判定顺序）。
2. **多数据源**：`RwRoutingDataSource`、`RwContext`、`RwRouteInterceptor`、`DataSourceConfig`（master/slave/demo）、`SafeRoutingDataSource`（独立库未配置 → `A0110`）、`@DS("master")` 标注到 framework 的 sys_* Mapper。
3. **CRUD 接口**：租户(9)、部门(5)、用户(8)、角色(11)、菜单(5)、监控(4)、字典(9)、示例(5) ≈ 56 个端点。
4. **审计**：`@OperLog` + `OperLogAspect` + `SensitiveMasker` + `AuditSink`（异步、失败不阻塞）、登录日志（F-50）。
5. **启动期表结构校验（F-62）**：`TableStructureVerifier`（`DatabaseMetaData` + fail-fast + `sys_tenant` 豁免）。
6. **逻辑删除工具（C-02）**：`LogicalDeleteHelper`（唯一列后缀改写）+ 关联表"复活式写入"。
7. **菜单副本复制（C-01）**：`Map<oldMenuId,newMenuId>` 两遍写入 + 角色/授权复制。
8. **OpenAPI 分组**（F-59）、三份 profile（F-60）、demo 模块 CRUD（F-63）。

### 7.2 已知技术待决项（需 Lead 决策）

| # | 事项 | 影响 | 建议 |
|---|---|---|---|
| ~~Q-G3-01~~ | ~~`DataPermissionHandler` 签名无 `Table`~~ | — | **已裁决并落地**：改用 `MultiDataPermissionHandler`（三参），tech-spec §6.4 已标注"G3 实测修正" |
| ~~Q-G3-02~~ | ~~`demo` 库未配置时抛 `CannotFindDataSourceException`~~ | — | **已裁决并落地**：`SafeRoutingDataSource` 包装 + **`strict: true`**（见 P-13），tech-spec §4.8 已补降级语义 |
| Q-G3-03 | 本机 Redis 需密码且凭据未提供 | 里程碑 A/B1 用 `memory` 存储；Redis 实现无真实环境验证 | **凭据已到位**：B2~B4 收尾做真实 MySQL+Redis 冒烟（Redis 用 db5，红线：只碰新建 `mtrbac` 库） |
| Q-G3-04 | 真实 `demo` 模块的 `@DS` 应标在 Mapper 还是 Service | 本次探针测试用显式 `push/poll` 规避了"注解是否被 AOP 织入"的不确定性 | B4 接入真实 `demo` 模块时先验证 `@DS` 标在 Mapper 接口上是否生效（tech-spec §4.5 要求标在 Mapper 上） |

---

## 7A. 里程碑 B1 交付内容（已完成）

| 能力 | 实现类 | 对应设计 |
|---|---|---|
| 数据权限注解与注册 | `DataScope`、`DataScopeMeta`、`DataScopeRegistry`、`DataScopeProperties` | §6.1 |
| 数据权限计算与缓存 | `DataScopeRule`、`DataScopeService`（版本号缓存） | §6.2/§6.3、§8 |
| 数据权限 SQL 注入 | `MtDataPermissionHandler`（`MultiDataPermissionHandler`） | §5.6、§6.4 |
| 先查后写 | `OwnershipChecker`（A0302 → A0304 → A0203 判定顺序） | §6.5 |
| 逻辑删除 | `LogicalDeleteHelper`（唯一列后缀改写） | §12.2 |
| 读写分离 | `RwKey`、`RwIntent`、`RwContext`、`RwProperties`、`RwRoutingDataSource`、`RwRouteInterceptor`、`ForceMaster`+Aspect | §4.4 |
| 模块库降级 | `SafeRoutingDataSource`、`SafeRoutingDataSourcePostProcessor`、`DependencyUnavailableException` | §4.8 |
| 启动期表结构校验 | `TableVerifyProperties`、`TableVerifyException`、`TableStructureVerifier`（V-1~V-4） | §10 |
| SPI 扩展 | `OrgDataProvider` + `OrgDataProviderImpl`（本部门及以下，内存 BFS，MySQL/H2 通用） | §6.2 |

> **注**：`slave` / `demo` 两个逻辑库的**实际配置**留到 B4（需要真实从库/独立库；本机无第二个 MySQL 实例）。B1 已交付全部组件与单测，`master` 的 `SafeRoutingDataSource` 包装已生效（实测 503）。

---

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-12-09 | 里程碑 A 完成：三项验证通过、61 用例全绿、6 个认证端点跑通 curl 冒烟、9 条踩坑记录、4 项设计偏差、3 项技术待决 |
| v1.1 | 2026-12-09 | 里程碑 B1 完成：数据权限（注解+注册+合并+SQL 注入）、多数据源（读写分离路由 + 模块库降级 + `strict`）、F-62 启动校验、`OwnershipChecker`、`LogicalDeleteHelper`；新增 41 用例（累计 **102**，全绿）；新增踩坑 P-12~P-17；tech-spec §4.8/§6.4/§1.2 已按裁决回写 |
| v1.2 | 2026-12-09 | 里程碑 B2 完成：租户 9 + 部门 5 + 用户 8 = **22 个端点**、`TenantProvisioner`（C-01 菜单/角色/授权复制）、`@IgnoreTenant`（含 `internalProbe`）、防篡改前移到原始 JSON；新增 12 用例（累计 **114**，全绿）；越权矩阵 4 类全覆盖；新增踩坑 P-18~P-23；`repackage` 重复绑定已修；tech-spec §4.5 按 Q-G3-04 改写（`@DS` 标 Service） |
| v1.3 | 2026-12-09 | 里程碑 B3 完成：角色 11 + 菜单 5 + 监控 4 = **20 个端点**（累计 42）；权限/数据范围缓存失效**实测 ≤50ms**；菜单树 `tenantId`；会话脱敏 `sessionKey` 双路径；墓碑增加 `reason`（修 AC-15-2 语义）；新增 13 用例（累计 **127**，全绿）；新增踩坑 P-24~P-26；新增 §5B 前端/QA 交接事项 |
| v1.4 | 2026-12-09 | 里程碑 B4 完成（G3 收尾）：字典 9 + demo 5 = **14 个端点**（累计 **56**，契约 67 个中余下 11 个为个人中心/租户切换/前端专用）；审计日志（`@OperLog` 25 处 + 登录日志）、OpenAPI 10 分组、三份 profile、`seed-test-data.sql`；**真实 MySQL+Redis 冒烟 10 项证据全过（含"重启后会话仍有效"与 `@DS` 真路由）**；新增 4 用例（累计 **132**，全绿）；新增踩坑 P-27（DS-2 真实翻车 → `SystemDs`）；`mt-plus/` 已 `git init` 并提交 B3 基线 |
| v1.5 | 2026-12-09 | **G4 缺陷修复轮**：BUG-001（P0，A7/A8 从未实现）→ 补齐 `TenantSwitchService` + 2 端点 + `@AllowTenantIdInBody` + platformAdmin 三处短路；BUG-002（R9 响应字段名不符契约）→ `MenuAssignResult`；OBS-001（h2 Redis health）→ 关闭 indicator；新增 `TenantSwitchIT` **9 用例**（累计 **141**，全绿）；新增踩坑 P-28~P-31 |
| v1.6 | 2026-12-09 | **G4 第二轮缺陷修复**：BUG-004（P0，`@AllowTenantIdInBody` 漏标 T5/T6 → 租户管理全不可用）→ 补标注 + tech-spec §5.4.1 语义清单化；BUG-003（P1，角色/菜单/部门详情跨租户返回 A0203）→ 统一 `A0302`；OBS-002（demo 种子恒为 6 行）；P-34（会话列表改倒序）；新增 `TenantManageIT` 7 + `DetailCrossTenantIT` 8 = **15 用例**（累计 **156**，全绿）；已清理 G4 遗留测试租户 `qa83214d`/`qpc00ff1` 与 demo 库 2 行残留 |
| v1.7 | 2026-12-09 | **G5 发布准备（开发侧）**：新增 `docs/03-dev/deployment-notes.md`（启动命令 / DEP-1~DEP-8 / `strict` 后果 / DB 初始化顺序 / Redis / 端口 / **常见启动失败排查表** / 11 项发布自查）；配置参数化 `MT_SWAGGER_ENABLED`、`MT_LOG_LEVEL`、`MT_TOMBSTONE_SECONDS`；开启 K8s 探针分组；修复 P-35（未知路径 500→**404 A0203**）与 P-36（残留配置键）；新增 `HttpErrorSemanticsIT` 3 用例 |
| v1.8 | 2026-12-09 | **DEP-8 升级为 fail-fast（Lead 裁决）**：`spring.profiles.active: ${MT_PROFILE:}` 去掉默认值；`StartupBannerListener` 在**环境准备阶段**拒绝无 profile 启动（实测：Tomcat 未绑定端口即退出，报错文案直达根因）；启动横幅打印 `Active profiles` + 脱敏数据源 URL；`h2` 激活打印 ⚠️ WARN 多行横幅；`deployment-notes` DEP-8 改写 + 排查表补 2 行 + 自查加"横幅核对"与"swagger 必须 false"；新增 `StartupDiagnosticsIT` 3 + `StartupProfileGuardTest` 4 = **7 用例**（累计 **166**，全绿）；新增踩坑 P-37 |
| v1.9 | 2026-12-09 | **E3 缺陷修复**：BUG-005（P1，`rw`/`full` 起不来，`spring.profiles.include` 在 profile-specific 文件非法）→ 改用 `spring.profiles.group`；OBS-004（模块库不可达拖垮整个应用）→ `initialization-fail-timeout: -1` + `MyBatisSystemException` 穿透映射 503；**新增 `AllProfilesStartupIT`（4 形态真实启动，CI 必过）** + `ModuleDatasourceUnavailableIT` 2 = **6 用例**（累计 **172**，0 skipped 全绿）；实测 `rw` → `[rw, mysql]`、`full` → `[full, mysql, rw]`，health UP、captcha 200；新增踩坑 P-38 与 OBS-004 |
| v2.0 | 2026-12-09 | **BUG-006 修复（读写分离真切库）**：`SafeRoutingDataSourcePostProcessor` 装配 `RwRoutingDataSource`（此前从未装配）；删除 mysql.yml 的 `rw.enabled: false`（profile 顺序覆盖）；`TraceIdFilter` 每请求清 `RwContext`；`hasIntent()` 未打标保守走主库；新增 **`RwReadFromSlaveIT` 3（`CURRENT_CATALOG` 连接级断言）+ `RwSlaveUnavailableIT` 3 = 6 用例**（累计 **178**，全绿）；新增 **`docs/03-dev/datasource-verification.md`** 与 `deployment-notes §8`（主从/模块库启用前的连接级必跑清单）；真实 MySQL 取证：从库=不存在的库 → 读 `503 A0110`、写 `200`；新增踩坑 P-39 |
| v2.1 | 2026-12-09 | **BUG-007（P0）+ BUG-008（P1）修复**：补齐个人中心 P1/P2/P3（`ProfileController`/`ProfileService`/`ProfileDtos`，P2 采用"null=不改/空串=清空"语义）；**新增 `ContractEndpointCoverageTest`（契约端点 vs `RequestMappingHandlerMapping` 双向比对，补齐前实测能精确列出 3 个缺失端点）**；**写意图入口置位**（`TraceIdFilter` + `AuthInterceptor` 按 HTTP 方法置 WRITE，且 `clear()` 后重建）；新增 **`ProfileIT` 13 + `RwWriteGoesToMasterIT` 5 + `ContractEndpointCoverageTest` 3 = 21 用例**（累计 **199**，全绿）；`datasource-verification.md` 补 **§6 第四层：能力矩阵双向验证**；新增踩坑 P-40（防复发必须机械化）、P-41（能力矩阵双向验证）；真实 MySQL 故障态实测：读 `503` + 写（POST/PUT/DELETE）全 `200` |
| v2.2 | 2026-12-09 | **BUG-BE-01（P0）修复 + 契约 A5 path 规范定稿**：登录/登出补 `Set-Cookie`（Spring `ResponseCookie`，`HttpOnly; Path=/; SameSite=Lax`，HTTPS 可配 `Secure`）；新增 `cookieSecure`/`cookieSameSite` 配置；孤儿路由节点改下发**绝对路径**（修前端 BUG-UI-01 的后端半边）并写入 `api-contract §2 A5` 与 `A2` 响应头规范；新增 **`SessionCookieIT` 5 + `SessionCookieSecureIT` 1 + `RouterPathSpecIT` 1 = 7 用例**（累计 **206**，全绿）；新增踩坑 P-42（配置定义了但没人用）、P-43（契约须写死数据形态）；清理前端测试租户 `tenantui`(13) |
