# 部署说明（运维用）

> 文档编号：`mtrbac-deploy-v1.0` ｜ 阶段：G3 交付 → G5 发布准备 ｜ 日期：2026-12-09
> 面向对象：**运维 / 部署执行人**。开发细节见 `docs/03-dev/dev-log.md`，接口契约见 `docs/02-design/api-contract.md`。
> 产物：`mt-server/mt-admin/target/mt-admin-1.0.0.jar`（Spring Boot 可执行 fat jar，**无需外置 Tomcat**）。
> 构建：在 `mt-server/` 目录执行 `mvn -o -B clean package`（见 `dev-log.md` §5）。

---

## 1. 启动命令

统一前提：**运行环境**为 `dev` / `test` / `prod`（不表示是否读写分离）。可在 **Maven 打包** 时写入 jar 默认值，或在 **启动** 时用 `MT_PROFILE` / `SPRING_PROFILES_ACTIVE` 覆盖。

**打包时选定环境**（写入 `application.yml` 的 `${MT_PROFILE:…}` 默认值）：

```bash
cd mt-server
mvn -o -B clean package -Pprod          # 生产包，默认 prod
mvn -o -B clean package -Ptest          # 测试包，默认 test
mvn -o -B clean package -Pdev           # 开发包（与不写 -P 相同，dev 为 activeByDefault）
```

查看产物：`jar xf mt-admin/target/mt-admin-1.0.0.jar BOOT-INF/classes/application.yml` → 应见 `active: ${MT_PROFILE:prod}` 等。

**启动横幅**：每次启动都会打印一段固定横幅：

```
============================================================
 Active profiles: [prod]
 Datasource URL : jdbc:mysql://<host>:3306/mtrbac?...&password=***
============================================================
```

```bash
# 生产（单库或主从：主从时在环境变量中额外注入 slave 数据源，见下表）
MT_PROFILE=prod \
MT_MYSQL_URL='jdbc:mysql://<db-host>:3306/mtrbac?...' \
MT_MYSQL_USER='<user>' MT_MYSQL_PASSWORD='<password>' \
MT_DEMO_URL='jdbc:mysql://<db-host>:3306/mtrbac_demo?...' \
MT_REDIS_HOST='<redis-host>' MT_REDIS_PASSWORD='<password>' MT_REDIS_DATABASE=5 \
MT_SWAGGER_ENABLED=false \
java -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar mt-admin-1.0.0.jar

# 生产启用读写分离（不配 slave 则仅主库）：示例环境变量
# SPRING_DATASOURCE_DYNAMIC_DATASOURCE_SLAVE_URL=jdbc:mysql://<slave-host>:3306/mtrbac?...
# SPRING_DATASOURCE_DYNAMIC_DATASOURCE_SLAVE_USERNAME=<user>
# SPRING_DATASOURCE_DYNAMIC_DATASOURCE_SLAVE_PASSWORD=<password>
# SPRING_DATASOURCE_DYNAMIC_DATASOURCE_SLAVE_DRIVER_CLASS_NAME=com.mysql.cj.jdbc.Driver
```

> **DEP-8 语义**：`StartupBannerListener` 在 **active profiles 为空** 时拒绝启动；生产发布必须在检查单写明 `MT_PROFILE` 并核对启动横幅里的 `Active profiles` 与 `Datasource URL`。

**必需环境变量**

| 变量 | 何时必需 | 说明 |
|---|---|---|
| `MT_PROFILE` | 生产**必设** | `dev` / `test` / `prod`（运行环境；DEP-8） |
| `MT_MYSQL_URL` / `MT_MYSQL_USER` / `MT_MYSQL_PASSWORD` | `prod` 等 | `application-prod.yml`；`MT_DB_URL`/`MT_DB_USER` 仍可读（兼容旧脚本） |
| `MT_DEMO_URL` | 使用 demo 模块时 | 模块库 `mtrbac_demo`；不配 demo 数据源则不要设 |
| `MT_RW_ENABLED` | 需要读写分离时 | `true` 且已配 `slave` 数据源才装配主从路由；默认 `false` |
| `MT_SLAVE_URL` | `MT_RW_ENABLED=true` 时 | 从库 JDBC（`dev` yml 可有默认；`prod` 由运维注入） |
| `SPRING_DATASOURCE_DYNAMIC_DATASOURCE_SLAVE_*` | `prod` 可选写法 | 与 `MT_SLAVE_URL` 等效，用于 K8s 注入 |
| `MT_REDIS_HOST` / `MT_REDIS_PASSWORD` / `MT_REDIS_DATABASE` | 多实例部署 | 见 §5 |
| `MT_INTERNAL_SECRET` | **生产必须覆盖** | DEP-6 |
| `MT_SWAGGER_ENABLED` | 可选 | `false` 关闭 OpenAPI 文档与 UI（默认 `true`） |
| `MT_LOG_LEVEL` | 可选 | 默认 `DEBUG`；`mysql`/`rw`/`full` 下默认 `INFO` |

**注意**：`application-mysql.yml` 中 MySQL 密码含 `@`，YAML 已加引号（`password: "${MT_MYSQL_PASSWORD:...}"`）。
若自行改写配置，**密码必须保留外层引号**，否则 YAML 解析失败、启动即崩。

---

## 2. 部署硬约束清单（DEP-1 ~ DEP-8，发布前逐条核对）

| # | 配置项 | 必须值 | 不遵守的后果 |
|---|---|---|---|
| **DEP-1** | `spring.datasource.dynamic.strict` | **`true`** | 见 §3（单独说明，最危险） |
| **DEP-2** | `spring.datasource.dynamic.primary` | `master` | 未指定主库 → 启动期 `CannotFindDataSourceException` |
| **DEP-3** | `spring.sql.init.encoding`（若启用 SQL 初始化） | `UTF-8` | 按平台默认字符集读脚本 → 中文数据乱码入库 |
| **DEP-4** | `mt.cache.store` / `mt.session.store` | 多实例**必须** `redis` | 用 `memory` 时多实例会话与权限版本号不一致 |
| **DEP-5** | `spring.data.redis.database` | **独立索引**（本项目冒烟用 `5`），**禁止 `0`** | 与既有业务 key 混用，可能误删他人数据 |
| **DEP-6** | `mt.internal.secret` / `MT_INTERNAL_SECRET` | 生产覆盖为强随机值 | 内部调用签名可被伪造 |
| **DEP-7** | 后端端口 | `8090`（8080 被占用） | 端口冲突启动失败 |
| **DEP-8** | `MT_PROFILE` | 生产**必须显式设为 `dev`/`test`/`prod`** | `spring.profiles.active` 为空时进程拒绝启动 |

---

## 3. 为什么 `strict: true` 必须保留

> **`strict: false`（框架默认值）时，未配置的逻辑库键会静默回落到主库** ——
> 即"以为在模块独立库里写、实际写进了主库"，造成**跨库数据错位**且**没有任何报错**；
> 同时 F-47 的"模块库未配置 → `503 A0110`"语义失效（变成 200 正常返回）。

`strict: true` 让"访问未配置的逻辑库"**直接抛异常**，把静默错误变成显式失败。**不得为了"跑起来"改成 `false`。**

---

## 4. 数据库初始化顺序

> 三条脚本都**不自动执行**（`mysql`/`rw`/`full` 下 `spring.sql.init.mode: never`），必须由运维手工执行。

| 顺序 | 脚本 | 执行于哪个库 | 作用 | 是否必需 |
|---|---|---|---|---|
| 1 | `docs/02-design/db-schema.sql` | **`mtrbac`**（系统库） | 建 12 张 `sys_*` 表 + `demo_product` | **必需** |
| 2 | `docs/02-design/seed-data.sql` | **`mtrbac`** | 平台租户 + `admin` + 模板菜单/角色（**63** 菜单 / 4 角色 / **128** 模板授权） | **必需** |
| 3 | `docs/02-design/seed-test-data.sql` | **`mtrbac`** | 测试租户/部门/5 类数据范围账号 | 仅测试环境 |
| 4 | `docs/02-design/seed-test-data-demo.sql` | **`mtrbac_demo`**（模块独立库） | 6 行示例商品 | 仅测试环境（`full` profile） |

**模块独立库**（`mysql`/`full` profile 使用）：需另建 `mtrbac_demo` 库，并从 `db-schema.sql` 的
第 11 节取出 `demo_product` 建表语句在该库执行。

**`h2` profile 例外**：`classpath:db/schema-h2.sql` + `seed-h2.sql` 由 Spring 自动执行（`mode: always`），
仅用于离线演示，**不要用于任何真实环境**。

---

## 5. Redis 要求

| 项 | 要求 |
|---|---|
| 版本 | 5.0+（冒烟实测 5.0.14） |
| 密码 | 必填；`application-mysql.yml` 已参数化为 `MT_REDIS_PASSWORD` |
| **db 索引** | **必须独立**（如 `5`）；**禁止 `0`**（DEP-5） |
| 用途 | 会话、权限/数据范围版本号与缓存、验证码、登录失败计数、租户状态 |
| 键前缀 | 统一 `mt:*`（完整键规范见 `tech-spec §7.1`，含会话墓碑 `mt:sess:tomb:*`） |
| 不可用后果 | 鉴权链依赖 Redis → 不可用时**所有需登录接口失败**（`503 A0110`），属预期行为，不是降级场景 |

**上线前自检**：`redis-cli -h <host> -a <pwd> -n 5 DBSIZE` 应为 `0`（确认索引没被别的系统占用）。

---

## 6. 端口与路径

| 项 | 值 |
|---|---|
| HTTP 端口 | `8090`（DEP-7） |
| context-path | 无（接口自带 `/api` 前缀） |
| 健康检查 | `/actuator/health`、`/actuator/health/liveness`、`/actuator/health/readiness` |
| API 文档 | `/swagger-ui/index.html`、`/v3/api-docs`（可用 `MT_SWAGGER_ENABLED=false` 关闭） |
| H2 控制台 | `/h2-console`（**仅 `h2` profile**） |

**K8s 探针建议**

```yaml
livenessProbe:
  httpGet: { path: /actuator/health/liveness, port: 8090 }
  initialDelaySeconds: 30
readinessProbe:
  httpGet: { path: /actuator/health/readiness, port: 8090 }
  initialDelaySeconds: 20
```

`/actuator/health` 已包含 `db` 与 `redis` 健康指示器；`show-details: never`，只返回 `{"status":"UP"}`。
若某环境不接 Redis（如 `h2`），`application-h2.yml` 已关闭 Redis 指示器，避免探活误判。

---

## 7. 常见启动失败排查表

| 现象 | 可能原因 | 处置 |
|---|---|---|
| `CannotFindDataSourceException: dynamic-datasource can not find primary datasource` | 未配 `spring.datasource.dynamic.primary` / `master` 数据源块缺失（DEP-2） | 检查 `application-<profile>.yml` 的 `dynamic.primary: master` 与 `dynamic.datasource.master` |
| 启动失败，报 `未指定 profile，拒绝启动。请显式设置 MT_PROFILE=...` | 未设 `MT_PROFILE`（**DEP-8，预期行为**） | 按 §1 显式指定 `mysql`/`rw`/`full` 后重启；**不要**通过给 profile 设默认值绕过 |
| 模块库接口返回 `500`，日志 `Table '<module库>.sys_user_role' doesn't exist` | 模块库作用域内框架在读 `sys_*`（P-27 类问题）；或 `@DS` 标错位置（标到 Mapper） | 确认 `@DS` 标在 **Service 方法**；框架内部 `sys_*` 读取必须经 `SystemDs` 包装 |
| 模块库接口返回 `503 A0110` | 该逻辑库未配置（`strict: true` 的正常表现，F-47） | 补 `dynamic.datasource.<module>` 配置；**不要**改 `strict: false` 掩盖 |
| `/actuator/health` 返回 **503 DOWN**，日志 Redis `NOAUTH` / `Connection refused` | Redis 密码/地址错，或该 profile 本不连 Redis 但指示器仍启用（OBS-001） | 修 `MT_REDIS_PASSWORD`；不接 Redis 的 profile 设 `management.health.redis.enabled: false` |
| 中文变成乱码（如"个人中心"→"涓汉涓績"） | 执行 SQL 脚本时字符集不对（DEP-3） | 脚本内已 `SET NAMES utf8mb4`；自建脚本需补 `spring.sql.init.encoding: UTF-8` 或客户端 `--default-character-set=utf8mb4` |
| 启动报 `YAML` 解析错误 / `mapping values are not allowed here` | 密码含 `@`、`#` 等字符未加引号 | 密码值加双引号：`password: "Yxl06@@Mysql"` |
| 启动报 `Port 8090 was already in use` | 端口被占（DEP-7） | 释放端口或显式改 `server.port` 并同步网关/探针 |
| **启动失败**：`未指定 profile，拒绝启动。请显式设置 MT_PROFILE=...` | 未设 `MT_PROFILE`（**DEP-8，预期行为**） | 按 §1 显式指定 `mysql`/`rw`/`full` 后重启；**不要**通过给 profile 设默认值绕过 |
| 启动日志横幅显示 `Active profiles: [h2]` 并伴随 ⚠️ WARN | 误跑在 H2 内存演示库（DEP-8） | 立即停止，按 §1 用真实 profile 重启；H2 里的数据不会被保留 |
| 登录返回 `503 A0110`，日志 `RedisConnectionFailureException` | Redis 不可用（鉴权链强依赖） | 恢复 Redis；确认 `MT_REDIS_DATABASE` 与其它系统隔离（DEP-5） |
| 多实例部署后**偶发 401 / 权限不生效** | `cache.store`/`session.store` 用了 `memory`（DEP-4） | 改为 `redis` |
| 写操作返回 `400 A0220` | 请求体携带了与会话不一致的 `tenantId`（防篡改，正常拦截） | 前端不得在业务请求体里传 `tenantId`；仅 A7/T5/T6 三个"目标型"端点允许（`tech-spec §5.4.1`） |
| 访问不存在的接口返回 `404 A0203` | 正常（未知路径统一 404，不再 500） | 核对路径与 `api-contract.md` 的端点清单 |

---

## 8. 生产启用「主从 / 模块独立库」前的必跑验证（连接级取证）

> 详细方法与原理见 **`docs/03-dev/datasource-verification.md`**。
> **任何一条不通过，不得在生产启用该能力。** 判断标准只有一条：**数据库自己说 SQL 在哪个库执行**，
> 不是"配置看起来对"，也不是"单测全绿"。

### 8.1 启用主从（`rw` / `full`）前

```bash
# ① 启动日志必须出现这一行，否则等于没开（BUG-006 的现场）
#    读写分离已装配：逻辑库 master → RwRoutingDataSource(master + slave)

# ② 反面断言：从库指向【不存在的库】，重启后复用已有会话读
MT_PROFILE=rw MT_SLAVE_URL='jdbc:mysql://<host>:3306/mtrbac_absent_db?...' \
  java -jar mt-admin-1.0.0.jar
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Session $SID" \
  http://127.0.0.1:8090/api/auth/routers      # 期望 503（若 200 → 读仍走主库，禁止上线）
curl -s -X POST -H "Authorization: Session $SID" \
  http://127.0.0.1:8090/api/auth/logout        # 期望 200（写仍走主库，未整体降级）

# ③ 从库改回真实地址，再读一次 → 期望 200
```

- [ ] 启动日志含 `读写分离已装配：...`
- [ ] 从库=不存在的库 → 读 `503 A0110`、写 `200`
- [ ] 从库=真实地址 → 读 `200`

### 8.2 启用模块独立库（`demo` / `full`）前

```bash
# 模块库放 1 行标记数据，主库同名表清空 → 接口读到的必须是模块库那行
mysql -h<host> -uroot -p -e "SELECT COUNT(*) FROM mtrbac_demo.demo_product"   # 期望 1
mysql -h<host> -uroot -p -e "SELECT COUNT(*) FROM mtrbac.demo_product"        # 期望 0
curl -s -H "Authorization: Session $SID" 'http://127.0.0.1:8090/api/demo/product/page?pageSize=10'
curl -s -H "Authorization: Session $SID" http://127.0.0.1:8090/api/demo/product/db-name
# 期望 {"database":"mtrbac_demo"}

# 反面断言：模块库指向死端口 → 应用仍启动、该模块 503 A0110、其它接口 200
```

- [ ] 模块接口读到的是模块库的标记数据（主库同表为空）
- [ ] `/api/demo/product/db-name` 返回模块库名
- [ ] 模块库不可达 → 应用仍启动、该模块 `503 A0110`、其它接口 `200`

### 8.3 通用

- [ ] `mvn -o clean verify` 全绿（含 `AllProfilesStartupIT` 四形态真实启动、`RwReadFromSlaveIT` 连接级断言）

---

## 9. 发布前检查单（运维自查，13 项）

- [ ] `MT_PROFILE` 已显式设为 `mysql`/`rw`/`full`（**DEP-8**；未设将启动失败，属预期）
- [ ] 启动横幅 `Active profiles:` 与 `Datasource URL:` 与实际环境一致（密码显示为 `***`）
- [ ] `strict: true`、`primary: master` 未被改动（DEP-1/2）
- [ ] `MT_INTERNAL_SECRET` 已换为强随机值（DEP-6）
- [ ] Redis 密码正确、`database` 为独立索引且 `DBSIZE=0`（DEP-4/5）
- [ ] `db-schema.sql` + `seed-data.sql`（v1.2）已在 `mtrbac` 库执行，且平台模板 `sys_menu(tenant_id=0)=63` / 去重 `perms`≥60 / `sys_role=4` / `sys_role_menu(tenant_id=0)=128`（见 `sql-asserts.sql`）
- [ ] `full`/`mysql` 形态下 `mtrbac_demo` 库已建、`demo_product` 表存在
- [ ] **`MT_SWAGGER_ENABLED=false`（生产必须设为 false）**
- [ ] `MT_LOG_LEVEL=INFO`（默认 DEBUG 仅供本地）
- [ ] `/actuator/health/readiness` 返回 `UP`，`/actuator/health` 含 `db` 与 `redis`
- [ ] 端口 `8090` 已放通，且未被其它进程占用
- [ ] **启用主从时**：§8.1 三项连接级验证全部通过
- [ ] **启用模块库时**：§8.2 三项连接级验证全部通过
