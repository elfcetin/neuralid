"""Bir katılımcının (varsayılan P10, taklitçi turu T5) oturumlarını backend'in eski Scaled
Manhattan skoruyla, aday değişikliklerle ve backend'e uygulanan yeni skorla (1+3+4) yeniden
puanlar.

Profil (mean, MAD) veritabanındaki participant_profile'dan olduğu gibi alınır; varyantlar
yalnızca skorlama adımını değiştirir. Her session_verification skoru "eski" ya da "backend"
sütunlarından biriyle birebir aynı olmalıdır (betik bunu kontrol eder): değişiklikten önce
doğrulanan oturumlar eski, sonra doğrulananlar yeni formülle yazılmıştır.

Turlar: her CODE_ENTRY oturumu yeni bir tur başlatır (frontend onay ekranında turda bir kez).

Kullanım (repo kökünden ya da analysis/ içinden; neuralid-db container'ı çalışıyor olmalı):

    python3 analysis/rescore_p10.py                       # P10, taklitçi T5
    python3 analysis/rescore_p10.py --participant-code P11 --impostor-round 4

Çıktılar (git'e girmez):
    data/rescore_<kod>.json   ham dışa aktarım (profiller + vektörler)
    out/rescore_<kod>.md      skor karşılaştırma tabloları ve özellik ayrıştırması
    out/rescore_<kod>.csv     oturum başına tüm varyant skorları

Yalnızca standart kütüphane kullanır.
"""
from __future__ import annotations

import argparse
import csv
import json
import os
import subprocess
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

HERE = Path(__file__).resolve().parent

# frontend/src/services/participantId.js ile aynı; ASLA değiştirmeyin.
NEURALID_NAMESPACE = uuid.UUID("51662971-fb17-4646-8158-03126c16a352")

# backend ScaledManhattan sabitleri
RELATIVE_MAD_FLOOR = 0.1
COUNT_MAD_FLOOR = 1.0
CONTINUOUS_MAD_FLOOR = 1e-3
MAX_FEATURE_CONTRIBUTION = 10.0
COUNT_FEATURES = frozenset({
    "pauseCount", "navigationCount", "answerRevisionCount", "puzzleCellClickCount",
    "distinctPuzzleCellCount", "overshootCount", "correctionCount",
})

DEFAULT_MS_FLOOR = 20.0
DEFAULT_THRESHOLD = 3.0

# Değişiklik 3: P10 verisinde eşinin birebir aynısı çıkan özellikler. Tanımları farklıdır
# (meanHesitationMs yalnızca ≥2 sn duraksamaların ortalaması, backtrackingFrequency silme
# patlaması / karakter); çakışma veriye bağlıdır, betik bunu ayrıca raporlar.
DUPLICATE_DROPS = {"meanHesitationMs": "firstActionLatencyMs",
                   "backtrackingFrequency": "writingDeletingRatio"}
MOUSE_DROP_TYPES = {"TYPING", "CODE_ENTRY"}


def participant_user_id(code: str) -> str:
    return str(uuid.uuid5(NEURALID_NAMESPACE, code.strip().upper()))


# ----------------------------------------------------------------------------- formül

def is_ms_feature(name: str) -> bool:
    return name.endswith("Ms") or name.startswith("dwell_") or name.startswith("flight_")


def is_mouse_feature(name: str) -> bool:
    return name.startswith("mouseSpeed") or name.startswith("mouseStraightness")


def effective_mad(name: str, mean: float, mad: float, ms_floor: float = 0.0) -> float:
    floor = COUNT_MAD_FLOOR if name in COUNT_FEATURES else CONTINUOUS_MAD_FLOOR
    if ms_floor and is_ms_feature(name):
        floor = max(floor, ms_floor)
    return max(mad, RELATIVE_MAD_FLOOR * abs(mean), floor)


def contribution(name: str, x: float, mean: float, mad: float, ms_floor: float = 0.0) -> float:
    return min(abs(x - mean) / effective_mad(name, mean, mad, ms_floor), MAX_FEATURE_CONTRIBUTION)


def feature_group(name: str) -> str:
    if name.startswith("dwell_"):
        return "dwell_*"
    if name.startswith("flight_"):
        return "flight_*"
    return "global"


@dataclass(frozen=True)
class Variant:
    key: str
    label: str
    ms_floor: float = 0.0
    group_weighting: bool = False
    drop_duplicates: bool = False
    drop_mouse: bool = False

    def keep(self, task_type: str, name: str) -> bool:
        if self.drop_duplicates and name in DUPLICATE_DROPS:
            return False
        if self.drop_mouse and task_type in MOUSE_DROP_TYPES and is_mouse_feature(name):
            return False
        return True

    def score(self, task_type: str, names, x, means, mads) -> float:
        contribs = {n: contribution(n, x[i], means[i], mads[i], self.ms_floor)
                    for i, n in enumerate(names) if self.keep(task_type, n)}
        if not contribs:
            raise ValueError("Skorlanacak özellik kalmadı")
        if self.group_weighting and task_type == "TYPING":
            groups: dict[str, list[float]] = {}
            for n, c in contribs.items():
                groups.setdefault(feature_group(n), []).append(c)
            return sum(sum(v) / len(v) for v in groups.values()) / len(groups)
        return sum(contribs.values()) / len(contribs)


def build_variants(ms_floor: float) -> list[Variant]:
    return [
        Variant("old", "Eski"),
        Variant("v1", f"1: ms tabanı {ms_floor:g}", ms_floor=ms_floor),
        Variant("v2", "2: grup ağırlık", group_weighting=True),
        Variant("v3", "3: kopya at", drop_duplicates=True),
        Variant("v4", "4: fare at", drop_mouse=True),
        Variant("all", "1+2+3+4", ms_floor=ms_floor, group_weighting=True,
                drop_duplicates=True, drop_mouse=True),
        # backend ScaledManhattan'ın şimdiki hâli
        Variant("backend", "Backend (1+3+4)", ms_floor=ms_floor, drop_duplicates=True, drop_mouse=True),
    ]


# ----------------------------------------------------------------------------- veri

EXPORT_SQL = """
SELECT json_build_object(
  'profiles', (SELECT coalesce(json_agg(json_build_object(
      'task_type', task_type, 'names', feature_names, 'means', means, 'mads', mads,
      'session_ids', session_ids)), '[]') FROM participant_profile WHERE participant_id = :'pid'),
  'sessions', (SELECT coalesce(json_agg(json_build_object(
      'session_id', s.session_id, 'started_at', s.started_at, 'task_type', t.task_type,
      'names', b.feature_names, 'x', b.features, 'db_score', sv.score, 'db_status', sv.status)
      ORDER BY s.started_at), '[]')
    FROM task_session s JOIN task t USING (task_id) JOIN behavior_vector b USING (session_id)
    LEFT JOIN session_verification sv USING (session_id)
    WHERE s.participant_id = :'pid' AND s.status = 'PROCESSED'));
"""


def export(participant_id: str, container: str) -> dict:
    out = subprocess.run(
        ["docker", "exec", "-i", container, "sh", "-c",
         f'psql -X -q -At -v ON_ERROR_STOP=1 -v pid={participant_id} -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
        input=EXPORT_SQL, capture_output=True, text=True, check=True)
    return json.loads(out.stdout)


def assign_rounds(sessions: list[dict]) -> None:
    rnd = 0
    for s in sessions:
        if s["task_type"] == "CODE_ENTRY":
            rnd += 1
        s["round"] = max(rnd, 1)


# ----------------------------------------------------------------------------- analiz

def role(s: dict, profile_sids: set[str], impostor_round: int) -> str:
    if s["round"] == impostor_round:
        return "taklitçi"
    if s["session_id"] in profile_sids:
        return "profil"
    return "sen"


def rescore(data: dict, impostor_round: int, variants: list[Variant]) -> list[dict]:
    profiles = {p["task_type"]: p for p in data["profiles"]}
    rows = []
    for s in data["sessions"]:
        p = profiles.get(s["task_type"])
        if p is None or p["names"] != s["names"]:
            continue
        r = dict(round=s["round"], task_type=s["task_type"], session_id=s["session_id"],
                 role=role(s, set(p["session_ids"]), impostor_round), db_score=s["db_score"])
        for v in variants:
            r[v.key] = v.score(s["task_type"], s["names"], s["x"], p["means"], p["mads"])
        rows.append(r)
    return rows


def check_parity(rows: list[dict]) -> tuple[dict[str, int], list[str]]:
    """DB skorunun hangi formülle yazıldığını sayar; ikisine de uymayanları listeler."""
    counts = {"old": 0, "backend": 0}
    mismatches = []
    for r in rows:
        if r["db_score"] is None:
            continue
        for k in counts:
            if abs(r[k] - r["db_score"]) <= 1e-9:
                counts[k] += 1
                break
        else:
            mismatches.append(f"{r['session_id']}: db {r['db_score']:.6f}, eski {r['old']:.6f}, "
                              f"backend {r['backend']:.6f}")
    return counts, mismatches


def duplicate_report(data: dict) -> list[str]:
    lines = []
    by_type: dict[str, list[dict]] = {}
    for s in data["sessions"]:
        by_type.setdefault(s["task_type"], []).append(s)
    for t, ss in sorted(by_type.items()):
        for drop, keep in DUPLICATE_DROPS.items():
            names = ss[0]["names"]
            if drop not in names or keep not in names:
                continue
            i, j = names.index(drop), names.index(keep)
            same = sum(s["x"][i] == s["x"][j] for s in ss)
            lines.append(f"| {t} | {drop} = {keep} | {same}/{len(ss)} |")
    return lines


ROLE_ORDER = ["profil", "sen", "taklitçi"]


def fmt(v: float, threshold: float) -> str:
    return f"**{v:.3f}**" if v >= threshold else f"{v:.3f}"


def markdown(rows, variants, threshold, impostor_round, parity, dup_lines, code) -> str:
    keys = [v.key for v in variants]
    head = "| Tur | Tip | " + " | ".join(v.label for v in variants) + " |"
    sep = "|" + "---|" * (len(variants) + 2)
    out = [f"# {code}: eski ve yeni formülle yeniden puanlama",
           "",
           f"Taklitçi turu: T{impostor_round}. Eşik {threshold:g} (eski formülün eşiği; yeni "
           f"varyantlar için yeniden kalibre edilmedi). Kalın = eşiğin üstü (REJECTED).",
           "",
           f"DB skoru kontrolü: {parity[0]['old']} oturum eski, {parity[0]['backend']} oturum yeni "
           "(backend) formülle birebir aynı." + ("" if not parity[1]
                                                 else " UYUŞMAZLIK: " + "; ".join(parity[1])),
           ""]
    titles = {"profil": "Profil turları (kendi profiline karşı; doğal olarak düşük)",
              "sen": "Senin doğrulama turların", "taklitçi": "Taklitçi turu"}
    for rl in ROLE_ORDER:
        rs = [r for r in rows if r["role"] == rl]
        if not rs:
            continue
        out += [f"## {titles[rl]}", "", head, sep]
        out += [f"| T{r['round']} | {r['task_type']} | " +
                " | ".join(fmt(r[k], threshold) for k in keys) + " |" for r in rs]
        out.append("")

    out += ["## Ayrışma (tip başına)", "",
            "Marj = taklitçinin en düşük skoru − senin doğrulama turlarındaki en yüksek skorun. "
            "Pozitif marj: bu tipte bir eşikle ikisi tam ayrılabilir.", "",
            "| Tip | " + " | ".join(v.label for v in variants) + " |", sep[:-4]]
    for t in dict.fromkeys(r["task_type"] for r in rows):
        mine = [r for r in rows if r["task_type"] == t and r["role"] == "sen"]
        imp = [r for r in rows if r["task_type"] == t and r["role"] == "taklitçi"]
        if not mine or not imp:
            continue
        cells = []
        for k in keys:
            m = min(r[k] for r in imp) - max(r[k] for r in mine)
            cells.append(f"**{m:+.3f}**" if m > 0 else f"{m:+.3f}")
        out.append(f"| {t} | " + " | ".join(cells) + " |")
    out.append("")

    out += ["## Eşik 3.0'da kararlar", "",
            "| Varyant | Senin reddedilen oturumların | Taklitçinin kabul edilen oturumları |",
            "|---|---|---|"]
    mine = [r for r in rows if r["role"] == "sen"]
    imp = [r for r in rows if r["role"] == "taklitçi"]
    for v in variants:
        fr = sum(r[v.key] >= threshold for r in mine)
        fa = sum(r[v.key] < threshold for r in imp)
        out.append(f"| {v.label} | {fr}/{len(mine)} | {fa}/{len(imp)} |")
    out.append("")

    if dup_lines:
        out += ["## Değişiklik 3: kopya çiftlerin bu katılımcıdaki çakışması", "",
                "Tanımları farklı; çakışma veriye bağlı.", "",
                "| Tip | Çift | Aynı değerli oturum |", "|---|---|---|", *dup_lines, ""]
    return "\n".join(out)


def main(argv=None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    who = ap.add_mutually_exclusive_group()
    who.add_argument("--participant-code", default="P10",
                     help="varsayılan P10 (UUID v5 frontend ile aynı türetilir)")
    who.add_argument("--participant-id", help="doğrudan participant UUID")
    ap.add_argument("--impostor-round", type=int,
                    help="taklitçi turu (varsayılan: sondan bir önceki; P10 için T5)")
    ap.add_argument("--ms-floor", type=float, default=DEFAULT_MS_FLOOR)
    ap.add_argument("--threshold", type=float, default=DEFAULT_THRESHOLD)
    ap.add_argument("--container", default=os.environ.get("CONTAINER", "neuralid-db"))
    ap.add_argument("--from-json", type=Path, help="dışa aktarmak yerine bu dosyayı oku")
    args = ap.parse_args(argv)

    if args.participant_id:
        code, pid = args.participant_id, args.participant_id
    else:
        code = args.participant_code.strip().upper()
        pid = participant_user_id(code)
    tag = code.lower()

    if args.from_json:
        data = json.loads(args.from_json.read_text())
    else:
        data = export(pid, args.container)
        (HERE / "data").mkdir(exist_ok=True)
        (HERE / "data" / f"rescore_{tag}.json").write_text(json.dumps(data, ensure_ascii=False))
    if not data["sessions"]:
        raise SystemExit(f"{pid} için PROCESSED oturum yok")

    assign_rounds(data["sessions"])
    last = max(s["round"] for s in data["sessions"])
    impostor_round = args.impostor_round or last - 1
    variants = build_variants(args.ms_floor)
    rows = rescore(data, impostor_round, variants)
    parity = check_parity(rows)

    md = markdown(rows, variants, args.threshold, impostor_round, parity,
                  duplicate_report(data), code)
    out_dir = HERE / "out"
    out_dir.mkdir(exist_ok=True)
    (out_dir / f"rescore_{tag}.md").write_text(md)
    with open(out_dir / f"rescore_{tag}.csv", "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)
    print(md)


if __name__ == "__main__":
    main()
