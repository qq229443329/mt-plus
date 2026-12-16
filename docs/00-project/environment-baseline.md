# 环境基线（G0 实测）

采集时间：2026-12-09，采集方式：本机会话内命令实测。

## 1. 工具链

| 项 | 实测结果 | 结论 |
|---|---|---|
| JDK | 17.0.12 (Oracle, `C:\Program Files\Java\jdk-17`) | 满足 Java 17 要求 |
| Maven | 3.9.8 (`F:\apache-maven-3.9.8`) | 可用 |
| Node | v24.21.0 | 可用（注意 Vite 4 对 Node 24 可能有告警） |
| npm | 11.19.0 | 可用 |
| pnpm | 已安装，store 几乎为空（1.3MB） | 不能依赖 pnpm 离线安装 |
| Git | 2.41.0 | 可用 |
| Docker | **未安装** | 不能用容器起 MySQL/Redis |
| mysql CLI | **未安装** | 需用 JDBC 验证连通性 |

## 2. 网络（关键约束 R-01）

| 目标 | 结果 |
|---|---|
| `repo.maven.apache.org` (Invoke-WebRequest / curl) | 失败（连接被关闭 / HTTP 000） |
| `maven.aliyun.com` | 失败 |
| `registry.npmjs.org` / `npmmirror.com` | 失败 |
| 工具侧 `web_fetch` | 可访问（仅 Agent 工具通道，不能供 Maven/npm 使用） |

**结论：构建必须完全离线。**

## 3. Maven 本地仓库 `G:\mavenRepository\repository_new`（settings.xml 已指向）

可用版本（实测目录）：

| 依赖 | 可用版本（节选） | 选用 |
|---|---|---|
| spring-boot-starter-*（web/validation/aop/data-redis/actuator/test） | 3.4.4 全套齐备；3.3.9 缺 validation/data-redis/aop；3.4.11 缺 test | **3.4.4（唯一验证完整可用的版本）** |
| spring-boot-maven-plugin | 3.4.4 存在 | 3.4.4 |
| mybatis-plus-spring-boot3-starter | 3.5.6, 3.5.9, 3.5.11, 3.5.12, 3.5.14 | **3.5.12** |
| dynamic-datasource-spring-boot3-starter | 4.2.0, 4.3.1 | **4.3.1** |
| mysql-connector-j | 8.0.33, 8.3.0, 8.4.0, 9.x | **8.4.0** |
| springdoc-openapi-starter-webmvc-ui | 2.8.6, 2.8.9, 2.8.13 | **2.8.9** |
| jjwt-api/impl/jackson | 0.12.5 | 0.12.5（备用，Session 方案非必需） |
| h2 | 2.3.232, 2.4.240 | **2.3.232**（单测内存库） |
| lombok | 由 Boot BOM 管理 1.18.36 | 1.18.36 |
| junit-platform-launcher | **1.11.4 缺失**（Boot 3.4.4 默认）；1.12.1/1.12.2 存在 | **`<junit-jupiter.version>5.12.2</junit-jupiter.version>` 覆盖** |
| flyway-core | **缺失** | 改用 `schema.sql`/`data.sql` 手工脚本 |

### 3.1 已验证的构建基线（实测 BUILD SUCCESS）

探针工程 `_probe/`（验证后已删除）确认以下组合可 **完全离线** 完成 `clean package`（编译 1 源文件 + surefire 跑 1 单测 + jar + spring-boot repackage，产出 51MB 可执行 jar，总耗时 6s）：

```xml
<parent>spring-boot-starter-parent 3.4.4</parent>
<properties>
  <java.version>17</java.version>
  <mybatis-plus.version>3.5.12</mybatis-plus.version>
  <dynamic-ds.version>4.3.1</dynamic-ds.version>
  <springdoc.version>2.8.9</springdoc.version>
  <junit-jupiter.version>5.12.2</junit-jupiter.version>  <!-- 关键：绕开 launcher 1.11.4 缺失 -->
</properties>
```

### 3.2 工程化硬性约定（探针踩坑结论）

1. **源文件禁止 BOM**：PowerShell `Set-Content -Encoding UTF8` 会写入 `\ufeff`，javac 直接报 `非法字符: '\ufeff'`。G3 一律用文件写入工具产出源码，构建前用脚本校验无 BOM。
2. **构建命令统一**：`chcp 65001` + `$env:MAVEN_OPTS="-Dfile.encoding=UTF-8"` + `mvn -o -B`，否则中文日志乱码。
3. **禁止联网补包**：任何 `mvn` 调用必须带 `-o`；缺包时只能降级/替换为本地已有版本。
4. `mvn -o dependency:resolve` 是缺包的最快探针，G3 每个新模块加依赖后先跑它。

### 3.3 2026-12-16 升级基线（Spring Boot 4.2.0，详见 `../02-design/tech-spec.md` §1.1/§1.5）

> §3 上表为 2026-12-09（Boot 3.4.4）的采集结果，保留作历史记录；当前工程已升级到 **Spring Boot 4.2.0**。
> 升级时本地仓库缺失的 4.2.0 配套 artifact 已从 Maven 镜像（`maven.aliyun.com`）联网拉取补齐；补齐后 `mvn -o -B clean verify` 可离线复现。

| 依赖 | 选用版本 | 备注 |
|---|---|---|
| `spring-boot-starter-parent` / `spring-boot-starter-*` / `spring-boot-maven-plugin` | **4.2.0** | Web 用 `spring-boot-starter-webmvc`、切面用 `spring-boot-starter-aspectj`（`spring-boot-starter-aop` 已移除、`spring-boot-starter-web` 已 deprecated）、Web 测试用 `spring-boot-starter-webmvc-test` |
| `mybatis-plus-spring-boot4-starter` / `mybatis-plus-jsqlparser` / `mybatis-plus-extension` | **3.5.19** | 传递 `mybatis-spring 4.1.0`、`jsqlparser 5.4` |
| `dynamic-datasource-spring-boot4-starter` | **4.6.0** | Boot 4 专用 starter |
| `springdoc-openapi-starter-webmvc-ui` | **3.3.0** | Boot 4 对应大版本 |
| `mysql-connector-j` | 26.10.0 | Spring Boot 4.2.0 BOM 管理 |
| `spring-security-crypto` | 7.2.0 | Spring Boot 4.2.0 BOM 管理 |
| `junit-jupiter` / `junit-platform` | 6.1.3 | Spring Boot 4.2.0 BOM 管理 |
| `maven-surefire-plugin` | 3.6.1 | Spring Boot 4.2.0 BOM 管理 |
| `lombok` / `mockito-core` | 1.18.48 / 5.24.0 | Spring Boot 4.2.0 BOM 管理 |
| （测试数据库） | 真实 MySQL | 不使用 H2；`RwReadFromSlaveIT` 从库为同实例 `mtrbac_slave` |

---

## 4. 端口与本地服务

| 端口 | 状态 | 说明 |
|---|---|---|
| 3306 | 监听中（pid 6504） | MySQL 存在，**凭据未知** |
| 6379 | 监听中（pid 15908） | Redis 存在，`PING` 返回 `-NOAUTH Authentication required`，**需密码** |
| 8080 | 被占用（pid 20888） | 后端改用 **8090** |
| 52311 | DSH Web GUI | 保留 |

## 5. 前端可复用依赖（R-01 应对）

现有工程的 `node_modules` 为 **npm 扁平布局**（无 `.pnpm`，可直接整目录复制）：

| 工程 | 体积 | vue | vite | element-plus | vue-router | pinia | axios |
|---|---|---|---|---|---|---|---|
| `D:\workspaces\dis\dis-ui` | 379MB | 3.5.42 | 4.5.14 | 2.14.5 | 4.6.4 | 2.3.1 | 1.20.0 |

另有 `@vitejs/plugin-vue 4.6.2`、`sass 1.104.1`、`typescript 5.1.6` 可用。

**前端方案**：新工程 `mt-plus/mt-ui/` 复用上述 `node_modules`（已实测复制，379MB，耗时 17s），锁定版本与之一致；不引入该集合之外的第三方包。

### 5.1 已验证的前端离线构建（实测 BUILD SUCCESS）

探针工程 `_probe-fe/`（验证后已清理，`node_modules` 已移入 `mt-plus/mt-ui/`）用以下组合完成 `vite build`：

```
vue 3.5.42 + vite 4.5.14 + @vitejs/plugin-vue 4.6.2 + element-plus 2.14.5
+ @element-plus/icons-vue + pinia 2.3.1 + vue-router 4.6.4 + axios 1.20.0
→ 1658 modules transformed，产出 dist（index.html 0.31kB / css 361kB / js 1105kB），5.2s
```

### 5.2 前端构建的两个硬性条件（踩坑结论）

1. **必须使用 danger-full-access**：Vite 依赖 esbuild 以管道 stdio 派生子进程，在文件沙箱下报 `spawn EPERM`（这是沙箱文档化边界，不是工程问题）。
2. **TMP/TEMP 必须指向工作区内**：默认系统 Temp 下 esbuild 清理临时文件会报 `Access is denied`，导致构建末尾失败。构建脚本统一设置：
   ```powershell
   $env:TMP="$ws\.tmp"; $env:TEMP="$ws\.tmp"; New-Item -ItemType Directory -Force -Path $env:TMP
   ```
3. `node_modules` 不能用目录联接（Junction）复用——沙箱下创建 Junction 报 `Access is denied`，必须实际复制。

## 6. 数据库与缓存（凭据已由用户提供并实测连通）

| 项 | 实测值 |
|---|---|
| MySQL | **8.0.31**，`127.0.0.1:3306`，账号 `root`（密码见 `MT_MYSQL_PASSWORD`，不写入文档） |
| 字符集/排序 | `utf8mb4` / `utf8mb4_0900_ai_ci` |
| sql_mode | `ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION` |
| root 权限 | `CREATE/DROP DATABASE` 实测可用 |
| 目标库 | `mtrbac`（冒烟时新建；此前不存在 `mtrbac*` 库） |
| Redis | **5.0.14.1**（Windows），`127.0.0.1:6379`，`AUTH`+`PING` 通过（密码见 `MT_REDIS_PASSWORD`） |
| Redis 库索引 | **db 5**（db 0 有用户既有 key，禁止使用） |

### 6.1 安全红线（必须遵守）

1. 本机 MySQL 上有 **40+ 个用户既有业务库**（`allscm_*`、`buyhoo*`、`nacos`、`yxl_*`、`mams` 等），**只允许操作 `mtrbac` 库**，禁止 DROP/TRUNCATE/写入任何既有库。
2. 凭据在配置中以环境变量 + 默认值形式书写（`${MT_MYSQL_PASSWORD:...}`），生产必须用环境变量覆盖。
3. MySQL 密码含 `@@`，**YAML 中必须加引号**（`@` 是 YAML 保留字符）。
4. Redis 使用独立 db 索引，启动前确认该索引为空。
