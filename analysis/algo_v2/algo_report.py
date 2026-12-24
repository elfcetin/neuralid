"""algo-v2 karşılaştırma raporu (yalnızca okuma; veritabanına yazmaz).

Girdi: export_algo.sh çıktısı (analysis/data/algo_segments.txt, algo_profiles.txt).

  python algo_v2/algo_report.py validate   # Python eşi = Java sonuçları mı (segment skoru, z, karar)
  python algo_v2/algo_report.py report      # gerçek kişiler (LOO dahil) + sentetik FAR/FRR + gölge mod
  python algo_v2/algo_report.py variants    # paragraf: profil MAD'i varyantları (shrinkage k), LOO

Kişi adları repoda tutulmaz: --label 1a2b3c4d=Ad ile hesap/actor kimliğinin ilk karakterlerine ad verilir.
"""
from __future__ import annotations

import argparse
import collections
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import critical_mirror as cm  # noqa: E402

DATA = Path(__file__).resolve().parent.parent / "data"
SCORED = ("ACCEPTED", "REJECTED")


def act(v):
    return "BLOCK" if v >= 800 else "STEP_UP" if v >= 500 else "ALLOW"


class Data:
    def __init__(self, segments, profiles):
        self.rows, self.profiles = cm.load(segments, profiles)
        self.by_sid = {r["sid"]: r for r in self.rows}
        self.sessions = collections.defaultdict(list)
        for r in self.rows:
            self.sessions[r["bank"]].append(r)

    def profile_samples(self, account, seg, exclude=None):
        ids = self.profiles.get((account, seg), [])
        return [self.by_sid[s]["x"] for s in ids if s in self.by_sid and s != exclude]


def session_eval(segs, cfg=cm.DEFAULT):
    """segs: [(segment, segment riski ya da None, anomaliler ya da None)], açılış sırasıyla."""
    risks, monot, anoms, suff = [], 0, [], False
    for seg, sr, an in segs:
        if sr is not None:
            risks.append((seg, sr))
            ws = sum(cm.SEG_W[s] for s, _ in risks)
            monot = max(monot, round(sum(cm.SEG_W[s] * v for s, v in risks) / ws))
        if an is not None:
            suff = True
            anoms += [(seg, a) for a in an]
    vals = sorted((v for _, v in risks), reverse=True)
    dec, rules = cm.decide(anoms, suff, cfg)
    floor = {"BLOCK": cfg["block_floor"], "HIGH_RISK": cfg["hr_floor"]}.get(dec, 0)
    return dict(weighted=monot, max=vals[0] if vals else 0,
                top2=round(sum(vals[:2]) / min(2, len(vals))) if vals else 0,
                over=sum(1 for v in vals if v >= 500), decision=dec, rules=rules, final=max(monot, floor),
                mouse_hi=[s for s, v in risks if s in cm.MOUSE_TESTS and v >= 500],
                mouse_crit=len({(s, a[0]) for s, a in anoms if a[1] == "MOUSE" and a[3] == 4}),
                segs=dict(risks))


def from_db(d, bank):
    out = []
    for r in sorted(d.sessions[bank], key=lambda r: r["started"]):
        if r["risk"] is None:
            continue
        an = None
        if r["status"] in SCORED:
            an = cm.evaluate(r["seg"], r["names"], r["x"], d.profile_samples(r["account"], r["seg"]))
        out.append((r["seg"], r["segrisk"] if r["status"] in SCORED else None, an))
    return session_eval(out)


def loo(d, account):
    """Hesap sahibinin profil oturumları: her biri sırayla dışarıda, profil kalan oturumlardan."""
    prof = {t: ids for (p, t), ids in d.profiles.items() if p == account}
    held = sorted({d.by_sid[s]["bank"] for ids in prof.values() for s in ids if s in d.by_sid},
                  key=lambda b: min(r["started"] for r in d.sessions[b]))
    res = []
    for b in held:
        out = []
        for r in sorted(d.sessions[b], key=lambda r: r["started"]):
            if r["sid"] not in prof.get(r["seg"], []):
                continue
            samples = d.profile_samples(account, r["seg"], exclude=r["sid"])
            means, mads = cm.fit(samples)
            sr = cm.seg_risk(cm.score(r["seg"], r["names"], r["x"], means, mads))
            out.append((r["seg"], sr, cm.evaluate(r["seg"], r["names"], r["x"], samples)))
        res.append(session_eval(out))
    return res


def validate(d):
    bad = checked = 0
    for r in d.rows:
        if r["status"] not in SCORED or r["critical"] is None:
            continue
        samples = d.profile_samples(r["account"], r["seg"])
        means, mads = cm.fit(samples)
        s = cm.score(r["seg"], r["names"], r["x"], means, mads)
        a = cm.evaluate(r["seg"], r["names"], r["x"], samples)
        java = r["critical"]
        jl = sorted((x["feature"], round(x["z"], 6)) for x in java["anomalies"])
        pl = sorted((x[4], round(x[2], 6)) for x in (a or []))
        checked += 1
        if abs(s - r["score"]) > 1e-9 or jl != pl or java["sufficient"] != (a is not None):
            bad += 1
    dbad = 0
    for segs in d.sessions.values():
        anoms, suff = [], False
        for r in segs:
            if r["critical"] is None:
                continue
            if r["status"] in SCORED:
                a = cm.evaluate(r["seg"], r["names"], r["x"], d.profile_samples(r["account"], r["seg"]))
                if a is not None:
                    suff = True
                    anoms += [(r["seg"], x) for x in a]
            if cm.decide(anoms, suff)[0] != r["critical"]["decision"]:
                dbad += 1
    print(f"Segment: {checked} karşılaştırma, {bad} fark. Oturum kararı: {dbad} fark.")
    return bad + dbad == 0


def name(labels, ident):
    return next((v for k, v in labels.items() if ident.startswith(k)), ident[:8])


def report(d, labels):
    real_owners = sorted({p for (p, t) in d.profiles
                          if not any(r["synthetic"] for r in d.rows if r["account"] == p)})
    print("## Gerçek veri: birleştirme yöntemleri ve kritik katman (gölge mod açık olsaydı)\n")
    print("| Oturum | Ağırlıklı (şu an) | En yüksek segment | İlk 2 ortalaması | ≥500 segment | Kritik karar | Kurallar | Final |")
    print("|---|---|---|---|---|---|---|---|")
    lines, counter = [], collections.Counter()
    for b, segs in sorted(d.sessions.items(), key=lambda kv: min(r["started"] for r in kv[1])):
        r0 = segs[0]
        if r0["synthetic"] or not any(r["status"] in SCORED for r in segs):
            continue
        own = r0["actor"] == r0["account"]
        who = f"{name(labels, r0['account'])} doğrulama" if own else \
            f"{name(labels, r0['actor'])} → {name(labels, r0['account'])}"
        counter[who] += 1
        lines.append((f"{who} {counter[who]}", from_db(d, b)))
    for owner in real_owners:
        lines += [(f"{name(labels, owner)} LOO {i + 1}", e) for i, e in enumerate(loo(d, owner))]
    for who, e in lines:
        print(f"| {who} | {e['weighted']} {act(e['weighted'])} | {e['max']} {act(e['max'])} | "
              f"{e['top2']} {act(e['top2'])} | {e['over']}{' → STEP_UP' if e['over'] >= 2 else ''} | "
              f"{e['decision']} | {', '.join(e['rules']) or '—'} | {e['final']} {act(e['final'])} |")
    print("\nSegment riskleri (fare ≥500 ve kritik fare ailesi):")
    for who, e in lines:
        print(f"  {who:28} " + " ".join(f"{s}={v}" for s, v in e["segs"].items())
              + f"  fare≥500: {e['mouse_hi'] or '—'}  fare kritik aile: {e['mouse_crit']}")

    gen, att = [], []
    for b, segs in d.sessions.items():
        r0 = segs[0]
        if r0["synthetic"] and any(r["status"] in SCORED for r in segs):
            (gen if r0["actor"] == r0["account"] else att).append(from_db(d, b))
    if not gen or not att:
        print("\nSentetik veri yok ya da yetersiz.")
        return
    print(f"\n## Sentetik: {len(gen)} gerçek-kişi oturumu, {len(att)} saldırı (profil oturumları hariç)\n")
    print("| Yöntem | FRR (gerçek kişiye alarm) | FAR (kaçan saldırı) | BLOCK alan gerçek kişi |")
    print("|---|---|---|---|")
    methods = [("Ağırlıklı ortalama (şu an)", "weighted"), ("En yüksek segment riski", "max"),
               ("İlk 2 segment ortalaması", "top2"), ("≥2 segment eşiği aşarsa STEP_UP", "over"),
               ("Kritik katman (gölge mod açık olsaydı)", "final")]
    for label, key in methods:
        flag = (lambda e: e["over"] >= 2) if key == "over" else (lambda e, k=key: e[k] >= 500)
        block = (lambda e: False) if key == "over" else (lambda e, k=key: e[k] >= 800)
        frr = sum(map(flag, gen))
        far = sum(1 for e in att if not flag(e))
        print(f"| {label} | {frr}/{len(gen)} (%{100 * frr / len(gen):.0f}) | {far}/{len(att)} "
              f"(%{100 * far / len(att):.0f}) | {sum(map(block, gen))} |")
    print(f"\nFare yanlış alarmları (sentetik gerçek kişi): fare segmenti ≥500 → "
          f"{sum(1 for e in gen if e['mouse_hi'])}/{len(gen)}; kritik fare anomalisi → "
          f"{sum(1 for e in gen if e['mouse_crit'])}/{len(gen)}; MOUSE_CRITICAL_COUNT → "
          f"{sum(1 for e in gen if 'MOUSE_CRITICAL_COUNT' in e['rules'])}")
    print("\nKritik karar, sentetik gerçek kişi:", dict(collections.Counter(e["decision"] for e in gen)))
    print("Kritik karar, sentetik saldırı:", dict(collections.Counter(e["decision"] for e in att)))
    print("Kurallar, sentetik gerçek kişi:", dict(collections.Counter(r for e in gen for r in e["rules"])))
    print("Kurallar, sentetik saldırı:", dict(collections.Counter(r for e in att for r in e["rules"])))


def variants(d, labels, ks=(0, 4, 8)):
    """Paragraf skoru: kişi-içi MAD'in diğer gerçek kişilerin MAD medyanıyla harmanlanması (shrinkage)."""
    real = {p for (p, t) in d.profiles if t == "PARAGRAPH"
            and not any(r["synthetic"] for r in d.rows if r["account"] == p)}

    def pop_mads(names, exclude):
        per = [cm.fit(d.profile_samples(p, "PARAGRAPH"))[1] for p in real if p not in exclude]
        out = []
        for i in range(len(names)):
            col = sorted(m[i] for m in per if m[i] > 1e-6)
            out.append(cm.median(col) if col else float("nan"))
        return out

    def shrink(mads, pop, n, k):
        return mads if k <= 0 else [m if math.isnan(p) else math.sqrt((n * m * m + k * p * p) / (n + k))
                                    for m, p in zip(mads, pop)]

    print("| Hesap | k | Profil oturumları LOO | Diğer oturumlar (doğrulama / saldırı) |")
    print("|---|---|---|---|")
    for owner in sorted(real):
        ids = d.profiles[(owner, "PARAGRAPH")]
        prof = [d.by_sid[s] for s in ids if s in d.by_sid]
        names = prof[0]["names"]
        others = [r for r in d.rows if r["account"] == owner and r["seg"] == "PARAGRAPH" and r["status"] in SCORED]
        for k in ks:
            loo_s = []
            for r in prof:
                samples = [p["x"] for p in prof if p is not r]
                means, mads = cm.fit(samples)
                loo_s.append(cm.score("PARAGRAPH", names, r["x"], means,
                                      shrink(mads, pop_mads(names, {owner}), len(samples), k)))
            means, mads = cm.fit([p["x"] for p in prof])
            ev = [f"{name(labels, r['actor'])} {cm.score('PARAGRAPH', names, r['x'], means, shrink(mads, pop_mads(names, {owner, r['actor']}), len(prof), k)):.2f}"
                  for r in others]
            print(f"| {name(labels, owner)} | {k} | {' '.join(f'{s:.2f}' for s in loo_s)} | {', '.join(ev) or '—'} |")
    print(f"\nParagraf profili olan gerçek hesap: {len(real)}. Nüfus MAD'i, değerlendirilen hesap ve saldırgan "
          f"dışındaki bu hesaplardan gelir; {len(real) - 1} hesap kalıyor"
          + (" → shrinkage etkisiz (k fark etmez)." if len(real) < 2 else "."))


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("command", choices=["validate", "report", "variants"])
    ap.add_argument("--segments", default=str(DATA / "algo_segments.txt"))
    ap.add_argument("--profiles", default=str(DATA / "algo_profiles.txt"))
    ap.add_argument("--label", action="append", default=[], help="kimlik_öneki=Ad (tekrarlanabilir)")
    args = ap.parse_args(argv)
    labels = dict(x.split("=", 1) for x in args.label)
    d = Data(args.segments, args.profiles)
    if args.command == "validate":
        return 0 if validate(d) else 1
    if args.command == "report":
        report(d, labels)
    else:
        variants(d, labels)
    return 0


if __name__ == "__main__":
    sys.exit(main())
