"""NeuralBank: gerçek kullanıcı ile saldırgan arasında skor dağılımı, EER ve eşik.

Girdi export.sh'nin CSV'si (load.load_vectors). Yalnızca --modes'taki oturumlar (varsayılan COLLECTION;
DEMO kararları uygulanmış, akış müdahaleyle değişmiş olabilir) ve ENROLLING olmayan segmentler kullanılır.
Profil ile değerlendirme kesinlikle ayrıdır: profili kuran oturumlar (ENROLLING ya da export.sh'nin
in_profile sütunu) değerlendirmeye girmez.

Kırılımlar (mevcut batarya):
  * LOGIN, PARAGRAPH, DIGIT_CODE, MOUSE_TARGET, MOUSE_SLIDER, MOUSE_TRACE, STROOP: segmentin davranış skoru
    (Scaled Manhattan, behavior_score). Skorlanamamış (UNSCORED, skor boş) segmentler atlanır.
  * SESSION (birleşik): oturumun toplam riski (0–1000) = gönderilme sırasıyla son segmentinin birikimli
    risk_score'u. Kural puanlarını da içerir.

Pozitif sınıf saldırgandır; karar kuralı "skor ≥ eşik → reddet". FRR = reddedilen gerçek
kullanıcı oranı, FAR = kabul edilen saldırgan oranı. Mevcut eşikte ayrıca precision (reddedilenlerin
saldırgan oranı), recall (= 1 − FAR, yakalanan saldırgan) ve F1. EER ve eşiği verify.compute_eer ile,
tüm hesaplar birlikte (pooled) hesaplanır: hesap başına saldırgan sayısı kişi başı EER için çok az.

EER eşiği bir kalibrasyon önerisidir: segmentlerde neuralid.verification.threshold'un (segment
riski 500'e denk gelen skor), SESSION'da neuralbank.risk.step-up-at'in karşılığı. Mevcut
eşiklerdeki FRR/FAR da tabloda.

Veri kaynağı (--source): export.sh'nin `synthetic` sütununa göre. `real` (varsayılan) yalnızca gerçek
katılımcılar, `synthetic` yalnızca simüle katılımcılar (analysis/synthetic/generate.py), `all` ikisi
birlikte. Sütunu olmayan eski CSV'de tüm satırlar gerçek sayılır. Sentetik veri gerçek insan verisinin
yerine geçmez: eşik kalibrasyonu gerçek veriyle yapılmalı.

İçerik dili (--language): Türkçe ve İngilizce hesapların paragraf metni, klavye özellikleri ve Stroop
kelimeleri farklıdır; ikisi aynı değerlendirmede karıştırılmaz. Veride tek dil varsa o kullanılır, iki dil
varsa --language tr ya da --language en verilmelidir (`all` yalnızca karşılaştırma için, uyarıyla).

Kullanım:
  python neuralbank_eval.py                      # data/vectors.csv, yalnızca gerçek katılımcılar
  python neuralbank_eval.py --language en        # yalnızca İngilizce hesaplar
  python neuralbank_eval.py --source synthetic   # yalnızca simüle katılımcılar
  python neuralbank_eval.py --source all         # hepsi
  python neuralbank_eval.py --modes COLLECTION,DEMO   # DEMO oturumları da
  python neuralbank_eval.py --fake               # CSV olmadan bellekte sahte veriyle uçtan uca deneme
Çıktılar out/ altında, kaynağa göre ayrı: neuralbank_eval_<kaynak>.{csv,md}, neuralbank_roc_<kaynak>.png,
neuralbank_scores_<kaynak>.png (kaynak: real, synthetic, all, fake)
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
import pandas as pd
from sklearn.metrics import roc_auc_score, roc_curve

from load import DEFAULT_CSV, filter_language, load_vectors
from verify import compute_eer

OUT_DIR = Path(__file__).resolve().parent / "out"
SEGMENTS = ("LOGIN", "PARAGRAPH", "DIGIT_CODE", "MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE", "STROOP")
MODES = ("COLLECTION", "DEMO")
SESSION = "SESSION"
SCOPES = (*SEGMENTS, SESSION)
MIN_ATTACKERS = 3
REQUIRED = ["participant_id", "actor", "genuine", "mode", "bank_session_id", "segment", "profile_status",
            "behavior_score", "risk_score"]

# Referans kategorik palet (dataviz, açık tema), kırılım başına sabit sıra
SCOPE_COLORS = dict(zip(SCOPES, ("#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2",
                                 "#ec4647")))
GENUINE_COLOR, ATTACKER_COLOR = "#257de0", "#f47230"
TEXT, MUTED, GRID = "#191919", "#666666", "#e5e5e5"


# --------------------------------------------------------------------------- veri

SOURCES = ("real", "synthetic", "all")
SOURCE_TITLES = {"real": "gerçek katılımcılar", "synthetic": "sentetik veri", "all": "gerçek + sentetik"}


def filter_source(df: pd.DataFrame, source: str) -> pd.DataFrame:
    """Gerçek / sentetik / hepsi. `synthetic` sütunu yoksa (eski CSV) tüm satırlar gerçektir."""
    if source not in SOURCES:
        raise ValueError(f"source {SOURCES} içinden olmalı: {source!r}")
    if source == "all":
        return df
    synthetic = df["synthetic"].astype(bool) if "synthetic" in df.columns else pd.Series(False, index=df.index)
    return df[synthetic if source == "synthetic" else ~synthetic]


def select_rows(df: pd.DataFrame, modes=("COLLECTION",)) -> pd.DataFrame:
    """Seçilen modlardaki oturumların değerlendirme segmentleri: ENROLLING ve profili kuran (in_profile)
    segmentler hariç."""
    missing = [c for c in REQUIRED if c not in df.columns]
    if missing:
        raise ValueError(f"NeuralBank sütunları eksik: {missing} (export.sh'nin yeni sürümüyle dışa aktarın)")
    unknown = set(modes) - set(MODES)
    if unknown:
        raise ValueError(f"Bilinmeyen mod: {sorted(unknown)}")
    keep = df["mode"].isin(modes) & (df["profile_status"] != "ENROLLING")
    if "in_profile" in df.columns:
        keep &= ~df["in_profile"].astype(bool)
    return df[keep].copy()


def profile_overlap(df: pd.DataFrame) -> int:
    """Profili kuran ama ENROLLING olmayan segment sayısı (0 olmalı; varsa değerlendirmeden atılır)."""
    if "in_profile" not in df.columns:
        return 0
    return int((df["in_profile"].astype(bool) & (df["profile_status"] != "ENROLLING")).sum())


def session_totals(df: pd.DataFrame) -> pd.DataFrame:
    """Oturum başına bir satır: toplam risk = segment sırasına göre son segmentin risk_score'u."""
    if df.empty:
        return pd.DataFrame(columns=["bank_session_id", "participant_id", "actor", "genuine", "risk_score",
                                     "last_segment", "n_segments"])
    # Gönderilme sırası; zaman yoksa bataryadaki sıra
    if "submitted_at" in df.columns:
        order = df["submitted_at"]
    else:
        order = df["segment"].map({s: i for i, s in enumerate(SEGMENTS)}).fillna(len(SEGMENTS))
    ordered = df.assign(_order=order).sort_values(["bank_session_id", "_order"], kind="stable")
    grouped = ordered.groupby("bank_session_id", sort=False)
    last = grouped.tail(1).set_index("bank_session_id")
    return pd.DataFrame({
        "bank_session_id": last.index,
        "participant_id": last["participant_id"].to_numpy(),
        "actor": last["actor"].to_numpy(),
        "genuine": last["genuine"].astype(bool).to_numpy(),
        "risk_score": last["risk_score"].astype(float).to_numpy(),
        "last_segment": last["segment"].to_numpy(),
        "n_segments": grouped.size().reindex(last.index).to_numpy(),
    }).reset_index(drop=True)


def scope_scores(df: pd.DataFrame, scope: str) -> pd.DataFrame:
    """Kırılımın (genuine, score, bank_session_id, participant_id) satırları; skoru boş olanlar hariç."""
    if scope == SESSION:
        frame = session_totals(df).rename(columns={"risk_score": "score"})
    else:
        frame = df[df["segment"] == scope].rename(columns={"behavior_score": "score"})
    frame = frame[["genuine", "score", "bank_session_id", "participant_id"]]
    return frame[frame["score"].notna()].reset_index(drop=True)


# --------------------------------------------------------------------------- metrikler

def classification(genuine, attacker, threshold: float) -> dict[str, float]:
    """Verilen eşikte pozitif sınıf (saldırgan) için precision, recall, F1. Tanımsızsa NaN."""
    g, a = np.asarray(genuine, float), np.asarray(attacker, float)
    tp = int(np.sum(a >= threshold))      # yakalanan saldırgan
    fp = int(np.sum(g >= threshold))      # reddedilen gerçek kullanıcı
    fn = int(np.sum(a < threshold))       # kabul edilen saldırgan
    precision = tp / (tp + fp) if tp + fp else float("nan")
    recall = tp / (tp + fn) if tp + fn else float("nan")
    f1 = (2 * precision * recall / (precision + recall)
          if not (np.isnan(precision) or np.isnan(recall)) and precision + recall > 0 else float("nan"))
    return {"precision": precision, "recall": recall, "f1": f1}


def operating_point(genuine, attacker, threshold: float) -> tuple[float, float]:
    """Verilen eşikte (FRR, FAR); bir sınıf boşsa o oran NaN."""
    g, a = np.asarray(genuine, float), np.asarray(attacker, float)
    frr = float(np.mean(g >= threshold)) if g.size else float("nan")
    far = float(np.mean(a < threshold)) if a.size else float("nan")
    return frr, far


@dataclass
class ScopeEval:
    scope: str
    score_name: str
    genuine: np.ndarray
    attacker: np.ndarray
    n_accounts: int
    n_attacker_sessions: int
    current_threshold: float
    eer: float = float("nan")
    eer_threshold: float = float("nan")
    auc: float = float("nan")
    roc: tuple[np.ndarray, np.ndarray] | None = None   # (FRR, 1 - FAR)
    warnings: list[str] = field(default_factory=list)

    @property
    def current_frr_far(self) -> tuple[float, float]:
        return operating_point(self.genuine, self.attacker, self.current_threshold)


def evaluate_scope(scope: str, frame: pd.DataFrame, current_threshold: float,
                   min_attackers: int = MIN_ATTACKERS) -> ScopeEval:
    genuine = frame.loc[frame["genuine"], "score"].to_numpy(float)
    attacker = frame.loc[~frame["genuine"], "score"].to_numpy(float)
    result = ScopeEval(
        scope=scope,
        score_name="toplam risk (0–1000)" if scope == SESSION else "davranış skoru",
        genuine=genuine, attacker=attacker,
        n_accounts=int(frame["participant_id"].nunique()),
        n_attacker_sessions=int(frame.loc[~frame["genuine"], "bank_session_id"].nunique()),
        current_threshold=current_threshold,
    )
    if genuine.size == 0 or attacker.size == 0:
        missing = "gerçek kullanıcı" if genuine.size == 0 else "saldırgan"
        result.warnings.append(f"{scope}: {missing} skoru yok; EER hesaplanamadı.")
        return result
    if result.n_attacker_sessions < min_attackers:
        result.warnings.append(
            f"{scope}: yalnızca {result.n_attacker_sessions} saldırgan oturumu (en az {min_attackers} önerilir); "
            "EER ve eşik güvenilir değil.")
    if genuine.size < min_attackers:
        result.warnings.append(f"{scope}: yalnızca {genuine.size} gerçek kullanıcı skoru; FRR güvenilir değil.")

    result.eer, result.eer_threshold = compute_eer(genuine, attacker)
    y = np.r_[np.zeros(genuine.size), np.ones(attacker.size)]
    s = np.r_[genuine, attacker]
    result.auc = float(roc_auc_score(y, s))
    frr, tpr, _ = roc_curve(y, s)
    result.roc = (frr, tpr)
    return result


def evaluate(df: pd.DataFrame, behavior_threshold: float = 3.0, step_up_at: float = 500,
             min_attackers: int = MIN_ATTACKERS, modes=("COLLECTION",)) -> tuple[list[ScopeEval], list[str]]:
    """Kırılımların (7 test + SESSION) sonuçları ve genel uyarılar (kırılım uyarıları ScopeEval.warnings'te)."""
    rows = select_rows(df, modes)
    notes = []
    overlap = profile_overlap(df[df["mode"].isin(modes)])
    if overlap:
        notes.append(f"{overlap} segment hem profili kuruyor hem skorlanmış görünüyor; değerlendirmeden atıldı.")
    genuine_n = int(rows.loc[rows["genuine"].astype(bool), "bank_session_id"].nunique())
    accounts = int(rows["participant_id"].nunique())
    if genuine_n < min_attackers or accounts < 2:
        notes.append(f"VERİ YETERSİZ: {accounts} hesap, {genuine_n} gerçek kullanıcı oturumu. EER, AUC ve eşik "
                     "önerisi istatistiksel olarak anlamlı değil; yalnızca tek tek skorlar yorumlanabilir.")
    attacker_sessions = rows.loc[~rows["genuine"].astype(bool), "bank_session_id"].nunique()
    if attacker_sessions < min_attackers:
        notes.append(f"Toplam {attacker_sessions} saldırgan oturumu var (en az {min_attackers} önerilir): "
                     "sonuçlar yalnızca pipeline'ın çalıştığını gösterir.")
    evals = [evaluate_scope(scope, scope_scores(rows, scope),
                            step_up_at if scope == SESSION else behavior_threshold, min_attackers)
             for scope in SCOPES]
    return evals, notes


# --------------------------------------------------------------------------- tablolar

def _stats(values: np.ndarray, prefix: str) -> dict:
    return {
        f"n_{prefix}": int(values.size),
        f"{prefix}_mean": float(values.mean()) if values.size else float("nan"),
        f"{prefix}_median": float(np.median(values)) if values.size else float("nan"),
        f"{prefix}_std": float(values.std(ddof=1)) if values.size > 1 else float("nan"),
    }


def results_table(evals: list[ScopeEval]) -> pd.DataFrame:
    rows = []
    for e in evals:
        frr, far = e.current_frr_far
        cls = classification(e.genuine, e.attacker, e.current_threshold)
        rows.append({
            "scope": e.scope, "score": e.score_name, "n_accounts": e.n_accounts,
            "n_attacker_sessions": e.n_attacker_sessions,
            **_stats(e.genuine, "genuine"), **_stats(e.attacker, "attacker"),
            "eer": e.eer, "eer_threshold": e.eer_threshold, "auc": e.auc,
            "current_threshold": e.current_threshold, "frr_at_current": frr, "far_at_current": far,
            "precision_at_current": cls["precision"], "recall_at_current": cls["recall"],
            "f1_at_current": cls["f1"],
        })
    return pd.DataFrame(rows)


def _fmt(value, kind: str = "num") -> str:
    if value is None or (isinstance(value, float) and np.isnan(value)):
        return "—"
    if kind == "pct":
        return f"{100 * value:.1f}%"
    if kind == "int":
        return str(int(value))
    return f"{value:.0f}" if abs(value) >= 100 else f"{value:.2f}"


def to_markdown(table: pd.DataFrame, warnings: list[str], title: str) -> str:
    lines = [f"# {title}", "",
             "Karar kuralı: skor ≥ eşik → reddet. FRR: reddedilen gerçek kullanıcı, FAR: kabul edilen saldırgan. "
             "Segmentlerde davranış skoru (Scaled Manhattan), SESSION'da (birleşik) oturumun toplam riski (0–1000). "
             "Precision, recall ve F1 mevcut eşikte, pozitif sınıf saldırgan. Profili kuran oturumlar "
             "değerlendirmeye girmez.", ""]
    if warnings:
        lines += ["**Uyarılar**", ""] + [f"- {w}" for w in warnings] + [""]
    header = ["Kırılım", "Hesap", "Saldırgan oturum", "Gerçek n", "Gerçek ort. (medyan)", "Saldırgan n",
              "Saldırgan ort. (medyan)", "EER", "EER eşiği", "ROC-AUC", "Mevcut eşik", "FRR @ mevcut", "FAR @ mevcut",
              "Precision", "Recall", "F1"]
    lines += ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    for _, r in table.iterrows():
        lines.append("| " + " | ".join([
            r["scope"], _fmt(r["n_accounts"], "int"), _fmt(r["n_attacker_sessions"], "int"),
            _fmt(r["n_genuine"], "int"), f"{_fmt(r['genuine_mean'])} ({_fmt(r['genuine_median'])})",
            _fmt(r["n_attacker"], "int"), f"{_fmt(r['attacker_mean'])} ({_fmt(r['attacker_median'])})",
            _fmt(r["eer"], "pct"), _fmt(r["eer_threshold"]), _fmt(r["auc"]), _fmt(r["current_threshold"]),
            _fmt(r["frr_at_current"], "pct"), _fmt(r["far_at_current"], "pct"),
            _fmt(r["precision_at_current"]), _fmt(r["recall_at_current"]), _fmt(r["f1_at_current"]),
        ]) + " |")
    return "\n".join(lines) + "\n"


# --------------------------------------------------------------------------- grafikler

def _style(ax) -> None:
    ax.grid(True, color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    for side in ("top", "right"):
        ax.spines[side].set_visible(False)
    for side in ("left", "bottom"):
        ax.spines[side].set_color(MUTED)
    ax.tick_params(colors=MUTED, labelsize=9)


def plot_roc(evals: list[ScopeEval], path: Path, title: str) -> None:
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    fig, ax = plt.subplots(figsize=(6.5, 6))
    ax.plot([0, 1], [0, 1], color=GRID, linewidth=1, linestyle="--")
    ax.plot([0, 1], [1, 0], color=GRID, linewidth=1, linestyle=":")   # EER doğrusu: FRR = FAR
    drawn = 0
    for e in evals:
        if e.roc is None:
            continue
        frr, tpr = e.roc
        color = SCOPE_COLORS[e.scope]
        ax.plot(frr, tpr, color=color, linewidth=2, drawstyle="steps-post",
                label=f"{e.scope}  EER {_fmt(e.eer, 'pct')} (n={e.genuine.size}/{e.attacker.size})")
        ax.plot([e.eer], [1 - e.eer], marker="o", markersize=8, color=color,
                markeredgecolor="white", markeredgewidth=2, zorder=3)
        drawn += 1
    if not drawn:
        ax.text(0.5, 0.5, "Gerçek kullanıcı ve saldırgan skoru birlikte yok", ha="center", va="center", color=MUTED)
    ax.set_xlim(-0.01, 1.01)
    ax.set_ylim(-0.01, 1.01)
    ax.set_xlabel("FRR: reddedilen gerçek kullanıcı oranı", color=TEXT)
    ax.set_ylabel("1 − FAR: yakalanan saldırgan oranı", color=TEXT)
    ax.set_title(title, color=TEXT, fontsize=11, loc="left")
    _style(ax)
    if drawn:
        ax.legend(loc="lower right", frameon=False, fontsize=9, title="n = gerçek/saldırgan", title_fontsize=8)
    fig.tight_layout()
    fig.savefig(path, dpi=150)
    plt.close(fig)


def plot_distributions(evals: list[ScopeEval], path: Path, title: str) -> None:
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from matplotlib.ticker import MaxNLocator

    fig, axes = plt.subplots(2, 4, figsize=(18, 7.5))
    for ax, e in zip(axes.ravel(), evals):
        values = np.r_[e.genuine, e.attacker]
        _style(ax)
        ax.set_title(f"{e.scope}: {e.score_name}", color=TEXT, fontsize=10, loc="left")
        if values.size == 0:
            ax.text(0.5, 0.5, "Veri yok", ha="center", va="center", color=MUTED, transform=ax.transAxes)
            continue
        lo, hi = float(values.min()), float(values.max())
        bins = np.linspace(lo, hi if hi > lo else lo + 1, 21)
        for data, color, label in ((e.genuine, GENUINE_COLOR, "Gerçek kullanıcı"),
                                   (e.attacker, ATTACKER_COLOR, "Saldırgan")):
            if data.size:
                ax.hist(data, bins=bins, color=color, alpha=0.45, edgecolor="white", linewidth=1,
                        label=f"{label} (n={data.size})")
        if not np.isnan(e.eer_threshold):
            ax.axvline(e.eer_threshold, color=TEXT, linewidth=1.5, linestyle="--",
                       label=f"EER eşiği {_fmt(e.eer_threshold)}")
        ax.axvline(e.current_threshold, color=MUTED, linewidth=1.5, linestyle=":",
                   label=f"mevcut eşik {_fmt(e.current_threshold)}")
        ax.yaxis.set_major_locator(MaxNLocator(integer=True))
        ax.set_ylabel("segment" if e.scope != SESSION else "oturum", color=MUTED, fontsize=9)
        ax.legend(frameon=False, fontsize=8)
    fig.suptitle(title, color=TEXT, fontsize=11, x=0.01, ha="left")
    fig.tight_layout()
    fig.savefig(path, dpi=150)
    plt.close(fig)


# --------------------------------------------------------------------------- CLI

def write_outputs(evals: list[ScopeEval], warnings: list[str], out_dir: Path, title: str,
                  tag: str = "real") -> dict[str, Path]:
    """Çıktılar kaynağa göre ayrı dosyalarda (tag: real, synthetic, all, fake)."""
    out_dir.mkdir(parents=True, exist_ok=True)
    paths = {
        "csv": out_dir / f"neuralbank_eval_{tag}.csv",
        "md": out_dir / f"neuralbank_eval_{tag}.md",
        "roc": out_dir / f"neuralbank_roc_{tag}.png",
        "scores": out_dir / f"neuralbank_scores_{tag}.png",
    }
    table = results_table(evals)
    table.to_csv(paths["csv"], index=False)
    paths["md"].write_text(to_markdown(table, warnings, title), encoding="utf-8")
    plot_roc(evals, paths["roc"], f"ROC: {title}")
    plot_distributions(evals, paths["scores"], f"Skor dağılımı: {title}")
    return paths


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--source", choices=[*SOURCES, "csv"], default="real",
                   help="real (varsayılan): gerçek katılımcılar; synthetic: simüle katılımcılar; all: hepsi. "
                        "csv: eski ad, real ile aynı")
    p.add_argument("--fake", action="store_true",
                   help="CSV yerine bellekte üretilen sahte veri (eski --source synthetic); pipeline denemesi")
    p.add_argument("--csv", type=Path, default=DEFAULT_CSV, help="export.sh çıktısı")
    p.add_argument("--out", type=Path, default=OUT_DIR, help="çıktı klasörü")
    p.add_argument("--behavior-threshold", type=float, default=3.0,
                   help="mevcut neuralid.verification.threshold (segmentlerde karşılaştırma için)")
    p.add_argument("--step-up-at", type=float, default=500, help="mevcut neuralbank.risk.step-up-at")
    p.add_argument("--language", choices=["tr", "en", "all"], default=None,
                   help="içerik dili: tr ya da en (veride iki dil varsa zorunlu); all: ikisi birlikte (önerilmez)")
    p.add_argument("--min-attackers", type=int, default=MIN_ATTACKERS,
                   help="bundan az saldırgan oturumunda uyarı verilir")
    p.add_argument("--modes", default="COLLECTION",
                   help="virgülle ayrılmış oturum modları: COLLECTION (varsayılan), DEMO")
    args = p.parse_args(argv)
    modes = tuple(m.strip().upper() for m in args.modes.split(",") if m.strip())

    source = "real" if args.source == "csv" else args.source
    if args.fake:
        from synthetic import generate_neuralbank
        df = generate_neuralbank()
        title = "bellekte sahte veri"
        tag = "fake"
        print("UYARI: bellekte üretilen sahte veri; sonuçlar yalnızca pipeline'ın çalıştığını gösterir.\n")
    else:
        df = load_vectors(args.csv)
        if source == "synthetic" and "synthetic" not in df.columns:
            raise SystemExit(f"{args.csv} içinde synthetic sütunu yok: export.sh'nin yeni sürümüyle dışa aktarın")
        df = filter_source(df, source)
        df, language = filter_language(df, args.language)
        title = f"{args.csv.name} ({SOURCE_TITLES[source]}, dil: {language})"
        tag = source if args.language is None else f"{source}_{language}"
        if language == "all":
            print("UYARI: Türkçe ve İngilizce hesaplar birlikte; paragraf ve Stroop özellikleri farklı metinlerden "
                  "geliyor. Eşik kalibrasyonu için her dili ayrı değerlendirin.\n")
        if source != "real":
            print("UYARI: sentetik veri dahil; gerçek insan verisinin yerine geçmez, eşik kalibrasyonu için "
                  "kullanmayın.\n")

    title += f", modlar: {', '.join(modes)}"
    evals, warnings = evaluate(df, args.behavior_threshold, args.step_up_at, args.min_attackers, modes)
    warnings = warnings + [w for e in evals for w in e.warnings]
    for w in warnings:
        print(f"UYARI: {w}")

    table = results_table(evals)
    with pd.option_context("display.width", 200, "display.max_columns", None):
        print(table[["scope", "n_genuine", "n_attacker", "n_attacker_sessions", "eer", "eer_threshold", "auc",
                     "current_threshold", "frr_at_current", "far_at_current", "precision_at_current",
                     "recall_at_current", "f1_at_current"]].to_string(index=False))
    paths = write_outputs(evals, warnings, args.out, title, tag)
    print("\nÇıktılar: " + ", ".join(str(p) for p in paths.values()))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
