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
