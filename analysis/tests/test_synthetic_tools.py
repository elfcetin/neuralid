"""analysis/synthetic/generate.py ve clear.py: API'ye ve veritabanına gitmeden.

Modüller dosya yolundan yüklenir: analysis/synthetic.py (sahte vektör verisi) ile ad çakışmasın.
"""
import importlib.util
import dataclasses
import math
import random
import statistics
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1] / "synthetic"


def load(name):
    spec = importlib.util.spec_from_file_location(f"synthetic_tools_{name}", ROOT / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module          # dataclass'lar modülü sys.modules'ta arar
    spec.loader.exec_module(module)
    return module


gen = load("generate")
clear = load("clear")

CATEGORY_VALUES = {"LETTER", "DIGIT", "MODIFIER", "NAVIGATION", "ENTER", "DELETION", None}


def session(seed, persona_seed=1, password=None, far=None):
    persona = gen.Persona.sample(random.Random(persona_seed))
    if password is None:
        password, far = gen.make_password(random.Random(persona_seed))
    creds = gen.Credentials("SYN01", password, far)
    return gen.login_events(gen.Typist(persona, random.Random(seed)), creds, 1_700_000_000_000), creds


def test_personas_are_in_human_ranges():
    for seed in range(200):
        p = gen.Persona.sample(random.Random(seed))
        assert 80 <= p.hold_mean <= 130
        assert 110 <= p.flight_mean <= 280
        assert 0.3 <= p.flight_std / p.flight_mean <= 0.55   # insan değişkenliği; bot eşiği 0.08
        assert p.caps_style in {"shift", "capslock", "lower"}


def test_passwords_follow_the_rule_and_never_leak():
    for seed in range(100):
        password, far = gen.make_password(random.Random(seed))
        assert gen.valid_password(password)
        assert len(far) == len(password)
    events, creds = session(seed=3)
    assert creds.password not in repr(creds)
    # Hassas alanlarda yalnızca kategori: şifrenin karakterleri olaylarda yok
    assert {e["value"] for e in events if e["eventType"] in ("KEYSTROKE", "KEY_UP")} <= CATEGORY_VALUES


def test_same_seed_same_events_even_with_a_different_password():
    rng_a, rng_b = random.Random(9), random.Random(9)
    (pw_a, far_a), (pw_b, far_b) = gen.make_password(rng_a), gen.make_password(rng_b)
    assert far_a == far_b                                    # yapı tohumdan
    a, _ = session(seed=5, password=pw_a, far=far_a)
    b, _ = session(seed=5, password=pw_b, far=far_b)
    assert a == b
    assert session(seed=6, password=pw_a, far=far_a)[0] != a


def test_login_events_look_like_the_browser():
    events, _ = session(seed=11)
    assert events[0] == {**events[0], "eventType": "FOCUS", "value": "username"}
    assert [e["sequenceNo"] for e in events] == list(range(len(events)))
    assert all(a["timestamp"] <= b["timestamp"] for a, b in zip(events, events[1:]))
    focuses = [e["value"] for e in events if e["eventType"] == "FOCUS"]
    assert focuses == ["username", "password"]
    # Her basışın bir bırakışı var (kategori başına)
    for value in CATEGORY_VALUES - {None, "DELETION"}:
        downs = sum(e["eventType"] == "KEYSTROKE" and e["value"] == value for e in events)
        ups = sum(e["eventType"] == "KEY_UP" and e["value"] == value for e in events)
        assert downs == ups, value
    deletions = sum(e["eventType"] == "DELETION" for e in events)
    assert deletions == sum(e["eventType"] == "KEY_UP" and e["value"] == "DELETION" for e in events)


def test_generated_sessions_never_trip_bot_or_hesitation_rules():
    flight_means = []
    for persona_seed in range(40):
        for seed in range(10):
            events, _ = session(seed=seed, persona_seed=persona_seed)
            gen.check_human(events)
            flights = gen.field_flights(events)["password"]
            assert len(flights) >= gen.BOT_MIN_FLIGHTS
            flight_means.append(statistics.mean(flights))
    assert 100 <= statistics.median(flight_means) <= 350


def test_bot_check_catches_machine_typing():
    events = [{"eventType": "FOCUS", "value": "password", "timestamp": 0}]
    t = 10
    for _ in range(12):
        events += [{"eventType": "KEYSTROKE", "value": "LETTER", "timestamp": t},
                   {"eventType": "KEY_UP", "value": "LETTER", "timestamp": t + 5}]
        t += 15
    assert gen.bot_like_fields(events) == ["password"]
    with pytest.raises(AssertionError):
        gen.check_human(events)


def test_plan_profiles_first_then_attacks_on_other_accounts():
    plan = gen.build_plan(6, 15, random.Random(1))
    assert len(plan) == 6 * (gen.PROFILE_SESSIONS + gen.VERIFY_SESSIONS) + 15
    attacks = [s for s in plan if s.kind == "attack"]
    assert len(attacks) == 15 and all(s.actor != s.account for s in attacks)
    assert all(s.kind == "attack" for s in plan[-15:])
    assert all(s.actor == s.account for s in plan if s.kind != "attack")
    assert [gen.participant_code(i, 20) for i in (0, 9, 19)] == ["SYN01", "SYN10", "SYN20"]
    assert gen.participant_code(0, 120) == "SYN001"


class FakeApi:
    """Kayıt denemesine verilen cevabı taklit eder (ön kontrol)."""

    def __init__(self, status, code):
        self.status, self.code, self.calls = status, code, []

    def post(self, path, body=None, admin=False):
        self.calls.append((path, body, admin))
        if self.status >= 400:
            raise gen.ApiError(self.status, {"code": self.code}, path)
        return {}


def test_preflight_accepts_only_a_server_that_knows_synthetic_participants():
    current = FakeApi(403, "SYNTHETIC_FORBIDDEN")
    gen.ensure_synthetic_support(current)
    (path, body, admin), = current.calls
    # Deneme isteği token'sız ve geçersiz şifreli: hiçbir sunucuda satır oluşturmaz
    assert path == "/api/v1/auth/register" and body["synthetic"] is True and not admin
    assert not gen.valid_password(body["password"])

    # Eski backend alanı tanımaz, şifreyi reddeder: üreteç durur (yoksa SYN'ler gerçek sayılırdı)
    with pytest.raises(SystemExit, match="desteklemiyor"):
        gen.ensure_synthetic_support(FakeApi(400, "VALIDATION"))
    with pytest.raises(SystemExit, match="Beklenmeyen"):
        gen.ensure_synthetic_support(FakeApi(201, None))


def test_unknown_test_segment_has_no_generator():
    assert set(gen.SEGMENT_GENERATORS) == {"LOGIN", "PARAGRAPH", "MOUSE_TARGET", "MOUSE_SLIDER", "MOUSE_TRACE",
                                           "DIGIT_CODE", "STROOP"}


# Paragrafın sunucudaki kopyası (V9 migration'ı, task.content)
REPO = Path(__file__).resolve().parents[2]
# Etkin paragraf metni (V10 eski metnin task'ını pasifleştirip yenisini ekler)
PARAGRAPH_MIGRATION = REPO / "backend/src/main/resources/db/migration/V10__paragraph_text.sql"
PARAGRAPH = PARAGRAPH_MIGRATION.read_text(encoding="utf-8").split("'PARAGRAPH', 1,")[1].split("'")[1]


def paragraph_session(seed, persona_seed=1, habits=None):
    persona = dataclasses.replace(gen.Persona.sample(random.Random(persona_seed)), paragraph=habits)
    creds = gen.Credentials("SYN01", "x", ())
    return gen.paragraph_events(gen.Typist(persona, random.Random(seed)), creds, 1_700_000_000_000, PARAGRAPH), persona


def retyped(events):
    """Alandaki ham tuşlardan yazılan metin (Backspace son karakteri siler)."""
    text = []
    for e in events:
        if e["eventType"] == "DELETION":
            text.pop()
        elif e["eventType"] == "KEYSTROKE" and len(e["value"]) == 1:
            text.append(e["value"])
    return "".join(text)


def test_paragraph_events_type_the_paragraph_with_raw_keys():
    assert PARAGRAPH.startswith("sisli bir kış akşamı") and len(PARAGRAPH) > 300
    for persona_seed in range(30):
        habits = gen.ParagraphHabits.sample(random.Random(persona_seed))
        events, persona = paragraph_session(seed=persona_seed, persona_seed=persona_seed, habits=habits)
        assert [e["value"] for e in events if e["eventType"] == "FOCUS"] == ["paragraph"]
        # Küçük harf alışkanlığı olan kişi büyük harfleri küçük yazar (metinde büyük harf yok)
        expected = PARAGRAPH if persona.caps_style != "lower" else "".join(gen.tr_lower(c) for c in PARAGRAPH)
        typed = retyped(events)
        # Düzeltilmeyen yanlışlar kalabilir: aynı uzunluk, farklar yalnızca komşu tuşta ve az
        assert len(typed) == len(expected)
        wrong = [(w, t) for w, t in zip(expected, typed) if w != t]
        assert all(t in gen.neighbor_keys(w) for w, t in wrong)
        assert len(wrong) <= 0.05 * len(expected)
        assert [e["sequenceNo"] for e in events] == list(range(len(events)))
        assert all(e["timestamp"] <= f["timestamp"] for e, f in zip(events, events[1:]))
        gen.check_human(events)


# İngilizce paragraf (V14, İngilizce hesaplara verilen görev)
V14 = REPO / "backend/src/main/resources/db/migration/V14__english_content.sql"
PARAGRAPH_EN = V14.read_text(encoding="utf-8").split("'PARAGRAPH', 1,")[1].split("'")[1]


def test_english_paragraph_is_typed_on_us_layout_with_key_codes():
    assert PARAGRAPH_EN.startswith("a misty winter evening") and len(PARAGRAPH_EN) > 300
    board = gen.BOARDS["en"]
    for persona_seed in range(30):
        habits = gen.ParagraphHabits.sample(random.Random(persona_seed))
        persona = dataclasses.replace(gen.Persona.sample(random.Random(persona_seed)), paragraph=habits)
        creds = gen.Credentials("SYN01", "x", (), "en")
        events = gen.paragraph_events(gen.Typist(persona, random.Random(persona_seed)), creds, 1_700_000_000_000,
                                      PARAGRAPH_EN)
        typed = retyped(events)
        assert len(typed) == len(PARAGRAPH_EN)
        wrong = [(w, t) for w, t in zip(PARAGRAPH_EN, typed) if w != t]
        # Yanlış basılan tuş ABD Q'da komşu; Türkçe harf hiç yok
        assert all(t in gen.neighbor_keys(w, board) for w, t in wrong)
        assert not set(typed) & set("çğıöşüÇĞİÖŞÜ")
        # Tarayıcı gibi: her tuş olayında fiziksel tuş kodu
        keys = [e for e in events if e["eventType"] in ("KEYSTROKE", "KEY_UP", "DELETION")]
        assert all(e.get("code") for e in keys), [e for e in keys if not e.get("code")][:3]
        assert all(e["code"] == "Key" + e["value"].upper() for e in keys
                   if e["eventType"] == "KEYSTROKE" and len(e["value"]) == 1 and e["value"].isalpha())
        assert {e["code"] for e in keys if e["value"] == " "} == {"Space"}
        gen.check_human(events)


def test_english_keyboard_matches_backend_physical_keyboard():
    """ABD Q geometrisi backend PhysicalKeyboard / en_keyboard.py ile aynı: k-i yakın, a-p uzak, ' sağ serçede."""
    board = gen.BOARDS["en"]
    assert board.distance("k", "i") <= 1.5
    assert board.distance("a", "p") >= 5.0
    assert board.keys["'"].hand == board.keys["p"].hand
    assert board.lower("I") == "i"  # Türkçe kuralı (I → ı) İngilizcede uygulanmaz


def test_turkish_paragraph_has_no_key_codes_and_is_unchanged_by_language_field():
    events, _ = paragraph_session(seed=3)
    assert not any("code" in e for e in events)
    persona = gen.Persona.sample(random.Random(1))
    creds_tr = gen.Credentials("SYN01", "x", (), "tr")
    again = gen.paragraph_events(gen.Typist(persona, random.Random(3)), creds_tr, 1_700_000_000_000, PARAGRAPH)
    assert again == events


def test_english_users_are_seeded_and_bounded():
    assert gen.english_users(20, 0, 42) == set()
    chosen = gen.english_users(20, 10, 42)
    assert len(chosen) == 10 and chosen <= set(range(20))
    assert gen.english_users(20, 10, 42) == chosen
    assert gen.english_users(20, 10, 7) != chosen


def test_keyboard_positions_follow_turkish_q():
    """Üretecin tuş konumları backend TurkishQKeyboard / digraphs.py ile aynı: ı ve i ayrı tuş, virgül orta satırda."""
    assert gen.KEY_POS["ı"] == (7.5, 1.0) and gen.KEY_POS["i"] == (10.75, 2.0)
    assert gen.KEY_POS[","] == (11.75, 2.0) and gen.KEY_POS["."] == (10.25, 3.0)
    assert gen.KEY_POS["ş"] == (9.75, 2.0) and gen.KEY_POS["ç"] == (9.25, 3.0) and gen.KEY_POS["ö"] == (8.25, 3.0)
    assert gen.KEY_POS["ğ"] == (10.5, 1.0) and gen.KEY_POS["ü"] == (11.5, 1.0)
    java = (REPO / "backend/src/main/java/neuralid/backend/service/extraction/TurkishQKeyboard.java").read_text(encoding="utf-8")
    for row in ("qwertyuıopğü", "asdfghjklşi,", "<zxcvbnmöç."):
        assert f'"{row}"' in java
    assert "ı" not in gen.neighbor_keys("i") and "o" in gen.neighbor_keys("ı")


def paragraph_timing(habits, seeds=range(8)):
    """Aynı kişinin (persona 1) paragraf oturumlarında uzak/yakın geçiş, Türkçe/diğer geçiş ortalaması (ms)."""
    far, near, turkish, other = [], [], [], []
    for seed in seeds:
        events, _ = paragraph_session(seed=seed, habits=habits)
        keys = [e for e in events if e["eventType"] in ("KEYSTROKE", "DELETION")]
        for a, b in zip(keys, keys[1:]):
            if a["eventType"] != "KEYSTROKE" or b["eventType"] != "KEYSTROKE":
                continue
            x, y = a["value"], b["value"]
            if not (x.isalpha() and y.isalpha() and x in gen.tq.KEYS and y in gen.tq.KEYS) or x == y:
                continue
            gap = b["timestamp"] - a["timestamp"]
            d = gen.tq.distance(x, y)
            (far if d >= gen.tq.FAR_MIN else near if d <= gen.tq.NEAR_MAX else []).append(gap)
            (turkish if y in gen.tq.TURKISH else other).append(gap)
    mean = lambda v: sum(v) / len(v)  # noqa: E731
    return mean(far), mean(near), mean(turkish), mean(other)


def test_paragraph_habits_shape_distance_turkish_and_errors():
    base = gen.ParagraphHabits.neutral()
    slow_far = dataclasses.replace(base, distance_ms=20, alternation_ms=0)
    flat = dataclasses.replace(base, distance_ms=0, alternation_ms=0, same_finger_ms=0, turkish_ms=0)
    f_far, f_near, *_ = paragraph_timing(slow_far)
    n_far, n_near, n_tr, n_other = paragraph_timing(flat)
    assert f_far - f_near > n_far - n_near + 50           # kişiye özgü uzaklık etkisi
    _, _, t_tr, t_other = paragraph_timing(dataclasses.replace(flat, turkish_ms=80))
    assert t_tr - t_other > n_tr - n_other + 40           # Türkçe harf yavaşlığı

    # Hata alışkanlığı: hiç yanlış yok / hep düzeltir / hiç düzeltmez
    def errors(habits):
        events, _ = paragraph_session(seed=5, habits=habits)
        typed = retyped(events)
        deletions = sum(e["eventType"] == "DELETION" for e in events)
        return deletions, sum(a != b for a, b in zip(typed, PARAGRAPH))
    assert errors(dataclasses.replace(base, error_prob=0.0)) == (0, 0)
    fixed = errors(dataclasses.replace(base, error_prob=0.08, correct_share=1.0))
    left = errors(dataclasses.replace(base, error_prob=0.08, correct_share=0.0))
    assert fixed[0] > 5 and fixed[1] == 0
    assert left[0] == 0 and left[1] > 5


def test_paragraph_habits_do_not_change_login_events():
    """Paragraf alışkanlıkları ayrı rastgele diziden: kişinin diğer alanları ve LOGIN olayları aynı kalır."""
    rng_a, rng_b = random.Random(7), random.Random(7)
    a = gen.Persona.sample(rng_a)
    b = dataclasses.replace(gen.Persona.sample(rng_b), paragraph=gen.ParagraphHabits.sample(random.Random("7:paragraph:0")))
    assert dataclasses.replace(b, paragraph=None) == a
    assert rng_a.random() == rng_b.random()


def test_paragraph_events_are_reproducible_and_need_the_text():
    assert paragraph_session(seed=3)[0] == paragraph_session(seed=3)[0]
    with pytest.raises(SystemExit, match="içeriği"):
        gen.paragraph_events(gen.Typist(gen.Persona.sample(random.Random(1)), random.Random(1)),
                             gen.Credentials("SYN01", "x", ()), 0, None)


# --------------------------------------------------------------------------- clear.py

FK_TABLES = {"interaction_event", "behavior_vector", "session_verification", "risk_assessment", "step_up_challenge",
             "task_session", "bank_session", "participant_profile", "bank_account", "participant"}


def test_clear_covers_every_table_children_first():
    order = [t for t, _ in clear.TABLES]
    assert set(order) == FK_TABLES
    before = {"task_session": ["interaction_event", "behavior_vector", "session_verification", "risk_assessment"],
              "bank_session": ["task_session", "risk_assessment", "step_up_challenge"],
              "participant": ["bank_account", "participant_profile", "task_session", "session_verification", "bank_session"]}
    for parent, children in before.items():
        assert all(order.index(c) < order.index(parent) for c in children), parent
    # Her koşul sentetik kapsama dayanır: kapsamsız (tüm tabloyu silen) koşul yok
    assert all("syn_" in where for _, where in clear.TABLES)


def test_clear_delete_is_one_checked_transaction():
    tables = {t: i for i, (t, _) in enumerate(clear.TABLES)}
    real = {name: 7 for name, _ in clear.REAL_COUNTS}
    sql = clear.delete_sql(tables, real)
    assert sql.startswith("BEGIN;") and sql.rstrip().endswith("COMMIT;")
    assert sql.index("RAISE EXCEPTION 'sayı değişti") < sql.index("DELETE FROM")
    assert "gerçek veri değişecekti" in sql
    assert "WHERE synthetic" in sql
    line = "|".join(str(i) for i in range(len(clear.TABLES) + len(clear.REAL_COUNTS)))
    counts, real_counts = clear.parse_counts(line)
    assert counts["interaction_event"] == 0 and real_counts["participant"] == len(clear.TABLES)


# --------------------------------------------------------------------------- ortak veritabanı

NEON = "jdbc:postgresql://ep-fake-1.eu-central-1.aws.neon.tech/neondb?sslmode=require&currentSchema=public"
SHARED_FILE = {"DB_URL": NEON, "DB_USER": "neon_user", "DB_PASSWORD": "neon-secret"}


@pytest.fixture
def no_db_env(monkeypatch):
    for name in ("DB_URL", "DB_USER", "DB_PASSWORD", "NEURALBANK_ADMIN_TOKEN"):
        monkeypatch.delenv(name, raising=False)


def test_envfile_reads_values_and_environment_wins(tmp_path, monkeypatch, no_db_env):
    envfile = clear.envfile
    path = tmp_path / ".env"
    path.write_text("# yorum\n\nDB_USER=yerel\nDB_PASSWORD='tırnaklı'\nBOŞ=\n# DB_URL=jdbc:x\n", encoding="utf-8")
    values = envfile.read(path)
    assert values == {"DB_USER": "yerel", "DB_PASSWORD": "tırnaklı", "BOŞ": ""}
    assert envfile.get("DB_URL", file_values=values) is None          # yorum satırı sayılmaz
    assert envfile.get("BOŞ", "varsayılan", file_values=values) == "varsayılan"
    monkeypatch.setenv("DB_USER", "ortamdan")
    assert envfile.get("DB_USER", file_values=values) == "ortamdan"


def test_clear_target_follows_db_url(no_db_env):
    assert not clear.resolve_target(file_values={}).shared
    shared = clear.resolve_target(file_values=SHARED_FILE)
    assert shared.shared and shared.label == "ep-fake-1.eu-central-1.aws.neon.tech/neondb"
    # JDBC'ye özgü parametre atılır, sslmode kalır; kullanıcı ve şifre adreste değil
    assert shared.libpq_url == "postgresql://ep-fake-1.eu-central-1.aws.neon.tech/neondb?sslmode=require"
    assert not clear.resolve_target(local=True, file_values=SHARED_FILE).shared
    with pytest.raises(SystemExit):
        clear.resolve_target(shared=True, file_values={})
    with pytest.raises(SystemExit):
        clear.resolve_target(file_values={"DB_URL": NEON})              # kullanıcı/şifre yok


def test_clear_never_puts_shared_credentials_on_the_command_line(no_db_env):
    target = clear.resolve_target(file_values=SHARED_FILE)
    command = clear.psql_command(target)
    assert "neon-secret" not in " ".join(command) and "neon_user" not in " ".join(command)
    assert ["-e", "PGPASSWORD"] == command[command.index("PGPASSWORD") - 1:command.index("PGPASSWORD") + 1]
    assert target.credentials == {"PGUSER": "neon_user", "PGPASSWORD": "neon-secret"}
    assert "neon-secret" not in repr(target)


def fake_database(monkeypatch, target):
    line = "|".join(["3"] * (len(clear.TABLES) + len(clear.REAL_COUNTS)))
    executed = []

    def psql(sql):
        executed.append(sql)
        if sql.startswith(clear.MIXED_SQL):
            return "0"
        return "" if sql.startswith("BEGIN;") else line

    monkeypatch.setattr(clear, "psql", psql)
    monkeypatch.setattr(clear, "resolve_target", lambda **_: target)
    return executed


@pytest.mark.parametrize("answers, deleted", [(["evet"], False), (["ortak", "evet"], False), (["ORTAK", "evet"], True)])
def test_clear_on_the_shared_database_asks_for_an_extra_confirmation(monkeypatch, capsys, no_db_env, answers, deleted):
    target = clear.Target(shared=True, label="ep-fake/neondb", libpq_url="postgresql://ep-fake/neondb")
    executed = fake_database(monkeypatch, target)
    replies = iter(answers)
    monkeypatch.setattr("builtins.input", lambda prompt: next(replies))
    result = clear.main([])
    assert any(sql.startswith("BEGIN;") for sql in executed) == deleted
    assert result == (0 if deleted else 1)
    assert "ORTAK veritabanı: ep-fake/neondb" in capsys.readouterr().out


def test_clear_on_the_local_database_asks_only_once(monkeypatch, no_db_env):
    executed = fake_database(monkeypatch, clear.Target(shared=False, label="yerel"))
    monkeypatch.setattr("builtins.input", lambda prompt: "evet")
    assert clear.main([]) == 0
    assert any(sql.startswith("BEGIN;") for sql in executed)


# --------------------------------------------------------------------------- fare testleri

MOUSE_JS = REPO / "frontend/src/bank/tests/mouse/mouse.js"
MOUSE_GENERATORS = {"MOUSE_TARGET": "target_events", "MOUSE_SLIDER": "slider_events", "MOUSE_TRACE": "trace_events"}


def mouse_session(name, seed=1, persona_seed=1, habits="sample"):
    if habits == "sample":
        habits = gen.MouseHabits.sample(random.Random(f"{persona_seed}:mouse"))
    persona = dataclasses.replace(gen.Persona.sample(random.Random(persona_seed)), mouse=habits)
    typist = gen.Typist(persona, random.Random(seed))
    events = getattr(gen, MOUSE_GENERATORS[name])(typist, gen.Credentials("SYN01", "x", ()), 1_700_000_000_000)
    return events, persona


def px(event, size):
    x, y = (float(v) for v in event["value"].split(","))
    return x * size[0], y * size[1]


def of(events, kind):
    return [e for e in events if e["eventType"] == kind]


def test_mouse_layout_matches_the_frontend():
    """Hedefler, slider ve çizgi yolu herkes için aynı: üreteç mouse.js ile aynı düzeni kullanmalı."""
    import re
    js = MOUSE_JS.read_text(encoding="utf-8")
    targets = [tuple(int(v) for v in m) for m in re.findall(r"\{ x: (\d+), y: (\d+), d: (\d+) \}", js)]
    assert targets == gen.TARGETS
    assert [int(v) for v in re.search(r"SLIDER_TARGETS = Object.freeze\(\[([^\]]+)\]", js).group(1).split(",")] \
        == gen.SLIDER_TARGETS
    slider = dict(re.findall(r"(min|max|trackLeft|trackRight|y|thumb): (\d+)", js.split("export const SLIDER =")[1].split("confirm:")[0]))
    assert (int(slider["min"]), int(slider["max"]), int(slider["trackLeft"]), int(slider["trackRight"]),
            int(slider["y"]), int(slider["thumb"])) == (gen.SLIDER_MIN, gen.SLIDER_MAX, gen.SLIDER_LEFT,
                                                         gen.SLIDER_RIGHT, gen.SLIDER_Y, gen.SLIDER_THUMB)
    confirm = re.search(r"confirm: Object.freeze\(\{ x: (\d+), y: (\d+), width: (\d+), height: (\d+)", js).groups()
    assert tuple(int(v) for v in confirm) == gen.SLIDER_CONFIRM
    control = js.split("TRACE_CONTROL = Object.freeze([")[1].split("]\n")[0]
    assert [tuple(int(v) for v in m) for m in re.findall(r"\[(\d+), (\d+)\]", control)] == gen.TRACE_CONTROL
    for key, value in (("band", None), ("startRadius", gen.TRACE_START_RADIUS), ("onPath", gen.TRACE_ON_PATH),
                       ("offPath", gen.TRACE_OFF_PATH), ("lookAhead", gen.TRACE_LOOK_AHEAD),
                       ("samplesPerSegment", gen.TRACE_PER_SEGMENT)):
        if value is not None:
            assert int(re.search(rf"{key}: (\d+)", js).group(1)) == value, key
    assert len(gen.TRACE_PATH) == (len(gen.TRACE_CONTROL) - 1) * gen.TRACE_PER_SEGMENT + 1
    assert gen.TRACE_PATH[0] == (70, 400) and gen.TRACE_PATH[-1] == (730, 110)


def test_slider_value_rounds_like_javascript():
    assert gen.slider_value(gen.slider_x(39.5)) == 40   # Math.round: yarım yukarı (Python round 40'a değil 40'a)
    assert gen.slider_value(gen.slider_x(40.5)) == 41   # Python round(40.5) == 40 olurdu
    assert gen.slider_value(0) == 0 and gen.slider_value(9999) == 100


@pytest.mark.parametrize("name", sorted(MOUSE_GENERATORS))
def test_mouse_events_look_like_the_browser(name):
    size = gen.SLIDER_ARENA if name == "MOUSE_SLIDER" else gen.ARENA
    for persona_seed in range(25):
        events, persona = mouse_session(name, seed=persona_seed, persona_seed=persona_seed)
        assert events[0]["eventType"] == "MOUSE_DEVICE"
        device = dict(kv.split("=", 1) for kv in events[0]["value"].split(";"))
        assert device["choice"] == persona.mouse.device and device["arena"] == f"{size[0]}x{size[1]}"
        assert of(events, "POINTER_TYPE")[0]["value"] == "mouse"
        assert [e["sequenceNo"] for e in events] == list(range(len(events)))
        assert all(a["timestamp"] <= b["timestamp"] for a, b in zip(events, events[1:]))
        for e in events:
            if e["eventType"].startswith("POINTER_") and e["eventType"] != "POINTER_TYPE":
                x, y = (float(v) for v in e["value"].split(","))
                assert -0.1 <= x <= 1.1 and -0.1 <= y <= 1.1
                assert len(e["value"].split(",")[0].split(".")[1]) == 4
        gen.check_human(events)
        n, error, cv = gen.mouse_signals(events)
        assert n >= 3 and (error >= 1.0 or cv >= 0.1)
        assert 2_000 <= events[-1]["timestamp"] - events[0]["timestamp"] <= 60_000


def test_target_events_follow_the_test_rules():
    """Her isabet hedefin içine, her ıskalama dışına basılmış; hedefler sırayla, hepsi bir kez."""
    misses = 0
    for persona_seed in range(25):
        events, _ = mouse_session("MOUSE_TARGET", seed=persona_seed, persona_seed=persona_seed)
        n = len(gen.TARGETS)
        assert [e["value"] for e in of(events, "TARGET_SHOWN")] == [str(i) for i in range(n)]
        assert [e["value"] for e in of(events, "TARGET_HIT")] == [str(i) for i in range(n)]
        last_down = None
        for e in events:
            if e["eventType"] == "POINTER_DOWN":
                last_down = px(e, gen.ARENA)
            elif e["eventType"] in ("TARGET_HIT", "TARGET_MISS"):
                x, y, d = gen.TARGETS[int(e["value"])]
                inside = math.dist(last_down, (x, y)) <= d / 2
                assert inside == (e["eventType"] == "TARGET_HIT")
                misses += e["eventType"] == "TARGET_MISS"
        assert len(of(events, "POINTER_DOWN")) == len(of(events, "POINTER_UP"))
    assert 0 < misses < 25 * len(gen.TARGETS) * 0.2     # ıskalama olur ama az


def test_slider_events_follow_the_test_rules():
    """Bırakılan değer tarayıcıdaki gibi imleçten hesaplanır; "Tamam" son değeri ve hedefi yazar."""
    corrections = 0
    for persona_seed in range(25):
        events, persona = mouse_session("MOUSE_SLIDER", seed=persona_seed, persona_seed=persona_seed)
        assert [e["value"] for e in of(events, "SLIDER_TARGET")] == [f"{i}:{t}" for i, t in enumerate(gen.SLIDER_TARGETS)]
        value, offset, down, last = 0, None, None, {}
        for e in events:
            kind = e["eventType"]
            if kind == "SLIDER_TARGET":
                value = 0
            elif kind == "POINTER_DOWN":
                down = px(e, gen.SLIDER_ARENA)
            elif kind == "SLIDER_GRAB":
                assert math.dist(down, (gen.slider_x(value), gen.SLIDER_Y)) <= gen.SLIDER_THUMB / 2 + 6
                offset = down[0] - gen.slider_x(value)
            elif kind == "POINTER_UP" and offset is not None:
                value = gen.slider_value(px(e, gen.SLIDER_ARENA)[0] - offset)
                offset = None
            elif kind == "SLIDER_RELEASE":
                trial, released, target = (int(v) for v in e["value"].split(":"))
                assert released == value and target == gen.SLIDER_TARGETS[trial]
                corrections += trial in last
                last[trial] = released
            elif kind == "SLIDER_CONFIRM":
                trial, final, target = (int(v) for v in e["value"].split(":"))
                x, y, w, h = gen.SLIDER_CONFIRM
                assert x <= down[0] <= x + w and y <= down[1] <= y + h
                assert final == last[trial] == value
                assert abs(final - target) <= max(persona.mouse.slider_tolerance, 3)
        assert len(of(events, "SLIDER_CONFIRM")) == len(gen.SLIDER_TARGETS) == 3
    assert corrections > 0     # bazıları bırakıp yeniden tutar


def test_trace_events_follow_the_test_rules():
    """İlerleme ve uyarılar tarayıcının traceStep kuralıyla aynı: olaylardan yeniden hesaplanınca tutar."""
    kinds = set()
    for persona_seed in range(25):
        events, _ = mouse_session("MOUSE_TRACE", seed=persona_seed, persona_seed=persona_seed)
        progress, off, tracing = 0, False, False
        last_down = None
        for e in events:
            kind = e["eventType"]
            kinds.add(kind)
            if kind == "POINTER_DOWN":
                last_down = px(e, gen.ARENA)
            elif kind == "TRACE_START":
                anchor = gen.TRACE_PATH[progress]
                reach = gen.TRACE_START_RADIUS if progress == 0 else gen.TRACE_ON_PATH + 10
                assert math.dist(last_down, anchor) <= reach and int(e["value"]) == progress
                tracing = True
            elif kind == "POINTER_MOVE" and tracing:
                progress_before = progress
                progress, now_off = gen.trace_step(px(e, gen.ARENA), progress)
                if now_off != off:
                    off = now_off
                    expected = ("TRACE_OFF_PATH" if off else "TRACE_BACK", str(progress_before))
                    following = events[events.index(e) + 1]
                    assert (following["eventType"], following["value"]) == expected
            elif kind == "TRACE_RELEASE":
                assert int(e["value"]) == progress
                tracing, off = False, False
            elif kind == "TRACE_END":
                assert gen.trace_done(progress) and int(e["value"]) == progress
                tracing = False
        assert of(events, "TRACE_END")
    assert {"TRACE_OFF_PATH", "TRACE_BACK", "TRACE_RELEASE"} <= kinds    # 25 kişide hepsi görülür


def test_bot_check_catches_machine_mouse():
    """Dümdüz ve sabit hızlı hareketler (betik) BOT_MOUSE sayılır; check_human durdurur."""
    events = [{"eventType": "MOUSE_DEVICE", "value": "choice=mouse;arena=800x500", "timestamp": 0}]
    t = 10
    for (x0, y0, _), (x1, y1, _) in zip(gen.TARGETS, gen.TARGETS[1:]):
        for k in range(1, 31):
            f = k / 30
            events.append({"eventType": "POINTER_MOVE", "value": f"{(x0 + f * (x1 - x0)) / 800:.4f},"
                                                                f"{(y0 + f * (y1 - y0)) / 500:.4f}", "timestamp": t})
            t += 10
        events += [{"eventType": "POINTER_DOWN", "value": f"{x1 / 800:.4f},{y1 / 500:.4f}", "timestamp": t},
                   {"eventType": "TARGET_HIT", "value": "0", "timestamp": t}]
    assert gen.bot_like_mouse(events)
    with pytest.raises(AssertionError, match="BOT_MOUSE"):
        gen.check_human(events)


def test_mouse_habits_shape_the_movements():
    fast = dataclasses.replace(gen.MouseHabits.neutral(), fitts_a=80, fitts_b=90)
    slow = dataclasses.replace(gen.MouseHabits.neutral(), fitts_a=300, fitts_b=230)
    duration = lambda events: events[-1]["timestamp"] - events[0]["timestamp"]  # noqa: E731
    assert duration(mouse_session("MOUSE_TARGET", habits=slow)[0]) > duration(mouse_session("MOUSE_TARGET", habits=fast)[0])
    wobbly = dataclasses.replace(gen.MouseHabits.neutral(), trace_wobble_px=11, excursion_prob=0)
    steady = dataclasses.replace(gen.MouseHabits.neutral(), trace_wobble_px=2, excursion_prob=0)
    assert gen.mouse_signals(mouse_session("MOUSE_TRACE", habits=wobbly)[0])[1] > \
        gen.mouse_signals(mouse_session("MOUSE_TRACE", habits=steady)[0])[1]


def test_mouse_events_are_reproducible_and_keep_other_segments_unchanged():
    for name in MOUSE_GENERATORS:
        assert mouse_session(name, seed=3)[0] == mouse_session(name, seed=3)[0]
    # Fare alışkanlıkları ayrı rastgele diziden: kişinin diğer alanları ve LOGIN olayları aynı kalır
    rng_a, rng_b = random.Random(7), random.Random(7)
    a = gen.Persona.sample(rng_a)
    b = dataclasses.replace(gen.Persona.sample(rng_b), mouse=gen.MouseHabits.sample(random.Random("7:mouse:0")))
    assert dataclasses.replace(b, mouse=None) == a
    password, far = gen.make_password(random.Random(7))
    creds = gen.Credentials("SYN01", password, far)
    assert gen.login_events(gen.Typist(a, random.Random(1)), creds, 0) == gen.login_events(gen.Typist(b, random.Random(1)), creds, 0)


# --------------------------------------------------------------------------- kod girişi ve Stroop

V13 = REPO / "backend/src/main/resources/db/migration/V13__shorter_battery.sql"
STROOP_JS = REPO / "frontend/src/bank/tests/stroop/stroop.js"
CODES = V13.read_text(encoding="utf-8").split("'DIGIT_CODE', 1,")[1].split("'")[1]


def persona_with(seed=1, **habits):
    return dataclasses.replace(gen.Persona.sample(random.Random(seed)), **habits)


def code_session(seed=1, persona_seed=1, habits="sample", content=CODES):
    if habits == "sample":
        habits = gen.CodeHabits.sample(random.Random(f"{persona_seed}:code"))
    typist = gen.Typist(persona_with(persona_seed, code=habits), random.Random(seed))
    return gen.code_events(typist, gen.Credentials("SYN01", "x", ()), 1_700_000_000_000, content)


def stroop_session(seed=1, persona_seed=1, habits="sample"):
    if habits == "sample":
        habits = gen.StroopHabits.sample(random.Random(f"{persona_seed}:stroop"))
    typist = gen.Typist(persona_with(persona_seed, stroop=habits), random.Random(seed))
    return gen.stroop_events(typist, gen.Credentials("SYN01", "x", ()), 1_700_000_000_000), habits


def replay_codes(events, codes):
    """Sunucudaki Entry.replay: rakamlar 6'ya kadar eklenir, Backspace siler, Enter gönderir."""
    typed, index, attempts, done = "", 0, 0, []
    for e in events:
        if e["eventType"] == "DELETION":
            typed = typed[:-1]
        elif e["eventType"] == "KEYSTROKE" and e["value"] and e["value"].isdigit() and len(typed) < 6:
            typed += e["value"]
        elif e["eventType"] == "KEYSTROKE" and e["value"] == "Enter" and typed:
            if typed == codes[index]:
                done.append(True); index += 1; attempts = 0
            else:
                attempts += 1
                if attempts == gen.CODE_MAX_ATTEMPTS:
                    done.append(False); index += 1; attempts = 0
            typed = ""
    return done


def test_code_session_types_every_code_with_raw_keys_in_the_code_field():
    codes = CODES.split()
    assert len(codes) == 4
    for seed in range(20):
        events = code_session(seed=seed, persona_seed=seed)
        assert [e["value"] for e in of(events, "FOCUS")] == [gen.CODE_FIELD]
        assert len(replay_codes(events, codes)) == len(codes)          # her kod tamamlandı ya da geçildi
        values = {e["value"] for e in of(events, "KEYSTROKE")}
        assert values <= set(gen.DIGIT_ROW) | {"Enter"}
        assert [e["sequenceNo"] for e in events] == list(range(len(events)))
        gen.check_human(events)


def test_code_session_wrong_codes_are_retried():
    always_wrong = dataclasses.replace(gen.CodeHabits.neutral(), error_prob=0.5, correct_share=0.0)
    events = code_session(habits=always_wrong)
    enters = [e for e in of(events, "KEYSTROKE") if e["value"] == "Enter"]
    assert len(enters) > len(CODES.split())                          # yanlış kodlar yeniden yazıldı
    assert len(replay_codes(events, CODES.split())) == len(CODES.split())


def test_code_session_needs_the_codes_from_the_server():
    with pytest.raises(SystemExit, match="DIGIT_CODE"):
        code_session(content=None)


def test_code_digraphs_follow_the_persona_row_distance():
    """Uzak rakamlar arası geçiş, kişinin row_ms'iyle orantılı yavaşlar."""
    def far_minus_near(row_ms):
        habits = dataclasses.replace(gen.CodeHabits.neutral(), row_ms=row_ms, error_prob=0.0)
        diffs = []
        for seed in range(30):
            events = code_session(seed=seed, habits=habits)
            downs = [e for e in of(events, "KEYSTROKE") if e["value"].isdigit()]
            for a, b in zip(downs, downs[1:]):
                d = abs(gen.DIGIT_ROW.index(a["value"]) - gen.DIGIT_ROW.index(b["value"]))
                if d >= 4:
                    diffs.append(("far", b["timestamp"] - a["timestamp"]))
                elif d == 1:
                    diffs.append(("near", b["timestamp"] - a["timestamp"]))
        far = statistics.median(v for k, v in diffs if k == "far" and v < 1500)
        near = statistics.median(v for k, v in diffs if k == "near" and v < 1500)
        return far - near
    assert far_minus_near(30) > far_minus_near(5) + 40


def test_stroop_sequence_matches_the_frontend():
    import re
    js = STROOP_JS.read_text(encoding="utf-8")
    practice = re.search(r"PRACTICE = decode\('([^']+)'\)", js).group(1).split()
    trials = "".join(re.search(r"TRIALS = decode\(([^;]+)\);", js).group(1).split("'")[1::2]).split()
    assert practice == gen.STROOP_PRACTICE
    assert trials == gen.STROOP_TRIALS
    keys = dict(re.findall(r"(\w): Object.freeze\(\{ word: '[^']+', name: '[^']+', ink: '[^']+', key: '(Key\w)'", js))
    assert keys == gen.STROOP_KEYS
    for name in ("FIXATION_MS", "TIMEOUT_MS", "FEEDBACK_MS"):
        assert int(re.search(rf"{name} = (\d+)", js).group(1)) == getattr(gen, f"STROOP_{name}")


def stroop_trials(events):
    """Asıl denemeler: (uyumlu mu, tepki süresi ya da None, doğru mu)."""
    shown, out = {}, {}
    for e in events:
        parts = (e["value"] or "").split(":")
        if e["eventType"] == "STROOP_STIMULUS" and parts[0] == "T":
            shown[parts[1]] = (e["timestamp"], parts[2] == parts[3])
        elif e["eventType"] == "STROOP_RESPONSE" and parts[0] == "T":
            at, congruent = shown[parts[1]]
            out[parts[1]] = (congruent, e["timestamp"] - at, parts[3] == "1")
        elif e["eventType"] == "STROOP_TIMEOUT" and parts[0] == "T":
            out[parts[1]] = (shown[parts[1]][1], None, False)
    return out


def test_stroop_session_has_every_trial_in_the_backend_format():
    for seed in range(10):
        events, _ = stroop_session(seed=seed, persona_seed=seed)
        stimuli = [e["value"] for e in of(events, "STROOP_STIMULUS")]
        # Tarayıcı gibi alıştırma (P) gönderilmez: yalnızca 24 asıl deneme
        assert len(stimuli) == len(gen.STROOP_TRIALS) == 24
        assert stimuli[0] == "T:0:Y:Y"
        assert not any(str(e["value"]).startswith("P:") for e in events)
        assert len(stroop_trials(events)) == len(gen.STROOP_TRIALS)
        # Alıştırmanın süresi yine geçer: ilk asıl uyaran talimat + 8 alıştırmadan sonra
        assert events[0]["timestamp"] - 1_700_000_000_000 > 8 * (gen.STROOP_FIXATION_MS + gen.STROOP_FEEDBACK_MS)
        # Her cevabın hemen önünde o tuşun basışı, ardından bırakışı (sunucu tutma süresini böyle bulur)
        for i, e in enumerate(events):
            if e["eventType"] == "STROOP_RESPONSE":
                down = events[i - 1]
                assert down["eventType"] == "KEYSTROKE"
                assert down["value"] == gen.STROOP_KEYS[e["value"].split(":")[2]]
                assert any(u["eventType"] == "KEY_UP" and u["value"] == down["value"]
                           and u["timestamp"] >= down["timestamp"] for u in events[i:])
        assert {e["value"] for e in of(events, "KEYSTROKE")} <= set(gen.STROOP_KEYS.values())
        gen.check_human(events)


def test_stroop_interference_follows_the_persona():
    def effect(interference):
        habits = dataclasses.replace(gen.StroopHabits.neutral(), interference=interference)
        congruent, incongruent = [], []
        for seed in range(15):
            events, _ = stroop_session(seed=seed, habits=habits)
            for c, rt, ok in stroop_trials(events).values():
                if rt is not None and ok:
                    (congruent if c else incongruent).append(rt)
        return statistics.mean(incongruent) - statistics.mean(congruent)
    assert effect(150) > effect(20) + 80
    assert abs(effect(150) - 150) < 60


def test_stroop_personas_differ():
    a = gen.StroopHabits.sample(random.Random("1:stroop"))
    b = gen.StroopHabits.sample(random.Random("2:stroop"))
    assert a != b
    assert gen.StroopHabits.sample(random.Random("1:stroop")) == a


def test_code_events_carry_digit_row_key_codes():
    events = code_session()
    keys = [e for e in events if e["eventType"] in ("KEYSTROKE", "KEY_UP") and e["value"].isdigit()]
    assert keys and all(e["code"] == f"Digit{e['value']}" for e in keys)
    assert all(not e.get("code", "").startswith("Numpad") for e in events)
    assert all(e["code"] == "Enter" for e in events if e["eventType"] == "KEYSTROKE" and e["value"] == "Enter")


def test_parallel_plan_keeps_each_users_order_and_attacks_last():
    rng = random.Random(3)
    personas = [gen.Persona.sample(rng) for _ in range(4)]
    plan = gen.build_plan(4, 5, rng)
    jobs = gen.session_jobs(plan, personas, random.Random(9))
    own, attacks = gen.job_waves(jobs)
    assert len(own) == 4 and all(len(q) == gen.PROFILE_SESSIONS + gen.VERIFY_SESSIONS for q in own)
    for queue in own:
        assert len({j.item.account for j in queue}) == 1
        kinds = [j.item.kind for j in queue]
        assert kinds == ["profile"] * gen.PROFILE_SESSIONS + ["verify"] * gen.VERIFY_SESSIONS
    assert [q[0].item.kind for q in attacks] == ["attack"] * 5
    # Oturumların rastgele dizileri plan sırasıyla önceden çekilir: aynı tohum, aynı sapmalar
    again = gen.session_jobs(plan, personas, random.Random(9))
    assert [j.typist.drift for j in jobs] == [j.typist.drift for j in again]
    assert [j.typist.rng.random() for j in jobs] == [j.typist.rng.random() for j in again]
    assert all(j.typist.unfamiliar > 1 for q in attacks for j in q)


def test_run_jobs_runs_every_session_and_stops_on_error(monkeypatch):
    rng = random.Random(4)
    personas = [gen.Persona.sample(rng) for _ in range(3)]
    plan = gen.build_plan(3, 2, rng)
    jobs = gen.session_jobs(plan, personas, random.Random(1))
    creds = [gen.Credentials(gen.participant_code(i, 3), "x", ()) for i in range(3)]
    codes = [c.username for c in creds]
    calls = []
    monkeypatch.setattr(gen, "run_session", lambda api, typist, c, actor, start: calls.append((c.username, actor)))
    assert gen.run_jobs(None, jobs, creds, codes, workers=3) == len(plan)
    assert len(calls) == len(plan)
    # Saldırılar bütün kullanıcı oturumlarından sonra
    first_attack = next(i for i, (account, actor) in enumerate(calls) if account != actor)
    assert first_attack == 3 * (gen.PROFILE_SESSIONS + gen.VERIFY_SESSIONS)

    def boom(*_args):
        raise RuntimeError("sunucu hatası")
    monkeypatch.setattr(gen, "run_session", boom)
    import pytest
    with pytest.raises(RuntimeError):
        gen.run_jobs(None, jobs, creds, codes, workers=2)
