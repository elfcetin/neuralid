// Davranışsal test bataryasının ekran akışı. React'ten bağımsız, böylece DOM'suz test edilir.
//
// Sıra: karşılama → onam (kendi kodu) → giriş / kayıt → test listesi ⇄ test → bitiş.
// Oturum = LOGIN + sunucunun verdiği test listesi (giriş cevabındaki tests), sırayla.
// SMS doğrulaması yalnızca DEMO modunda ve sunucuda açıksa (giriş cevabındaki stepUpEnabled) araya
// girer. COLLECTION modunda sunucu zaten hep ALLOW döner; burada da ayrıca yok sayılır ki veri
// toplama akışı hiçbir koşulda kesilmesin.

export const Screen = Object.freeze({
  WELCOME: 'welcome',
  CONSENT: 'consent',
  LOGIN: 'login',
  REGISTER: 'register',
  TESTS: 'tests',
  TEST: 'test',
  STEP_UP: 'stepUp',
  DONE: 'done',
});

export const Mode = Object.freeze({ COLLECTION: 'COLLECTION', DEMO: 'DEMO' });

export function modeFromSearch(search) {
  return new URLSearchParams(search).get('demo') === '1' ? Mode.DEMO : Mode.COLLECTION;
}

// Sıradaki test: listede tamamlananlardan sonraki; bittiyse null
export function nextTest(tests, completedCount) {
  return completedCount < tests.length ? tests[completedCount] : null;
}

/**
 * Bir segment (LOGIN ya da test) kapandıktan sonraki ekran. Her segmentten sonra test listesine
 * dönülür; liste sıradaki testi ya da "Bitir"i gösterir.
 *
 * @returns {{ screen: string, then?: string }} then: SMS doğrulandıktan sonra gidilecek ekran
 */
export function routeAfterSegment(action, { mode, stepUpEnabled, finished }) {
  if (mode === Mode.DEMO && stepUpEnabled && !finished && (action === 'STEP_UP' || action === 'BLOCK')) {
    return { screen: Screen.STEP_UP, then: Screen.TESTS };
  }
  return { screen: Screen.TESTS };
}

// Risk göstergesinin bandı; eşikler sunucudan gelir (GET …/risk). Ölçüm yoksa null.
export function riskLevel(risk) {
  if (typeof risk?.score !== 'number') return null;
  if (risk.score >= risk.blockAt) return 'high';
  if (risk.score >= risk.stepUpAt) return 'medium';
  return 'low';
}

// Kararın okunur adı: demo sonuç ekranı, risk göstergesi ve analist paneli
export const ACTION_LABELS = Object.freeze({
  ALLOW: 'Kimlik doğrulandı',
  STEP_UP: 'Şüpheli',
  BLOCK: 'Reddedildi',
});

const ACTION_LABELS_EN = Object.freeze({
  ALLOW: 'Identity verified',
  STEP_UP: 'Suspicious',
  BLOCK: 'Rejected',
});

// Arayüz dilinde karar adı (analist paneli Türkçe kalır: ACTION_LABELS)
export function actionLabel(action, lang = 'tr') {
  return (lang === 'en' ? ACTION_LABELS_EN : ACTION_LABELS)[action];
}

// Segment (TaskType) adları. Yeni test eklenince buraya da adı yazılır. DASHBOARD ve TRANSFER eski
// NeuralBank oturumları analist panelinde okunabilsin diye duruyor.
export const SEGMENT_LABELS = Object.freeze({
  LOGIN: 'Giriş',
  PARAGRAPH: 'Paragraf yazma',
  MOUSE_TARGET: 'Hedef tıklama',
  MOUSE_SLIDER: 'Slider',
  MOUSE_TRACE: 'Çizgi takibi',
  DIGIT_CODE: 'Kod girişi',
  STROOP: 'Stroop',
  DASHBOARD: 'Ana sayfa (eski)',
  TRANSFER: 'Transfer (eski)',
});

const SEGMENT_LABELS_EN = Object.freeze({
  LOGIN: 'Sign-in',
  PARAGRAPH: 'Paragraph typing',
  MOUSE_TARGET: 'Target clicking',
  MOUSE_SLIDER: 'Slider',
  MOUSE_TRACE: 'Line tracing',
  DIGIT_CODE: 'Code entry',
  STROOP: 'Stroop',
  DASHBOARD: 'Home (legacy)',
  TRANSFER: 'Transfer (legacy)',
});

// Risk nedeninin metni: sunucu her nedeni Türkçe (text) ve İngilizce (textEn) yazar. textEn'den önce
// kaydedilmiş nedenlerde yalnızca text var.
export function reasonText(reason, lang = 'tr') {
  return (lang === 'en' && reason.textEn) || reason.text;
}

export function segmentLabel(segment, lang = 'tr') {
  return (lang === 'en' ? SEGMENT_LABELS_EN : SEGMENT_LABELS)[segment] ?? segment;
}
