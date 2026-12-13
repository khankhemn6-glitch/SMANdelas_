import { DASHBOARD_HTML } from "./dashboardHtml.js";

const SHEET_CSV_URL =
  "https://spreadsheet.google.com/tq?tqx=out:csv&key=1D-0lT5ncoVGOS9mqChRRgdkrKnzhviLVmvM1B1ILQ1A&gid=0&tq=select%20*";

const VALID_STATUSES = new Set(["NOT_JOINED", "LOBBY", "WORKING", "WARNING", "LOCKED", "FINISHED"]);

function jsonResp(payload, status = 200) {
  return Response.json(payload, {
    status,
    headers: { "Cache-Control": "no-store" },
  });
}

function nowWibTime() {
  const wib = new Date(Date.now() + 7 * 3600 * 1000);
  return wib.toISOString().slice(11, 19);
}

function randomToken(bytes = 24) {
  const buf = new Uint8Array(bytes);
  crypto.getRandomValues(buf);
  let out = "";
  for (let i = 0; i < buf.length; i++) {
    out += buf[i].toString(16).padStart(2, "0");
  }
  return out;
}

function randomSixDigitCode() {
  const limit = 900000;
  const maxUnbiased = Math.floor(0xffffffff / limit) * limit;
  const arr = new Uint32Array(1);
  while (true) {
    crypto.getRandomValues(arr);
    if (arr[0] < maxUnbiased) {
      return String(100000 + (arr[0] % limit));
    }
  }
}

async function constantTimeEqual(a, b) {
  const enc = new TextEncoder();
  const [ha, hb] = await Promise.all([
    crypto.subtle.digest("SHA-256", enc.encode(String(a))),
    crypto.subtle.digest("SHA-256", enc.encode(String(b))),
  ]);
  return crypto.subtle.timingSafeEqual(ha, hb);
}

function parseCsv(text) {
  const rows = [];
  let row = [];
  let field = "";
  let inQuotes = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (inQuotes) {
      if (ch === '"') {
        if (i + 1 < text.length && text[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === ",") {
      row.push(field);
      field = "";
    } else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && i + 1 < text.length && text[i + 1] === "\n") i++;
      row.push(field);
      rows.push(row);
      row = [];
      field = "";
    } else {
      field += ch;
    }
  }
  if (field.length > 0 || row.length > 0) {
    row.push(field);
    rows.push(row);
  }
  return rows;
}

async function readJsonBody(request) {
  const cl = Number(request.headers.get("Content-Length") || "0");
  if (cl > 65536) return null;
  try {
    const data = await request.json();
    return data && typeof data === "object" && !Array.isArray(data) ? data : null;
  } catch {
    return null;
  }
}

function parseAllowedRombels(raw) {
  const s = String(raw || "").trim();
  if (s.toUpperCase() === "ALL") return null;
  return new Set(
    s
      .split(",")
      .map((x) => x.trim().toUpperCase())
      .filter(Boolean)
  );
}

async function handleHealth(env) {
  const sRow = await env.DB.prepare("SELECT COUNT(*) AS cnt FROM students").first();
  const tRow = await env.DB.prepare("SELECT COUNT(*) AS cnt FROM teachers").first();
  return jsonResp({
    ok: true,
    school: "SMAN 18 BATAM",
    students: Number(sRow?.cnt || 0),
    teachers: Number(tRow?.cnt || 0),
    region: "cloudflare-d1-apac",
  });
}

async function handleStudentLogin(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const nisn = String(data.nisn || "").trim();
  const pin = String(data.pin || "").trim();
  const deviceId = String(data.device_id || "").trim() || "unknown-device";
  if (!nisn || !pin) {
    return jsonResp({ ok: false, error: "NISN dan PIN wajib diisi." }, 400);
  }

  const row = await env.DB.prepare("SELECT * FROM students WHERE nisn = ?").bind(nisn).first();
  if (!row || !(await constantTimeEqual(row.pin, pin))) {
    return jsonResp({ ok: false, error: "NISN atau PIN salah." }, 401);
  }

  if ((row.status === "WORKING" || row.status === "LOCKED") && row.device_id && row.device_id !== deviceId) {
    return jsonResp(
      {
        ok: false,
        error: "Akun ini sedang aktif/terkunci di perangkat lain. Hubungi pengawas untuk Reset Perangkat.",
      },
      409
    );
  }

  const token = randomToken(24);
  const nextStatus = row.status === "LOCKED" ? "LOCKED" : "LOBBY";
  const nowSec = Math.floor(Date.now() / 1000);

  await env.DB.prepare(
    "UPDATE students SET status = ?, device_id = ?, session_token = ?, last_seen = ? WHERE nisn = ?"
  )
    .bind(nextStatus, deviceId, token, nowSec, nisn)
    .run();

  return jsonResp({
    ok: true,
    session_token: token,
    nisn: row.nisn,
    name: row.name,
    school: row.school,
    level: row.level,
    rombel: row.rombel,
    grade: Number(row.grade || 11),
    status: nextStatus,
    lock_reason: nextStatus === "LOCKED" ? row.lock_reason : "",
    lock_time: nextStatus === "LOCKED" ? row.lock_time : "",
  });
}

async function handleStudentStatus(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const tok = String(data.session_token || "").trim();
  const st = String(data.status || "").trim().toUpperCase();
  const mapel = String(data.mapel || "").trim();
  const reason = String(data.reason || "").trim();

  if (!tok || !VALID_STATUSES.has(st)) {
    return jsonResp({ ok: false, error: "Token sesi atau status tidak valid." }, 400);
  }

  const row = await env.DB.prepare("SELECT * FROM students WHERE session_token = ?").bind(tok).first();
  if (!row) {
    return jsonResp({ ok: false, error: "Sesi siswa tidak ditemukan." }, 401);
  }

  if (row.status === "LOCKED" && st !== "LOCKED") {
    return jsonResp(
      {
        ok: false,
        status: "LOCKED",
        lock_reason: row.lock_reason,
        error: "Ujian terkunci. Masukkan Kode Unlock dari pengawas.",
      },
      423
    );
  }

  const nowSec = Math.floor(Date.now() / 1000);
  let nextMapel = mapel || row.active_mapel;
  if (st === "LOBBY" && !mapel) {
    nextMapel = "";
  }

  // Non-locking warning (1x & 2x): recorded for Dashboard Guru without locking student
  if (st === "WARNING") {
    const cleanWarn = reason || "Aktivitas mencurigakan terdeteksi";
    const warnTime = nowWibTime();
    const warnCount = Number(row.warning_count || 0) + 1;

    await env.DB.batch([
      env.DB.prepare(
        `UPDATE students
         SET status = 'WORKING', active_mapel = ?, lock_reason = ?, lock_time = ?,
             warning_count = ?, last_seen = ?
         WHERE nisn = ?`
      ).bind(nextMapel, cleanWarn, warnTime, warnCount, nowSec, row.nisn),
      env.DB.prepare(
        `INSERT INTO violation_logs (nisn, student_name, rombel, event_type, detail, created_at)
         VALUES (?, ?, ?, 'WARNING', ?, ?)`
      ).bind(row.nisn, row.name, row.rombel, cleanWarn, warnTime),
    ]);

    return jsonResp({ ok: true, status: "WORKING", warning_count: warnCount, warning_time: warnTime });
  }

  if (st === "LOCKED") {
    const unlockCode = row.status === "LOCKED" && row.unlock_code ? row.unlock_code : randomSixDigitCode();
    const cleanReason = reason || "Pelanggaran keamanan terdeteksi";
    const lockTime = nowWibTime();
    const warnCount = Number(row.warning_count || 0) + (row.status === "LOCKED" ? 0 : 1);

    await env.DB.batch([
      env.DB.prepare(
        `UPDATE students
         SET status = 'LOCKED', active_mapel = ?, unlock_code = ?, lock_reason = ?,
             lock_time = ?, warning_count = ?, remote_unlocked = 0, last_seen = ?
         WHERE nisn = ?`
      ).bind(nextMapel, unlockCode, cleanReason, lockTime, warnCount, nowSec, row.nisn),
      env.DB.prepare(
        `INSERT INTO violation_logs (nisn, student_name, rombel, event_type, detail, created_at)
         VALUES (?, ?, ?, 'LOCKED', ?, ?)`
      ).bind(row.nisn, row.name, row.rombel, cleanReason, lockTime),
    ]);

    return jsonResp({ ok: true, status: "LOCKED", lock_time: lockTime });
  }

  const remoteFlag = st === "WORKING" ? 0 : Number(row.remote_unlocked || 0);
  await env.DB.prepare(
    "UPDATE students SET status = ?, active_mapel = ?, remote_unlocked = ?, last_seen = ? WHERE nisn = ?"
  )
    .bind(st, nextMapel, remoteFlag, nowSec, row.nisn)
    .run();

  return jsonResp({ ok: true, status: st });
}

async function handleVerifyUnlock(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const tok = String(data.session_token || "").trim();
  const code = String(data.unlock_code || "").replace(/\s+/g, "").trim();
  if (!tok || !code) {
    return jsonResp({ ok: false, error: "Kode buka kunci wajib diisi." }, 400);
  }

  const row = await env.DB.prepare("SELECT * FROM students WHERE session_token = ?").bind(tok).first();
  if (!row) {
    return jsonResp({ ok: false, error: "Sesi siswa tidak ditemukan." }, 401);
  }
  if (row.status !== "LOCKED") {
    return jsonResp({ ok: true, status: row.status });
  }

  if (!row.unlock_code || !(await constantTimeEqual(row.unlock_code, code))) {
    return jsonResp({ ok: false, error: "Kode buka kunci dari pengawas salah." }, 403);
  }

  const nowSec = Math.floor(Date.now() / 1000);
  await env.DB.batch([
    env.DB.prepare(
      `UPDATE students
       SET status = 'WORKING', unlock_code = '', lock_reason = '', lock_time = '',
           unlock_count = unlock_count + 1, remote_unlocked = 0, last_seen = ?
       WHERE nisn = ?`
    ).bind(nowSec, row.nisn),
    env.DB.prepare(
      `INSERT INTO violation_logs (nisn, student_name, rombel, event_type, detail, created_at)
       VALUES (?, ?, ?, 'UNLOCKED_BY_CODE', 'Siswa memasukkan kode pengawas', ?)`
    ).bind(row.nisn, row.name, row.rombel, nowWibTime()),
  ]);

  return jsonResp({ ok: true, status: "WORKING" });
}

async function handleStudentPoll(url, env) {
  const tok = String(url.searchParams.get("session_token") || "").trim();
  if (!tok) return jsonResp({ ok: false, error: "session_token kosong." }, 400);

  const row = await env.DB.prepare("SELECT * FROM students WHERE session_token = ?").bind(tok).first();
  if (!row) return jsonResp({ ok: false, error: "Sesi siswa tidak ditemukan." }, 401);

  return jsonResp({
    ok: true,
    status: row.status,
    remote_unlocked: Boolean(row.remote_unlocked),
    lock_reason: row.status === "LOCKED" ? row.lock_reason : "",
    lock_time: row.status === "LOCKED" ? row.lock_time : "",
  });
}

async function handleTeacherLogin(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const username = String(data.username || "").trim().toLowerCase();
  const pin = String(data.pin || "").trim();
  if (!username || !pin) {
    return jsonResp({ ok: false, error: "Username dan PIN wajib diisi." }, 400);
  }

  const row = await env.DB.prepare("SELECT * FROM teachers WHERE username = ?").bind(username).first();
  if (!row || !(await constantTimeEqual(row.pin, pin))) {
    return jsonResp({ ok: false, error: "Username atau PIN pengawas salah." }, 401);
  }

  const existingToken = String(row.token || "").trim();
  const tok = existingToken || randomToken(24);
  if (!existingToken) {
    await env.DB.prepare("UPDATE teachers SET token = ? WHERE username = ?").bind(tok, username).run();
  }

  return jsonResp({
    ok: true,
    teacher_token: tok,
    username: row.username,
    display_name: row.display_name,
    rombels: row.rombels,
  });
}

async function getTeacherFromToken(tok, env) {
  const clean = String(tok || "").trim();
  if (!clean) return null;
  return env.DB.prepare("SELECT * FROM teachers WHERE token = ?").bind(clean).first();
}

async function handleTeacherDashboard(url, env) {
  const tok = url.searchParams.get("teacher_token") || "";
  const teacher = await getTeacherFromToken(tok, env);
  if (!teacher) return jsonResp({ ok: false, error: "Sesi pengawas tidak valid." }, 401);

  const allowed = parseAllowedRombels(teacher.rombels);
  const [{ results }, { results: logRows }] = await Promise.all([
    env.DB.prepare("SELECT * FROM students").all(),
    env.DB.prepare("SELECT nisn, student_name, rombel, event_type, detail, created_at FROM violation_logs ORDER BY id DESC LIMIT 15").all(),
  ]);

  const scoped = [];
  const rombelSet = new Set();
  for (const r of results || []) {
    const rb = String(r.rombel || "").toUpperCase();
    if (allowed && !allowed.has(rb)) continue;
    scoped.push(r);
    rombelSet.add(r.rombel);
  }

  const rf = String(url.searchParams.get("rombel") || "").trim().toUpperCase();
  const rombelScoped = rf && rf !== "ALL"
    ? scoped.filter((r) => String(r.rombel).toUpperCase() === rf)
    : scoped;

  const summary = {
    total: rombelScoped.length,
    not_joined: rombelScoped.filter((r) => r.status === "NOT_JOINED").length,
    lobby: rombelScoped.filter((r) => r.status === "LOBBY").length,
    working: rombelScoped.filter((r) => r.status === "WORKING").length,
    locked: rombelScoped.filter((r) => r.status === "LOCKED").length,
    finished: rombelScoped.filter((r) => r.status === "FINISHED").length,
  };

  const sf = String(url.searchParams.get("status") || "").trim().toUpperCase();
  const qf = String(url.searchParams.get("q") || "").trim().toLowerCase();
  const nowSec = Math.floor(Date.now() / 1000);

  const filtered = [];
  for (const r of rombelScoped) {
    if (sf && sf !== "ALL") {
      if (sf === "LOBBY_IDLE") {
        if (!["LOBBY", "NOT_JOINED", "FINISHED"].includes(r.status)) continue;
      } else if (String(r.status).toUpperCase() !== sf) {
        continue;
      }
    }
    if (qf && !String(r.name).toLowerCase().includes(qf) && !String(r.nisn).toLowerCase().includes(qf)) {
      continue;
    }
    const lastSeen = Number(r.last_seen || 0);
    filtered.push({
      nisn: r.nisn,
      name: r.name,
      school: r.school,
      level: r.level,
      rombel: r.rombel,
      status: r.status,
      active_mapel: r.active_mapel || "",
      unlock_code: r.status === "LOCKED" ? r.unlock_code || "" : "",
      lock_reason: r.lock_reason || "",
      lock_time: r.lock_time || "",
      unlock_count: Number(r.unlock_count || 0),
      warning_count: Number(r.warning_count || 0),
      has_device: Boolean(r.device_id),
      last_seen_sec_ago: lastSeen > 0 ? Math.max(0, nowSec - lastSeen) : -1,
    });
  }

  const prio = { LOCKED: 0, WORKING: 1, LOBBY: 2, FINISHED: 3, NOT_JOINED: 4 };
  filtered.sort((a, b) => {
    const dp = (prio[a.status] ?? 9) - (prio[b.status] ?? 9);
    if (dp !== 0) return dp;
    const dr = String(a.rombel).localeCompare(String(b.rombel));
    if (dr !== 0) return dr;
    return String(a.name).localeCompare(String(b.name));
  });

  return jsonResp({
    ok: true,
    teacher: {
      username: teacher.username,
      display_name: teacher.display_name,
      rombels: teacher.rombels,
    },
    available_rombels: Array.from(rombelSet).sort(),
    summary,
    students: filtered,
    recent_logs: logRows || [],
  });
}

async function handleTeacherUnlock(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const teacher = await getTeacherFromToken(data.teacher_token, env);
  if (!teacher) return jsonResp({ ok: false, error: "Sesi pengawas tidak valid." }, 401);

  const nisn = String(data.nisn || "").trim();
  const row = await env.DB.prepare("SELECT * FROM students WHERE nisn = ?").bind(nisn).first();
  if (!row) return jsonResp({ ok: false, error: "Siswa tidak ditemukan." }, 404);

  const allowed = parseAllowedRombels(teacher.rombels);
  if (allowed && !allowed.has(String(row.rombel).toUpperCase())) {
    return jsonResp({ ok: false, error: "Siswa di luar rombel pengawasan Anda." }, 403);
  }

  const nowSec = Math.floor(Date.now() / 1000);
  await env.DB.batch([
    env.DB.prepare(
      `UPDATE students
       SET status = 'WORKING', unlock_code = '', lock_reason = '', lock_time = '',
           unlock_count = unlock_count + 1, remote_unlocked = 1, last_seen = ?
       WHERE nisn = ?`
    ).bind(nowSec, nisn),
    env.DB.prepare(
      `INSERT INTO violation_logs (nisn, student_name, rombel, event_type, detail, created_at)
       VALUES (?, ?, ?, 'UNLOCKED_REMOTE', ?, ?)`
    ).bind(row.nisn, row.name, row.rombel, `Dibuka langsung oleh ${teacher.username}`, nowWibTime()),
  ]);

  return jsonResp({ ok: true, nisn, status: "WORKING" });
}

async function handleTeacherResetDevice(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const teacher = await getTeacherFromToken(data.teacher_token, env);
  if (!teacher) return jsonResp({ ok: false, error: "Sesi pengawas tidak valid." }, 401);

  const nisn = String(data.nisn || "").trim();
  const row = await env.DB.prepare("SELECT * FROM students WHERE nisn = ?").bind(nisn).first();
  if (!row) return jsonResp({ ok: false, error: "Siswa tidak ditemukan." }, 404);

  const allowed = parseAllowedRombels(teacher.rombels);
  if (allowed && !allowed.has(String(row.rombel).toUpperCase())) {
    return jsonResp({ ok: false, error: "Siswa di luar rombel pengawasan Anda." }, 403);
  }

  const resetLock = Boolean(data.reset_lock);
  const fullReset = resetLock || row.status !== "LOCKED";
  const nextStatus = fullReset ? "NOT_JOINED" : "LOCKED";
  const nextUnlock = fullReset ? "" : row.unlock_code;

  await env.DB.batch([
    fullReset
      ? env.DB.prepare(
          `UPDATE students
           SET device_id = '', session_token = '', status = 'NOT_JOINED',
               active_mapel = '', unlock_code = '', lock_reason = '', lock_time = '',
               warning_count = 0, unlock_count = 0, remote_unlocked = 0, last_seen = 0
           WHERE nisn = ?`
        ).bind(nisn)
      : env.DB.prepare(
          `UPDATE students
           SET device_id = '', session_token = '', status = ?, unlock_code = ?, remote_unlocked = 0
           WHERE nisn = ?`
        ).bind(nextStatus, nextUnlock, nisn),
    env.DB.prepare(
      `INSERT INTO violation_logs (nisn, student_name, rombel, event_type, detail, created_at)
       VALUES (?, ?, ?, 'DEVICE_RESET', ?, ?)`
    ).bind(row.nisn, row.name, row.rombel, `Reset perangkat oleh ${teacher.username}`, nowWibTime()),
  ]);

  return jsonResp({ ok: true, nisn, status: nextStatus });
}

async function handleTeacherResetSession(request, env) {
  const data = await readJsonBody(request);
  if (!data) return jsonResp({ ok: false, error: "JSON tidak valid." }, 400);

  const teacher = await getTeacherFromToken(data.teacher_token, env);
  if (!teacher) return jsonResp({ ok: false, error: "Sesi pengawas tidak valid." }, 401);
  if (String(teacher.rombels || "").trim().toUpperCase() !== "ALL") {
    return jsonResp({ ok: false, error: "Hanya Koordinator (test123) yang dapat reset sesi ujian." }, 403);
  }

  await env.DB.batch([
    env.DB.prepare(
      `UPDATE students
       SET status = 'NOT_JOINED', active_mapel = '', device_id = '', session_token = '',
           unlock_code = '', lock_reason = '', lock_time = '', warning_count = 0, unlock_count = 0,
           remote_unlocked = 0, last_seen = 0`
    ),
    env.DB.prepare("DELETE FROM violation_logs"),
  ]);

  return jsonResp({ ok: true, message: "Semua status siswa dan log pelanggaran direset ke sesi baru." });
}

async function handleTeacherTokens(url, env, ctx) {
  const teacher = await getTeacherFromToken(url.searchParams.get("teacher_token"), env);
  if (!teacher) return jsonResp({ ok: false, error: "Sesi pengawas tidak valid." }, 401);

  const cache = caches.default;
  const cacheKey = new Request("https://smandelas-batam-internal.cache/sheet-tokens-v2");
  const nocache = url.searchParams.get("nocache") === "1";

  if (!nocache) {
    const cached = await cache.match(cacheKey);
    if (cached) {
      return cached;
    }
  }

  const resp = await fetch(SHEET_CSV_URL, {
    redirect: "follow",
    headers: { Accept: "text/csv" },
  });
  if (!resp.ok) {
    return jsonResp({ ok: false, error: `Gagal memuat token dari Spreadsheet (HTTP ${resp.status}).` }, 502);
  }

  const csvText = await resp.text();
  const rows = parseCsv(csvText);
  const items = [];
  for (let i = 1; i < rows.length; i++) {
    const r = rows[i];
    if (!r || r.length < 2) continue;

    if (r.length >= 7 && (r[6] || "").trim().startsWith("https://")) {
      const mapel = (r[0] || "").trim();
      const token = (r[3] || "").trim();
      if (!mapel || !token) continue;
      if (mapel.toUpperCase().includes("SMK")) continue;
      const kelas = (r[1] || "").trim() || "-";
      const sesi = (r[2] || "").trim() || "-";
      const timerRaw = Number((r[4] || "").trim()) || 0;
      const durasiMenit = timerRaw > 0 ? timerRaw * 2 : 90;
      const hari = (r[5] || "").trim() || "-";
      items.push({
        mapel,
        kelas,
        sesi,
        token,
        durasi_menit: durasiMenit,
        hari,
        has_link: true,
      });
    } else {
      // Compact 2/3-column format: A=TOKEN, B=URL (or B=MAPEL, C=URL)
      const token = (r[0] || "").trim();
      const colB = (r[1] || "").trim();
      const colC = (r[2] || "").trim();
      if (!token) continue;
      const link = colB.startsWith("https://") ? colB : colC;
      if (!link.startsWith("https://")) continue;
      const mapel = !colB.startsWith("https://") && colB ? colB : `Ujian SMAN 18 Batam (${token})`;
      items.push({
        mapel,
        kelas: "Semua Kelas",
        sesi: "1",
        token,
        durasi_menit: 90,
        hari: "Aktif",
        has_link: true,
      });
    }
  }

  const payload = { ok: true, items };
  const toCache = Response.json(payload, {
    status: 200,
    headers: { "Cache-Control": "public, max-age=60" },
  });
  ctx.waitUntil(cache.put(cacheKey, toCache.clone()));
  return toCache;
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    try {
      if (request.method === "GET" && (url.pathname === "/" || url.pathname === "/guru" || url.pathname === "/dashboard")) {
        return new Response(DASHBOARD_HTML, {
          status: 200,
          headers: {
            "Content-Type": "text/html; charset=utf-8",
            "Cache-Control": "no-store",
            "X-Content-Type-Options": "nosniff",
            "X-Frame-Options": "DENY",
          },
        });
      }
      if (request.method === "GET" && url.pathname === "/api/health") {
        return await handleHealth(env);
      }
      if (request.method === "POST" && url.pathname === "/api/student/login") {
        return await handleStudentLogin(request, env);
      }
      if (request.method === "POST" && url.pathname === "/api/student/status") {
        return await handleStudentStatus(request, env);
      }
      if (request.method === "POST" && url.pathname === "/api/student/verify-unlock") {
        return await handleVerifyUnlock(request, env);
      }
      if (request.method === "GET" && url.pathname === "/api/student/poll") {
        return await handleStudentPoll(url, env);
      }
      if (request.method === "POST" && url.pathname === "/api/teacher/login") {
        return await handleTeacherLogin(request, env);
      }
      if (request.method === "GET" && url.pathname === "/api/teacher/dashboard") {
        return await handleTeacherDashboard(url, env);
      }
      if (request.method === "POST" && url.pathname === "/api/teacher/unlock") {
        return await handleTeacherUnlock(request, env);
      }
      if (request.method === "POST" && url.pathname === "/api/teacher/reset-device") {
        return await handleTeacherResetDevice(request, env);
      }
      if (request.method === "POST" && url.pathname === "/api/teacher/reset-session") {
        return await handleTeacherResetSession(request, env);
      }
      if (request.method === "GET" && url.pathname === "/api/teacher/tokens") {
        return await handleTeacherTokens(url, env, ctx);
      }
      return jsonResp({ ok: false, error: "Endpoint tidak ditemukan." }, 404);
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      console.error(JSON.stringify({ message: "worker_error", path: url.pathname, error: msg }));
      return jsonResp({ ok: false, error: "Terjadi kesalahan server." }, 500);
    }
  },
};
