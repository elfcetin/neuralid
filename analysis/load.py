"""export.sh'nin ürettiği vectors.csv'yi geniş formatlı bir DataFrame'e çevirir.

Çıktı sütunları: participant_id, session_id, task_type, submitted_at ve her özellik
için bir sütun. Görev tipine özel özellikler (ör. answerRevisionCount) diğer tiplerin
satırlarında NaN olur.
"""
from __future__ import annotations

from pathlib import Path

import pandas as pd

DEFAULT_CSV = Path(__file__).resolve().parent / "data" / "vectors.csv"
META_COLUMNS = ["participant_id", "session_id", "task_type", "submitted_at"]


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


def load_vectors(path: str | Path = DEFAULT_CSV) -> pd.DataFrame:
    raw = pd.read_csv(path, dtype=str, keep_default_na=False)
    missing = [c for c in META_COLUMNS + ["feature_names", "features"] if c not in raw.columns]
    if missing:
        raise ValueError(f"CSV'de eksik sütunlar: {missing}")

    feats = pd.DataFrame.from_records(
        [_row_features(n, v) for n, v in zip(raw["feature_names"], raw["features"])],
        index=raw.index,
    )
    df = pd.concat([raw[META_COLUMNS], feats], axis=1)
    df["submitted_at"] = pd.to_datetime(df["submitted_at"], utc=True, format="ISO8601")
    return df.sort_values(["participant_id", "submitted_at"], ignore_index=True)


def feature_columns(df: pd.DataFrame) -> list[str]:
    return [c for c in df.columns if c not in META_COLUMNS]


if __name__ == "__main__":
    frame = load_vectors()
    print(frame.shape)
    print(frame.head())
