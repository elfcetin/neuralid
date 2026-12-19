#!/usr/bin/env python3
"""Sentetik (simüle) kullanıcı verisi üreteci.

Gerçek API'yi (varsayılan http://localhost:8080) tarayıcının yaptığı gibi kullanır: hesap açar,
giriş yapar, olayları /logs/sync'e gönderir, segmenti kapatır, oturumu bitirir. Böylece veri
gerçek katılımcılarınkiyle aynı yoldan geçer (özellik çıkarımı, profil, risk), ama her katılımcı
participant.synthetic = true işaretlidir ve gerçek veriyle karışmaz:

  * Sentetik kayıt yalnızca X-Admin-Token ile kabul edilir (--admin-token ya da
    NEURALBANK_ADMIN_TOKEN: ortam değişkeni ya da depo kökündeki .env; uygulamanın varsayılanı
    neuralbank-demo-admin).
  * Veriyi backend yazar: backend ortak veritabanına (DB_URL) bağlıysa sentetik veri de oraya gider ve
    ekipteki herkes görür. Silmek: clear.py (ortak veritabanında ayrıca onay ister).
  * Sunucu gerçek ve sentetik katılımcıyı aynı oturumda kabul etmez (SYNTHETIC_MISMATCH).
  * Silmek için: analysis/synthetic/clear.py

Her sanal kullanıcının sabit kişisel parametreleri vardır (Persona): tuş basılı kalma ve tuşlar
arası geçiş süresinin ortalaması ve sapması, uzak tuş geçişlerinde ek gecikme, duraksama ve
düzeltme olasılığı, büyük harf ve alan geçişi alışkanlıkları, fare hızı. Değerler insan
aralığındadır (CMU keystroke verisine yakın: basılı kalma ~80–130 ms, geçiş ~100–300 ms) ve
BOT_TYPING kuralını tetiklemez (her oturum gönderilmeden önce denetlenir).

Akış: her kullanıcı kendi hesabını açar, 5 profil + 2 doğrulama oturumu yapar (COLLECTION).
Sonra --attacks kadar saldırı: rastgele bir kullanıcı başka bir hesaba, şifreyi bilerek, kendi
ritmiyle girer (actor = saldırgan).

Şifreler: kurala uyar (10+ karakter, harf ve rakam), secrets ile üretilir, yalnızca bellekte
tutulur; hiçbir yere yazılmaz ya da basılmaz. --seed kişilikleri, oturum planını ve tüm
zamanlamaları belirler: aynı tohum aynı olay dizilerini üretir (olaylar şifrenin kendisini değil
yalnızca tuş kategorisini taşır).

Yeni test eklemek: SEGMENT_GENERATORS'a segment adı → üretici fonksiyon ekleyin. Sunucu
/auth/login cevabındaki "tests" listesinde üreticisi olmayan bir test varsa üreteç durur.

Kullanım:
  python3 analysis/synthetic/generate.py                       # 20 kullanıcı, 20 saldırı, seed 42
  python3 analysis/synthetic/generate.py --users 30 --attacks 40 --seed 7
  python3 analysis/synthetic/generate.py --dry-run             # API'ye gitmeden planı ve örnek oturumu göster
"""
from __future__ import annotations

import argparse
import json
import math
import random
import secrets
import string
import sys
import time
from dataclasses import dataclass, field, replace
from pathlib import Path
from typing import Callable

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "paragraph"))
import digraphs as tq  # noqa: E402  Türkçe Q klavye modeli (backend TurkishQKeyboard ile aynı)
import envfile  # noqa: E402

DEFAULT_API = "http://localhost:8080"
DEFAULT_ADMIN_TOKEN = "neuralbank-demo-admin"
CODE_PREFIX = "SYN"
PROFILE_SESSIONS = 5
VERIFY_SESSIONS = 2
PASSWORD_LENGTH = 12
MAX_BATCH = 500

# Backend kuralları (application.properties); üretilen her oturum bunlara karşı denetlenir
BOT_MIN_FLIGHTS = 8
BOT_MAX_MEAN_MS = 25.0
BOT_MAX_CV = 0.08
HESITATION_RULE_MS = 5000
MAX_FLIGHT_MS = 2000

# Tuş kategorileri: hassas alanlarda (kullanıcı adı, şifre) tarayıcı tuşun kendisini değil
# kategorisini gönderir (frontend keyCategory.js)
LETTER, DIGIT, MODIFIER, NAVIGATION, ENTER, DELETION = "LETTER", "DIGIT", "MODIFIER", "NAVIGATION", "ENTER", "DELETION"


# --------------------------------------------------------------------------- klavye geometrisi

def _key_positions() -> dict[str, tuple[float, float]]:
    """Türkçe Q klavyede tuş merkezleri (tuş genişliği = 1): analysis/paragraph/digraphs.py'deki model,
    backend'in TurkishQKeyboard'u ile aynı. ı ve i ayrı tuşlar (ı üst satırda, i ş'nin sağında), virgül
    orta satırın sonunda, nokta alt satırda."""
    return {ch: (key.x, key.y) for ch, key in tq.KEYS.items()}


KEY_POS = _key_positions()
FAR_KEY_DISTANCE = 3.0


def key_distance(a: str, b: str) -> float:
    """Q klavyede iki tuş arası uzaklık; konumu bilinmeyen tuş (boşluk vb.) için 0."""
    if tr_lower(a) not in KEY_POS or tr_lower(b) not in KEY_POS:
        return 0.0
    (ax, ay), (bx, by) = KEY_POS[tr_lower(a)], KEY_POS[tr_lower(b)]
    return math.hypot(ax - bx, ay - by)


def tr_lower(ch: str) -> str:
    """Türkçe küçük harf: I → ı, İ → i."""
    return {"I": "ı", "İ": "i"}.get(ch, ch.lower())


def category(ch: str) -> str:
    return DIGIT if ch.isdigit() else LETTER


# --------------------------------------------------------------------------- kişilik

@dataclass(frozen=True)
class Persona:
    """Sanal kullanıcının sabit yazma ve fare alışkanlıkları (ms ve olasılıklar)."""
    hold_mean: float          # tuş basılı kalma ortalaması
    hold_std: float
    flight_mean: float        # bir tuşu bırakıp sonrakine basma (KEY_UP → KEYSTROKE)
    flight_std: float
    far_extra: float          # uzak tuşlar arası geçişte ek gecikme
    digit_extra: float        # harf ↔ rakam satırı geçişinde ek gecikme
    pause_prob: float         # tuş başına kısa duraksama olasılığı
    correction_prob: float    # tuş başına yanlış basıp Backspace ile düzeltme olasılığı
    caps_style: str           # büyük harf: "shift" (Shift basılı), "capslock" ya da "lower" (küçük yazar)
    tab_prob: float           # şifre alanına Tab ile geçme olasılığı (yoksa fareyle tıklar)
    enter_prob: float         # Enter ile gönderme olasılığı (yoksa düğmeye tıklar)
    mouse_ms_per_px: float    # fare hızı (ters): hareket süresi ≈ mesafe × bu
    think_ms: float           # alana geçince ilk tuşa kadar ortalama bekleme
    paragraph: "ParagraphHabits | None" = None   # paragraf testine özgü alışkanlıklar (yoksa nötr)

    @staticmethod
    def sample(rng: random.Random) -> "Persona":
        hold = rng.uniform(80, 130)
        flight = rng.uniform(110, 280)
        return Persona(
            hold_mean=hold,
            hold_std=hold * rng.uniform(0.15, 0.30),
            flight_mean=flight,
            flight_std=flight * rng.uniform(0.30, 0.55),
            far_extra=rng.uniform(25, 90),
            digit_extra=rng.uniform(30, 120),
            pause_prob=rng.uniform(0.01, 0.05),
            correction_prob=rng.uniform(0.0, 0.04),
            caps_style=rng.choices(["shift", "capslock", "lower"], weights=[5, 2, 3])[0],
            tab_prob=rng.uniform(0.2, 0.9),
            enter_prob=rng.uniform(0.3, 0.9),
            mouse_ms_per_px=rng.uniform(1.6, 3.6),
            think_ms=rng.uniform(250, 900),
        )


@dataclass(frozen=True)
class ParagraphHabits:
    """Paragraf yazarken kişiye özgü alışkanlıklar (Türkçe Q klavye; aralıklar docs/PLAN.md "Sentetik veri").

    Ayrı bir rastgele diziden çekilir (main: tohum + kullanıcı sırası): böylece aynı tohumla LOGIN olayları
    bu alanların eklenmesinden etkilenmez.
    """
    distance_ms: float        # tuş başına uzaklık etkisi: geçiş += distance_ms × mesafe (tuş genişliği)
    alternation_ms: float     # el değiştirirken kazanç (geçişten düşülür)
    same_finger_ms: float     # aynı parmakla iki farklı tuşta ek gecikme
    turkish_ms: float         # Türkçe harfe (ç ğ ı ö ş ü) geçerken ek gecikme
    turkish_hold: float       # Türkçe harfte basılı tutma çarpanı (1 + bu)
    error_prob: float         # karakter başına yanlış (komşu) tuşa basma olasılığı
    correct_share: float      # yanlışların fark edilip Backspace ile düzeltilen payı
    notice_ms: float          # yanlışı fark edip silmeye başlama süresi (ortalama)

    @staticmethod
    def sample(rng: random.Random) -> "ParagraphHabits":
        return ParagraphHabits(
            distance_ms=rng.uniform(4, 14),
            alternation_ms=rng.uniform(10, 40),
            same_finger_ms=rng.uniform(20, 60),
            turkish_ms=rng.uniform(10, 60),
            turkish_hold=rng.uniform(0.0, 0.15),
            error_prob=rng.uniform(0.01, 0.06),
            correct_share=rng.uniform(0.6, 0.98),
            notice_ms=rng.uniform(200, 450),
        )

    @staticmethod
    def neutral() -> "ParagraphHabits":
        return ParagraphHabits(distance_ms=8, alternation_ms=25, same_finger_ms=40, turkish_ms=30,
                               turkish_hold=0.05, error_prob=0.03, correct_share=0.8, notice_ms=300)


def lognormal(rng: random.Random, mean: float, std: float) -> float:
    """Ortalaması ve sapması verilen log-normal örnek (insan tepki süreleri sağa çarpıktır)."""
    sigma2 = math.log(1 + (std / mean) ** 2)
    return rng.lognormvariate(math.log(mean) - sigma2 / 2, math.sqrt(sigma2))


# --------------------------------------------------------------------------- olay dizisi

@dataclass
class EventLog:
    """Tarayıcıdaki EventBuffer'ın karşılığı: zaman damgalı olaylar; sequenceNo gönderirken verilir."""
    clock: float
    events: list[dict] = field(default_factory=list)

    def emit(self, event_type: str, value: str | None, at: float | None = None) -> None:
        self.events.append({"eventType": event_type, "timestamp": round(self.clock if at is None else at),
                            "value": value})

    def wait(self, ms: float) -> None:
        self.clock += ms

    def ordered(self) -> list[dict]:
        events = sorted(self.events, key=lambda e: e["timestamp"])  # sorted kararlı: eşitlerde ekleme sırası
        return [{**e, "sequenceNo": i} for i, e in enumerate(events)]


@dataclass(frozen=True)
class Typist:
    """Bir oturumdaki yazan kişi: kişiliği, oturumun küçük sapması ve metne yabancılığı."""
    persona: Persona
    rng: random.Random
    drift: float = 1.0          # oturumdan oturuma ritim farkı (≈ ±%6)
    unfamiliar: float = 1.0     # başkasının şifresini yazarken yavaşlama (saldırgan)

    def hold(self) -> float:
        p = self.persona
        return min(400.0, max(35.0, lognormal(self.rng, p.hold_mean * self.drift, p.hold_std)))

    def flight(self, prev: str | None, ch: str | None, far: bool | None = None) -> float:
        p = self.persona
        base = lognormal(self.rng, p.flight_mean * self.drift * self.unfamiliar, p.flight_std * self.unfamiliar)
        if prev is not None and ch is not None:
            if far is None:
                far = key_distance(prev, ch) >= FAR_KEY_DISTANCE
            if far:
                base += self.rng.uniform(0.6, 1.4) * p.far_extra
            if category(prev) != category(ch):
                base += self.rng.uniform(0.5, 1.5) * p.digit_extra
        if self.rng.random() < p.pause_prob:
            base += self.rng.uniform(400, 1600)  # kısa düşünme; 2 sn'lik PAUSE eşiğinin altında
        return min(base, MAX_FLIGHT_MS - 100)

    def press(self, log: EventLog, value: str, deletion: bool = False) -> None:
        """Bir tuşa bas ve bırak; saat bırakma anına ilerler."""
        log.emit("DELETION" if deletion else "KEYSTROKE", None if deletion else value)
        log.emit("KEY_UP", DELETION if deletion else value, at=log.clock + self.hold())
        log.wait(self.hold_last(log))

    @staticmethod
    def hold_last(log: EventLog) -> float:
        return log.events[-1]["timestamp"] - log.events[-2]["timestamp"]

    def type_text(self, log: EventLog, text: str, far_flags: list[bool] | None = None) -> None:
        """Hassas alanda metin yaz: yalnızca kategoriler. far_flags[i]: i-1 → i geçişi uzak mı
        (None ise tuş konumundan hesaplanır)."""
        p = self.persona
        caps_on = False
        prev: str | None = None
        for i, ch in enumerate(text):
            far = None if far_flags is None or i == 0 else far_flags[i]
            upper = ch.isalpha() and ch.isupper() and p.caps_style != "lower"
            if prev is not None:
                log.wait(self.flight(prev, ch, far))
            if p.caps_style == "capslock" and upper != caps_on:
                self.press(log, MODIFIER)          # CapsLock aç/kapat
                caps_on = upper
                log.wait(self.flight(None, None))
            if upper and p.caps_style == "shift":
                # Shift basılıyken harf: Shift'in KEY_UP'ı harften sonra
                log.emit("KEYSTROKE", MODIFIER)
                log.wait(lognormal(self.rng, 90, 30))
                self._char(log, ch)
                log.emit("KEY_UP", MODIFIER, at=log.clock + self.rng.uniform(20, 80))
                log.wait(log.events[-1]["timestamp"] - log.clock)
            else:
                self._char(log, ch)
            prev = ch
        if caps_on:
            log.wait(self.flight(None, None))
            self.press(log, MODIFIER)

    def _char(self, log: EventLog, ch: str) -> None:
        if self.rng.random() < self.persona.correction_prob:
            self.press(log, category(ch))                     # yanlış tuş
            log.wait(lognormal(self.rng, 260, 90))            # fark etme
            self.press(log, DELETION, deletion=True)
            log.wait(self.flight(None, None))
        self.press(log, category(ch))


# --------------------------------------------------------------------------- fare

# Giriş formunda alanların yaklaşık konumu (form köşesine göre, px; tarayıcı da forma göre yazar)
FIELD_XY = {"username": (210, 150), "password": (210, 232), "submit": (210, 318)}


def move_mouse(log: EventLog, typist: Typist, start: tuple[float, float], end: tuple[float, float]) -> None:
    """Hafif kavisli, başta hızlanıp sonda yavaşlayan hareket; tarayıcı gibi ≥100 ms aralıkla örnek."""
    rng = typist.rng
    (x0, y0), (x1, y1) = start, end
    dist = math.hypot(x1 - x0, y1 - y0)
    duration = max(250.0, dist * typist.persona.mouse_ms_per_px * rng.uniform(0.8, 1.25))
    bend = rng.uniform(-0.25, 0.25) * dist
    nx, ny = (-(y1 - y0) / dist, (x1 - x0) / dist) if dist else (0.0, 0.0)
    t = 0.0
    while True:
        t += rng.uniform(100, 135)
        u = min(1.0, t / duration)
        s = 10 * u**3 - 15 * u**4 + 6 * u**5            # minimum-jerk hız profili
        arc = math.sin(math.pi * s) * bend
        x = x0 + (x1 - x0) * s + nx * arc + rng.gauss(0, 1.2)
        y = y0 + (y1 - y0) * s + ny * arc + rng.gauss(0, 1.2)
        log.emit("MOUSE_MOVE", f"{round(x)},{round(y)}", at=log.clock + t)
        if u >= 1.0:
            break
    log.wait(t + rng.uniform(60, 160))


# --------------------------------------------------------------------------- segment üreticileri

@dataclass(frozen=True)
class Credentials:
    username: str
    password: str
    far_flags: tuple[bool, ...]  # şifrenin tuş geçişi profili (tohumdan; bkz. make_password)

    def __repr__(self) -> str:  # şifre hiçbir çıktıya düşmesin
        return f"Credentials(username={self.username!r}, password=***)"


def login_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """LOGIN segmenti: tarayıcının giriş sayfasında ürettiği olaylar (frontend captureEvents.js).

    Sayfa açılınca kullanıcı adı alanı otomatik odaklanır; kullanıcı adı yazılır, şifre alanına Tab ya
    da fareyle geçilir, şifre yazılır, Enter ya da "Giriş yap" ile gönderilir.
    """
    p, rng = typist.persona, typist.rng
    log = EventLog(clock=start_ms)
    log.emit("FOCUS", "username")
    log.wait(lognormal(rng, p.think_ms, p.think_ms * 0.4))
    username = creds.username if p.caps_style != "lower" else creds.username.lower()
    typist.type_text(log, username)

    log.wait(typist.flight(None, None))
    if rng.random() < p.tab_prob:
        log.emit("KEYSTROKE", NAVIGATION)                       # Tab kullanıcı adında basılır,
        log.emit("FOCUS", "password", at=log.clock + 1)         # odak şifreye geçer,
        log.emit("KEY_UP", NAVIGATION, at=log.clock + typist.hold())  # bırakış şifre alanında
        log.wait(log.events[-1]["timestamp"] - log.clock)
    else:
        move_mouse(log, typist, (rng.uniform(150, 280), rng.uniform(140, 165)), FIELD_XY["password"])
        log.emit("FOCUS", "password")
        log.emit("MOUSE_CLICK", "password", at=log.clock + rng.uniform(60, 130))
        log.wait(log.events[-1]["timestamp"] - log.clock)
    log.wait(lognormal(rng, p.think_ms * 0.6, p.think_ms * 0.25))
    typist.type_text(log, creds.password, list(creds.far_flags))

    log.wait(typist.flight(None, None))
    if rng.random() < p.enter_prob:
        typist.press(log, ENTER)
    else:
        move_mouse(log, typist, FIELD_XY["password"], FIELD_XY["submit"])
        log.emit("MOUSE_CLICK", "BUTTON")
    return log.ordered()


# Paragraf testinde "Başla" ve "Devam" düğmelerinin yaklaşık konumu (test kartına göre, px)
PARAGRAPH_XY = {"start": (120, 330), "continue": (120, 640)}
PARAGRAPH_FIELD = "paragraph"
def neighbor_keys(ch: str) -> list[str]:
    """Bir harfin klavyedeki komşu harfleri (mesafe ≤ 1,5): yanlış basılan tuş genelde komşudur."""
    key = tq.KEYS.get(tr_lower(ch))
    if key is None:
        return []
    return [c for c, k in tq.KEYS.items()
            if c != key.char and c.isalpha() and math.hypot(k.x - key.x, k.y - key.y) <= tq.NEAR_MAX]


def paragraph_flight(typist: Typist, habits: ParagraphHabits, prev: str, ch: str) -> float:
    """Paragrafta KEY_UP → sonraki basış: kişinin temel ritmi + uzaklık, el, parmak ve Türkçe harf etkisi."""
    p, rng = typist.persona, typist.rng
    base = lognormal(rng, p.flight_mean * typist.drift * typist.unfamiliar, p.flight_std * typist.unfamiliar)
    a, b = tr_lower(prev), tr_lower(ch)
    if a in tq.KEYS and b in tq.KEYS and a.isalpha() and b.isalpha():
        ka, kb = tq.KEYS[a], tq.KEYS[b]
        base += habits.distance_ms * tq.distance(a, b) * rng.uniform(0.7, 1.3)
        if ka.hand != kb.hand:
            base -= habits.alternation_ms * rng.uniform(0.6, 1.4)
        elif ka.finger == kb.finger and a != b:
            base += habits.same_finger_ms * rng.uniform(0.6, 1.4)
        if b in tq.TURKISH:
            base += habits.turkish_ms * rng.uniform(0.6, 1.4)
    if rng.random() < p.pause_prob:
        base += rng.uniform(400, 1600)  # kısa düşünme; 2 sn'lik PAUSE eşiğinin altında
    return min(max(base, 25.0), MAX_FLIGHT_MS - 100)


def paragraph_press(typist: Typist, habits: ParagraphHabits, log: EventLog, value: str) -> None:
    """Bir tuşa bas ve bırak; Türkçe harfte basılı tutma kişinin çarpanıyla uzar."""
    hold = typist.hold() * (1 + habits.turkish_hold if tr_lower(value) in tq.TURKISH else 1)
    log.emit("KEYSTROKE", value)
    log.emit("KEY_UP", value, at=log.clock + hold)
    log.wait(Typist.hold_last(log))


def paragraph_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """PARAGRAPH segmenti: tarayıcının paragraf yazma testinde ürettiği olaylar (bank/tests/ParagraphTest.jsx).

    Talimat okunur, "Başla"ya tıklanır, alan kendiliğinden odaklanır (FOCUS "paragraph"), paragraf yazılır,
    "Devam"a tıklanır. Metin sabit olduğu için alan hassas değil: değerler tuşun kendisi (KeyboardEvent.key).
    Geçişler kişinin alışkanlıklarıyla (ParagraphHabits): tuş uzaklığı, el değiştirme, aynı parmak, Türkçe
    harf. Ara sıra komşu tuşa basılır; çoğu fark edilip Backspace ile düzeltilir, bazısı kalır. Büyük harf
    (metinde varsa) kişinin alışkanlığıyla (Shift / CapsLock / küçük). Cümle sonlarında biraz daha uzun ara.
    """
    if not content:
        raise SystemExit("PARAGRAPH segmentinin içeriği (paragraf) sunucudan gelmedi")
    p, rng = typist.persona, typist.rng
    habits = p.paragraph or ParagraphHabits.neutral()
    log = EventLog(clock=start_ms)
    log.wait(lognormal(rng, 4000, 1500))                                 # talimatı okuma
    move_mouse(log, typist, (rng.uniform(80, 400), rng.uniform(80, 200)), PARAGRAPH_XY["start"])
    log.emit("MOUSE_CLICK", "BUTTON")
    log.emit("FOCUS", PARAGRAPH_FIELD, at=log.clock + 5)                 # alan kendiliğinden odaklanır
    log.wait(lognormal(rng, p.think_ms * 1.5, p.think_ms * 0.5))         # paragrafa göz atma

    caps_on = False
    prev: str | None = None
    for ch in content:
        if prev is not None:
            gap = paragraph_flight(typist, habits, prev, ch)
            if prev in ".,":
                gap = min(gap + rng.uniform(150, 600), MAX_FLIGHT_MS - 100)
            log.wait(gap)
        upper = ch.isalpha() and ch != tr_lower(ch)
        if p.caps_style == "capslock" and upper != caps_on:
            typist.press(log, "CapsLock")
            caps_on = upper
            log.wait(typist.flight(None, None))
        neighbors = neighbor_keys(ch)
        if neighbors and rng.random() < habits.error_prob:
            paragraph_press(typist, habits, log, rng.choice(neighbors))  # komşu tuşa basıldı
            if rng.random() >= habits.correct_share:
                prev = ch                                                # fark edilmedi: yanlış kalır
                continue
            log.wait(lognormal(rng, habits.notice_ms, habits.notice_ms * 0.3))
            log.emit("DELETION", None)
            log.emit("KEY_UP", "Backspace", at=log.clock + typist.hold())
            log.wait(typist.hold_last(log))
            log.wait(typist.flight(None, None))
        if upper and p.caps_style == "shift":
            log.emit("KEYSTROKE", "Shift")
            log.wait(lognormal(rng, 90, 30))
            paragraph_press(typist, habits, log, ch)
            log.emit("KEY_UP", "Shift", at=log.clock + rng.uniform(20, 80))
            log.wait(log.events[-1]["timestamp"] - log.clock)
        else:
            paragraph_press(typist, habits, log, ch if p.caps_style != "lower" else tr_lower(ch))
        prev = ch
    if caps_on:
        log.wait(typist.flight(None, None))
        typist.press(log, "CapsLock")

    log.wait(lognormal(rng, 900, 300))
    move_mouse(log, typist, PARAGRAPH_XY["start"], PARAGRAPH_XY["continue"])
    log.emit("MOUSE_CLICK", "BUTTON")
    return log.ordered()


# Segment adı → üretici. Yeni testler buraya eklenir; imza aynı kalır:
# (typist, credentials, başlangıç zamanı ms, segment içeriği) → olay listesi
SEGMENT_GENERATORS: dict[str, Callable[[Typist, Credentials, float, str | None], list[dict]]] = {
    "LOGIN": login_events,
    "PARAGRAPH": paragraph_events,
}


# --------------------------------------------------------------------------- denetim

def field_flights(events: list[dict]) -> dict[str, list[int]]:
    """Alan başına geçiş süreleri, backend'in kuralıyla (KEY_UP → sonraki basış, ≤ 2 sn, alan içinde)."""
    flights: dict[str, list[int]] = {}
    current, open_ups = None, []
    for e in events:
        kind = e["eventType"]
        if kind == "FOCUS":
            current, open_ups = e["value"], []
        elif kind == "KEY_UP":
            open_ups.append(e["timestamp"])
        elif kind in ("KEYSTROKE", "DELETION") and current:
            for up in open_ups:
                if 0 <= e["timestamp"] - up <= MAX_FLIGHT_MS:
                    flights.setdefault(current, []).append(e["timestamp"] - up)
            open_ups = []
    return flights


def bot_like_fields(events: list[dict]) -> list[str]:
    """BOT_TYPING kuralını tetikleyecek alanlar (PopulationRules.isBot)."""
    hits = []
    for name, values in field_flights(events).items():
        if len(values) < BOT_MIN_FLIGHTS:
            continue
        mean = sum(values) / len(values)
        std = math.sqrt(sum((v - mean) ** 2 for v in values) / len(values))
        if mean < BOT_MAX_MEAN_MS or (mean > 0 and std / mean < BOT_MAX_CV):
            hits.append(name)
    return hits


def password_hesitation(events: list[dict]) -> int | None:
    focus = next((e["timestamp"] for e in events if e["eventType"] == "FOCUS" and e["value"] == "password"), None)
    if focus is None:
        return None
    first = next((e["timestamp"] for e in events
                  if e["timestamp"] >= focus and e["eventType"] in ("KEYSTROKE", "DELETION")
                  and e["value"] != NAVIGATION), None)
    return None if first is None else first - focus


def check_human(events: list[dict]) -> None:
    bots = bot_like_fields(events)
    if bots:
        raise AssertionError(f"üretilen oturum BOT_TYPING kuralını tetikliyor: {bots}")
    hesitation = password_hesitation(events)
    if hesitation is not None and hesitation >= HESITATION_RULE_MS:
        raise AssertionError(f"şifre öncesi bekleme {hesitation} ms: PASSWORD_HESITATION tetiklenir")


# --------------------------------------------------------------------------- kimlik

def participant_code(index: int, total: int) -> str:
    return f"{CODE_PREFIX}{index + 1:0{max(2, len(str(total)))}d}"


def make_password(rng: random.Random, length: int = PASSWORD_LENGTH) -> tuple[str, tuple[bool, ...]]:
    """Kurala uyan şifre: harf ve rakam karışık, en az birer tane.

    Yapı (hangi konumda harf/rakam, hangi geçişin uzak tuş olduğu) tohumdan gelir; karakterlerin kendisi
    secrets ile bu yapıya uyacak şekilde seçilir. Böylece olay dizisi tekrar üretilebilir, şifre değil.
    """
    while True:
        kinds = [DIGIT if rng.random() < 0.3 else LETTER for _ in range(length)]
        if LETTER in kinds and DIGIT in kinds:
            break
    far = tuple([False] + [rng.random() < 0.4 for _ in range(length - 1)])
    chars: list[str] = []
    for i, kind in enumerate(kinds):
        alphabet = string.digits if kind == DIGIT else string.ascii_lowercase
        if chars:
            fitting = [c for c in alphabet if (key_distance(chars[-1], c) >= FAR_KEY_DISTANCE) == far[i]]
            alphabet = "".join(fitting) or alphabet
        chars.append(secrets.choice(alphabet))
    return "".join(chars), far


def valid_password(password: str) -> bool:
    """Backend kuralı (AuthService.isAcceptablePassword): 10–64 karakter, harf ve rakam."""
    return (10 <= len(password) <= 64 and any(c.isalpha() for c in password)
            and any(c.isdigit() for c in password))


# --------------------------------------------------------------------------- plan

@dataclass(frozen=True)
class SessionPlan:
    actor: int            # yazan kullanıcının sırası
    account: int          # hesabın sahibi
    kind: str             # "profile", "verify", "attack"


def build_plan(users: int, attacks: int, rng: random.Random) -> list[SessionPlan]:
    """Önce herkesin profil ve doğrulama oturumları (kullanıcı kullanıcı), sonra saldırılar: saldırılar
    hedefin profili oluştuktan sonra gelir, böylece skorlanır."""
    plan = []
    for u in range(users):
        plan += [SessionPlan(u, u, "profile")] * PROFILE_SESSIONS
        plan += [SessionPlan(u, u, "verify")] * VERIFY_SESSIONS
    for _ in range(attacks):
        attacker, victim = rng.sample(range(users), 2)
        plan.append(SessionPlan(attacker, victim, "attack"))
    return plan


# --------------------------------------------------------------------------- HTTP

class ApiError(RuntimeError):
    def __init__(self, status: int, body: dict | str, path: str):
        code = body.get("code") if isinstance(body, dict) else None
        super().__init__(f"{path}: HTTP {status} {code or ''}".strip())
        self.status, self.code = status, code


class Api:
    """Gerçek API istemcisi: requests kuruluysa onunla, değilse urllib ile."""

    def __init__(self, base: str, admin_token: str):
        self.base = base.rstrip("/")
        self.admin_token = admin_token
        try:
            import requests  # type: ignore
            self._session = requests.Session()
        except ImportError:
            self._session = None

    def post(self, path: str, body: dict | None = None, admin: bool = False) -> dict:
        headers = {"Content-Type": "application/json"}
        if admin:
            headers["X-Admin-Token"] = self.admin_token
        data = json.dumps(body or {}).encode()
        url = self.base + path
        if self._session is not None:
            r = self._session.post(url, data=data, headers=headers, timeout=30)
            status, text = r.status_code, r.text
        else:
            import urllib.error
            import urllib.request
            req = urllib.request.Request(url, data=data, headers=headers, method="POST")
            try:
                with urllib.request.urlopen(req, timeout=30) as resp:
                    status, text = resp.status, resp.read().decode()
            except urllib.error.HTTPError as e:
                status, text = e.code, e.read().decode()
        try:
            payload = json.loads(text) if text else {}
        except json.JSONDecodeError:
            payload = text
        if status >= 400:
            raise ApiError(status, payload, path)
        return payload


# --------------------------------------------------------------------------- çalıştırma

def run_session(api: Api, typist: Typist, creds: Credentials, actor_code: str, start_ms: float) -> None:
    """Bir oturum: giriş, LOGIN olayları, segment kapanışı, (varsa) testler, bitiş."""
    login = api.post("/api/v1/auth/login", {
        "username": creds.username, "password": creds.password, "actorCode": actor_code,
        "consentGiven": True, "mode": "COLLECTION"})
    bank_id = login["bankSessionId"]
    missing = [t for t in login.get("tests", []) if t not in SEGMENT_GENERATORS]
    if missing:
        raise SystemExit(f"Bu testler için üretici yok: {missing} (SEGMENT_GENERATORS'a ekleyin)")

    segment = login["loginSegment"]
    clock = start_ms
    for index, name in enumerate(["LOGIN", *login.get("tests", [])]):
        if index > 0:
            segment = api.post(f"/api/v1/bank-sessions/{bank_id}/segments", {"segment": name})
        session_id = segment["sessionId"]
        events = SEGMENT_GENERATORS[name](typist, creds, clock, segment.get("content"))
        check_human(events)
        for i in range(0, len(events), MAX_BATCH):
            api.post("/api/v1/logs/sync", {"sessionID": session_id, "events": events[i:i + MAX_BATCH]})
        api.post(f"/api/v1/bank-sessions/{bank_id}/segments/{session_id}/complete")
        clock = events[-1]["timestamp"] + typist.rng.uniform(1500, 4000)
    api.post(f"/api/v1/bank-sessions/{bank_id}/finish")


def ensure_synthetic_support(api: Api) -> None:
    """Sunucu sentetik kaydı tanıyor mu? Eski backend "synthetic" alanını yok sayar ve hesabı GERÇEK
    katılımcı olarak açardı. Bu yüzden önce hiçbir satır yazılmayan bir istek: token'sız, geçersiz şifreli
    sentetik kayıt. Yeni sunucu token'ı önce denetler (403 SYNTHETIC_FORBIDDEN); eski sunucu şifreyi
    reddeder (400 VALIDATION)."""
    probe = {"username": "SYN-PROBE", "password": "x", "actorCode": "SYN-PROBE", "consentGiven": True,
             "synthetic": True}
    try:
        api.post("/api/v1/auth/register", probe)
    except ApiError as e:
        if e.code == "SYNTHETIC_FORBIDDEN":
            return
        raise SystemExit(f"Sunucu sentetik kaydı desteklemiyor ({e}). Backend'i güncel kodla yeniden başlatın; "
                         "aksi hâlde sentetik kullanıcılar gerçek sayılırdı. Hiçbir şey yazılmadı.")
    raise SystemExit("Beklenmeyen cevap: deneme kaydı kabul edildi. Durdu.")


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--users", type=int, default=20, help="sanal kullanıcı sayısı (2–999)")
    p.add_argument("--attacks", type=int, default=20, help="saldırı oturumu sayısı")
    p.add_argument("--seed", type=int, default=42, help="kişilikler, plan ve zamanlamalar için tohum")
    p.add_argument("--api", default=DEFAULT_API, help="backend adresi")
    p.add_argument("--admin-token", default=envfile.get("NEURALBANK_ADMIN_TOKEN", DEFAULT_ADMIN_TOKEN),
                   help="X-Admin-Token (varsayılan: NEURALBANK_ADMIN_TOKEN, ortamdan ya da .env'den; "
                        "yoksa uygulamanın varsayılanı)")
    p.add_argument("--dry-run", action="store_true", help="API'ye gitmeden planı ve bir örnek oturumu göster")
    args = p.parse_args(argv)
    if not 2 <= args.users <= 999:
        p.error("--users 2 ile 999 arasında olmalı")
    if args.attacks < 0:
        p.error("--attacks negatif olamaz")

    rng = random.Random(args.seed)
    # Paragraf alışkanlıkları ayrı diziden: LOGIN olaylarının rastgele dizisi değişmesin
    personas = [replace(Persona.sample(rng), paragraph=ParagraphHabits.sample(random.Random(f"{args.seed}:paragraph:{i}")))
                for i in range(args.users)]
    codes = [participant_code(i, args.users) for i in range(args.users)]
    structures = [make_password(rng) for _ in range(args.users)]
    creds = [Credentials(code, pw, far) for code, (pw, far) in zip(codes, structures)]
    assert all(valid_password(c.password) for c in creds)
    plan = build_plan(args.users, args.attacks, rng)
    print(f"{args.users} kullanıcı ({codes[0]}–{codes[-1]}), {len(plan)} oturum: "
          f"{args.users * PROFILE_SESSIONS} profil, {args.users * VERIFY_SESSIONS} doğrulama, {args.attacks} saldırı. "
          f"Tohum {args.seed}.")

    if args.dry_run:
        sample = login_events(Typist(personas[0], random.Random(args.seed)), creds[0], 0)
        check_human(sample)
        flights = field_flights(sample)
        print(f"Örnek LOGIN ({codes[0]}): {len(sample)} olay, şifre geçişleri ort. "
              f"{sum(flights['password']) / len(flights['password']):.0f} ms; API'ye bir şey gönderilmedi.")
        return 0

    if envfile.get("DB_URL"):
        print("Not: .env'de DB_URL tanımlı. Backend onunla başlatıldıysa sentetik veri ORTAK veritabanına "
              "yazılır (backend açılış günlüğünde \"Veritabanı: ORTAK\").")
    api = Api(args.api, args.admin_token)
    try:
        ensure_synthetic_support(api)
    except OSError as e:
        raise SystemExit(f"{args.api} adresine ulaşılamadı: {e}")
    for code, c in zip(codes, creds):
        try:
            api.post("/api/v1/auth/register", {"username": code, "password": c.password, "actorCode": code,
                                               "consentGiven": True, "synthetic": True}, admin=True)
        except ApiError as e:
            if e.code == "USERNAME_TAKEN":
                raise SystemExit(f"{code} zaten var. Önce eski sentetik veriyi silin: "
                                 "python3 analysis/synthetic/clear.py")
            if e.code == "SYNTHETIC_FORBIDDEN":
                raise SystemExit("Admin token geçersiz: --admin-token ya da NEURALBANK_ADMIN_TOKEN verin.")
            raise

    session_rngs = random.Random(rng.random())
    started = time.time()
    for n, item in enumerate(plan, 1):
        typist = Typist(
            persona=personas[item.actor],
            rng=random.Random(session_rngs.random()),
            drift=session_rngs.uniform(0.94, 1.06),
            unfamiliar=session_rngs.uniform(1.1, 1.4) if item.kind == "attack" else 1.0)
        # Olay zamanları gerçek saatten başlar (oturumlar sırayla, üst üste binmez)
        run_session(api, typist, creds[item.account], codes[item.actor], time.time() * 1000)
        if n % 20 == 0 or n == len(plan):
            print(f"  {n}/{len(plan)} oturum")

    # COLLECTION'da sunucu kararı yalnızca kaydeder (cevapta hep ALLOW): sonuçlar panelde ve admin'de
    print(f"Bitti: {len(plan)} oturum, {time.time() - started:.0f} sn.")
    print("Panel: http://localhost:5173/#istatistik · Admin: http://localhost:5173/admin (Veri: Sentetik)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
