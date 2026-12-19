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

Veritabanına neuralid-db container'ındaki psql ile bağlanır (export.sh gibi; CONTAINER ile değişir;
NEURALID_SCHEMA yalnızca deneme şeması için).

Kullanım:
  python3 analysis/synthetic/clear.py            # say, göster, onay iste, sil
  python3 analysis/synthetic/clear.py --dry-run  # yalnızca say
"""
from __future__ import annotations

import argparse
import os
import subprocess
import sys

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


def psql(sql: str) -> str:
    env = ["-e", f"PGOPTIONS=-c search_path={SCHEMA}"] if SCHEMA else []
    command = ["docker", "exec", "-i", *env, CONTAINER, "sh", "-c",
               'psql -X -q -At -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"']
    result = subprocess.run(command, input=sql, capture_output=True, text=True)
    if result.returncode != 0:
        raise SystemExit(f"psql hatası, hiçbir şey silinmedi:\n{result.stderr.strip()}")
    return result.stdout.strip()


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
    args = p.parse_args(argv)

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
