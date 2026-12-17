# 技术方案（G2）— 多租户 RBAC 通用框架

| 项 | 内容 |
|---|---|
| 文档编号 | mtrbac-tech-v1.0 |
| 阶段 | G2 设计 |
| 版本 | v1.1 |
| 日期 | 2026-12-16 |
| 主责 | dev |
| 上游依据 | `../00-project/project-charter.md`（D-01/D-03/D-04、R-01~R-06）、`../00-project/environment-baseline.md`（离线依赖基线）、`../01-product/prd.md`、`../01-product/permission-model.md`、`../01-product/data-dictionary.md`、`../01-product/gate-review.md`（D-05~D-10、C-01~C-04） |
| 关联交付物 | `./api-contract.md`、`./db-schema.sql`、`./seed-data.sql` |
| 冻结方式 | Lead 批准后置 v1.0-frozen；G3 不得在编码期自行更改本文件的决策项，需走变更控制 |

> 本文件只做**决策级设计**，不含 Java 源码、不建 Maven 工程（属 G3）。
> 所有"必须""禁止"字样均为 G3 的硬约束；所有 `§x.y` 引用若指上游文档，均已标注文件名。
> 冲突处理原则：以 `gate-review.md` 的 Lead 裁决为准；本文件发现的**需求矛盾**统一收敛到 §15「待 Lead 裁决项」，不擅自修改需求文档。

---

## 0. 决策速查（G3 只看这一节也能开工）

| 编号 | 决策 | 结论 | 章节 |
|---|---|---|---|
| T-01 | 工程形态 | Maven 多模块单体：`framework`（内核）/`system`（系统功能）/`demo`（接入示例）/`admin`（启动） | §2 |
| T-02 | 依赖基线 | **Spring Boot 4.2.0** + MyBatis-Plus 3.5.19（`mybatis-plus-spring-boot4-starter`）+ **mybatis-plus-jsqlparser 3.5.19（jsqlparser 5.4）** + dynamic-datasource 4.6.0（boot4 starter）+ springdoc 3.3.0 + mysql-connector-j 26.10.0 + spring-security-crypto 7.2.0 + JUnit 6.1.3（含 Jackson 3，见 §1.5） | §1 |
| T-03 | 租户上下文 | `TenantContext`（ThreadLocal，不可继承）+ `TenantAwareTaskDecorator` 跨线程；空上下文禁止执行 SQL | §3 |
| T-04 | 数据源分层 | 逻辑库（`@DS`：master/demo）× 物理库（自研 `RwRoutingDataSource`：master/slave），两层解耦 | §4 |
| T-05 | 事务内强制主库 | `determineCurrentLookupKey()` 首判 `TransactionSynchronizationManager.isActualTransactionActive()` | §4.4 |
| T-06 | 拦截器顺序 | TenantLine → DataPermission → Pagination（+可选 BlockAttack 默认关） | §5.1 |
| T-07 | 数据权限实现 | **用 MP 内置 `DataPermissionInterceptor` + 自研 `MultiDataPermissionHandler`（三参，可拿 `Table` 别名）**，不自研 SQL 改写（G3 实测修正，见 §6.4） | §5.6 |
| T-08 | 会话 | Redis Session，Header `Authorization: Session <id>` 优先、Cookie `MT_SID` 兜底；键 `mt:sess:{ownerTenantId}:{sessionId}` | §7 |
| T-09 | C-01 | 菜单副本用**数据库自增新 ID**（模板显式 ID 1000–1913，自增起点 10000），内存维护 `old→new` 映射表回填 `parent_id` 与 `sys_role_menu.menu_id` | §12.1 |
| T-10 | C-02 | `del_flag` 参与唯一索引；逻辑删除时**统一改写唯一业务列**为 `LEFT(原值, N)+'_d'+LPAD(主键,7,'0')`；关联表唯一索引**必须含 `del_flag`** | §12.2 |
| T-11 | C-03 | `@DataScope(userColumn="create_by", deptColumn="dept_id")` 显式声明，可配置；声明列不存在→启动失败，运行期兜底 `A0100` | §12.3 |
| T-12 | C-04 | **权限版本号 + 缓存键含版本**：`INCR mt:perm:ver:{t}:{u}`，读路径先取版本号；生效延迟 < 1s | §8 |
| T-13 | 响应体 | `R<T>{code,msg,data,traceId}`；`PageResult<T>{total,pageNum,pageSize,list}` | §9 |
| T-14 | 表结构校验 | 启动期 `DatabaseMetaData` 扫描 + fail-fast，**不可配置关闭**，仅 `sys_tenant` 硬编码豁免 | §10 |
| T-15 | 审计 | `@OperLog` + AOP + 异步落库（`TaskDecorator` 传租户），失败仅 ERROR 日志 | §11 |
| T-16 | Redis 不可用 | 登录/鉴权直接 `503 A0110`，**不提供本地会话兜底**（N-07） | §7.9 |

---

## 1. 依赖与版本基线（升级后已逐个实测）

### 1.1 依赖清单与版本确认结果

仓库：`G:\mavenRepository\repository_new`（`settings.xml` 已指向）。2026-12-16 升级时，本地仓库缺失的 Boot 4.2.0 配套 artifact 已从 Maven 镜像（`maven.aliyun.com`）拉取补齐到本地仓库；日常构建仍必须带 `-o`（保证离线可复现）。

| # | groupId:artifactId | 版本 | 用途 | 声明位置 |
|---|---|---|---|---|
| 1 | `org.springframework.boot:spring-boot-starter-parent` | **4.2.0** | 根 parent（Spring Framework 7.1.0 / Jackson 3.1.8 / Tomcat 11.0.27） | parent POM |
| 2 | `spring-boot-starter-webmvc` | 4.2.0 | Web MVC（Boot 4 官方 starter，替代已 deprecated 的 `spring-boot-starter-web`） | framework |
| 3 | `spring-boot-starter-validation` | 4.2.0 | Jakarta Validation | framework |
| 4 | `spring-boot-starter-aspectj` | 4.2.0 | `@OperLog`、`@IgnoreTenant` 切面（**Boot 4 移除 `spring-boot-starter-aop`**，改用本 starter，传递 `aspectjweaver:1.9.27`） | framework |
| 5 | `spring-boot-starter-data-redis` | 4.2.0 | Lettuce + RedisTemplate | framework |
| 6 | `spring-boot-starter-jdbc` | 4.2.0 | HikariCP、事务管理器 | framework |
| 7 | `spring-boot-starter-actuator` | 4.2.0 | `/actuator/health`（AC-31-1） | admin |
| 8 | `spring-boot-starter-test` | 4.2.0 | JUnit 6 / Mockito / AssertJ | 各模块 test |
| 9 | `spring-boot-starter-webmvc-test` | 4.2.0 | `@AutoConfigureMockMvc` / MockMvc 自动配置（Boot 4 拆出的独立 starter） | admin test |
| 10 | `spring-boot-maven-plugin` | 4.2.0 | 可执行 jar | admin |
| 11 | `com.baomidou:mybatis-plus-spring-boot4-starter` | **3.5.19** | ORM（**Boot 4 必须用 boot4 专用 starter**） | framework |
| 12 | **`com.baomidou:mybatis-plus-jsqlparser`** | **3.5.19** | **SQL 解析（分页/租户/数据权限拦截器的必需依赖）** | framework |
| 13 | `com.baomidou:mybatis-plus-extension` | 3.5.19 | `InnerInterceptor` 体系 | 由 11 传递，POM 中显式 pin |
| 14 | `com.baomidou:mybatis-plus-jsqlparser-common` | 3.5.19 | 由 12 传递 | 传递 |
| 15 | `com.github.jsqlparser:jsqlparser` | **5.4** | 由 12 传递（`mybatis-plus-jsqlparser:3.5.19` 的 pom 声明 `jsqlparser:5.4`） | 传递，**不手工指定** |
| 16 | `com.baomidou:dynamic-datasource-spring-boot4-starter` | **4.6.0** | `@DS`、`DynamicDataSourceContextHolder`（Boot 4 专用 starter） | framework |
| 17 | `org.springdoc:springdoc-openapi-starter-webmvc-ui` | **3.3.0** | OpenAPI/Swagger UI（3.x 为 Boot 4 对应大版本） | framework |
| 18 | `com.mysql:mysql-connector-j` | **26.10.0**（Boot BOM 管理） | 运行期驱动 | admin（runtime） |
| 19 | `org.springframework.security:spring-security-crypto` | **7.2.0**（Boot BOM 管理） | **仅取 BCrypt**（不引入 Spring Security 过滤器链） | framework |
| 20 | `org.projectlombok:lombok` | 1.18.48（Boot BOM 管理） | 样板代码 | 各模块 |
| 21 | `org.junit.jupiter:junit-jupiter` | **6.1.3**（Boot BOM 管理） | 单测 | test |
| 22 | `org.junit.platform:junit-platform-launcher` | 6.1.3（随 junit-jupiter 6.1.3；surefire 3.6.1 自带 launcher 1.14.4） | surefire 必需 | test |
| 23 | `org.mockito:mockito-core` | 5.24.0（Boot BOM 管理） | Mock 单测 | test |
| 24 | `org.mybatis:mybatis-spring` | 4.1.0（由 11 传递） | 集成 | 传递 |

**不使用**：`flyway-core`、`org.mindrot:jbcrypt`（改用 `spring-security-crypto`）、MapStruct、Hutool、Sa-Token、Caffeine、`commons-pool2`（Lettuce 默认共享连接即可）、`mybatis-plus-jsqlparser-4.9`（无需使用）、embedded-redis（改用 `InMemorySessionStore` 测试替身）。

### 1.2 为什么必须显式引入 `mybatis-plus-jsqlparser`

MyBatis-Plus 自 3.5.9 起把 jsqlparser 相关能力从 `mybatis-plus-extension` 拆成独立 artifact `mybatis-plus-jsqlparser`（内含 `JsqlParserSupport`、`Expression` 工具、`Table`/`Select` 访问器）。

本项目要用的三个组件全部依赖它：

1. `PaginationInnerInterceptor`（分页/COUNT 改写）；
2. `TenantLineInnerInterceptor`（租户条件注入、INSERT 补列）；
3. `DataPermissionInterceptor`（数据权限 WHERE 注入）及其 handler
   （`DataPermissionHandler` / `MultiDataPermissionHandler`）。

**G3 实测（`jar tf` 逐个核对，2026-12-09；3.5.19 复核于 2026-12-16）** —— 这些类**根本不在** `mybatis-plus-extension` 里，全部在 `mybatis-plus-jsqlparser:3.5.19`：

| 类 | 所属 jar |
|---|---|
| `plugins/MybatisPlusInterceptor` | `mybatis-plus-extension` |
| `plugins/inner/TenantLineInnerInterceptor` | **`mybatis-plus-jsqlparser`** |
| `plugins/inner/DataPermissionInterceptor` | **`mybatis-plus-jsqlparser`** |
| `plugins/inner/PaginationInnerInterceptor` | **`mybatis-plus-jsqlparser`** |
| `plugins/inner/BlockAttackInnerInterceptor` | **`mybatis-plus-jsqlparser`** |
| `plugins/inner/BaseMultiTableInnerInterceptor` | **`mybatis-plus-jsqlparser`** |
| `plugins/handler/DataPermissionHandler` | **`mybatis-plus-jsqlparser`** |
| `plugins/handler/MultiDataPermissionHandler` | **`mybatis-plus-jsqlparser`** |

> **结论（回答 Lead 的确认项）**：`MultiDataPermissionHandler` **同样要求** `mybatis-plus-jsqlparser`，
> 且本项目用到的**四个** InnerInterceptor 与**两个**数据权限 handler 全部来自该 artifact。
> 只引 `mybatis-plus-spring-boot4-starter` 时，编译期可能在用到具体类型前通过，但容器初始化
> `MybatisPlusInterceptor` 或首个分页/租户 SQL 执行时即抛 `NoClassDefFoundError`。

**缺失后果**：编译期可能通过（只引 starter 时若未直接使用相关类型），但一旦容器初始化 `MybatisPlusInterceptor` 或首次执行分页查询，即抛 `NoClassDefFoundError: com/baomidou/mybatisplus/extension/toolkit/jsqlparser/...` 或 `ClassNotFoundException: net/sf/jsqlparser/...`，表现为"启动成功、首个列表请求 500"。

**结论（G3 硬约束）**：`mt-framework/pom.xml` 必须同时声明：

```xml
<dependency>
  <groupId>com.baomidou</groupId>
  <artifactId>mybatis-plus-spring-boot4-starter</artifactId>
  <version>${mybatis-plus.version}</version>   <!-- 3.5.19 -->
</dependency>
<dependency>
  <groupId>com.baomidou</groupId>
  <artifactId>mybatis-plus-jsqlparser</artifactId>
  <version>${mybatis-plus.version}</version>   <!-- 必须同为 3.5.19，与 starter 版本号保持一致 -->
</dependency>
```

版本一致性是硬要求：`mybatis-plus-jsqlparser:3.5.19` 依赖 `mybatis-plus-jsqlparser-common:3.5.19` 与 `jsqlparser:5.4`，与 `mybatis-plus-extension:3.5.19` 的 `InnerInterceptor` SPI 二进制兼容；跨版本组合（如 jsqlparser 3.5.14 配 extension 3.5.19）不保证兼容，**禁止**。

`jsqlparser` 核心包由 MP 传递决定（5.4），**G3 不得手工指定**，否则会与 MP 内部 API 不匹配。

### 1.3 构建硬约束（承接环境基线 §3.2）

1. 所有 `mvn` 命令带 `-o`；每个新模块加依赖后先跑 `mvn -o dependency:resolve`。确需补包时可联网用 `mvn dependency:get` / `mvn -B` 从 Maven 镜像补齐到本地仓库（2026-12-16 升级 Boot 4.2.0 即如此），补齐后仍以 `-o` 复现构建。
2. 源文件禁止 BOM（`javac` 会报 `非法字符: '\ufeff'`）。
3. 统一 `chcp 65001` + `$env:MAVEN_OPTS="-Dfile.encoding=UTF-8"` + `mvn -o -B`。
4. 后端端口 `8090`（8080 被占用）。

### 1.4 父 POM `dependencyManagement` 清单（G3 直接照抄）

```xml
<properties>
  <java.version>17</java.version>
  <mt.version>1.0.0</mt.version>
  <mybatis-plus.version>3.5.19</mybatis-plus.version>
  <dynamic-ds.version>4.6.0</dynamic-ds.version>
  <springdoc.version>3.3.0</springdoc.version>
  <aws.sdk.version>2.29.45</aws.sdk.version>
</properties>
```

> JUnit 6.1.3、mysql-connector-j 26.10.0、spring-security-crypto 7.2.0、lombok 1.18.48、mockito 5.24.0、maven-surefire-plugin 3.6.1 等均由 Spring Boot 4.2.0 parent 统一管理，**不在子 POM 覆盖**。

| 分组 | artifact | 版本 | scope |
|---|---|---|---|
| MP | `mybatis-plus-spring-boot4-starter` | 3.5.19 | compile |
| MP | `mybatis-plus-jsqlparser` | 3.5.19 | compile |
| MP | `mybatis-plus-extension` | 3.5.19 | compile（pin，防传递漂移） |
| DS | `dynamic-datasource-spring-boot4-starter` | 4.6.0 | compile |
| 文档 | `springdoc-openapi-starter-webmvc-ui` | 3.3.0 | compile |
| 驱动 | `mysql-connector-j` | 26.10.0（Boot BOM） | runtime |
| 加密 | `spring-security-crypto` | 7.2.0（Boot BOM） | compile |
| 切面 | `spring-boot-starter-aspectj` | 4.2.0 | compile（替代 `spring-boot-starter-aop`） |
| 内部 | `mt-framework` / `mt-system` / `mt-demo` | ${mt.version} | compile |

**不引入**：`spring-boot-starter-security`（会激活默认过滤器链，与自研鉴权链冲突；BCrypt 只需 `spring-security-crypto`）。

### 1.5 Spring Boot 4.2.0 升级适配（v1.1）

> 2026-12-16：框架由 **Spring Boot 3.4.4 → 4.2.0**（Spring Framework 7.1.0 / Jackson 3.1.8 / Tomcat 11.0.27 / Spring Security 7.2.0）。
> 升级中本地仓库缺失的 Boot 4.2.0 配套 artifact 已从 Maven 镜像联网拉取补齐。
> 本节记录 Boot 4 升级引入的适配点，是 §1.1 版本表的补充硬约束。

| # | Boot 4 变化 | 影响 | 本项目适配 |
|---|---|---|---|
| A-1 | 默认 JSON 库由 Jackson 2 换为 **Jackson 3**：`tools.jackson.databind.*`（注解仍在 `com.fasterxml.jackson.annotation`）；`fieldNames()/fields()/findValuesAsText()` 等旧 API 被删除 | 业务代码与测试的 `ObjectMapper`/`JsonNode`/`ObjectNode` 导入与调用全部不同；`Jackson2ObjectMapperBuilderCustomizer` 不存在 | 运行期与测试代码统一改用 `tools.jackson.databind.*`；`JacksonConfig` 改为实现 `org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer`，用 `SimpleModule` 注册 `LocalDateTime` 序列化/反序列化，`changeDefaultPropertyInclusion` 保持"空值不省略" |
| A-2 | 移除 `spring-boot-starter-aop`（更名为 `spring-boot-starter-aspectj`） | `@Aspect` 切面（`@OperLog`、`@IgnoreTenant`、`@ForceMaster`）缺 aspectjweaver | 改用 `spring-boot-starter-aspectj:4.2.0`（传递 `aspectjweaver:1.9.27`）；Boot 的 `AopAutoConfiguration` 自动开启 |
| A-3 | `spring-boot-starter-web` 标记 deprecated，推荐 `spring-boot-starter-webmvc` | 需换 starter | `mt-framework` 改依赖 `spring-boot-starter-webmvc:4.2.0` |
| A-4 | Web 测试自动配置拆到独立 starter `spring-boot-starter-webmvc-test`，`@AutoConfigureMockMvc` 包名变为 `org.springframework.boot.webmvc.test.autoconfigure` | `spring-boot-starter-test` 不再携带 MockMvc 自动配置 | `mt-admin` 新增 test 依赖 `spring-boot-starter-webmvc-test:4.2.0`；21 个测试类改 import 为新包名（`@AutoConfigureMockMvc` 用法不变） |
| A-5 | `ServletWebServerApplicationContext` 包路径变为 `org.springframework.boot.web.server.servlet.context` | `AllProfilesStartupIT` 编译失败 | 更新 import |
| A-6 | MyBatis-Plus 需改用 `mybatis-plus-spring-boot4-starter`；3.5.19 的 Lambda 条件构造器要求实体 `TableInfo` 已注册 | 纯 Mockito 单测报 `can not find lambda cache for this entity` | 依赖切到 boot4 starter 3.5.19；`TenantProvisionerTest` 在 `@BeforeAll` 用 `TableInfoHelper.initTableInfo` 注册 `SysMenu`/`SysRole` |
| A-7 | springdoc 2.x / dynamic-datasource boot3 starter 不适配 Boot 4 | 启动与运行时风险 | 升级为 springdoc **3.3.0**、dynamic-datasource **4.6.0（boot4 starter）**；`/v3/api-docs`、swagger-ui、`@DS` 路由实测正常 |
| A-8 | 本地仓库原有 4.2.0 配套不完整（缺 junit 6.1.3、spring-security-crypto 7.2.0、mysql-connector-j 26.10.0、surefire 3.6.1 provider、webmvc/aspectj starter 等） | 离线解析失败 | **从外网 Maven 镜像拉取补齐本地仓库**（不降级使用旧版本）；补齐后 `mvn -o -B clean verify` 可离线复现 |

**升级后验证（2026-12-16 初测 → 当日收齐）**：`mvn -o -B clean verify`（需本机 MySQL；集成测试使用 `memory` 会话/缓存，可不依赖 Redis）。
- **环境**：数据源口令统一 `MT_MYSQL_PASSWORD`（`application.yml` / `application-mysql.yml`）；勿将 `MT_DB_PASSWORD` 设为空字符串，否则会覆盖默认口令导致 Hikari「using password: NO」。
- **初测**：7 个 IT 失败（seed/契约与 `db/init.sql` 口径 63 菜单 / 60 权限码 / 128 授权行不一致、契约未解析 `SS1`/`OS1`、缺 T10/T11）。
- **收齐后**：`mt-framework` 84 例、`mt-system` 5 例、`mt-demo` 全绿、`mt-admin` **140 例 0 失败**；`docs/02-design/seed-data.sql` v1.2 已与 `db/init.sql` 对齐。
测试**不使用 H2**：`RwReadFromSlaveIT` 的从库为同实例 MySQL 独立库 `mtrbac_slave`（基线 3 例失败）；`TableStructureVerifierIT` 的元数据断言改为 MySQL `information_schema`（基线 2 例失败），本次升级一并修复。基线 9 failures + 3 errors → 当前 7 failures + 0 errors。

---

## 2. 工程结构与模块划分

### 2.1 模块与依赖方向

```
mt-plus/                    仓库根（文档 docs/、前端 mt-ui/、后端 mt-server/）
├── mt-server/
│   ├── pom.xml             mt-parent（packaging=pom，parent=spring-boot-starter-parent:4.2.0，groupId=com.mt）
│   ├── mt-framework/       jar  权限内核（不含任何业务实体）
│   ├── mt-system/          jar  系统功能（租户/用户/角色/菜单/部门/认证/审计/字典/OSS）
│   ├── mt-demo/            jar  接入示例（demo_product）
│   └── mt-admin/           jar  启动模块（可执行，聚合 + 配置）
├── mt-ui/                  Vue3 管理端（Vite 4）
└── docs/                   G0~G5 门禁文档
```

```
mt-admin ──▶ mt-system ──▶ mt-framework
      │                                  ▲
      └────────▶ mt-demo ────────────┘
```

**依赖方向硬约束（禁止循环依赖）**：

| 规则 | 说明 | 强制手段 |
|---|---|---|
| R-DEP-1 | `framework` 不依赖 `system`/`demo`/`admin` | 代码评审 + `mvn -o dependency:tree` 检查 |
| R-DEP-2 | `system` 不依赖 `demo`；`demo` 不依赖 `system` | 同上（两者互不感知，证明"零改动接入"） |
| R-DEP-3 | `demo` 只依赖 `framework`（这是 F-63 的度量证据） | AC-35-5：`framework` 源码零改动 |
| R-DEP-4 | `framework` 不依赖任何 `sys_*` 实体类；`system` 的实体/Mapper 不反向被 framework 引用 | framework 通过泛型 + SPI 接口工作 |

**framework 与 system 的解耦点（关键设计）**：framework 需要"查用户/角色/菜单/租户状态"等数据，但 R-DEP-4 禁止其依赖 system 的实体。解决方式：framework 定义 **SPI 接口 + 纯 Map/record 返回**，由 system 实现并注册为 Spring Bean：

| SPI 接口（framework） | 方法（返回原始类型/record） | 实现（system） |
|---|---|---|
| `UserAccountProvider` | `AccountSnapshot findByTenantAndUsername(long tenantId, String username)`、`AccountSnapshot findById(long tenantId, long userId)` | `UserAccountProviderImpl` |
| `PermissionDataProvider` | `Set<String> loadPermCodes(long tenantId, long userId)`、`List<MenuItem> loadMenuTree(...)`、`Set<String> loadAllPermCodes(long tenantId)` | `PermissionDataProviderImpl` |
| `DataScopeDataProvider` | `List<RoleScope> loadActiveRoleScopes(long tenantId, long userId)`、`Set<Long> loadDeptIdsByRole(...)`、`Set<Long> loadDescendantDeptIds(...)` | `DataScopeDataProviderImpl` |
| `TenantMetaProvider` | `TenantStatus loadStatus(long tenantId)`、`Map<String,String> loadConfig(long tenantId)` | `TenantMetaProviderImpl` |
| `AuditSink` | `void saveLoginLog(LoginLogRecord r)`、`void saveOperLog(OperLogRecord r)` | `AuditSinkImpl`（写 `sys_login_log`/`sys_oper_log`） |

SPI 全部用 `record`/不可变 DTO 传递，**不传实体**。若某 SPI 无实现 Bean，framework 启动即失败（`@Autowired(required=true)` 语义），避免"静默无权限"。

### 2.2 包结构

**`mt-framework`（`com.mt.framework`）**

| 包 | 内容 |
|---|---|
| `core` | `R<T>`、`PageResult<T>`、`PageQuery`、`ErrorCode`（枚举，25 个错误码 + 成功码）、`BizException`、`TraceIdHolder`、`MtConstants` |
| `tenant` | `TenantContext`、`TenantContextHolder`、`TenantInfo`、`TenantProperties`、`TenantIdGuardAdvice`（`RequestBodyAdvice`，A0220）、`IgnoreTenant`（注解）、`IgnoreTenantAspect` |
| `datasource` | `RwRoutingDataSource`、`RwContext`、`RwKey`、`RwProperties`、`RwRouteInterceptor`（MyBatis 拦截器）、`DataSourceConfig`、`ForceMaster`（注解）、`ForceMasterAspect`、`DependencyUnavailableException` |
| `mybatis` | `MybatisPlusConfig`（拦截器注册）、`MtTenantLineHandler`、`DataScopeRegistry`、`DataScopeMeta`、`MtDataPermissionHandler`、`MtMetaObjectHandler`（自动填充）、`LogicalDeleteHelper`（C-02 唯一列改写）、`TenantBaseEntity` |
| `security` | `AuthProperties`、`SessionStore`（接口）、`RedisSessionStore`、`InMemorySessionStore`、`SessionService`、`SessionInfo`、`AuthInterceptor`、`TenantStatusInterceptor`、`PermInterceptor`、`RequiresPerm`、`AuthContext`、`PasswordEncoderConfig`、`CaptchaService`、`LoginFailGuard`、`PermissionService`、`PermissionCache`、`DataScope`（注解）、`DataScopeService`、`DataScopeRule`、`OwnershipChecker` |
| `log` | `OperLog`（注解）、`BusinessType`、`OperLogAspect`、`SensitiveMasker`、`AuditRecordFactory` |
| `web` | `GlobalExceptionHandler`、`WebMvcConfig`（CORS/拦截器注册/静态豁免）、`JacksonConfig`、`TraceIdFilter`、`PageParamBinder` |
| `config` | `MtAutoConfiguration`、`AsyncConfig`（`TaskDecorator`）、`RedisConfig`、`OpenApiConfig`、`TableStructureVerifier`、`DataScopeColumnVerifier` |
| `spi` | 上表 5 个 SPI 接口 + record |

**`mt-system`（`com.mt.system`）**

```
controller/  auth  profile  tenant  user  role  menu  dept  dict  monitor
service/ + service/impl/
mapper/      （@DataScope 标注在此层方法上）
entity/      SysTenant SysUser SysRole SysMenu SysDept SysUserRole SysRoleMenu SysRoleDept SysLoginLog SysOperLog
dto/req/     XxxCreateReq XxxUpdateReq XxxQueryReq XxxStatusReq ...
dto/resp/    XxxResp XxxDetailResp RouterNodeVo PermSetResp ...
convert/     手工 Converter（禁止 MapStruct）
support/     SPI 实现类（provider/impl）
```

**`mt-demo`（`com.mt.demo`）**：`controller/DemoProductController`、`service/`、`mapper/DemoProductMapper`（**类级 `@DS("demo")`**）、`entity/DemoProduct`、`dto/`。仅 1 张表、1 套 CRUD，**不引用任何 system 类**。

**`mt-admin`（`com.mt.admin`）**：`MtApplication`（`@SpringBootApplication(scanBasePackages="com.mt")`、`@MapperScan("com.mt.**.mapper")`）、`resources/application.yml` + `application-shared.yml` / `application-rw.yml` / `application-full.yml`、`resources/db/schema.sql`、`resources/db/seed-data.sql`（内容与本目录同名文件一致）。

### 2.3 模块级依赖清单

| 模块 | 依赖 |
|---|---|
| framework | webmvc、validation、aspectj、data-redis、jdbc、mybatis-plus-spring-boot4-starter、**mybatis-plus-jsqlparser**、dynamic-datasource-spring-boot4-starter、springdoc、spring-security-crypto、lombok；test：spring-boot-starter-test |
| system | framework、validation、lombok；test：spring-boot-starter-test |
| demo | framework、validation、lombok；test：spring-boot-starter-test |
| admin | system、demo、actuator、mysql-connector-j(runtime)、spring-boot-maven-plugin；test：spring-boot-starter-test、spring-boot-starter-webmvc-test、h2 |

---

## 3. 租户上下文（F-49、permission-model §7.2）

### 3.1 数据结构

```java
public final class TenantContext {
    private static final ThreadLocal<TenantInfo> HOLDER = new ThreadLocal<>();   // 不使用 InheritableThreadLocal
    // 只暴露：get() / set(TenantInfo) / clear() / runAs(TenantInfo, Supplier<T>) / requireTenantId()
}
```

`TenantInfo`（不可变 record，`security` 包）：

| 字段 | 类型 | 含义 |
|---|---|---|
| `ownerTenantId` | `long` | 用户归属租户（= 会话 `tenantId`）；存储键用它 |
| `currentTenantId` | `long` | 本次请求生效租户（= 会话 `currentTenantId`）；**所有数据过滤用它** |
| `userId` | `long` | 当前用户 |
| `username` | `String` | 当前账号（写日志用） |
| `deptId` | `Long` | 当前用户部门（数据权限 `3`/`4` 用） |
| `sessionId` | `String` | 当前会话 ID |
| `platformAdmin` | `boolean` | `ownerTenantId == 0 && 拥有 super_admin 角色` |
| `ignoreTenant` | `boolean` | 本次调用是否绕过租户拦截（仅 `@IgnoreTenant`，见 §3.6） |

**为什么不用 `InheritableThreadLocal`**：线程池复用下 `InheritableThreadLocal` 只在创建线程时继承一次，子线程会拿到"创建那一刻"的租户并长期驻留，导致串租户（AC-31-4 直接失败）。必须用显式 `TaskDecorator`（§3.4）。

### 3.2 写入时机（鉴权链，严格串行）

| 步骤 | 组件 | 动作 | 失败返回 |
|---|---|---|---|
| 0 | `TraceIdFilter` | 生成/透传 `traceId`，写 MDC | — |
| 1 | `AuthInterceptor#preHandle` | 解析会话 → 校验存在性/过期 → `TenantContext.set(info)` | `401 A0230`；有下线墓碑 → `401 A0232` |
| 2 | 同上 | 请求头 `X-Tenant-Id` 与会话 `currentTenantId` 不一致 → **忽略请求头**，WARN 日志 + 安全审计 | 继续（不报错，AC-27-4） |
| 3 | `TenantStatusInterceptor` | `currentTenantId>0` 时查租户状态（`mt:tenant:status:{id}` 60s 缓存）；停用 → 拦截 | `403 A0303`（不删会话，D-07） |
| 4 | 同上 | 账号状态（`status=1` 或 `del_flag=2`） | `401 A0236` |
| 5 | `PermInterceptor` | `@RequiresPerm` 声明的权限码是否在 `PermissionService.codes()` 内 | `403 A0301` |
| 6 | 业务层 `OwnershipChecker` | 跨租户检测 | `403 A0302` |
| 7 | 业务层 `OwnershipChecker` | 数据范围检测 | 列表静默过滤；单条 `403 A0304` |

**顺序不可调整**：步骤 5 先于 6（先判功能权限，再判数据归属），避免用错误码探测他租户数据是否存在（permission-model §6.1）。

### 3.3 清理时机（必须三处都做）

1. `AuthInterceptor#afterCompletion`（`finally` 语义）：`TenantContext.clear()` + `MDC.clear()` + `RwContext.clear()` + `DataScopeContext.clear()`。
2. 异步任务 `TenantAwareTaskDecorator` 包裹体的 `finally`。
3. `TenantContextHolder.runAs(...)` 的 `finally`（登录流程、模板复制等无会话场景使用）。

**未清理的后果**：Tomcat 线程复用 → 下一个请求继承上一个请求的租户 → 跨租户泄漏（本项目最高等级缺陷）。因此 `afterCompletion` 必须在 `try/finally` 中无条件执行，**不得**依赖 `preHandle` 返回值。

### 3.4 跨线程传递

```java
public class TenantAwareTaskDecorator implements TaskDecorator {
    public Runnable decorate(Runnable r) {
        TenantInfo info = TenantContext.get();          // 提交线程快照
        RwContext.Snapshot rw = RwContext.snapshot();
        return () -> {
            TenantContext.set(info);                    // 子线程恢复
            RwContext.restore(rw);
            try { r.run(); } finally { TenantContext.clear(); RwContext.clear(); }
        };
    }
}
```

| 约束 | 内容 |
|---|---|
| 线程池 | `mtExecutor`（core 4 / max 8 / queue 500 / keepAlive 60s / prefix `mt-async-`），**必须**设置 `setTaskDecorator(new TenantAwareTaskDecorator())` |
| 日志线程池 | `mtLogExecutor`（core 2 / max 2 / queue 1000 / 拒绝策略 `DiscardOldestPolicy`），同样设置 decorator |
| 禁止 | `new Thread()`、`Executors.newXxx()`、`CompletableFuture.supplyAsync()`（无 executor 参数）、`parallelStream()` —— 这些路径不经过 decorator，租户上下文会丢失 |
| 空上下文守卫 | `TenantContext.requireTenantId()`：上下文为空时抛 `TenantContextMissingException`（映射 `A0100`），并在 ERROR 日志中记录调用栈。**禁止**以 `tenantId=0` 兜底执行（F-49 规则 2、AC-F49-2） |
| 快照语义 | 提交时快照、执行时恢复、执行后清理；子线程对上下文的修改**不回流**父线程（避免污染） |

### 3.5 跨请求透传与 `X-Tenant-Id` 优先级（R-05）

| 场景 | 权威来源 | 处理 |
|---|---|---|
| 有有效会话，无 `X-Tenant-Id` | 会话 `currentTenantId` | 正常 |
| 有有效会话，`X-Tenant-Id` = 会话值 | 会话 | 正常 |
| 有有效会话，`X-Tenant-Id` ≠ 会话值 | **会话**（请求头被忽略） | WARN 日志（含 traceId、两值）+ 安全审计记录；**不改变数据范围**（AC-27-4） |
| 无会话 + `X-Tenant-Id` + `X-Internal-Sign` | 请求头 | 校验 `X-Internal-Sign = HMAC-SHA256(tenantId + "&#124;" + timestamp, mt.internal.secret)`；`abs(now - timestamp) ≤ 300s`；失败 → `401 A0230` |
| 无会话 + 仅 `X-Tenant-Id` | 不生效 | `401 A0230`（AC-27-5） |
| 平台管理员租户切换后 | 会话 `currentTenantId` | 存储键仍按 `ownerTenantId`（=0）组织；过滤用 `currentTenantId` |

**网关约定（必须写进部署文档）**：
1. 网关**必须原样透传** `Authorization` 头；
2. 网关**必须剥离**外部客户端自带的 `X-Tenant-Id`、`X-Internal-Sign`（防伪造）；
3. 内部服务间调用由网关或调用方注入 `X-Tenant-Id` + `X-Internal-Sign`；
4. 内部签名密钥仅存服务端配置（`mt.internal.secret`），不进前端、不进日志。

### 3.6 `@IgnoreTenant`（平台视角绕过租户隔离）

仅以下 4 类方法允许使用，且**必须**满足 `platformAdmin == true`：

| 用途 | 方法 |
|---|---|
| 租户列表/详情（跨租户） | `SysTenantMapper.selectTenantPage`、`selectByIdIgnoreTenant` |
| 平台上下文查看日志/会话 | `SysLoginLogMapper`、`SysOperLogMapper` 的平台查询方法 |
| 租户开通时的菜单模板复制 | `SysMenuMapper.selectTemplateMenus`（读 `tenant_id=0`） |
| `OwnershipChecker` 的存在性探测 | `selectByIdIgnoreTenantIgnoreScope` |

**防滥用**：
- 非 `platformAdmin` 调用 → `A0301`（切面直接抛，不进业务）；
- 切面校验调用栈：仅允许 `com.mt.framework.**` 与 `com.mt.system.**` 的指定类，其余拒绝（防止业务代码随手关闭隔离）；
- 每次使用记 DEBUG 日志（`traceId` + 方法 + `currentTenantId`）。

---

## 4. 多数据源路由（F-45~F-49，D-01、R-04）

### 4.1 分层模型：逻辑库 × 物理库

```
              ┌──────────────── 逻辑库（@DS，由 dynamic-datasource 选择）────────────────┐
              │  master  → 系统库（sys_* 全表）        demo → 业务模块独立库（demo_product）  │
              └───────────────────────────┬───────────────────────────────┬──────────────┘
                                          ▼                               ▼
                        ┌──── RwRoutingDataSource（自研，读写分离）────┐   ┌── RwRoutingDataSource ──┐
                        │  master(主)  ◀── 事务 / 写 / 强制主库         │   │ master / slave          │
                        │  slave(从)   ◀── 非事务只读                  │   │                         │
                        └──────────────────────────────────────────────┘   └─────────────────────────┘
```

**核心结论（D-01 要求"租户隔离与数据源路由解耦"）**：
- **逻辑库**由 `@DS` 决定（哪个模块的库）；
- **物理库**由 `RwRoutingDataSource` 决定（主还是从）；
- **租户隔离**与二者**完全无关**，只由 SQL 拦截器注入 `tenant_id` 条件（§5）。
- 三者组合（F-48）= 逻辑库选对 ∩ 物理库选对 ∩ SQL 条件注入对，互不干扰。

### 4.2 为什么不用 `@DS("slave")` 做读写分离

| 方案 | 问题 |
|---|---|
| 业务方法手写 `@DS("slave")` | ① 每个查询都要标，漏标即读写不分离（静默失效）；② 与 `@DS("demo")` 冲突（同一注解只能一个值）；③ 事务内标了也会读到从库 → 违反 R-04；④ 业务代码感知数据源，违背"对用户透明"（F-46） |
| 自研 `AbstractRoutingDataSource`（**采用**） | 按 SQL 类型 + 事务状态自动决策，业务零感知；与 `@DS` 正交（一个选库、一个选主从） |

### 4.3 组件与注册方式

`dynamic-datasource` 的 yml 自动装配无法表达"一个逻辑库对应一对主从"，因此**用 Java Config 显式构建**，仍复用其 `@DS` 切面与 `DynamicDataSourceContextHolder`：

```java
@Configuration
public class DataSourceConfig {

  @Bean @ConfigurationProperties("mt.datasource.system.master")
  public HikariDataSource systemMaster() { return new HikariDataSource(); }

  @Bean @ConfigurationProperties("mt.datasource.system.slave")
  @ConditionalOnProperty(name = "mt.datasource.rw.enabled", havingValue = "true")
  public HikariDataSource systemSlave() { return new HikariDataSource(); }

  @Bean
  public DataSource systemRouting(/* master, slave?, RwProperties */) {
      return new RwRoutingDataSource(systemMaster, systemSlaveOrNull, rwProperties);
  }

  @Bean @ConditionalOnProperty(name = "mt.datasource.demo.enabled", havingValue = "true")
  public DataSource demoRouting(...) { ... }

  @Bean @Primary
  public DataSource dataSource(DataSource systemRouting, /* demoRouting? */) {
      DynamicRoutingDataSource ds = new DynamicRoutingDataSource();
      ds.addDataSource("master", systemRouting);
      // 若 demo 独立库启用：
      ds.addDataSource("demo", demoRouting);
      ds.setPrimary("master");
      return ds;
  }
}
```

**回退方案（若 4.3.1 的 `addDataSource` 不可用）**：改为实现 `DynamicDataSourceProvider#loadDataSources()` 返回 `Map<String, DataSource>`，注册为 Bean。G3 编码第一步先用 `javap`/IDE 确认 `DynamicRoutingDataSource` 的公开方法，再决定路径；两条路径功能等价。

**数据源命名（定死）**：逻辑库键 = `master`（系统库）、`demo`（示例独立库）；物理键 = `master`/`slave`（仅在 `RwRoutingDataSource` 内部使用，不暴露给 `@DS`）。

### 4.4 读写分离的路由键与"事务内强制主库"（R-04）

```java
public class RwRoutingDataSource extends AbstractRoutingDataSource {
    protected Object determineCurrentLookupKey() {
        // ① 事务内强制主库（最高优先级，覆盖一切）
        if (TransactionSynchronizationManager.isActualTransactionActive()) return RwKey.MASTER;
        // ② 显式强制主库（@ForceMaster / 写后读场景）
        if (RwContext.isForceMaster()) return RwKey.MASTER;
        // ③ 未启用读写分离 → 恒主库
        if (!properties.isEnabled() || slave == null) return RwKey.MASTER;
        // ④ SQL 类型驱动
        return RwContext.current() == RwKey.WRITE ? RwKey.MASTER : RwKey.SLAVE;
    }
}
```

**"事务内强制主库"为什么成立（两条独立保证）**：
1. `TransactionSynchronizationManager.isActualTransactionActive()` 在事务开启后恒为 `true`，因此事务内任何 `getConnection()` 都选 `master`；
2. Spring 的 `DataSourceTransactionManager` 在事务开始时把 `Connection` 绑定到线程（`DataSourceUtils`），**整个事务复用同一连接**，即使中途 `RwContext` 变化也不会换库。

**写标记的来源**：`RwRouteInterceptor`（MyBatis 插件，拦截 `Executor.update` / `Executor.query`）：

```java
@Intercepts({
  @Signature(type = Executor.class, method = "update",   args = {MappedStatement.class, Object.class}),
  @Signature(type = Executor.class, method = "query",    args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class})
})
public class RwRouteInterceptor implements Interceptor {
    // update(...) → RwContext.markWrite();  return invocation.proceed();
    // query(...)  → 若 RwContext.hasWritten() 保持 WRITE（同一请求写后读走主库），否则 READ
}
```

- `RwContext` 生命周期 = 请求级（`AuthInterceptor` 开始时 `clear()`，`afterCompletion` 时 `clear()`）；
- **同一请求内一旦发生过写，后续读全部走主库** → 满足 AC-29-1 的"同一请求链路内写后读一致"；
- 跨请求的写后立即读（POST 后紧跟 GET）依赖主从复制延迟，见 §4.7 风险与开关。

**`@ForceMaster`**：方法级注解，AOP 设置 `RwContext.forceMaster(true)`，用于"必须读最新值"的查询（如切换租户后重新加载权限）。

### 4.5 `@DS` 与租户上下文共存时的优先级

**选择顺序（严格）**：

| 优先级 | 决策者 | 决定什么 | 说明 |
|---|---|---|---|
| 1 | `@DS`（方法级 > 接口级 > `@Primary`） | **逻辑库**（`master`/`demo`） | 由 `DynamicDataSourceAnnotationInterceptor` 写入 `DynamicDataSourceContextHolder` |
| 2 | 事务是否激活 | **物理库**（`master`） | 覆盖读写选择，但**不改变逻辑库** |
| 3 | `RwContext`（WRITE/READ/forceMaster） | 物理库（`master`/`slave`） | 仅非事务场景生效 |
| 4 | `TenantContext.currentTenantId` | **SQL 条件**（`tenant_id = ?`） | 与数据源无关，由租户拦截器注入 |

**`@DS` 标注位置硬约束（关键，易错点）**：

> **G3 裁决（Lead，Q-G3-04）**：`@DS` **统一标注在 Service 实现方法（或专用 DAO / Repository 组件类）上**，
> **Mapper 接口一律不标**。

原因：MyBatis 的 Mapper 是**由 MyBatis 自己生成的代理 Bean**，而 `@DS` 依赖 Spring AOP 织入；
标在 Mapper 接口/方法上**大概率不生效且不报错** —— 这正是最危险的"**以为切了库其实没切**"。

配套约束（三条，缺一即可能连错库）：

| # | 规则 | 说明 |
|---|---|---|
| DS-1 | `@DS` 只出现在 **Service 实现方法** 或 **专用 DAO 组件类** 上 | 这些是 Spring 自己创建的 Bean，AOP 一定生效 |
| DS-2 | **`@DS` 作用域内只做该模块库的 SQL**；不得在同一作用域内调用 framework/system 的 `sys_*` 查询 | `@DS` 基于 ThreadLocal，作用域内所有 SQL 都会被路由到模块库 → 系统表会"表不存在" |
| DS-3 | 若确实需要在模块库作用域内访问系统库，必须显式 `DynamicDataSourceContextHolder.push("master")` 包裹，并在 `finally` 中 `poll()` | 显式优于隐式；该用法需在代码注释里说明原因 |

实现范式（B4 的 `demo` 模块按此写）：

```java
@Service
public class DemoProductService {                 // 普通 Spring Bean → AOP 生效
    private final DemoProductMapper mapper;        // Mapper 不标 @DS

    @DS("demo")                                    // ← 标在方法上
    public PageResult<DemoProductResp> page(...) { // 作用域内只碰 demo_product
        ...
    }
}
```

**B4 验证要求**：必须用 **SQL 捕获 / 库名断言**证明"确实连到了 demo 库"
（例如断言 `SELECT DATABASE()` 为 demo 库名，或断言 master 库中不存在 `demo_product` 表），
**不接受"只看注解存在"**。

### 4.6 完整链路：请求 → 租户上下文 → 数据源选择 → 拦截器注入 → SQL

```
① HTTP 请求
   │
   ▼
② TraceIdFilter ────────────── 生成 traceId → MDC（响应头 X-Trace-Id + body.traceId）
   │
   ▼
③ AuthInterceptor（鉴权链 1/2）
   │  Authorization: Session <sid>（优先） / Cookie MT_SID（兜底）
   │  → SessionStore.get(ownerTenantId?, sid) → SessionInfo
   │  → 校验：键不存在？墓碑存在→A0232，否则→A0230
   │  → TenantContext.set(TenantInfo{ownerTenantId, currentTenantId, userId, deptId, platformAdmin})
   │  → 滑动续期：EXPIRE sess 键 = 租户配置值（F-11）
   │
   ▼
④ TenantStatusInterceptor（鉴权链 3/4）
   │  currentTenantId>0 → mt:tenant:status:{id}（60s 缓存，变更即删）
   │  停用 → 403 A0303（不删会话）；账号停用 → 401 A0236
   │
   ▼
⑤ PermInterceptor（鉴权链 5）
   │  @RequiresPerm("system:user:add") → PermissionService.codes()（版本号缓存，§8）
   │  不匹配 → 403 A0301
   │
   ▼
⑥ Controller → Service
   │
   ├── @Transactional 方法
   │     └ DataSourceTransactionManager 取连接（事务开始，绑定到线程）
   │         └ DynamicRoutingDataSource.determineDataSource()
   │             ├ 读 DynamicDataSourceContextHolder：null → "master"；"demo" → demo
   │             └ 返回对应 RwRoutingDataSource
   │                 └ determineCurrentLookupKey()
   │                     └ isActualTransactionActive()==true → MASTER → HikariDataSource(master)
   │
   └── 非事务方法
         └ RwRouteInterceptor 已在 Executor 入口设置 WRITE/READ
             └ 同上路径，事务未激活 → 按 RwContext 选 MASTER/SLAVE
   │
   ▼
⑦ MyBatis Executor（首次 SQL）
   │  MybatisPlusInterceptor（addInnerInterceptor 顺序执行，见 §5.1）
   │    ① TenantLineInnerInterceptor
   │          SELECT ... WHERE (原有) AND tenant_id = 1
   │          INSERT INTO t (...) VALUES (...) → 自动补 tenant_id 列与值
   │          UPDATE/DELETE ... WHERE (原有) AND tenant_id = 1
   │    ② DataPermissionInterceptor（仅 SELECT，且 MappedStatement 命中 @DataScope 时）
   │          AND (dept_id IN (1002,1004) OR create_by = 7)
   │    ③ PaginationInnerInterceptor
   │          LIMIT ?, ? / COUNT 子查询
   │
   ▼
⑧ JDBC → 数据库（物理库由 ⑥ 决定）
   │
   ▼
⑨ @OperLog AOP（环绕）→ 采集 → mtLogExecutor（TaskDecorator 携带 TenantContext）→ sys_oper_log
   │
   ▼
⑩ AuthInterceptor#afterCompletion（finally）
     TenantContext.clear() / RwContext.clear() / DataScopeContext.clear() / MDC.clear()
```

### 4.7 连接池规划与从库不可用降级

| 物理数据源 | maximumPoolSize | minimumIdle | connectionTimeout | idleTimeout | maxLifetime | 说明 |
|---|---|---|---|---|---|---|
| `system.master` | 20 | 5 | 3000ms | 600000ms | 1800000ms | 系统库主 |
| `system.slave` | 20 | 5 | **2000ms** | 600000ms | 1800000ms | 从库，超时更短以快速失败 |
| `demo.master` | 10 | 2 | 3000ms | 600000ms | 1800000ms | 示例独立库 |
| `demo.slave` | 10 | 2 | 2000ms | 600000ms | 1800000ms | 可选 |

**从库不可用降级（F-46 规则 3，明确不降级）**：

```java
@Override public Connection getConnection() throws SQLException {
    try { return super.getConnection(); }
    catch (SQLException e) {
        if (RwKey.SLAVE.equals(determineCurrentLookupKey()))
            throw new DependencyUnavailableException("数据库从库不可用", e);   // → 503 A0110
        throw e;
    }
}
```

| 故障 | 行为 | 错误码 |
|---|---|---|
| 从库宕机（读请求） | 连接失败 → `DependencyUnavailableException` → `503 A0110`，**不降级到主库**（避免雪崩，F-46 规则 3） | `A0110` |
| 从库宕机（写请求） | 事务内走主库，不受影响（AC-29-4） | — |
| 主库宕机 | 连接失败 → `503 A0110` | `A0110` |
| `demo` 独立库未配置 | `@DS("demo")` 找不到 key → 启动即校验失败（fail-fast）；**运行期**若通过配置热关则 `503 A0110`（AC-30-2：其它模块不受影响） | `A0110` |
| Redis 不可用 | 见 §7.9 | `A0110` |

### 4.8 模块库未配置的降级语义（Q-G3-02 批准方案）

**问题**：F-47 要求"独立库未配置时该模块接口返回 `503 A0110`，不影响其它模块"。但 `dynamic-datasource`
在 `DynamicRoutingDataSource.determineDataSource()` 里查不到 `@DS("demo")` 对应的键时会抛
`CannotFindDataSourceException`（`RuntimeException`），若不处理会被兜底成 `500 A0100` —— 语义错误。

**方案（已批准）**：用 `SafeRoutingDataSource` 包装 `DynamicRoutingDataSource`：

```java
public class SafeRoutingDataSource extends AbstractRoutingDataSource {
    private final DynamicRoutingDataSource delegate;
    @Override protected DataSource determineTargetDataSource() {
        try {
            return delegate.determineDataSource();
        } catch (CannotFindDataSourceException e) {
            // 只影响"该次请求 + 该逻辑库"，其它数据源的路由完全不受影响
            throw new DependencyUnavailableException(
                    "数据源未配置：key=" + DynamicDataSourceContextHolder.peek(), e);
        }
    }
}
```

**降级语义（定死，G4 回归项）**：

| 场景 | 期望行为 | 错误码 |
|---|---|---|
| `@DS("demo")` 且 `demo` 库未配置 | 该接口返回 **503**（不是 500），`code=A0110` | `A0110` |
| 同一请求链路上访问 `master` 库的接口（如用户列表） | **正常 200**，不受影响 | — |
| 从库 `slave` 不可用（读请求） | 503 `A0110`，**不降级到主库**（避免雪崩） | `A0110` |
| 主库不可用 | 503 `A0110` | `A0110` |
| `master` 未配置（配置错误） | **启动期** fail-fast（`DynamicRoutingDataSource.afterPropertiesSet` 抛错），不做运行期降级 | — |

**关键约束**：捕获必须**只**包住 `determineDataSource()`，不得吞掉其它 `SQLException`
（否则会把"表不存在/语法错误"误报成 `503`）；异常转换点单一（`DependencyUnavailableException` →
`GlobalExceptionHandler` → `A0110`），便于用 `SafeRoutingDataSourceTest` 精确断言。

#### 4.8.1 前置条件：必须开启 `spring.datasource.dynamic.strict: true`（G3 实测）

`dynamic-datasource` 的 `DynamicRoutingDataSource.getDataSource(String ds)` 在
**`strict=false`（默认值）** 时，遇到不存在的键会**静默回落到主库**：

```java
if (dataSourceMap.containsKey(ds)) return dataSourceMap.get(ds);
if (strict) throw new CannotFindDataSourceException(...);
return determinePrimaryDataSource();   // ← strict=false 时的静默回落
```

后果有两个，都很严重：
1. **F-47 的 503 语义无法实现**（表现为 `@DS("demo")` 未配置时返回 200 而不是 503）；
2. **数据写错库**：以为在模块独立库，实际写进了主库——静默的数据错位，比报错危险得多。

因此 `application.yml` / `application-mysql.yml` **必须**配置：

```yaml
spring:
  datasource:
    dynamic:
      primary: master
      strict: true        # 未配置的库键必须报错（转 503），不得静默回落
```

#### 4.8.2 包装点：`determineDataSource()` + `getConnection()` 都要包

`AbstractRoutingDataSource.getConnection()` 有两条路径：
- 无 Seata XID（本项目常态）→ 调 `determineDataSource()`；
- 有 XID → 走 `ConnectionFactory.getConnection(xid, key)`。

`SafeRoutingDataSource` 因此**同时**覆写 `determineDataSource()` 与 `getConnection()`（含双参重载），
保证任何路径下"键不存在"都转成 `DependencyUnavailableException`，而不是让
`CannotFindDataSourceException` 冒泡后被兜底成 500。

**测试**：`SafeRoutingDataSourceTest`（单测，mock `DynamicRoutingDataSource` 抛
`CannotFindDataSourceException`）+ `DemoUnavailableIT`（集成，`@DS("demo")` 未配置时
`GET /test/demo-probe` 返回 503 `A0110`，同时 `/api/auth/perms` 仍 200）。

### 4.9 事务边界（异步与跨库）

| 规则 | 内容 |
|---|---|
| T-TX-1 | `@Transactional(rollbackFor = Exception.class)` **只加在 Service 的写方法**上；Controller 不加 |
| T-TX-2 | 事务内**禁止**切换逻辑库（跨库无分布式事务，立项稿 §2.2）→ `@DS` 只允许出现在单库 Mapper 上 |
| T-TX-3 | 需要跨库写入时，拆为两个独立事务（`REQUIRES_NEW`）+ 显式补偿；本期无此场景，**禁止使用** |
| T-TX-4 | 审计日志异步落库**不在**业务事务内（独立线程 + 独立事务），业务回滚不影响日志；日志写失败不回滚业务（F-51 规则 4） |
| T-TX-5 | 缓存失效必须在 `TransactionSynchronization.afterCommit()` 中执行（§8.4），禁止在事务内失效（否则回滚后缓存已失效 → 白算一次，且可能读到未提交数据） |
| T-TX-6 | 租户开通（F-02）的"建租户 + 复制 **63** 菜单 + 复制 3 角色 + 写 **65** 行 role_menu"必须在**同一事务**内，任一失败整体回滚（AC-02-5） |

---

## 5. MyBatis 拦截器（F-42、F-45、F-62、R-03）

### 5.1 注册顺序与职责边界（不可调换）

```java
@Bean
public MybatisPlusInterceptor mybatisPlusInterceptor() {
    MybatisPlusInterceptor i = new MybatisPlusInterceptor();
    i.addInnerInterceptor(new TenantLineInnerInterceptor(new MtTenantLineHandler(...)));  // ① 租户
    i.addInnerInterceptor(new DataPermissionInterceptor(new MtDataPermissionHandler(...))); // ② 数据权限
    if (props.isBlockAttackEnabled()) i.addInnerInterceptor(new BlockAttackInnerInterceptor()); // ③ 可选，默认关
    i.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));                        // ④ 分页，必须最后
    return i;
}
```

**为什么是这个顺序**：

| 顺序 | 理由 |
|---|---|
| 租户 → 数据权限 | 两者都在 WHERE 追加条件，最终为 `AND` 关系（permission-model §5.1"始终先叠加租户条件"）。`MybatisPlusInterceptor` 按 add 顺序串行执行各 `beforeQuery`，后者能看到前者改写后的 SQL，语义确定 |
| 分页必须最后 | `PaginationInnerInterceptor` 需要基于**最终** WHERE 生成 `COUNT` 语句；若分页先执行，后续条件不会被计入 COUNT → `total` 偏大（MP 官方要求） |
| `BlockAttackInnerInterceptor` | 拦截无 WHERE 的 `UPDATE`/`DELETE`（R-03 兜底）。默认关闭：本项目所有写操作都带 WHERE，但逻辑删除的批量关联清理可能触发误拦，G3 先在 dev 环境开启验证再决定是否默认开 |

**职责边界（互不越权）**：

| 拦截器 | 管什么 | 不管什么 | 越权判定 |
|---|---|---|---|
| `TenantLineInnerInterceptor` | 只加 `tenant_id` 条件；INSERT 补 `tenant_id` 列 | 不加任何 `dept_id`/`create_by` 条件 | 若发现 SQL 中出现 `dept_id IN` 由本拦截器产生 → 视为越权（不可能，代码层面无此逻辑） |
| `DataPermissionInterceptor` | 只加 `dept_id`/`create_by` 条件，且仅当 `MappedStatement` 命中 `@DataScope` | 不加 `tenant_id` 条件（永不） | 若 handler 返回的表达式含 `tenant_id` → 单元测试断言失败（`DataPermissionHandlerTest`） |
| `PaginationInnerInterceptor` | LIMIT/COUNT | 不改 WHERE 语义 | — |

**两者叠加后的 SQL 形态（单测必须断言）**：

```sql
SELECT ... FROM sys_user u
WHERE u.del_flag = '0'                 -- 原有
  AND u.tenant_id = 1                  -- ① 租户拦截器
  AND (u.dept_id IN (1002,1004) OR u.create_by = 7)   -- ② 数据权限拦截器
ORDER BY u.create_time DESC
LIMIT 0, 10                            -- ④ 分页
```

### 5.2 租户拦截器实现要点

```java
public class MtTenantLineHandler implements TenantLineHandler {
    public Expression getTenantId() {                 // 注意：MP 3.5.x 返回 Expression，不是 Long
        if (TenantContext.get() == null) throw new TenantContextMissingException();  // F-49 规则 2
        if (TenantContext.get().ignoreTenant()) return null;  // 由 ignoreTable 处理，此处兜底
        return new LongValue(TenantContext.get().currentTenantId());
    }
    public String getTenantIdColumn() { return "tenant_id"; }
    public boolean ignoreTable(String tableName) {
        if (IGNORE_ALWAYS.contains(tableName.toLowerCase())) return true;   // sys_tenant
        return TenantContext.get() != null && TenantContext.get().ignoreTenant();
    }
}
```

> **G3 注意**：MP 3.5.19 的 `TenantLineHandler#getTenantId()` 返回 `net.sf.jsqlparser.expression.Expression`（用 `new LongValue(id)`），不是 `Long`。写错会导致编译失败或类型不匹配。

### 5.3 忽略表清单（定死）

| 表 | 是否忽略 | 理由 |
|---|---|---|
| `sys_tenant` | **恒忽略**（硬编码） | 它本身是租户主表，无 `tenant_id` 列；租户 CRUD 需全局视角 |
| `sys_user` / `sys_role` / `sys_menu` / `sys_dept` / `sys_user_role` / `sys_role_menu` / `sys_role_dept` | 不忽略 | 必须隔离 |
| `sys_login_log` / `sys_oper_log` | **不忽略** | F-52 要求租户内只能看本租户日志。平台跨租户查看通过 `@IgnoreTenant`（§3.6）实现，而非忽略表 |
| `demo_product` | 不忽略 | F-63 隔离证明 |
| 未来业务表 | 不忽略（默认） | F-62 启动期校验保证都有 `tenant_id` |

**禁止**把日志表加入静态忽略清单——那会让租户管理员看到其它租户的日志（AC-32-3 直接失败）。

### 5.4 INSERT/UPDATE/DELETE 的自动填充与防篡改（G-05、A0220、F-45）

| 层 | 机制 | 行为 |
|---|---|---|
| 入参 | **DTO 一律不声明 `tenantId` 字段**（首选） | 客户端传了也无法绑定 → 被 Jackson 忽略 |
| 入参兜底 | `TenantIdGuardAdvice implements RequestBodyAdvice#afterBodyRead` | 反射扫描 body 是否有 `tenantId` 属性：`null` → 放行；`== currentTenantId` → **移除该键**并放行；`!= currentTenantId` → 抛 `BizException(A0220)` + WARN 安全审计（AC-27-3、AC-02-4） |
| 实体 | `TenantBaseEntity.tenantId` 标注 `@TableField(fill = INSERT, updateStrategy = FieldStrategy.NEVER)` | 更新语句**永不**包含 `tenant_id` → 无法被篡改 |
| 填充 | `MtMetaObjectHandler.insertFill` | `tenantId = TenantContext.requireTenantId()`（强制覆盖，忽略实体已设值）、`createBy = userId`、`createTime = now`、`delFlag = '0'` |
| SQL | `TenantLineInnerInterceptor` | INSERT 自动补 `tenant_id` 列；UPDATE/DELETE 自动追加 `WHERE tenant_id = ?` |
| 删除 | `@TableLogic(value="0", delval="2")` + `LogicalDeleteHelper` | 逻辑删除 + 唯一列改写（§12.2） |

**双重保障的意图**：即使 DTO 层被绕过（例如未来新增的 Map 入参接口），实体填充与 SQL 拦截器仍会强制使用会话租户值；`A0220` 只在"显式传了不一致的 tenantId"时返回，用于暴露攻击意图并留痕。

#### 5.4.1 `@AllowTenantIdInBody` 判定规则与端点清单（P-30/P-32 定稿）

**判定规则（唯一标准）**：请求体里的 `tenantId` 是"**操作目标**"还是"**数据归属**"？

| 语义 | 含义 | 处置 |
|---|---|---|
| **操作目标** | 平台管理员**显式操作某个租户**（被编辑/被启停的租户主键、要切换到的目标租户） | **放行** → 标 `@AllowTenantIdInBody` |
| **数据归属** | 业务数据的 `tenant_id`（新增/修改业务数据时声明"这条数据属于哪个租户"） | **必须拒绝 `A0220`**；`tenant_id` 只能从会话取，不得由请求体决定 |

**完整端点清单（新增端点时照此表判断，不靠记忆 —— P-28 的教训）**：

| 端点 | 标注 | 理由 |
|---|---|---|
| `A7 POST /api/auth/tenant/switch` | ✅ **标** | 体里的 `tenantId` = 要切换到的**目标租户** |
| `T5 PUT /api/system/tenant` | ✅ **标** | 体里的 `tenantId` = 被编辑的**租户主键**（目标资源） |
| `T6 PUT /api/system/tenant/status` | ✅ **标** | 体里的 `tenantId` = 被启停的**租户主键**（目标资源） |
| `T4 POST /api/system/tenant` | ❌ 不标 | 新增租户没有"归属租户"概念；携带 `tenantId` 视为异常 → `A0220` |
| `T7 DELETE /api/system/tenant/{tenantId}` | ❌ 不标 | 目标是**路径参数**，不经请求体 → 不受本校验影响 |
| `T8/T9 租户参数 GET/PUT` | ❌ 不标 | 目标是路径参数；`values` 里不得出现 `tenantId` |
| `A2 POST /api/auth/login` | ❌ 不标 | 登录时无会话上下文，携带 `tenantId` 一律 `A0220`（租户由 `tenantCode` 定位） |
| `U3/U4`（用户新增/编辑）、`X3/X4`（商品新增/编辑） | ❌ 不标 | **数据归属**：`tenant_id` 必须来自会话 |
| `R4/R5`、`M3/M4`、`D3/D4`、`C2/C3/C6/C7` | ❌ 不标 | 同上（角色/菜单/部门/字典均为业务数据） |
| `U7 分配角色`、`R9 菜单授权`、`R11 数据范围` | ❌ 不标 | 体里是 `roleIds`/`menuIds`/`deptIds`，不含 `tenantId`；若出现即视为伪造 |

**实现位置**：`TenantIdGuardAdvice#beforeBodyRead` 读原始 JSON 顶层 `tenantId`；
若方法上有 `@AllowTenantIdInBody` 则整段跳过；否则按"与会话当前租户比较"处理。
**只校验顶层**：嵌套结构（如 `{"a":{"tenantId":9}}`）不参与判定 —— 它不可能被 MyBatis 的
`tenant_id` 填充逻辑取到，因此不构成伪造面。

**为什么不能整体放开**：一旦对写接口放行，攻击者就能用 A 租户会话把数据写进 B 租户
（`tenant_id` 被请求体决定），这正是 R-03 最怕的静默越权。**放行范围必须精确到"目标是租户本身"的 3 个端点。**

### 5.5 字段自动填充清单

| 字段 | INSERT | UPDATE |
|---|---|---|
| `tenant_id` | `currentTenantId`（强制） | **不填充、不更新**（`FieldStrategy.NEVER`） |
| `create_by` | `userId`（系统初始化用 `runAs(0,0,...)` → `0`） | 不更新 |
| `create_time` | `LocalDateTime.now()` | 不更新 |
| `update_by` | `userId` | `userId` |
| `update_time` | `now()` | `now()` |
| `del_flag` | `'0'` | 由删除流程显式置 `'2'` |

### 5.6 数据权限拦截器：采用 MP 内置还是自研（Lead 指定必须论证）

**结论：采用 MyBatis-Plus 内置 `DataPermissionInterceptor` + 自研 `MultiDataPermissionHandler`（三参），不自研 SQL 改写。**

> **G3 实测修正（2026-12-09；3.5.19 复核 2026-12-16 签名未变）**：MP 3.5.12 中 `DataPermissionHandler` 只有两参签名
> `getSqlSegment(Expression where, String msId)`，**拿不到 `Table`**，无法按别名/表名精确匹配目标表。
> 因此改用它的子接口 **`MultiDataPermissionHandler`**：
> ```java
> // 位于 mybatis-plus-jsqlparser-3.5.19.jar
> public interface MultiDataPermissionHandler extends DataPermissionHandler {
>     Expression getSqlSegment(Table table, Expression where, String mappedStatementId);  // 三参，abstract
>     Expression getSqlSegment(Expression where, String mappedStatementId);               // 两参，default
> }
> ```
> 语义与本文原设计完全一致（能拿 `Table.getAlias()` / `Table.getName()`），仅换父接口；
> 原两参方案保留为"**若升级到去掉 `Table` 能力的 MP 版本**"时的备选（届时需在 SQL 中固定表别名约定，
> 由 `@DataScope(tableAlias=...)` 显式指定，不做自动推导）。

理由：

| 维度 | MP 内置 `DataPermissionInterceptor` | 自研 SQL 改写 |
|---|---|---|
| 实现成本 | 已处理 jsqlparser AST 遍历、`WHERE` 拼接、括号优先级、`SELECT ... FROM a,b`、子查询、`UNION` | 需自己实现上述全部，≥ 800 行且边界多 |
| 与租户拦截器叠加 | 同一 `MybatisPlusInterceptor` 内按 add 顺序串行，天然保证"先租户后数据权限" | 需自己设计执行顺序与 AST 复用，易与租户拦截器互相覆盖 `WHERE` |
| jsqlparser 版本兼容 | 由 MP 保证（3.5.19 ↔ jsqlparser 5.4） | 自研代码直接依赖 jsqlparser API，MP 升级时同样受影响，且失去 MP 的兼容层 |
| 维护成本 | 低（MP 社区维护） | 高（本项目长期维护 AST 改写） |
| 能力缺口 | 仅 `beforeQuery`（SELECT）生效；不支持在 `INSERT/UPDATE/DELETE` 注入 | 可注入任意语句 |

**能力缺口的处置**：本项目的数据权限需求恰好是"查询过滤 + 写操作先查后写"（PRD F-42 规则 4、F-43 规则 3），**不需要**在写语句上注入条件。写操作的安全性由 `OwnershipChecker`（§6.5）保证：先按租户+范围读，读不到就拒绝，绝不"直接按主键 UPDATE"。因此内置拦截器的能力边界与需求完全匹配。

**代价与限制（必须记录）**：
1. `MultiDataPermissionHandler#getSqlSegment(Table table, Expression where, String msId)` 返回的 `Expression` 是**拼接进 SQL 文本**的，不是绑定参数 → 所有拼进去的值必须是 **Long 类型且来自数据库查询结果**（部门 ID、用户 ID），不得拼接任何用户输入字符串。本项目满足该约束（无字符串拼接），因此无注入面。若未来需要拼接字符串（如按名称过滤），必须改为自研或改用手写 Mapper + 参数绑定。
2. `Table` 对象在 JOIN 场景会逐个回调，需要按 `@DataScope(table=...)` 精确匹配目标表，否则会误把条件加到被 JOIN 的字典表上。
3. 若 MP 升级导致 handler 接口签名变化，需同步改造（锁定 3.5.19，不随 Boot 升级漂移）。

**与租户拦截器叠加的顺序保证（明确回答 Lead 的关注点）**：
- 二者都注册在**同一个** `MybatisPlusInterceptor` 内，按 `addInnerInterceptor` 顺序执行；
- 租户在前（①），数据权限在后（②）→ 数据权限 handler 收到的 `where` 已含 `tenant_id = ?`，其返回的表达式以 `AND` 追加，语义为 `tenant_id = ? AND (dept/user 条件)`；
- **不存在**"数据权限覆盖租户条件"的可能：`DataPermissionInterceptor` 只做 `AND` 追加，不删除已有条件；
- 单元测试 `DataPermissionOrderTest` 断言最终 SQL 中 `tenant_id` 出现在 `dept_id` 之前且两者以 `AND` 连接（AC-F43-1）。

---

## 6. 数据权限实现（F-42~F-44、C-03）

### 6.1 `@DataScope` 注解契约

```java
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScope {
    /** 目标表名；空 = 当前 MappedStatement 的主表（SQL 中第一个表） */
    String table() default "";
    /** 部门判定列（默认 dept_id）；表无此列时必须显式改为可用列或声明不支持 */
    String deptColumn() default "dept_id";
    /** 本人判定列（默认 create_by）；C-03：可配置，表无此列则该查询不支持 data_scope=5 */
    String userColumn() default "create_by";
    /** 表别名；空 = 自动取 Table.getAlias()，无别名则用表名 */
    String tableAlias() default "";
    /** 无任何启用角色时的行为：false（默认）= 返回空集（1=2）；true = 不加条件（仅用于平台内部查询） */
    boolean ignoreWhenNoRole() default false;
}
```

**标注位置（两种，优先级：Service 方法 > Mapper 方法）**：

| 位置 | 解析方式 | 适用 |
|---|---|---|
| Mapper 接口方法（**主用法**） | 启动期扫描建立 `Map<msId, DataScopeMeta>`（`DataScopeRegistry`），handler O(1) 查表 | 精确、可测、不受 AOP 顺序影响 |
| Service 方法 | `@DataScopeAspect` 在进入时把 meta 放入 `DataScopeContext`（ThreadLocal），handler 优先读 ThreadLocal | 一个 Service 方法内多次调用同一 Mapper 时统一声明 |

`DataScopeRegistry` 启动时校验：`table`/`deptColumn`/`userColumn` 声明的列在目标表中是否存在（复用 §10 的 `DatabaseMetaData` 结果），不存在 → **启动失败**（fail-fast）。

### 6.2 五类范围到 SQL 条件的映射

| `data_scope` | 名称 | 生成条件（`t` = 目标表别名） | 数据来源 |
|---|---|---|---|
| `1` | 全部数据 | **不注入任何条件**（handler 返回 `null`） | — |
| `2` | 自定义部门 | `t.dept_id IN (d1, d2, ...)` | `sys_role_dept`（`role_id` ∈ 用户启用角色） |
| `3` | 本部门 | `t.dept_id = {当前用户 dept_id}` | `TenantContext.deptId` |
| `4` | 本部门及以下 | `t.dept_id IN (本部门 ∪ 子孙部门)` | `sys_dept.ancestors LIKE '%,{deptId},%' OR dept_id = {deptId}`（同租户、`del_flag=0`） |
| `5` | 仅本人 | `t.create_by = {当前 userId}` | `TenantContext.userId` |

**`data_scope=4` 的子孙查询 SQL（定死）**：

```sql
SELECT dept_id FROM sys_dept
WHERE tenant_id = #{currentTenantId} AND del_flag = '0'
  AND (dept_id = #{deptId} OR FIND_IN_SET(#{deptId}, ancestors))
```

`FIND_IN_SET` 可用 `idx_tenant_ancestors (tenant_id, ancestors)` 的前缀过滤，数据量小（N-03：单租户 100 部门），无需递归 CTE。结果按 `(tenantId, deptId)` 缓存到 `mt:ds:depttree:{tenantId}:{deptId}`（TTL 300s，部门变更即删）。

### 6.3 多角色并集合并（F-44，含 `1=全部` 短路）

`DataScopeService.resolve(tenantId, userId)` → `DataScopeRule`：

```java
public record DataScopeRule(boolean all, Set<Long> deptIds, boolean includeSelf, Long userId) {
    public boolean isEmpty() { return !all && deptIds.isEmpty() && !includeSelf; }
}
```

合并算法（严格按 permission-model §5.2）：

```
1. 取用户所有启用角色（sys_role.status='0' AND del_flag='0'）的 data_scope
2. 若无任何角色 → 返回 empty 规则（deptIds 空、includeSelf=false）→ 生成 1=2
3. 若任一角色 data_scope == '1' → 返回 all=true（短路，不再计算其它角色）
4. 否则按维度合并：
   - deptIds = ∪ { scope=2: 该角色的 sys_role_dept.dept_id }
              ∪ { scope=3: 用户 dept_id }
              ∪ { scope=4: 用户 dept_id ∪ 其子孙 }
   - includeSelf = 存在任一 scope=5
5. 生成 SQL：
   - all → 不注入
   - deptIds 非空 && includeSelf → (dept_id IN (...) OR create_by = ?)
   - deptIds 非空 && !includeSelf → dept_id IN (...)
   - deptIds 空 && includeSelf → create_by = ?
   - 都空 → 1=2（空集）
```

**停用角色不参与**：查询时 `status='0'` 过滤 → 角色停用后下次请求即收缩（AC-26-3），无需重新登录（依赖 §8 版本号失效）。

### 6.4 生成 `Expression` 的实现要点

```java
// G3 实测修正：实现三参的 MultiDataPermissionHandler（可拿到 Table 的别名与表名）
public class MtDataPermissionHandler implements MultiDataPermissionHandler {
    @Override
    public Expression getSqlSegment(Table table, Expression where, String msId) {
        DataScopeMeta meta = registry.resolve(msId);           // null → 该方法未声明 → 返回 null
        if (meta == null || !meta.matches(table)) return null;  // 非目标表 → 不注入
        DataScopeRule rule = dataScopeService.resolve(...);
        if (rule.all()) return null;
        String alias = meta.aliasOf(table);                     // "u" 或 "sys_user"
        String sql;
        if (rule.isEmpty())                       sql = "1 = 2";
        else if (!rule.deptIds().isEmpty() && rule.includeSelf())
            sql = "(" + alias + ".dept_id IN (" + joinIds(rule.deptIds()) + ") OR " + alias + ".create_by = " + rule.userId() + ")";
        else if (!rule.deptIds().isEmpty())
            sql = alias + ".dept_id IN (" + joinIds(rule.deptIds()) + ")";
        else
            sql = alias + ".create_by = " + rule.userId();
        return CCJSqlParserUtil.parseCondExpression(sql);
    }
}
```

**安全性**：`joinIds` 只接收 `Set<Long>`，`userId` 为 `Long` → 拼进 SQL 的全是数字字面量，无字符串注入面（§5.6 代价 1）。

**异常处理**：`CCJSqlParserUtil.parseCondExpression` 抛异常 → 包装为 `BizException(A0100)` 并 ERROR 日志（含 msId、生成的条件文本），**绝不返回 null 静默放行**（否则等于"看起来过滤了其实没过滤"，违反 F-43 异常态）。

### 6.5 "先查后写"与 `OwnershipChecker`（A0302 / A0304 的判定顺序）

**硬约束（F-42 规则 4）**：所有单条读写接口（详情/编辑/删除/启停/重置密码/分配角色/分配菜单/数据范围）**禁止**"直接按主键 update/delete"，必须先按 `tenant_id` + 数据范围读取目标记录。

```java
public class OwnershipChecker {
    /** 判定顺序严格按 permission-model §6.1：步骤 6（A0302）先于 步骤 7（A0304） */
    public <T> T assertOwned(Class<T> entityClass, String idColumn, Long id, DataScopeMeta meta) {
        // ① 租户 + 数据范围（正常拦截器生效）
        T row = mapper.selectByIdInScope(id, meta);
        if (row != null) return row;
        // ② 忽略租户（全表按主键查）→ 命中说明是别人租户的数据
        if (mapper.existsIgnoreTenant(idColumn, id)) {
            auditSecurity("A0302", id);                        // 写安全审计（AC-27-6）
            throw new BizException(ErrorCode.A0302);
        }
        // ③ 仅租户、不带数据范围 → 命中说明是范围内不可见
        if (mapper.existsIgnoreScope(idColumn, id)) throw new BizException(ErrorCode.A0304);
        // ④ 都不存在
        throw new BizException(ErrorCode.A0203);
    }
}
```

- 步骤 ② 的实现依赖 `@IgnoreTenant`（仅 framework 内部允许，§3.6）；
- 列表接口**不做** A0304（静默过滤，permission-model §6.1 补充规则）；
- 详情接口（F-28）做 A0304（AC-F28-2）。

### 6.6 无角色用户

| 场景 | 结果 |
|---|---|
| 无任何启用角色 | `DataScopeRule.isEmpty()` → `1=2` → 列表 `data.list=[]`、`total=0`（AC-26-4，**不是**全部数据） |
| 无角色 + 详情 | `OwnershipChecker` 步骤 ③ 命中 → `403 A0304`（permission-model §5.2 规则 6） |
| 无角色 + 无权限码 | `PermInterceptor` 先拦 → `403 A0301`（权限码校验在数据范围之前） |

---

## 7. 认证与会话（F-09~F-16、D-03、D-06、D-07）

### 7.1 Redis 键规范（定死，前缀 `mt:`）

| 用途 | 键 | 类型 | TTL | 说明 |
|---|---|---|---|---|
| 会话 | `mt:sess:{ownerTenantId}:{sessionId}` | String(JSON) | `session.timeout.seconds`（默认 1800） | 每次鉴权通过后 `EXPIRE` 重置 |
| 会话定位 | `mt:sess:loc:{sessionId}` | String | 同会话 TTL | 仅凭 `sessionId` 无法拼出会话键，故需定位键（D-A-01） |
| 用户会话索引 | `mt:sess:user:{ownerTenantId}:{userId}` | ZSet（member=sessionId，score=loginTimeMillis） | 同会话 TTL | 在线列表 + 并发淘汰（`ZRANGE 0 0` 取最早） |
| **会话墓碑** | **`mt:sess:tomb:{sessionId}`** | **String（`{reason}\|{tenantId}:{userId}`）** | **`mt.auth.tombstone-seconds`（默认 1800，**必须有限**）** | **D-QA-02：让"停用即删会话"（AC-15-1）与"旧 sessionId 返回 A0236"（AC-15-2）同时成立。`reason`：`disabled`→`A0236`、`kicked`→`A0232`、`credentials`→`A0230`。用户重新启用后**不清理**墓碑（会话确实已销毁，必须重新登录）** |
| 权限版本 | `mt:perm:ver:{tenantId}:{userId}` | String(long) | 7d | `INCR` 即失效（§8） |
| 权限缓存 | `mt:perm:{tenantId}:{userId}:v{ver}` | String(JSON array) | 300s | 键含版本号 |
| 数据范围版本 | `mt:ds:ver:{tenantId}:{userId}` | String(long) | 7d | 同上 |
| 数据范围缓存 | `mt:ds:{tenantId}:{userId}:v{ver}` | String(JSON) | 300s | 同上 |
| 部门树版本 | `mt:ds:deptver:{tenantId}` | String(long) | 7d | 部门变更后 `INCR`（键名含版本，无需 `SCAN`） |
| 租户状态 | `mt:tenant:status:{tenantId}` | String(`"0"`/`"1"`) | 60s | 停用/启用时**立即 DEL**（AC-28-2 立即生效） |
| 租户参数（逐键） | `mt:tenant:cfg:{tenantId}:{key}` | String | 300s | 保存时**立即 DEL** 全部 5 个键（F-06 立即生效） |
| 验证码 | `mt:captcha:{captchaKey}` | String(code) | 120s | 一次性（GET + DEL） |
| 登录失败计数 | `mt:loginfail:{tenantId}:{username}` | String(int) | `login.lock.minutes * 60` | 滚动窗口 |
| 登录锁定 | `mt:loginlock:{tenantId}:{username}` | String(lockUntilEpochMs) | 剩余秒 | 剩余分钟 = `TTL / 60` 向上取整 |

> **本表是键规范的唯一权威**（D-QA-03）：实现统一使用 `mt:sess:*` 前缀；
> 早期 `permission-model.md §7.1` 与部分 AC 中的 `mt:session:` 写法由 Lead 勘误，以本表为准。
> **键中的 `{tenantId}` 语义统一为"用户归属租户 `ownerTenantId`"**（存储维度）；数据过滤用
> `currentTenantId`——二者在 L1 平台管理员切换租户后不同，这是**必须区分**的两处。

### 7.2 会话数据结构（JSON）

```json
{
  "sessionId": "550e8400-e29b-41d4-a716-446655440000",
  "ownerTenantId": 0,
  "currentTenantId": 1,
  "userId": 1,
  "username": "admin",
  "nickname": "超级管理员",
  "deptId": null,
  "loginIp": "127.0.0.1",
  "loginTime": "2026-12-09 15:30:00",
  "lastAccessTime": "2026-12-09 15:31:12",
  "userAgent": "Mozilla/5.0 ...",
  "platformAdmin": true
}
```

- `sessionId` = `UUID.randomUUID()`（v4，不可预测，N-05）；
- `platformAdmin` 在登录时计算并写入会话（`ownerTenantId==0` 且拥有 `super_admin` 角色），避免每次请求查角色；
- `lastAccessTime` **仅在距上次写入超过 60 秒时才回写**（否则每请求一次 `SET` 带来额外 RTT）；TTL 仍然每请求刷新（`EXPIRE` 是廉价命令）。

### 7.3 会话 ID 传递方式（定死，含 CORS/网关约定）

| 项 | 约定 |
|---|---|
| 主传递 | 请求头 `Authorization: Session <sessionId>`（前缀 `Session` + 一个空格） |
| 备传递 | Cookie `MT_SID=<sessionId>`；属性 `HttpOnly; Path=/; SameSite=Lax`；HTTPS 部署时加 `Secure` |
| 优先级 | 请求头 > Cookie（两者同时存在且不同 → 用请求头，WARN 日志） |
| 禁止 | URL 查询参数/路径参数传递会话（N-05）；`localStorage` 存储会话 |
| 登录响应 | 响应头 `X-Session-Id: <sessionId>`（供无 Cookie 场景前端取用），body 内也返回 `sessionId` |
| 每响应 | `X-Trace-Id`（= body `traceId`） |
| CORS `allowedHeaders` | `Authorization, Content-Type, X-Tenant-Id, X-Internal-Sign, X-Request-Id` |
| CORS `exposedHeaders` | `X-Session-Id, X-Trace-Id` |
| CORS `allowCredentials` | `true`（仅当 ``WebMvcConfig` 中 `allowCredentials(true)`（无独立 `mt.web.cors` 配置项；生产须收紧 `allowedOriginPatterns`，禁止 `*` 与 credentials 联用）`；生产环境 `allowedOriginPatterns` 为白名单，禁止 `*` 与 credentials 同时使用） |
| CORS `allowedMethods` | `GET, POST, PUT, DELETE, OPTIONS` |
| 预检 | `OPTIONS` 请求直接放行（不进鉴权链），返回 204 |

### 7.4 会话生命周期

| 操作 | 动作 | 相关接口 |
|---|---|---|
| 创建（登录） | ① 生成 `sessionId`；② 写 `sess` 键（TTL=租户配置）；③ `ZADD sess:user`；④ 若 `ZCARD > maxConcurrent` → 淘汰最早会话（`ZRANGE 0 0` → DEL + 墓碑 + `ZREM`）；⑤ 回写 `sys_user.login_ip/login_time` | F-10 |
| 滑动续期 | 每次鉴权通过 → `EXPIRE sess` = 当前租户配置值；同步 `EXPIRE sess:user` | F-11 |
| 登出 | `DEL sess` + `ZREM sess:user`；**不写墓碑**（登出后再用同 sid → `A0230`）；幂等（不存在也返回成功） | F-12 |
| 强制下线 | 校验 `session.ownerTenantId == currentTenantId`（否则 `A0302`）；禁止下线自己（`A0202`）；`DEL sess` + `SETEX killed 300` + `ZREM` | F-14 |
| 用户停用/删除/重置密码 | 遍历 `ZRANGE sess:user 0 -1` → 逐个 `DEL` + 写墓碑 + `DEL` 索引键 | F-24/F-25/F-27 |
| 修改本人密码 | 删除**除当前会话外**的全部会话 | F-16 规则 3 |
| 租户停用 | **不删会话**，请求时第 3 步拦截（D-07、AC-28-1/28-5） | F-04 |

**`A0230` vs `A0232` 的区分实现**：会话键不存在时，`EXISTS mt:sess:killed:{sid}`：
- 存在 → `401 A0232`（被强制下线/被顶下线）；
- 不存在 → `401 A0230`（未登录/已过期/已登出）。

墓碑 TTL 300s 是权衡：足够覆盖前端一次重试窗口，又不会长期堆积（每会话最多 1 个墓碑键）。

### 7.5 在线会话列表（F-13）

- 数据来源：`ZRANGE mt:sess:user:{t}:{u} 0 -1` + 逐个 `GET sess`（`pipeline` 批量）；
- 租户管理员/审计员：只遍历 `currentTenantId` 下的索引；平台管理员在平台上下文：遍历 `mt:sess:user:0:*` 与各租户（**通过 `SCAN` 匹配 `mt:sess:user:*`**，仅在平台上下文允许，且限制单次扫描上限 1000 键）；
- 惰性清理：`GET` 返回 null 的 member 直接从 ZSet `ZREM`（F-13 规则 5）；
- 返回字段：`sessionId`（**脱敏**：前 8 位 + `****`）、`username`、`nickname`、`tenantCode`、`loginIp`、`loginTime`、`lastAccessTime`、`expireSeconds`；
- 脱敏后的 `sessionId` **不可用于强制下线**（前端需传完整 ID；列表只展示脱敏值，操作时用列表项的隐藏字段或由后端按 `(tenantId, username, loginTime)` 定位）。**决策**：强制下线接口要求完整 `sessionId`，前端从列表项的 `sessionKey`（完整值）取——但这会暴露完整 ID。

**冲突裁决**：AC-F13-1 要求展示脱敏 `sessionId`，F-14 要求按 `sessionId` 下线。方案：列表同时返回 `sessionId`（脱敏，展示用）与 `sessionKey`（完整值，仅当前租户内可用，前端不渲染）。为降低风险，`sessionKey` 仅在"用户拥有 `monitor:session:forceLogout` 权限"时返回；无该权限时字段为 `null`。此方案需 Lead 确认（§15 D-G2-05）。

### 7.6 登录流程与失败锁定（F-10、F-15）

严格顺序（PRD §7.1）：

```
① 验证码校验（captcha.enabled=true 时）：Lua GET+DEL → 大小写不敏感比较 → 失败 A0234
② 锁定检查：EXISTS loginlock:{t}:{u} → 存在则直接 A0235（剩余分钟=TTL/60 上取整），不校验密码
③ 用户查询：tenantCode → sys_tenant（del_flag=0）→ 查不到：不计数，写登录日志(tenant_id=0, msg="租户未识别 A0233") → A0233
④ 密码校验：BCrypt.matches → 失败：INCR loginfail（首次 EXPIRE lockMinutes*60）；若 >= max → SET loginlock(TTL=lockMinutes*60) 并 DEL loginfail；写日志(status=1) → A0233
⑤ 租户状态：status=1 或 del_flag=2 → A0303（写日志 status=1）
⑥ 账号状态：status=1 或 del_flag=2 → A0236（写日志 status=1）
⑦ 建会话（§7.4）；DEL loginfail + loginlock；回写 login_ip/login_time；写日志(status=0)
```

**关键规则**：
- 步骤 ③ 与 ④ 返回**同一个** `A0233` 与同一文案（不暴露租户是否存在，F-10 规则 3）；
- 步骤 ② 在 ④ 之前 → 锁定期间即使密码正确也返回 `A0235`（F-15 规则 2）；
- 租户编码不存在**不计数**（F-15 规则 5，防刷锁）；
- 计数键与锁定键都按 `(tenantId, username)`，**不含 tenantCode**（租户编码大小写不敏感已归一化）。

### 7.7 验证码（F-09）

- 字符集 `23456789ABCDEFGHJKLMNPQRSTUVWXYZ`（排除 `0O1IL`），4 位；
- `captchaKey` = UUID；
- 存储 `mt:captcha:{key}` → 大写 code，TTL 120s；
- 校验用 Lua 保证一次性原子：
  ```lua
  local v = redis.call('GET', KEYS[1])
  redis.call('DEL', KEYS[1])
  return v
  ```
- `captcha.enabled=false` 时：接口仍返回 200 且 `enabled=false`（`captchaKey`/`captchaImage` 为 null），登录跳过校验。

### 7.8 密码与 BCrypt

- 存储：`BCryptPasswordEncoder(strength=10)`（`spring-security-crypto`），摘要 `$2a$` 前缀，`varchar(100)`；
- 出参：所有 Resp DTO **不声明** `password` 字段（不是 `@JsonIgnore`，而是根本不建字段），从类型层面杜绝泄漏；
- 复杂度：`^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d\W_]{8,20}$`（8–20 位且同时含字母和数字）→ 失败 `A0400`；
- 不做的（PRD §3.2）：首次登录强制改密、密码有效期、双因素。

### 7.9 Redis 不可用（N-07）

| 场景 | 行为 |
|---|---|
| Redis 连接失败（登录） | `503 A0110` |
| Redis 连接失败（任意需鉴权请求） | `503 A0110` |
| 本地会话兜底 | **禁止**（多实例会话不一致） |
| 实现 | `RedisConnectionFailureException` / `RedisSystemException` → `GlobalExceptionHandler` 映射 `A0110`；`SessionStore` 实现内不吞异常 |
| 健康检查 | `/actuator/health` 的 `redis` 组件状态（生产环境必须纳入监控） |

### 7.10 会话存储抽象（为测试与可替换）

```java
public interface SessionStore {
    void save(SessionInfo s, Duration ttl);
    SessionInfo get(String ownerTenantIdOrNull, String sessionId);
    void touch(String sessionId, Duration ttl);
    void delete(String ownerTenantId, String sessionId);
    void markKilled(String sessionId, Duration ttl);
    boolean isKilled(String sessionId);
    void indexAdd(long ownerTenantId, long userId, String sessionId, long loginTimeMillis);
    void indexRemove(long ownerTenantId, long userId, String sessionId);
    List<IndexedSession> indexList(long ownerTenantId, long userId);
    long indexSize(long ownerTenantId, long userId);
    String oldest(long ownerTenantId, long userId);
    void indexClear(long ownerTenantId, long userId);
}
```

实现：`RedisSessionStore`（生产）、`InMemorySessionStore`（`@Profile("test")`，`ConcurrentHashMap` + 定时清理）。**这解决了"无 embedded-redis 依赖"的测试难题**，也满足 N-07 的可替换性要求。

---

## 8. 权限计算与缓存失效（C-04，US-17/US-19 的 ≤5 秒）

### 8.1 最终方案（C-04 结论）

**权限版本号 + 缓存键含版本号**（采纳 Lead 倾向），**不使用** pub/sub、**不使用** `SCAN` 全量删键、**不使用** 本地缓存。

```
读路径：
  1. ver = GET mt:perm:ver:{t}:{u}        （MISS → 视为 0）
  2. key = mt:perm:{t}:{u}:v{ver}
  3. codes = GET key
     ├ 命中 → 返回
     └ MISS  → 查库计算 → SETEX key 300 → 返回
失效路径（业务事务提交后）：
  INCR mt:perm:ver:{t}:{u}                （每个受影响用户一条）
  → 旧版本键变成"孤儿"，由 TTL 300s 自然回收
```

**为什么不是"直接删缓存键"**：删键方案在"删键 → 并发读回填旧值 → 提交"之间存在竞态（cache stampede 回填脏数据）；版本号方案中旧键即使被回填也不可再被读到（键名已变），**天然免疫该竞态**。

### 8.2 键结构与数据

| 项 | 值 |
|---|---|
| 版本键 | `mt:perm:ver:{tenantId}:{userId}`，String 存 long，TTL 7d（每次 INCR 会重置 TTL） |
| 缓存键 | `mt:perm:{tenantId}:{userId}:v{version}`，String 存 JSON 字符串数组 |
| 缓存值示例 | `["system:user:list","system:user:add","demo:product:list"]` |
| 数据范围版本/缓存 | 同构：`mt:ds:ver:...` / `mt:ds:...:v{n}`，值为 `DataScopeRule` 的 JSON |

**权限集合计算 SQL（`PermissionDataProvider`）**：

```sql
SELECT DISTINCT m.perms
FROM sys_user_role ur
JOIN sys_role      r  ON r.role_id  = ur.role_id  AND r.tenant_id = ur.tenant_id
JOIN sys_role_menu rm ON rm.role_id = r.role_id   AND rm.tenant_id = r.tenant_id
JOIN sys_menu      m  ON m.menu_id  = rm.menu_id  AND m.tenant_id = rm.tenant_id
WHERE ur.tenant_id = #{tenantId}
  AND ur.user_id   = #{userId}
  AND ur.del_flag = '0' AND r.del_flag = '0' AND r.status = '0'
  AND rm.del_flag = '0' AND m.del_flag = '0' AND m.status = '0'
  AND m.perms IS NOT NULL AND m.perms <> ''
```

**`super_admin` 短路**：`session.platformAdmin && 拥有 role_key='super_admin'` → 返回
```sql
SELECT DISTINCT perms FROM sys_menu
WHERE tenant_id = #{currentTenantId} AND status = '0' AND del_flag = '0'
  AND perms IS NOT NULL AND perms <> ''
```
（当前租户菜单副本全量 = 45 个 → 满足 AC-23-4）。该结果同样走版本号缓存，键相同。

**跨库路由注意**：上述查询必须在 `master` 逻辑库执行。按 §4.5 的 DS-1/DS-2 规则，
framework 的 `PermissionMapper` **不标 `@DS`**；只要调用方不在任何 `@DS` 作用域内，
默认 primary 即 `master`。若某条链路可能处于 `@DS("demo")` 作用域内（禁止的写法），
必须显式 `DynamicDataSourceContextHolder.push("master")` 包裹（DS-3）。

### 8.3 失效触发点（8 类，逐条给受影响用户集合）

| # | 触发 | 功能 | 受影响用户 | 失效范围 |
|---|---|---|---|---|
| 1 | 角色授权变更（`sys_role_menu` 全量覆盖） | F-33 | `SELECT DISTINCT user_id FROM sys_user_role WHERE tenant_id=? AND role_id=? AND del_flag='0'` | 权限 + 菜单路由 |
| 2 | 角色数据范围变更（`sys_role.data_scope` / `sys_role_dept`） | F-34 | 同上 | 数据范围 |
| 3 | 角色删除（含清理 `sys_user_role`/`sys_role_menu`/`sys_role_dept`） | F-32 | **变更前**先查出绑定用户（删除后查不到） | 权限 + 数据范围 + 路由 |
| 4 | 角色停用/启用 | F-35 | 同上 | 权限 + 数据范围 + 路由 |
| 5 | 用户角色变更（`sys_user_role` 全量覆盖） | F-26 | 目标用户本人 | 权限 + 数据范围 + 路由 |
| 6 | 菜单 `perms` 变更 / 菜单停用 / 菜单删除 | F-38/F-39 | `SELECT DISTINCT ur.user_id FROM sys_role_menu rm JOIN sys_user_role ur ON ur.role_id=rm.role_id AND ur.tenant_id=rm.tenant_id WHERE rm.tenant_id=? AND rm.menu_id=? AND rm.del_flag='0' AND ur.del_flag='0'` | 权限（路由由版本化菜单缓存刷新） |
| 7 | 用户停用/删除 | F-24/F-27 | 目标用户本人 | 权限 + 数据范围（并删除全部会话） |
| 8 | 租户停用/启用 | F-04 | 该租户全部用户 | **不失效缓存**；`DEL mt:tenant:status:{id}` 即可（拦截链第 3 步生效） |

**补充**：部门变更（新增/移动/删除）→ 删除该租户所有 `mt:ds:depttree:{tenantId}:*`（用 `tenantId` 维度的短 TTL + 版本号：`mt:ds:deptver:{tenantId}` `INCR` 后键名含版本，避免 `SCAN`）。

### 8.4 失效执行时机（事务安全）

```java
TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
    @Override public void afterCommit() { permissionCache.bumpVersion(affectedUserIds); }   // INCR
});
```

- **必须在 `afterCommit`**：若在事务内 INCR，事务回滚后缓存已失效（无害但浪费），更危险的是并发读在事务提交前回填了旧值并被后续请求命中——版本号方案下该风险不存在，但仍坚持 `afterCommit` 以保持"缓存反映已提交状态"的语义。
- **失败处理**：`INCR` 抛异常 → 捕获后 ERROR 日志（含受影响用户数）；此时最坏情况是缓存最多 300 秒后自然失效（TTL）。由于 Redis 不可用时整个鉴权链已返回 `A0110`（§7.9），**不存在"用旧缓存继续放行"的风险**，因此"≤5 秒"在正常与异常路径下都成立。

### 8.5 ≤5 秒的量化论证

| 环节 | 耗时 |
|---|---|
| 业务事务提交 | 与业务同量级（毫秒~数十毫秒） |
| `afterCommit` 中 `INCR`（pipeline，N 个用户） | < 5ms（单次 RTT 约 0.2ms 本机） |
| 下一次请求读版本号 | 1 次 Redis GET（< 1ms）→ 版本不匹配 → 回源查库（单租户 ≤1000 用户，SQL 走 `uk_tenant_user_role` 前缀，< 20ms） |
| **合计生效延迟** | **< 100ms（同实例）/ < 1s（跨实例，因共享同一 Redis 版本键）** |

结论：远优于 5 秒要求；AC-17-3、AC-19-2 可稳定通过。

### 8.6 菜单路由缓存

`/auth/routers` 与 `/auth/perms` 都需要"用户 → 启用角色 → 菜单"。为避免重复查库：

| 缓存 | 键 | TTL | 失效 |
|---|---|---|---|
| 用户菜单节点集合 | `mt:menu:{tenantId}:{userId}:v{permVer}` | 300s | 复用权限版本号（同一批触发点覆盖） |
| 菜单树（租户级） | `mt:menutree:{tenantId}:v{menuVer}` | 300s | `mt:menu:ver:{tenantId}` `INCR`（F-37/38/39 触发） |

路由接口本身不缓存最终树（用户维度差异大），只缓存"用户可见菜单 ID 集合"与"租户菜单树"，在内存组装（单租户 ≤200 菜单，N-03）。

---

## 9. 统一响应与异常（F-57、F-58）

### 9.1 响应结构

```java
public record R<T>(String code, String msg, T data, String traceId) {
    public static <T> R<T> ok(T data);
    public static <T> R<T> fail(ErrorCode ec, Object... args);
}
```

```java
public record PageResult<T>(long total, int pageNum, int pageSize, List<T> list) {}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | String | 成功 `"00000"`；失败为 §9.2 的 25 个码之一 |
| `msg` | String | 成功 `"success"`；失败为 PRD §12 的**原文案**（含占位符替换后的结果） |
| `data` | T | 失败恒为 `null` |
| `traceId` | String | UUID；与响应头 `X-Trace-Id` 一致（N-09） |

**分页请求参数**（`PageQuery`，G-01）：`pageNum` 默认 1（≥1）、`pageSize` 默认 10（1–100）；越界 → `A0210`；`orderBy` 白名单字段（非白名单**忽略不报错**，G-02）。

**时间格式**（G-03）：`yyyy-MM-dd HH:mm:ss`，时区 `Asia/Shanghai`（`spring.jackson.time-zone=Asia/Shanghai` + `LocalDateTime` 全局序列化器）。

**字符串处理**（G-04）：全局 `StringTrimmerEditor(true)`（`@ControllerAdvice#initBinder`）→ trim 后为空视为未传。

### 9.2 错误码与 HTTP 映射（与 PRD §12 完全一致，25 个 + 成功码）

| 错误码 | HTTP | 枚举名 | 文案模板 | 触发点 |
|---|---|---|---|---|
| `00000` | 200 | `SUCCESS` | `success` | — |
| `A0100` | 500 | `SYSTEM_ERROR` | 系统繁忙，请稍后重试 | 未捕获异常；租户上下文缺失；数据权限条件生成失败 |
| `A0101` | 500 | `DATA_PROCESS_ERROR` | 数据处理失败，请稍后重试 | 租户开通事务失败；非唯一约束的 DB 错误 |
| `A0110` | 503 | `DEPENDENCY_UNAVAILABLE` | 服务暂不可用，请稍后重试 | 从库/主库/独立库不可用；Redis 不可用 |
| `A0200` | 400 | `PARAM_INVALID` | 请求参数校验失败：{字段提示} | Bean Validation、类型转换、业务参数校验 |
| `A0201` | 409 | `DUPLICATE_KEY` | {对象}已存在，请更换后重试 | 唯一索引冲突（`DuplicateKeyException`） |
| `A0202` | 409 | `STATE_NOT_ALLOWED` | 当前状态不允许该操作：{原因} | 状态机违反；停用自己；下线自己 |
| `A0203` | 404 | `NOT_FOUND` | 数据不存在或已被删除 | 目标记录不存在 |
| `A0204` | 409 | `HAS_RELATION` | 存在关联数据，无法删除：{原因} | 有子部门/子菜单/有用户 |
| `A0205` | 400 | `FIELD_NOT_MODIFIABLE` | 字段「{字段名}」不允许修改 | 请求体含不可改字段 |
| `A0210` | 400 | `PAGE_INVALID` | 分页参数非法：{提示} | `pageNum<1` 或 `pageSize∉[1,100]` |
| `A0220` | 400 | `ILLEGAL_TENANT_ID` | 请求包含非法的租户标识 | `TenantIdGuardAdvice` 检出不一致 `tenantId` |
| `A0230` | 401 | `UNAUTHENTICATED` | 登录状态已失效，请重新登录 | 无会话/过期/已登出；内部签名校验失败 |
| `A0232` | 401 | `SESSION_KICKED` | 您的账号已在其他位置登录，当前会话已下线 | 墓碑存在（强制下线/顶下线） |
| `A0233` | 400 | `BAD_CREDENTIALS` | 账号或密码错误 | 租户/账号不存在；密码错误 |
| `A0234` | 400 | `CAPTCHA_INVALID` | 验证码错误或已过期，请重新获取 | 验证码校验失败 |
| `A0235` | 423 | `ACCOUNT_LOCKED` | 登录失败次数过多，账号已锁定，请 {N} 分钟后重试 | 锁定键存在 |
| `A0236` | 401 | `ACCOUNT_DISABLED` | 账号已被停用，请联系管理员 | 用户 `status=1` / `del_flag=2` |
| `A0301` | 403 | `NO_PERMISSION` | 您没有该操作的权限 | 缺权限码；非平台管理员调用平台接口 |
| `A0302` | 403 | `TENANT_MISMATCH` | 无权访问其他租户的数据 | 跨租户读写；跨租户角色/菜单/部门 ID |
| `A0303` | 403 | `TENANT_DISABLED` | 所属租户已被停用，请联系平台管理员 | 租户 `status=1` / `del_flag=2` |
| `A0304` | 403 | `OUT_OF_DATA_SCOPE` | 该数据不在您的数据权限范围内 | 数据范围外（单条接口） |
| `A0305` | 403 | `BUILTIN_PROTECTED` | 内置数据不允许该操作 | 平台租户/`admin`/`super_admin`/模板菜单 |
| `A0400` | 400 | `PASSWORD_COMPLEXITY` | 密码需为 8-20 位且同时包含字母和数字 | 密码复杂度 |
| `A0401` | 400 | `OLD_PASSWORD_WRONG` | 原密码不正确 | 改密原密码校验 |
| `A0402` | 400 | `SAME_PASSWORD` | 新密码不能与原密码相同 | 改密新旧相同 |

> **G3 硬约束**：错误码集中在 `ErrorCode` 枚举，业务代码只允许 `throw new BizException(ErrorCode.XXX)`；**禁止**硬编码错误码字符串与文案（F-57 规则 4、G-09）。

### 9.3 `@RestControllerAdvice` 异常分支（顺序即优先级）

| # | 异常类型 | 映射 | 说明 |
|---|---|---|---|
| 1 | `AuthException`（继承 `BizException`，携带 `ErrorCode`） | 该码 + 其 HTTP 状态 | 鉴权链抛出；`ErrorCode` 自带 HTTP 状态，**不降级为 500** |
| 2 | `BizException` | 该码 + 其 HTTP 状态 | 业务显式抛出 |
| 3 | `MethodArgumentNotValidException` | `A0200`，msg = "请求参数校验失败：" + **首个**字段错误 | `@Valid` 失败 |
| 4 | `BindException` | 同上 | 表单/Query 绑定失败 |
| 5 | `ConstraintViolationException` | 同上 | `@RequestParam`/`@PathVariable` 校验 |
| 6 | `MissingServletRequestParameterException` / `MethodArgumentTypeMismatchException` / `HttpMessageNotReadableException` | `A0200`（字段提示按异常内容生成） | 缺参/类型错/JSON 解析失败 |
| 7 | `DuplicateKeyException` | `A0201`（对象名由 `ErrorCode` 占位符或异常上下文给出） | 唯一索引兜底（G-10） |
| 8 | `DataAccessResourceFailureException` / `CannotGetJdbcConnectionException` / `DependencyUnavailableException` | `A0110` | 依赖不可用 |
| 9 | `DataAccessException`（其余） | `A0101` | 不暴露 SQL |
| 10 | `Throwable` | `A0100` | 堆栈只进服务端日志（F-58 规则 2） |

**参数校验文案映射**：DTO 上的 `@NotBlank(message="...")` 等 `message` 必须与 PRD 字段级需求的"校验失败提示"**逐字一致**（如"账号需为 3–30 位字母、数字或下划线"），这样 `A0200` 的 msg 天然符合 G-09，不需要二次翻译。

**鉴权链异常不走兜底**（F-58 规则 4）：`AuthInterceptor` 直接 `throw new AuthException(ErrorCode.A0301)`，由分支 1 处理并返回正确的 HTTP 状态；分支 10 的 `Throwable` 因优先级最低不会捕获它。

---

## 10. 启动期表结构校验（F-62，R-03 强制门禁）

### 10.1 校验什么

| # | 校验项 | 通过条件 | 失败后果 |
|---|---|---|---|
| V-1 | 每张业务表存在 `tenant_id` 列 | `DatabaseMetaData.getColumns` 返回 `TENANT_ID`，类型 `BIGINT`，`NULLABLE=columnNoNulls` | 启动失败，列出全部缺失表名 |
| V-2 | 每个唯一索引以 `tenant_id` 为最左前缀 | `getIndexInfo(unique=true)` 的索引列按 `ORDINAL_POSITION` 排序后第 1 列为 `tenant_id` | 启动失败，列出表名+索引名+实际首列 |
| V-3 | `@DataScope` 声明的列存在（C-03） | `deptColumn`/`userColumn` 在目标表中存在 | 启动失败，列出 msId+缺失列 |
| V-4 | 必查表清单齐全 | 配置的 `mt.security.table-verify.required-tables` 全部存在 | 启动失败（防止连错库） |

### 10.2 如何读元数据

```java
@Component
public class TableStructureVerifier implements ApplicationRunner {   // 在 Web 容器就绪后、接受流量前执行
    public void run(ApplicationArguments args) {
        DataSource ds = ...;                                   // 直接取 systemMaster，不经路由
        try (Connection c = ds.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String catalog = c.getCatalog();                   // MySQL: 库名
            String schema  = c.getSchema();                    // MySQL: null（库名用 catalog）
            // ① 表清单
            List<String> tables = new ArrayList<>();
            try (ResultSet rs = md.getTables(catalog, schema, "%", new String[]{"TABLE"})) {
                while (rs.next()) {
                    String t = rs.getString("TABLE_NAME");
                    if (matchesAnyPrefix(t, props.getTablePrefixes())) tables.add(t);  // 默认 sys_, demo_, biz_
                }
            }
            // ② 列校验 + ③ 唯一索引校验（逐表）
            // ④ 汇总所有违规 → 一次性抛 TableVerifyException（列出全部，不是第一条）
        }
    }
}
```

**关键实现细节（G3 易错）**：
1. 表名/列名大小写：MySQL 在 Linux 上大小写敏感、Windows 不敏感。**一律 `equalsIgnoreCase` 比较**。
2. `getIndexInfo` 必须传 `unique=true`，并过滤 `TYPE = tableIndexStatistic` 的行（否则会返回统计行）。
3. 唯一索引的列顺序必须按 `ORDINAL_POSITION` 排序后取第 1 列——不能只看"是否包含 tenant_id"。
4. MySQL 的主键索引也会被 `getIndexInfo(unique=true)` 返回（`INDEX_NAME=PRIMARY`）→ 主键索引必须**跳过**（否则关联表复合主键会被误判）。
5. MySQL 的 `getSchema()` 返回 `null`（库名取自 `getCatalog()`）→ 统一用 `md.getTables(catalog, null, "%", ...)`。

### 10.3 失败时如何 fail-fast

```java
throw new TableVerifyException(
  "启动期表结构校验失败（F-62），共 " + violations.size() + " 项：\n" +
  "  - demo_product 缺少 tenant_id 列\n" +
  "  - sys_user 的唯一索引 uk_username 首列为 username（应为 tenant_id）\n" +
  "... 修复后重启");
```

- 抛出位置：`ApplicationRunner` → 异常冒泡到 `SpringApplication.run` → **进程退出码非 0**，容器不会开始接受请求；
- 日志：ERROR 级 + 完整清单（同时写 stdout，便于离线环境排查）；
- **不可配置关闭**：不提供 `enabled` 开关（F-62 规则 3）。唯一可配的是 `table-prefixes`（默认 `sys_,demo_,biz_`）与 `required-tables`（显式必查清单）。
- **白名单豁免**（硬编码，不可配置扩展）：仅 `sys_tenant`（无 `tenant_id` 列）。日志表**不豁免**（必须校验）。

### 10.4 单测下的行为（真实 MySQL，不用 H2）

- 测试统一使用真实 MySQL（`mysql` profile），**不使用 H2 内存库**；
- `TableStructureVerifierIT` 用 MySQL `information_schema` 断言（`table_schema = DATABASE()` / `mtrbac_demo` / `information_schema.statistics`）：
  - 正常 schema → 启动成功，14 张 `sys_` 表 + `demo_product` 通过；
  - 建一张缺 `tenant_id` 的表 → `verifier.verify()` 抛 `TableVerifyException` 且消息含该表名（AC-35-2）；
  - 建一张唯一索引首列非 `tenant_id` 的表 → 抛 `TableVerifyException` 且消息含表名/索引名。

---

## 11. 审计日志（F-50、F-51、G-08）

### 11.1 `@OperLog` 注解契约

```java
@Target(ElementType.METHOD) @Retention(RetentionPolicy.RUNTIME)
public @interface OperLog {
    /** 模块标题，如 "用户管理" */
    String title();
    /** 业务类型：OTHER/INSERT/UPDATE/DELETE/GRANT/STATUS/FORCE_LOGOUT → 落库 0/1/2/3/4/5/6 */
    BusinessType businessType();
    /** 是否记录入参（默认 true） */
    boolean saveParam() default true;
    /** 是否记录出参（默认 false，避免大对象） */
    boolean saveResult() default false;
    /** 额外的入参脱敏字段名（在全局黑名单之外） */
    String[] excludeParams() default {};
}
```

**必须标注的方法（G-08 + PRD §10.3，共 20 类）**：

| 模块 | 方法 | `businessType` |
|---|---|---|
| 租户 | 新增 / 编辑 / 删除 | `INSERT` / `UPDATE` / `DELETE` |
| 租户 | 启停 / 参数配置 / 跨租户切换 | `STATUS` / `UPDATE` / `UPDATE` |
| 用户 | 新增 / 编辑 / 删除 | `INSERT` / `UPDATE` / `DELETE` |
| 用户 | 启停 / 重置密码 / 分配角色 | `STATUS` / `UPDATE` / `GRANT` |
| 角色 | 新增 / 编辑 / 删除 | `INSERT` / `UPDATE` / `DELETE` |
| 角色 | 启停 / 菜单授权 / 数据范围 | `STATUS` / `GRANT` / `GRANT` |
| 菜单 | 新增 / 编辑 / 删除 | `INSERT` / `UPDATE` / `DELETE` |
| 部门 | 新增 / 编辑 / 删除 | `INSERT` / `UPDATE` / `DELETE` |
| 会话 | 强制下线 | `FORCE_LOGOUT` |
| 个人中心 | 修改密码 | `UPDATE` |

### 11.2 AOP 采集点

```java
@Aspect @Component
public class OperLogAspect {
    @Around("@annotation(operLog)")
    public Object around(ProceedingJoinPoint pjp, OperLog operLog) throws Throwable {
        long start = System.nanoTime();
        Throwable err = null;
        Object ret = null;
        try { return ret = pjp.proceed(); }
        catch (Throwable t) { err = t; throw t; }
        finally {
            // 采集在 finally：成功与失败都记（AC-33-4）
            AuditRecord r = AuditRecordFactory.build(pjp, operLog, ret, err, elapsedMs(start));
            auditSink.saveOperLogAsync(r);      // 异步，失败只记 ERROR
        }
    }
}
```

采集字段来源：

| 字段 | 来源 |
|---|---|
| `tenant_id` | `TenantContext.currentTenantId()`（异步线程由 `TaskDecorator` 保证） |
| `title` / `business_type` | 注解 |
| `method` | `pjp.getSignature().getDeclaringTypeName() + "#" + getName()`（截断 200） |
| `request_method` / `oper_url` / `oper_ip` | `RequestContextHolder` 当前请求（无请求时置 `-`） |
| `oper_name` | `TenantContext.username()` |
| `dept_name` | 登录时写入会话的 `deptName` 快照（避免每次查库） |
| `oper_param` / `json_result` | Jackson 序列化 + 脱敏 + 截断 2000 |
| `status` / `error_msg` | 是否有异常；`error_msg` = 错误码 + 摘要（截断 2000） |
| `cost_time` | `System.nanoTime()` 差值 / 1e6 |
| `oper_time` | `LocalDateTime.now()` |

### 11.3 入参摘要脱敏规则（定死）

| 规则 | 内容 |
|---|---|
| 全局黑名单（不区分大小写，字段名包含即命中） | `password`, `oldPassword`, `newPassword`, `confirmPassword`, `pwd`, `passwd`, `token`, `secret`, `accessToken`, `refreshToken`, `idCard`, `captchaCode` |
| 脱敏值 | `***`（字符串，非 null） |
| 实现 | 把参数序列化为 Jackson `JsonNode` → 递归遍历 → 命中黑名单的字段 `set("***")` → 再序列化 |
| 非 JSON 参数 | 文件/流类型参数只记类型名，不记内容 |
| 截断 | 序列化后 `substring(0, 2000)`（**按字符**截断，AC-33-3 断言长度=2000） |
| 出参 | 同样规则（`saveResult=true` 时） |
| 禁止 | 记录 `HttpServletRequest`/`HttpServletResponse`/`MultipartFile` 的原始对象 |

### 11.4 异步落库与失败隔离

| 项 | 设计 |
|---|---|
| 线程池 | `mtLogExecutor`（core 2 / max 2 / queue 1000 / `DiscardOldestPolicy`） |
| 上下文 | `TenantAwareTaskDecorator` 携带 `TenantContext` 快照 |
| 事务 | 独立事务（`@Transactional(propagation = REQUIRES_NEW)`，不在业务事务内） |
| 失败 | `catch (Throwable)` → ERROR 日志（含 traceId、title、原始异常摘要），**不重试、不阻塞、不回滚业务**（F-51 规则 4） |
| 队列满 | `DiscardOldestPolicy` + WARN 日志（审计降级可接受；不采用 `CallerRuns` 以免阻塞业务线程） |
| 登录日志 | 同样异步（`AuditSink.saveLoginLogAsync`），失败仅 ERROR（AC-32-4） |
| 测试 | `@SpyBean AuditSink` 让 `saveOperLog` 抛异常 → 断言业务仍返回 200（AC-33-4 变体） |

### 11.5 安全事件日志（PRD §10.4，非表存储）

以下 3 类事件写 **WARN 级服务端日志**（不建表，本期不要求入库）：

| 事件 | 内容 |
|---|---|
| `X-Tenant-Id` 与会话不一致 | `traceId`、会话 `currentTenantId`、请求头值、请求路径 |
| `A0302` 跨租户越权 | `traceId`、会话租户、请求路径、目标数据 ID、错误码 |
| `A0220` 请求体非法 `tenantId` | `traceId`、会话租户、请求体中的 `tenantId`、请求路径 |

> AC-27-6 要求"查询安全事件日志存在 1 条记录"——以服务端日志文件为证据（G4 用例从日志文件断言），不入库。若 Lead 要求入库，需新增表（超出当前 10 表约束），列为 §15 待裁决。

---

## 12. C-01~C-04 结论

### 12.1 C-01：新增租户时菜单副本的 `menu_id` 策略

**结论：数据库自增新 ID（`AUTO_INCREMENT`），模板用显式固定 ID（1000–1913），自增起点设为 10000。**

| 项 | 决策 |
|---|---|
| 模板菜单 | `tenant_id=0`，`menu_id` 显式取 1000–1913（seed 脚本固定），便于文档/测试引用（AC-F36-1 断言"4 个根节点 1000/1700/1800/1900"） |
| 租户副本 | `menu_id` 由 `AUTO_INCREMENT` 生成（起点 10000，seed 脚本末尾 `ALTER TABLE sys_menu AUTO_INCREMENT = 10000`），**不复用模板 ID**，避免跨租户 ID 冲突与"租户 A 的 menu_id 与租户 B 相同"的困惑 |
| `perms` | 原样复制（permission-model §1.2 规则 3） |
| `parent_id` 映射 | 复制算法：① 查出模板菜单（`tenant_id=0, del_flag='0'`）按 `parent_id` 深度排序（根在前）；② 逐条 INSERT（`parent_id` 暂置 0），得到 `Map<oldMenuId, newMenuId>`；③ 第二遍 `UPDATE sys_menu SET parent_id = map[old_parent_id]`；④ 复制模板角色 → 新角色，再按 `map` 转换 `sys_role_menu.menu_id` 写入 |
| 事务 | 整个开通流程在**同一事务**（T-06），失败整体回滚（AC-02-5） |
| 幂等 | 不需要幂等（新建租户只执行一次）；若重试，`tenant_code` 唯一索引会拦住 |
| 模板升级同步存量租户 | **本期不做**。理由：① PRD 未定义该需求（F-02 只要求创建时复制）；② 自动同步会覆盖租户管理员对副本的定制（permission-model §1.2 规则 3 允许租户改自己的副本）；③ 无版本化菜单模板表（不新增表）。**处置**：平台上下文修改模板只影响**未来**新租户；存量租户需要新功能时由租户管理员在本租户内手工新增菜单（F-37）。该结论列入 §15 待 Lead 确认（D-G2-03） |

**为什么不用雪花 ID**：`menu_id` 是 `bigint` 自增主键，雪花 ID 会破坏"主键自增"的字典约定（data-dictionary §1.1），且需要额外配置 workerId（多实例部署隐患）。自增 + 分段起点（模板 <10000，副本 ≥10000）已完全解决冲突。

### 12.2 C-02：逻辑删除与唯一索引冲突

**结论：`del_flag` 参与唯一索引；逻辑删除时统一改写唯一业务列（后缀策略）；关联表唯一索引必须含 `del_flag`；关联表采用"复活式写入"。**

#### 规则 1：唯一索引一律含 `del_flag`（`sys_tenant`、`sys_menu` 除外）

| 表 | 唯一索引 | 是否含 `del_flag` | 说明 |
|---|---|---|---|
| `sys_user` | `uk_tenant_username (tenant_id, username, del_flag)` | ✅ | 字典原样 |
| `sys_role` | `uk_tenant_role_key (tenant_id, role_key, del_flag)`、`uk_tenant_role_name (tenant_id, role_name, del_flag)` | ✅ | 字典原样 |
| `sys_dept` | `uk_tenant_parent_name (tenant_id, parent_id, dept_name, del_flag)` | ✅ | 字典原样 |
| `sys_user_role` / `sys_role_menu` / `sys_role_dept` | `uk_... (tenant_id, ..., del_flag)` | ✅ | **相对字典的偏差**：字典 §7~§9 未列 `del_flag`；但字典 §1.3 要求关联表含 `del_flag`，且 F-26/F-33 的"逻辑删除旧关联 + 新增"与 AC-19-1 的 `del_flag=2` 断言都要求它存在。**不含 `del_flag` 会导致"先删后插"必然唯一键冲突**，故必须含。见 §15 D-G2-01 |
| `sys_menu` | `uk_tenant_parent_name (tenant_id, parent_id, menu_name)` | ❌ | 字典 §5 明确不含 → 必须靠"删除时改写 `menu_name`" |
| `sys_tenant` | `uk_tenant_code (tenant_code)`、`uk_tenant_name (tenant_name)` | ❌ | 无 `tenant_id` 列，字典 §2 明确 |
| `demo_product` | `uk_tenant_product_code (tenant_id, product_code, del_flag)` | ✅ | 字典 §12.5 原样 |

#### 规则 2：删除时改写唯一业务列（统一后缀算法）

```java
// framework: LogicalDeleteHelper
public static String deletedValue(String original, long pk, int maxLen) {
    String suffix = "_d" + String.format("%07d", pk);      // 长度 9
    int keep = Math.max(1, maxLen - suffix.length());       // 保证总长 ≤ 列宽
    String head = original.length() > keep ? original.substring(0, keep) : original;
    return head + suffix;
}
```

| 表 | 改写列 | 列宽 | 后缀后最大长度 | 冲突可能性 |
|---|---|---|---|---|
| `sys_user` | `username` | 30 | 30 | 0（`user_id` 全局唯一 → 后缀唯一） |
| `sys_role` | `role_key`(100) / `role_name`(30) | 100 / 30 | 100 / 30 | 0（`role_id` 唯一） |
| `sys_dept` | `dept_name` | 30 | 30 | 0（`dept_id` 唯一） |
| `sys_menu` | `menu_name` | 50 | 50 | 0（`menu_id` 唯一） |
| `sys_tenant` | `tenant_code`(20) / `tenant_name`(60) | 20 / 60 | 20 / 60 | 0（`tenant_id` 唯一） |
| `demo_product` | `product_code` | 30 | 30 | 0 |

**为什么"始终改写"而不是"仅第二次删除时改写"**：始终改写是**确定性**的（无竞态、无重试、无 `SELECT` 判断），且代码路径唯一（易测）。代价是已删除行的业务列不可读——但已删除数据本就不在业务查询范围内，审计信息保留在 `sys_oper_log`（含删除前快照）。

**副作用与处置**：
- `sys_user.username` 被改写后，登录查询（`del_flag='0'`）不受影响；
- 若未来做"按用户名查历史"（本期无此需求）需查 `sys_oper_log`；
- 后缀含下划线、数字、字母，符合字典的 `username` 格式 `^[A-Za-z0-9_]{3,30}$`（仅 `_d0000123` 部分，原值截断后仍合法）；
- `dept_name`/`role_name` 等中文列，后缀为 ASCII，`varchar(30)` 按**字符**计（MySQL 8 `utf8mb4` 的 `varchar(30)` = 30 字符），`substring` 按字符截断，安全。

#### 规则 3：关联表"复活式写入"（替代"先删后插"）

F-26/F-33 要求"全量覆盖：先删后插"。在 `del_flag` 参与唯一索引后，直接 `UPDATE del_flag=2` + `INSERT` 会在"授权→撤销→再授权→再撤销"的第二轮产生唯一键冲突（`(t,u,r,2)` 已存在）。因此统一为：

```java
// 对每个目标键 (tenant_id, role_id, menu_id)：
// 1) UPDATE sys_role_menu SET del_flag='0', update_by=?, update_time=? 
//    WHERE tenant_id=? AND role_id=? AND menu_id=? AND del_flag='2'   → 影响行数 1 表示"复活"
// 2) 影响行数 0 → INSERT ... VALUES (..., '0')
// 3) 不在目标集合中的现有 del_flag='0' 行 → UPDATE SET del_flag='2'
```

- 结果：任何时刻 `del_flag='0'` 的行集合 = 请求提交的集合（AC-17-1 断言 `del_flag=0` 行数=2 ✅）；
- 角色删除后，`sys_user_role`/`sys_role_menu`/`sys_role_dept` 对应行 `del_flag=2`（AC-19-1 ✅）；
- 行数不膨胀（每个键最多 2 行：1 条 `0`、1 条 `2`）；
- 唯一索引 `(tenant_id, user_id, role_id, del_flag)` 下永不冲突。

#### 规则 4：应用层唯一性校验（不依赖数据库）

| 校验 | 实现 | 错误码 |
|---|---|---|
| `sys_user.username` 租户内唯一 | `SELECT count(*) WHERE tenant_id=? AND username=? AND del_flag='0'` | `A0201` |
| `sys_role.role_key` / `role_name` 租户内唯一 | 同上 | `A0201` |
| `sys_dept.dept_name` 同父级唯一 | `WHERE tenant_id=? AND parent_id=? AND dept_name=? AND del_flag='0'` | `A0201` |
| `sys_menu.menu_name` 同父级唯一 | 同上（**无 `del_flag` 条件**，因索引不含） | `A0201` |
| `sys_menu.perms` 租户内唯一 | `WHERE tenant_id=? AND perms=? AND del_flag='0'`（**无唯一索引，纯应用层校验**，字典 §5 明确 `A0201`） | `A0201` |
| `sys_tenant.tenant_code` / `tenant_name` 全局唯一 | 唯一索引 + 应用层预校验 | `A0201` |

**并发兜底**：应用层校验后仍有并发窗口 → 依赖数据库唯一索引；`DuplicateKeyException` 统一转 `A0201`（G-10）。`perms` 无索引，并发窗口内可能出现重复 `perms`——**接受**（P2 风险，`perms` 重复不影响鉴权语义，只影响菜单反查），并在 G4 用例中记录该已知限制。

### 12.3 C-03：`data_scope=5`（仅本人）判定字段的可配置性

**结论：`@DataScope(userColumn = "create_by")` 显式声明，可配置；默认 `create_by`；表无该列时该查询不支持 `5` 类，且必须显式声明为不支持（启动期 fail-fast）。**

| 场景 | 行为 |
|---|---|
| Mapper 方法标 `@DataScope`（默认 `userColumn="create_by"`） | 支持全部 5 类 |
| 业务表无 `create_by`，方法标 `@DataScope(userColumn="creator")`（表有 `creator` 列） | 支持 5 类，用 `creator` 判定 |
| 业务表无任何"创建人"列 | 方法**不得**标 `@DataScope`（则该查询只做租户隔离）；若标了 → 启动期列校验失败（V-3）→ 启动失败，错误信息列出 msId 与缺失列 |
| 表有 `create_by` 但业务语义不是"创建人" | 允许用 `userColumn` 指向正确列；若确无合适列，同上"不标注解" |
| `data_scope=4` 需要 `deptColumn` | 无 `dept_id` 的表（如纯用户表之外的业务表）可用 `@DataScope(deptColumn="org_id")`；无任何部门维度列 → 该类表不支持 `2/3/4`，只能 `1/5`。**规则**：`deptColumn` 为空字符串 `""` 表示"本表不支持部门维度"——此时若用户合并结果含部门维度条件 → 该查询**必须**退化为"仅 `create_by` 条件"还是"空集"？**决策**：退化为 `1=2`（宁可少看，不可多看），并 WARN 日志记录（`msId` + `tenantId` + `userId`） |

**运行期兜底（AC-F43-2）**：若启动期校验被绕过（例如运行期改表），首次调用时 SQL 报 `BadSqlGrammarException`（列不存在）→ `GlobalExceptionHandler` 转 `A0100`，ERROR 日志含缺失列名。**绝不静默忽略过滤条件**（否则等于"看起来过滤了其实没过滤"，安全等级最高缺陷）。

### 12.4 C-04：权限缓存失效机制

见 §8。一句话结论：**版本号 + 缓存键含版本（`mt:perm:{t}:{u}:v{ver}`），变更即 `INCR mt:perm:ver:{t}:{u}`，在事务 `afterCommit` 执行，实测生效延迟 < 1 秒，满足 ≤5 秒；旧键由 TTL 300s 自然回收，无需 `SCAN` 删键、无需 pub/sub。**

---

## 13. 单测策略（N-11：核心模块行覆盖 ≥60%）

### 13.1 分层策略

| 层 | 测试方式 | 依赖 | 覆盖目标 |
|---|---|---|---|
| 纯算法/工具 | **JUnit5 + AssertJ**（无 Spring） | 无 | `DataScopeService` 合并、`LogicalDeleteHelper`、`SensitiveMasker`、`TenantIdGuardAdvice`、`RwRoutingDataSource` 路由键 |
| Mapper / SQL | **MySQL 集成测试**（`@SpringBootTest` + `@ActiveProfiles("mysql")`） | 本机 MySQL `mtrbac`（+ `mtrbac_demo`/`mtrbac_slave`），测试内造数（**不用 H2**） | 租户拦截器注入、数据权限 SQL、分页、唯一索引、逻辑删除 |
| Service | **MySQL 集成测试**（`@SpringBootTest` + `@Transactional` 回滚） | MySQL + `InMemorySessionStore` | 事务边界、先查后写、状态机 |
| Controller | **MockMvc 全链路**（`@SpringBootTest` + `@AutoConfigureMockMvc`） | MySQL + `InMemorySessionStore` | 鉴权链、错误码、响应结构、越权 |
| 外部依赖 | **Mockito** | — | `SessionStore`、`PermissionDataProvider`、`RedisTemplate` |

### 13.2 测试基础设施

| 组件 | 说明 |
|---|---|
| 测试数据库 | **真实 MySQL（不用 H2）**：`mtrbac`（系统库）/ `mtrbac_demo`（模块库）/ `mtrbac_slave`（读写分离测试从库，同实例独立库）；初始化脚本 `db/init.sql`；测试类统一 `@ActiveProfiles("mysql")` |
| `src/test/resources/application-mysql.yml` | 测试覆盖：`mt.cache.store=memory`、`mt.session.store=memory`（不依赖 Redis）；MySQL 连接沿用 `application-mysql.yml` |
| `InMemorySessionStore` | `@Profile("test")` 替代 `RedisSessionStore`；**不引入 embedded-redis**（本地仓库未验证） |
| `SqlCaptureInterceptor` | 测试作用域 MyBatis 插件（`@Intercepts(StatementHandler.prepare)`）→ 捕获**最终** SQL 到 ThreadLocal，供断言 |
| `TestAuthHelper` | 便捷构造会话：`loginAs(tenantId, userId, permCodes...)` → 返回 `Authorization` 头值 |
| `BaseIntegrationTest` | 统一 `@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")` + `@Sql` + `MockMvc` + `ObjectMapper` |

### 13.3 具体测试类清单与断言点

**framework 模块（纯单测，无 Spring）**

| 测试类 | 断言点 |
|---|---|
| `TenantContextTest` | set/get/clear；`runAs` 嵌套恢复；`requireTenantId` 空上下文抛异常；子线程不可见（非 Inheritable） |
| `TenantAwareTaskDecoratorTest` | 提交线程 `tenantId=1` → 子线程读到 1；子线程结束后 `TenantContext.get()==null`；两个任务交替（1/2）不串租户 |
| `DataScopeServiceTest` | ① 单角色 1/2/3/4/5 各生成正确 `DataScopeRule`；② 多角色并集（AC-26-1：`{1002,1004}`）；③ 含 `1` 短路（AC-26-2）；④ 停用角色不参与（AC-26-3）；⑤ 无角色 → `isEmpty()==true`（AC-26-4） |
| `DataScopeRuleSqlTest` | `all` → 不注入；`deptIds+self` → `(dept_id IN (...) OR create_by = ?)`；仅 dept；仅 self；空 → `1 = 2` |
| `LogicalDeleteHelperTest` | 后缀长度 ≤ 列宽；`user_id=123` → `xxx_d0000123`；超长原值被截断；两次删除不同 pk 产生不同值 |
| `SensitiveMaskerTest` | `password`/`newPassword`/`confirmPassword`/`token` → `***`；大小写不敏感；嵌套对象递归；截断到 2000 字符（AC-33-3） |
| `RwRoutingDataSourceTest` | 事务激活 → `MASTER`（mock `TransactionSynchronizationManager`）；`forceMaster` → `MASTER`；`enabled=false` → `MASTER`；无写标记 → `SLAVE`；有写标记 → `MASTER` |
| `ErrorCodeTest` | 枚举数量 = 26（含 `00000`）；每个码的 HTTP 状态与 PRD §12 一致；文案模板与 PRD 逐字一致 |
| `TenantIdGuardAdviceTest` | body 无 `tenantId` → 放行；等于当前租户 → 移除键并放行；不等 → `A0220` |

**system 模块（MySQL 集成）**

| 测试类 | 断言点 |
|---|---|
| `TenantLineInterceptorIT` | ① `selectPage` 生成的 SQL 含 `tenant_id = 1`；② 插入未设 `tenant_id` 的实体 → DB 中 `tenant_id=1`；③ `update` 语句含 `tenant_id = 1`；④ 查 `sys_tenant` 无 `tenant_id` 条件（忽略表）；⑤ `@IgnoreTenant` 方法无该条件 |
| `DataPermissionInterceptorIT` | ① 标 `@DataScope` 的查询：SQL 含 `dept_id IN` 且 `tenant_id` 在其之前（AC-F43-1）；② 未标注解的查询不含 `dept_id`；③ 无角色 → SQL 含 `1 = 2`；④ `scope=1` → 不含 `dept_id`；⑤ 非目标表（JOIN 的 `sys_dept`）未被注入 |
| `DataPermissionOrderTest` | 最终 SQL 中 `tenant_id` 出现在 `dept_id` 之前且以 `AND` 连接（§5.1） |
| `PaginationIT` | `total` 与 `list.size()` 一致（COUNT 不被后续条件影响）；`pageSize=101` → `A0210`；`pageNum=0` → `A0210` |
| `CrossTenantAccessIT` | **核心**：A 会话访问 B 的 `userId`/`roleId`/`menuId`/`deptId`/`productId` → 全部 `403 A0302`，且响应 body 不含对方任何业务字段（AC-27-1/27-2） |
| `TenantIsolationIT` | A/B 各造数 → A 的列表只含 A（AC-35-3、AC-32-3）；`demo_product` 同样（F-63） |
| `LoginFlowIT` | 验证码错误 `A0234`；租户不存在 `A0233`；密码错 `A0233` + 计数 +1；5 次后 `A0235`；锁定期间密码正确也 `A0235`；成功清零；租户停用 `A0303`；账号停用 `A0236` |
| `SessionLifecycleIT` | 登录建会话；续期 TTL 重置；登出幂等；同 sid 再请求 `A0230`；强制下线 → `A0232`；超并发淘汰最早 → `A0232`；停用用户 → 会话全删 + `A0236`；改密 → 其它会话删除、当前保留 |
| `TenantSuspendIT` | 停用租户后会话键**仍存在**（AC-28-1）；业务请求 `403 A0303`（AC-28-2）；登出成功（AC-28-4）；重新启用后原会话恢复（AC-28-5）；平台管理员不受影响（AC-28-6） |
| `PermissionCacheIT` | 改角色授权 → `INCR` 版本（断言 Redis 键值 +1）；下次请求 `/auth/perms` 立即反映（AC-17-3/17-4）；删除角色 → 绑定用户权限立即回收（AC-19-2） |
| `PermissionComputeIT` | 多角色权限去重并集；停用角色不贡献；`super_admin` 返回 45 个码（AC-23-4）；`/auth/perms` 长度=8 的场景（AC-23-2） |
| `RouterApiIT` | 只返回 M/C（无 F，AC-23-1）；`visible=1` 仍下发（AC-23-5）；无授权 → `data=[]`（AC-23-3）；切换租户后重新计算 |
| `TenantProvisionIT` | 新增租户 → `sys_menu` +**63** 且 `tenant_id=新ID`；`sys_role` +3；`sys_role_menu` 行数 = **55+4+6=65**（AC-02-1）；菜单副本 `menu_id ≥ 10000` 且 `perms` 与模板一致；模拟复制异常 → 整体回滚（AC-02-5） |
| `LogicalDeleteIT` | 删除用户后 `username` 带 `_d` 后缀；重建同名用户成功；再次删除成功（三轮不冲突） |
| `AssociationReviveIT` | 授权 → 撤销 → 再授权 → 再撤销，四轮无唯一键冲突；每轮 `del_flag=0` 行数正确 |
| `TableStructureVerifierTest` | 正常 schema 启动成功；删 `tenant_id` → 启动失败且消息含表名（AC-35-2）；唯一索引首列非 `tenant_id` → 启动失败 |
| `DictApiIT`（P2） | 字典 CRUD + 下拉查询；租户隔离 |

**admin 模块（冒烟级）**

| 测试类 | 断言点 |
|---|---|
| `ApplicationStartupTest` | `@SpringBootTest` 上下文加载成功（含表结构校验通过） |
| `OpenApiIT` | `/v3/api-docs` 200 且含 5 个分组；`/swagger-ui/index.html` 200（AC-F59-1） |
| `ResponseContractIT` | 任意成功响应含 4 字段且 `code="00000"`（AC-F57-1）；分页含 4 字段（AC-F57-2） |
| `ErrorContractIT` | 未捕获异常 → `500 A0100` 且不含堆栈（AC-F58-1）；唯一冲突 → `409 A0201` 且不含 SQL（AC-F58-2） |

### 13.4 跨租户越权用例怎么写（模板）

```java
class CrossTenantAccessIT extends BaseIntegrationTest {
    @Test void a_tenant_cannot_read_b_tenant_user() throws Exception {
        // Given：租户 1 的 a_admin 会话；租户 2 的 b_admin（userId=201）
        String auth = testAuthHelper.loginAs(1L, 10L, "system:user:query");
        // When
        mockMvc.perform(get("/api/system/user/201").header("Authorization", "Bearer ".replace("Bearer","Session") + " " + auth))
        // Then：状态码 + 业务码 + 无数据泄漏
               .andExpect(status().isForbidden())
               .andExpect(jsonPath("$.code").value("A0302"))
               .andExpect(jsonPath("$.msg").value("无权访问其他租户的数据"))
               .andExpect(jsonPath("$.data").doesNotExist())
               .andExpect(jsonPath("$.username").doesNotExist())
               .andExpect(jsonPath("$.nickname").doesNotExist());
    }
}
```

**必测的越权矩阵（每个资源 × 读/写/删）**：`sys_user`、`sys_role`、`sys_menu`、`sys_dept`、`sys_tenant`、`demo_product`，以及"请求体/参数里塞他租户 ID"的场景（`roleIds`、`deptIds`、`menuIds`、`parentId`、`tenantId`）。

### 13.5 数据权限 SQL 断言怎么验证

```java
@Test void scope3_injects_dept_condition() {
    String auth = testAuthHelper.loginAs(1L, 20L, "demo:product:list");   // a_mgr，dept=1004，scope=3
    mockMvc.perform(get("/api/demo/product/page").header("Authorization", auth))
           .andExpect(status().isOk());
    String sql = SqlCapture.INSTANCE.last();
    assertThat(sql).contains("tenant_id = 1")           // 租户拦截器
                   .contains("dept_id = 1004");         // 数据权限
    assertThat(sql.indexOf("tenant_id")).isLessThan(sql.indexOf("dept_id"));  // 顺序
}
```

**双轨断言**：
1. **数据断言（主）**：造 A/B 数据，断言返回集合内容——不受 SQL 写法变化影响，最稳；
2. **SQL 断言（辅）**：`SqlCaptureInterceptor` 捕获最终 SQL 文本，断言包含关键条件与顺序——满足 AC-F43-1 的"SQL 日志中的 WHERE 子句同时包含"要求。

---

## 14. 配置项清单（G3 直接落地到 `application.yml`）

```yaml
server:
  port: 8090

mt:
  datasource:
    rw:
      enabled: false              # profile: rw / full 时 true
      lag-tolerance-ms: 0         # 可选：写后读走主库的时间窗（默认关）
    demo:
      enabled: false              # profile: full 时 true
    system:
      master: { url: ..., username: ..., password: ..., hikari: {...} }
      slave:  { url: ..., username: ..., password: ..., hikari: {...} }
  security:
    table-verify:
      table-prefixes: sys_,demo_,biz_
      required-tables: sys_tenant,sys_user,sys_role,sys_menu,sys_dept,sys_user_role,sys_role_menu,sys_role_dept,sys_login_log,sys_oper_log,demo_product
    block-attack-enabled: false
  session:
    header-name: Authorization
    header-prefix: "Session "
    cookie-name: MT_SID
    killed-tombstone-seconds: 300
  internal:
    secret: ${MT_INTERNAL_SECRET:change-me-in-prod}
    timestamp-skew-seconds: 300
  web:
    cors:
      allowed-origin-patterns: ["http://localhost:5173"]
      allow-credentials: true
  log:
    param-max-length: 2000
    async-queue-capacity: 1000
```

**三份 profile（F-60）**：
- `shared`（默认）：`rw.enabled=false`、`demo.enabled=false` → 单库共享；
- `rw`：`rw.enabled=true`、`demo.enabled=false` → 共享 + 读写分离；
- `full`：`rw.enabled=true`、`demo.enabled=true` → 三者组合。

---

## 15. 待 Lead 裁决项（本阶段发现的需求矛盾/缺口，未自行修改需求文档）

| 编号 | 事项 | 矛盾/缺口 | 我的落地建议 | 若裁决不同，影响 |
|---|---|---|---|---|
| **D-G2-01** | 关联表是否含 `del_flag` | `data-dictionary.md` §1.3 要求"所有业务表（含关联表）必须含 5 个审计字段"，但 §7/§8/§9 的字段表**未列** `del_flag`；同时 `user-stories.md` AC-17-1 断言"`sys_user_role` 中 `del_flag=0` 行数为 2"、AC-19-1 断言"`del_flag=2`"。**不含 `del_flag` 则 F-26/F-33 的"先删后插"必然唯一键冲突** | **含 `del_flag`**（按 §1.3 + AC 断言），关联表唯一索引改为 `(tenant_id, ..., del_flag)`，并采用"复活式写入"（§12.2 规则 3） | 若改为"关联表物理删除、无 `del_flag`"，需同步修改 AC-17-1/AC-19-1 的 DB 断言，并删除 `sys_user_role`/`sys_role_menu`/`sys_role_dept` 的 `del_flag` 列 |
| **D-G2-02** | F-06 租户级参数**无存储载体** | `data-dictionary.md` 的 11 张表里没有任何"租户参数"表；`sys_tenant.ext_json` 明确"本期仅存储，**不参与任何业务判定**"，但 F-06 的参数（会话时长、锁定阈值）必须参与判定 | **复用 `sys_tenant.ext_json`**，约定其结构为 `{"config":{"session.timeout.seconds":"600",...}}`，仅 `config` 子键参与业务；不改表数（守 10 表约束） | 若裁决为"新增 `sys_tenant_config` 表"，需改 DDL（+1 表）、改 F-62 必查清单、改 `data-dictionary.md` |
| **D-G2-03** | 菜单模板升级如何同步存量租户（C-01 后半问） | PRD 未定义该需求；`data-dictionary.md` §12.4 只定义"创建时复制" | **本期不做自动同步**（模板只影响未来新租户；存量租户由租户管理员手工维护副本） | 若要求同步，需新增"菜单模板版本"字段/表 + 同步工具，工作量 +2 人日，且会覆盖租户定制 |
| **D-G2-04** | F-64 数据字典（P2）无表结构 | PRD F-64 要求维护"字典类型 + 字典项"，但 `data-dictionary.md` 的 11 张表中**没有字典表**；本次 DDL 任务约束为"10 张 `sys_` 表 + `demo_product`" | **DDL 严格保持 10 张 `sys_` 表**；F-64 的接口契约先定（见 `api-contract.md` §9），**表结构待裁决**。建议新增 2 张表：`sys_dict_type(dict_type_id, tenant_id, dict_type, dict_name, status, remark, 5 审计字段)`、`sys_dict_data(dict_data_id, tenant_id, dict_type, dict_label, dict_value, sort, status, 5 审计字段)`，唯一索引 `uk_tenant_dict_type (tenant_id, dict_type, del_flag)`、`uk_tenant_dict_value (tenant_id, dict_type, dict_value, del_flag)` | 若不补表，F-64 只能降级为"不交付"（与 PRD P2"本期交付"冲突）；若补表，DDL 变 12 张 `sys_` 表 |
| **D-G2-05** | 在线会话列表的 `sessionId` 脱敏 vs 强制下线需要完整 ID | AC-F13-1 要求列表展示脱敏 `sessionId`（前 8 位 + `****`）；F-14 要求按 `sessionId` 强制下线 | 列表返回 `sessionId`（脱敏，展示）+ `sessionKey`（完整，仅当当前用户有 `monitor:session:forceLogout` 时非空）；前端用 `sessionKey` 下线、不渲染 | 若不允许返回完整 ID，则需改为"按 `(username, loginTime)` 定位会话"，实现复杂且可能误伤 |
| **D-G2-06** | 安全事件是否需要入库 | AC-27-6 要求"查询安全事件日志存在 1 条记录，含请求路径、会话 tenantId、目标数据 ID、错误码" | 本期写 **WARN 服务端日志**（不入库），G4 从日志文件断言；不新增表 | 若要求入库，需新增 `sys_security_event` 表（+1 表），与 10 表约束冲突 |
| **D-G2-07** | `sys_tenant` 唯一索引是否需要 `del_flag` | `data-dictionary.md` §2 只给 `uk_tenant_code (tenant_code)`、`uk_tenant_name`（"建议"），均不含 `del_flag`；而 F-05 逻辑删除后可能重建同编码租户 | 按字典原样（不含 `del_flag`）+ **删除时改写 `tenant_code`/`tenant_name`**（§12.2 规则 2），可满足"删除后重建同编码" | 若改为含 `del_flag`，字典需同步修改 |

---

## 16. 风险与未决项

| 编号 | 类型 | 描述 | 影响 | 应对 | 责任 |
|---|---|---|---|---|---|
| R-G2-01 | 架构 | 跨请求"写后立即读"在主从**异步复制**且延迟 > 0 时可能读到旧值（AC-29-1 若以两个 HTTP 请求验证） | 冒烟用例可能失败 | ① `RwContext` 请求级写标记已覆盖"同一请求"；② 提供 `mt.datasource.rw.lag-tolerance-ms`（默认 0，可设 1000）实现"写后 N 毫秒内读走主库"；③ G4 用例建议在同一事务内验证写后读 | dev/qa |
| R-G2-02 | 依赖 | `dynamic-datasource 4.3.1` 的 `DynamicRoutingDataSource.addDataSource(String, DataSource)` 公开方法签名需在 G3 首日确认 | 若不可用需改走 `DynamicDataSourceProvider` 路线 | G3 第一步用 IDE/`javap` 确认；两条路线功能等价（§4.3） | dev |
| R-G2-03 | 数据 | `sys_menu.perms` 无唯一索引（字典如此），并发下可能出现重复 `perms` | 菜单反查可能返回多条；不影响鉴权语义 | 应用层预校验 + 接受并发窗口；G4 记录已知限制 | dev/qa |
| R-G2-04 | 安全 | `@IgnoreTenant` 若被误用会关闭租户隔离 | 数据泄漏（最高等级） | 切面校验 `platformAdmin` + 调用栈白名单 + DEBUG 日志 + Code Review 强制检查 + 集成用例覆盖 | dev/qa |
| R-G2-05 | 性能 | 平台上下文在线会话列表需 `SCAN mt:sess:user:*` | 会话数大时慢 | 单次 `SCAN` 上限 1000 键 + `COUNT 100`；超限时提示"结果已截断"（G3 实现，接口加 `truncated` 字段） | dev |
| R-G2-06 | 环境 | MySQL/Redis 凭据未提供（环境基线 §6） | 阻塞 G4 冒烟，不阻塞 G2/G3 | G3 用真实 MySQL + `InMemorySessionStore` 自测（不用 H2）；G4 冒烟前需用户提供凭据或书面豁免 | lead |
| R-G2-07 | 数据 | 逻辑删除改写唯一列后，已删除数据的业务列不可读 | 影响"按名称查历史"（本期无此需求） | 审计信息保留在 `sys_oper_log`；如未来需要，改为"删除序号列"方案 | dev |
| R-G2-08 | 兼容 | `jsqlparser` 由 MP 传递（5.4），若未来 MP 升级，自研 `MultiDataPermissionHandler` 的 `Expression` 拼接逻辑需复核 | 升级成本 | 锁定 3.5.19；升级时先跑 `DataPermissionInterceptorIT` | dev |
| R-G2-09 | 未决 | 4 类未决：D-G2-01~D-G2-07（§15） | 影响 DDL 表数、AC 断言 | Lead 裁决后一次性更新 `db-schema.sql` / `api-contract.md` / `data-dictionary.md` | lead |

---

## 17. 变更记录

| 版本 | 日期 | 变更 | 变更人 |
|---|---|---|---|
| v1.0 | 2026-12-09 | G2 首次产出：工程结构、依赖基线（含 `mybatis-plus-jsqlparser:3.5.12` 确认）、租户上下文、多数据源双层路由、拦截器顺序、数据权限、会话、权限版本缓存、表结构校验、响应异常、审计、单测策略、C-01~C-04 结论、7 项待裁决 | dev |
| v1.2 | 2026-12-16 | §1.5 升级验证收齐：`mvn -o -B verify` 全绿；IT/契约/seed-data v1.2 与 `db/init.sql`（63/60/128）对齐 | dev |
| v1.1 | 2026-12-16 | **依赖基线升级：Spring Boot 3.4.4 → 4.2.0**（Spring Framework 7.1.0 / Jackson 3.1.8）；配套升级 MyBatis-Plus 3.5.12 → 3.5.19（`mybatis-plus-spring-boot4-starter`、jsqlparser 5.4、mybatis-spring 4.1.0）、dynamic-datasource 4.3.1 → 4.6.0（boot4 starter）、springdoc 2.8.9 → 3.3.0、mysql-connector-j 8.4.0 → 26.10.0、spring-security-crypto 6.4.4 → 7.2.0、JUnit 5.12.2 → 6.1.3；`spring-boot-starter-aop` → `spring-boot-starter-aspectj`、`spring-boot-starter-web` → `spring-boot-starter-webmvc`、新增 `spring-boot-starter-webmvc-test`；缺失 artifact 从 Maven 镜像联网拉取补齐；新增 §1.5「Spring Boot 4.2.0 升级适配」与升级后验证结论 | dev |
