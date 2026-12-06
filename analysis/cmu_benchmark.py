"""CMU Keystroke Dynamics Benchmark üzerinde verify.py modellerini doğrulama.

Veri: Killourhy & Maxion (2009), DSL-StrongPasswordData.csv — 51 kişi, ".tie5Roanl"
şifresini 8 oturumda 50'şer kez (kişi başına 400 tekrar) yazıyor.
İndirme ve atıf: README.md, "CMU benchmark" bölümü.

Protokol (makale / veri sayfasıyla aynı):
  * genuine kişinin ilk 200 tekrarı  -> enrollment
  * son 200 tekrarı                  -> genuine test
  * diğer 50 kişinin ilk 5'er tekrarı -> impostor (250)

Özellik setleri:
  FULL     31 sütun: H.* (11, basılı tutma = dwell), DD.* (10), UD.* (10, flight)
  SUMMARY  NeuralID özetlerine benzer 4 sütun:
           mean(H.*), std(H.*), mean(UD.*), std(UD.*)  (std = popülasyon std'si, backend gibi)
           UD negatif olabilir (sonraki tuşa önceki bırakılmadan basılması); dahil edilir.

Kullanım:  python cmu_benchmark.py
"""
from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
import pandas as pd

from verify import COLORS, MODEL_FACTORIES, OUT_DIR, evaluate_model, mean_roc

DEFAULT_CSV = Path(__file__).resolve().parent / "data" / "public" / "DSL-StrongPasswordData.csv"
N_ENROLL = 200
N_IMPOSTOR_REPS = 5

# Makaledeki / veri sayfasındaki sonuçlar: ortalama EER (std)
PAPER_EER = {
    "ScaledManhattan": (0.0962, 0.0694),   # "Manhattan (scaled)"
    "OneClassSVM": (0.1025, 0.0650),       # "SVM (one-class)"
    "IsolationForest": None,               # makalede yok
}


def load_cmu(path: str | Path = DEFAULT_CSV) -> pd.DataFrame:
    """subject, sessionIndex, rep + 31 zamanlama sütunu; kişi içinde yazım sırasına göre sıralı."""
    df = pd.read_csv(path)
    df = df.sort_values(["subject", "sessionIndex", "rep"], kind="stable", ignore_index=True)
    return df


def full_features(df: pd.DataFrame) -> list[str]:
    return [c for c in df.columns if c.startswith(("H.", "DD.", "UD."))]


def summary_features(df: pd.DataFrame) -> pd.DataFrame:
    h = df[[c for c in df.columns if c.startswith("H.")]]
    ud = df[[c for c in df.columns if c.startswith("UD.")]]
    return pd.DataFrame({
        "subject": df["subject"],
        "dwellMean": h.mean(axis=1),
        "dwellStd": h.std(axis=1, ddof=0),
        "flightMean": ud.mean(axis=1),
        "flightStd": ud.std(axis=1, ddof=0),
    })


def feature_sets(df: pd.DataFrame) -> dict[str, pd.DataFrame]:
    """İsim -> (subject + özellik sütunları), satır sırası df ile aynı."""
    return {
        "FULL": df[["subject", *full_features(df)]],
        "SUMMARY": summary_features(df),
    }


def evaluate(data: pd.DataFrame, set_name: str, models=MODEL_FACTORIES):
    feats = [c for c in data.columns if c != "subject"]
    groups = {s: g[feats].to_numpy(float) for s, g in data.groupby("subject", sort=True)}
    rows, rocs = [], {}
    for subject, X in groups.items():
        X_enroll, X_gen = X[:N_ENROLL], X[N_ENROLL:]
        X_imp = np.vstack([Xo[:N_IMPOSTOR_REPS] for so, Xo in groups.items() if so != subject])
        for name, factory in models.items():
            ev = evaluate_model(factory, X_enroll, X_gen, X_imp)
            rocs.setdefault(name, []).append(ev.roc)
            rows.append({"feature_set": set_name, "subject": subject, "model": name, "eer": ev.eer,
                         "n_enroll": len(X_enroll), "n_genuine": len(X_gen), "n_impostor": len(X_imp)})
    return pd.DataFrame(rows), rocs


def summarize(per_subject: pd.DataFrame) -> pd.DataFrame:
    g = per_subject.groupby(["model", "feature_set"])["eer"]
    stats = pd.DataFrame({"mean": g.mean(), "std": g.std(ddof=1), "n": g.size()}).reset_index()
    return stats


def format_table(stats: pd.DataFrame) -> pd.DataFrame:
    table = stats.assign(cell=lambda s: s.apply(lambda r: f"{r['mean']:.4f} ± {r['std']:.4f}", axis=1)) \
        .pivot(index="model", columns="feature_set", values="cell") \
        .reindex(index=list(MODEL_FACTORIES), columns=["FULL", "SUMMARY"])
    table["makale (31 özellik)"] = [
        "—" if PAPER_EER[m] is None else f"{PAPER_EER[m][0]:.4f} ± {PAPER_EER[m][1]:.4f}" for m in table.index]
    return table


def plot(rocs_by_set: dict, stats: pd.DataFrame, path: Path) -> None:
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    grid = np.linspace(0, 1, 401)
    fig, axes = plt.subplots(1, len(rocs_by_set), figsize=(5.2 * len(rocs_by_set), 4.8), sharey=True)
    for ax, (set_name, rocs) in zip(np.atleast_1d(axes), rocs_by_set.items()):
        ax.plot([0, 1], [0, 1], ls="--", lw=1, color="#9c9c9c", label="Şans")
        for name, curves in rocs.items():
            m = stats.loc[(stats["model"] == name) & (stats["feature_set"] == set_name), "mean"].item()
            ax.plot(grid, mean_roc(curves, grid), lw=2, color=COLORS[name], label=f"{name} (EER {m:.3f})")
        n_feat = 31 if set_name == "FULL" else 4
        ax.set_title(f"{set_name} · {n_feat} özellik · 51 kişi", fontsize=11, color="#191919")
        ax.set_xlabel("FRR (reddedilen genuine)", color="#666666")
        ax.set_xlim(0, 1)
        ax.set_ylim(0, 1.01)
        ax.grid(color="#efefef", lw=0.8)
        for s in ("top", "right"):
            ax.spines[s].set_visible(False)
        for s in ("left", "bottom"):
            ax.spines[s].set_color("#cccccc")
        ax.tick_params(colors="#666666")
        ax.legend(loc="lower right", fontsize=8, frameon=False)
    np.atleast_1d(axes)[0].set_ylabel("1 − FAR (reddedilen impostor)", color="#666666")
    fig.suptitle("CMU Keystroke Benchmark (Killourhy & Maxion 2009) — ortalama ROC", fontsize=12, color="#191919")
    fig.tight_layout()
    path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(path, dpi=150)
    plt.close(fig)


def main(argv=None) -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--csv", type=Path, default=DEFAULT_CSV)
    args = p.parse_args(argv)
    if not args.csv.exists():
        raise SystemExit(f"{args.csv} yok. İndirme talimatı için README.md'nin CMU bölümüne bakın.")

    df = load_cmu(args.csv)
    print(f"{df['subject'].nunique()} kişi, {len(df)} satır, {len(full_features(df))} özellik")
    neg_ud = (df[[c for c in df.columns if c.startswith("UD.")]] < 0).to_numpy()
    print(f"Not: negatif UD (flight) oranı: değerlerin %{100 * neg_ud.mean():.1f}, "
          f"en az bir negatif UD içeren tekrar: %{100 * neg_ud.any(axis=1).mean():.1f}. SUMMARY'ye dahil.\n")

    per_subject, rocs_by_set = [], {}
    for set_name, data in feature_sets(df).items():
        res, rocs = evaluate(data, set_name)
        per_subject.append(res)
        rocs_by_set[set_name] = rocs
    per_subject = pd.concat(per_subject, ignore_index=True)
    stats = summarize(per_subject)

    print("Ortalama EER ± std (51 kişi; std ddof=1, makaledeki R sd() gibi):")
    print(format_table(stats).to_string())

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    per_subject.to_csv(OUT_DIR / "cmu_eer_per_subject.csv", index=False)
    stats.to_csv(OUT_DIR / "cmu_eer_summary.csv", index=False)
    plot(rocs_by_set, stats, OUT_DIR / "cmu_roc.png")
    print(f"\nÇıktılar: {OUT_DIR}/ (cmu_roc.png, cmu_eer_summary.csv, cmu_eer_per_subject.csv)")


if __name__ == "__main__":
    main()
