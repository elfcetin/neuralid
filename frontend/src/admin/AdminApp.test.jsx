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
  rulesFired: ['BOT_TYPING', 'PASTE_IBAN', 'PASTE_PASSWORD'], synthetic: false,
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
    { sessionId: 's3', segment: 'TRANSFER', status: 'PROCESSED', eventCount: 40, profileStatus: 'SCORED',
      behaviorScore: 1.8, segmentRisk: 300, rulePoints: 0, riskScore: 598, action: 'STEP_UP', rulesFired: [],
      reasons: [
        { kind: 'PEAK', segments: ['LOGIN'], riskScore: 598, text: 'En yüksek risk Giriş segmentinde: 598 korunuyor (bu segmentten sonra hesaplanan 412)' },
        { kind: 'FEATURE', segments: ['LOGIN'], feature: 'pwd_flightMeanMs', text: 'Şifre yazma ritmi: 212 ms, profilde 118 ms (4,7 MAD uzak)' },
      ], config: {} },
    { sessionId: 's2', segment: 'DASHBOARD', status: 'STARTED', eventCount: 0, profileStatus: null,
      behaviorScore: null, segmentRisk: null, rulePoints: null, riskScore: null, action: null, rulesFired: [],
      reasons: [], config: null },
  ],
};

const CONFIG = { verificationThreshold: 3, risk: { stepUpAt: 500, blockAt: 800 } };

let root;
let requests;
let listItems;
let detailSegments;

function installServer() {
  requests = [];
  listItems = [SESSION];
  detailSegments = DETAIL.segments;
  vi.stubGlobal('fetch', vi.fn(async (path, { headers = {} } = {}) => {
    requests.push({ path, token: headers['X-Admin-Token'] });
    if (headers['X-Admin-Token'] !== TOKEN) {
      return new Response(JSON.stringify({ status: 401, error: 'Unauthorized', code: 'ADMIN_TOKEN_INVALID', message: 'x' }), { status: 401 });
    }
    if (path.startsWith('/api/v1/admin/sessions?')) {
      return new Response(JSON.stringify({ items: listItems, nextBefore: null }), { status: 200 });
    }
    if (path === `/api/v1/admin/sessions/${SESSION.bankSessionId}`) {
      return new Response(JSON.stringify({ ...DETAIL, segments: detailSegments, session: listItems[0] }), { status: 200 });
    }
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

let scrolled;

beforeEach(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  window.sessionStorage.clear();
  window.history.replaceState(null, '', '/admin');
  // jsdom'da düzen yok: kaydırma çağrısı kaydedilir
  scrolled = [];
  Element.prototype.scrollIntoView = vi.fn(function scrollIntoView() { scrolled.push(this); });
  installServer();
});

afterEach(async () => {
  await act(async () => root.unmount());
  vi.unstubAllGlobals();
  delete Element.prototype.scrollIntoView;
});

const detailHeading = () => document.querySelector('[aria-label="Oturum detayı"] h2');
const dateLink = () => document.querySelector(`[data-session="${SESSION.bankSessionId}"] a`);

async function openWithToken() {
  window.sessionStorage.setItem('neuralbank.adminToken', TOKEN);
  await open();
  await waitFor(() => dateLink() !== null);
}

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
  expect(text()).toContain('Reddedildi');
  expect(text()).toContain('Eşikler: şüpheli ≥ 500, reddedildi ≥ 800');
  expect(text()).not.toContain(SESSION.account);   // tam kimlik listede yazılmaz

  expect(document.querySelector('.tag-synthetic')).toBeNull();   // gerçek oturumda rozet yok

  await choose('filter-source', 'SYNTHETIC');
  await choose('filter-genuine', 'false');
  await choose('filter-mode', 'COLLECTION');
  await choose('filter-action', 'BLOCK');
  await waitFor(() => requests.some((r) => r.path.includes('action=BLOCK')));
  const last = requests.filter((r) => r.path.startsWith('/api/v1/admin/sessions?')).at(-1);
  expect(last.path).toBe('/api/v1/admin/sessions?source=SYNTHETIC&genuine=false&mode=COLLECTION&action=BLOCK&limit=50');
  expect(requests.every((r) => r.token === TOKEN)).toBe(true);
  expect(window.sessionStorage.getItem('neuralbank.adminToken')).toBe(TOKEN);
});

test('sentetik katılımcının oturumu listede ve detayda "Sentetik" rozetli', async () => {
  window.sessionStorage.setItem('neuralbank.adminToken', TOKEN);
  await open();
  listItems = [{ ...SESSION, synthetic: true }];
  await choose('filter-source', 'SYNTHETIC');
  await waitFor(() => document.querySelector('.tag-synthetic') !== null);
  expect(document.querySelector(`[data-session="${SESSION.bankSessionId}"] .tag-synthetic`).textContent).toBe('Sentetik');

  await act(async () => dateLink().click());
  await waitFor(() => text().includes('Şifre yazma ritmi'));
  expect(document.querySelectorAll('.tag-synthetic')).toHaveLength(2);
});

test('Stroop\'u atlanan oturum listede rozetli, detayda "Stroop: Atlandı"', async () => {
  listItems = [{ ...SESSION, stroopSkipped: true }];
  await openWithToken();
  expect(document.querySelector(`[data-session="${SESSION.bankSessionId}"] .tag-skipped`).textContent)
    .toBe('Stroop atlandı');

  await act(async () => dateLink().click());
  await waitFor(() => text().includes('Şifre yazma ritmi'));
  expect(text()).toContain('Atlandı (renk görme güçlüğü bildirildi)');
});

// Hata: detay uzun listenin altında açılıyor, sayfa kaymıyor ve adres değişmiyordu; tıklama hiçbir
// şey yapmıyor gibi görünüyordu
test('tarih bağlantısı detayı açar: adres değişir, sayfa detaya kayar ve başlığa odaklanılır', async () => {
  await openWithToken();
  expect(dateLink().getAttribute('href')).toBe(`/admin?session=${SESSION.bankSessionId}`);
  expect(detailHeading()).toBeNull();

  await act(async () => dateLink().click());
  await waitFor(() => text().includes('Şifre yazma ritmi'));

  expect(window.location.pathname + window.location.search).toBe(`/admin?session=${SESSION.bankSessionId}`);
  expect(scrolled).toEqual([detailHeading()]);
  expect(document.activeElement).toBe(detailHeading());
  expect(document.querySelector('tr.is-selected').dataset.session).toBe(SESSION.bankSessionId);
  expect(requests.map((r) => r.path)).toContain(`/api/v1/admin/sessions/${SESSION.bankSessionId}`);

  // Aynı bağlantıya yeniden tıklamak detayı kapatmaz
  await act(async () => dateLink().click());
  expect(detailHeading()).not.toBeNull();

  // Kapat: adresten de kalkar
  const close = [...document.querySelectorAll('[aria-label="Oturum detayı"] button')].find((b) => b.textContent === 'Kapat');
  await act(async () => close.click());
  expect(detailHeading()).toBeNull();
  expect(window.location.search).toBe('');
});

test('adresteki oturum sayfa açılınca gösterilir; geri tuşu detayı kapatır', async () => {
  window.history.replaceState(null, '', `/admin?session=${SESSION.bankSessionId}`);
  await openWithToken();
  await waitFor(() => text().includes('Şifre yazma ritmi'));
  // Liste detaydan sonra yüklenip onu aşağı iter: yüklenince yeniden kaydırılır
  expect(scrolled).toEqual([detailHeading(), detailHeading()]);
  expect(document.activeElement).toBe(detailHeading());

  await act(async () => {
    window.history.replaceState(null, '', '/admin');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  expect(detailHeading()).toBeNull();

  await act(async () => {
    window.history.replaceState(null, '', `/admin?session=${SESSION.bankSessionId}`);
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  expect(detailHeading()).not.toBeNull();
});

test('oturum detayı segment segment skor, kural puanı, risk, aksiyon ve nedenler', async () => {
  await openWithToken();

  await act(async () => document.querySelector(`[data-session="${SESSION.bankSessionId}"]`).click());
  await waitFor(() => text().includes('Şifre yazma ritmi'));

  const rows = [...document.querySelectorAll('table[aria-label="Segmentler"] tbody tr')]
    .map((tr) => [...tr.children].map((c) => c.textContent));
  expect(rows).toEqual([
    ['Giriş', 'İşlendi', 'Skorlandı', '4.25', '708', '+350', '598', 'Şüpheli', '2'],
    ['Transfer (eski)', 'İşlendi', 'Skorlandı', '1.80', '300', '+0', '598', 'Şüpheli', '40'],
    ['Ana sayfa (eski)', 'Açık', '—', '—', '—', '—', '—', '—', '0'],
  ]);
  // Toplam risk girişteki en yüksek değerde tutuldu: hangi segmentten geldiği nedenlerde
  expect(text()).toContain('En yüksek 598 En yüksek risk Giriş segmentinde: 598 korunuyor (bu segmentten sonra hesaplanan 412)');
  // Girişteki sapma yalnızca giriş segmentinin nedenlerinde; sonraki segmentte tekrar etmez
  const reasonBlocks = [...document.querySelectorAll('.admin-reasons')].map((d) => d.textContent);
  expect(reasonBlocks.filter((t) => t.includes('Şifre yazma ritmi'))).toHaveLength(1);
  expect(reasonBlocks.find((t) => t.startsWith('Transfer') || t.includes('En yüksek risk'))).not.toContain('Şifre yazma ritmi');
  expect(text()).toContain('Kural +350 Giriş: Şifre yazılmadı, yapıştırıldı');
  expect(text()).toContain('Karar yok.');
  expect(text()).toContain(SESSION.account);       // detayda tam kimlik
  // Eski NeuralBank oturumunun transfer durumu okunmaya devam eder
  expect(text()).toContain('Tamamlandı · eski transfer: COMPLETED');
});

test('paragraf segmentinin detayında kategori özeti', async () => {
  const paragraph = {
    sessionId: 's4', segment: 'PARAGRAPH', status: 'PROCESSED', eventCount: 700, profileStatus: 'ENROLLING',
    behaviorScore: null, segmentRisk: null, rulePoints: 0, riskScore: 120, action: 'ALLOW', rulesFired: [],
    reasons: [], config: {},
    summary: [
      { label: 'Yakın tuş geçişi (ort.)', value: 142.4, unit: 'ms' },
      { label: 'Orta uzaklık geçişi (ort.)', value: 171, unit: 'ms' },
      { label: 'Uzak tuş geçişi (ort.)', value: 1203.6, unit: 'ms' },
      { label: 'Uzak / yakın oranı', value: 1.456, unit: '' },
      { label: 'Hata oranı', value: 2.35, unit: '%' },
    ],
  };
  detailSegments = [DETAIL.segments[0], paragraph];
  await openWithToken();
  await act(async () => document.querySelector(`[data-session="${SESSION.bankSessionId}"]`).click());
  await waitFor(() => text().includes('Paragraf yazma: özet'));

  const facts = [...document.querySelectorAll('.admin-summary .admin-fact')]
    .map((f) => `${f.querySelector('dt').textContent}: ${f.querySelector('dd').textContent}`);
  expect(facts).toEqual([
    'Yakın tuş geçişi (ort.): 142 ms',
    'Orta uzaklık geçişi (ort.): 171 ms',
    'Uzak tuş geçişi (ort.): 1.204 ms',
    'Uzak / yakın oranı: 1,46',
    'Hata oranı: %2,4',
  ]);
  expect(text()).not.toContain('Giriş: özet');      // girişte özet yok
});


test('kritik anomali katmanı gölge modda gösterilir, uygulanan karar değişmez', async () => {
  const paragraph = {
    sessionId: 's5', segment: 'PARAGRAPH', status: 'PROCESSED', eventCount: 700, profileStatus: 'SCORED',
    behaviorScore: 2.8, segmentRisk: 470, rulePoints: 0, riskScore: 364, action: 'ALLOW', rulesFired: [],
    reasons: [], config: {}, summary: [],
    critical: {
      enforced: false, sufficient: true,
      anomalies: [{ segment: 'PARAGRAPH', feature: 'para_dd_a_r', family: 'pair:a_r', group: 'TRANSITIONS', z: -6.5,
        level: 'CRITICAL', value: 95, profileMedian: 220, scale: 19.2, profileSamples: 5, oneOff: false }],
      pairs: [{ pair: 'a→r', currentDdMs: 95, profileDdMs: 220, currentUdMs: 10, profileUdMs: 129, sessionSamples: 9,
        profileSamples: 9, maxAbsZ: 6.5, level: 'CRITICAL' }],
      errorProfile: [{ feature: 'para_alignedErrorsPer100', value: 9.2, profileMedian: 0.3, z: 8.9, level: 'CRITICAL' },
        { feature: 'para_errorNoticeMs' }],
      counts: { mild: 4, moderate: 3, serious: 2, critical: 2 },
      mouseCounts: { mild: 0, moderate: 0, serious: 0, critical: 0 },
      rulesFired: [{ rule: 'CRITICAL_COUNT', decision: 'BLOCK', text: '2 bağımsız kritik uyumsuzluk (en az 2)' }],
      decision: 'BLOCK', computedRisk: 364, wouldBeRisk: 900, wouldBeAction: 'BLOCK',
      explanation: 'Karar BLOCK: 2 bağımsız kritik uyumsuzluk (en az 2). Gölge mod: uygulanan karar değişmedi.',
    },
  };
  detailSegments = [DETAIL.segments[0], paragraph];
  await openWithToken();
  await act(async () => document.querySelector(`[data-session="${SESSION.bankSessionId}"]`).click());
  await waitFor(() => text().includes('Paragraf yazma: kritik anomali (gölge mod)'));

  const panel = document.querySelector('[data-critical="s5"]').textContent;
  expect(panel).toContain('Gölge mod açık olsaydı900 · ');
  expect(panel).toContain('kritik 2 · ciddi 2 · orta 3');
  expect(panel).toContain('2 bağımsız kritik uyumsuzluk');
  expect(panel).toContain('a→r');
  expect(panel).toContain('ölçülmedi');                       // eksik hata zamanlaması
  expect(text()).toContain('Kritik katmanEngelle · gölge mod');
  // Segment tablosundaki uygulanan risk değişmedi
  expect(text()).toContain('364');
});
