// @vitest-environment jsdom
// Uçtan uca: gerçek ekranlar ve gerçek API istemcisi, fetch düzeyinde sahte sunucuyla
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { installFakeServer } from './test/fakeServer.js';
import { codeOf, keyDown, keyUp, paste } from './test/domEvents.js';

const PASSWORD = 'wqx!83jk';
const NEW_PASSWORD = 'wqx!83jk-5r';

let root;

const $ = (id) => document.getElementById(id);
const pageText = () => document.body.textContent;

beforeEach(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  window.localStorage.removeItem('neuralid-participant-code');   // onam ekranı kodu hatırlar
});

afterEach(async () => {
  await act(async () => root.unmount());
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

// Örnek test bileşeni: bir alan ve "Tamam". Gerçek testler henüz yok; kayıt defteri (bank/tests.js) bunu
// verecek şekilde taklit edilir. Logger, App'in yüklediği modül örneği olsun diye fabrikada yüklenir.
function mockTests(names) {
  vi.doMock('./bank/tests.js', async () => {
    const { Logger } = await import('./logging/Logger');
    const { useEventCapture } = await import('./logging/useEventCapture');
    function SampleTest({ busy, onComplete }) {
      const ref = useEventCapture(Logger.getInstance());
      return (
        <div ref={ref} className="panel">
          <label htmlFor="answer">Cevap</label>
          <input id="answer" data-nid-field="answer" defaultValue="" />
          <button type="button" id="test-done" onClick={onComplete} disabled={busy}>Tamam</button>
        </div>
      );
    }
    // Fare testi gibi kendi kaydını tutan örnek: Logger'ı kullanmaz, kaydı onComplete'e verir
    function RecordingTest({ busy, onComplete }) {
      const events = [
        { eventType: 'MOUSE_DEVICE', timestamp: 1000.37, value: 'choice=trackpad;screen=1440x900;dpr=2' },
        ...Array.from({ length: 501 }, (_, i) => ({ eventType: 'POINTER_MOVE', timestamp: 1001.6 + i, value: '0.5000,0.5000' })),
      ];
      return (
        <button type="button" id="test-done" disabled={busy}
          onClick={() => onComplete({ task: 'MOUSE_TARGET', events })}>Tamam</button>
      );
    }
    const own = names.filter((n) => n.startsWith('MOUSE_'));
    return {
      TEST_COMPONENTS: Object.fromEntries(names.map((n) => [n, own.includes(n) ? RecordingTest : SampleTest])),
      RECORDS_OWN_EVENTS: new Set(own),
    };
  });
}

// Mod, modül yüklenirken adresten okunur; bu yüzden App her testte yeniden yüklenir
async function open(search = '', { tests = [] } = {}) {
  window.history.replaceState(null, '', `/${search}`);
  vi.resetModules();
  vi.doUnmock('./bank/tests.js');
  if (tests.length > 0) mockTests(tests);
  const { default: App } = await import('./App.jsx');
  document.body.innerHTML = '<div id="app"></div>';
  root = createRoot($('app'));
  await act(async () => root.render(<App />));
}

function setValue(el, value) {
  Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value').set.call(el, value); // input ya da textarea
  el.dispatchEvent(new Event('input', { bubbles: true }));
}

// Tarayıcıdaki gibi: odak, sonra her karakter için keydown → input → keyup
async function fill(id, text) {
  await act(async () => {
    const el = $(id);
    el.focus();
    for (const key of text) {
      keyDown(el, key, { code: codeOf(key) });
      setValue(el, el.value + key);
      keyUp(el, key, { code: codeOf(key) });
    }
  });
}

async function submit() {
  await act(async () => document.querySelector('form').requestSubmit());
}

async function waitFor(check) {
  await act(async () => { await vi.waitFor(() => { if (!check()) throw new Error('bekleniyor'); }); });
}

const button = (label) => [...document.querySelectorAll('button')].find((b) => b.textContent === label);

async function click(label) {
  await act(async () => button(label).click());
}

async function giveConsent(code) {
  await click('Başla');
  await act(async () => $('consent-kind-returning').click());
  await fill('actor-code', code);
  expect(pageText()).toContain('Bu çalışma Türkçe Q klavye gerektirir.');
  await act(async () => $('consent-checkbox').click());
  await submit();
}

async function logIn() {
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', PASSWORD);
  await submit();
  await waitFor(() => $('tests-title'));
}

// Sıradaki testi açar, alana yazar ve bitirir; test listesine dönülür
async function doTest(text, { pasted } = {}) {
  await click('Teste başla');
  await waitFor(() => $('answer'));
  if (pasted) await act(async () => paste($('answer'), pasted));
  await fill('answer', text);
  await act(async () => $('test-done').click());
  await waitFor(() => $('tests-title'));
}

// "Bitir": oturumu sunucuda kapatır, sonra bitiş ekranı
async function finish() {
  await click('Bitir');
  await waitFor(() => $('done-title'));
}

const listStates = () => [...document.querySelectorAll('.test-list li')]
  .map((li) => `${li.querySelector('.test-step-name').textContent} · ${li.querySelector('.test-step-state').textContent}`);

test('tema düğmesi temayı değiştirir ve seçimi saklar; sunucuya istek gitmez', async () => {
  const server = installFakeServer({ password: PASSWORD });
  window.localStorage.removeItem('neuralid-theme');
  await open();
  const toggle = () => document.querySelector('.theme-toggle');
  expect(document.documentElement.dataset.theme).toBe('light'); // jsdom: sistem ayarı yok
  expect(toggle().getAttribute('aria-label')).toBe('Koyu temaya geç');

  await act(async () => toggle().click());
  expect(document.documentElement.dataset.theme).toBe('dark');
  expect(window.localStorage.getItem('neuralid-theme')).toBe('dark');
  expect(toggle().getAttribute('aria-label')).toBe('Açık temaya geç');

  await act(async () => toggle().click());
  expect(document.documentElement.dataset.theme).toBe('light');
  expect(server.requests).toEqual([]);
  window.localStorage.removeItem('neuralid-theme');
});

test('boş batarya: karşılama → onam → giriş → boş test listesi → bitiş', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  expect($('welcome-title')).not.toBeNull();
  await logIn();
  expect(pageText()).toContain('Bu oturumda test yok.');
  expect(button('Teste başla')).toBeUndefined();

  await finish();
  expect($('done-title').textContent).toBe('Oturum tamamlandı');
  expect(pageText()).not.toMatch(/doğrulandı|Şüpheli|Reddedildi/);
  expect(server.paths()).toEqual([
    '/api/v1/auth/login', '/api/v1/logs/sync', '/api/v1/bank-sessions/b1/segments/LOGIN-1/complete',
    '/api/v1/bank-sessions/b1/finish',
  ]);
  expect(server.requests[0].body).toMatchObject({ consentGiven: true, actorCode: 'QXZ-91', mode: 'COLLECTION' });
  // Banka ekranlarından iz yok
  expect(pageText()).not.toMatch(/NeuralBank|IBAN|Transfer|bakiye/i);
});

test('giriş alanlarının ham tuşları gönderilmez', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  await logIn();

  const events = server.syncs().flatMap((body) => body.events);
  const CATEGORIES = new Set(['LETTER', 'DIGIT', 'SPACE', 'PUNCTUATION', 'DELETION', 'ENTER', 'MODIFIER', 'NAVIGATION', 'OTHER']);
  for (const e of events.filter((x) => x.eventType === 'KEYSTROKE' || x.eventType === 'KEY_UP')) {
    expect(CATEGORIES).toContain(e.value);
  }
  expect(events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value)).toEqual(['username', 'password']);
});

test('testler sırayla: her biri segment açar, olaylar kapanıştan önce gönderilir', async () => {
  const server = installFakeServer({ password: PASSWORD, tests: ['SAMPLE_A', 'SAMPLE_B'] });
  await open('', { tests: ['SAMPLE_A', 'SAMPLE_B'] });
  await logIn();
  expect(listStates()).toEqual(['SAMPLE_A · Sırada', 'SAMPLE_B · Bekliyor']);
  expect(button('Bitir')).toBeUndefined();

  await doTest('ab', { pasted: 'xyz' });
  expect(listStates()).toEqual(['SAMPLE_A · Tamamlandı', 'SAMPLE_B · Sırada']);
  await doTest('cd');
  expect(listStates()).toEqual(['SAMPLE_A · Tamamlandı', 'SAMPLE_B · Tamamlandı']);
  await finish();
  expect($('done-title')).not.toBeNull();

  const syncsOf = (id) => server.syncs().filter((b) => b.sessionID === id);
  expect(server.paths().filter((p) => !p.endsWith('/logs/sync'))).toEqual([
    '/api/v1/auth/login',
    '/api/v1/bank-sessions/b1/segments/LOGIN-1/complete',
    '/api/v1/bank-sessions/b1/segments',
    '/api/v1/bank-sessions/b1/segments/SAMPLE_A-2/complete',
    '/api/v1/bank-sessions/b1/segments',
    '/api/v1/bank-sessions/b1/segments/SAMPLE_B-3/complete',
    '/api/v1/bank-sessions/b1/finish',
  ]);
  expect(server.requests.filter((r) => r.path.endsWith('/segments')).map((r) => r.body.segment))
    .toEqual(['SAMPLE_A', 'SAMPLE_B']);
  // Segmentin son olayı kapanış isteğinden önce gider
  for (const id of ['SAMPLE_A-2', 'SAMPLE_B-3']) {
    const lastSync = server.paths().lastIndexOf('/api/v1/logs/sync',
      server.paths().indexOf(`/api/v1/bank-sessions/b1/segments/${id}/complete`));
    expect(server.requests[lastSync].body.sessionID).toBe(id);
    const seq = syncsOf(id).flatMap((b) => b.events).map((e) => e.sequenceNo);
    expect(seq).toEqual(seq.map((_, i) => i));
  }
  const first = syncsOf('SAMPLE_A-2').flatMap((b) => b.events);
  expect(first.filter((e) => e.eventType === 'PASTE').map((e) => e.value)).toEqual(['answer:3']);
  expect(first.some((e) => e.eventType === 'MOUSE_CLICK' && e.value === 'test-done')).toBe(true);
});

test('fare testi: kendi kaydı parçalar hâlinde, tam sayı ms ve sıra numarasıyla kapanıştan önce gönderilir', async () => {
  const server = installFakeServer({ password: PASSWORD, tests: ['MOUSE_TARGET'] });
  await open('', { tests: ['MOUSE_TARGET'] });
  await logIn();
  await click('Teste başla');
  await waitFor(() => $('test-done'));
  await act(async () => $('test-done').click());
  await waitFor(() => $('tests-title'));

  const id = 'MOUSE_TARGET-2';
  const batches = server.syncs().filter((b) => b.sessionID === id);
  expect(batches.map((b) => b.events.length)).toEqual([500, 2]);   // 502 olay, 500'lük parçalar
  const events = batches.flatMap((b) => b.events);
  expect(events.map((e) => e.sequenceNo)).toEqual(events.map((_, i) => i));
  expect(events[0]).toEqual({ eventType: 'MOUSE_DEVICE', timestamp: 1000, value: 'choice=trackpad;screen=1440x900;dpr=2', sequenceNo: 0 });
  expect(events.every((e) => Number.isInteger(e.timestamp))).toBe(true);
  // Logger bu segmentte oturum açmaz: sunucuya giden her olay kayıttan gelir
  expect(events.every((e) => e.eventType === 'MOUSE_DEVICE' || e.eventType === 'POINTER_MOVE')).toBe(true);
  const paths = server.paths();
  const complete = paths.indexOf(`/api/v1/bank-sessions/b1/segments/${id}/complete`);
  expect(complete).toBeGreaterThan(paths.lastIndexOf('/api/v1/logs/sync'));
});

test('eski backend (giriş cevabında test listesi yok): boş batarya sanılmaz, hata gösterilir', async () => {
  const server = installFakeServer({ password: PASSWORD, legacyLogin: true });
  await open();
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', PASSWORD);
  await submit();
  await waitFor(() => document.querySelector('[role=alert]'));
  expect(pageText()).toContain('Sunucu bu arayüzün sürümüyle uyumsuz');
  expect($('tests-title')).toBeNull();
  expect(server.paths()).toEqual(['/api/v1/auth/login']);

  // "Başa dön" açılan oturumu bırakır
  await click('Başa dön');
  await waitFor(() => server.paths().includes('/api/v1/bank-sessions/b1/end'));
  expect($('welcome-title')).not.toBeNull();
});

test('Bitir sunucu reddederse bitiş ekranı gösterilmez', async () => {
  installFakeServer({
    password: PASSWORD,
    finish: [409, { status: 409, error: 'Conflict', code: 'SESSION_NOT_FINISHED', message: 'x' }],
  });
  await open('?demo=1');
  await logIn();
  await click('Bitir');
  await waitFor(() => document.querySelector('[role=alert]'));
  expect(pageText()).toContain('Oturumda bitirilmemiş test var.');
  expect($('done-title')).toBeNull();
});

test('arayüzü olmayan test açılmaz', async () => {
  const server = installFakeServer({ password: PASSWORD, tests: ['UNKNOWN'] });
  await open();
  await logIn();
  await click('Teste başla');
  expect(pageText()).toContain('Bu test için arayüz yok: UNKNOWN');
  expect(server.paths()).not.toContain('/api/v1/bank-sessions/b1/segments');
});

test('hatalı girişten sonra yalnızca yeni deneme gönderilir', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', 'yanlis-sifre');
  await submit();
  await waitFor(() => document.querySelector('.form-error'));
  expect(pageText()).toContain('Kullanıcı adı veya şifre hatalı.');
  expect($('username').value).toBe('');
  expect($('password').value).toBe('');
  expect(document.activeElement).toBe($('username'));
  expect(server.syncs()).toEqual([]);

  await fill('username', 'QXZ-91');
  await fill('password', PASSWORD);
  await submit();
  await waitFor(() => $('tests-title'));

  const events = server.syncs()[0].events;
  expect(events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value)).toEqual(['username', 'password']);
  expect(events.filter((e) => e.eventType === 'KEYSTROKE')).toHaveLength(6 + 8);
});

const HIGH_RISK = {
  score: 860, segmentScore: 5.2, action: 'BLOCK', stepUpPassed: false,
  stepUpAt: 500, blockAt: 800,
  reasons: [{ kind: 'RULE', rule: 'PASTE_IN_TEST', segments: ['SAMPLE_A'], points: 150, text: 'SAMPLE_A: Testte yapıştırma yapıldı (1 kez)' }],
  segments: [
    { segment: 'LOGIN', profileStatus: 'SCORED', behaviorScore: 2.5, segmentRisk: 417, rulePoints: 0, riskScore: 417, action: 'ALLOW' },
    { segment: 'SAMPLE_A', profileStatus: 'SCORED', behaviorScore: 5.2, segmentRisk: 867, rulePoints: 150, riskScore: 860, action: 'BLOCK' },
  ],
};

test('veri toplama: sunucu risk ve karar döndürse bile gösterilmez, akış kesilmez', async () => {
  const server = installFakeServer({
    password: PASSWORD, tests: ['SAMPLE_A'], stepUpEnabled: true,
    assessment: { action: 'BLOCK', risk: HIGH_RISK }, riskStatus: HIGH_RISK,
  });
  await open('', { tests: ['SAMPLE_A'] });
  await logIn();
  expect(document.querySelector('.risk-gauge')).toBeNull();
  await doTest('ab');
  await finish();
  expect($('done-title').textContent).toBe('Oturum tamamlandı');
  expect(pageText()).not.toMatch(/860|risk|Reddedildi|DEMO/i);
  expect(document.querySelector('.result-segments')).toBeNull();
  expect(document.querySelector('.result-completed').textContent).toContain('SAMPLE_A');
  expect(server.paths().filter((p) => /risk|step-up/.test(p))).toEqual([]);
});

const gaugeText = () => document.querySelector('.risk-gauge').textContent;

test('demo: risk okunamazsa "Henüz ölçüm yok", akış sürer', async () => {
  vi.spyOn(console, 'warn').mockImplementation(() => {});
  const server = installFakeServer({ password: PASSWORD });
  await open('?demo=1');
  await logIn();
  expect(server.requests[0].body.mode).toBe('DEMO');
  expect(gaugeText()).toContain('Henüz ölçüm yok');
  expect(gaugeText()).not.toContain('Kimlik doğrulandı');
});

test('demo: gösterge ve karar paneli GET …/risk değerlerini gösterir', async () => {
  installFakeServer({ password: PASSWORD, riskStatus: { ...HIGH_RISK, score: 412, action: 'ALLOW', stepUpAt: 400 } });
  await open('?demo=1');
  await logIn();
  expect(gaugeText()).toContain('412');
  expect(gaugeText()).toContain('Kimlik doğrulandı');
  expect(document.querySelector('.risk-gauge').className).toContain('risk-medium'); // eşik sunucudan: 400

  expect(document.querySelector('.risk-panel')).toBeNull();
  await act(async () => document.querySelector('.risk-toggle').click());
  const rows = [...document.querySelectorAll('.risk-segments tbody tr')]
    .map((tr) => [...tr.children].map((c) => c.textContent));
  expect(rows).toEqual([
    ['Giriş', '417', '0', '417', 'Kimlik doğrulandı'],
    ['SAMPLE_A', '867', '+150', '860', 'Reddedildi'],
  ]);
  expect(document.querySelector('.risk-panel').textContent).toContain('Testte yapıştırma yapıldı');
});

// "Bitir"e çift tıklanınca ikinci tık, sonuç ekranında aynı yerde beliren düğmeye gelir
async function expectResultSurvivesSecondClick() {
  const result = () => document.querySelector('.result button');
  await act(async () => result().click());
  expect($('done-title')).not.toBeNull();

  // Kilit açılınca düğme çalışır
  await act(async () => { await new Promise((resolve) => setTimeout(resolve, 900)); });
  expect(result().disabled).toBe(false);
  await act(async () => result().click());
  expect($('welcome-title')).not.toBeNull();
}

test.each([
  ['ALLOW', 'Kimlik doğrulandı'],
  ['STEP_UP', 'Şüpheli'],
  ['BLOCK', 'Reddedildi'],
])('demo: son segmentin kararı %s → "%s"', async (action, label) => {
  const risk = { ...HIGH_RISK, action };
  installFakeServer({
    password: PASSWORD, tests: ['SAMPLE_A'],
    assessment: (segment) => (segment === 'LOGIN' ? { action: 'BLOCK', risk } : { action, risk }),
    riskStatus: risk,
  });
  await open('?demo=1', { tests: ['SAMPLE_A'] });
  await logIn();
  // Girişteki BLOCK akışı kesmez (SMS kapalı); sonuç son segmentin kararıdır
  expect($('sms-code')).toBeNull();
  await doTest('ab');
  await finish();
  expect($('done-title').textContent).toBe(label);
  expect(document.querySelector('.verdict').dataset.verdict).toBe(action);
  expect(document.querySelector('.result-reasons').textContent).toContain('Testte yapıştırma yapıldı');
  // Test test sonuç tablosu: segment, profil, davranış skoru, risk, karar
  const rows = [...document.querySelectorAll('.result-segments tbody tr')]
    .map((tr) => [...tr.children].map((c) => c.textContent));
  expect(rows).toEqual([
    ['Giriş', 'Profille karşılaştırıldı', '2,50', '417', 'Kimlik doğrulandı'],
    ['SAMPLE_A', 'Profille karşılaştırıldı', '5,20', '867', 'Reddedildi'],
  ]);
  await expectResultSurvivesSecondClick();
});

test('demo, boş batarya: sonuç giriş kararıdır', async () => {
  installFakeServer({ password: PASSWORD, assessment: { action: 'STEP_UP', risk: null } });
  await open('?demo=1');
  await logIn();
  await finish();
  expect($('done-title').textContent).toBe('Şüpheli');
});

const apiError = (status, code, extra = {}) => [status, { status, error: 'x', code, message: 'x', ...extra }];

// SMS açık: girişte STEP_UP, sırada test var
async function openStepUpAfterLogin(verify) {
  const server = installFakeServer({
    password: PASSWORD, tests: ['SAMPLE_A'], stepUpEnabled: true,
    assessment: (segment) => ({ action: segment === 'LOGIN' ? 'STEP_UP' : 'ALLOW', risk: null }),
    riskStatus: { ...HIGH_RISK, score: 620, action: 'STEP_UP' }, verify,
  });
  await open('?demo=1', { tests: ['SAMPLE_A'] });
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', PASSWORD);
  await submit();
  await waitFor(() => $('sms-code'));
  return server;
}

async function enterCode(code) {
  await act(async () => setValue($('sms-code'), code));
  await submit();
}

test('demo + SMS açık: yanlış ve süresi dolan koddan sonra yeni kodla testlere geçilir', async () => {
  const server = await openStepUpAfterLogin((body, n) => {
    if (n === 1) return apiError(422, 'WRONG_CODE', { attemptsLeft: 2 });
    if (n === 2) return apiError(410, 'CHALLENGE_EXPIRED');
    return [200, { verified: true }];
  });
  expect(document.querySelector('.sms-preview').textContent).toContain('482913');

  await enterCode('000000');
  await waitFor(() => pageText().includes('2 deneme hakkınız kaldı'));
  await enterCode('482913');
  await waitFor(() => pageText().includes('süresi doldu'));
  expect(document.querySelector('form [type=submit]').disabled).toBe(true);

  await act(async () => document.querySelector('.panel-switch button').click());
  await waitFor(() => !document.querySelector('form [type=submit]').disabled);
  await enterCode('482913');
  await waitFor(() => $('tests-title'));
  expect(server.requests.filter((r) => r.path.endsWith('/verify')).map((r) => r.body.challengeId))
    .toEqual(['c1', 'c1', 'c2']);

  await doTest('ab');
  await finish();
  expect($('done-title').textContent).toBe('Kimlik doğrulandı');
});

test('demo + SMS açık: 3 hatalı koddan sonra "Reddedildi"', async () => {
  const server = await openStepUpAfterLogin((body, n) => (n < 3
    ? apiError(422, 'WRONG_CODE', { attemptsLeft: 3 - n })
    : apiError(429, 'TOO_MANY_ATTEMPTS')));
  for (const left of [2, 1]) {
    await enterCode('000000');
    await waitFor(() => pageText().includes(`${left} deneme hakkınız kaldı`));
  }
  await enterCode('000000');
  await waitFor(() => $('done-title'));
  expect($('done-title').textContent).toBe('Reddedildi');
  expect(server.paths().filter((p) => p.endsWith('/verify'))).toHaveLength(3);
});

test('sekme kapanınca açık oturum keepalive ile bitirilir', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  window.dispatchEvent(new Event('pagehide'));
  expect(server.requests).toEqual([]); // giriş yapılmamışken istek yok
  await logIn();
  await act(async () => { window.dispatchEvent(new Event('pagehide')); });
  expect(server.requests.filter((r) => r.path.endsWith('/end'))).toEqual([
    { method: 'POST', path: '/api/v1/bank-sessions/b1/end', body: undefined, keepalive: true },
  ]);
});

test('kayıt: şifre en az 10 karakter, harf ve rakam içermeli; kurallar formda anlık işaretlenir', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  await giveConsent('QXZ-91');
  await click('Hesap oluşturun');
  await waitFor(() => $('password-repeat'));
  expect($('password-hint').textContent).toBe('Gerçek bir şifrenizi kullanmayın.');
  // Kurallar yazdıkça işaretlenir ve alana bağlıdır
  const met = () => [...document.querySelectorAll('.password-rules li.is-met')]
    .map((li) => li.textContent.replace(/ \(.*\)$/, ''));
  expect($('password').getAttribute('aria-describedby')).toBe('password-hint password-details');
  expect(met()).toEqual([]);
  await fill('password', 'abc1');
  expect(met()).toEqual(['En az bir harf', 'En az bir rakam']);
  await act(async () => setValue($('password'), ''));

  await fill('username', 'QXZ-91');
  for (const [weak, message] of [['abc12345', 'Şifre en az 10 karakter olmalı.'],
    ['abcdefghijk', 'Şifre en az bir harf ve bir rakam içermeli.']]) {
    await act(async () => { setValue($('password'), ''); setValue($('password-repeat'), ''); });
    await fill('password', weak);
    await fill('password-repeat', weak);
    await submit();
    expect($('password-error').textContent).toBe(message);
  }
  expect(server.paths()).not.toContain('/api/v1/auth/register');

  await act(async () => { setValue($('password'), ''); setValue($('password-repeat'), ''); });
  await fill('password', NEW_PASSWORD);
  await fill('password-repeat', NEW_PASSWORD);
  await submit();
  await waitFor(() => pageText().includes('Hesabınız oluşturuldu'));
  const request = server.requests.find((r) => r.path === '/api/v1/auth/register');
  expect(request.body).toMatchObject({ username: 'QXZ-91', password: NEW_PASSWORD, actorCode: 'QXZ-91' });
});

test('kod girişi testi: kodlar sunucudan gelir, rakamlar ham kaydedilir; bitişte tamamlanan testler listelenir', async () => {
  const server = installFakeServer({ password: PASSWORD, tests: ['DIGIT_CODE'], contents: { DIGIT_CODE: '736431' } });
  await open();
  await logIn();
  expect(listStates()).toEqual(['Kod girişi · Sırada']);
  await click('Teste başla');
  await waitFor(() => $('test-frame-title'));
  await click('Başla');
  expect(document.querySelector('[data-testid="code-target"]').textContent).toBe('736431');
  await fill('code', '736431');
  await act(async () => {
    keyDown($('code'), 'Enter', { code: 'Enter' });
    keyUp($('code'), 'Enter', { code: 'Enter' });
  });
  await click('Devam');
  await waitFor(() => $('tests-title'));
  expect(listStates()).toEqual(['Kod girişi · Tamamlandı']);

  const events = server.syncs().filter((b) => b.sessionID === 'DIGIT_CODE-2').flatMap((b) => b.events);
  expect(events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value)).toEqual(['code']);
  expect(events.filter((e) => e.eventType === 'KEYSTROKE').map((e) => e.value).join('')).toBe('736431Enter');
  await finish();
  expect([...document.querySelectorAll('.result-completed li')].map((li) => li.textContent.trim())).toEqual(['Kod girişi']);
  // Bir sonraki oturum için hatırlatma: kendi kodu ve oturum sayısı
  expect(document.querySelector('.result-next').textContent).toContain('QXZ-91');
  expect(document.querySelector('.result-next').textContent).not.toContain('en az 5 oturum');
});

test('paragraf yazma testi: listede adıyla görünür, metin sunucudan gelir, tuşlar ham kaydedilir; Bitir sonra açılır', async () => {
  const text = 'Kuş uçtu.';
  const server = installFakeServer({ password: PASSWORD, tests: ['PARAGRAPH'], contents: { PARAGRAPH: text } });
  await open();
  await logIn();
  expect(listStates()).toEqual(['Paragraf yazma · Sırada']);
  expect(button('Bitir')).toBeUndefined();          // paragraf bitmeden oturum bitirilemez

  await click('Teste başla');
  await waitFor(() => $('test-frame-title'));
  expect(pageText()).toContain('Test 1/1');
  await click('Başla');
  expect(document.querySelector('[data-testid="paragraph-target"]').textContent).toBe(text);
  await fill('paragraph', text);
  await click('Devam');
  await waitFor(() => $('tests-title'));
  expect(listStates()).toEqual(['Paragraf yazma · Tamamlandı']);

  const events = server.syncs().filter((b) => b.sessionID === 'PARAGRAPH-2').flatMap((b) => b.events);
  expect(events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value)).toEqual(['paragraph']);
  expect(events.filter((e) => e.eventType === 'KEYSTROKE').map((e) => e.value).join('')).toBe(text);
  expect(server.paths()).toContain('/api/v1/bank-sessions/b1/segments/PARAGRAPH-2/complete');
  expect(button('Teste başla')).toBeUndefined();
  await finish();
  expect(server.paths()).toContain('/api/v1/bank-sessions/b1/finish');
});

// Profil ilerlemesi: finish cevabındaki profile bitiş ekranında "Profiliniz" kartında, iki modda da
const PROGRESS = (over) => ({
  completedSessions: 1, requiredSessions: 5, profileReady: false, completedNow: false, incompleteTests: [], ...over,
});
const card = () => document.querySelector('[data-testid="profile-progress"]');
const filledDots = () => card().querySelectorAll('.profile-dot-filled').length;

test('bitiş: 1. oturum kartı, ekran okuyucu metni ve sonraki oturum kutusu (veri toplama)', async () => {
  installFakeServer({ password: PASSWORD, finish: [200, { status: 'COMPLETED', profile: PROGRESS() }] });
  await open();
  await logIn();
  await finish();
  expect(card().querySelector('.profile-card-title').textContent).toBe('Profiliniz');
  expect(card().querySelector('.profile-card-count').textContent).toBe('1 / 5 oturum');
  expect(card().querySelectorAll('.profile-dot')).toHaveLength(5);
  expect(filledDots()).toBe(1);
  expect(card().querySelector('.profile-card-hint').textContent).toBe('4 oturum daha yapınca profiliniz oluşacak.');
  const bar = card().querySelector('[role="progressbar"]');
  expect(bar.getAttribute('aria-valuenow')).toBe('1');
  expect(bar.getAttribute('aria-valuemax')).toBe('5');
  expect(bar.getAttribute('aria-valuetext')).toBe('5 oturumdan 1\'i tamamlandı');
  expect(bar.textContent).toBe('5 oturumdan 1\'i tamamlandı');
  expect(card().querySelector('.profile-card-note')).toBeNull();
  const next = document.querySelector('.result-next').textContent;
  expect(next).toContain('Sonraki oturum:');
  expect(next).not.toMatch(/en az 5 oturum/);
});

test('bitiş: Stroop atlandıysa kartın altında küçük not', async () => {
  const profile = PROGRESS({ completedSessions: 4,
    incompleteTests: [{ test: 'STROOP', completedSessions: 3, skippedThisSession: true }] });
  installFakeServer({ password: PASSWORD, finish: [200, { status: 'COMPLETED', profile }] });
  await open();
  await logIn();
  await finish();
  expect(filledDots()).toBe(4);
  expect(card().querySelector('.profile-card-note').textContent)
    .toBe('Stroop\'u atladığınız için profiliniz Stroop olmadan kurulacak.');
  expect(pageText()).not.toMatch(/eksik|0'ı/);
});

test('bitiş: 5. oturumda profil oluştu, kutu yeni oturum önerir', async () => {
  const profile = PROGRESS({ completedSessions: 5, profileReady: true, completedNow: true });
  installFakeServer({ password: PASSWORD, finish: [200, { status: 'COMPLETED', profile }] });
  await open();
  await logIn();
  await finish();
  expect(card().querySelector('.profile-card-title').textContent).toBe('Profiliniz oluştu');
  expect(card().querySelector('.profile-card-count').textContent).toBe('5 / 5 oturum');
  expect(filledDots()).toBe(5);
  expect(card().querySelector('.profile-card-hint').textContent)
    .toBe('Bundan sonraki oturumlar profilinizle karşılaştırılacak.');
  expect(document.querySelector('.result-next').textContent)
    .toBe('İsterseniz aynı kod ve şifreyle yeni oturumlar yapabilirsiniz.');
});

test('bitiş, demo: aynı kart sonuç tablosunun üstünde', async () => {
  installFakeServer({
    password: PASSWORD, riskStatus: HIGH_RISK, assessment: { action: 'ALLOW', risk: HIGH_RISK },
    finish: [200, { status: 'COMPLETED', profile: PROGRESS({ completedSessions: 2 }) }],
  });
  await open('?demo=1');
  await logIn();
  await finish();
  const table = document.querySelector('.result-segments-wrap');
  expect(table).not.toBeNull();
  expect(card().compareDocumentPosition(table) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  expect(card().querySelector('.profile-card-count').textContent).toBe('2 / 5 oturum');
  expect(filledDots()).toBe(2);
});

test('bitiş: sunucu profile döndürmezse kart yok', async () => {
  installFakeServer({ password: PASSWORD });
  await open();
  await logIn();
  await finish();
  expect(card()).toBeNull();
});
