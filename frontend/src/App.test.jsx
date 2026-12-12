// @vitest-environment jsdom
// Uçtan uca: gerçek ekranlar ve gerçek API istemcisi, fetch düzeyinde sahte sunucuyla
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { DESCRIPTION, installFakeServer } from './test/fakeServer.js';
import { codeOf, keyDown, keyUp, paste } from './test/domEvents.js';

const PASSWORD = 'wqx!83jk';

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
  score: 860, segmentScore: 5.2,
  reasons: [{ kind: 'RULE', rule: 'PASTE_IBAN', points: 150, text: 'IBAN alanına yapıştırma yapıldı' }],
};

test('veri toplama: sunucu risk ve karar döndürse bile gösterilmez, akış kesilmez', async () => {
  installFakeServer({ password: PASSWORD, assessment: { action: 'BLOCK', risk: HIGH_RISK } });
  await open();
  await logIn();
  expect(document.querySelector('.risk-gauge')).toBeNull();
  expect(pageText()).not.toMatch(/860|risk|durdur|DEMO/i);
  await goToTransfer();
  await fillTransfer();
  await submit();
  await waitFor(() => $('done-title'));
  expect(document.querySelector('.risk-gauge')).toBeNull();
});

test('demo: risk null iken "Henüz ölçüm yok", karar gösterilmez', async () => {
  const server = installFakeServer({ password: PASSWORD });
  await open('?demo=1');
  await logIn();
  expect(server.requests[0].body.mode).toBe('DEMO');
  const gauge = document.querySelector('.risk-gauge').textContent;
  expect(gauge).toContain('Henüz ölçüm yok');
  expect(gauge).not.toContain('Geçir');
});

test('demo: risk göstergesi API\'den gelen değeri gösterir', async () => {
  installFakeServer({ password: PASSWORD, assessment: { action: 'ALLOW', risk: { ...HIGH_RISK, score: 412 } } });
  await open('?demo=1');
  await logIn();
  const gauge = document.querySelector('.risk-gauge').textContent;
  expect(gauge).toContain('412');
  expect(gauge).toContain('Geçir');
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
