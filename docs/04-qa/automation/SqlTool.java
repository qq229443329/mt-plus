// =============================================================================
// SqlTool.java -- minimal JDBC runner for the G4 QA phase (JDK 17 single-file mode)
//
// WHY: this machine has no `mysql` CLI (environment-baseline section 1), so the
//      seed scripts and sql-asserts.sql are executed through JDBC instead.
//
// SAFETY (red line from environment-baseline section 6.1):
//      only the databases `mtrbac` and `mtrbac_demo` are allowed.
//      Any other database name is rejected before connecting.
//
// USAGE (single-file source launch, needs the MySQL driver on the classpath):
//   java -cp <mysql-connector-j-8.4.0.jar> SqlTool.java <db> <user> <password> exec  <file.sql>
//   java -cp <mysql-connector-j-8.4.0.jar> SqlTool.java <db> <user> <password> query "<SELECT ...>"
//
// EXAMPLES:
//   java -cp ... SqlTool.java mtrbac      root *** exec  ..\..\02-design\seed-test-data.sql
//   java -cp ... SqlTool.java mtrbac_demo root *** exec  ..\..\02-design\seed-test-data-demo.sql
//   java -cp ... SqlTool.java mtrbac      root *** query "SELECT COUNT(*) AS c FROM sys_menu WHERE tenant_id=0"
//
// EXIT CODE: 0 = ok, 1 = SQL/connection error, 2 = usage or safety rejection.
// ASCII only on purpose: avoids javac source-encoding issues on GBK consoles.
// =============================================================================

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class SqlTool {

    private static final Set<String> ALLOWED_DBS = Set.of("mtrbac", "mtrbac_demo");

    public static void main(String[] args) {
        if (args.length < 4) {
            System.err.println("usage: SqlTool <db> <user> <password> <exec|query> <file.sql|\"SQL\">");
            System.exit(2);
        }
        String db = args[0];
        String user = args[1];
        String pwd = args[2];
        String mode = args[3].toLowerCase();
        String payload = args.length > 4 ? args[4] : "";

        if (!ALLOWED_DBS.contains(db)) {
            System.err.println("[REJECT] database '" + db + "' is not allowed. Allowed: " + ALLOWED_DBS);
            System.exit(2);
        }

        String url = "jdbc:mysql://127.0.0.1:3306/" + db
                + "?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai"
                + "&allowPublicKeyRetrieval=true&useSSL=false&rewriteBatchedStatements=true";

        try (Connection conn = DriverManager.getConnection(url, user, pwd)) {
            System.out.println("[connect] " + db + " ok (" + conn.getMetaData().getDatabaseProductVersion() + ")");
            if ("exec".equals(mode)) {
                execFile(conn, Path.of(payload));
            } else if ("query".equals(mode)) {
                query(conn, payload);
            } else {
                System.err.println("[REJECT] unknown mode: " + mode);
                System.exit(2);
            }
        } catch (SQLException e) {
            System.err.println("[SQL ERROR] " + e.getMessage());
            System.err.println("  SQLState=" + e.getSQLState() + " vendorCode=" + e.getErrorCode());
            System.exit(1);
        } catch (IOException e) {
            System.err.println("[IO ERROR] " + e.getMessage());
            System.exit(1);
        }
    }

    private static void execFile(Connection conn, Path file) throws IOException, SQLException {
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        List<String> stmts = split(raw);
        System.out.println("[exec] " + file.getFileName() + " -> " + stmts.size() + " statements");
        int ok = 0;
        try (Statement st = conn.createStatement()) {
            for (int i = 0; i < stmts.size(); i++) {
                String sql = stmts.get(i);
                try {
                    boolean hasRs = st.execute(sql);
                    int upd = hasRs ? 0 : st.getUpdateCount();
                    ok++;
                    if (hasRs) {
                        System.out.println("  [" + (i + 1) + "/" + stmts.size() + "] result-set: " + head(sql));
                    } else if (upd >= 0) {
                        System.out.println("  [" + (i + 1) + "/" + stmts.size() + "] affected=" + upd + "  " + head(sql));
                    } else {
                        System.out.println("  [" + (i + 1) + "/" + stmts.size() + "] ok  " + head(sql));
                    }
                } catch (SQLException e) {
                    System.err.println("  [" + (i + 1) + "/" + stmts.size() + "] FAILED: " + head(sql));
                    System.err.println("     " + e.getMessage());
                    throw e;
                }
            }
        }
        System.out.println("[exec] done, " + ok + "/" + stmts.size() + " statements succeeded");
    }

    private static void query(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData md = rs.getMetaData();
            int n = md.getColumnCount();
            StringBuilder hdr = new StringBuilder();
            for (int i = 1; i <= n; i++) {
                if (i > 1) hdr.append(" | ");
                hdr.append(md.getColumnLabel(i));
            }
            System.out.println("[query] " + hdr);
            int rows = 0;
            while (rs.next()) {
                rows++;
                StringBuilder line = new StringBuilder();
                for (int i = 1; i <= n; i++) {
                    if (i > 1) line.append(" | ");
                    Object v = rs.getObject(i);
                    line.append(v == null ? "<null>" : String.valueOf(v));
                }
                System.out.println("  " + line);
            }
            System.out.println("[query] rows=" + rows);
        }
    }

    /** Split on ';' at end of statement, ignoring line comments (--, #) and quoted semicolons. */
    private static List<String> split(String raw) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inSQuote = false;
        boolean inDQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;

        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            char next = (i + 1 < raw.length()) ? raw.charAt(i + 1) : '\0';

            if (inLineComment) {
                if (c == '\n') { inLineComment = false; cur.append('\n'); }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') { inBlockComment = false; i++; }
                continue;
            }
            if (!inSQuote && !inDQuote) {
                if (c == '-' && next == '-') { inLineComment = true; i++; continue; }
                if (c == '#') { inLineComment = true; continue; }
                if (c == '/' && next == '*') { inBlockComment = true; i++; continue; }
            }
            if (c == '\'' && !inDQuote) {
                if (inSQuote && next == '\'') { cur.append("''"); i++; continue; }
                inSQuote = !inSQuote; cur.append(c); continue;
            }
            if (c == '"' && !inSQuote) { inDQuote = !inDQuote; cur.append(c); continue; }

            if (c == ';' && !inSQuote && !inDQuote) {
                addIfNotEmpty(out, cur);
                cur.setLength(0);
                continue;
            }
            cur.append(c);
        }
        addIfNotEmpty(out, cur);
        return out;
    }

    private static void addIfNotEmpty(List<String> out, StringBuilder cur) {
        String s = cur.toString().trim();
        if (!s.isEmpty()) out.add(s);
    }

    private static String head(String sql) {
        String s = sql.replaceAll("\\s+", " ").trim();
        return s.length() <= 90 ? s : s.substring(0, 90) + "...";
    }
}
