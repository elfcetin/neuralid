// @vitest-environment jsdom
// Uçtan uca: gerçek ekranlar ve gerçek API istemcisi, fetch düzeyinde sahte sunucuyla
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { DESCRIPTION, installFakeServer } from './test/fakeServer.js';
import { codeOf, keyDown, keyUp, paste } from './test/domEvents.js';

const PASSWORD = 'wqx!83jk';
const NEW_PASSWORD = 'wqx!83jk-5r';

let root;

const $ = (id) => document.getElementById(id);
const pageText = () => document.body.textContent;

beforeEach(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

afterEach(async () => {
  await act(async () => root.unmount());
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

// Mod, modül yüklenirken adresten okunur; bu yüzden App her testte yeniden yüklenir
async function open(search = '') {
  window.history.replaceState(null, '', `/${search}`);
  vi.resetModules();
  const { default: App } = await import('./App.jsx');
  document.body.innerHTML = '<div id="app"></div>';
  root = createRoot($('app'));
  await act(async () => root.render(<App />));
}

function setValue(el, value) {
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, value);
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

async function giveConsent(code) {
  await fill('actor-code', code);
  await act(async () => $('consent-checkbox').click());
  await submit();
}

async function logIn() {
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', PASSWORD);
  await submit();
  await waitFor(() => $('menu-transfer'));
}

async function goToTransfer() {
  await act(async () => $('menu-transfer').click());
  await waitFor(() => $('iban'));
}

async function fillTransfer() {
  await fill('recipient', 'Wqx Jkz');
  await act(async () => paste($('iban'), 'TR000000123456789012345678'));
  await fill('iban', 'TR000000123456789012345678');
  await fill('amount', '836,90');
  await fill('description', 'kira');
}

test('hassas alanların ham tuşları hiçbir segmentte gönderilmez; açıklamada ham tuş gider', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  await logIn();
  await goToTransfer();
  await fillTransfer();
  await submit();
  await waitFor(() => $('done-title'));

  expect(server.requests[0].body).toMatchObject({ consentGiven: true, actorCode: 'QXZ-91', mode: 'COLLECTION' });

  const events = server.syncs().flatMap((body) => body.events);
  const CATEGORIES = new Set(['LETTER', 'DIGIT', 'SPACE', 'PUNCTUATION', 'DELETION', 'ENTER', 'MODIFIER', 'NAVIGATION', 'OTHER']);
  const raw = [];
  let field = null;
  const focused = [];
  for (const e of events) {
    if (e.eventType === 'FOCUS') { field = e.value; focused.push(field); }
    if (e.eventType !== 'KEYSTROKE' && e.eventType !== 'KEY_UP') continue;
    if (field === 'description') raw.push(e.value);
    else expect(CATEGORIES, `${field} alanında ham tuş`).toContain(e.value);
  }
  expect(focused).toEqual(['username', 'password', 'recipient', 'iban', 'amount', 'description']);
  expect(raw).toEqual(['k', 'k', 'i', 'i', 'r', 'r', 'a', 'a']);
  expect(events.filter((e) => e.eventType === 'PASTE').map((e) => e.value)).toEqual(['iban:26']);
  expect(events.some((e) => e.eventType === 'MOUSE_CLICK' && e.value === 'menu-transfer')).toBe(true);
  // Her segmentte sıra 0'dan ve kesintisiz
  for (const id of new Set(server.syncs().map((b) => b.sessionID))) {
    const seq = server.syncs().filter((b) => b.sessionID === id).flatMap((b) => b.events).map((e) => e.sequenceNo);
    expect(seq).toEqual(seq.map((_, i) => i));
  }
});

test('akış: olaylar her segmentte kapanıştan önce gönderilir, açıklama sunucudan gelir', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  await logIn();
  await goToTransfer();
  expect(pageText()).toContain(DESCRIPTION);
  await fillTransfer();
  await submit();
  await waitFor(() => $('done-title'));

  expect(server.paths()).toEqual([
    '/api/v1/auth/login',
    '/api/v1/logs/sync',
    '/api/v1/bank-sessions/b1/segments/LOGIN-1/complete',
    '/api/v1/bank-sessions/b1/segments',
    '/api/v1/logs/sync',
    '/api/v1/bank-sessions/b1/segments/DASHBOARD-2/complete',
    '/api/v1/bank/instructions',
    '/api/v1/bank-sessions/b1/segments',
    ...server.syncs().slice(2).map(() => '/api/v1/logs/sync'),
    '/api/v1/bank-sessions/b1/transfer',
  ]);
  // Form içeriği hiçbir istekte yok
  expect(JSON.stringify(server.requests)).not.toMatch(/TR0000|Wqx Jkz|836/);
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
  await waitFor(() => $('menu-transfer'));

  const events = server.syncs()[0].events;
  expect(events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value)).toEqual(['username', 'password']);
  expect(events.filter((e) => e.eventType === 'KEYSTROKE')).toHaveLength(6 + 8);
});

const HIGH_RISK = {
  score: 860, segmentScore: 5.2, action: 'BLOCK', stepUpPassed: false, transferStatus: null,
  stepUpAt: 500, blockAt: 800,
  reasons: [{ kind: 'RULE', rule: 'PASTE_IBAN', segments: ['TRANSFER'], points: 150, text: 'Transfer: IBAN yapıştırıldı' }],
  segments: [
    { segment: 'LOGIN', profileStatus: 'SCORED', behaviorScore: 2.5, segmentRisk: 417, rulePoints: 0, riskScore: 417, action: 'ALLOW' },
    { segment: 'TRANSFER', profileStatus: 'SCORED', behaviorScore: 5.2, segmentRisk: 867, rulePoints: 150, riskScore: 860, action: 'BLOCK' },
  ],
};

test('veri toplama: sunucu risk ve karar döndürse bile gösterilmez, akış kesilmez', async () => {
  const server = installFakeServer({
    password: PASSWORD, assessment: { action: 'BLOCK', risk: HIGH_RISK }, transferStatus: 'BLOCKED', riskStatus: HIGH_RISK,
  });
  await open();
  await logIn();
  expect(document.querySelector('.risk-gauge')).toBeNull();
  expect(pageText()).not.toMatch(/860|risk|durdur|DEMO/i);
  await goToTransfer();
  await fillTransfer();
  await submit();
  await waitFor(() => $('done-title'));
  expect(document.querySelector('.risk-gauge')).toBeNull();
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
  expect(gaugeText()).not.toContain('Geçir');
});

test('demo: gösterge ve karar paneli GET …/risk değerlerini gösterir', async () => {
  installFakeServer({ password: PASSWORD, riskStatus: { ...HIGH_RISK, score: 412, action: 'ALLOW', stepUpAt: 400 } });
  await open('?demo=1');
  await logIn();
  expect(gaugeText()).toContain('412');
  expect(gaugeText()).toContain('Geçir');
  expect(document.querySelector('.risk-gauge').className).toContain('risk-medium'); // eşik sunucudan: 400

  expect(document.querySelector('.risk-panel')).toBeNull();
  await act(async () => document.querySelector('.risk-toggle').click());
  const rows = [...document.querySelectorAll('.risk-segments tbody tr')]
    .map((tr) => [...tr.children].map((c) => c.textContent));
  expect(rows).toEqual([
    ['Giriş', '417', '0', '417', 'Geçir'],
    ['Transfer', '867', '+150', '860', 'Transferi durdur'],
  ]);
  expect(document.querySelector('.risk-panel').textContent).toContain('Transfer: IBAN yapıştırıldı');
});

test('demo: riskli transfer durdurulur, nedenler gösterilir', async () => {
  installFakeServer({ password: PASSWORD, transferStatus: 'BLOCKED', riskStatus: HIGH_RISK });
  await open('?demo=1');
  await logIn();
  await goToTransfer();
  await fillTransfer();
  await submit();
  await waitFor(() => $('blocked-title'));
  expect($('blocked-title').textContent).toBe('Transfer durduruldu');
  expect(document.querySelector('.result-reasons').textContent).toContain('IBAN yapıştırıldı');
});

const apiError = (status, code, extra = {}) => [status, { status, error: 'x', code, message: 'x', ...extra }];

async function openStepUpAfterTransfer(verify) {
  const server = installFakeServer({
    password: PASSWORD, transferStatus: 'PENDING_STEP_UP', riskStatus: { ...HIGH_RISK, score: 620, action: 'STEP_UP' }, verify,
  });
  await open('?demo=1');
  await logIn();
  await goToTransfer();
  await fillTransfer();
  await submit();
  await waitFor(() => $('sms-code'));
  return server;
}

async function enterCode(code) {
  await act(async () => setValue($('sms-code'), code));
  await submit();
}

test('demo: yanlış ve süresi dolan koddan sonra yeni kodla transfer tamamlanır', async () => {
  const server = await openStepUpAfterTransfer((body, n) => {
    if (n === 1) return apiError(422, 'WRONG_CODE', { attemptsLeft: 2 });
    if (n === 2) return apiError(410, 'CHALLENGE_EXPIRED');
    return [200, { verified: true, transferStatus: 'COMPLETED' }];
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
  await waitFor(() => $('done-title'));
  expect(server.requests.filter((r) => r.path.endsWith('/verify')).map((r) => r.body.challengeId))
    .toEqual(['c1', 'c1', 'c2']);
});

// "Doğrula"ya çift tıklanınca ikinci tık, sonuç ekranında aynı yerde beliren düğmeye gelir
async function expectResultSurvivesSecondClick(titleId) {
  const button = () => document.querySelector('.result button');
  await act(async () => button().click());
  expect($(titleId)).not.toBeNull();

  // Kilit açılınca düğme çalışır
  await act(async () => { await new Promise((resolve) => setTimeout(resolve, 900)); });
  expect(button().disabled).toBe(false);
  await act(async () => button().click());
  expect($('actor-code')).not.toBeNull();
}

test('demo: doğru koddan sonra bitiş ekranı kalır, çift tıklama ilk sayfaya döndürmez', async () => {
  await openStepUpAfterTransfer(() => [200, { verified: true, transferStatus: 'COMPLETED' }]);
  await enterCode('482913');
  await waitFor(() => $('done-title'));
  expect($('done-title').textContent).toBe('Transferiniz gönderildi');
  await expectResultSurvivesSecondClick('done-title');
});

test('demo: 3 hatalı koddan sonra "Transfer durduruldu" ekranı kalır', async () => {
  const server = await openStepUpAfterTransfer((body, n) => (n < 3
    ? apiError(422, 'WRONG_CODE', { attemptsLeft: 3 - n })
    : apiError(429, 'TOO_MANY_ATTEMPTS')));
  for (const left of [2, 1]) {
    await enterCode('000000');
    await waitFor(() => pageText().includes(`${left} deneme hakkınız kaldı`));
    expect($('sms-code')).not.toBeNull();
  }
  await enterCode('000000');
  await waitFor(() => $('blocked-title'));
  expect($('blocked-title').textContent).toBe('Transfer durduruldu');
  expect(pageText()).toContain('çok kez hatalı girildiği için');
  expect(server.paths().filter((p) => p.endsWith('/verify'))).toHaveLength(3);
  await expectResultSurvivesSecondClick('blocked-title');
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

test('kayıt: şifre en az 10 karakter, harf ve rakam içermeli; kural formda yazıyor', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open();
  await giveConsent('QXZ-91');
  await act(async () => [...document.querySelectorAll('button')].find((b) => b.textContent === 'Hesap oluşturun').click());
  await waitFor(() => $('password-repeat'));
  expect($('password-hint').textContent).toBe('En az 10 karakter, harf ve rakam içersin. Gerçek bir şifrenizi kullanmayın.');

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
