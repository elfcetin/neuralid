#!/usr/bin/env python3
"""Sentetik verinin temizliği: yalnızca participant.synthetic = true katılımcılara bağlı kayıtlar.

Silinenler: sentetik katılımcıların oturumları (bank_session; hesap sahibi ya da klavyedeki kişi
sentetikse), segmentleri (task_session), olayları, davranış vektörleri, doğrulama ve risk
kayıtları, SMS kayıtları, profilleri, hesapları ve katılımcı satırları. Böylece üreteç aynı
kodlarla (SYN01…) yeniden çalıştırılabilir.

Gerçek veriye dokunmaz:
  * Gerçek ve sentetik katılımcının karıştığı bir oturum varsa (sunucu buna izin vermez) hiçbir şey
    silmeden durur.
  * Silmeden önce tablo başına kaç satır silineceğini gösterir ve "evet" yazılmasını bekler.
  * Silme tek işlemdir (transaction). İşlem içinde sayılar onaylananla aynı değilse ya da gerçek
    veri sayıları (katılımcı, oturum, segment, olay) değişecekse geri alınır.

Hedef veritabanı backend'inkiyle aynı kurala uyar (docs/PLAN.md, "Ortak veritabanı"):
  * DB_URL (ortam ya da .env) tanımlıysa ORTAK veritabanı (ör. Neon). Kullanıcı DB_USER, şifre DB_PASSWORD.
    Ekipteki herkesin verisi oradadır: "evet"ten önce ayrıca "ORTAK" yazılması istenir.
  * Değilse yerel Docker veritabanı. --local / --shared ile açıkça seçilebilir.
Her iki durumda da psql neuralid-db container'ında çalışır (export.sh gibi; CONTAINER ile değişir). Ortak
veritabanının kullanıcı ve şifresi komut satırına değil, PGUSER / PGPASSWORD ortam değişkeniyle geçer.
NEURALID_SCHEMA yalnızca deneme şeması için.

Kullanım:
  python3 analysis/synthetic/clear.py            # say, göster, onay iste, sil
  python3 analysis/synthetic/clear.py --dry-run  # yalnızca say
  python3 analysis/synthetic/clear.py --local    # DB_URL tanımlı olsa da yerel Docker
"""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlsplit

sys.path.insert(0, str(Path(__file__).resolve().parent))
import envfile  # noqa: E402

CONTAINER = os.environ.get("CONTAINER", "neuralid-db")
# Yalnızca deneme için: başka bir şemada çalış (varsayılan public)
SCHEMA = os.environ.get("NEURALID_SCHEMA")

# Silinecek satırların kimlikleri. Sıra önemli: sonrakiler öncekilere dayanır.
SCOPE = [
    ("syn_p", "SELECT participant_id FROM participant WHERE synthetic"),
    ("syn_b", "SELECT bank_session_id FROM bank_session "
              "WHERE account_id IN (SELECT participant_id FROM syn_p) OR actor_id IN (SELECT participant_id FROM syn_p)"),
    ("syn_t", "SELECT session_id FROM task_session "
              "WHERE bank_session_id IN (SELECT bank_session_id FROM syn_b) "
              "OR participant_id IN (SELECT participant_id FROM syn_p)"),
]

# (tablo, silme koşulu); çocuk tablolar önce
TABLES = [
    ("interaction_event", "session_id IN (SELECT session_id FROM syn_t)"),
    ("behavior_vector", "session_id IN (SELECT session_id FROM syn_t)"),
    ("session_verification", "session_id IN (SELECT session_id FROM syn_t) "
                             "OR participant_id IN (SELECT participant_id FROM syn_p)"),
    ("risk_assessment", "bank_session_id IN (SELECT bank_session_id FROM syn_b) "
                        "OR session_id IN (SELECT session_id FROM syn_t)"),
    ("step_up_challenge", "bank_session_id IN (SELECT bank_session_id FROM syn_b)"),
    ("task_session", "session_id IN (SELECT session_id FROM syn_t)"),
    ("bank_session", "bank_session_id IN (SELECT bank_session_id FROM syn_b)"),
    ("participant_profile", "participant_id IN (SELECT participant_id FROM syn_p)"),
    ("bank_account", "participant_id IN (SELECT participant_id FROM syn_p)"),
    ("participant", "participant_id IN (SELECT participant_id FROM syn_p)"),
]

# Gerçek ve sentetiğin karıştığı oturum: olmamalı; varsa hiçbir şey silinmez
MIXED_SQL = """
SELECT count(*) FROM bank_session b
JOIN participant pa ON pa.participant_id = b.account_id
JOIN participant pc ON pc.participant_id = b.actor_id
WHERE pa.synthetic <> pc.synthetic
"""

# Gerçek veri: silmeden önce ve sonra aynı kalmalı
REAL_COUNTS = [
    ("participant", "SELECT count(*) FROM participant WHERE NOT synthetic"),
    ("bank_session", "SELECT count(*) FROM bank_session WHERE bank_session_id NOT IN (SELECT bank_session_id FROM syn_b)"),
    ("task_session", "SELECT count(*) FROM task_session WHERE session_id NOT IN (SELECT session_id FROM syn_t)"),
    ("interaction_event", "SELECT count(*) FROM interaction_event WHERE session_id NOT IN (SELECT session_id FROM syn_t)"),
]


def scope_sql(temporary: bool) -> str:
    """Kapsam tabloları: sayımda CTE, silmede işlem sonunda düşen geçici tablo."""
    if temporary:
        return "\n".join(f"CREATE TEMP TABLE {name} ON COMMIT DROP AS {query};" for name, query in SCOPE)
    return "WITH " + ", ".join(f"{name} AS ({query})" for name, query in SCOPE)


def count_sql() -> str:
    parts = [f"(SELECT count(*) FROM {table} WHERE {where})" for table, where in TABLES]
    reals = [f"({query})" for _, query in REAL_COUNTS]
    return f"{scope_sql(False)} SELECT {', '.join(parts + reals)};"


def delete_sql(expected: dict[str, int], real: dict[str, int]) -> str:
    """Tek işlem: kapsam, onaylanan sayıların denetimi, silme, gerçek veri denetimi."""
    checks = "\n".join(
        f"  IF (SELECT count(*) FROM {table} WHERE {where}) <> {expected[table]} THEN "
        f"RAISE EXCEPTION 'sayı değişti: {table}'; END IF;"
        for table, where in TABLES)
    deletes = "\n".join(f"DELETE FROM {table} WHERE {where};" for table, where in TABLES)
    real_checks = "\n".join(
        f"  IF ({query}) <> {real[name]} THEN RAISE EXCEPTION 'gerçek veri değişecekti: {name}'; END IF;"
        for name, query in REAL_COUNTS)
    return f"""BEGIN;
{scope_sql(True)}
DO $$ BEGIN
{checks}
END $$;
{deletes}
DO $$ BEGIN
{real_checks}
  IF EXISTS (SELECT 1 FROM participant WHERE synthetic) THEN RAISE EXCEPTION 'sentetik satır kaldı'; END IF;
END $$;
COMMIT;
"""


# libpq'nun tanıdığı bağlantı parametreleri; JDBC'ye özgü olanlar (currentSchema vb.) atılır
LIBPQ_PARAMS = {"sslmode", "options", "channel_binding", "connect_timeout", "sslrootcert", "application_name"}


@dataclass(frozen=True)
class Target:
    """Silmenin yapılacağı veritabanı. shared: ortak veritabanı (ek onay ister)."""
    shared: bool
    label: str
    libpq_url: str | None = None
    credentials: dict[str, str] = field(default_factory=dict, repr=False)


def libpq_url(jdbc_url: str) -> tuple[str, str]:
    """jdbc:postgresql://host[:port]/db?… → (postgresql://host[:port]/db?libpq parametreleri, host/db)."""
    if not jdbc_url.startswith("jdbc:postgresql://"):
        raise SystemExit("DB_URL jdbc:postgresql://<host>/<db>?sslmode=require biçiminde olmalı")
    parts = urlsplit(jdbc_url[len("jdbc:"):])
    if parts.username or parts.password:
        raise SystemExit("DB_URL kullanıcı adı/şifre içermemeli; onlar DB_USER ve DB_PASSWORD'da")
    query = urlencode([(k, v) for k, v in parse_qsl(parts.query) if k in LIBPQ_PARAMS])
    url = f"postgresql://{parts.netloc}{parts.path}" + (f"?{query}" if query else "")
    return url, f"{parts.hostname}{parts.path}"


def resolve_target(local: bool = False, shared: bool = False, file_values: dict[str, str] | None = None) -> Target:
    values = envfile.read() if file_values is None else file_values
    db_url = envfile.get("DB_URL", file_values=values)
    if local or (not shared and not db_url):
        return Target(shared=False, label=f"yerel Docker ({CONTAINER})")
    if not db_url:
        raise SystemExit("--shared verildi ama DB_URL tanımlı değil (.env ya da ortam değişkeni)")
    user = envfile.get("DB_USER", file_values=values)
    password = envfile.get("DB_PASSWORD", file_values=values)
    if not user or not password:
        raise SystemExit("Ortak veritabanı için DB_USER ve DB_PASSWORD gerekli (.env)")
    url, label = libpq_url(db_url)
    return Target(shared=True, label=label, libpq_url=url,
                  credentials={"PGUSER": user, "PGPASSWORD": password})


def psql_command(target: Target) -> list[str]:
    schema = ["-e", f"PGOPTIONS=-c search_path={SCHEMA}"] if SCHEMA else []
    if not target.shared:
        return ["docker", "exec", "-i", *schema, CONTAINER, "sh", "-c",
                'psql -X -q -At -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"']
    # "-e AD" (değersiz): değer docker komutunun ortamından alınır, komut satırında görünmez
    return ["docker", "exec", "-i", "-e", "PGUSER", "-e", "PGPASSWORD", *schema, CONTAINER,
            "psql", "-X", "-q", "-At", "-v", "ON_ERROR_STOP=1", "-d", target.libpq_url]


TARGET: Target | None = None


def psql(sql: str) -> str:
    target = TARGET or Target(shared=False, label="yerel")
    env = {**os.environ, **target.credentials} if target.shared else None
    result = subprocess.run(psql_command(target), input=sql, capture_output=True, text=True, env=env)
    if result.returncode != 0:
        raise SystemExit(f"psql hatası, hiçbir şey silinmedi:\n{result.stderr.strip()}")
    return result.stdout.strip()


def shared_banner(target: Target) -> str:
    line = "!" * 72
    return (f"{line}\n!!  ORTAK veritabanı: {target.label}\n"
            "!!  Ekipteki herkesin verisi burada. Silinen sentetik veri herkes için silinir.\n"
            f"{line}")


def parse_counts(line: str) -> tuple[dict[str, int], dict[str, int]]:
    values = [int(v) for v in line.split("|")]
    if len(values) != len(TABLES) + len(REAL_COUNTS):
        raise ValueError(f"beklenmeyen sayım çıktısı: {line!r}")
    tables = {table: v for (table, _), v in zip(TABLES, values)}
    real = {name: v for (name, _), v in zip(REAL_COUNTS, values[len(TABLES):])}
    return tables, real


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--dry-run", action="store_true", help="yalnızca say, silme")
    where = p.add_mutually_exclusive_group()
    where.add_argument("--local", action="store_true", help="DB_URL tanımlı olsa da yerel Docker veritabanı")
    where.add_argument("--shared", action="store_true", help="ortak veritabanı (DB_URL); tanımlı değilse hata")
    args = p.parse_args(argv)

    global TARGET
    TARGET = resolve_target(local=args.local, shared=args.shared)
    print(shared_banner(TARGET) if TARGET.shared else f"Veritabanı: {TARGET.label}")

    mixed = int(psql(MIXED_SQL + ";"))
    if mixed:
        print(f"DUR: gerçek ve sentetik katılımcının karıştığı {mixed} oturum var. Hiçbir şey silinmedi; "
              "bu oturumlar elle incelenmeli.")
        return 2

    tables, real = parse_counts(psql(count_sql()))
    if tables["participant"] == 0:
        print("Sentetik katılımcı yok; silinecek bir şey yok.")
        return 0

    print("Silinecek satırlar (yalnızca synthetic = true katılımcılara bağlı):")
    for table, n in tables.items():
        print(f"  {table:22s} {n:>8d}")
    print(f"  {'toplam':22s} {sum(tables.values()):>8d}")
    print("Dokunulmayacak gerçek veri: " + ", ".join(f"{name} {n}" for name, n in real.items()))
    if args.dry_run:
        print("--dry-run: hiçbir şey silinmedi.")
        return 0

    if TARGET.shared:
        print(shared_banner(TARGET))
        if input('Bu ORTAK veritabanı. Devam etmek için büyük harflerle "ORTAK" yazın: ').strip() != "ORTAK":
            print("Vazgeçildi; hiçbir şey silinmedi.")
            return 1
    answer = input('Silmek için "evet" yazın: ').strip().lower()
    if answer != "evet":
        print("Vazgeçildi; hiçbir şey silinmedi.")
        return 1

    psql(delete_sql(tables, real))
    after, real_after = parse_counts(psql(count_sql()))
    if real_after != real:
        raise SystemExit(f"UYARI: gerçek veri sayıları değişmiş görünüyor: {real} → {real_after}")
    print(f"Silindi: {sum(tables.values())} satır. Kalan sentetik katılımcı: {after['participant']}. "
          "Gerçek veri aynı: " + ", ".join(f"{name} {n}" for name, n in real_after.items()))
    return 0


if __name__ == "__main__":
    sys.exit(main())
