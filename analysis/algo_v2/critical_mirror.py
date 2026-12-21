"""algo-v2: backend'in Scaled Manhattan skorunun ve kritik anomali katmanının (CriticalEngine) Python eşi.

Amaç: profili değiştirerek (leave-one-out) ya da ayarları değiştirerek analiz yapmak; veritabanı yazılmaz.
Java ile birebir aynı olmalı: `algo_report.py validate` veritabanındaki Java sonuçlarıyla karşılaştırır.
Backend'de kural, aile ya da taban değişirse burası da değişmeli (docs/PLAN.md, "Kritik anomali katmanı").
Varsayımlar: paragraf grup ağırlıkları ve segment ağırlıkları application.properties varsayılanları.
"""
from __future__ import annotations

import collections
import json
import re

COUNT = {"pauseCount", "navigationCount", "overshootCount", "correctionCount", "pasteCount", "tabSwitchCount",
         "errorsPer100", "pausesPer100", "alignedErrorsPer100", "backspacesPer100", "correctedErrorsPer100",
         "uncorrectedErrorsPer100", "consecutiveErrorsPer100", "tgt_overshootCount", "tgt_missCount",
         "sld_overshootCount", "sld_reversalCount", "sld_postReleaseCorrectionCount", "trc_correctionCount",
         "wrongCodeCount", "strp_errorsPer100", "strp_timeoutCount", "strp_anticipationCount"}
FIELDS = ("user_", "pwd_", "rcpt_", "iban_", "amt_", "desc_", "para_", "code_")
MOUSE_PREFIX = {"MOUSE_TARGET": "tgt_", "MOUSE_SLIDER": "sld_", "MOUSE_TRACE": "trc_", "STROOP": "strp_"}
MOUSE_TESTS = {"MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE"}
TYPING = {"TYPING", "CODE_ENTRY", "LOGIN", "PARAGRAPH", "DIGIT_CODE"}
FIELD_ONLY = {"LOGIN", "PARAGRAPH", "DIGIT_CODE"}
UNSCORED = {"meanHesitationMs", "backtrackingFrequency"}
MOUSE_FEATS = {"mouseSpeedMean", "mouseSpeedStd", "mouseStraightnessMean"}
ERR = ["alignedErrorsPer100", "backspacesPer100", "correctedErrorsPer100", "uncorrectedErrorsPer100",
       "consecutiveErrorsPer100", "errorNoticeMs", "errorFixMs", "postErrorIntervalMs", "postErrorSlowdown"]
PW = {"TRANSITIONS": .45, "ERRORS": .25, "DWELL": .10, "RHYTHM": .10, "PAUSES": .10}
SEG_W = {"LOGIN": .20, "PARAGRAPH": .25, "DIGIT_CODE": .15, "MOUSE_TARGET": .10, "MOUSE_SLIDER": .10,
         "MOUSE_TRACE": .10, "STROOP": .10}
LEVELS = (2, 3, 4, 6)
ONE_OFF = re.compile(r"(?i).*(pause|totalTypingTime|codeTimeMs|StdMs|Max$|durationMs|timeout|enterLatency|interCode|fatigue).*")
PAIR = re.compile(r"^para_(dd|ud|ddn)_(.+)$")

def strip(n):
    for f in FIELDS:
        if n.startswith(f): return n[len(f):]
    return n

def pgroup(n):
    if not n.startswith("para_"): return None
    b = n[5:]
    if b.startswith(("dd_", "ud_", "ddn_", "digraph")) or b in ("farNearRatio", "flight_LETTER_SPACE", "flight_SPACE_LETTER"): return "TRANSITIONS"
    if b in ERR: return "ERRORS"
    if b.startswith("dwell_") or b in ("dwellMeanMs", "dwellStdMs", "turkishDwellMeanMs"): return "DWELL"
    if b in ("flightMeanMs", "flightStdMs", "totalTypingTimeMs"): return "RHYTHM"
    if b in ("pauseCount", "pausesPer100", "pauseTotalMs"): return "PAUSES"
    return None

def is_scored(seg, n):
    if n in UNSCORED: return False
    if seg == "PARAGRAPH": return pgroup(n) is not None
    if seg in MOUSE_PREFIX: return n.startswith(MOUSE_PREFIX[seg])
    if any(n.startswith(p) for p in MOUSE_PREFIX.values()): return False
    if seg in FIELD_ONLY and not n.startswith(FIELDS): return False
    return not (seg in TYPING and n in MOUSE_FEATS)

def abs_floor(n):
    b = strip(n)
    if b in COUNT: return 1.0
    if b.endswith("Ms") or b.startswith(("dwell_", "flight_", "dd_", "ud_", "ddMad_")): return 20.0
    return 1e-3

def eff_mad(n, mean, mad): return max(mad, 0.1 * abs(mean), abs_floor(n))

def nan(v): return v != v

def fit(samples, min_present=3):
    req = min(max(1, min_present), len(samples))
    means, mads = [], []
    for i in range(len(samples[0])):
        vals = [s[i] for s in samples if not nan(s[i])]
        if not vals or len(vals) < req: means.append(float("nan")); mads.append(1e-6); continue
        m = sum(vals) / len(vals); means.append(m)
        mads.append(max(sum(abs(v - m) for v in vals) / len(vals), 1e-6))
    return means, mads

def score(seg, names, x, means, mads):
    parts = collections.defaultdict(list)
    for i, n in enumerate(names):
        if not is_scored(seg, n) or nan(x[i]) or nan(means[i]): continue
        c = min(abs(x[i] - means[i]) / eff_mad(n, means[i], mads[i]), 10.0)
        parts[pgroup(n) if seg == "PARAGRAPH" else "ALL"].append(c)
    if seg != "PARAGRAPH":
        cs = parts["ALL"]; return sum(cs) / len(cs)
    ws = sum(PW[g] for g in parts)
    return sum(PW[g] / ws * sum(v) / len(v) for g, v in parts.items())

def seg_risk(s, thr=3.0): return round(1000 * min(s / (2 * thr), 1))

def median(v):
    v = sorted(v); n = len(v)
    return float("nan") if n == 0 else v[n // 2] if n % 2 else (v[n // 2 - 1] + v[n // 2]) / 2

def family(seg, n):
    m = PAIR.match(n)
    if m: return "pair:" + m.group(2)
    base = re.sub(r"^[a-z]+_", "", n, count=1)
    if seg == "PARAGRAPH":
        g = pgroup(n)
        if g == "ERRORS":
            if base.startswith(("errorNotice", "errorFix")): return "error-timing"
            return "post-error-rhythm" if base.startswith("postError") else "error-rate"
        if base.startswith("dwell_"): return "dwell:" + base[6:]
        if base.startswith("digraph") or base == "farNearRatio": return "digraph-categories"
        if base.startswith("flight_"): return "space-transitions"
        return base if g is None else g.lower()
    # Girişte kullanıcı adı ve şifrenin yazma hızı tek aile (Java ile aynı)
    if seg == "LOGIN" and (base.startswith("flight") or base == "totalTypingTimeMs"): return "typing-speed"
    prefix = n[:n.index("_") + 1] if "_" in n else ""
    if base.startswith("dwell_"): return prefix + "dwell:" + base[6:]
    if base.startswith(("dwell", "turkishDwell")): return prefix + "dwell"
    if base.startswith("flight"): return prefix + "flight"
    if base.startswith("digraph"): return prefix + "digraph"
    if base.startswith("pause"): return prefix + "pauses"
    if base in ("totalTypingTimeMs", "codeTimeMs", "durationMs"): return prefix + "time"
    if "orrection" in base or "wrongCode" in base or "rrors" in base or base in ("timeoutCount", "anticipationCount", "missCount"):
        return prefix + "errors"
    if (base.startswith("rt") and base != "rtCv") or base == "interferenceMs": return prefix + "reaction-time"
    if base.startswith(("moveTime", "fitts")): return prefix + "movement-time"
    if base.startswith(("pathEfficiency", "submovements", "overshoot", "reversal")): return prefix + "path"
    if "speed" in base.lower() or base.startswith("timeToPeak"): return prefix + "speed"
    if base.startswith("deviation"): return prefix + "deviation"
    return n

def group(seg, n):
    if seg in MOUSE_TESTS: return "MOUSE"
    if seg == "PARAGRAPH" and pgroup(n) in ("TRANSITIONS", "ERRORS"): return pgroup(n)
    return "OTHER"

def level(az, mouse, cfg):
    s = cfg["mouse_scale"] if mouse else 1
    for lv, t in ((4, cfg["levels"][3]), (3, cfg["levels"][2]), (2, cfg["levels"][1]), (1, cfg["levels"][0])):
        if az >= t * s: return lv
    return 0

DEFAULT = dict(levels=LEVELS, mouse_scale=1.5, min_sessions=4, min_values=3, min_pair=5, min_features=3,
               rel_diff=0.15, one_off_max=2, serious_hr=3, critical_block=2, moderate_hr=5, pair_hr=True,
               te_block=True, mouse_crit_hr=2, hr_floor=750, block_floor=900)

def evaluate(seg, names, x, samples, cfg=DEFAULT):
    """None = yetersiz; değilse anomali listesi (level ≥ 1): (family, group, z, level, feature)."""
    n = len(samples)
    if n < cfg["min_sessions"]: return None
    idx = {nm: i for i, nm in enumerate(names)}
    out, total = [], 0
    for i, nm in enumerate(names):
        if not is_scored(seg, nm) or nan(x[i]): continue
        col = [s[i] for s in samples if not nan(s[i])]
        if len(col) < min(cfg["min_values"], n): continue
        m = PAIR.match(nm)
        if m:
            c = idx.get("para_ddCount_" + m.group(2))
            if c is None or nan(x[c]) or x[c] < cfg["min_pair"]: continue
        med = median(col)
        scale = max(1.4826 * median([abs(v - med) for v in col]), eff_mad(nm, med, 0))
        diff = x[i] - med; z = diff / scale
        min_diff = max(abs_floor(nm), cfg["rel_diff"] * abs(med))
        lv = 0 if abs(diff) < min_diff else level(abs(z), seg in MOUSE_TESTS, cfg)
        if ONE_OFF.match(nm): lv = min(lv, cfg["one_off_max"])
        total += 1
        if lv >= 1: out.append((family(seg, nm), group(seg, nm), z, lv, nm))
    return None if total < cfg["min_features"] else out

def decide(session_anoms, any_sufficient, cfg=DEFAULT):
    """session_anoms: [(seg, anomaly)]. Döner: (karar, kurallar)."""
    if not any_sufficient: return "INSUFFICIENT_DATA", []
    def strongest(items):
        best = {}
        for seg, a in items:
            k = seg + "/" + a[0]
            if k not in best or (a[3], abs(a[2])) > (best[k][3], abs(best[k][2])): best[k] = a
        return best
    kb = strongest([(s, a) for s, a in session_anoms if a[1] != "MOUSE"])
    ms = strongest([(s, a) for s, a in session_anoms if a[1] == "MOUSE"])
    cnt = lambda d, lv: sum(1 for a in d.values() if a[3] >= lv)
    rules = []
    if cfg["critical_block"] and cnt(kb, 4) >= cfg["critical_block"]: rules.append(("CRITICAL_COUNT", 3))
    if cfg["te_block"]:
        t = [a for a in kb.values() if a[1] == "TRANSITIONS" and a[3] >= 3]
        e = [a for a in kb.values() if a[1] == "ERRORS" and a[3] >= 3]
        if t and e: rules.append(("TRANSITIONS_AND_ERRORS", 3))
    if cfg["serious_hr"] and cnt(kb, 3) >= cfg["serious_hr"]: rules.append(("SERIOUS_COUNT", 2))
    if cfg["moderate_hr"] and cnt(kb, 2) >= cfg["moderate_hr"]: rules.append(("MODERATE_COUNT", 2))
    if cfg["pair_hr"] and any(a[0].startswith("pair:") and a[3] == 4 for a in kb.values()): rules.append(("EXTREME_PAIR", 2))
    if cfg["mouse_crit_hr"] and cnt(ms, 4) >= cfg["mouse_crit_hr"]: rules.append(("MOUSE_CRITICAL_COUNT", 2))
    d = max([r[1] for r in rules], default=1)
    return ["INSUFFICIENT_DATA", "NORMAL", "HIGH_RISK", "BLOCK"][d], [r[0] for r in rules]

# ---------- veri (export_algo.sh çıktısı)
def load(segments_path, profiles_path):
    rows = []
    for line in open(segments_path, encoding="utf-8"):
        f = line.rstrip("\n").split("|")
        rows.append(dict(bank=f[0], account=f[1], actor=f[2], synthetic=f[3] == "t", mode=f[4], seg=f[5], sid=f[6],
                         started=f[7], status=f[8], score=float(f[9]) if f[9] else None,
                         segrisk=int(f[10]) if f[10] else None, risk=int(f[11]) if f[11] else None,
                         critical=json.loads(f[12]) if f[12] else None, names=f[13].split(","),
                         x=[float(v) for v in f[14].split(",")]))
    profiles = {}
    for line in open(profiles_path, encoding="utf-8"):
        p, t, ids = line.rstrip("\n").split("|")
        profiles[(p, t)] = ids.split(",")
    return rows, profiles
