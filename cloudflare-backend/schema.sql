CREATE TABLE IF NOT EXISTS students (
  nisn TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  pin TEXT NOT NULL,
  school TEXT NOT NULL,
  level TEXT NOT NULL,
  rombel TEXT NOT NULL,
  grade INTEGER NOT NULL DEFAULT 11,
  status TEXT NOT NULL DEFAULT 'NOT_JOINED',
  active_mapel TEXT NOT NULL DEFAULT '',
  device_id TEXT NOT NULL DEFAULT '',
  session_token TEXT NOT NULL DEFAULT '',
  unlock_code TEXT NOT NULL DEFAULT '',
  lock_reason TEXT NOT NULL DEFAULT '',
  lock_time TEXT NOT NULL DEFAULT '',
  unlock_count INTEGER NOT NULL DEFAULT 0,
  warning_count INTEGER NOT NULL DEFAULT 0,
  remote_unlocked INTEGER NOT NULL DEFAULT 0,
  last_seen INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_students_rombel_status ON students(rombel, status);

CREATE TABLE IF NOT EXISTS teachers (
  username TEXT PRIMARY KEY,
  pin TEXT NOT NULL,
  display_name TEXT NOT NULL,
  rombels TEXT NOT NULL,
  token TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS violation_logs (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  nisn TEXT NOT NULL,
  student_name TEXT NOT NULL,
  rombel TEXT NOT NULL,
  event_type TEXT NOT NULL,
  detail TEXT NOT NULL,
  created_at TEXT NOT NULL
);

INSERT OR REPLACE INTO teachers (username, pin, display_name, rombels, token)
VALUES ('test123', '123456', 'Pengawas SMAN 18 Batam', 'ALL', '');

INSERT OR REPLACE INTO students (nisn, name, pin, school, level, rombel, grade, status)
VALUES ('5', 'Siswa Uji Coba', '5', 'SMAN 18 BATAM', 'SMA', 'XI-1', 11, 'NOT_JOINED');
