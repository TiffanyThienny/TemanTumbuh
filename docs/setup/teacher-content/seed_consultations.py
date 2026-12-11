"""Give every TT-047 teacher an in-app Chat and an in-app Video Call service with their own weekly hours (Asia/Jakarta).

Goes through the public Teacher API (login, POST /teacher/services, PUT /teacher/availability), so every
backend rule applies. Re-running is safe: the service of each channel is updated in place, and the
availability is replaced with the same rules. Passwords are read from the gitignored accounts file and never
printed.

Usage (repo root, app server running):
  python docs/setup/teacher-content/seed_consultations.py --accounts .tools/app-server/teachers.local.json \\
      --api http://127.0.0.1:8090
"""

import argparse
import json
import sys
import urllib.error
import urllib.request

# weekday: 0 = Sunday ... 6 = Saturday (docs/api/api.md, /teacher/availability).
# Every teacher offers two services: an in-app Chat and an in-app Video Call (VC), each with its own hours.
# Rules of one day never overlap (the backend refuses that), whatever their channel.
C, V = "CHAT", "VIDEO_CALL"
PLAN = {
    "aulia.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Membaca Permulaan", "Chat 30 menit di aplikasi tentang cara mengenalkan huruf dan membaca permulaan di rumah.", 30, 45000),
            (V, "Video Call: Membaca Permulaan", "Video call 45 menit di aplikasi: Bu Aulia mencontohkan permainan huruf yang bisa langsung dicoba.", 45, 85000),
        ],
        "rules": [(1, "08:00", "11:00", C), (3, "08:00", "11:00", C), (5, "08:00", "10:00", V), (6, "09:00", "11:00", V)],
    },
    "bayu.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Berhitung & Logika", "Chat 30 menit di aplikasi tentang berhitung, pola dan logika awal lewat permainan sehari-hari.", 30, 50000),
            (V, "Video Call: Berhitung & Logika", "Video call 45 menit di aplikasi untuk menyusun permainan berhitung sesuai usia anak.", 45, 90000),
        ],
        "rules": [(2, "13:00", "16:00", C), (4, "13:00", "16:00", C), (6, "09:00", "12:00", V), (3, "19:00", "21:00", V)],
    },
    "citra.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Bercerita & Karakter", "Chat 30 menit di aplikasi tentang membacakan cerita dan membangun kebiasaan baik anak.", 30, 45000),
            (V, "Video Call: Bercerita & Karakter", "Video call 45 menit di aplikasi: latihan cara bercerita yang menarik untuk si kecil.", 45, 85000),
        ],
        "rules": [(1, "19:00", "21:00", C), (2, "19:00", "21:00", C), (0, "10:00", "12:00", V), (4, "19:00", "21:00", V)],
    },
    "dimas.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Motorik Halus & Seni", "Chat 30 menit di aplikasi tentang latihan motorik halus, mewarnai dan kegiatan kreatif.", 30, 45000),
            (V, "Video Call: Motorik Halus & Seni", "Video call 45 menit di aplikasi: Pak Dimas memperagakan kegiatan menggunting, melipat dan mewarnai.", 45, 80000),
        ],
        "rules": [(3, "15:00", "18:00", C), (4, "15:00", "18:00", C), (6, "15:00", "18:00", V), (0, "15:00", "17:00", V)],
    },
    "intan.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Musik & Gerak", "Chat 30 menit di aplikasi tentang lagu, irama dan gerak untuk belajar sambil bermain.", 30, 40000),
            (V, "Video Call: Musik & Gerak", "Video call 45 menit di aplikasi: bernyanyi dan bergerak bersama Bu Intan sambil orang tua mendampingi.", 45, 80000),
        ],
        "rules": [(1, "16:00", "19:00", C), (5, "16:00", "19:00", C), (6, "08:00", "10:00", V), (2, "16:00", "18:00", V)],
    },
    "nadia.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Sains Anak", "Chat 30 menit di aplikasi tentang mengenalkan alam sekitar dan pengamatan sederhana.", 30, 50000),
            (V, "Video Call: Sains Anak", "Video call 45 menit di aplikasi: percobaan sains sederhana dengan bahan di rumah.", 45, 90000),
        ],
        "rules": [(2, "09:00", "12:00", C), (3, "09:00", "12:00", C), (4, "09:00", "11:00", V), (5, "13:00", "15:00", V)],
    },
    "reza.temantumbuh@gmail.com": {
        "services": [
            (C, "Chat: Bahasa Inggris Anak", "Chat 30 menit di aplikasi tentang mengenalkan kosakata bahasa Inggris lewat cerita dan rutinitas.", 30, 55000),
            (V, "Video Call: Bahasa Inggris Anak", "Video call 45 menit di aplikasi: latihan kosakata dan lagu bahasa Inggris bersama Pak Reza.", 45, 95000),
        ],
        "rules": [(1, "19:30", "21:30", C), (2, "19:30", "21:30", C), (3, "19:30", "21:30", V), (6, "13:00", "15:00", V)],
    },
}


def call(api, method, path, body=None, token=None):
    req = urllib.request.Request(api + "/api/v1" + path, method=method,
                                 data=None if body is None else json.dumps(body).encode())
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw)
        except ValueError:
            return e.code, None


def unwrap(body):
    return body.get("data", body) if isinstance(body, dict) else body


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--accounts", required=True)
    p.add_argument("--api", default="http://127.0.0.1:8090")
    a = p.parse_args()
    accounts = {x["email"].strip().lower(): x["password"] for x in json.load(open(a.accounts, encoding="utf-8"))}
    failed = False
    for email, plan in PLAN.items():
        pw = accounts.get(email)
        if not pw:
            print(f"skip    {email}: no password in accounts file"); failed = True; continue
        st, body = call(a.api, "POST", "/auth/login", {"email": email, "password": pw})
        if st != 200:
            print(f"fail    {email}: login {st}"); failed = True; continue
        d = unwrap(body)
        token = d.get("access_token") or (d.get("tokens") or {}).get("access_token")
        st, body = call(a.api, "GET", "/teacher/services", token=token)
        services = unwrap(body) or []
        if isinstance(services, dict):
            services = services.get("items", [])
        done = []
        for channel, title, desc, minutes, price in plan["services"]:
            fields = {"title": title, "description": desc, "duration_minutes": minutes, "price": price, "channel": channel}
            # One service per channel: an existing one of that channel (also an older CHAT-default one) is updated.
            same = [x for x in services if x.get("channel") == channel and not x.get("is_suspended")]
            if same:
                st, body = call(a.api, "PATCH", f"/teacher/services/{same[0]['id']}", dict(fields, is_active=True), token)
                done.append(f"{channel} updated" if st == 200 else f"{channel} PATCH {st}")
            else:
                st, body = call(a.api, "POST", "/teacher/services", fields, token)
                done.append(f"{channel} created" if st == 201 else f"{channel} POST {st}")
            if st not in (200, 201):
                failed = True
        rules = [{"weekday": w, "start_time": s, "end_time": e, "channel": ch} for w, s, e, ch in plan["rules"]]
        st, body = call(a.api, "PUT", "/teacher/availability", {"rules": rules}, token)
        if st != 200:
            print(f"fail    {email}: availability {st} {(body or {}).get('error', {}).get('code')}"); failed = True; continue
        print(f"ok      {email}: {', '.join(done)}, {len(rules)} availability rules")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
