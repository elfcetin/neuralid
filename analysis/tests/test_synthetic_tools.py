"""analysis/synthetic/generate.py ve clear.py: API'ye ve veritabanına gitmeden.

Modüller dosya yolundan yüklenir: analysis/synthetic.py (sahte vektör verisi) ile ad çakışmasın.
"""
import importlib.util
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
    assert set(gen.SEGMENT_GENERATORS) == {"LOGIN", "PARAGRAPH"}


# Paragrafın sunucudaki kopyası (V9 migration'ı, task.content)
MIGRATION = Path(__file__).resolve().parents[2] / "backend/src/main/resources/db/migration/V9__paragraph_test.sql"
PARAGRAPH = MIGRATION.read_text(encoding="utf-8").split("'PARAGRAPH', 1,")[1].split("'")[1]


def paragraph_session(seed, persona_seed=1):
    persona = gen.Persona.sample(random.Random(persona_seed))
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
    assert PARAGRAPH.startswith("Sabah") and len(PARAGRAPH) > 300
    for persona_seed in range(30):
        events, persona = paragraph_session(seed=persona_seed, persona_seed=persona_seed)
        assert [e["value"] for e in events if e["eventType"] == "FOCUS"] == ["paragraph"]
        # Küçük harf alışkanlığı olan kişi büyük harfleri küçük yazar
        expected = PARAGRAPH if persona.caps_style != "lower" else "".join(gen.tr_lower(c) for c in PARAGRAPH)
        assert retyped(events) == expected
        assert [e["sequenceNo"] for e in events] == list(range(len(events)))
        assert all(e["timestamp"] <= f["timestamp"] for e, f in zip(events, events[1:]))
        gen.check_human(events)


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
