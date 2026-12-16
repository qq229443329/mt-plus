package com.mt.framework.config;

import com.mt.framework.core.MtConstants;
import com.mt.framework.mybatis.DataScopeMeta;
import com.mt.framework.mybatis.DataScopeRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * 启动期表结构校验。
 * <p>
 * 校验项：
 * <ol>
 * <li><b>V-4</b> 必查表清单齐全（防止连错库）；</li>
 * <li><b>V-1</b> 每张业务表存在 {@code tenant_id} 列（{@code sys_tenant} 硬编码豁免）；</li>
 * <li><b>V-2</b> 每个唯一索引以 {@code tenant_id} 为<b>最左前缀</b>（主键索引跳过）；</li>
 * <li><b>V-3</b> {@code @DataScope} 声明的列在目标表中存在。</li>
 * </ol>
 * 任一不合规 → 抛 {@link TableVerifyException}，应用启动失败、进程退出码非 0
 * 容器不会开始接受请求（fail-fast），且错误信息<b>一次性列出全部</b>违规项。
 *
 * @author shang
 */
@Slf4j
@Component
@Order(30)
public class TableStructureVerifier implements ApplicationRunner {

    private static final String TENANT_ID = MtConstants.TENANT_ID_COLUMN;

    private final DataSource dataSource;
    private final TableVerifyProperties properties;
    private final DataScopeRegistry dataScopeRegistry;

    public TableStructureVerifier(DataSource dataSource,
                                  TableVerifyProperties properties,
                                  DataScopeRegistry dataScopeRegistry) {
        this.dataSource = dataSource;
        this.properties = properties;
        this.dataScopeRegistry = dataScopeRegistry;
    }

    @Override
    public void run(ApplicationArguments args) {
        verify();
    }

    /** 供测试直接调用 */
    public void verify() {
        List<String> violations = new ArrayList<>();
        int verifiedTableCount = 0;
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String catalog = safeCatalog(connection);

            Map<String, TreeSet<String>> tables = collectTables(metaData, catalog);
            verifiedTableCount = tables.size();

            // V-4 必查表
            for (String required : properties.getRequiredTables()) {
                if (!containsIgnoreCase(tables.keySet(), required)) {
                    violations.add("缺少必查表：" + required + "（请确认连到正确的库并已执行 db-schema.sql）");
                }
            }

            List<String> exempt = normalize(properties.getExemptTables());
            for (String hardcoded : new String[]{MtConstants.TABLE_SYS_TENANT}) {
                if (!exempt.contains(hardcoded)) {
                    exempt.add(hardcoded);
                }
            }

            for (Map.Entry<String, TreeSet<String>> entry : tables.entrySet()) {
                String table = entry.getKey();
                TreeSet<String> columns = entry.getValue();
                boolean isExempt = exempt.contains(table.toLowerCase(Locale.ROOT));

                // V-1 tenant_id 列
                if (!isExempt && !containsIgnoreCase(columns, TENANT_ID)) {
                    violations.add("表 " + table + " 缺少 tenant_id 列（R-03：漏加即数据泄漏）");
                }

                // V-2 唯一索引最左前缀（豁免表跳过）
                if (!isExempt) {
                    violations.addAll(checkUniqueIndexes(metaData, catalog, table));
                }
            }

            // V-3 @DataScope 声明的列
            violations.addAll(checkDataScopeColumns(tables));
        } catch (TableVerifyException e) {
            throw e;
        } catch (Exception e) {
            throw new TableVerifyException("启动期表结构校验无法执行（数据库连接或元数据读取失败）：" + e.getMessage());
        }

        if (!violations.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("启动期表结构校验失败（F-62），共 ").append(violations.size()).append(" 项：\n");
            for (String v : violations) {
                sb.append("  - ").append(v).append('\n');
            }
            sb.append("修复后重启。该校验不可通过配置关闭。");
            log.error(sb.toString());
            throw new TableVerifyException(sb.toString());
        }
        log.info("启动期表结构校验通过：{} 张业务表均含 tenant_id，唯一索引均以 tenant_id 为最左前缀，@DataScope 列均存在",
                verifiedTableCount);
    }

    private List<String> checkUniqueIndexes(DatabaseMetaData metaData, String catalog, String table) {
        List<String> violations = new ArrayList<>();
        // indexName -> 按 ORDINAL_POSITION 排序的列
        Map<String, List<String>> indexColumns = new LinkedHashMap<>();
        try (ResultSet rs = metaData.getIndexInfo(catalog, null, table, true, false)) {
            while (rs.next()) {
                short type = rs.getShort("TYPE");
                if (type == DatabaseMetaData.tableIndexStatistic) {
                    continue;
                }
                String indexName = rs.getString("INDEX_NAME");
                String columnName = rs.getString("COLUMN_NAME");
                if (indexName == null || columnName == null) {
                    continue;
                }
                String upper = indexName.toUpperCase(Locale.ROOT);
                if (upper.contains("PRIMARY")) {
                    // 主键索引不计入业务唯一索引
                    continue;
                }
                indexColumns.computeIfAbsent(indexName, k -> new ArrayList<>()).add(columnName);
            }
        } catch (Exception e) {
            violations.add("表 " + table + " 的唯一索引无法读取：" + e.getMessage());
            return violations;
        }
        for (Map.Entry<String, List<String>> entry : indexColumns.entrySet()) {
            List<String> columns = entry.getValue();
            if (columns.isEmpty()) {
                continue;
            }
            String first = columns.get(0);
            if (!TENANT_ID.equalsIgnoreCase(first)) {
                violations.add("表 " + table + " 的唯一索引 " + entry.getKey()
                        + " 首列为 " + first + "（应为 tenant_id）");
            }
        }
        return violations;
    }

    private List<String> checkDataScopeColumns(Map<String, TreeSet<String>> tables) {
        List<String> violations = new ArrayList<>();
        for (DataScopeMeta meta : dataScopeRegistry.all()) {
            // 只校验"本数据源管辖的表"：模块独立库（如 demo_product 在 mtrbac_demo）不在本数据源，
            // 其列校验由该模块自己的启动校验负责，此处跳过（否则多数据源下会误报）
            if (!isManagedTable(meta.targetTable())) {
                log.debug("@DataScope 目标表不在本数据源管辖范围，跳过列校验：msId={}, table={}",
                        meta.msId(), meta.targetTable());
                continue;
            }
            TreeSet<String> columns = findIgnoreCase(tables, meta.targetTable());
            if (columns == null) {
                violations.add("@DataScope 目标表不存在：msId=" + meta.msId() + ", table=" + meta.targetTable());
                continue;
            }
            if (meta.supportsDeptDimension() && !containsIgnoreCase(columns, meta.deptColumn())) {
                violations.add("@DataScope 声明的部门列不存在：msId=" + meta.msId()
                        + ", table=" + meta.targetTable() + ", column=" + meta.deptColumn());
            }
            if (meta.userColumn() != null && !meta.userColumn().isBlank()
                    && !containsIgnoreCase(columns, meta.userColumn())) {
                violations.add("@DataScope 声明的用户列不存在：msId=" + meta.msId()
                        + ", table=" + meta.targetTable() + ", column=" + meta.userColumn());
            }
        }
        return violations;
    }

    /** 该表是否属于本数据源管辖（按配置的表名前缀判定） */
    private boolean isManagedTable(String table) {
        if (table == null) {
            return false;
        }
        String lower = table.toLowerCase(Locale.ROOT);
        for (String prefix : properties.getTablePrefixes()) {
            if (prefix != null && !prefix.isBlank() && lower.startsWith(prefix.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private Map<String, TreeSet<String>> collectTables(DatabaseMetaData metaData, String catalog) throws Exception {
        Map<String, TreeSet<String>> tables = new LinkedHashMap<>();
        List<String> prefixes = new ArrayList<>();
        for (String prefix : properties.getTablePrefixes()) {
            if (prefix != null && !prefix.isBlank()) {
                prefixes.add(prefix.trim().toLowerCase(Locale.ROOT));
            }
        }
        try (ResultSet rs = metaData.getTables(catalog, null, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                String table = rs.getString("TABLE_NAME");
                if (table == null) {
                    continue;
                }
                String lower = table.toLowerCase(Locale.ROOT);
                boolean matched = prefixes.stream().anyMatch(lower::startsWith);
                if (!matched) {
                    continue;
                }
                TreeSet<String> columns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                try (ResultSet colRs = metaData.getColumns(catalog, null, table, "%")) {
                    while (colRs.next()) {
                        String column = colRs.getString("COLUMN_NAME");
                        if (column != null) {
                            columns.add(column);
                        }
                    }
                }
                tables.put(table, columns);
            }
        }
        return tables;
    }

    private String safeCatalog(Connection connection) {
        try {
            return connection.getCatalog();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean containsIgnoreCase(Iterable<String> values, String target) {
        for (String v : values) {
            if (v != null && v.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private static TreeSet<String> findIgnoreCase(Map<String, TreeSet<String>> tables, String table) {
        for (Map.Entry<String, TreeSet<String>> entry : tables.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(table)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static List<String> normalize(List<String> source) {
        List<String> result = new ArrayList<>();
        if (source != null) {
            for (String s : source) {
                if (s != null && !s.isBlank()) {
                    result.add(s.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return result;
    }
}
