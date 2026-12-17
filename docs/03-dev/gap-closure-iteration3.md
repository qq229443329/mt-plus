# 迭代 3：QA GAP 单测补齐记录

| 项 | 内容 |
|---|---|
| 日期 | 2026-12-16 |
| 依据 | `docs/04-qa/test-plan.md` §3 GAP-01～09 |

## 新增/扩展用例

| GAP | 测试类 | 用例数 | 说明 |
|---|---|---|---|
| GAP-01 | `OwnershipCheckerTest` | 4 | 四类判定顺序 A0302/A0304/A0203 |
| GAP-02 | `SensitiveMaskerTest` + `OperLogAspectTest` | 4+2 | 脱敏、截断 2000、失败 status=1 |
| GAP-03 | `LoginFailGuardTest`（+2）+ `AuthServiceLoginLockTest` | 2+2 | 锁定阈值、未知租户不计数 |
| GAP-04 | `TenantProvisionerTest` | 2 | 正向计数、授权写入失败 |
| GAP-05 | `DictServiceRemoveTypeTest` | 1 | 删除类型有关联项 A0204 |
| GAP-06 | `SessionServiceMaskTest` | 2 | sessionId 脱敏格式 |
| GAP-07 | `TenantRuntimeConfigTest` | 2 | evict 后重新加载 |
| GAP-08 | — | — | 已有 `TenantSwitchIT`（admin） |
| GAP-09 | — | — | 已有 `RolePermissionInvalidationIT` 实测 ≤50ms |

## 仍建议人工/集成补强

- GAP-03：锁定时长 11 分钟自然解锁（慢测，依赖 `InMemoryCacheStore` TTL 或 IT）
- GAP-04：完整 DB 事务回滚证据（`CrossTenantAccessIT` / 开通 IT 已覆盖正向）
- F-02：越权矩阵 180 格人工回填（`docs/04-qa/security-matrix.md`）
- F-03：196 条 AC 执行覆盖率提升（`execution-report.md`）

## 验证

```powershell
cd D:\workspaces\my-project\mt-plus\mt-server
mvn -o -B clean verify
```

## 文档同步（2026-12-16）

工程归拢至 `mt-plus/mt-server` + `com.mt` 后，已对齐：`tech-spec.md` 目录树、`api-contract.md` v1.4（82 端点）、`deployment-notes.md` / `release-checklist.md` 产物路径、`dev-log.md` 构建命令与 `mt.*` 配置前缀。

## 文档同步（2026-12-17）

种子 **v1.2** 口径清扫：平台模板 **63** 菜单 / **128** 行授权；新租户副本 **63 / 3 / 65**。已对齐 `api-contract.md` T4、`test-cases.md` TC-031/128、`deployment-notes.md` §9、`seed-test-data.sql` 注释、`sql-asserts.sql`（此前已对齐）。