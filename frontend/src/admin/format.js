// Analist panelinde gösterim biçimleri
export { ACTION_LABELS, SEGMENT_LABELS, segmentLabel } from '../bank/flow.js';

// Kimlikler panelde kısaltılır: participant_id'nin ilk 8 karakteri yeterince ayırt edici
export function shortId(id) {
  return typeof id === 'string' && id.length > 8 ? `${id.slice(0, 8)}…` : (id ?? '—');
}

const DATE_TIME = new Intl.DateTimeFormat('tr-TR', {
  day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit',
  timeZone: 'Europe/Istanbul',
});

export function formatDateTime(iso) {
  if (!iso) return '—';
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? '—' : DATE_TIME.format(date);
}

export function formatScore(value, digits = 2) {
  return typeof value === 'number' ? value.toFixed(digits) : '—';
}

export const MODE_LABELS = Object.freeze({ COLLECTION: 'Veri toplama', DEMO: 'Demo' });

export const STATUS_LABELS = Object.freeze({
  ACTIVE: 'Açık',
  COMPLETED: 'Tamamlandı',
  BLOCKED: 'Engellendi',
  ABANDONED: 'Yarım kaldı',
});

/**
 * Oturum durumu: sunucu durdurduysa (BLOCKED) ya da DEMO'da son karar BLOCK ise "Engellendi". SMS kapalıyken
 * BLOCK demo akışını kesmez, oturum açık ya da tamamlanmış kalır; analist için sonuç yine engellemedir.
 */
export function sessionStatusLabel(s) {
  if (s.status === 'BLOCKED' || (s.mode === 'DEMO' && s.finalAction === 'BLOCK')) return 'Engellendi';
  return STATUS_LABELS[s.status] ?? s.status;
}

export const SEGMENT_STATUS_LABELS = Object.freeze({
  STARTED: 'Açık',
  SUBMITTED: 'Kapandı',
  PROCESSED: 'İşlendi',
  FAILED: 'İşlenemedi',
  ABANDONED: 'Yarım kaldı',
});

export const PROFILE_LABELS = Object.freeze({
  ENROLLING: 'Profil kuruluyor',
  SCORED: 'Skorlandı',
  UNSCORED: 'Skorlanamadı',
});

export function genuineLabel(genuine) {
  return genuine ? 'Gerçek kullanıcı' : 'Saldırgan';
}

export const INPUT_DEVICE_LABELS = Object.freeze({ mouse: 'Fare', trackpad: 'Trackpad', unknown: 'Bilinmiyor' });

// Oturumun cihaz bilgisi (ilk fare testinden): "Trackpad · ekran 1440×900 · DPR 2"; fare testi yoksa "—"
export function deviceLabel({ inputDevice, screenWidth, screenHeight, devicePixelRatio } = {}) {
  if (!inputDevice) return '—';
  const parts = [INPUT_DEVICE_LABELS[inputDevice] ?? inputDevice];
  if (screenWidth && screenHeight) parts.push(`ekran ${screenWidth}×${screenHeight}`);
  if (devicePixelRatio) parts.push(`DPR ${devicePixelRatio.toLocaleString('tr-TR')}`);
  return parts.join(' · ');
}
