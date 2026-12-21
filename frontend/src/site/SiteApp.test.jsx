// @vitest-environment jsdom
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { afterEach, expect, test, vi } from 'vitest';
import LanguageProvider from '../i18n/LanguageProvider';
import SiteApp from './SiteApp';
import { STATS_TEXT } from './statsText';

const SYNTHETIC_NOTE = STATS_TEXT.tr.synthetic;

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let root;
let container;

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

const SUPPRESSED = (group) => ({ group, suppressed: true, people: null, sessions: null, decisions: null, riskHistogram: null });

const STATS = {
  dataSource: 'real',
  generatedAt: '2026-12-19T16:00:00Z',
  minGroupSize: 5,
  enoughData: true,
  totals: { participants: 12, sessions: 64, assessedSessions: 60 },
  thresholds: { stepUpAt: 500, blockAt: 800, verificationThreshold: 3.0 },
  riskHistogram: { binWidth: 100, binCount: 10, max: 1000 },
  groups: [
    { group: 'GENUINE', suppressed: false, people: 9, sessions: 40,
      decisions: { allow: 34, stepUp: 4, block: 2 }, riskHistogram: [10, 12, 8, 4, 2, 2, 1, 0, 1, 0] },
    { group: 'ATTACKER', suppressed: false, people: 6, sessions: 20,
      decisions: { allow: 5, stepUp: 7, block: 8 }, riskHistogram: [0, 1, 1, 3, 2, 3, 2, 3, 3, 2] },
  ],
  segments: [
    { segment: 'LOGIN', groups: [
      { group: 'GENUINE', suppressed: false, people: 9, assessments: 30, meanBehaviorScore: 1.84, meanSegmentRisk: 307 },
      { group: 'ATTACKER', suppressed: false, people: 6, assessments: 14, meanBehaviorScore: 4.6, meanSegmentRisk: 767 },
    ] },
  ],
};

function stubStats(response) {
  const fetchMock = vi.fn(async () => (typeof response === 'function' ? response() : response));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const ok = (body) => new Response(JSON.stringify(body), { status: 200 });

async function render(initial) {
  container = document.createElement('div');
  document.body.append(container);
  root = createRoot(container);
  await act(async () => root.render(<LanguageProvider initial={initial}><SiteApp /></LanguageProvider>));
  await act(async () => {});
}

const text = () => container.textContent;
const note = () => container.querySelector('.data-source-note');

test('bölümler, "Teste başla" /test\'e, demo /test?demo=1\'e gider', async () => {
  const fetchMock = stubStats(ok(STATS));
  await render();
  expect(container.querySelector('h1').textContent).toBe('Davranışsal imzanızı oluşturun');
  for (const id of ['nedir', 'kullanim', 'nasil', 'istatistik', 'gizlilik']) {
    expect(container.querySelector(`#${id}`)).not.toBeNull();
  }
  const starts = [...container.querySelectorAll('a')].filter((a) => a.textContent === 'Teste başla');
  expect(starts.length).toBeGreaterThan(0);
  starts.forEach((a) => expect(a.getAttribute('href')).toBe('/test'));
  expect([...container.querySelectorAll('a')].find((a) => a.textContent === 'Demo modunu dene').getAttribute('href'))
    .toBe('/test?demo=1');
  expect(fetchMock).toHaveBeenCalledWith('/api/v1/public/stats', expect.anything());
  expect(text()).toContain('TED Üniversitesi');
  expect(container.querySelector('.site-footer a[href^="https://github.com/"]')).not.toBeNull();
  // Başka markanın logosu yok: sayfadaki tek görsel marka NeuralID
  expect(container.querySelectorAll('img')).toHaveLength(0);
});

test('gerçek veri: sayılar, grafikler ve erişilebilir tablolar; sentetik notu yok', async () => {
  stubStats(ok(STATS));
  await render();
  expect(note()).toBeNull();
  expect(text()).toContain('Kaynak: çalışmaya katılan gerçek katılımcılar.');
  const tiles = [...container.querySelectorAll('.stats-tile')].map((t) => t.querySelector('.stats-tile-value').textContent);
  expect(tiles).toEqual(['12', '64', '%85', '%75']); // 34/40 doğrulandı; (7+8)/20 yakalandı
  expect(container.querySelectorAll('.chart svg')).toHaveLength(4); // histogram, karar, test, ritim
  const histogramRows = [...container.querySelectorAll('#istatistik table')[0].querySelectorAll('tbody tr')];
  expect(histogramRows[0].textContent).toBe('0–99%25%0'); // 10/40, 0/20
  expect(histogramRows[9].textContent).toBe('900–1000%0%10');
  expect(text()).toContain('%85 kimlik doğrulandı · %10 şüpheli · %5 reddedildi');
  expect(text()).toContain('Temsili örnek');
});

test.each(['synthetic', 'mixed'])('dataSource=%s: sentetik notu üstte, kapatılamaz', async (source) => {
  stubStats(ok({ ...STATS, dataSource: source }));
  await render();
  const stats = container.querySelector('.stats');
  expect(stats.firstElementChild).toBe(note());
  expect(note().textContent).toContain(SYNTHETIC_NOTE);
  expect(note().getAttribute('role')).toBe('note');
  expect(note().querySelector('button')).toBeNull();
  expect(note().hidden).toBe(false);
  expect(note().textContent.includes('karışımını')).toBe(source === 'mixed');
});

test('sentetik ama yetersiz veri: not yine görünür, boş durum', async () => {
  stubStats(ok({ ...STATS, dataSource: 'synthetic', enoughData: false, totals: null, segments: [],
    groups: [SUPPRESSED('GENUINE'), SUPPRESSED('ATTACKER')] }));
  await render();
  expect(note().textContent).toContain(SYNTHETIC_NOTE);
  expect(text()).toContain('Henüz gösterilecek kadar veri yok.');
  expect(text()).toContain('5 kişiden azından oluşan gruplar gösterilmez');
  expect(container.querySelector('.stats-tiles')).toBeNull();
});

test('gizlenen grup: sayısı yok, "gösterilmiyor" yazar', async () => {
  stubStats(ok({
    ...STATS,
    groups: [STATS.groups[0], SUPPRESSED('ATTACKER')],
    segments: [{ segment: 'LOGIN', groups: [STATS.segments[0].groups[0],
      { group: 'ATTACKER', suppressed: true, people: null, assessments: null, meanBehaviorScore: null, meanSegmentRisk: null }] }],
  }));
  await render();
  expect(text()).toContain('Saldırgan grubu 5 kişiden az olduğu için gösterilmiyor.');
  const attackerTile = [...container.querySelectorAll('.stats-tile')][3];
  expect(attackerTile.querySelector('.stats-tile-value').textContent).toBe('—');
  expect(attackerTile.textContent).toContain('Yetersiz veri');
  expect(text()).toContain('5 kişiden az, gösterilmiyor');
  expect(container.querySelectorAll('.chart-attacker.chart-bar')).toHaveLength(0);
});

test('hata: mesaj ve "Tekrar dene"', async () => {
  vi.spyOn(console, 'warn').mockImplementation(() => {});
  let calls = 0;
  stubStats(() => (++calls === 1 ? new Response('{}', { status: 503 }) : ok(STATS)));
  await render();
  expect(text()).toContain('İstatistikler şu anda yüklenemedi.');
  await act(async () => container.querySelector('.stats-retry').click());
  await act(async () => {});
  expect(container.querySelectorAll('.stats-tile')).toHaveLength(4);
});

test('İngilizce: başlık, sayı biçimi ve grafik metinleri İngilizce; düğme Türkçeye döner', async () => {
  stubStats(ok(STATS));
  await render('en');
  expect(container.querySelector('h1').textContent).toBe('Create your behavioural signature');
  expect(document.documentElement.lang).toBe('en');
  const tiles = [...container.querySelectorAll('.stats-tile')].map((t) => t.querySelector('.stats-tile-value').textContent);
  expect(tiles).toEqual(['12', '64', '85%', '75%']);
  expect(text()).toContain('85% identity verified · 10% suspicious · 5% rejected');
  expect(text()).toContain('Source: real participants in the study.');
  expect(text()).not.toContain('Gerçek kullanıcı');
  const toggle = container.querySelector('.lang-toggle');
  expect(toggle.textContent).toBe('TR');
  await act(async () => toggle.click());
  expect(container.querySelector('h1').textContent).toBe('Davranışsal imzanızı oluşturun');
  expect(localStorage.getItem('neuralid-lang')).toBe('tr');
  localStorage.removeItem('neuralid-lang');
});
