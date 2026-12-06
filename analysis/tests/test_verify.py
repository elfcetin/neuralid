import numpy as np
import pandas as pd
import pytest

from load import feature_columns, load_vectors, parse_pg_array
from synthetic import generate
from verify import (
    MODEL_FACTORIES,
    ScaledManhattan,
    ScaledModel,
    compute_eer,
    evaluate_scope,
    scope_frame,
    split_user,
)


# ----------------------------------------------------------------------------- EER

def test_eer_known_example():
    # Eşik (0.35, 0.4] arasında: genuine 0.4 reddedilir (FRR 1/4),
    # impostor 0.35 kabul edilir (FAR 1/4) -> EER = 0.25
    eer, _ = compute_eer([0.1, 0.2, 0.3, 0.4], [0.35, 0.5, 0.6, 0.7])
    assert eer == pytest.approx(0.25)


def test_eer_perfect_separation_is_zero():
    eer, thr = compute_eer([0.1, 0.2, 0.3], [0.7, 0.8, 0.9])
    assert eer == pytest.approx(0.0)
    assert 0.3 < thr <= 0.7


def test_eer_identical_distributions_is_half():
    eer, _ = compute_eer([1, 2, 3, 4], [1, 2, 3, 4])
    assert eer == pytest.approx(0.5)


def test_eer_interpolates_between_roc_points():
    # 1 genuine, 2 impostor. Hiçbir eşikte FAR == FRR değil:
    #   eşik 0.6 -> (FRR 0, FAR 1/2), eşik 0.5 -> (FRR 1, FAR 1/2).
    # Bu iki ROC noktası arasındaki doğru FAR = FRR'yi 1/2'de keser.
    eer, _ = compute_eer([0.5], [0.4, 0.6])
    assert eer == pytest.approx(0.5)


# ----------------------------------------------------------------------- sentetik

def _mean_eer(noise):
    df = generate(n_users=15, n_sessions=12, noise=noise)
    res = evaluate_scope(df, "ALL", k=3)
    return res.per_user.groupby("model")["eer"].mean()


def test_low_noise_is_clearly_easier_than_high_noise():
    low, high = _mean_eer(0.1), _mean_eer(3.0)
    for model in MODEL_FACTORIES:
        assert low[model] + 0.15 < high[model], (model, low[model], high[model])
    assert low["ScaledManhattan"] < 0.05
    assert high["ScaledManhattan"] > 0.25


def test_synthetic_matches_load_format(tmp_path):
    df = generate(n_users=2, n_sessions=3)
    # synthetic -> Postgres-benzeri CSV -> load_vectors: aynı sütunlar geri gelmeli
    feats = feature_columns(df)
    rows = []
    for _, r in df.iterrows():
        present = [f for f in feats if pd.notna(r[f])]
        rows.append({
            "participant_id": r["participant_id"], "session_id": r["session_id"],
            "task_type": r["task_type"], "submitted_at": r["submitted_at"].isoformat(),
            "feature_names": "{" + ",".join(present) + "}",
            "features": "{" + ",".join(repr(float(r[f])) for f in present) + "}",
        })
    path = tmp_path / "v.csv"
    pd.DataFrame(rows).to_csv(path, index=False)
    loaded = load_vectors(path)
    assert set(loaded.columns) == set(df.columns)
    pd.testing.assert_series_equal(
        loaded["dwellMeanMs"].reset_index(drop=True), df["dwellMeanMs"].reset_index(drop=True))


def test_parse_pg_array_handles_quotes_and_null():
    assert parse_pg_array('{a,"b c","x\\"y",NULL,"NULL"}') == ["a", "b c", 'x"y', None, "NULL"]
    assert parse_pg_array("{}") == []


# ------------------------------------------------------------------------ sızıntı

@pytest.fixture
def df():
    return generate(n_users=5, n_sessions=8, noise=0.5)


def test_enrollment_is_first_k_and_disjoint_from_test(df):
    pid = df["participant_id"].iloc[0]
    s = split_user(df, pid, k=3)
    enroll_ids = set(s.enroll["session_id"])
    assert len(enroll_ids) == 3
    assert enroll_ids.isdisjoint(s.genuine["session_id"])
    assert enroll_ids.isdisjoint(s.impostor["session_id"])
    assert (s.impostor["participant_id"] != pid).all()
    assert s.enroll["submitted_at"].max() < s.genuine["submitted_at"].min()
    # Girdi sırası karışık olsa da enrollment en erken oturumlardır
    shuffled = split_user(df.sample(frac=1, random_state=0), pid, k=3)
    assert set(shuffled.enroll["session_id"]) == enroll_ids


def test_scaler_and_model_fit_only_on_enrollment(df):
    pid = df["participant_id"].iloc[0]
    _, feats = scope_frame(df, "ALL")
    s = split_user(df, pid, k=3)
    X_enroll = s.enroll[feats].to_numpy(float)

    m = ScaledModel(ScaledManhattan()).fit(X_enroll)
    np.testing.assert_allclose(m.scaler.mean_, X_enroll.mean(axis=0))
    np.testing.assert_allclose(m.model.mean_, 0.0, atol=1e-9)


def test_test_data_does_not_change_enrollment_model(df):
    """Test/impostor verisini bozmak, kişinin modelinin enrollment'tan ürettiği skorları değiştirmemeli."""
    pid = df["participant_id"].iloc[0]
    _, feats = scope_frame(df, "ALL")

    def enrollment_self_scores(frame):
        s = split_user(frame, pid, k=3)
        X = s.enroll[feats].to_numpy(float)
        return {name: ScaledModel(f()).fit(X).score(X) for name, f in MODEL_FACTORIES.items()}

    tampered = df.copy()
    test_mask = ~tampered["session_id"].isin(split_user(df, pid, 3).enroll["session_id"])
    tampered.loc[test_mask, feats] *= 1000.0

    before, after = enrollment_self_scores(df), enrollment_self_scores(tampered)
    for name in MODEL_FACTORIES:
        np.testing.assert_allclose(before[name], after[name])


def test_users_without_enough_sessions_are_skipped(df):
    pid = df["participant_id"].iloc[0]
    short = df[(df["participant_id"] != pid) | (df["session_id"].isin(df[df["participant_id"] == pid]["session_id"].iloc[:3]))]
    res = evaluate_scope(short, "ALL", k=3)
    assert pid in res.skipped
    assert pid not in set(res.per_user["participant_id"])
    assert res.per_user["participant_id"].nunique() == 4
