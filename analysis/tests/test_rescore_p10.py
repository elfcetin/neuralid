import pytest

from rescore_p10 import Variant, build_variants, contribution, effective_mad, participant_user_id


def test_participant_user_id_matches_frontend():
    # frontend/src/services/participantId.test.js ile aynı namespace; normalizasyon dahil
    assert participant_user_id(" p10 ") == participant_user_id("P10")
    assert participant_user_id("P10") == "9338d010-b87d-5caf-a752-6259e236e3e3"


def test_old_formula_matches_backend_floors():
    assert effective_mad("pauseCount", 0.0, 1e-6) == 1.0
    assert effective_mad("dwellMeanMs", 100.0, 2.0) == pytest.approx(10.0)
    assert effective_mad("flight_n_a", -7.0, 4.9) == pytest.approx(4.9)
    assert contribution("flight_n_a", 400.0, -7.0, 4.9) == 10.0  # tavan


def test_ms_floor_only_on_ms_features():
    assert effective_mad("flight_n_a", -7.0, 4.9, ms_floor=20) == 20
    assert effective_mad("mouseSpeedMean", 0.4, 0.01, ms_floor=20) == pytest.approx(0.04)


def test_group_weighting_typing_only():
    names = ["completionTimeMs", "dwell_a", "dwell_b", "flight_a_b"]
    x, means, mads = [10, 1, 1, 5], [10, 0, 0, 0], [1, 1, 1, 1]
    v = Variant("g", "g", group_weighting=True)
    # gruplar: global 0, dwell_* 1, flight_* 5 → (0 + 1 + 5) / 3
    assert v.score("TYPING", names, x, means, mads) == pytest.approx(2.0)
    # diğer tiplerde düz ortalama: (0 + 1 + 1 + 5) / 4
    assert v.score("LOGIC", names, x, means, mads) == pytest.approx(1.75)


def test_drops():
    names = ["firstActionLatencyMs", "meanHesitationMs", "mouseSpeedMean"]
    x, means, mads = [1, 9, 9], [1, 0, 0], [1, 1, 1]
    assert Variant("d", "d", drop_duplicates=True).score("MATH", names, x, means, mads) == pytest.approx(4.5)
    assert Variant("m", "m", drop_mouse=True).score("TYPING", names, x, means, mads) == pytest.approx(4.5)
    # fare özellikleri yalnızca TYPING ve CODE_ENTRY'den çıkar
    assert Variant("m", "m", drop_mouse=True).score("MATH", names, x, means, mads) == pytest.approx(6.0)


def test_backend_variant_is_changes_1_3_4():
    v = {x.key: x for x in build_variants(20.0)}["backend"]
    assert (v.ms_floor, v.group_weighting, v.drop_duplicates, v.drop_mouse) == (20.0, False, True, True)
