#!/usr/bin/env python3
"""Türkçe Q klavyede harf çifti (digraf) sınıflandırması: paragraf testi metnini seçmek için.

Klavye modeli: ISO Türkçe Q, tuş merkezleri tuş genişliği birimiyle (x: sütun, y: satır; satırlar
standart kaydırmalı). On parmak yazım düzenine göre her tuşun eli ve parmağı.

Digraf: bir kelimenin içindeki ardışık iki harf (boşluk, noktalama ve rakam çifti böler). Büyük harf
Türkçe kurallarla küçültülür (I → ı, İ → i). Her çift şu kategorilere girer (bir çift birden fazla
kategoride olabilir):

  * uzaklık: yakın (komşu tuş, mesafe ≤ 1,5) / orta / uzak (mesafe ≥ 5, klavyenin iki yakası:
    ör. a-k, z-ı, q-m). Aynı tuşun tekrarı (ll, kk) "tekrar"dır, uzaklık kategorisine girmez.
  * el: aynı el / el değiştirme
  * aynı parmak: aynı parmakla iki farklı tuş (tekrar hariç)
  * Türkçe: çiftte ç ğ ı ö ş ü harflerinden biri var

Kullanım:
  python3 analysis/paragraph/digraphs.py metin.txt [başka.txt …]   # dosya başına tablo
  python3 analysis/paragraph/digraphs.py --candidates               # aday paragraflar ve karşılaştırma
"""
from __future__ import annotations

import argparse
import math
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path

NEAR_MAX = 1.5
FAR_MIN = 5.0
TURKISH = set("çğıöşü")

LEFT, RIGHT = "sol", "sağ"
PINKY, RING, MIDDLE, INDEX = "serçe", "yüzük", "orta", "işaret"


@dataclass(frozen=True)
class Key:
    char: str
    x: float
    y: float
    hand: str
    finger: str


# (satır, x kayması, tuşlar, her tuşun parmağı)
_ROWS = [
    (0, 0.0, "1234567890*-", "SRMIIIIMRSSS"),
    (1, 0.5, "qwertyuıopğü", "SRMIIIIMRSSS"),
    (2, 0.75, "asdfghjklşi,", "SRMIIIIMRSSS"),
    (3, 0.25, "<zxcvbnmöç.", "SSRMIIIIMRS"),
]
# Sol el: 1–5, q–t, a–g, <–b ; sağ el: gerisi
_LEFT_KEYS = set("12345qwertasdfg<zxcvb")
_FINGERS = {"S": PINKY, "R": RING, "M": MIDDLE, "I": INDEX}


def _keyboard() -> dict[str, Key]:
    keys = {}
    for row, offset, chars, fingers in _ROWS:
        for i, (ch, f) in enumerate(zip(chars, fingers)):
            keys[ch] = Key(ch, offset + i, float(row), LEFT if ch in _LEFT_KEYS else RIGHT, _FINGERS[f])
    return keys


KEYS = _keyboard()


def lower_tr(text: str) -> str:
    return text.replace("I", "ı").replace("İ", "i").lower()


def distance(a: str, b: str) -> float:
    ka, kb = KEYS[a], KEYS[b]
    return math.hypot(ka.x - kb.x, ka.y - kb.y)


def classify(a: str, b: str) -> set[str]:
    """Bir harf çiftinin kategorileri."""
    a, b = lower_tr(a), lower_tr(b)
    ka, kb = KEYS[a], KEYS[b]
    tags = set()
    if a == b:
        tags.add("tekrar")
    else:
        d = distance(a, b)
        tags.add("yakın" if d <= NEAR_MAX else "uzak" if d >= FAR_MIN else "orta")
        if ka.hand == kb.hand and ka.finger == kb.finger:
            tags.add("aynı parmak")
    tags.add("aynı el" if ka.hand == kb.hand else "el değiştirme")
    if a in TURKISH or b in TURKISH:
        tags.add("Türkçe")
    return tags


def is_letter(ch: str) -> bool:
    return ch.isalpha() and lower_tr(ch) in KEYS


def digraphs(text: str) -> list[tuple[str, str]]:
    """Kelime içindeki ardışık harf çiftleri."""
    text = lower_tr(text)
    return [(a, b) for a, b in zip(text, text[1:]) if is_letter(a) and is_letter(b)]


CATEGORIES = ["yakın", "orta", "uzak", "aynı el", "el değiştirme", "aynı parmak", "Türkçe", "tekrar"]
REQUIRED = ["yakın", "orta", "uzak", "aynı el", "el değiştirme", "aynı parmak", "Türkçe"]
MIN_PER_CATEGORY = 15


def analyze(text: str) -> dict:
    pairs = digraphs(text)
    counts = Counter(tag for a, b in pairs for tag in classify(a, b))
    distanced = counts["yakın"] + counts["orta"] + counts["uzak"]
    return {
        "chars": len(text),
        "pairs": len(pairs),
        "counts": {c: counts[c] for c in CATEGORIES},
        "far_share": counts["uzak"] / distanced if distanced else 0.0,
        "mean_distance": (sum(distance(a, b) for a, b in pairs if a != b) / max(1, sum(a != b for a, b in pairs))),
        "uppercase": sum(ch.isupper() for ch in text),
        "punctuation": sum(not ch.isalnum() and not ch.isspace() for ch in text),
        "missing": [c for c in REQUIRED if counts[c] < MIN_PER_CATEGORY],
    }


def table(named: dict[str, str]) -> str:
    results = {name: analyze(text) for name, text in named.items()}
    names = list(results)
    width = max(14, *(len(n) for n in names))
    lines = ["kategori".ljust(16) + "".join(n.rjust(width + 2) for n in names)]

    def row(label, values):
        lines.append(label.ljust(16) + "".join(str(v).rjust(width + 2) for v in values))

    row("karakter", [r["chars"] for r in results.values()])
    row("harf çifti", [r["pairs"] for r in results.values()])
    for c in CATEGORIES:
        row(c, [r["counts"][c] for r in results.values()])
    row("uzak payı", [f"%{100 * r['far_share']:.0f}" for r in results.values()])
    row("ort. mesafe", [f"{r['mean_distance']:.2f}" for r in results.values()])
    row("büyük harf", [r["uppercase"] for r in results.values()])
    row("noktalama", [r["punctuation"] for r in results.values()])
    row("< 15 olan", [",".join(r["missing"]) or "yok" for r in results.values()])
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("files", nargs="*", type=Path)
    p.add_argument("--candidates", action="store_true", help="candidates.py'deki metinleri karşılaştır")
    args = p.parse_args(argv)
    if args.candidates:
        sys.path.insert(0, str(Path(__file__).resolve().parent))
        from candidates import BASELINES, CANDIDATES
        print(table({**CANDIDATES, **BASELINES}))
        base = [analyze(t)["far_share"] for t in BASELINES.values()]
        print(f"\nSıradan metinlerde uzak payı ortalaması: %{100 * sum(base) / len(base):.0f}")
        return 0
    if not args.files:
        p.error("dosya ya da --candidates gerekli")
    print(table({f.name: f.read_text(encoding="utf-8").strip() for f in args.files}))
    return 0


if __name__ == "__main__":
    sys.exit(main())
