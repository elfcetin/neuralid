// @vitest-environment jsdom
// Uçtan uca (mock API): gerçek ekranlarda yazılanlardan sunucuya giden olaylar
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import App from './App.jsx';
import * as api from './services/bankApi.mock.js';
import { codeOf, keyDown, keyUp, paste } from './test/domEvents.js';

let root;

const $ = (id) => document.getElementById(id);

beforeEach(async () => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  api.resetMock();
  api.configureMock({ delayMs: 0, scenario: 'ok' });
  await api.register({ username: 'QXZ-91', password: 'wqx!83jk', actorCode: 'QXZ-91', consentGiven: true });
  document.body.innerHTML = '<div id="app"></div>';
  root = createRoot($('app'));
  await act(async () => root.render(<App />));
});

afterEach(async () => {
  await act(async () => root.unmount());
  vi.restoreAllMocks();
});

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
  await act(async () => {
    document.querySelector('form').requestSubmit();
    await new Promise((resolve) => setTimeout(resolve, 20));
  });
}

async function giveConsent(code) {
  await fill('actor-code', code);
  await act(async () => $('consent-checkbox').click());
  await submit();
}

async function waitFor(id) {
  await act(async () => { await vi.waitFor(() => { if (!$(id)) throw new Error(`${id} yok`); }); });
}

const sync = vi.hoisted(() => ({ calls: [] }));
vi.mock('./services/bankApi', async () => {
  const mock = await vi.importActual('./services/bankApi.mock.js');
  return {
    ...mock,
    login: (request) => { sync.login = request; return mock.login(request); },
    syncEvents: (body, options) => { sync.calls.push(body); return mock.syncEvents(body, options); },
  };
});

test('hassas alanların ham tuşları hiçbir segmentte gönderilmez; açıklamada ham tuş gider', async () => {
  sync.calls.length = 0;
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', 'wqx!83jk');
  await submit();
  await waitFor('menu-transfer');
  await act(async () => $('menu-transfer').click());
  await waitFor('iban');

  await fill('recipient', 'Wqx Jkz');
  await act(async () => paste($('iban'), 'TR000000123456789012345678'));
  await fill('iban', 'TR000000123456789012345678');
  await fill('amount', '836,90');
  await fill('description', 'kira');
  await submit();
  await vi.waitFor(() => expect(sync.calls.length).toBeGreaterThanOrEqual(3));

  expect(sync.login.consentGiven).toBe(true);

  const events = sync.calls.flatMap((body) => body.events);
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
  for (const id of new Set(sync.calls.map((c) => c.sessionID))) {
    const seq = sync.calls.filter((c) => c.sessionID === id).flatMap((c) => c.events).map((e) => e.sequenceNo);
    expect(seq).toEqual(seq.map((_, i) => i));
  }
});

test('hatalı girişten sonra yalnızca yeni deneme gönderilir', async () => {
  sync.calls.length = 0;
  await giveConsent('QXZ-91');
  await fill('username', 'QXZ-91');
  await fill('password', 'yanlis-sifre');
  await submit();
  await vi.waitFor(() => expect(document.querySelector('.form-error')).not.toBeNull());
  expect($('username').value).toBe('');
  expect($('password').value).toBe('');
  expect(document.activeElement).toBe($('username'));
  expect(sync.calls).toEqual([]);

  await fill('username', 'QXZ-91');
  await fill('password', 'wqx!83jk');
  await submit();
  await waitFor('menu-transfer');

  const events = sync.calls[0].events;
  expect(events.filter((e) => e.eventType === 'FOCUS').map((e) => e.value)).toEqual(['username', 'password']);
  expect(events.filter((e) => e.eventType === 'KEYSTROKE')).toHaveLength(6 + 8);
});
