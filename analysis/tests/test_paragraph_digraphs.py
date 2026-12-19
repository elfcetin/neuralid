"""analysis/paragraph/digraphs.py: Türkçe Q klavye modeli ve digraf sınıflandırması."""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "paragraph"


def load(name):
    spec = importlib.util.spec_from_file_location(f"paragraph_{name}", ROOT / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


dg = load("digraphs")
cand = load("candidates")


def test_turkish_q_layout():
    # Türkçe Q'ya özgü konumlar: ı, ğ, ü üst satırda; ş, i orta satırda; ö, ç alt satırda
    assert (dg.KEYS["ı"].y, dg.KEYS["ğ"].y, dg.KEYS["ü"].y) == (1, 1, 1)
    assert (dg.KEYS["ş"].y, dg.KEYS["i"].y) == (2, 2)
    assert (dg.KEYS["ö"].y, dg.KEYS["ç"].y) == (3, 3)
    assert dg.KEYS["i"].x > dg.KEYS["ş"].x > dg.KEYS["l"].x
    assert dg.KEYS["ı"].x == dg.KEYS["u"].x + 1          # ı, ABD Q'daki i'nin yerinde
    # Eller ve parmaklar
    assert {dg.KEYS[c].hand for c in "qazxswedcrfvtgb"} == {dg.LEFT}
    assert {dg.KEYS[c].hand for c in "yhnujmıkölçoşpiğü"} == {dg.RIGHT}
    assert dg.KEYS["ç"].finger == dg.RING and dg.KEYS["ö"].finger == dg.MIDDLE
    assert {dg.KEYS[c].finger for c in "pğüşi"} == {dg.PINKY}


def test_distance_classes():
    assert "yakın" in dg.classify("a", "s")
    assert "yakın" in dg.classify("e", "r")
    assert "orta" in dg.classify("a", "r")
    for pair in ("zı", "qm", "ak", "di", "el"):
        assert "uzak" in dg.classify(*pair), pair
    assert dg.classify("l", "l") >= {"tekrar"} and not dg.classify("l", "l") & {"yakın", "orta", "uzak"}


def test_hand_finger_and_turkish_classes():
    assert "el değiştirme" in dg.classify("a", "k")
    assert "aynı el" in dg.classify("a", "s")
    for pair in ("de", "ık", "ol", "un", "az", "iş", "rt"):
        assert "aynı parmak" in dg.classify(*pair), pair
    assert "aynı parmak" not in dg.classify("k", "k")       # tekrar sayılmaz
    assert "aynı parmak" not in dg.classify("a", "s")
    assert "Türkçe" in dg.classify("ç", "a") and "Türkçe" in dg.classify("a", "ı")
    assert "Türkçe" not in dg.classify("a", "i")


def test_digraphs_stay_inside_words_and_lowercase_turkish():
    assert dg.digraphs("Iş ok, İz.") == [("ı", "ş"), ("o", "k"), ("i", "z")]
    assert dg.digraphs("a b") == []


def test_chosen_text_meets_the_brief():
    base = [dg.analyze(t)["far_share"] for t in cand.BASELINES.values()]
    text = cand.CANDIDATES[cand.CHOSEN]
    chosen = dg.analyze(text)
    assert 250 <= chosen["chars"] <= 350
    assert chosen["missing"] == []
    assert all(chosen["counts"][c] >= dg.MIN_PER_CATEGORY for c in dg.REQUIRED), chosen["counts"]
    assert chosen["far_share"] >= 0.40 and chosen["far_share"] > max(base)
    assert text == text.lower()                                   # büyük harf yok
    assert not any(c in text for c in "âîûÂÎÛ")                   # şapkalı harf yok


def test_backend_uses_the_chosen_text():
    repo = Path(__file__).resolve().parents[2]
    text = cand.CANDIDATES[cand.CHOSEN]
    migration = (repo / "backend/src/main/resources/db/migration/V10__paragraph_text.sql").read_text(encoding="utf-8")
    extractor = (repo / "backend/src/main/java/neuralid/backend/service/extraction/ParagraphFeatureExtractor.java"
                 ).read_text(encoding="utf-8")
    assert f"'{text}'" in migration
    assert all(sentence in extractor for sentence in text.split(". "))
    for text in cand.CANDIDATES.values():
        r = dg.analyze(text)
        assert 250 <= r["chars"] <= 350 and r["missing"] == [], r
