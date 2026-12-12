// NeuralBank ekran akışı: hangi segmentten sonra hangi ekrana gidileceği. React'ten bağımsız,
// böylece node --test ile test edilir.
//
// Sıra: onay (kendi kodu) → giriş / kayıt → ana sayfa → transfer → bitiş.
// Kararlar (SMS, durdurma) yalnızca DEMO modunda uygulanır. COLLECTION modunda sunucu zaten her
// zaman ALLOW döner; burada da ayrıca yok sayılır ki veri toplama akışı hiçbir koşulda kesilmesin.

export const Screen = Object.freeze({
  CONSENT: 'consent',
  LOGIN: 'login',
  REGISTER: 'register',
  DASHBOARD: 'dashboard',
  TRANSFER: 'transfer',
  STEP_UP: 'stepUp',
  BLOCKED: 'blocked',
  DONE: 'done',
});

export const Mode = Object.freeze({ COLLECTION: 'COLLECTION', DEMO: 'DEMO' });

// Risk göstergesi bantları; sunucudaki varsayılan eşiklerle aynı (bkz. docs/PLAN.md)
export const STEP_UP_AT = 500;
export const BLOCK_AT = 800;

export function modeFromSearch(search) {
  return new URLSearchParams(search).get('demo') === '1' ? Mode.DEMO : Mode.COLLECTION;
}

const NEXT_AFTER_SEGMENT = Object.freeze({ LOGIN: Screen.DASHBOARD, DASHBOARD: Screen.TRANSFER });

/**
 * LOGIN ya da DASHBOARD kapandıktan sonraki ekran.
 * Transferden önce BLOCK, SMS doğrulaması olarak uygulanır: durdurulacak bir transfer henüz yok.
 * SMS bir kez geçildiyse sunucu sonraki STEP_UP'ları zaten ALLOW döner.
 *
 * @returns {{ screen: string, then?: string }} then: SMS doğrulandıktan sonra gidilecek ekran
 */
export function routeAfterSegment(segment, action, mode) {
  const next = NEXT_AFTER_SEGMENT[segment];
  if (!next) throw new Error(`No screen after segment ${segment}`);
  if (mode === Mode.DEMO && (action === 'STEP_UP' || action === 'BLOCK')) {
    return { screen: Screen.STEP_UP, then: next };
  }
  return { screen: next };
}

// Transfer gönderildikten sonraki ekran
export function routeAfterTransfer(transferStatus, mode) {
  if (mode !== Mode.DEMO) return { screen: Screen.DONE };
  if (transferStatus === 'PENDING_STEP_UP') return { screen: Screen.STEP_UP, then: Screen.DONE };
  if (transferStatus === 'BLOCKED') return { screen: Screen.BLOCKED };
  return { screen: Screen.DONE };
}

// Ekrana girerken açılacak segment (giriş segmentini login açar)
export function segmentForScreen(screen) {
  if (screen === Screen.DASHBOARD) return 'DASHBOARD';
  if (screen === Screen.TRANSFER) return 'TRANSFER';
  return null;
}

// Risk göstergesinin bandı
export function riskLevel(score) {
  if (typeof score !== 'number') return null;
  if (score >= BLOCK_AT) return 'high';
  if (score >= STEP_UP_AT) return 'medium';
  return 'low';
}

export const ACTION_LABELS = Object.freeze({
  ALLOW: 'Geçir',
  STEP_UP: 'SMS doğrulaması',
  BLOCK: 'Transferi durdur',
});
