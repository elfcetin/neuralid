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

Dil: --english N ile N kullanıcı İngilizce hesap açar (kayıtta "language": "en"); sunucu onlara İngilizce
paragraf ve İngilizce Stroop verir. İngilizce paragraf ABD Q geometrisiyle yazılır ve tuş olayları tarayıcı
gibi KeyboardEvent.code taşır (backend PhysicalKeyboard koda bakar). Hangi kullanıcıların İngilizce olduğu
tohumdan seçilir; diğer rastgele diziler değişmez (--english 0 eskisiyle aynı veriyi üretir).

Akış: her kullanıcı kendi hesabını açar, 5 profil + 2 doğrulama oturumu yapar (COLLECTION).
Sonra --attacks kadar saldırı: rastgele bir kullanıcı başka bir hesaba, şifreyi bilerek, kendi
ritmiyle girer (actor = saldırgan).

Şifreler: kurala uyar (10+ karakter, harf ve rakam), secrets ile üretilir, yalnızca bellekte
tutulur; hiçbir yere yazılmaz ya da basılmaz. --seed kişilikleri, oturum planını ve tüm
zamanlamaları belirler: aynı tohum aynı olay dizilerini üretir (olaylar şifrenin kendisini değil
yalnızca tuş kategorisini taşır).

Hız: bir segmentin olayları tek /logs/sync isteğinde gider ve farklı kullanıcıların oturumları --workers kadar
paralel çalışır (bir kullanıcının oturumları kendi içinde sırayla; saldırılar bütün profiller kurulduktan
sonra). Süre çoğunlukla istek başına veritabanı gidiş-dönüşüdür: uzak veritabanında (Neon) paralellik
asıl kazançtır. Tohum, paralellikten bağımsız olarak aynı olay dizilerini verir.

Yeni test eklemek: SEGMENT_GENERATORS'a segment adı → üretici fonksiyon ekleyin. Sunucu
/auth/login cevabındaki "tests" listesinde üreticisi olmayan bir test varsa üreteç durur.

Kullanım:
  python3 analysis/synthetic/generate.py                       # 20 kullanıcı, 20 saldırı, seed 42
  python3 analysis/synthetic/generate.py --users 30 --attacks 40 --seed 7
  python3 analysis/synthetic/generate.py --workers 8              # 8 oturum paralel (uzak veritabanında hızlı)
  python3 analysis/synthetic/generate.py --english 10             # 20 kullanıcının 10'u İngilizce hesap
  python3 analysis/synthetic/generate.py --dry-run             # API'ye gitmeden planı ve örnek oturumu göster
"""
from __future__ import annotations

import argparse
import bisect
import json
import math
import random
import secrets
import statistics
import string
import sys
import threading
import time
from concurrent.futures import FIRST_EXCEPTION, ThreadPoolExecutor, wait
from dataclasses import dataclass, field, replace
from pathlib import Path
from typing import Callable

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "paragraph"))
import digraphs as tq  # noqa: E402  Türkçe Q klavye modeli (backend TurkishQKeyboard ile aynı)
import en_keyboard  # noqa: E402  fiziksel (ABD Q) klavye modeli (backend PhysicalKeyboard ile aynı)
import envfile  # noqa: E402

DEFAULT_API = "http://localhost:8080"
DEFAULT_ADMIN_TOKEN = "neuralbank-demo-admin"
CODE_PREFIX = "SYN"
PROFILE_SESSIONS = 5
VERIFY_SESSIONS = 2
PASSWORD_LENGTH = 12
# Bir /logs/sync isteğinde en çok bu kadar olay (backend LogBatchRequest.MAX_EVENTS). Bir segmentin bütün
# olayları tek istekte gider; tarayıcı 500'lük parçalar gönderir.
MAX_BATCH = 5000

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
    mouse: "MouseHabits | None" = None           # fare testlerine özgü alışkanlıklar (yoksa nötr)
    code: "CodeHabits | None" = None             # kod girişine özgü alışkanlıklar (yoksa nötr)
    stroop: "StroopHabits | None" = None         # Stroop'a özgü alışkanlıklar (yoksa nötr)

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


@dataclass(frozen=True)
class CodeHabits:
    """Kod girişinde (rakam satırı) kişiye özgü alışkanlıklar. Ayrı rastgele diziden çekilir."""
    row_ms: float             # rakam satırında tuş başına uzaklık etkisi (geçiş += row_ms × |i - j|)
    repeat_gain: float        # aynı rakamı tekrar basarken kazanç (ms, geçişten düşülür)
    enter_ms: float           # son rakamdan Enter'a ek bekleme (kodu kontrol etme)
    read_ms: float            # sıradaki koda bakıp ilk rakama kadar bekleme
    error_prob: float         # rakam başına yanlış rakam olasılığı
    correct_share: float      # yanlışın Enter'dan önce fark edilip silinme payı (gerisi yanlış kod olur)

    @staticmethod
    def sample(rng: random.Random) -> "CodeHabits":
        return CodeHabits(row_ms=rng.uniform(6, 30), repeat_gain=rng.uniform(10, 60), enter_ms=rng.uniform(80, 450),
                          read_ms=rng.uniform(500, 1400), error_prob=rng.uniform(0.005, 0.04),
                          correct_share=rng.uniform(0.5, 0.95))

    @staticmethod
    def neutral() -> "CodeHabits":
        return CodeHabits(row_ms=15, repeat_gain=30, enter_ms=200, read_ms=800, error_prob=0.02, correct_share=0.8)


@dataclass(frozen=True)
class StroopHabits:
    """Stroop'ta kişiye özgü tepki alışkanlıkları (ms). Ayrı rastgele diziden çekilir."""
    rt_mean: float            # uyumlu denemede ortalama tepki süresi
    rt_cv: float              # tepki süresinin değişkenlik katsayısı
    interference: float       # uyumsuz denemede ek süre (Stroop etkisi)
    error_prob: float         # uyumsuz denemede hata olasılığı (uyumluda bunun üçte biri)
    post_error_ms: float      # hatadan sonraki denemede yavaşlama
    fatigue_ms: float         # 40 deneme boyunca toplam yavaşlama (ikinci yarı ≈ bunun yarısı kadar yavaş)

    @staticmethod
    def sample(rng: random.Random) -> "StroopHabits":
        return StroopHabits(rt_mean=rng.uniform(480, 760), rt_cv=rng.uniform(0.15, 0.28),
                            interference=rng.uniform(35, 150), error_prob=rng.uniform(0.02, 0.10),
                            post_error_ms=rng.uniform(20, 120), fatigue_ms=rng.uniform(-30, 90))

    @staticmethod
    def neutral() -> "StroopHabits":
        return StroopHabits(rt_mean=600, rt_cv=0.2, interference=80, error_prob=0.05, post_error_ms=60, fatigue_ms=30)


@dataclass(frozen=True)
class MouseHabits:
    """Fare testlerinde kişiye özgü alışkanlıklar (aralıklar docs/PLAN.md "Sentetik veri").

    ParagraphHabits gibi ayrı bir rastgele diziden çekilir (main: tohum + kullanıcı sırası).
    """
    device: str               # MOUSE_DEVICE'taki seçim: "mouse" ya da "trackpad"
    sample_hz: float          # pointermove örnek sıklığı (fare 60–250, trackpad 60)
    fitts_a: float            # hareket süresi = a + b × log2(D/W + 1), ms
    fitts_b: float            # ms/bit
    peak_at: float            # hız tepesinin hareket içindeki yeri (0,5 simetrik; insanlarda genelde önde)
    bow: float                # yanal yay: en büyük sapma / mesafe (işaret: yayın yönü)
    aim_sd: float             # varış noktasının saçılması, hedef yarıçapına oranla
    overshoot_prob: float     # hedefi aşıp geri dönme olasılığı (iki alt hareket)
    tremor_px: float          # el titremesi (örnek başına, px)
    click_wait_ms: float      # hedefe vardıktan sonra basmaya kadar
    press_ms: float           # basılı tutma (pointerdown → pointerup)
    slider_aim_px: float      # sürüklemede bırakma noktasının saçılması (6 px = 1 değer)
    slider_tolerance: int     # hedeften bu kadar uzak değeri kabul eder; yoksa yeniden tutup düzeltir
    trace_speed: float        # çizgi takibinde hız (px/ms)
    trace_wobble_px: float    # çizgiden yavaş yanal salınım genliği
    corner_slowdown: float    # dönemeçte yavaşlama payı (0–1)
    excursion_prob: float     # çizgide bir kez yoldan çıkıp dönme olasılığı
    release_prob: float       # çizgide bitişten önce bırakma olasılığı
    screen: str               # MOUSE_DEVICE: ekran, pencere ve devicePixelRatio
    window: str
    dpr: float

    @staticmethod
    def sample(rng: random.Random) -> "MouseHabits":
        trackpad = rng.random() < 0.4
        screen, window, dpr = rng.choice([("1440x900", "1440x815", 2), ("1512x982", "1512x865", 2),
                                          ("1920x1080", "1920x969", 1), ("2560x1440", "1680x1000", 1.5),
                                          ("1536x864", "1536x730", 1.25)])
        return MouseHabits(
            device="trackpad" if trackpad else "mouse",
            sample_hz=60.0 if trackpad else rng.choice([60.0, 125.0, 125.0, 250.0]),
            fitts_a=rng.uniform(150, 320) if trackpad else rng.uniform(80, 220),
            fitts_b=rng.uniform(140, 240) if trackpad else rng.uniform(90, 190),
            peak_at=rng.uniform(0.35, 0.5),
            bow=rng.uniform(0.02, 0.09) * rng.choice([-1, 1]),
            aim_sd=rng.uniform(0.15, 0.45),
            overshoot_prob=rng.uniform(0.05, 0.35),
            tremor_px=rng.uniform(0.2, 0.9),
            click_wait_ms=rng.uniform(60, 220),
            press_ms=rng.uniform(70, 150),
            slider_aim_px=rng.uniform(1.5, 6.0),
            slider_tolerance=rng.choice([0, 0, 1, 1, 2]),
            trace_speed=rng.uniform(0.2, 0.32) if trackpad else rng.uniform(0.25, 0.6),
            trace_wobble_px=rng.uniform(2, 11),
            corner_slowdown=rng.uniform(0.15, 0.6),
            excursion_prob=rng.uniform(0.0, 0.35),
            release_prob=rng.uniform(0.0, 0.25),
            screen=screen, window=window, dpr=dpr,
        )

    @staticmethod
    def neutral() -> "MouseHabits":
        return MouseHabits(device="mouse", sample_hz=125.0, fitts_a=150, fitts_b=140, peak_at=0.43, bow=0.05,
                           aim_sd=0.3, overshoot_prob=0.15, tremor_px=0.5, click_wait_ms=120, press_ms=100,
                           slider_aim_px=3.0, slider_tolerance=1, trace_speed=0.35, trace_wobble_px=6,
                           corner_slowdown=0.35, excursion_prob=0.1, release_prob=0.1,
                           screen="1920x1080", window="1920x969", dpr=1)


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
    language: str = "tr"         # hesabın içerik dili: paragraf ve Stroop bu dilde gelir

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
@dataclass(frozen=True)
class Board:
    """Paragrafın yazıldığı klavye: tuş konumları, küçük harfe çevirme ve dile özgü harfler."""
    keys: dict
    lower: Callable[[str], str]
    special: frozenset           # basılı tutması ve geçişi ayrıca yavaş harfler (Türkçe ç ğ ı ö ş ü)
    codes: bool                  # tuş olayları KeyboardEvent.code taşısın mı (İngilizce: evet)

    def distance(self, a: str, b: str) -> float:
        ka, kb = self.keys[a], self.keys[b]
        return math.hypot(ka.x - kb.x, ka.y - kb.y)


def _english_keys() -> dict:
    hands = {"L": tq.LEFT, "R": tq.RIGHT}
    return {c: tq.Key(c, x, y, hands[hand], finger) for c, (x, y, hand, finger) in en_keyboard.EN.items()}


BOARDS = {
    "tr": Board(tq.KEYS, tr_lower, frozenset(tq.TURKISH), codes=False),
    "en": Board(_english_keys(), str.lower, frozenset(), codes=True),
}

# İngilizce paragraftaki karakterlerin ABD Q düzenindeki fiziksel tuşu (KeyboardEvent.code)
EN_CODES = {" ": "Space", ",": "Comma", ".": "Period", "'": "Quote", ";": "Semicolon", "-": "Minus",
            "/": "Slash", "Shift": "ShiftLeft", "CapsLock": "CapsLock", "Backspace": "Backspace"}


def english_code(value: str | None) -> str | None:
    if value is None:
        return None
    if value in EN_CODES:
        return EN_CODES[value]
    if len(value) == 1 and value.isascii() and value.isalpha():
        return "Key" + value.upper()
    if len(value) == 1 and value.isdigit():
        return "Digit" + value
    return None


def with_english_codes(events: list[dict]) -> list[dict]:
    """Tarayıcı gibi paragraf tuş olaylarına code ekler (DELETION → Backspace)."""
    out = []
    for e in events:
        if e["eventType"] == "DELETION":
            code = "Backspace"
        elif e["eventType"] in ("KEYSTROKE", "KEY_UP"):
            code = english_code(e["value"])
        else:
            code = None
        out.append({**e, "code": code} if code else e)
    return out


def neighbor_keys(ch: str, board: Board = BOARDS["tr"]) -> list[str]:
    """Bir harfin klavyedeki komşu harfleri (mesafe ≤ 1,5): yanlış basılan tuş genelde komşudur."""
    key = board.keys.get(board.lower(ch))
    if key is None:
        return []
    return [c for c, k in board.keys.items()
            if c != key.char and c.isalpha() and math.hypot(k.x - key.x, k.y - key.y) <= tq.NEAR_MAX]


def paragraph_flight(typist: Typist, habits: ParagraphHabits, prev: str, ch: str,
                     board: Board = BOARDS["tr"]) -> float:
    """Paragrafta KEY_UP → sonraki basış: kişinin temel ritmi + uzaklık, el, parmak ve Türkçe harf etkisi."""
    p, rng = typist.persona, typist.rng
    base = lognormal(rng, p.flight_mean * typist.drift * typist.unfamiliar, p.flight_std * typist.unfamiliar)
    a, b = board.lower(prev), board.lower(ch)
    if a in board.keys and b in board.keys and a.isalpha() and b.isalpha():
        ka, kb = board.keys[a], board.keys[b]
        base += habits.distance_ms * board.distance(a, b) * rng.uniform(0.7, 1.3)
        if ka.hand != kb.hand:
            base -= habits.alternation_ms * rng.uniform(0.6, 1.4)
        elif ka.finger == kb.finger and a != b:
            base += habits.same_finger_ms * rng.uniform(0.6, 1.4)
        if b in board.special:
            base += habits.turkish_ms * rng.uniform(0.6, 1.4)
    if rng.random() < p.pause_prob:
        base += rng.uniform(400, 1600)  # kısa düşünme; 2 sn'lik PAUSE eşiğinin altında
    return min(max(base, 25.0), MAX_FLIGHT_MS - 100)


def paragraph_press(typist: Typist, habits: ParagraphHabits, log: EventLog, value: str,
                    board: Board = BOARDS["tr"]) -> None:
    """Bir tuşa bas ve bırak; Türkçe harfte basılı tutma kişinin çarpanıyla uzar."""
    hold = typist.hold() * (1 + habits.turkish_hold if board.lower(value) in board.special else 1)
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
    board = BOARDS.get(creds.language, BOARDS["tr"])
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
            gap = paragraph_flight(typist, habits, prev, ch, board)
            if prev in ".,":
                gap = min(gap + rng.uniform(150, 600), MAX_FLIGHT_MS - 100)
            log.wait(gap)
        upper = ch.isalpha() and ch != board.lower(ch)
        if p.caps_style == "capslock" and upper != caps_on:
            typist.press(log, "CapsLock")
            caps_on = upper
            log.wait(typist.flight(None, None))
        neighbors = neighbor_keys(ch, board)
        if neighbors and rng.random() < habits.error_prob:
            paragraph_press(typist, habits, log, rng.choice(neighbors), board)  # komşu tuşa basıldı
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
            paragraph_press(typist, habits, log, ch, board)
            log.emit("KEY_UP", "Shift", at=log.clock + rng.uniform(20, 80))
            log.wait(log.events[-1]["timestamp"] - log.clock)
        else:
            paragraph_press(typist, habits, log, ch if p.caps_style != "lower" else board.lower(ch), board)
        prev = ch
    if caps_on:
        log.wait(typist.flight(None, None))
        typist.press(log, "CapsLock")

    log.wait(lognormal(rng, 900, 300))
    move_mouse(log, typist, PARAGRAPH_XY["start"], PARAGRAPH_XY["continue"])
    log.emit("MOUSE_CLICK", "BUTTON")
    return with_english_codes(log.ordered()) if board.codes else log.ordered()


# --------------------------------------------------------------------------- kod girişi

# Düzen frontend/src/bank/tests/code (DigitCodeTest) ve backend DigitCodeFeatureExtractor ile aynı
CODE_FIELD = "code"
CODE_LENGTH = 6
CODE_MAX_ATTEMPTS = 3
DIGIT_ROW = "1234567890"
CODE_XY = {"start": (120, 300), "continue": (120, 560)}


def parse_codes(content: str | None) -> list[str]:
    codes = (content or "").split()
    return codes if codes and all(len(c) == CODE_LENGTH and c.isdigit() for c in codes) else []


def code_flight(typist: Typist, habits: CodeHabits, prev: str, ch: str) -> float:
    rng = typist.rng
    base = lognormal(rng, typist.persona.flight_mean * typist.drift * typist.unfamiliar,
                     typist.persona.flight_std * typist.unfamiliar)
    if prev == ch:
        base -= habits.repeat_gain * rng.uniform(0.6, 1.4)
    else:
        base += habits.row_ms * abs(DIGIT_ROW.index(prev) - DIGIT_ROW.index(ch)) * rng.uniform(0.7, 1.3)
    return min(max(base, 40.0), MAX_FLIGHT_MS - 100)


def code_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """DIGIT_CODE segmenti: ekrandaki 6 haneli kodları sırayla yazıp Enter'a basma (DigitCodeTest.jsx).

    Alan hassas değil: değerler tuşun kendisi. Geçişler rakam satırındaki uzaklıkla (CodeHabits). Ara sıra
    yanlış rakam: çoğu Backspace ile silinir, kalanı yanlış kod olarak gönderilir; alan temizlenir, kod
    yeniden yazılır (üç yanlıştan sonra sıradakine geçilir, sunucudaki Entry.replay ile aynı).
    """
    codes = parse_codes(content)
    if not codes:
        raise SystemExit("DIGIT_CODE segmentinin içeriği (kodlar) sunucudan gelmedi")
    rng = typist.rng
    habits = typist.persona.code or CodeHabits.neutral()
    log = EventLog(clock=start_ms)
    log.wait(lognormal(rng, 3000, 1000))
    move_mouse(log, typist, (rng.uniform(80, 400), rng.uniform(80, 200)), CODE_XY["start"])
    log.emit("MOUSE_CLICK", "BUTTON")
    log.emit("FOCUS", CODE_FIELD, at=log.clock + 5)

    for code in codes:
        for _attempt in range(CODE_MAX_ATTEMPTS):
            log.wait(lognormal(rng, habits.read_ms, habits.read_ms * 0.3))
            typed_wrong = False
            prev: str | None = None
            for ch in code:
                if prev is not None:
                    log.wait(code_flight(typist, habits, prev, ch))
                if rng.random() < habits.error_prob:
                    wrong = rng.choice([d for d in DIGIT_ROW if d != ch])
                    typist.press(log, wrong)
                    if rng.random() >= habits.correct_share:
                        typed_wrong = True                       # fark edilmedi: kod yanlış gider
                        prev = ch
                        continue
                    log.wait(lognormal(rng, 300, 90))
                    log.emit("DELETION", None)
                    log.emit("KEY_UP", "Backspace", at=log.clock + typist.hold())
                    log.wait(typist.hold_last(log))
                    log.wait(typist.flight(None, None))
                typist.press(log, ch)
                prev = ch
            log.wait(code_flight(typist, habits, prev, prev) + habits.enter_ms * rng.uniform(0.6, 1.4))
            typist.press(log, "Enter")
            if not typed_wrong:
                break
            log.wait(lognormal(rng, 700, 200))                   # "Kod eşleşmedi" uyarısını okuma

    log.wait(lognormal(rng, 900, 300))
    move_mouse(log, typist, CODE_XY["start"], CODE_XY["continue"])
    log.emit("MOUSE_CLICK", "BUTTON")
    return with_key_codes(log.ordered())


def key_code(event: dict) -> str | None:
    """Kod alanındaki tuş olayının KeyboardEvent.code'u: sentetik kişiler hep üst sıradaki rakamları kullanır
    (tarayıcı sayı tuş takımını engeller)."""
    if event["eventType"] == "DELETION":
        return "Backspace"
    if event["eventType"] not in ("KEYSTROKE", "KEY_UP"):
        return None
    value = event["value"]
    if value is not None and len(value) == 1 and value.isdigit():
        return f"Digit{value}"
    return value if value in ("Enter", "Backspace") else None


def with_key_codes(events: list[dict]) -> list[dict]:
    """Tarayıcı gibi tuş olaylarına code alanını ekler (captureEvents.js; yalnızca hassas olmayan alanda)."""
    out = []
    for e in events:
        code = key_code(e)
        out.append({**e, "code": code} if code else e)
    return out


# --------------------------------------------------------------------------- Stroop

# Dizi frontend/src/bank/tests/stroop/stroop.js ile aynı (test_synthetic_tools denetler). Biçim: kelime,
# renk, deneme sonrası bekleme (×100 ms).
STROOP_PRACTICE = "RB3 YY3 GR5 RY6 GG3 RR4 BB3 RG4".split()
STROOP_TRIALS = ("YY3 GG4 RY4 YG7 RR6 BB6 RR4 BY6 GG7 YB6 GY6 RG6 "
                 "BB3 YR4 BG4 GB4 RR5 YY7 GR5 RB3 BR6 GG6 YY5 BB6").split()
STROOP_KEYS = {"R": "KeyD", "G": "KeyF", "B": "KeyJ", "Y": "KeyK"}
STROOP_FIXATION_MS = 400
STROOP_TIMEOUT_MS = 2500
STROOP_FEEDBACK_MS = 600
STROOP_FRAME_MS = 16


def stroop_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """STROOP segmenti: tarayıcının kendi kaydı (StroopTest.jsx). Alıştırma (P) geri bildirimli ama
    kaydedilmez (yalnızca süresi geçer), sonra 24 asıl deneme (T). Tepki süresi log-normal; uyumsuzda kişinin
    Stroop etkisi kadar uzun, hatalar çoğunlukla uyumsuzda, hatadan sonra yavaşlama, test boyunca kişiye özgü
    yorulma. Fare tıklamaları bu kayıtta yok.
    """
    rng = typist.rng
    h = typist.persona.stroop or StroopHabits.neutral()
    log = EventLog(clock=start_ms)
    log.wait(lognormal(rng, 6000, 2000))                         # talimat ve tuş açıklaması

    def run(phase: str, trials: list[str]) -> None:
        # Tarayıcı alıştırmayı kaydetmez: olaylar yalnızca asıl denemelerde; alıştırmanın süresi yine geçer
        emit = log.emit if phase == "T" else (lambda *_args, **_kw: None)
        after_error = False
        for i, t in enumerate(trials):
            word, ink, iti = t[0], t[1], int(t[2]) * 100
            congruent = word == ink
            log.wait(STROOP_FIXATION_MS + rng.uniform(STROOP_FRAME_MS / 2, STROOP_FRAME_MS * 1.5))
            emit("STROOP_STIMULUS", f"{phase}:{i}:{word}:{ink}")
            mean = h.rt_mean * typist.drift + (0 if congruent else h.interference)
            mean += h.fatigue_ms * i / max(1, len(trials) - 1) + (h.post_error_ms if after_error else 0)
            if phase == "P":
                mean *= 1.25                                     # alıştırmada daha yavaş
            rt = lognormal(rng, mean, mean * h.rt_cv)
            if rng.random() < 0.004 or rt >= STROOP_TIMEOUT_MS:  # dalgınlık: süre dolar
                log.wait(STROOP_TIMEOUT_MS)
                emit("STROOP_TIMEOUT", f"{phase}:{i}")
                after_error = True
            else:
                log.wait(rt)
                err = rng.random() < (h.error_prob if not congruent else h.error_prob / 3)
                answer = (word if not congruent else rng.choice([c for c in STROOP_KEYS if c != ink])) if err else ink
                key = STROOP_KEYS[answer]
                emit("KEYSTROKE", key)
                emit("STROOP_RESPONSE", f"{phase}:{i}:{answer}:{0 if err else 1}")
                emit("KEY_UP", key, at=log.clock + typist.hold())
                after_error = err
            if phase == "P":
                log.wait(STROOP_FEEDBACK_MS)
            log.wait(iti)

    run("P", STROOP_PRACTICE)
    log.wait(lognormal(rng, 2500, 800))                          # "Asıl denemelere başla"
    run("T", STROOP_TRIALS)
    return log.ordered()


# --------------------------------------------------------------------------- fare testleri

# Düzen frontend/src/bank/tests/mouse/mouse.js ve backend MouseLayout ile aynı (test_synthetic_tools denetler).
# Koordinatlar test alanının pikseli; olaylarda alana göre 0–1, 4 ondalık (recorder.js formatPoint).
ARENA = (800, 500)
SLIDER_ARENA = (800, 240)
TARGETS = [  # x, y, çap. Düzen 2 (V13): düzen 1'in 15 hedefinin ilk 10'u
    (400, 250, 48), (536, 217, 24), (344, 162, 30), (105, 458, 52), (459, 320, 72), (200, 342, 52),
    (534, 161, 24), (673, 149, 72), (539, 190, 52), (736, 442, 44),
]
SLIDER_TARGETS = [79, 39, 60]  # düzen 2: düzen 1'in ilk üç değeri
SLIDER_MIN, SLIDER_MAX, SLIDER_LEFT, SLIDER_RIGHT, SLIDER_Y, SLIDER_THUMB = 0, 100, 100, 700, 140, 28
SLIDER_CONFIRM = (620, 184, 140, 40)  # sol üst x, y, genişlik, yükseklik
TRACE_CONTROL = [(70, 400), (180, 130), (320, 360), (450, 120), (590, 370), (730, 110)]
TRACE_START_RADIUS, TRACE_ON_PATH, TRACE_OFF_PATH, TRACE_LOOK_AHEAD, TRACE_PER_SEGMENT = 26, 30, 45, 12, 40

Point = tuple[float, float]


def trace_path(control: list[Point] = TRACE_CONTROL, per_segment: int = TRACE_PER_SEGMENT) -> list[Point]:
    """mouse.js tracePath: kontrol noktalarından geçen uniform Catmull-Rom eğrisi."""
    pts = control
    at = lambda i: pts[max(0, min(len(pts) - 1, i))]  # noqa: E731
    out = []
    for i in range(len(pts) - 1):
        p0, p1, p2, p3 = at(i - 1), at(i), at(i + 1), at(i + 2)
        for k in range(per_segment):
            t = k / per_segment
            t2, t3 = t * t, t * t * t
            f = lambda a, b, c, d: 0.5 * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2  # noqa: E731
                                          + (-a + 3 * b - 3 * c + d) * t3)
            out.append((f(p0[0], p1[0], p2[0], p3[0]), f(p0[1], p1[1], p2[1], p3[1])))
    out.append(pts[-1])
    return out


TRACE_PATH = trace_path()


def js_round(v: float) -> int:
    """JavaScript Math.round (yarımlar yukarı); Python round bankacı yuvarlaması yapar."""
    return math.floor(v + 0.5)


def slider_value(x: float) -> int:
    ratio = min(1.0, max(0.0, (x - SLIDER_LEFT) / (SLIDER_RIGHT - SLIDER_LEFT)))
    return js_round(SLIDER_MIN + ratio * (SLIDER_MAX - SLIDER_MIN))


def slider_x(value: float) -> float:
    return SLIDER_LEFT + (value - SLIDER_MIN) / (SLIDER_MAX - SLIDER_MIN) * (SLIDER_RIGHT - SLIDER_LEFT)


def distance_to_path(p: Point, path: list[Point] = TRACE_PATH) -> float:
    best = math.inf
    for (ax, ay), (bx, by) in zip(path, path[1:]):
        dx, dy = bx - ax, by - ay
        len2 = dx * dx + dy * dy
        t = 0.0 if len2 == 0 else max(0.0, min(1.0, ((p[0] - ax) * dx + (p[1] - ay) * dy) / len2))
        best = min(best, math.hypot(p[0] - (ax + t * dx), p[1] - (ay + t * dy)))
    return best


def trace_step(p: Point, progress: int, path: list[Point] = TRACE_PATH) -> tuple[int, bool]:
    """mouse.js traceStep: yeni ilerleme ve yoldan çıkılmış mı (uyarı)."""
    d = distance_to_path(p, path)
    near_i, near_d = progress, math.inf
    for i in range(max(0, progress), min(len(path) - 1, progress + TRACE_LOOK_AHEAD) + 1):
        di = math.dist(p, path[i])
        if di < near_d:
            near_i, near_d = i, di
    nxt = max(progress, near_i) if d <= TRACE_ON_PATH and near_d <= TRACE_ON_PATH else progress
    return nxt, d > TRACE_OFF_PATH


def trace_done(progress: int, path: list[Point] = TRACE_PATH) -> bool:
    return progress >= len(path) - 2


class Pointer:
    """Alandaki işaretçi: MouseArena'nın kaydettiği olaylar (POINTER_*), alan pikselinde konum ve zaman.

    Konum olaya 4 ondalıkla normalize yazılır; testin mantığı (isabet, slider değeri, çizgide ilerleme)
    tarayıcıdaki gibi işaretçinin konumuyla, sunucunun okuyacağı değerden yürütülür.
    """

    def __init__(self, log: EventLog, typist: Typist, size: tuple[int, int], start: Point):
        self.log, self.rng, self.size, self.pos = log, typist.rng, size, start
        self.habits = typist.persona.mouse or MouseHabits.neutral()
        self.drift = typist.drift
        self.typed = False  # POINTER_TYPE yazıldı mı (ilk işaretçi olayında)

    def _value(self, p: Point) -> tuple[str, Point]:
        w, h = self.size
        x, y = min(max(p[0], -40.0), w + 40.0), min(max(p[1], -40.0), h + 40.0)  # yakalama: alanın biraz dışı
        text = f"{x / w:.4f},{y / h:.4f}"
        nx, ny = (float(v) for v in text.split(","))
        return text, (nx * w, ny * h)

    def _emit(self, kind: str, p: Point) -> Point:
        if not self.typed:
            self.log.emit("POINTER_TYPE", "mouse")  # trackpad da tarayıcıya "mouse" olarak görünür
            self.typed = True
        text, seen = self._value(p)
        self.log.emit(kind, text)
        self.pos = seen
        return seen

    def interval(self) -> float:
        return 1000.0 / self.habits.sample_hz * self.rng.uniform(0.8, 1.2)

    def jitter(self) -> Point:
        t = self.habits.tremor_px
        return self.rng.gauss(0, t), self.rng.gauss(0, t)

    def duration(self, distance: float, width: float) -> float:
        """Fitts yasası: a + b × log2(D/W + 1), oturumun ritmi ve küçük bir rastgelelikle."""
        h = self.habits
        fid = math.log2(distance / max(width, 1.0) + 1)
        return max(90.0, (h.fitts_a + h.fitts_b * fid) * self.drift * self.rng.uniform(0.92, 1.08))

    def move(self, end: Point, duration: float, bow: float | None = None) -> Point:
        """Çan biçimli hız profiliyle (minimum-jerk, tepe noktası kişiye göre önde) hafif yaylı hareket."""
        h = self.habits
        start = self.pos
        dx, dy = end[0] - start[0], end[1] - start[1]
        dist = math.hypot(dx, dy)
        nx, ny = (-dy / dist, dx / dist) if dist else (0.0, 0.0)
        bend = (h.bow if bow is None else bow) * dist * self.rng.uniform(0.6, 1.4)
        warp = math.log(0.5) / math.log(h.peak_at)  # u = tau^warp: hız tepesi peak_at'e kayar
        t = 0.0
        while True:
            t += self.interval()
            tau = min(1.0, t / duration)
            u = tau ** warp
            s = 10 * u ** 3 - 15 * u ** 4 + 6 * u ** 5
            lateral = math.sin(math.pi * s) * bend
            jx, jy = self.jitter() if tau < 1.0 else (0.0, 0.0)
            p = (start[0] + dx * s + nx * lateral + jx, start[1] + dy * s + ny * lateral + jy)
            self._emit_at("POINTER_MOVE", p, t)
            if tau >= 1.0:
                break
        self.log.wait(t)
        return self.pos

    def _emit_at(self, kind: str, p: Point, offset: float) -> Point:
        saved = self.log.clock
        self.log.clock = saved + offset
        seen = self._emit(kind, p)
        self.log.clock = saved
        return seen

    def hover(self, ms: float) -> None:
        """Hedefin üstünde bekleme. El dururken fare olay göndermez; ara sıra tek, çok küçük bir kayma olur."""
        if ms > 80 and self.rng.random() < 0.3:
            base = self.pos
            self._emit_at("POINTER_MOVE", (base[0] + self.rng.choice([-1, 1]) * 0.3, base[1]),
                          self.rng.uniform(20, ms - 20))
        self.log.wait(ms)

    def down(self) -> Point:
        return self._emit("POINTER_DOWN", self.pos)

    def up(self) -> Point:
        return self._emit("POINTER_UP", self.pos)

    def device_event(self, choice_size: tuple[int, int]) -> None:
        h = self.habits
        w, ht = choice_size
        dpr = f"{h.dpr:g}"
        self.log.emit("MOUSE_DEVICE", f"choice={h.device};screen={h.screen};dpr={dpr};window={h.window};"
                                      f"arena={w}x{ht};arenaPx={w}x{ht}")


def _enter_point(rng: random.Random, size: tuple[int, int]) -> Point:
    """İşaretçi alana "Başla" düğmesinin olduğu alttan girer."""
    return rng.uniform(0.3, 0.7) * size[0], size[1] - rng.uniform(1, 6)


def target_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """MOUSE_TARGET: 15 daireye sırayla basma (bank/tests/mouse/TargetTest.jsx).

    Her hareketin süresi Fitts yasasıyla, varış noktası hedef yarıçapına göre saçılır; ara sıra hedef aşılıp
    geri dönülür (iki alt hareket). Dairenin dışına basmak TARGET_MISS: daire yerinde kalır, yeniden basılır.
    """
    rng = typist.rng
    log = EventLog(clock=start_ms)
    log.wait(lognormal(rng, 3500, 1200))                                 # talimat, "Başla"
    ptr = Pointer(log, typist, ARENA, _enter_point(rng, ARENA))
    h = ptr.habits
    ptr.device_event(ARENA)
    log.emit("TARGET_SHOWN", "0")
    log.wait(lognormal(rng, 450, 150))                                   # ilk daireyi görme
    for index, (tx, ty, d) in enumerate(TARGETS):
        spread = h.aim_sd
        for attempt in range(5):
            r = d / 2
            aim = (tx + rng.gauss(0, spread * r), ty + rng.gauss(0, spread * r)) if attempt < 4 else (tx, ty)
            dist = math.dist(ptr.pos, aim)
            if attempt == 0 and dist > 2 * d and rng.random() < h.overshoot_prob:
                ux, uy = (aim[0] - ptr.pos[0]) / dist, (aim[1] - ptr.pos[1]) / dist
                beyond = rng.uniform(0.3, 0.9) * d
                ptr.move((aim[0] + ux * beyond, aim[1] + uy * beyond), ptr.duration(dist + beyond, d))
                log.wait(lognormal(rng, 90, 30))                         # aşmayı fark etme
                ptr.move(aim, ptr.duration(beyond, d) * 0.8, bow=h.bow * 0.5)
            else:
                ptr.move(aim, ptr.duration(dist, d))
            ptr.hover(lognormal(rng, h.click_wait_ms, h.click_wait_ms * 0.3))
            seen = ptr.down()
            hit = math.dist(seen, (tx, ty)) <= r
            if hit:
                log.emit("TARGET_HIT", str(index))
                if index + 1 < len(TARGETS):
                    log.emit("TARGET_SHOWN", str(index + 1))
            else:
                log.emit("TARGET_MISS", str(index))
            ptr.hover(lognormal(rng, h.press_ms, h.press_ms * 0.25))
            ptr.up()
            if hit:
                break
            log.wait(lognormal(rng, 220, 70))                            # ıskalamayı fark etme
            spread *= 0.5
        log.wait(lognormal(rng, 160, 50))                                # sıradaki daireyi görme
    return log.ordered()


def slider_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """MOUSE_SLIDER: 5 denemede tutamacı hedef değere sürükleyip bırakma, "Tamam" (SliderTest.jsx).

    Bırakma noktası saçılır; ara sıra hedef aşılıp aynı sürüklemede geri gelinir. Değer kişinin kabul ettiği
    farktan uzaksa tutamaç yeniden tutulup düzeltilir (bırakma sonrası düzeltme). Değerler tarayıcıdaki gibi
    imlecin konumundan hesaplanır.
    """
    rng = typist.rng
    log = EventLog(clock=start_ms)
    log.wait(lognormal(rng, 3500, 1200))
    ptr = Pointer(log, typist, SLIDER_ARENA, _enter_point(rng, SLIDER_ARENA))
    h = ptr.habits
    ptr.device_event(SLIDER_ARENA)
    log.emit("SLIDER_TARGET", f"0:{SLIDER_TARGETS[0]}")
    for trial, target in enumerate(SLIDER_TARGETS):
        log.wait(lognormal(rng, 600, 200))                               # hedef değeri okuma
        value = SLIDER_MIN
        for attempt in range(4):
            thumb = (slider_x(value), float(SLIDER_Y))
            grab = (thumb[0] + max(-9.0, min(9.0, rng.gauss(0, 4))), thumb[1] + max(-9.0, min(9.0, rng.gauss(0, 3))))
            ptr.move(grab, ptr.duration(math.dist(ptr.pos, grab), SLIDER_THUMB))
            ptr.hover(lognormal(rng, h.click_wait_ms, h.click_wait_ms * 0.3))
            seen = ptr.down()
            if math.dist(seen, thumb) > SLIDER_THUMB / 2 + 6:  # tutamacı ıskaladı: tarayıcı yok sayar
                ptr.hover(lognormal(rng, h.press_ms, 25))
                ptr.up()
                continue
            log.emit("SLIDER_GRAB", str(trial))
            offset = seen[0] - slider_x(value)
            goal_x = slider_x(target) + offset + rng.gauss(0, h.slider_aim_px if attempt == 0 else h.slider_aim_px / 2)
            goal = (goal_x, SLIDER_Y + rng.gauss(0, 3))
            dist = abs(goal_x - ptr.pos[0])
            if attempt == 0 and dist > 120 and rng.random() < h.overshoot_prob:
                sign = 1 if goal_x > ptr.pos[0] else -1
                past = (goal_x + sign * rng.uniform(10, 36), goal[1] + rng.gauss(0, 2))
                ptr.move(past, ptr.duration(dist, 12) * 1.1, bow=h.bow * 0.3)
                log.wait(lognormal(rng, 110, 40))
                ptr.move(goal, ptr.duration(abs(past[0] - goal_x), 12), bow=0.0)
            else:
                ptr.move(goal, ptr.duration(dist, 12) * 1.1, bow=h.bow * 0.3)
            ptr.hover(lognormal(rng, 140, 50))                           # değeri okuma
            seen = ptr.up()
            value = slider_value(seen[0] - offset)
            log.emit("SLIDER_RELEASE", f"{trial}:{value}:{target}")
            if abs(value - target) <= h.slider_tolerance:
                break
            log.wait(lognormal(rng, 350, 120))                           # farkı görme
        cx, cy, cw, chh = SLIDER_CONFIRM
        press = (cx + cw * rng.uniform(0.25, 0.75), cy + chh * rng.uniform(0.3, 0.7))
        ptr.move(press, ptr.duration(math.dist(ptr.pos, press), min(cw, chh)))
        ptr.hover(lognormal(rng, h.click_wait_ms, h.click_wait_ms * 0.3))
        ptr.down()
        log.emit("SLIDER_CONFIRM", f"{trial}:{value}:{target}")
        if trial + 1 < len(SLIDER_TARGETS):
            log.emit("SLIDER_TARGET", f"{trial + 1}:{SLIDER_TARGETS[trial + 1]}")
        ptr.hover(lognormal(rng, h.press_ms, h.press_ms * 0.25))
        ptr.up()
    return log.ordered()


def _path_geometry(path: list[Point]) -> tuple[list[float], list[float]]:
    """Yol boyunca birikimli uzunluk ve her örnekteki dönüş (0 düz – 1 keskin)."""
    lengths = [0.0]
    for a, b in zip(path, path[1:]):
        lengths.append(lengths[-1] + math.dist(a, b))
    turn = [0.0] * len(path)
    for i in range(1, len(path) - 1):
        a1 = math.atan2(path[i][1] - path[i - 1][1], path[i][0] - path[i - 1][0])
        a2 = math.atan2(path[i + 1][1] - path[i][1], path[i + 1][0] - path[i][0])
        turn[i] = abs((a2 - a1 + math.pi) % (2 * math.pi) - math.pi)
    peak = max(turn) or 1.0
    return lengths, [min(1.0, t / peak) for t in turn]


TRACE_LENGTHS, TRACE_TURN = _path_geometry(TRACE_PATH)


def _on_path(arc: float) -> tuple[Point, Point, float]:
    """Yay uzunluğundaki nokta, normali ve dönüş miktarı."""
    arc = max(0.0, min(TRACE_LENGTHS[-1], arc))
    i = max(0, min(len(TRACE_PATH) - 2, bisect.bisect_right(TRACE_LENGTHS, arc) - 1))
    a, b = TRACE_PATH[i], TRACE_PATH[i + 1]
    seg = TRACE_LENGTHS[i + 1] - TRACE_LENGTHS[i] or 1.0
    f = (arc - TRACE_LENGTHS[i]) / seg
    dx, dy = b[0] - a[0], b[1] - a[1]
    n = math.hypot(dx, dy) or 1.0
    turn = TRACE_TURN[i] * (1 - f) + TRACE_TURN[i + 1] * f
    return (a[0] + dx * f, a[1] + dy * f), (-dy / n, dx / n), turn


def trace_events(typist: Typist, creds: Credentials, start_ms: float, content: str | None = None) -> list[dict]:
    """MOUSE_TRACE: "Başla"ya basılı tutup çizgiyi bitişe kadar izleme (TraceTest.jsx).

    Hız kişiye göre; dönemeçlerde yavaşlar, başta hızlanır. Çizgiden yavaş bir salınımla ve titremeyle sapar;
    bazı kişiler bir kez yoldan çıkıp (uyarı) döner, bazıları bitişten önce bırakıp kaldığı yerden sürdürür.
    İlerleme ve uyarılar tarayıcıdaki traceStep ile aynı kuralla hesaplanır.
    """
    rng = typist.rng
    log = EventLog(clock=start_ms)
    log.wait(lognormal(rng, 3500, 1200))
    ptr = Pointer(log, typist, ARENA, _enter_point(rng, ARENA))
    h = ptr.habits
    ptr.device_event(ARENA)
    start = (TRACE_PATH[0][0] + rng.gauss(0, 5), TRACE_PATH[0][1] + rng.gauss(0, 5))
    ptr.move(start, ptr.duration(math.dist(ptr.pos, start), 2 * TRACE_START_RADIUS))
    ptr.hover(lognormal(rng, h.click_wait_ms, h.click_wait_ms * 0.3))
    ptr.down()
    log.emit("TRACE_START", "0")

    total = TRACE_LENGTHS[-1]
    waves = [(rng.uniform(0.4, 1.6) / 1000, rng.uniform(0, 2 * math.pi), rng.uniform(0.3, 1.0)) for _ in range(3)]
    weight = sum(w for _, _, w in waves)
    release_at = rng.uniform(0.3, 0.8) * total if rng.random() < h.release_prob else None
    excursion_at = rng.uniform(0.2, 0.8) * total if rng.random() < h.excursion_prob else None
    excursion_side = rng.choice([-1, 1])
    progress, off, arc, t, since_start = 0, False, 0.0, 0.0, 0.0
    speed = h.trace_speed * rng.uniform(0.9, 1.1) / typist.drift
    while True:
        dt = ptr.interval()
        t += dt
        since_start += dt
        base, normal, turn = _on_path(arc)
        ramp = min(1.0, 0.25 + since_start / 400)                        # başta hızlanma
        bump = 0.0
        if excursion_at is not None and arc >= excursion_at:
            phase = (arc - excursion_at) / 60                            # ~60 px'lik yolda çık ve dön
            if phase < 1:
                bump = excursion_side * rng.uniform(52, 62) * math.sin(math.pi * phase)
            else:
                excursion_at = None
        slow = 0.25 if bump else 1.0                                     # çıkınca yavaşlar, yolu bekletir
        surge = 1 + 0.3 * math.sin(2 * math.pi * waves[0][0] * 1.7 * t + waves[1][1])  # hız dalgalanması
        arc = min(total, arc + speed * surge * (1 - h.corner_slowdown * math.sqrt(turn)) * ramp * slow * dt)
        sway = h.trace_wobble_px * sum(w * math.sin(2 * math.pi * f * t + ph) for f, ph, w in waves) / weight
        jx, jy = ptr.jitter()
        point = (base[0] + normal[0] * (sway + bump) + jx, base[1] + normal[1] * (sway + bump) + jy)
        log.wait(dt)
        seen = ptr._emit("POINTER_MOVE", point)
        nxt, now_off = trace_step(seen, progress)
        if now_off != off:
            off = now_off
            log.emit("TRACE_OFF_PATH" if off else "TRACE_BACK", str(progress))
        progress = nxt
        if trace_done(progress):
            log.emit("TRACE_END", str(progress))
            break
        if release_at is not None and arc >= release_at and not off:
            release_at = None
            ptr.up()
            log.emit("TRACE_RELEASE", str(progress))
            log.wait(lognormal(rng, 600, 200))                           # bıraktığını fark edip dönme
            anchor = TRACE_PATH[progress]
            again = (anchor[0] + rng.gauss(0, 4), anchor[1] + rng.gauss(0, 4))
            ptr.move(again, ptr.duration(math.dist(ptr.pos, again), TRACE_ON_PATH))
            ptr.hover(lognormal(rng, h.click_wait_ms, h.click_wait_ms * 0.3))
            ptr.down()
            log.emit("TRACE_START", str(progress))
            arc, since_start, off = TRACE_LENGTHS[progress], 0.0, False
        if t > 60_000:
            raise AssertionError("çizgi takibi bitmedi (üreteç hatası)")
    ptr.hover(lognormal(rng, 180, 60))
    ptr.up()
    return log.ordered()


# Fare testlerinde BOT_MOUSE kuralının karşılığı (backend MouseSignals): hareketlerin yol hatası medyanı
# < 1 px VE hız değişkenliği medyanı < 0,1 ise bot sayılır. Hareket: hedefte iki isabet arası, slider'da bir
# sürükleme, çizgide 500 ms'lik dilimler; 50 px'ten kısa yollar sayılmaz.
BOT_MOUSE_MIN_MOVES = 3
BOT_MOUSE_PATH_PX = 1.0
BOT_MOUSE_CV = 0.1
RESAMPLE_MS = 10
REST_SPEED = 0.02


def _arena_size(events: list[dict]) -> tuple[float, float]:
    for e in events:
        if e["eventType"] == "MOUSE_DEVICE":
            w, h = dict(kv.split("=", 1) for kv in e["value"].split(";"))["arena"].split("x")
            return float(w), float(h)
    return ARENA


def _resample(points: list[tuple[int, float, float]]) -> list[tuple[int, float, float]]:
    clean: list[tuple[int, float, float]] = []
    for p in points:
        if clean and p[0] < clean[-1][0]:
            continue
        if clean and p[0] == clean[-1][0]:
            clean[-1] = p
        else:
            clean.append(p)
    if len(clean) < 2:
        return clean
    out, j = [], 0
    for t in range(clean[0][0], clean[-1][0] + 1, RESAMPLE_MS):
        while j < len(clean) - 2 and clean[j + 1][0] < t:
            j += 1
        a, b = clean[j], clean[j + 1]
        f = 1.0 if b[0] == a[0] else max(0.0, min(1.0, (t - a[0]) / (b[0] - a[0])))
        out.append((t, a[1] + f * (b[1] - a[1]), a[2] + f * (b[2] - a[2])))
    return out


def _length(points) -> float:
    return sum(math.hypot(b[1] - a[1], b[2] - a[2]) for a, b in zip(points, points[1:]))


def _moving_cv(resampled) -> float:
    speeds = [math.hypot(b[1] - a[1], b[2] - a[2]) / max(1, b[0] - a[0]) for a, b in zip(resampled, resampled[1:])]
    while speeds and speeds[0] < REST_SPEED:
        speeds.pop(0)
    while speeds and speeds[-1] < REST_SPEED:
        speeds.pop()
    if not speeds:
        return 0.0
    mean = sum(speeds) / len(speeds)
    return 0.0 if mean == 0 else math.sqrt(sum((s - mean) ** 2 for s in speeds) / len(speeds)) / mean


def _chord_rms(resampled) -> float:
    if len(resampled) < 3:
        return 0.0
    (_, ax, ay), (_, bx, by) = resampled[0], resampled[-1]
    dx, dy = bx - ax, by - ay
    n = math.hypot(dx, dy)
    ds = [math.hypot(x - ax, y - ay) if n == 0 else abs(dy * (x - ax) - dx * (y - ay)) / n for _, x, y in resampled]
    return math.sqrt(sum(d * d for d in ds) / len(ds))


def mouse_signals(events: list[dict]) -> tuple[int, float, float] | None:
    """(hareket sayısı, yol hatası medyanı px, hız CV medyanı); fare testi değilse None."""
    kinds = {e["eventType"] for e in events}
    if not kinds & {"TARGET_HIT", "SLIDER_GRAB", "TRACE_START"}:
        return None
    w, h = _arena_size(events)
    moves: list[list] = []
    trace = "TRACE_START" in kinds
    current: list | None = None
    for e in events:
        kind = e["eventType"]
        if kind in ("POINTER_MOVE", "POINTER_DOWN", "POINTER_UP"):
            x, y = (float(v) for v in e["value"].split(","))
            if current is not None:
                current.append((e["timestamp"], x * w, y * h))
        if kind == "TARGET_HIT":
            if current is not None:
                moves.append(current)
            current = [current[-1]] if current else []
        elif kind in ("SLIDER_GRAB", "TRACE_START"):
            current = []
        elif kind in ("SLIDER_RELEASE", "TRACE_END", "TRACE_RELEASE") and current is not None:
            moves.append(current)
            current = None
    errors, cvs = [], []
    for points in moves:
        resampled = _resample(points)
        if trace:
            per = 500 // RESAMPLE_MS
            for i in range(0, len(resampled) - per + 1, per):
                window = resampled[i:i + per]
                if _length(window) < 50:
                    continue
                errors.append(math.sqrt(sum(distance_to_path((x, y)) ** 2 for _, x, y in window) / len(window)))
                cvs.append(_moving_cv(window))
        elif _length(points) >= 50:
            errors.append(_chord_rms(resampled))
            cvs.append(_moving_cv(resampled))
    if not errors:
        return 0, 0.0, 0.0
    return len(errors), statistics.median(errors), statistics.median(cvs)


def bot_like_mouse(events: list[dict]) -> bool:
    signals = mouse_signals(events)
    if signals is None:
        return False
    n, error, cv = signals
    return n >= BOT_MOUSE_MIN_MOVES and error < BOT_MOUSE_PATH_PX and cv < BOT_MOUSE_CV


# Segment adı → üretici. Yeni testler buraya eklenir; imza aynı kalır:
# (typist, credentials, başlangıç zamanı ms, segment içeriği) → olay listesi
SEGMENT_GENERATORS: dict[str, Callable[[Typist, Credentials, float, str | None], list[dict]]] = {
    "LOGIN": login_events,
    "PARAGRAPH": paragraph_events,
    "MOUSE_TARGET": target_events,
    "MOUSE_SLIDER": slider_events,
    "MOUSE_TRACE": trace_events,
    "DIGIT_CODE": code_events,
    "STROOP": stroop_events,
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
    if bot_like_mouse(events):
        raise AssertionError(f"üretilen oturum BOT_MOUSE kuralını tetikliyor: {mouse_signals(events)}")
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
        self._local = threading.local()   # iş parçacığı başına bir requests oturumu
        try:
            import requests  # type: ignore  # noqa: F401
            self._requests = True
        except ImportError:
            self._requests = False

    @property
    def _session(self):
        if not self._requests:
            return None
        if not hasattr(self._local, "session"):
            import requests  # type: ignore
            self._local.session = requests.Session()
        return self._local.session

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
    """Bir oturum: giriş, LOGIN olayları, segment kapanışı, (varsa) testler, bitiş. Sentetik kişiler Stroop'u
    atlamaz (skipStroop false). Bir segmentin olayları tek istekte gider (en çok MAX_BATCH)."""
    login = api.post("/api/v1/auth/login", {
        "username": creds.username, "password": creds.password, "actorCode": actor_code,
        "consentGiven": True, "mode": "COLLECTION", "skipStroop": False})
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


@dataclass(frozen=True)
class SessionJob:
    item: SessionPlan
    typist: Typist


def session_jobs(plan: list[SessionPlan], personas: list[Persona], session_rngs: random.Random) -> list[SessionJob]:
    """Her oturumun rastgele dizisi ve sapması, plan sırasıyla ve çalıştırmadan ÖNCE çekilir: oturumlar paralel
    ya da başka sırayla çalışsa da aynı tohum aynı olay dizilerini verir."""
    jobs = []
    for item in plan:
        typist = Typist(
            persona=personas[item.actor],
            rng=random.Random(session_rngs.random()),
            drift=session_rngs.uniform(0.94, 1.06),
            unfamiliar=session_rngs.uniform(1.1, 1.4) if item.kind == "attack" else 1.0)
        jobs.append(SessionJob(item, typist))
    return jobs


def job_waves(jobs: list[SessionJob]) -> list[list[list[SessionJob]]]:
    """Paralel çalıştırma planı: önce kullanıcıların kendi oturumları (kullanıcı başına bir sıra; sıranın içi
    plan sırasıyla, profil oturumları önce), sonra saldırılar (her biri ayrı; hedeflerin profili artık var).
    Dalgalar sırayla, bir dalganın sıraları birbirine paralel çalışır."""
    own: dict[int, list[SessionJob]] = {}
    attacks = []
    for job in jobs:
        if job.item.kind == "attack":
            attacks.append([job])
        else:
            own.setdefault(job.item.account, []).append(job)
    return [list(own.values()), attacks]


def run_jobs(api: Api, jobs: list[SessionJob], creds: list[Credentials], codes: list[str], workers: int) -> int:
    """Oturumları workers kadar paralel çalıştırır (job_waves). Bir oturum hata verirse yeni oturum başlamaz,
    hata yeniden fırlatılır. Biten oturum sayısını döner."""
    lock = threading.Lock()
    stop = threading.Event()
    done = 0

    def run_queue(queue: list[SessionJob]) -> None:
        nonlocal done
        for job in queue:
            if stop.is_set():
                return
            # Olay zamanları gerçek saatten başlar (bir kullanıcının oturumları sırayla, üst üste binmez)
            run_session(api, job.typist, creds[job.item.account], codes[job.item.actor], time.time() * 1000)
            with lock:
                done += 1
                if done % 20 == 0 or done == len(jobs):
                    print(f"  {done}/{len(jobs)} oturum", flush=True)

    for wave in job_waves(jobs):
        with ThreadPoolExecutor(max_workers=max(1, workers)) as pool:
            futures = [pool.submit(run_queue, queue) for queue in wave]
            finished, _ = wait(futures, return_when=FIRST_EXCEPTION)
            failed = next((f for f in finished if f.exception() is not None), None)
            if failed is not None:
                stop.set()
                wait(futures)
                raise failed.exception()
    return done


def english_users(users: int, english: int, seed: int) -> set[int]:
    """İngilizce hesap açacak kullanıcıların sırası. Ayrı bir diziden: diğer rastgele seçimler değişmez."""
    return set(random.Random(f"{seed}:language").sample(range(users), english))


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--users", type=int, default=20, help="sanal kullanıcı sayısı (2–999)")
    p.add_argument("--attacks", type=int, default=20, help="saldırı oturumu sayısı")
    p.add_argument("--seed", type=int, default=42, help="kişilikler, plan ve zamanlamalar için tohum")
    p.add_argument("--api", default=DEFAULT_API, help="backend adresi")
    p.add_argument("--admin-token", default=envfile.get("NEURALBANK_ADMIN_TOKEN", DEFAULT_ADMIN_TOKEN),
                   help="X-Admin-Token (varsayılan: NEURALBANK_ADMIN_TOKEN, ortamdan ya da .env'den; "
                        "yoksa uygulamanın varsayılanı)")
    p.add_argument("--workers", type=int, default=4,
                   help="aynı anda çalışan oturum sayısı (varsayılan 4; 1 = sırayla). Kullanıcıların kendi oturumları "
                        "sırayla, farklı kullanıcılar paralel; saldırılar profiller kurulduktan sonra")
    p.add_argument("--english", type=int, default=0,
                   help="İngilizce hesap açacak kullanıcı sayısı (varsayılan 0; kalanlar Türkçe)")
    p.add_argument("--dry-run", action="store_true", help="API'ye gitmeden planı ve bir örnek oturumu göster")
    args = p.parse_args(argv)
    if not 2 <= args.users <= 999:
        p.error("--users 2 ile 999 arasında olmalı")
    if args.attacks < 0:
        p.error("--attacks negatif olamaz")
    if not 1 <= args.workers <= 32:
        p.error("--workers 1 ile 32 arasında olmalı")
    if not 0 <= args.english <= args.users:
        p.error("--english 0 ile --users arasında olmalı")

    rng = random.Random(args.seed)
    # Paragraf ve fare alışkanlıkları ayrı dizilerden: LOGIN olaylarının rastgele dizisi değişmesin
    personas = [replace(Persona.sample(rng),
                        paragraph=ParagraphHabits.sample(random.Random(f"{args.seed}:paragraph:{i}")),
                        mouse=MouseHabits.sample(random.Random(f"{args.seed}:mouse:{i}")),
                        code=CodeHabits.sample(random.Random(f"{args.seed}:code:{i}")),
                        stroop=StroopHabits.sample(random.Random(f"{args.seed}:stroop:{i}")))
                for i in range(args.users)]
    codes = [participant_code(i, args.users) for i in range(args.users)]
    structures = [make_password(rng) for _ in range(args.users)]
    english = english_users(args.users, args.english, args.seed)
    creds = [Credentials(code, pw, far, "en" if i in english else "tr")
             for i, (code, (pw, far)) in enumerate(zip(codes, structures))]
    assert all(valid_password(c.password) for c in creds)
    plan = build_plan(args.users, args.attacks, rng)
    print(f"{args.users} kullanıcı ({codes[0]}–{codes[-1]}), {len(plan)} oturum: "
          f"{args.users * PROFILE_SESSIONS} profil, {args.users * VERIFY_SESSIONS} doğrulama, {args.attacks} saldırı. "
          f"Tohum {args.seed}." + (f" İngilizce hesap: {len(english)}." if english else ""))

    if args.dry_run:
        sample = login_events(Typist(personas[0], random.Random(args.seed)), creds[0], 0)
        check_human(sample)
        flights = field_flights(sample)
        print(f"Örnek LOGIN ({codes[0]}): {len(sample)} olay, şifre geçişleri ort. "
              f"{sum(flights['password']) / len(flights['password']):.0f} ms")
        for name in ("MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE"):
            events = SEGMENT_GENERATORS[name](Typist(personas[0], random.Random(args.seed)), creds[0], 0)
            check_human(events)
            moves, error, cv = mouse_signals(events)
            print(f"Örnek {name}: {len(events)} olay, {(events[-1]['timestamp'] - events[0]['timestamp']) / 1000:.1f} sn, "
                  f"yol hatası {error:.1f} px, hız CV {cv:.2f} ({personas[0].mouse.device})")
        # Kodlar normalde segment açılış cevabından gelir; burada V13'teki dört kod
        events = code_events(Typist(personas[0], random.Random(args.seed)), creds[0], 0,
                             "909235 018335 486254 126774")
        check_human(events)
        print(f"Örnek DIGIT_CODE: {len(events)} olay, {(events[-1]['timestamp'] - events[0]['timestamp']) / 1000:.1f} sn")
        events = stroop_events(Typist(personas[0], random.Random(args.seed)), creds[0], 0)
        check_human(events)
        answers = [e for e in events if e["eventType"] == "STROOP_RESPONSE"]
        print(f"Örnek STROOP: {len(events)} olay, {len(answers)} cevap, "
              f"{sum(e['value'].endswith(':0') for e in answers)} yanlış")
        print("API'ye bir şey gönderilmedi.")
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
                                               "consentGiven": True, "synthetic": True,
                                               "language": c.language}, admin=True)
        except ApiError as e:
            if e.code == "USERNAME_TAKEN":
                raise SystemExit(f"{code} zaten var. Önce eski sentetik veriyi silin: "
                                 "python3 analysis/synthetic/clear.py")
            if e.code == "SYNTHETIC_FORBIDDEN":
                raise SystemExit("Admin token geçersiz: --admin-token ya da NEURALBANK_ADMIN_TOKEN verin.")
            raise

    jobs = session_jobs(plan, personas, random.Random(rng.random()))
    started = time.time()
    done = run_jobs(api, jobs, creds, codes, args.workers)

    # COLLECTION'da sunucu kararı yalnızca kaydeder (cevapta hep ALLOW): sonuçlar panelde ve admin'de
    print(f"Bitti: {done} oturum, {time.time() - started:.0f} sn ({args.workers} paralel).")
    print("Panel: http://localhost:5173/#istatistik · Admin: http://localhost:5173/admin (Veri: Sentetik)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
