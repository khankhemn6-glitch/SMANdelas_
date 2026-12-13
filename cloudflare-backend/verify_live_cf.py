import json
from urllib.error import HTTPError
from urllib.request import Request, urlopen

BASE = "https://smandelas-cbt.smandelas-batam.workers.dev"

def call(path, method="GET", payload=None):
    data = None
    headers = {"User-Agent": "SMANDELAS-Verify/1.0"}
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urlopen(req, timeout=15) as r:
            body = r.read().decode("utf-8")
            if r.headers.get("Content-Type", "").startswith("text/html"):
                return r.status, body
            return r.status, json.loads(body)
    except HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw}

c, html = call("/")
print("DASHBOARD HTML:", c, "has SMAN 18 Batam:", "SMAN 18 Batam" in html, "has SMKN 15:", "SMKN 15" in html, "has test123:", "test123" in html)
assert c == 200 and "SMAN 18 Batam" in html and "SMKN 15" not in html and "test123" in html

c, h = call("/api/health")
print("HEALTH:", c, h)
assert c == 200 and h["students"] == 1 and h["teachers"] == 1

c, s = call("/api/student/login", "POST", {"nisn": "5", "pin": "5", "device_id": "smandelas-verify-dev"})
print("STUDENT LOGIN:", c, s.get("nisn"), s.get("name"), s.get("school"), s.get("status"))
assert c == 200 and s.get("nisn") == "5"
st_tok = s["session_token"]

c, w1 = call("/api/student/status", "POST", {"session_token": st_tok, "status": "WARNING", "mapel": "Ujian SMAN 18 Batam (TEST123)", "reason": "Peringatan 1/3: Membuka jendela lain"})
print("WARNING 1:", c, w1)
assert c == 200 and w1["status"] == "WORKING" and w1["warning_count"] == 1

c, w2 = call("/api/student/status", "POST", {"session_token": st_tok, "status": "WARNING", "mapel": "Ujian SMAN 18 Batam (TEST123)", "reason": "Peringatan 2/3: Layar dijeda"})
print("WARNING 2:", c, w2)
assert c == 200 and w2["status"] == "WORKING" and w2["warning_count"] == 2

c, t = call("/api/teacher/login", "POST", {"username": "test123", "pin": "123456"})
print("TEACHER LOGIN:", c, t.get("username"), t.get("display_name"))
assert c == 200
t_tok = t["teacher_token"]

c, d1 = call(f"/api/teacher/dashboard?teacher_token={t_tok}")
st0 = d1["students"][0]
print("DASHBOARD AFTER WARN 2:", st0["status"], "warnings=", st0["warning_count"], "reason=", st0["lock_reason"], "logs=", len(d1["recent_logs"]))
assert c == 200 and st0["status"] == "WORKING" and st0["warning_count"] == 2 and len(d1["recent_logs"]) == 2

c, lk = call("/api/student/status", "POST", {"session_token": st_tok, "status": "LOCKED", "mapel": "Ujian SMAN 18 Batam (TEST123)", "reason": "Peringatan 3/3 (ALARM): Keluar aplikasi"})
print("WARNING 3 LOCKED:", c, lk)
assert c == 200 and lk["status"] == "LOCKED"

c, d2 = call(f"/api/teacher/dashboard?teacher_token={t_tok}&status=LOCKED")
unlock_code = d2["students"][0]["unlock_code"]
print("DASHBOARD AFTER WARN 3:", d2["students"][0]["status"], "warnings=", d2["students"][0]["warning_count"], "unlock_code_len=", len(unlock_code))
assert c == 200 and len(unlock_code) == 6 and d2["students"][0]["warning_count"] == 3

c, u = call("/api/student/verify-unlock", "POST", {"session_token": st_tok, "unlock_code": unlock_code})
print("VERIFY UNLOCK:", c, u)
assert c == 200 and u["status"] == "WORKING"

c, tok_res = call(f"/api/teacher/tokens?teacher_token={t_tok}&nocache=1")
print("TEACHER TOKENS:", c, tok_res)
assert c == 200 and any(it["token"] == "TEST123" for it in tok_res["items"])

c, rs = call("/api/teacher/reset-session", "POST", {"teacher_token": t_tok})
print("RESET SESSION CLEANUP:", c, rs)
assert c == 200
print("ALL SMANDELAS CLOUDFLARE LIVE CHECKS PASSED!")
