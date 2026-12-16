// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import AdminApp from './AdminApp.jsx';

const TOKEN = 'secret-token';

const SESSION = {
  bankSessionId: 'b1000000-0000-4000-8000-000000000001',
  account: '9b1e2f3a-0000-4000-8000-000000000001',
  actor: '5f0c4d2e-0000-4000-8000-000000000002',
  genuine: false, mode: 'COLLECTION', status: 'COMPLETED', transferStatus: 'COMPLETED', stepUpPassed: false,
  startedAt: '2026-12-16T10:02:11Z', endedAt: null, finalRisk: 900, finalAction: 'BLOCK',
  rulesFired: ['BOT_TYPING', 'PASTE_IBAN', 'PASTE_PASSWORD'],
};

const DETAIL = {
  session: SESSION,
  segments: [
    { sessionId: 's1', segment: 'LOGIN', status: 'PROCESSED', eventCount: 2, profileStatus: 'SCORED',
      behaviorScore: 4.25, segmentRisk: 708, rulePoints: 350, riskScore: 598, action: 'STEP_UP', rulesFired: ['PASTE_PASSWORD'],
      reasons: [
        { kind: 'FEATURE', feature: 'pwd_flightMeanMs', text: 'Şifre yazma ritmi: 212 ms, profilde 118 ms (4,7 MAD uzak)' },
        { kind: 'RULE', rule: 'PASTE_PASSWORD', points: 350, text: 'Giriş: Şifre yazılmadı, yapıştırıldı' },
      ], config: {} },
    { sessionId: 's2', segment: 'DASHBOARD', status: 'STARTED', eventCount: 0, profileStatus: null,
      behaviorScore: null, segmentRisk: null, rulePoints: null, riskScore: null, action: null, rulesFired: [],
      reasons: [], config: null },
  ],
};

const CONFIG = { verificationThreshold: 3, risk: { stepUpAt: 500, blockAt: 800 } };

let root;
let requests;

function installServer() {
  requests = [];
  vi.stubGlobal('fetch', vi.fn(async (path, { headers = {} } = {}) => {
    requests.push({ path, token: headers['X-Admin-Token'] });
    if (headers['X-Admin-Token'] !== TOKEN) {
      return new Response(JSON.stringify({ status: 401, error: 'Unauthorized', code: 'ADMIN_TOKEN_INVALID', message: 'x' }), { status: 401 });
    }
    if (path.startsWith('/api/v1/admin/sessions?')) {
      return new Response(JSON.stringify({ items: [SESSION], nextBefore: null }), { status: 200 });
    }
    if (path === `/api/v1/admin/sessions/${SESSION.bankSessionId}`) return new Response(JSON.stringify(DETAIL), { status: 200 });
    if (path === '/api/v1/admin/risk-config') return new Response(JSON.stringify(CONFIG), { status: 200 });
    return new Response('{}', { status: 404 });
  }));
}

const $ = (id) => document.getElementById(id);
const text = () => document.body.textContent;

async function waitFor(check) {
  await act(async () => { await vi.waitFor(() => { if (!check()) throw new Error('bekleniyor'); }); });
}

async function open() {
  document.body.innerHTML = '<div id="app"></div>';
  root = createRoot($('app'));
  await act(async () => root.render(<AdminApp />));
}

async function enterToken(value) {
  await act(async () => {
    const input = $('admin-token');
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(input, value);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
  await act(async () => document.querySelector('form').requestSubmit());
}

async function choose(id, value) {
  await act(async () => {
    const select = $(id);
    select.value = value;
    select.dispatchEvent(new Event('change', { bubbles: true }));
  });
}

beforeEach(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  window.sessionStorage.clear();
  installServer();
});

afterEach(async () => {
  await act(async () => root.unmount());
  vi.unstubAllGlobals();
});

test('token olmadan liste istenmez; yanlış token giriş formuna geri döner', async () => {
  await open();
  expect($('admin-token')).not.toBeNull();
  expect(requests).toEqual([]);

  await enterToken('wrong');
  await waitFor(() => text().includes('Token geçersiz.'));
  expect($('admin-token')).not.toBeNull();
  expect(window.sessionStorage.getItem('neuralbank.adminToken')).toBeNull();
});

test('oturum listesi kısaltılmış kimliklerle ve filtrelerle', async () => {
  await open();
  await enterToken(TOKEN);
  await waitFor(() => text().includes('9b1e2f3a…'));

  expect(text()).toContain('5f0c4d2e…');
  expect(text()).toContain('Saldırgan');
  expect(text()).toContain('Veri toplama');
  expect(text()).toContain('900');
  expect(text()).toContain('Transferi durdur');
  expect(text()).toContain('Eşikler: SMS ≥ 500, durdurma ≥ 800');
  expect(text()).not.toContain(SESSION.account);   // tam kimlik listede yazılmaz

  await choose('filter-genuine', 'false');
  await choose('filter-mode', 'COLLECTION');
  await choose('filter-action', 'BLOCK');
  await waitFor(() => requests.some((r) => r.path.includes('action=BLOCK')));
  const last = requests.filter((r) => r.path.startsWith('/api/v1/admin/sessions?')).at(-1);
  expect(last.path).toBe('/api/v1/admin/sessions?genuine=false&mode=COLLECTION&action=BLOCK&limit=50');
  expect(requests.every((r) => r.token === TOKEN)).toBe(true);
  expect(window.sessionStorage.getItem('neuralbank.adminToken')).toBe(TOKEN);
});

test('oturum detayı segment segment skor, kural puanı, risk, aksiyon ve nedenler', async () => {
  window.sessionStorage.setItem('neuralbank.adminToken', TOKEN);
  await open();
  await waitFor(() => document.querySelector(`[data-session="${SESSION.bankSessionId}"]`) !== null);

  await act(async () => document.querySelector(`[data-session="${SESSION.bankSessionId}"]`).click());
  await waitFor(() => text().includes('Şifre yazma ritmi'));

  const rows = [...document.querySelectorAll('table[aria-label="Segmentler"] tbody tr')]
    .map((tr) => [...tr.children].map((c) => c.textContent));
  expect(rows).toEqual([
    ['Giriş', 'İşlendi', 'Skorlandı', '4.25', '708', '+350', '598', 'SMS doğrulaması', '2'],
    ['Ana sayfa', 'Açık', '—', '—', '—', '—', '—', '—', '0'],
  ]);
  expect(text()).toContain('Kural +350 Giriş: Şifre yazılmadı, yapıştırıldı');
  expect(text()).toContain('Karar yok.');
  expect(text()).toContain(SESSION.account);       // detayda tam kimlik
});
