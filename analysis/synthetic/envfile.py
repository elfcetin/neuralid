"""Ayarlar: önce ortam değişkeni, yoksa depo kökündeki .env (backend'in okuduğu dosya).

.env satırları KEY=VALUE; # ile başlayanlar ve boş satırlar atlanır. Değerler hiçbir yere yazdırılmaz.
"""
from __future__ import annotations

import os
from pathlib import Path

ENV_FILE = Path(__file__).resolve().parents[2] / ".env"


def read(path: Path = ENV_FILE) -> dict[str, str]:
    values: dict[str, str] = {}
    if not path.is_file():
        return values
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        values[key.strip()] = value
    return values


def get(name: str, default: str | None = None, file_values: dict[str, str] | None = None) -> str | None:
    value = os.environ.get(name)
    if value:
        return value
    value = (read() if file_values is None else file_values).get(name)
    return value if value else default
