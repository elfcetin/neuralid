"""Eşik analizi (yalnızca rapor; eşikleri değiştirmez).

Sentetik veride mevcut eşiklerde yakalama / yanlış alarm, EER ve FRR ≤ %5 / %10 eşikleri; isteğe bağlı olarak
eski bir algoritmanın vektörleriyle yan yana. Ardından önerilen eşiklerin gerçek kişilerin kendi oturumlarında
kaç yanlış alarm vereceği. Girdi: export.sh çıktısı (vectors.csv), her algoritma için ayrı bir veritabanından.

  python algo_v2/thresholds.py --vectors data/vectors_new.csv [--compare data/vectors_old.csv]
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from load import load_vectors  # noqa: E402
from neuralbank_eval import SEGMENTS, SESSION, filter_source, scope_scores, select_rows  # noqa: E402
from verify import compute_eer  # noqa: E402

MODES = ("COLLECTION", "DEMO")


def thr_at_frr(g, p):
    """En küçük t: FRR(t) = P(gerçek ≥ t) ≤ p (skor ≥ t → reddet)."""
    for t in np.unique(np.r_[g, np.inf]):
        if np.mean(g >= t) <= p:
            return float(t)
    return float("inf")


def pct(x):
    return "—" if x != x else f"%{100 * x:.0f}"


def num(x):
    return "—" if x != x else (f"{x:.0f}" if abs(x) >= 100 else f"{x:.2f}")


def analyse(rows):
    res = {}
    for scope in (*SEGMENTS, SESSION):
        f = scope_scores(rows, scope)
        g = f.loc[f["genuine"], "score"].to_numpy(float)
        a = f.loc[~f["genuine"], "score"].to_numpy(float)
        if g.size == 0 or a.size == 0:
            res[scope] = None
            continue
        r = {"ng": g.size, "na": a.size, "gmean": g.mean(), "amean": a.mean(), "eer": compute_eer(g, a)}
        if scope == SESSION:
            r["cur"] = {"STEP_UP ≥ 500": (np.mean(a >= 500), np.mean(g >= 500)),
                        "BLOCK ≥ 800": (np.mean(a >= 800), np.mean(g >= 800))}
        else:
            r["cur"] = {"≥ 3,0": (np.mean(a >= 3.0), np.mean(g >= 3.0))}
        for p in (0.05, 0.10):
            t = thr_at_frr(g, p)
            r[p] = (t, np.mean(a < t))
        res[scope] = r
    return res


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--vectors", required=True, help="yeni algoritmanın vectors.csv'si")
    ap.add_argument("--compare", help="eski algoritmanın vectors.csv'si (isteğe bağlı)")
    args = ap.parse_args(argv)
    versions = [("yeni", args.vectors)] + ([("eski", args.compare)] if args.compare else [])
    frames = {v: load_vectors(p) for v, p in versions}
    res = {v: analyse(select_rows(filter_source(df, "synthetic"), MODES)) for v, df in frames.items()}

    print("## a) Mevcut eşiklerde (sentetik): saldırgan yakalama / gerçek kişiye yanlış alarm\n")
    print("| Kırılım | Alg. | n gerçek/saldırgan | Eşik | Yakalama | Yanlış alarm |")
    print("|---|---|---|---|---|---|")
    for scope in (*SEGMENTS, SESSION):
        for v, _ in versions:
            r = res[v][scope]
            if r is None:
                print(f"| {scope} | {v} | veri yok | | | |")
                continue
            for lab, (catch, fa) in r["cur"].items():
                print(f"| {scope} | {v} | {r['ng']}/{r['na']} | {lab} | {pct(catch)} | {pct(fa)} |")

    print("\n## b) Öneri eşikleri (sentetik; UYGULANMADI)\n")
    print("| Kırılım | Alg. | gerçek ort. | saldırgan ort. | EER | EER eşiği | FRR≤%5 eşiği | FAR | FRR≤%10 eşiği | FAR |")
    print("|---|---|---|---|---|---|---|---|---|---|")
    for scope in (*SEGMENTS, SESSION):
        for v, _ in versions:
            r = res[v][scope]
            if r is None:
                continue
            print(f"| {scope} | {v} | {num(r['gmean'])} | {num(r['amean'])} | {pct(r['eer'][0])} | {num(r['eer'][1])} | "
                  f"{num(r[0.05][0])} | {pct(r[0.05][1])} | {num(r[0.10][0])} | {pct(r[0.10][1])} |")

    print("\n## c) Önerilen (yeni, sentetik) eşiklerde gerçek kişilerin kendi oturumları (profil oturumları hariç)\n")
    real = select_rows(filter_source(frames["yeni"], "real"), MODES)
    own = real[real["genuine"]]
    print("| Kırılım | n | EER eşiğinde alarm | FRR≤%5 eşiğinde | FRR≤%10 eşiğinde |")
    print("|---|---|---|---|---|")
    for scope in (*SEGMENTS, SESSION):
        r = res["yeni"][scope]
        f = scope_scores(own, scope)
        if r is None or f.empty:
            continue
        sc = f["score"].to_numpy(float)
        cells = [f"{int((sc >= t).sum())}/{sc.size}" for t in (r["eer"][1], r[0.05][0], r[0.10][0])]
        print(f"| {scope} | {sc.size} | " + " | ".join(cells) + " |")
    if own.empty:
        print("Gerçek kişilerin değerlendirilebilir kendi oturumu yok (VERİ YETERSİZ).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
