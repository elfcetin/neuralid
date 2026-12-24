"""Kişi bazlı davranışsal doğrulama değerlendirmesi.

Protokol (her task_type kırılımı için ayrı ayrı uygulanır):
  * Her kişinin oturumları submitted_at'e göre sıralanır.
  * İlk k oturum enrollment; kalanlar genuine test.
  * Diğer tüm kişilerin (aynı kırılımdaki) oturumları impostor.
  * k enrollment + en az 1 genuine test oturumu olmayan kişi atlanır.
  * StandardScaler ve model yalnızca o kişinin enrollment verisine fit edilir.

Tüm modeller "anomali skoru" döndürür: büyük skor = kişiye benzemiyor.
EER, genuine (pozitif değil) ve impostor (pozitif) skorlarından hesaplanır.

Kullanım:
  python verify.py --source synthetic --enroll 3
  python verify.py --source csv --enroll 3
  python verify.py --source csv --language en   # yalnızca İngilizce hesaplar (veride iki dil varsa zorunlu)
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
import pandas as pd
from sklearn.ensemble import IsolationForest
from sklearn.metrics import roc_curve
from sklearn.preprocessing import StandardScaler
from sklearn.svm import OneClassSVM

from load import DEFAULT_CSV, META_COLUMNS, filter_language, load_vectors

OUT_DIR = Path(__file__).resolve().parent / "out"
TASK_SCOPES = ("ALL", "LOGIC", "MATH", "PUZZLE", "TYPING", "MOUSE", "CODE_ENTRY")
SEED = 42
EPS = 1e-9


# --------------------------------------------------------------------------- modeller

class AnomalyModel:
    """Ortak arayüz: fit(enrollment) -> score(X) (büyük = daha anormal)."""

    name = "base"

    def fit(self, X: np.ndarray) -> "AnomalyModel":
        raise NotImplementedError

    def score(self, X: np.ndarray) -> np.ndarray:
        raise NotImplementedError


class ScaledManhattan(AnomalyModel):
    """Killourhy & Maxion (2009): sum_i |x_i - mean_i| / MAD_i.

    MAD = enrollment'ın ortalamaya göre ortalama mutlak sapması.
    """

    name = "ScaledManhattan"

    def fit(self, X):
        self.mean_ = X.mean(axis=0)
        self.mad_ = np.abs(X - self.mean_).mean(axis=0)
        return self

    def score(self, X):
        return (np.abs(X - self.mean_) / (self.mad_ + EPS)).sum(axis=1)


class OCSVM(AnomalyModel):
    name = "OneClassSVM"

    def __init__(self, nu: float = 0.5, gamma: str | float = "scale"):
        self.model = OneClassSVM(kernel="rbf", nu=nu, gamma=gamma)

    def fit(self, X):
        self.model.fit(X)
        return self

    def score(self, X):
        return -self.model.decision_function(X)


class IForest(AnomalyModel):
    name = "IsolationForest"

    def __init__(self, n_estimators: int = 200, seed: int = SEED):
        self.model = IsolationForest(n_estimators=n_estimators, random_state=seed)

    def fit(self, X):
        self.model.fit(X)
        return self

    def score(self, X):
        return -self.model.score_samples(X)


MODEL_FACTORIES = {
    "ScaledManhattan": ScaledManhattan,
    "OneClassSVM": OCSVM,
    "IsolationForest": IForest,
}


class ScaledModel:
    """StandardScaler + model; ikisi de yalnızca enrollment verisine fit edilir."""

    def __init__(self, model: AnomalyModel):
        self.scaler = StandardScaler()
        self.model = model

    def fit(self, X_enroll: np.ndarray) -> "ScaledModel":
        self.model.fit(self.scaler.fit_transform(X_enroll))
        return self

    def score(self, X: np.ndarray) -> np.ndarray:
        return self.model.score(self.scaler.transform(X))


# --------------------------------------------------------------------------- metrikler

def compute_eer(genuine_scores, impostor_scores) -> tuple[float, float]:
    """Equal Error Rate ve o noktadaki eşik.

    Karar kuralı: skor >= eşik ise reddet. FRR = reddedilen genuine oranı,
    FAR = kabul edilen impostor oranı. EER, FAR ve FRR'nin kesiştiği yerdir;
    ROC noktaları arasında doğrusal interpolasyonla bulunur.
    """
    genuine = np.asarray(genuine_scores, dtype=float)
    impostor = np.asarray(impostor_scores, dtype=float)
    if genuine.size == 0 or impostor.size == 0:
        raise ValueError("EER için hem genuine hem impostor skoru gerekli")

    y = np.r_[np.zeros(genuine.size), np.ones(impostor.size)]
    s = np.r_[genuine, impostor]
    frr, tpr, thr = roc_curve(y, s, drop_intermediate=False)  # pozitif = impostor
    far = 1.0 - tpr
    diff = far - frr  # eşik düştükçe azalır: + -> -

    exact = np.flatnonzero(diff == 0)
    if exact.size:
        i = exact[0]
        return float(frr[i]), float(thr[i])
    i = np.flatnonzero(diff < 0)[0]  # ilk işaret değişimi; diff[0] = 1 - tpr[0] > 0
    j = i - 1
    t = diff[j] / (diff[j] - diff[i])
    eer = frr[j] + t * (frr[i] - frr[j])
    return float(eer), float(thr[i])


@dataclass
class ModelEval:
    eer: float
    threshold: float
    roc: tuple[np.ndarray, np.ndarray]  # (FRR, 1 - FAR)


def evaluate_model(factory, X_enroll, X_genuine, X_impostor) -> ModelEval:
    """Scaler + model'i yalnızca enrollment'a fit eder, genuine/impostor'u skorlar."""
    m = ScaledModel(factory()).fit(X_enroll)
    g, im = m.score(X_genuine), m.score(X_impostor)
    eer, thr = compute_eer(g, im)
    frr, tpr, _ = roc_curve(np.r_[np.zeros(g.size), np.ones(im.size)], np.r_[g, im])
    return ModelEval(eer, thr, (frr, tpr))


# --------------------------------------------------------------------------- protokol

@dataclass
class Split:
    participant_id: str
    enroll: pd.DataFrame
    genuine: pd.DataFrame
    impostor: pd.DataFrame


@dataclass
class ScopeResult:
    scope: str
    features: list[str]
    per_user: pd.DataFrame                       # participant_id, model, eer, n_*
    skipped: dict[str, str] = field(default_factory=dict)  # participant_id -> neden
    rocs: dict[str, list[tuple[np.ndarray, np.ndarray]]] = field(default_factory=dict)


def scope_frame(df: pd.DataFrame, scope: str) -> tuple[pd.DataFrame, list[str]]:
    """Kırılıma ait satırlar ve hepsinde tanımlı (NaN içermeyen) özellikler."""
    sub = df if scope == "ALL" else df[df["task_type"] == scope]
    feats = [c for c in df.columns if c not in META_COLUMNS]
    feats = [c for c in feats if sub[c].notna().all()] if len(sub) else []
    return sub, feats


def split_user(df: pd.DataFrame, participant_id: str, k: int) -> Split:
    mine = df[df["participant_id"] == participant_id].sort_values("submitted_at", kind="stable")
    return Split(
        participant_id=participant_id,
        enroll=mine.iloc[:k],
        genuine=mine.iloc[k:],
        impostor=df[df["participant_id"] != participant_id],
    )


def evaluate_scope(df: pd.DataFrame, scope: str, k: int, models=MODEL_FACTORIES) -> ScopeResult:
    sub, feats = scope_frame(df, scope)
    result = ScopeResult(scope=scope, features=feats, per_user=pd.DataFrame())
    rows = []

    for pid in sorted(sub["participant_id"].unique()):
        split = split_user(sub, pid, k)
        n_own = len(split.enroll) + len(split.genuine)
        if n_own < k + 1:
            result.skipped[pid] = f"{n_own} oturum (en az {k + 1} gerekli)"
            continue
        if split.impostor.empty:
            result.skipped[pid] = "impostor oturumu yok (tek kişi)"
            continue
        if not feats:
            result.skipped[pid] = "ortak özellik yok"
            continue

        X_enroll = split.enroll[feats].to_numpy(float)
        X_gen = split.genuine[feats].to_numpy(float)
        X_imp = split.impostor[feats].to_numpy(float)

        for name, factory in models.items():
            ev = evaluate_model(factory, X_enroll, X_gen, X_imp)
            result.rocs.setdefault(name, []).append(ev.roc)
            rows.append({
                "scope": scope, "participant_id": pid, "model": name, "eer": ev.eer, "threshold": ev.threshold,
                "n_enroll": len(X_enroll), "n_genuine": len(X_gen), "n_impostor": len(X_imp),
            })

    result.per_user = pd.DataFrame(rows)
    return result


def summarize(results: list[ScopeResult]) -> pd.DataFrame:
    """Model x task_type tablosu: 'ortalama ± std (n kişi)'."""
    per_user = pd.concat([r.per_user for r in results if not r.per_user.empty], ignore_index=True) \
        if any(not r.per_user.empty for r in results) else pd.DataFrame(columns=["scope", "model", "eer"])
    table = pd.DataFrame(index=list(MODEL_FACTORIES), columns=list(TASK_SCOPES), dtype=object)
    for r in results:
        for model in MODEL_FACTORIES:
            e = per_user.loc[(per_user["scope"] == r.scope) & (per_user["model"] == model), "eer"]
            table.loc[model, r.scope] = "—" if e.empty else f"{e.mean():.3f} ± {e.std(ddof=0):.3f} (n={len(e)})"
    table.index.name = "model"
    return table


# --------------------------------------------------------------------------- ROC

COLORS = {"ScaledManhattan": "#257de0", "OneClassSVM": "#f47230", "IsolationForest": "#00b894"}


def mean_roc(curves, grid):
    """Kişi başına ROC'ların dikey ortalaması (ortak FRR ızgarasında)."""
    tprs = [np.interp(grid, fpr, tpr) for fpr, tpr in curves]
    return np.mean(tprs, axis=0)


def plot_rocs(results: list[ScopeResult], path: Path, title: str) -> None:
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    grid = np.linspace(0, 1, 201)
    fig, axes = plt.subplots(1, len(results), figsize=(4.2 * len(results), 4.4), sharey=True)
    axes = np.atleast_1d(axes)
    for ax, r in zip(axes, results):
        ax.plot([0, 1], [0, 1], ls="--", lw=1, color="#9c9c9c", label="Şans")
        for name, curves in r.rocs.items():
            eers = r.per_user.loc[r.per_user["model"] == name, "eer"]
            ax.plot(grid, mean_roc(curves, grid), lw=2, color=COLORS[name],
                    label=f"{name} (EER {eers.mean():.3f})")
        n_users = r.per_user["participant_id"].nunique() if not r.per_user.empty else 0
        ax.set_title(f"{r.scope}  ·  {n_users} kişi", fontsize=11, color="#191919")
        ax.set_xlabel("FRR (reddedilen genuine)", color="#666666")
        ax.set_xlim(0, 1)
        ax.set_ylim(0, 1.01)
        ax.grid(color="#efefef", lw=0.8)
        for s in ("top", "right"):
            ax.spines[s].set_visible(False)
        for s in ("left", "bottom"):
            ax.spines[s].set_color("#cccccc")
        ax.tick_params(colors="#666666")
        if not r.rocs:
            ax.text(0.5, 0.5, "yeterli veri yok", ha="center", va="center", color="#666666")
        ax.legend(loc="lower right", fontsize=8, frameon=False)
    axes[0].set_ylabel("1 − FAR (reddedilen impostor)", color="#666666")
    fig.suptitle(title, fontsize=12, color="#191919")
    fig.tight_layout()
    path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(path, dpi=150)
    plt.close(fig)


# --------------------------------------------------------------------------- CLI

NEURALBANK_SCOPES = ("ALL", "LOGIN", "DASHBOARD", "TRANSFER")


def run(df: pd.DataFrame, k: int) -> list[ScopeResult]:
    if "genuine" in df.columns:
        # NeuralBank verisi: bu protokolde impostor = başka kişilerin kendi oturumları (zero-effort).
        # Saldırgan denemeleri hesap sahibinin participant_id'sini taşır; enrollment'a karışmasınlar.
        # Gerçek saldırgan değerlendirmesi: neuralbank_eval.py.
        return [evaluate_scope(df[df["genuine"]], scope, k) for scope in NEURALBANK_SCOPES]
    return [evaluate_scope(df, scope, k) for scope in TASK_SCOPES]


def main(argv=None) -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--source", choices=["synthetic", "csv"], default="synthetic")
    p.add_argument("--enroll", type=int, default=3, help="enrollment oturum sayısı (k)")
    p.add_argument("--csv", type=Path, default=DEFAULT_CSV, help="--source csv için dosya")
    p.add_argument("--language", choices=["tr", "en"], default=None,
                   help="--source csv: içerik dili (veride iki dil varsa zorunlu; diller karıştırılmaz)")
    p.add_argument("--users", type=int, default=20, help="sentetik: kişi sayısı")
    p.add_argument("--sessions", type=int, default=15, help="sentetik: kişi başına oturum")
    p.add_argument("--noise", type=float, default=0.5, help="sentetik: gürültü / kişiler arası std")
    args = p.parse_args(argv)
    if args.enroll < 1:
        p.error("--enroll en az 1 olmalı")

    if args.source == "synthetic":
        from synthetic import generate
        df = generate(n_users=args.users, n_sessions=args.sessions, noise=args.noise)
        title = f"Sentetik veri (users={args.users}, sessions={args.sessions}, noise={args.noise}, k={args.enroll})"
        print("UYARI: sentetik veri — sonuçlar pipeline'ın çalıştığını gösterir, davranışsal biyometri hakkında bir şey söylemez.\n")
    else:
        df, language = filter_language(load_vectors(args.csv), args.language)
        title = f"Gerçek veri ({args.csv.name}, dil: {language}, k={args.enroll})"

    print(f"{len(df)} oturum, {df['participant_id'].nunique()} kişi, enrollment k={args.enroll}\n")
    results = run(df, args.enroll)

    for r in results:
        print(f"[{r.scope}] {len(r.features)} özellik"
              f", {r.per_user['participant_id'].nunique() if not r.per_user.empty else 0} kişi değerlendirildi"
              f", {len(r.skipped)} kişi atlandı")
        for pid, why in r.skipped.items():
            print(f"    atlandı: {pid[:8]}… — {why}")

    table = summarize(results)
    print("\nEER (kişi başına ortalama ± std):")
    print(table.to_string())

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    per_user = pd.concat([r.per_user for r in results], ignore_index=True)
    per_user.to_csv(OUT_DIR / f"eer_per_user_{args.source}.csv", index=False)
    table.to_csv(OUT_DIR / f"eer_summary_{args.source}.csv")
    roc_path = OUT_DIR / f"roc_{args.source}.png"
    plot_rocs(results, roc_path, title)
    print(f"\nÇıktılar: {OUT_DIR}/ (roc_{args.source}.png, eer_summary_{args.source}.csv, eer_per_user_{args.source}.csv)")


if __name__ == "__main__":
    main()
