"""Pipeline'ı gerçek veri olmadan denemek için sahte oturum verisi.

Her kullanıcının kendi ortalama vektörü vardır; oturumları bu ortalamanın etrafında
gürültülüdür. Çıktı load.load_vectors() ile aynı formattadır.

UYARI: Bu veriden çıkan EER değerleri hiçbir şey kanıtlamaz; ayrılabilirliği
doğrudan `noise` parametresi belirler.
"""
from __future__ import annotations

import uuid

import numpy as np
import pandas as pd

SEED = 42
TASK_TYPES = ("LOGIC", "MATH", "PUZZLE")

# Ortak özellikler: (isim, popülasyon ortalaması, kişiler arası std)
COMMON_FEATURES = [
    ("completionTimeMs", 40000.0, 12000.0),
    ("firstActionLatencyMs", 8000.0, 3000.0),
    ("writingDeletingRatio", 4.0, 1.5),
    ("backtrackingFrequency", 0.15, 0.05),
    ("pauseCount", 4.0, 1.5),
    ("meanHesitationMs", 6000.0, 2000.0),
    ("navigationCount", 2.0, 1.0),
    ("dwellMeanMs", 110.0, 25.0),
    ("dwellStdMs", 40.0, 12.0),
    ("flightMeanMs", 300.0, 80.0),
    ("flightStdMs", 250.0, 70.0),
    ("mouseSpeedMean", 0.8, 0.25),
    ("mouseSpeedStd", 0.6, 0.2),
    ("mouseStraightnessMean", 0.6, 0.12),
]
# Görev tipine özel özellikler (backend extractor'larıyla aynı isimler)
TASK_FEATURES = {
    "LOGIC": [("answerRevisionCount", 2.0, 1.0)],
    "MATH": [("digitCorrectionRate", 0.1, 0.05)],
    "PUZZLE": [("puzzleCellClickCount", 8.0, 3.0), ("distinctPuzzleCellCount", 4.0, 1.5)],
}


def generate(n_users: int = 20, n_sessions: int = 10, noise: float = 0.3, seed: int = SEED) -> pd.DataFrame:
    """Sahte oturumlar üretir.

    noise: oturum gürültüsünün std'si, kişiler arası std'ye oranla. 0'a yakınsa kişiler
    kolayca ayrılır, büyüdükçe (ör. 3) kişiler birbirine karışır.
    """
    rng = np.random.default_rng(seed)
    base = pd.Timestamp("2026-11-01", tz="UTC")
    all_specs = COMMON_FEATURES + [s for specs in TASK_FEATURES.values() for s in specs]

    rows = []
    for _ in range(n_users):
        pid = str(uuid.UUID(int=int(rng.integers(0, 2**63)), version=4))
        # Kişinin kendi ortalaması: popülasyon ortalaması + kişiye özgü sapma
        user_mean = {name: mu + rng.normal(0.0, sd) for name, mu, sd in all_specs}
        t = base + pd.Timedelta(minutes=float(rng.uniform(0, 60 * 24)))
        for s in range(n_sessions):
            task_type = TASK_TYPES[s % len(TASK_TYPES)]
            specs = COMMON_FEATURES + TASK_FEATURES[task_type]
            row = {
                "participant_id": pid,
                "session_id": str(uuid.UUID(int=int(rng.integers(0, 2**63)), version=4)),
                "task_type": task_type,
                "submitted_at": t,
            }
            for name, _mu, sd in specs:
                # Fiziksel olarak negatif olamayan değerler: 0'da kırp
                row[name] = max(0.0, user_mean[name] + rng.normal(0.0, noise * sd))
            rows.append(row)
            t += pd.Timedelta(minutes=float(rng.uniform(2, 30)))

    df = pd.DataFrame(rows)
    feature_order = [n for n, _, _ in all_specs]
    return df[["participant_id", "session_id", "task_type", "submitted_at", *feature_order]].sort_values(
        ["participant_id", "submitted_at"], ignore_index=True
    )


if __name__ == "__main__":
    print(generate().head())


# --------------------------------------------------------------------------- NeuralBank

# Mevcut batarya ve backend'in varsayılan ağırlıkları (application.properties, neuralbank.risk.weights)
NEURALBANK_SEGMENTS = ("LOGIN", "PARAGRAPH", "DIGIT_CODE", "MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE", "STROOP")
_SEGMENT_WEIGHTS = {"LOGIN": 0.2, "PARAGRAPH": 0.25, "DIGIT_CODE": 0.15, "MOUSE_TARGET": 0.1, "MOUSE_SLIDER": 0.1,
                    "MOUSE_TRACE": 0.1, "STROOP": 0.1}


def generate_neuralbank(n_accounts: int = 8, genuine_per_account: int = 2, attacks_per_account: int = 1,
                        separation: float = 2.0, verification_threshold: float = 3.0,
                        include_excluded: bool = False, seed: int = SEED) -> pd.DataFrame:
    """export.sh + load_vectors çıktısı biçiminde sahte NeuralBank segmentleri (özellik sütunu yok).

    Gerçek kullanıcının davranış skoru ~|N(2, 0.8)|, saldırganınki ~|N(2 + separation, 1.2)|.
    Risk, backend formülünün sadeleştirilmiş hâli: segment riski = 1000 · min(skor / (2·eşik), 1),
    toplam = o ana kadarki segmentlerin ağırlıklı ortalaması + kural puanı (saldırganların bir
    kısmı şifreyi yapıştırır: +350).

    include_excluded: export.sh'nin dışarıda bıraktığı satırları da ekler (ENROLLING ve DEMO);
    yalnızca filtre testleri için.
    """
    rng = np.random.default_rng(seed)
    base = pd.Timestamp("2026-12-17", tz="UTC")
    new_id = lambda: str(uuid.UUID(int=int(rng.integers(0, 2**63)), version=4))  # noqa: E731
    accounts = [new_id() for _ in range(n_accounts)]
    rows = []
    t = base

    def visit(account, actor, mode="COLLECTION", profile_status="SCORED"):
        nonlocal t
        genuine = account == actor
        bank = new_id()
        rule_points = 350 if (not genuine and rng.random() < 0.3) else 0
        weighted, weights = 0.0, 0.0
        for seg in NEURALBANK_SEGMENTS:
            t += pd.Timedelta(seconds=float(rng.uniform(20, 120)))
            if profile_status == "ENROLLING":
                score, seg_risk = float("nan"), float("nan")
            else:
                mu, sd = (2.0, 0.8) if genuine else (2.0 + separation, 1.2)
                score = abs(float(rng.normal(mu, sd)))
                seg_risk = float(round(1000 * min(score / (2 * verification_threshold), 1.0)))
                weighted += _SEGMENT_WEIGHTS[seg] * seg_risk
                weights += _SEGMENT_WEIGHTS[seg]
            points = rule_points if seg == "LOGIN" else 0
            behavior = weighted / weights if weights else 0.0
            risk = float(min(1000, round(behavior) + rule_points))
            rows.append({
                "participant_id": account, "actor": actor, "genuine": genuine, "mode": mode,
                "bank_session_id": bank, "session_id": new_id(), "segment": seg, "task_type": seg,
                "submitted_at": t, "profile_status": profile_status, "behavior_score": score,
                "segment_risk": seg_risk, "rule_points": float(points), "risk_score": risk,
                "action": "BLOCK" if risk >= 800 else "STEP_UP" if risk >= 500 else "ALLOW",
                "rules_fired": ["PASTE_PASSWORD"] if points else [],
            })
        t += pd.Timedelta(hours=float(rng.uniform(1, 12)))

    for i, account in enumerate(accounts):
        if include_excluded:
            visit(account, account, profile_status="ENROLLING")
            visit(account, account, mode="DEMO")
        for _ in range(genuine_per_account):
            visit(account, account)
        for j in range(attacks_per_account):
            visit(account, accounts[(i + 1 + j) % n_accounts] if n_accounts > 1 else new_id())

    return pd.DataFrame(rows).sort_values(["participant_id", "submitted_at"], ignore_index=True)
