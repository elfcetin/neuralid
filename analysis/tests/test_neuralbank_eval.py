import numpy as np
import pandas as pd
import pytest

from load import feature_columns, load_vectors
from neuralbank_eval import (
    SCOPES,
    SEGMENTS,
    SESSION,
    classification,
    evaluate,
    filter_source,
    main,
    operating_point,
    results_table,
    scope_scores,
    select_rows,
    session_totals,
    to_markdown,
)
from synthetic import generate_neuralbank


def _scope(evals, name):
    return next(e for e in evals if e.scope == name)


# ------------------------------------------------------------------------ load.py

def test_load_reads_the_neuralbank_export_format(tmp_path):
    # export.sh'nin yazdığı biçim: genuine t/f, ENROLLING'de boş skor, Postgres dizileri
    path = tmp_path / "v.csv"
    path.write_text(
        "participant_id,actor,genuine,mode,bank_session_id,session_id,segment,submitted_at,profile_status,"
        "behavior_score,segment_risk,rule_points,risk_score,action,rules_fired,feature_names,features\n"
        "a1,a1,t,COLLECTION,b1,s1,LOGIN,2026-12-17 10:00:00+00,SCORED,2.5,417,0,146,ALLOW,{},"
        "\"{pwd_flightMeanMs,pasteCount}\",\"{118.5,0}\"\n"
        "a1,x9,f,COLLECTION,b2,s2,TRANSFER,2026-12-17 11:00:00+00,UNSCORED,,,350,350,ALLOW,"
        "\"{PASTE_PASSWORD}\",{},{}\n",
        encoding="utf-8")
    df = load_vectors(path)

    assert list(df["genuine"]) == [True, False]
    assert list(df["task_type"]) == ["LOGIN", "TRANSFER"]
    assert df["behavior_score"].iloc[0] == pytest.approx(2.5)
    assert np.isnan(df["behavior_score"].iloc[1])
    assert list(df["risk_score"]) == [146.0, 350.0]
    assert df["rules_fired"].tolist() == [[], ["PASTE_PASSWORD"]]
    assert feature_columns(df) == ["pwd_flightMeanMs", "pasteCount"]
    assert np.isnan(df["pwd_flightMeanMs"].iloc[1])


# ---------------------------------------------------------------------------- veri

def test_only_scored_collection_segments_are_used():
    df = generate_neuralbank(n_accounts=3, include_excluded=True)
    assert {"DEMO"} <= set(df["mode"]) and {"ENROLLING"} <= set(df["profile_status"])

    rows = select_rows(df)
    assert set(rows["mode"]) == {"COLLECTION"}
    assert "ENROLLING" not in set(rows["profile_status"])
    # 3 hesap × (2 gerçek + 1 saldırgan) oturum × 7 segment
    assert len(rows) == 3 * 3 * len(SEGMENTS)

    # DEMO oturumları yalnızca istenirse
    with_demo = select_rows(df, modes=("COLLECTION", "DEMO"))
    assert set(with_demo["mode"]) == {"COLLECTION", "DEMO"}
    assert len(with_demo) == 3 * 4 * len(SEGMENTS)
    with pytest.raises(ValueError, match="Bilinmeyen mod"):
        select_rows(df, modes=("LIVE",))


def test_profile_sessions_are_never_evaluated():
    df = generate_neuralbank(n_accounts=3)
    df["in_profile"] = False
    # Bir gerçek kullanıcı segmenti profili kuruyor ama SCORED görünüyor: değerlendirmeye girmez ve uyarı verilir
    first = df.index[df["genuine"]][0]
    df.loc[first, "in_profile"] = True
    rows = select_rows(df)
    assert first not in rows.index
    evals, notes = evaluate(df)
    assert any("profili kuruyor" in n for n in notes)


def test_select_rows_requires_neuralbank_columns():
    with pytest.raises(ValueError, match="genuine"):
        select_rows(pd.DataFrame({"participant_id": [], "segment": []}))


def test_session_total_is_the_last_segments_cumulative_risk():
    t = pd.Timestamp("2026-12-21", tz="UTC")
    df = pd.DataFrame({
        "participant_id": ["a"] * 4, "actor": ["a", "a", "a", "x"], "genuine": [True, True, True, False],
        "bank_session_id": ["b1", "b1", "b1", "b2"],
        # satır sırası karışık: toplam risk en son gönderilen MOUSE_TRACE'inki olmalı
        "segment": ["MOUSE_TRACE", "LOGIN", "PARAGRAPH", "LOGIN"],
        "submitted_at": [t + pd.Timedelta(minutes=3), t, t + pd.Timedelta(minutes=1), t],
        "risk_score": [420.0, 100.0, 300.0, 650.0],
    })
    totals = session_totals(df).set_index("bank_session_id")
    assert totals.loc["b1", "risk_score"] == 420
    assert totals.loc["b1", "last_segment"] == "MOUSE_TRACE"
    assert totals.loc["b1", "n_segments"] == 3
    assert totals.loc["b2", "risk_score"] == 650
    assert not totals.loc["b2", "genuine"]


def test_unscored_segments_are_dropped_from_segment_scopes():
    df = generate_neuralbank(n_accounts=2)
    df.loc[0, "behavior_score"] = np.nan
    seg = df.loc[0, "segment"]
    rows = select_rows(df)
    assert len(scope_scores(rows, seg)) == (rows["segment"] == seg).sum() - 1


# ---------------------------------------------------------------------- metrikler

def test_operating_point():
    frr, far = operating_point([1, 2, 3, 4], [2.5, 5, 6, 7], threshold=3)
    assert frr == pytest.approx(0.5)   # 3 ve 4 reddedilir
    assert far == pytest.approx(0.25)  # 2.5 kabul edilir


def test_classification_metrics_treat_attackers_as_positive():
    # eşik 3: saldırgan 5, 6 yakalanır, 2.5 kaçar; gerçek 4 reddedilir
    m = classification([1, 2, 4], [2.5, 5, 6], threshold=3)
    assert m["precision"] == pytest.approx(2 / 3)
    assert m["recall"] == pytest.approx(2 / 3)
    assert m["f1"] == pytest.approx(2 / 3)
    none = classification([1, 2], [1.5], threshold=3)   # hiçbir şey reddedilmedi
    assert np.isnan(none["precision"]) and none["recall"] == 0 and np.isnan(none["f1"])


def test_too_little_real_data_is_flagged():
    df = generate_neuralbank(n_accounts=1, genuine_per_account=2, attacks_per_account=1)
    _, notes = evaluate(df)
    assert any(n.startswith("VERİ YETERSİZ") for n in notes)


def test_separable_synthetic_data_gives_low_eer_and_a_threshold_between_classes():
    df = generate_neuralbank(n_accounts=10, genuine_per_account=3, attacks_per_account=2, separation=8)
    evals, notes = evaluate(df)
    assert notes == []
    for e in evals:
        assert e.warnings == []
        assert e.eer < 0.05, e.scope
        assert e.auc > 0.95, e.scope
        assert e.genuine.mean() < e.eer_threshold <= e.attacker.max()
    assert _scope(evals, SESSION).n_attacker_sessions == 20
    assert _scope(evals, "LOGIN").attacker.size == 20


def test_overlapping_classes_give_eer_near_half():
    df = generate_neuralbank(n_accounts=20, genuine_per_account=3, attacks_per_account=3, separation=0)
    e = _scope(evaluate(df)[0], "PARAGRAPH")
    assert 0.3 < e.eer < 0.7


def test_few_attackers_warn_but_still_evaluate():
    df = generate_neuralbank(n_accounts=2, attacks_per_account=1)   # 2 saldırgan oturumu
    evals, notes = evaluate(df, min_attackers=3)
    assert any("2 saldırgan oturumu" in n for n in notes)
    for e in evals:
        assert any("güvenilir değil" in w for w in e.warnings)
        assert not np.isnan(e.eer)


def test_no_attackers_gives_nan_eer_and_warning():
    df = generate_neuralbank(n_accounts=3, attacks_per_account=0)
    evals, notes = evaluate(df)
    assert notes and "0 saldırgan" in notes[0]
    for e in evals:
        assert np.isnan(e.eer) and e.roc is None
        assert any("saldırgan skoru yok" in w for w in e.warnings)
    table = results_table(evals)
    assert table["eer"].isna().all()
    assert "| — |" in to_markdown(table, notes, "t")


# ---------------------------------------------------------------------------- CLI

def test_cli_writes_csv_markdown_and_plots(tmp_path, capsys):
    df = generate_neuralbank(n_accounts=1, genuine_per_account=3, attacks_per_account=1)
    # tek hesap: saldırgan yeni bir kişi
    assert (~df["genuine"]).sum() == len(SEGMENTS)
    csv = tmp_path / "vectors.csv"
    out = df.assign(
        genuine=df["genuine"].map({True: "t", False: "f"}),
        submitted_at=df["submitted_at"].map(lambda t: t.isoformat()),
        rules_fired=df["rules_fired"].map(lambda r: "{" + ",".join(r) + "}"),
        feature_names="{}", features="{}",
    ).drop(columns=["task_type"])
    out.to_csv(csv, index=False)

    assert main(["--csv", str(csv), "--out", str(tmp_path / "out")]) == 0
    printed = capsys.readouterr().out
    assert "UYARI" in printed and "1 saldırgan oturumu" in printed

    files = {p.name for p in (tmp_path / "out").iterdir()}
    assert files == {"neuralbank_eval_real.csv", "neuralbank_eval_real.md", "neuralbank_roc_real.png",
                     "neuralbank_scores_real.png"}
    table = pd.read_csv(tmp_path / "out" / "neuralbank_eval_real.csv")
    assert list(table["scope"]) == list(SCOPES)
    assert {"eer", "eer_threshold", "auc", "frr_at_current", "far_at_current", "precision_at_current",
            "recall_at_current", "f1_at_current"} <= set(table.columns)
    md = (tmp_path / "out" / "neuralbank_eval_real.md").read_text(encoding="utf-8")
    assert md.count("\n| ") == len(SCOPES) + 1 and "**Uyarılar**" in md and "VERİ YETERSİZ" in md
    assert (tmp_path / "out" / "neuralbank_roc_real.png").read_bytes()[:4] == b"\x89PNG"


def test_cli_runs_on_fake_data(tmp_path):
    assert main(["--fake", "--out", str(tmp_path)]) == 0
    assert (tmp_path / "neuralbank_scores_fake.png").exists()


def _write_csv(df, path):
    df.assign(
        genuine=df["genuine"].map({True: "t", False: "f"}),
        submitted_at=df["submitted_at"].map(lambda t: t.isoformat()),
        rules_fired=df["rules_fired"].map(lambda r: "{" + ",".join(r) + "}"),
        feature_names="{}", features="{}",
    ).drop(columns=["task_type"]).to_csv(path, index=False)


def test_source_filters_real_and_synthetic_rows(tmp_path, capsys):
    df = generate_neuralbank(n_accounts=6, genuine_per_account=3, attacks_per_account=2)
    accounts = sorted(df["participant_id"].unique())
    synthetic_accounts = set(accounts[:3])
    df["synthetic"] = df["participant_id"].isin(synthetic_accounts)
    csv = tmp_path / "vectors.csv"
    _write_csv(df.assign(synthetic=df["synthetic"].map({True: "t", False: "f"})), csv)

    loaded = load_vectors(csv)
    assert loaded["synthetic"].dtype == bool
    assert "synthetic" not in feature_columns(loaded)
    real, synth, both = (filter_source(loaded, s) for s in ("real", "synthetic", "all"))
    assert len(real) + len(synth) == len(both) == len(loaded)
    assert not real["synthetic"].any() and synth["synthetic"].all()
    assert set(synth["participant_id"]) == synthetic_accounts

    # Varsayılan: yalnızca gerçek; tablo gerçek satırlardan
    assert main(["--csv", str(csv), "--out", str(tmp_path / "real")]) == 0
    assert "UYARI: sentetik veri dahil" not in capsys.readouterr().out
    assert main(["--csv", str(csv), "--source", "synthetic", "--out", str(tmp_path / "syn")]) == 0
    assert "UYARI: sentetik veri dahil" in capsys.readouterr().out
    md = (tmp_path / "syn" / "neuralbank_eval_synthetic.md").read_text(encoding="utf-8")
    assert "sentetik veri" in md


def test_old_csv_without_synthetic_column_is_all_real(tmp_path):
    df = generate_neuralbank(n_accounts=2, genuine_per_account=3, attacks_per_account=1)
    csv = tmp_path / "old.csv"
    _write_csv(df, csv)
    loaded = load_vectors(csv)
    assert "synthetic" not in loaded.columns
    assert len(filter_source(loaded, "real")) == len(loaded)
    assert filter_source(loaded, "synthetic").empty
    # Eski ad "csv" hâlâ çalışır (= real); sütun yokken --source synthetic açık hata verir
    assert main(["--csv", str(csv), "--source", "csv", "--out", str(tmp_path / "o")]) == 0
    with pytest.raises(SystemExit, match="synthetic sütunu yok"):
        main(["--csv", str(csv), "--source", "synthetic", "--out", str(tmp_path / "o2")])


# ------------------------------------------------------------------------ içerik dili

def test_languages_are_never_pooled_silently(tmp_path, capsys):
    from load import filter_language, languages_in
    df = generate_neuralbank(n_accounts=6, genuine_per_account=3, attacks_per_account=2)
    accounts = sorted(df["participant_id"].unique())
    english = set(accounts[:3])
    df["language"] = df["participant_id"].map(lambda a: "EN" if a in english else "TR")
    csv = tmp_path / "vectors.csv"
    _write_csv(df, csv)

    loaded = load_vectors(csv)
    assert "language" not in feature_columns(loaded)
    assert languages_in(loaded) == ["en", "tr"]
    en, lang = filter_language(loaded, "en")
    assert lang == "en" and set(en["participant_id"]) == english
    tr, _ = filter_language(loaded, "tr")
    assert len(en) + len(tr) == len(loaded)

    # İki dil varken dil seçmeden çalışmaz; seçince yalnız o dil
    with pytest.raises(SystemExit, match="--language"):
        main(["--csv", str(csv), "--out", str(tmp_path / "x")])
    assert main(["--csv", str(csv), "--language", "en", "--out", str(tmp_path / "en")]) == 0
    assert "dil: en" in (tmp_path / "en" / "neuralbank_eval_real_en.md").read_text(encoding="utf-8")
    assert main(["--csv", str(csv), "--language", "all", "--out", str(tmp_path / "all")]) == 0
    assert "Türkçe ve İngilizce hesaplar birlikte" in capsys.readouterr().out


def test_old_csv_without_language_column_is_turkish(tmp_path):
    from load import filter_language
    df = generate_neuralbank(n_accounts=2, genuine_per_account=3, attacks_per_account=1)
    csv = tmp_path / "old.csv"
    _write_csv(df, csv)
    loaded = load_vectors(csv)
    assert filter_language(loaded, None)[1] == "tr"
    assert len(filter_language(loaded, "tr")[0]) == len(loaded)
    assert filter_language(loaded, "en")[0].empty
    assert main(["--csv", str(csv), "--out", str(tmp_path / "o")]) == 0
