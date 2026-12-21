"""algo_v2: kritik katmanın Python eşi (Java CriticalEngineTest ile aynı davranış) ve rapor betiği."""
import json

import pytest

from algo_v2 import algo_report
from algo_v2 import critical_mirror as cm

NAMES = ["user_flightMeanMs", "pwd_flightMeanMs", "user_dwellMeanMs", "pwd_dwellMeanMs"]
PROFILE = [[150, 120, 90, 85], [155, 125, 92, 86], [160, 118, 91, 88], [148, 122, 89, 84], [152, 121, 90, 85]]


def test_login_typing_speed_is_one_family():
    assert cm.family("LOGIN", "user_flightMeanMs") == "typing-speed"
    assert cm.family("LOGIN", "pwd_totalTypingTimeMs") == "typing-speed"
    assert cm.family("LOGIN", "pwd_dwellMeanMs") != "typing-speed"
    anoms = cm.evaluate("LOGIN", NAMES, [450, 380, 90, 85], PROFILE)
    assert sum(1 for a in anoms if a[3] == 4) == 2
    assert cm.decide([("LOGIN", a) for a in anoms], True) == ("NORMAL", [])


def test_pair_family_and_levels():
    assert cm.family("PARAGRAPH", "para_dd_a_r") == cm.family("PARAGRAPH", "para_ddn_a_r") == "pair:a_r"
    assert [cm.level(z, False, cm.DEFAULT) for z in (1.9, 2, 3, 4, 6)] == [0, 1, 2, 3, 4]
    assert cm.level(7, True, cm.DEFAULT) == 3  # fare: 1,5 katı


def test_two_independent_criticals_block_and_mouse_never_blocks_alone():
    crit = lambda fam, grp="OTHER": (fam, grp, 9.0, 4, fam)
    assert cm.decide([("LOGIN", crit("a")), ("DIGIT_CODE", crit("b"))], True)[0] == "BLOCK"
    mouse = [("MOUSE_TRACE", crit("x", "MOUSE")), ("MOUSE_SLIDER", crit("y", "MOUSE"))]
    assert cm.decide(mouse, True) == ("HIGH_RISK", ["MOUSE_CRITICAL_COUNT"])
    assert cm.decide([], False)[0] == "INSUFFICIENT_DATA"


def test_one_off_features_are_capped_and_small_profiles_are_insufficient():
    names = ["para_pauseTotalMs", "para_dwellMeanMs", "para_flightMeanMs"]
    prof = [[3000, 95, 160], [3100, 96, 161], [2900, 94, 159], [3050, 95, 160], [2950, 95, 160]]
    anoms = cm.evaluate("PARAGRAPH", names, [40000, 95, 160], prof)
    assert [(a[4], a[3]) for a in anoms] == [("para_pauseTotalMs", 2)]
    assert cm.evaluate("PARAGRAPH", names, [3000, 95, 160], prof[:3]) is None


def _write(tmp_path, rows, profiles):
    seg = tmp_path / "segments.txt"
    seg.write_text("\n".join("|".join(r) for r in rows) + "\n", encoding="utf-8")
    pro = tmp_path / "profiles.txt"
    pro.write_text("\n".join("|".join(p) for p in profiles) + "\n", encoding="utf-8")
    return str(seg), str(pro)


def test_validate_matches_stored_java_result(tmp_path, capsys):
    rows, ids = [], []
    for i, x in enumerate(PROFILE):
        ids.append(f"p{i}")
        rows.append([f"b{i}", "acc", "acc", "f", "COLLECTION", "LOGIN", f"p{i}", f"2026-01-0{i + 1}", "ENROLLING",
                     "", "", "0", "", ",".join(NAMES), ",".join(map(str, x))])
    x = [450, 380, 90, 85]
    means, mads = cm.fit(PROFILE)
    score = cm.score("LOGIN", NAMES, x, means, mads)
    anoms = cm.evaluate("LOGIN", NAMES, x, PROFILE)
    critical = {"sufficient": True, "decision": "NORMAL",
                "anomalies": [{"feature": a[4], "z": a[2]} for a in anoms]}
    rows.append(["b9", "acc", "acc", "f", "DEMO", "LOGIN", "v1", "2026-01-09", "REJECTED", repr(score),
                 str(cm.seg_risk(score)), str(cm.seg_risk(score)), json.dumps(critical), ",".join(NAMES),
                 ",".join(map(str, x))])
    seg, pro = _write(tmp_path, rows, [["acc", "LOGIN", ",".join(ids)]])
    assert algo_report.main(["validate", "--segments", seg, "--profiles", pro]) == 0
    assert "0 fark" in capsys.readouterr().out
    assert algo_report.main(["report", "--segments", seg, "--profiles", pro, "--label", "acc=Kişi"]) == 0
    out = capsys.readouterr().out
    assert "Kişi doğrulama 1" in out and "Kişi LOO 5" in out
    assert "Sentetik veri yok" in out


@pytest.mark.parametrize("value,expected", [(499, "ALLOW"), (500, "STEP_UP"), (800, "BLOCK")])
def test_action_thresholds(value, expected):
    assert algo_report.act(value) == expected
