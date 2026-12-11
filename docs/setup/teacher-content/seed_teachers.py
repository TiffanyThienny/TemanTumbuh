"""
Loads the generated teacher content into a development database (human request 2026-12-10), Windows or Mac.

  1. `seed teacher` once per teacher of the manifest (password from the accounts file, passed to that one process
     as SEED_PASSWORD; never printed, never on a command line). An existing account is left unchanged.
  2. `seed materials` with the manifest (APPROVED materials, preview and main files differ).
  3. Clears the cache-aside keys tt:v1:* in the API's Redis so the new materials show at once.

The accounts file is local and gitignored (keep it under .tools/), JSON: [{"email": "...", "password": "..."}].
Needs an ACTIVE Admin in the database (`seed admin`).

Usage (repo root; DATABASE_URL and REDIS_URL of the target set in the environment, APP_ENV=development):
  python docs/setup/teacher-content/seed_teachers.py --accounts .tools/app-server/teachers.local.json \\
      --manifest .tools/teacher-content/out/manifest.json --expect-db temantumbuh_dev_utf8 --expect-port 5434 \\
      --storage-dir .tools/app-server/storage
"""
import argparse
import json
import os
import socket
import subprocess
import sys
from urllib.parse import urlparse

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
BACKEND = os.path.join(ROOT, "backend")


def seed(args, password=None):
    env = dict(os.environ)
    env.pop("SEED_PASSWORD", None)
    if password is not None:
        env["SEED_PASSWORD"] = password
    r = subprocess.run(["go", "run", "./cmd/seed"] + args, cwd=BACKEND, env=env, capture_output=True, text=True, encoding="utf-8")
    out = (r.stdout + r.stderr).strip()
    if password:
        out = out.replace(password, "***")  # belt and braces: the command never prints it
    return r.returncode, out


def flush_cache(redis_url):
    u = urlparse(redis_url)
    db = (u.path or "/0").strip("/") or "0"

    def cmd(sock, *args):
        sock.sendall(("*%d\r\n" % len(args) + "".join("$%d\r\n%s\r\n" % (len(a.encode()), a) for a in args)).encode())
        return sock.recv(1 << 20).decode(errors="replace")

    with socket.create_connection((u.hostname or "127.0.0.1", u.port or 6379), timeout=5) as s:
        if u.password:
            cmd(s, "AUTH", u.password)
        cmd(s, "SELECT", db)
        keys = [l for l in cmd(s, "KEYS", "tt:v1:*").split("\r\n") if l.startswith("tt:v1:")]
        if keys:
            cmd(s, "DEL", *keys)
        return len(keys)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--accounts", required=True)
    p.add_argument("--manifest", required=True)
    p.add_argument("--expect-db", required=True)
    p.add_argument("--expect-port", required=True)
    p.add_argument("--storage-dir", required=True)
    a = p.parse_args()
    for k in ("DATABASE_URL", "APP_ENV"):
        if not os.environ.get(k):
            sys.exit(f"{k} is not set")
    accounts = {x["email"].strip().lower(): x["password"] for x in json.load(open(a.accounts, encoding="utf-8"))}
    manifest = json.load(open(a.manifest, encoding="utf-8"))
    target = ["-expect-db", a.expect_db, "-expect-port", a.expect_port]
    failed = False
    for t in manifest["teachers"]:
        pw = accounts.get(t["email"].lower())
        if not pw:
            print("no password in the accounts file for", t["email"], "- skipped")
            failed = True
            continue
        code, out = seed(["teacher"] + target + ["-email", t["email"], "-name", t["name"], "-bio", t["bio"],
                                                 "-expertise", ",".join(t["expertise"]), "-qualifications", t["qualifications"]], pw)
        last = out.splitlines()[-1] if out else ""
        if code == 0:
            print("created  ", t["name"], t["email"])
        elif code == 3 and "already exists" in out:
            print("kept     ", t["name"], t["email"], "(account already exists, not changed)")
        else:
            print("FAILED   ", t["name"], t["email"], "->", last)
            failed = True
    code, out = seed(["materials"] + target + ["-manifest", os.path.abspath(a.manifest), "-storage-dir", os.path.abspath(a.storage_dir)])
    print(out)
    if code != 0:
        sys.exit(code)
    if os.environ.get("REDIS_URL"):
        try:
            print("cache keys cleared:", flush_cache(os.environ["REDIS_URL"]))
        except OSError as e:
            print("cache not cleared (", e, "); lists refresh when their cache expires")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
