"""TC-128: tenantA menu tree node count via HTTP API."""
import json
import os
import urllib.request

BASE = "http://127.0.0.1:8090/api"
PWD = os.environ.get("MT_MYSQL_PASSWORD", "Yxl06@@Mysql")


def post(path, body, headers=None):
    h = {"Content-Type": "application/json", "Accept": "application/json"}
    if headers:
        h.update(headers)
    req = urllib.request.Request(
        BASE + path,
        data=json.dumps(body).encode("utf-8"),
        headers=h,
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def get(path, headers):
    req = urllib.request.Request(
        BASE + path, headers={**headers, "Accept": "application/json"}, method="GET"
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def count_nodes(nodes):
    if not isinstance(nodes, list):
        return 0
    total = 0
    for n in nodes:
        total += 1
        total += count_nodes(n.get("children"))
    return total


def main():
    login = post(
        "/auth/login",
        {"tenantCode": "tenantA", "username": "a_admin", "password": "Test@1234"},
    )
    if login.get("code") != "00000":
        raise SystemExit(f"login failed: {login}")
    sid = login["data"]["sessionId"]
    tree = get("/system/menu/tree", {"Authorization": f"Session {sid}"})
    if tree.get("code") != "00000":
        raise SystemExit(f"tree failed: {tree}")
    n = count_nodes(tree.get("data"))
    print(f"menu_tree_nodes={n}")
    if n != 63:
        raise SystemExit(f"EXPECTED 63 got {n}")
    print("UI-01 PASS")


if __name__ == "__main__":
    main()