# 数据库脚本（mt-plus / db）

## 权威 vs 执行

| 用途 | 位置 | 说明 |
|------|------|------|
| **设计规范（为准）** | `docs/02-design/db-schema.sql`、`seed-data.sql` | 表结构、种子字段、默认账号说明（评审/对照用） |
| **落库执行** | **`init.sql`**、**`init-qa.sql`** | 仅此二文件对 MySQL 执行；**勿** `mysql < docs/02-design/*.sql` |

`init.sql` 由设计稿 **合并** 而成（建库 → `mtrbac` 表+种子 → `mtrbac_demo` 模块表），并包含相对 `seed-data.sql` 的扩展（如 OSS 菜单与字典）。变更流程：**先改 `docs/02-design/` → 再合并更新 `init.sql`**。

## 文件

| 文件 | 说明 |
|------|------|
| `init.sql` | 全新环境完整初始化 |
| `init-qa.sql` | QA 造数，**禁止生产**；须先执行 `init.sql` |
| `init.ps1` | 调用本机 `mysql` 执行上述 SQL |

## 一键 / 手动

```powershell
.\db\init.ps1 -User root -Password "<密码>"
```

```bash
mysql -h127.0.0.1 -u root -p --default-character-set=utf8mb4 < db/init.sql
```

## 默认登录

见 `docs/02-design/seed-data.sql` §2：`platform` / `admin` / `admin123`。

## 旧库升级

已有数据的库 **不要** 重跑 `init.sql`（含 `DROP TABLE`）。增量脚本见  
`mt-server/mt-admin/src/main/resources/db/migrate-*.sql`。