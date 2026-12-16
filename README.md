<p align="center">
	<img alt="logo" src="./images/mt_logo.svg" width="200" height="200">
</p>
<h1 align="center" style="margin: 30px 0 30px; font-weight: bold;">MT-PLUS v1.0.0</h1>
<h4 align="center">多租户 RBAC 通用管理框架（后端 + Vue3 管理端）。新业务只需新增 Maven 模块与业务表，即可复用租户隔离、会话认证、菜单/按钮权限、数据权限与多数据源路由，无需重复造轮子。
</h4>
<p align="center">
	<a href="https://gitee.com/mnxlk/mt-plus"><img src="https://gitee.com/mnxlk/mt-plus/badge/star.svg?theme=dark" alt="Gitee star"></a>
	<a href="https://github.com/qq229443329/mt-plus"><img src="https://img.shields.io/github/stars/qq229443329/mt-plus" alt="GitHub Stars"></a>
	<a href="https://gitee.com/mnxlk/mt-plus/blob/master/LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue"></a>
	<a href="https://spring.io/projects/spring-boot"><img src="https://img.shields.io/badge/Spring%20Boot-4.2.0-green.svg" alt="Spring Boot"></a>
	<a href="https://vuejs.org/"> <img src="https://img.shields.io/badge/Vue-3.5.45-green.svg" alt="Vue"></a>
</p>

---

## 项目简介

**mt-plus** 面向中后台管理系统场景，提供一套可落地的 **多租户 + RBAC + 数据权限** 基础能力：

- **租户维度**：共享库行级隔离（`tenant_id`）、租户启停、平台管理员跨租户切换。
- **权限维度**：菜单/按钮资源树、权限码（`模块:对象:动作`）、动态路由与前端指令。
- **数据维度**：按角色数据范围（全部 / 本部门 / 本部门及下级 / 仅本人 / 自定义部门）自动拼接 SQL 条件。
- **扩展方式**：`mt-demo` 演示「只加模块 + 一张表」接入，不修改权限内核。

数据库 **设计规范**（建表/种子字段与账号说明）以 [`docs/02-design/db-schema.sql`](docs/02-design/db-schema.sql)、[`seed-data.sql`](docs/02-design/seed-data.sql) 为准；**落库执行**只用 [`db/init.sql`](db/init.sql)，勿对库直接执行 `docs/` 下 SQL。接口契约见 `docs/02-design/api-contract.md`。

---

## 主要特性

| 特性 | 说明 |
|---|---|
| 多租户隔离 | MyBatis-Plus 租户插件 + 线程上下文；跨租户访问拦截 |
| 会话认证 | Redis Session（`Authorization: Session` / Cookie `MT_SID`）；登录锁定、图形验证码 |
| RBAC | 用户 / 角色 / 菜单 / 部门；按钮级权限码校验 |
| 数据权限 | `@DataScope` 声明式；与部门树、角色数据范围联动 |
| 多数据源 | 共享主库 + 可选读写分离（`rw`）+ 模块独立库（`full`，`@DS`） |
| 审计 | 登录日志、操作日志（AOP + 异步落库，敏感字段脱敏） |
| 工程化 | 统一响应 `R<T>`、全局异常、分页、OpenAPI、启动 profile 守卫 |
| 文件管理 | 租户级 OSS 配置与文件上传/下载（S3 兼容） |
| 前端 | Vue3 动态路由、`v-hasPerm`、统一 401/403 处理 |

---

## 项目结构

```
mt-plus/
├── mt-server/                    # 后端（Maven 多模块，groupId: com.mt）
│   ├── pom.xml                   # 父 POM、依赖版本管理
│   ├── mt-framework/             # 内核：租户、会话、权限、数据权限、数据源路由、SPI
│   ├── mt-system/                # 系统域：用户/角色/菜单/租户/字典/监控/OSS 等
│   ├── mt-demo/                  # 接入示例：demo_product（证明零改动内核接入）
│   └── mt-admin/                 # 启动模块：MtApplication、application*.yml、集成测试
├── mt-ui/                        # 前端：Vue3 + Vite + Element Plus 管理端
├── db/                           # 可执行初始化（init.sql，内容由 02-design SQL 合并生成）
└── docs/                         # 立项 / 需求 / 设计 / 开发 / 测试 / 发布文档
    ├── 00-project/               # 项目章程、环境基线
    ├── 01-product/               # PRD、权限模型、用户故事
    ├── 02-design/                # tech-spec、api-contract、db-schema.sql
    ├── 03-dev/                   # dev-log、deployment-notes（运维必读）
    └── 04-qa/                    # 测试计划、自动化脚本 run-smoke.ps1 等
```

**模块依赖关系**（禁止循环依赖）：

```
mt-admin → mt-system ──→ mt-framework
       └→ mt-demo   ──→ mt-framework
```

`mt-system` 与 `mt-demo` 互不依赖；业务扩展应优先仿照 `mt-demo` 只依赖 `mt-framework`。

---

## 技术选型

### 后端（`mt-server`）

| 类别 | 技术 | 版本（父 POM） |
|---|---|---|
| 语言 / 运行时 | Java | 17 |
| 框架 | Spring Boot | 4.2.0 |
| ORM | MyBatis-Plus | 3.5.19 |
| 多数据源 | dynamic-datasource | 4.6.0 |
| 文档 | springdoc-openAPI | 3.3.0 |
| 数据库 | MySQL（驱动） | 26.10.0 |
| 缓存 / 会话 | Redis（Lettuce） | Boot 4.2.0 体系 |
| 密码 | BCrypt（spring-security-crypto） | 7.2.0 |
| 对象存储 | AWS SDK S3（兼容 MinIO 等） | 2.29.x |

### 前端（`mt-ui`）

| 类别 | 技术 | 版本 |
|---|---|---|
| 框架 | Vue | 3.5.x |
| 构建 | Vite | 4.5.x |
| UI | Element Plus | 2.14.x |
| 路由 / 状态 | vue-router、Pinia | 4.6.x / 2.3.x |
| HTTP | axios | 1.20.x |

### 运行依赖

- **MySQL 8.x**：默认库名 `mtrbac`（模块化场景另有 `mtrbac_demo` 等）。
- **Redis**：会话与权限版本号等；多环境建议独立 `database` 索引（项目冒烟常用 **db5**）。

---

## 内置功能

### 平台与租户

- 租户 CRUD、启停、编码唯一、租户参数配置。
- 平台管理员租户切换 / 退出切换。

### 认证与会话

- 图形验证码、账号密码登录、登出（幂等）。
- 在线会话分页、强制下线；登录失败锁定。
- 当前用户、动态路由树、权限码列表；登录页按租户拉取品牌信息。

### 组织与权限

- 部门树（租户内）。
- 用户 / 角色 / 菜单管理；角色菜单授权、数据范围、部门自定义范围。
- 个人中心（资料、改密）。

### 系统与监控

- 数据字典（类型 + 字典项）。
- 系统设置（租户 Logo、名称、锁屏等）。
- 文件管理、对象存储配置（分页、上传、下载、连通性测试等）。
- 登录日志、操作日志查询。

### 示例模块

- **商品管理**（`mt-demo`）：演示租户隔离 + 按钮权限 + 数据权限 + 可选独立库。

### 工程能力

- Actuator 健康检查、Swagger UI（生产可通过环境变量关闭）。
- 契约测试：`ContractEndpointCoverageTest` 校验 `docs/02-design/api-contract.md` 与注册端点一致。

---

## 运行步骤

### 前置条件

| 工具 | 要求 |
|---|---|
| JDK | 17+ |
| Maven | 3.9+（离线环境构建请加 `-o`） |
| Node | 18+（前端；本项目已带 `node_modules` 时可直接 `npm run dev`） |
| MySQL / Redis | 已安装并可用（见下初始化） |

### 1. 初始化数据库

| 角色 | 路径 |
|------|------|
| 设计 / 评审（权威正文） | `docs/02-design/db-schema.sql`、`seed-data.sql` |
| **实际执行（唯一入口）** | **`db/init.sql`**（合并建库 + 表结构 + 种子 + 模块库；含 OSS 等相对设计稿的扩展） |

```powershell
cd mt-plus
.\db\init.ps1 -User root -Password "<密码>"
```

或手动：`mysql ... < db/init.sql`（测试环境可加 `init-qa.sql`）。**不要** `mysql < docs/02-design/...`。

详见 [`db/README.md`](db/README.md)。

启用 **读写分离 / 模块独立库** 时，参见 [`docs/03-dev/deployment-notes.md`](docs/03-dev/deployment-notes.md) 与 [`docs/03-dev/datasource-verification.md`](docs/03-dev/datasource-verification.md)。

### 2. 构建并启动后端

```powershell
chcp 65001
$env:MAVEN_OPTS = "-Dfile.encoding=UTF-8"
cd mt-server
mvn -B clean package
# 完全离线仓库：mvn -o -B clean package

$env:MT_PROFILE = "mysql"
$env:MT_DB_URL = "jdbc:mysql://127.0.0.1:3306/mtrbac?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
$env:MT_DB_USER = "root"
$env:MT_MYSQL_PASSWORD = "<你的密码>"
$env:MT_REDIS_HOST = "127.0.0.1"
$env:MT_REDIS_PASSWORD = "<Redis 密码，无则留空>"
$env:MT_REDIS_DATABASE = "5"

java -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai `
  -jar mt-admin\target\mt-admin-1.0.0.jar
```

- 服务地址：`http://127.0.0.1:8090`
- 接口文档：`http://127.0.0.1:8090/swagger-ui.html`（可用 `MT_SWAGGER_ENABLED=false` 关闭）
- 健康检查：`http://127.0.0.1:8090/actuator/health`

**Profile 说明**：`MT_PROFILE=mysql`（默认单库）| `rw`（主从）| `full`（主从 + demo 独立库）。生产务必显式设置 `MT_PROFILE`，并核对启动日志中的 `Active profiles` 与数据源 URL。

### 3. 启动前端（开发）

```powershell
cd mt-ui
npm run dev
# 或：node node_modules/vite/bin/vite.js
```

浏览器访问开发服（默认 **5173**），通过 Vite 代理将 `/api` 转发到 `8090`。

生产构建：

```powershell
cd mt-ui
npm run build
# 静态资源在 mt-ui/dist/，按网关或 Nginx 反代 /api 到后端
```

### 4. 默认账号
#### 4.1 平台默认账号
| 账号     | 租户编码     | 口令       |
|--------|----------|----------|
| admin | platform | admin123 |
>具体数据由 **`db/init.sql`** 写入库内。**上线后务必改密。**
#### 4.2 测试默认账号
| 账号                  | 租户编码    | 口令                | 说明   |
|---------------------|---------|-------------------|------|
| a_admin             | tenamtA | Test@1234 | 管理员  |
| a_scope1 ~ a_scope5 | tenantA | Test@1234 | 5 类数据范围各一个  |
| a_min               | tenantA | Test@1234 | 仅个人中心权限 |
>具体数据由 **`db/init-qa.sql`** 写入库内。**仅用于测试使用。**

### 5. 可选：接口冒烟

```powershell
cd docs\04-qa\automation
# 见 automation/README.md：run-smoke.ps1 / run-crud.ps1 / run-security.ps1
```

### 6. 可选：全量测试

```powershell
cd mt-server
mvn -B clean verify
```

需本机 MySQL `mtrbac` 与 Redis 配置与集成测试一致。

---

## 更多文档

| 文档 | 用途 |
|---|---|
| [`docs/03-dev/deployment-notes.md`](docs/03-dev/deployment-notes.md) | 环境变量、DEP 硬约束、回滚相关 |
| [`docs/02-design/api-contract.md`](docs/02-design/api-contract.md) | 82 个 HTTP 端点契约 |
| [`docs/02-design/tech-spec.md`](docs/02-design/tech-spec.md) | 架构与实现约束 |
| [`docs/00-project/environment-baseline.md`](docs/00-project/environment-baseline.md) | 工具链与离线依赖说明 |

---

## 演示图

| ![登录](./images/登录.png)       | ![工作台](./images/工作台.png)   |
|------------------------------|----------------------------|
| ![租户管理](./images/租户管理.png)   | ![角色管理](./images/角色管理.png) |
| ![用户管理](./images/用户管理.png)   | ![菜单管理](./images/菜单管理.png) |
| ![部门管理](./images/部门管理.png)   | ![字典管理](./images/字典管理.png) |
| ![系统设置](./images/系统设置.png)   | ![文件管理](./images/文件管理.png) |
| ![存储配置](./images/存储配置.png)   | ![在线会话](./images/在线会话.png) |
| ![登录日志](./images/登录日志.png)   | ![操作日志](./images/操作日志.png) |
| ![个人中心](./images/个人中心.png)   | ![头像上传](./images/头像上传.png) |

---

## 捐赠

如果觉得还不错，请作者喝杯咖啡吧☕️

<table style="width: 100%; text-align: center">
    <tr>
        <td><img src="./images/微信支付.jpg" alt="微信支付" width="500"></td>
        <td><img src="./images/支付宝支付.jpg" alt="微信支付" width="500"></td>
    </tr>
    <tr>
        <td>微信支付</td>
        <td>支付宝支付</td>
    </tr>
</table>