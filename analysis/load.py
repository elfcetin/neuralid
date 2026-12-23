"""export.sh'nin ürettiği vectors.csv'yi geniş formatlı bir DataFrame'e çevirir.

NeuralBank biçimi (export.sh): segment başına bir satır; meta sütunları NEURALBANK_COLUMNS
(participant_id = hesap sahibi, actor = klavyedeki kişi, genuine, mode, segment, behavior_score,
risk_score, …) ve her özellik için bir sütun. `task_type`, verify.py ile uyum için `segment`'in
kopyasıdır. Eski görev biçimi (participant_id, session_id, task_type, submitted_at) de okunur.

Segmente özel özellikler (ör. pwd_flightMeanMs) diğer segmentlerin satırlarında NaN olur.
"""
from __future__ import annotations

from pathlib import Path

import pandas as pd

DEFAULT_CSV = Path(__file__).resolve().parent / "data" / "vectors.csv"
BASE_COLUMNS = ["participant_id", "session_id", "task_type", "submitted_at"]
# export.sh'nin NeuralBank sütunları (feature_names/features hariç)
NEURALBANK_COLUMNS = ["participant_id", "actor", "genuine", "mode", "bank_session_id", "session_id", "segment",
                      "submitted_at", "profile_status", "behavior_score", "segment_risk", "rule_points",
                      "risk_score", "action", "rules_fired"]
# İsteğe bağlı: simüle katılımcı oturumu (export.sh'nin yeni sürümü); eski CSV'de yok → hepsi gerçek.
# in_profile: segment hesap sahibinin profilini kuran oturumlardan biri (participant_profile.session_ids)
# language: hesabın içerik dili (tr/en); eski CSV'de yok → hepsi Türkçe.
OPTIONAL_COLUMNS = ["synthetic", "in_profile", "language"]
LANGUAGES = ("tr", "en")
# Özellik olmayan sütunlar: verify.py bunları özellik saymaz
META_COLUMNS = list(dict.fromkeys(BASE_COLUMNS + NEURALBANK_COLUMNS + OPTIONAL_COLUMNS))
_FLOAT_COLUMNS = ["behavior_score", "segment_risk", "rule_points", "risk_score"]


def parse_pg_array(text: str) -> list[str]:
    """Tek boyutlu bir Postgres dizi literalini ('{a,"b c",NULL}') elemanlarına ayırır.

    NULL elemanlar None döner. Çok boyutlu diziler desteklenmez.
    """
    text = text.strip()
    if not (text.startswith("{") and text.endswith("}")):
        raise ValueError(f"Postgres dizisi değil: {text!r}")
    body = text[1:-1]
    if body == "":
        return []

    items: list[str | None] = []
    buf: list[str] = []
    quoted = False      # şu an çift tırnak içindeyiz
    was_quoted = False  # mevcut eleman tırnaklıydı (tırnaklı "NULL" bir metindir)
    i = 0
    while i < len(body):
        ch = body[i]
        if quoted:
            if ch == "\\":
                i += 1
                buf.append(body[i])
            elif ch == '"':
                quoted = False
            else:
                buf.append(ch)
        elif ch == '"':
            quoted = was_quoted = True
        elif ch == "{":
            raise ValueError("Çok boyutlu diziler desteklenmiyor")
        elif ch == ",":
            items.append(_finish(buf, was_quoted))
            buf, was_quoted = [], False
        else:
            buf.append(ch)
        i += 1
    if quoted:
        raise ValueError(f"Kapanmamış tırnak: {text!r}")
    items.append(_finish(buf, was_quoted))
    return items


def _finish(buf: list[str], was_quoted: bool) -> str | None:
    value = "".join(buf)
    if not was_quoted:
        value = value.strip()
        if value.upper() == "NULL":
            return None
    return value


def _row_features(names_literal: str, values_literal: str) -> dict[str, float]:
    names = parse_pg_array(names_literal)
    values = parse_pg_array(values_literal)
    if len(names) != len(values):
        raise ValueError(f"feature_names ({len(names)}) ve features ({len(values)}) uzunlukları farklı")
    return {n: (float("nan") if v is None else float(v)) for n, v in zip(names, values)}


def is_neuralbank(columns) -> bool:
    return "segment" in columns


def _parse_bool(text: str) -> bool:
    value = text.strip().lower()
    if value in ("t", "true", "1"):
        return True
    if value in ("f", "false", "0"):
        return False
    raise ValueError(f"genuine değeri anlaşılamadı: {text!r}")


def load_vectors(path: str | Path = DEFAULT_CSV) -> pd.DataFrame:
    raw = pd.read_csv(path, dtype=str, keep_default_na=False)
    meta = NEURALBANK_COLUMNS if is_neuralbank(raw.columns) else BASE_COLUMNS
    missing = [c for c in meta + ["feature_names", "features"] if c not in raw.columns]
    if missing:
        raise ValueError(f"CSV'de eksik sütunlar: {missing}")

    feats = pd.DataFrame.from_records(
        [_row_features(n, v) for n, v in zip(raw["feature_names"], raw["features"])],
        index=raw.index,
    )
    clash = sorted(set(feats.columns) & set(META_COLUMNS))
    if clash:
        raise ValueError(f"Özellik adları meta sütunlarıyla çakışıyor: {clash}")
    meta = meta + [c for c in OPTIONAL_COLUMNS if c in raw.columns]
    df = pd.concat([raw[meta], feats], axis=1)
    df["submitted_at"] = pd.to_datetime(df["submitted_at"], utc=True, format="ISO8601")
    if is_neuralbank(df.columns):
        df["genuine"] = df["genuine"].map(_parse_bool).astype(bool)
        for col in ("synthetic", "in_profile"):
            if col in df.columns:
                df[col] = df[col].map(_parse_bool).astype(bool)
        if "language" in df.columns:
            df["language"] = df["language"].str.strip().str.lower().replace("", "tr")
        for col in _FLOAT_COLUMNS:
            df[col] = pd.to_numeric(df[col].replace("", None), errors="raise").astype(float)
        df["rules_fired"] = [[r for r in parse_pg_array(v) if r] if v else [] for v in df["rules_fired"]]
        df.insert(df.columns.get_loc("segment") + 1, "task_type", df["segment"])
    return df.sort_values(["participant_id", "submitted_at"], ignore_index=True)


def feature_columns(df: pd.DataFrame) -> list[str]:
    return [c for c in df.columns if c not in META_COLUMNS]


if __name__ == "__main__":
    frame = load_vectors()
    print(frame.shape)
    print(frame.head())


def languages_in(df: pd.DataFrame) -> list[str]:
    """Verideki içerik dilleri. `language` sütunu yoksa (eski CSV) hepsi Türkçe."""
    if "language" not in df.columns:
        return ["tr"] if len(df) else []
    return sorted(df["language"].dropna().unique().tolist())


def filter_language(df: pd.DataFrame, language: str | None) -> tuple[pd.DataFrame, str]:
    """Türkçe ve İngilizce hesapların verisi ayrı değerlendirilir: paragraf metni ve klavye özellikleri farklı,
    Stroop kelimeleri farklı. language None ise veride tek dil olmalı; iki dil varsa durur ve seçim ister.
    "all" ikisini birlikte bırakır (yalnızca bilerek; uyarı basan tarafın işi). Dönüş: (süzülmüş veri, dil)."""
    present = languages_in(df)
    if language is None:
        if len(present) > 1:
            raise SystemExit(f"Veride birden fazla içerik dili var ({', '.join(present)}). Diller ayrı "
                             "değerlendirilmeli: --language tr ya da --language en verin "
                             "(ikisini birlikte görmek için --language all).")
        return df, present[0] if present else "tr"
    if language == "all":
        return df, "all"
    if language not in LANGUAGES:
        raise ValueError(f"language {LANGUAGES} ya da 'all' olmalı: {language!r}")
    if "language" not in df.columns:
        return (df, language) if language == "tr" else (df.iloc[0:0], language)
    return df[df["language"] == language], language
