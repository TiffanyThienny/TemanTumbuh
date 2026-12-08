"""
TT-042: replaces ALL marketplace materials in the DEMO database with the generated real content.

Human decision 2026-12-08: delete the old (dummy) materials together with their order/payment/entitlement/commission
history; teacher and parent accounts stay. Only database temantumbuh_demo on 127.0.0.1:5432 and storage
.tools/devstorage-demo are touched; a pg_dump backup is written first.

Usage (repo root, PGPASSWORD set in the shell; never printed):
  python docs/setup/demo-content/load_demo.py .tools/demo-content/out --confirm-replace-demo-materials
"""
import datetime
import json
import os
import secrets
import shutil
import socket
import subprocess
import sys

DB, HOST, PORT = "temantumbuh_demo", "127.0.0.1", "5432"
PG_BIN = r"C:\Program Files\PostgreSQL\18\bin"
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
STORAGE = os.path.join(ROOT, ".tools", "devstorage-demo")
EXT = {"application/pdf": "pdf", "video/mp4": "mp4", "audio/mpeg": "mp3", "image/png": "png"}


def psql(sql):
    # Through a UTF-8 file: Windows would re-encode a -c argument (en dashes, accents) to the ANSI code page.
    path = os.path.join(ROOT, ".tools", "demo-content", "_load.sql")
    with open(path, "w", encoding="utf-8") as f:
        f.write(sql)
    env = dict(os.environ, PGCLIENTENCODING="UTF8")
    r = subprocess.run([os.path.join(PG_BIN, "psql.exe"), "-h", HOST, "-p", PORT, "-U", "postgres", "-d", DB,
                        "-v", "ON_ERROR_STOP=1", "-At", "-f", path], capture_output=True, text=True, encoding="utf-8", env=env)
    if r.returncode != 0:
        sys.exit("psql failed: " + r.stderr.strip())
    return [l for l in r.stdout.splitlines() if l]


def q(s):
    return "'" + str(s).replace("'", "''") + "'"


def store(path, area, mime):
    key = f"{area}/{secrets.token_hex(16)}.{EXT[mime]}"
    dst = os.path.join(STORAGE, *key.split("/"))
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(path, dst)
    return key, os.path.getsize(dst)


def redis_flush_cache(db=1):
    """Cache-aside keys only (tt:v1:*) in the demo Redis index; a miss just reloads from PostgreSQL."""
    def cmd(sock, *args):
        sock.sendall(("*%d\r\n" % len(args) + "".join("$%d\r\n%s\r\n" % (len(a.encode()), a) for a in args)).encode())
        return sock.recv(1 << 20).decode(errors="replace")
    with socket.create_connection(("127.0.0.1", 6379), timeout=5) as s:
        cmd(s, "SELECT", str(db))
        keys = [l for l in cmd(s, "KEYS", "tt:v1:*").split("\r\n") if l.startswith("tt:v1:")]
        if keys:
            cmd(s, "DEL", *keys)
        return len(keys)


def main():
    if len(sys.argv) < 3 or sys.argv[2] != "--confirm-replace-demo-materials":
        sys.exit(__doc__)
    out = os.path.abspath(sys.argv[1])
    manifest = json.load(open(os.path.join(out, "manifest.json"), encoding="utf-8"))
    if psql("select current_database()") != [DB]:
        sys.exit("refused: not the demo database")

    backup = os.path.join(ROOT, ".tools", "backups", f"{DB}-before-tt042-{datetime.datetime.now():%Y%m%d-%H%M%S}.dump")
    os.makedirs(os.path.dirname(backup), exist_ok=True)
    subprocess.run([os.path.join(PG_BIN, "pg_dump.exe"), "-h", HOST, "-p", PORT, "-U", "postgres", "-Fc", "-f", backup, DB], check=True)
    print("backup", backup, os.path.getsize(backup), "bytes")

    old_keys = psql("select storage_key from material_files")
    teachers = dict(l.split("|") for l in psql("select name, id from users where role='TEACHER' and status='ACTIVE'"))
    cats = dict(l.split("|") for l in psql("select name, id from categories"))

    stmts = ["BEGIN",
             "CREATE TEMP TABLE old_orders ON COMMIT DROP AS SELECT DISTINCT order_id AS id FROM order_items WHERE material_id IS NOT NULL",
             "DELETE FROM commissions WHERE order_id IN (SELECT id FROM old_orders)",
             "DELETE FROM refunds WHERE order_id IN (SELECT id FROM old_orders)",
             "DELETE FROM entitlements WHERE order_id IN (SELECT id FROM old_orders) OR material_id IS NOT NULL",
             "DELETE FROM orders WHERE id IN (SELECT id FROM old_orders)",
             "DELETE FROM materials"]
    new_keys = []
    for i, m in enumerate(manifest):
        t = teachers.get(m["teacher"])
        c = cats.get(m["category"])
        if not t or not c:
            sys.exit(f"missing teacher/category for {m['slug']}")
        mk, ms = store(m["main"], "private", m["main_mime"])
        pk, ps = store(m["preview"], "private", m["preview_mime"])
        ck, cs = store(m["cover"], "public", "image/png")
        new_keys.extend([mk, pk, ck])
        mid = f"(SELECT id FROM materials WHERE title={q(m['title'])})"
        stmts.append(
            "INSERT INTO materials (teacher_id, category_id, title, description, language, material_type, price, subscription_eligible, "
            "status, featured, published_at) VALUES "
            f"({q(t)}, {q(c)}, {q(m['title'])}, {q(m['description'])}, 'id', {q(m['material_type'])}, {m['price']}, "
            f"{'true' if m['subscription_eligible'] else 'false'}, 'APPROVED', {'true' if i % 4 == 0 else 'false'}, now() - interval '{i} hours')")
        for kind, key, name, mime, size in [
            ("MAIN", mk, os.path.basename(m["main"]), m["main_mime"], ms),
            ("PREVIEW", pk, os.path.basename(m["preview"]), m["preview_mime"], ps),
            ("COVER", ck, os.path.basename(m["cover"]), "image/png", cs),
        ]:
            stmts.append("INSERT INTO material_files (material_id, kind, storage_key, original_name, mime_type, size_bytes) VALUES "
                         f"({mid}, {q(kind)}, {q(key)}, {q(name)}, {q(mime)}, {size})")
    stmts.append("COMMIT")
    psql(";\n".join(stmts))

    removed = 0
    for k in old_keys:
        p = os.path.join(STORAGE, *k.split("/"))
        if os.path.isfile(p):
            os.remove(p)
            removed += 1
    print("materials now:", psql("select count(*) from materials")[0], "| old files removed:", removed,
          "| cache keys cleared:", redis_flush_cache())


if __name__ == "__main__":
    main()
