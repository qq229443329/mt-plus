"""Quick read-only check: platform + tenant menu copy counts (seed v1.2)."""
import os
import pymysql

PWD = os.environ.get("MT_MYSQL_PASSWORD", "Yxl06@@Mysql")
SQL = """
SELECT tenant_id, COUNT(*) AS cnt
FROM sys_menu
WHERE del_flag = '0' AND tenant_id IN (0, 1, 2)
GROUP BY tenant_id
ORDER BY tenant_id
"""


def main() -> None:
    conn = pymysql.connect(
        host="127.0.0.1", user="root", password=PWD, database="mtrbac"
    )
    cur = conn.cursor()
    cur.execute(SQL)
    rows = cur.fetchall()
    cur.close()
    conn.close()
    for tid, cnt in rows:
        print(f"tenant_id={tid} menu_count={cnt}")
    expected = {0: 63, 1: 63, 2: 63}
    ok = all(expected.get(tid) == cnt for tid, cnt in rows) and len(rows) == 3
    print("OK" if ok else "MISMATCH", "expected 63/63/63")


if __name__ == "__main__":
    main()