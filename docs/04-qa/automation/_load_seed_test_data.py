"""One-off loader for QA seed-test-data.sql (dev machine without mysql CLI)."""
import os
import pathlib
import sys

import pymysql

ROOT = pathlib.Path(__file__).resolve().parents[2] / "02-design"
PWD = os.environ.get("MT_MYSQL_PASSWORD", "Yxl06@@Mysql")


def run_file(database: str, path: pathlib.Path) -> None:
    """Execute full SQL file (multi-statement), matching mysql CLI behavior."""
    sql = path.read_text(encoding="utf-8")
    conn = pymysql.connect(
        host="127.0.0.1",
        port=3306,
        user="root",
        password=PWD,
        database=database,
        charset="utf8mb4",
        autocommit=True,
        client_flag=pymysql.constants.CLIENT.MULTI_STATEMENTS,
    )
    cur = conn.cursor()
    try:
        cur.execute(sql)
        while cur.nextset():
            pass
    except pymysql.MySQLError as exc:
        print(f"ERROR {path.name}: {exc}", file=sys.stderr)
        sys.exit(1)
    finally:
        cur.close()
        conn.close()
    print(f"OK: {path.name} -> {database}")


if __name__ == "__main__":
    run_file("mtrbac", ROOT / "seed-test-data.sql")
    demo = ROOT / "seed-test-data-demo.sql"
    if demo.exists():
        run_file("mtrbac_demo", demo)