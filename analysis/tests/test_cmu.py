import pytest

from cmu_benchmark import DEFAULT_CSV, feature_sets, full_features, load_cmu

pytestmark = pytest.mark.skipif(
    not DEFAULT_CSV.exists(), reason="CMU verisi yok (README: CMU benchmark bölümüne bakın)")


def test_loader_reads_51_subjects_x_400_reps_and_31_features():
    df = load_cmu()
    counts = df.groupby("subject").size()
    assert len(counts) == 51
    assert (counts == 400).all()
    feats = full_features(df)
    assert len(feats) == 31
    assert sum(f.startswith("H.") for f in feats) == 11
    assert sum(f.startswith("DD.") for f in feats) == 10
    assert sum(f.startswith("UD.") for f in feats) == 10
    assert df[feats].notna().all().all()


def test_summary_set_has_four_features():
    sets = feature_sets(load_cmu())
    assert list(sets["SUMMARY"].columns) == ["subject", "dwellMean", "dwellStd", "flightMean", "flightStd"]
    assert sets["FULL"].shape[1] == 1 + 31
