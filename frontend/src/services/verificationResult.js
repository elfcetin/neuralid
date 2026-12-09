// Demo sonuç ekranının saf (React'siz, ağsız) mantığı: durum metni, skor metni, genel karar.
// Bir görevin doğrulama kaydı (entry):
//   { state: 'pending' }                 -> henüz cevap yok, sorgulanıyor
//   { state: 'failed' }                  -> 10 denemede sonuç gelmedi
//   { state: 'done', result: {...} }     -> backend cevabı (status, enrolledCount, requiredSessions, score, threshold)

export const VerificationStatus = Object.freeze({
  ENROLLING: 'ENROLLING',
  ACCEPTED: 'ACCEPTED',
  REJECTED: 'REJECTED',
});

// Ekranda gösterilecek durum metni
export function statusLabel(entry) {
  if (!entry || entry.state === 'pending') return 'Bekleniyor…';
  if (entry.state === 'failed') return 'İşlenemedi';
  const { status, enrolledCount, requiredSessions } = entry.result;
  switch (status) {
    case VerificationStatus.ENROLLING:
      return `Kayıt (${enrolledCount}/${requiredSessions})`;
    case VerificationStatus.ACCEPTED:
      return 'Doğrulandı';
    case VerificationStatus.REJECTED:
      return 'Şüpheli';
    default:
      return 'İşlenemedi';
  }
}

// Renk için: 'accepted' (yeşil), 'rejected' (kırmızı), 'neutral' (gri)
export function statusTone(entry) {
  if (entry?.state !== 'done') return 'neutral';
  if (entry.result.status === VerificationStatus.ACCEPTED) return 'accepted';
  if (entry.result.status === VerificationStatus.REJECTED) return 'rejected';
  return 'neutral';
}

// 2 ondalık, Türkçe ondalık ayırıcı: 1.4237 -> "1,42"
export function formatScore(value) {
  return value.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

// "1,42 / eşik 3,00"; skor yoksa (ENROLLING, bekleniyor, işlenemedi) "—"
export function scoreLabel(entry) {
  if (entry?.state !== 'done') return '—';
  const { status, score, threshold } = entry.result;
  if (status === VerificationStatus.ENROLLING || score == null) return '—';
  return threshold == null
    ? formatScore(score)
    : `${formatScore(score)} / eşik ${formatScore(threshold)}`;
}

// Tablonun altındaki genel karar.
// X = Doğrulandı, Y = karar verilen (Doğrulandı + Şüpheli) görev sayısı; kayıt aşamasındaki
// görevler paydaya girmez, çünkü onlar için henüz bir karar yok.
export function overallVerdict(entries) {
  const list = entries ?? [];
  const results = list.filter((e) => e?.state === 'done').map((e) => e.result.status);
  const accepted = results.filter((s) => s === VerificationStatus.ACCEPTED).length;
  const rejected = results.filter((s) => s === VerificationStatus.REJECTED).length;
  const enrolling = results.filter((s) => s === VerificationStatus.ENROLLING).length;
  const pending = list.filter((e) => !e || e.state === 'pending').length;

  if (accepted + rejected > 0) return `${accepted}/${accepted + rejected} görev doğrulandı`;
  if (pending > 0) return 'Sonuçlar bekleniyor…';
  if (enrolling > 0) return 'Profil oluşturuluyor: bir tur daha gerekli';
  return 'Sonuçlar işlenemedi';
}

// Sonucu yalnızca kendi oturumunun satırına yazar. Satırlar oturum kimliğiyle eşlenir, görev
// tipiyle değil: turda aynı tipten iki görev var ve her biri kendi skorunu göstermeli.
export function applyVerification(rows, sessionId, entry) {
  return rows.map((row) => (row.sessionId === sessionId ? { ...row, entry } : row));
}

// Skoru olan (Doğrulandı / Şüpheli) görevlerin skorları. Kayıt aşamasındaki, bekleyen ve
// işlenemeyen görevlerin skoru yoktur.
function decidedScores(entries) {
  return (entries ?? [])
    .filter((e) => e?.state === 'done')
    .map((e) => e.result)
    .filter((r) => r.status !== VerificationStatus.ENROLLING && typeof r.score === 'number')
    .map((r) => r.score);
}

// Turun ortalama skoru: skoru olan görevlerin aritmetik ortalaması; hiç skor yoksa null.
export function averageScore(entries) {
  return mean(decidedScores(entries));
}

function mean(values) {
  return values.length === 0 ? null : values.reduce((sum, v) => sum + v, 0) / values.length;
}

// Tablonun altındaki ortalama satırı: "Turun ortalama skoru: 1,42 (5 görev)"; skor yoksa "—"
export function averageScoreLabel(entries) {
  const scores = decidedScores(entries);
  if (scores.length === 0) return 'Turun ortalama skoru: —';
  return `Turun ortalama skoru: ${formatScore(mean(scores))} (${scores.length} görev)`;
}
